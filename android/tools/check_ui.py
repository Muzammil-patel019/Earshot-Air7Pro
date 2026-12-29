"""Run with Python Playwright and Chromium. Simulated bridge only."""
import os
import shutil
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from playwright.sync_api import sync_playwright

web = Path(__file__).resolve().parents[1] / 'app/src/main/assets/web'
server = ThreadingHTTPServer(('127.0.0.1', 0), partial(SimpleHTTPRequestHandler, directory=str(web)))
threading.Thread(target=server.serve_forever, daemon=True).start()
with sync_playwright() as driver:
    browser = driver.chromium.launch(executable_path=shutil.which('chromium'), args=['--enable-unsafe-swiftshader'])
    page = browser.new_page(viewport={'width': 393, 'height': 852}, reduced_motion=os.getenv("MOTION", "reduce"), device_scale_factor=1)
    page.set_default_timeout(120000)
    errors = []
    page.on('pageerror', lambda error: errors.append(str(error)))
    page.add_init_script("""window.calls = [];
        window.EarshotAndroid = {call(id, op, args) {
          calls.push([op,...JSON.parse(args)]);
          queueMicrotask(() => window.__answer(id, true));
        }};""")
    page.goto('http://127.0.0.1:%d/' % server.server_port)
    page.evaluate("""__budsUpdate({
        productId:0x064c12, connected:true, vendor:true, hasAnc:true, airControls:true,
        battery:{left:76,right:90,case:88}, outputName:"realme Buds Air 7 Pro",
        outputId:2, standard:false, abilities:{eq:true,ring:true}, ancMode:"ANC_SMART",
        hardwareEq:4, devicePresets:[{id:4,name:"Late night",gains:[1,2,0,-1,0,1],selected:true},
          {id:5,name:"Office",gains:[0,1,0,0,0,0],selected:false}],
        firmware:{left:"1.0"}, dynamicBass:true, findPhone:false, wornLeft:true,wornRight:false,
        touchSide:2,touchType:3,touchAction:6, fitAvailable:true, factoryAvailable:true
    })""")

    def view(name, delay=850):
        page.evaluate('(p)=>BudsApp.navigateTo(p)', name)
        page.wait_for_timeout(delay)
        assert not errors, errors
        page.screenshot(path=name+'-page.png')

    page.wait_for_timeout(1400)
    page.screenshot(path='home.png')
    view('color', 2800)
    for pose in ('docked', 'closed'):
        page.locator('[data-view='+pose+']').click()
        page.wait_for_timeout(600)
        page.screenshot(path=pose+'.png')
    assert not page.locator('#color-buds.is-missing').count(), 'WebGL model failed'
    view('equalizer')
    page.locator("#stored-row").scroll_into_view_if_needed()
    page.screenshot(path="presets.png")
    page.locator('#stored-choice').select_option('5')
    page.locator('#stored-op').select_option('delete')
    page.locator('#stored-confirm').click()
    assert not page.evaluate('calls.some(x=>x[0]==="edit_preset")')
    page.locator('#stored-confirm').click()
    assert page.evaluate('calls.at(-1)') == ['edit_preset','delete',5,'']
    page.locator('#stored-choice').select_option('')
    page.fill('#stored-name','Travel')
    page.locator('#stored-confirm').click()
    assert page.evaluate('calls.at(-1)') == ['edit_preset','add',-1,'Travel']
    view('app_settings')
    page.screenshot(path="diagnostics.png")
    page.locator("#check-link").click()
    assert page.evaluate("calls.at(-1)") == ["check_link"]
    assert "Right out" in page.inner_text('#wear-status')
    assert 'Next track' in page.inner_text('#touch-status')
    page.evaluate('__budsUpdate({productId:0x065414,bassLevel:2,airControls:false})')
    assert page.locator('#factory-eq option').count() == 4
    view('noise_control')
    page.locator('#bass-level').select_option('-3')
    assert page.evaluate('calls.at(-1)') == ['bass_level',-3]
    page.evaluate("""__budsUpdate({standard:true,deviceName:"Wireless headphones",outputName:"Wireless headphones",vendor:false,hasAnc:false,
        outputKind:"Bluetooth · LE",productId:null,devicePresets:null,standardBattery:"85% · 82%",battery:{},
        mediaVolume:5,mediaMax:15,fitAvailable:false,factoryAvailable:false,abilities:{}})""")
    view('home')
    assert page.locator('#media-panel').is_visible()
    assert page.inner_text('#media-battery') == '85% · 82%'
    assert not page.locator('#stored-row').is_visible()
    view("app_settings")
    page.locator("#tone-right").click()
    assert page.evaluate("calls.at(-1)") == ["check_channel", True]
    assert not page.locator("#link-row").is_visible()
    assert not errors, errors
    browser.close()
server.shutdown()
print('Web UI checks passed')
