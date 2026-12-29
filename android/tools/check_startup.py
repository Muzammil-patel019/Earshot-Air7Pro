"""Exercise packaged WebView assets with a simulated Android host. No network or phone required."""
import argparse
import mimetypes
import shutil
from zipfile import ZipFile

from playwright.sync_api import sync_playwright

BASE = "https://appassets.androidplatform.net/"
SCENARIOS = ("legacy", "webgl", "flat", "bluetooth", "standard")


def exercise(browser, apk, scenario):
    page = browser.new_page(viewport={"width": 393, "height": 852})
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))

    def respond(route):
        url = route.request.url.split("?")[0]
        name = "assets/web/" + url[len(BASE):]
        if not url.startswith(BASE) or name not in apk.namelist():
            route.fulfill(status=404, body="")
            return
        mime = mimetypes.guess_type(name)[0] or "application/octet-stream"
        route.fulfill(status=200, body=apk.read(name), content_type=mime)

    page.route("**/*", respond)
    page.add_init_script("""window.EarshotAndroid = {call(id) {
        queueMicrotask(() => window.__answer(id, true));
    }};""")
    if scenario == "legacy":
        page.add_init_script("delete Element.prototype.checkVisibility;")
    if scenario == "webgl":
        page.add_init_script("""
            const original = HTMLCanvasElement.prototype.getContext;
            HTMLCanvasElement.prototype.getContext = function(type, ...args) {
                if (type === "webgl") throw new Error("Simulated GPU failure");
                return original.call(this, type, ...args);
            };
        """)

    page.goto(BASE + "index.html" + ("?flat" if scenario == "flat" else ""))
    page.evaluate("""scenario => {
        const audio = scenario === "standard";
        window.__applyTheme({mode:"Dark", override:"auto"});
        window.__insets(35, 25);
        window.__budsUpdate({
            welcomed:scenario !== "flat",
            missing:scenario === "bluetooth" ? "bluetooth" : audio ? null : "permission",
            deviceName:audio ? "iQOO TWS 1e" : "realme Buds Air 7 Pro",
            outputId:audio ? 4 : -1, outputs:[], pairedOutputs:[], connected:audio,
            standard:audio, hasAnc:false, airControls:false
        });
    }""", scenario)
    assert page.evaluate("window.__earshotStarted === true")
    page.evaluate("__enableModels()")
    assert page.locator("#page-home").is_visible()
    if scenario == "flat":
        assert page.locator("#welcome-modal.open .welcome-stills").is_visible()
        page.locator("#welcome-skip").click()
    if scenario == "standard":
        assert page.locator("#media-panel").is_visible()
    if scenario == "webgl":
        page.evaluate("BudsApp.navigateTo('color')")
        page.wait_for_timeout(350)
        assert page.locator("#color-buds.is-missing").count() == 1
        page.evaluate("BudsApp.navigateTo('home')")
    page.locator("#device-picker").click()
    assert page.locator("#page-devices").is_visible()
    assert not errors, errors
    page.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    args = parser.parse_args()
    with ZipFile(args.apk) as package, sync_playwright() as playwright:
        chromium = playwright.chromium.launch(executable_path=shutil.which("chromium"))
        for name in SCENARIOS:
            exercise(chromium, package, name)
            print(name, "passed", flush=True)
        chromium.close()
