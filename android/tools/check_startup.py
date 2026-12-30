"""Exercise packaged WebView assets with a simulated Android host. No network or phone required."""
import argparse
import mimetypes
import shutil
from zipfile import ZipFile

from playwright.sync_api import expect, sync_playwright

BASE = "https://appassets.androidplatform.net/"
SCENARIOS = ("beta", "tools", "automation", "dock", "dashboard", "history", "return", "handoff", "legacy", "webgl", "flat", "bluetooth", "standard", "air7", "pairing", "reconnect", "switch")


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
    page.add_init_script("""window.EarshotAndroid = {call(id, method, args) {
        window.lastArgs = JSON.parse(args || "[]");
        window.lastCall = method;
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

    if scenario in ("air7", "standard"):
        # Keep the transient card available through slow software WebGL frames.
        page.add_init_script("""const schedule = window.setTimeout.bind(window);
            window.setTimeout = (fn, ms, ...args) => schedule(fn, ms === 3800 ? 90000 : ms, ...args);""")
    page.goto(BASE + "index.html" + ("?flat" if scenario in ("flat", "return", "handoff") else ""))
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
        assert page.locator("#media-panel").is_hidden()
        page.locator("#home-action").click(timeout=4000)
        assert page.locator("#page-noise_control #media-panel").is_visible()
        assert page.locator("#media-panel [data-media]").count() == 5
        page.evaluate("BudsApp.navigateTo('home')")
        assert page.locator("#home-stage:not(.is-on) .orb").is_visible()
        page.emulate_media(reduced_motion="reduce")
        page.evaluate("""__budsUpdate({outputName:"realme Buds Air 5 Pro", vendor:false,
            standardBattery:"73%", battery:{left:91,right:64,case:90}})""")
        assert page.locator(".home-panel #home-stage.is-on").is_visible()
        assert page.locator("#connection-levels").inner_text() == "73%"
        page.locator("#connection-close").click()
        page.locator("#device-picker").click()
        page.locator("#setup-air").click()
        assert page.locator("#color-name").inner_text() == "Pearl White"
        assert "realme Buds Air 5 Pro" in page.locator("#color-hint").inner_text()
        page.locator("#color-options .is-blue").click()
        assert page.evaluate("window.lastCall") == "set_bud_color"
        assert page.evaluate("window.lastArgs") == ["blue"]
        assert page.locator("html").get_attribute("data-finish") == "blue"
        page.locator("#profile-next").click()
        assert page.locator("#profile-anc").is_hidden()
        assert page.locator("#profile-restore").is_hidden()
        page.locator("#profile-panel [data-channel=right]").click()
        assert page.evaluate("window.lastCall") == "check_channel"
        page.locator("#matchFinish").click()
        assert page.locator("html").get_attribute("data-finish") == ""
        assert page.evaluate("window.lastArgs") == ["matchFinish", False]
        page.locator("#connectionCard").click()
        assert page.evaluate("window.lastArgs") == ["connectionCard", False]
        page.locator("#profile-done").click()
        assert page.locator("#setup-air").is_hidden()
        page.evaluate('__budsUpdate({outputName:"realme Buds Air 7 Pro",budColor:"green"})')
        assert page.locator("#settings-color").text_content() == "Racing Green"
        page.evaluate('__budsUpdate({outputName:"realme Buds Air 5 Pro",budColor:"blue"})')
        assert page.locator("#settings-color").text_content() == "Sky Blue"
        assert page.locator("#home-stage:not(.is-on) .orb").is_hidden()
        assert page.locator("#home-lanes").is_hidden()
        assert page.locator("#media-battery").inner_text() == "73%"
        assert page.locator("#air7-open").is_hidden()
        page.evaluate("__budsUpdate({vendor:true,productId:12345})")
        assert page.locator(".home-panel #home-lanes").is_visible()
        page.evaluate('__budsUpdate({vendor:false,outputName:"iQOO TWS 1e",productId:null})')
        assert page.locator("#home-stage:not(.is-on) .orb").is_visible()
        assert page.locator(".home-top #home-stage").count() == 1
        assert page.locator(".home-panel #home-lanes").count() == 1
    if scenario == "air7":
        page.emulate_media(reduced_motion="reduce")
        for pid in (0x064812, 0x066812, 0x064C12):
            page.evaluate("""pid => __budsUpdate({connected:true, vendor:true, hasAnc:true,
                standard:false, missing:null, productId:pid, airControls:true,
                battery:{left:84,right:56,case:70}})""", pid)
            assert page.locator("#home-stage.is-on").is_visible()
            assert page.locator("body.other-model").count() == 0
            assert page.locator("#meter-left .on").count() == 43
            assert page.locator("#meter-right .on").count() == 29
        page.evaluate("""__budsUpdate({outputName:"realme Buds Air 7 Pro",profileSession:42,
            hardwareName:"realme Buds Air 7 Pro",preferredNoise:"ANC_MAX",ancMode:"OFF",
            gestures:{"left:double":1},preferredGestures:{"left:double":6}})""")
        assert page.locator("#connection-levels").text_content() == "L 84% · R 56% · Case 70%"
        page.locator("#connection-close").click()
        page.evaluate('BudsApp.navigateTo("color")')
        page.locator("#profile-next").click()
        assert page.locator("#profile-restore").is_visible()
        page.locator("#profile-restore").click()
        assert page.evaluate("window.lastCall") == "set_gesture"
        assert page.evaluate("window.lastArgs") == ["left","double",6]
        page.evaluate('__budsUpdate({outputId:83,ancMode:"ANC_MAX",gestures:{"left:double":6}})')
        assert page.locator("#connection-card").is_hidden()
        assert page.locator("#profile-restore").is_hidden()
        page.evaluate("""() => {
            __budsUpdate({connected:true, vendor:true, hasAnc:true, standard:false, missing:null,
                productId:0x064c12, airControls:true, gameMode:false, inEar:true, outputId:8});
            BudsApp.navigateTo("app_settings");
        }""")
        page.locator("#air7-open").click()
        assert page.locator("#air7-status").inner_text() == "2 of 10 switches reported"
        assert page.locator("#air7-dynamicBass").is_hidden()
        assert page.locator("#air7-inEar").get_attribute("aria-checked") == "true"
        page.locator("#air7-gameMode").click()
        assert page.evaluate("window.lastCall") == "set_switch"
        assert page.evaluate("window.lastArgs") == ["gameMode", True]
        assert page.locator("#air7-gameMode").get_attribute("aria-checked") == "false"
        page.locator("#air7-refresh").click()
        assert page.evaluate("window.lastCall") == "check_link"
        page.evaluate("""__budsUpdate({checkingLink:true, gameMode:true, hiRes:false, spatialAudio:true,
            windNoise:true, dynamicBass:false, volumeEnhancer:true, autoAnswer:false, dualEnabled:true, findPhone:false})""")
        assert page.locator("#air7-gameMode").is_disabled()
        page.evaluate("__budsUpdate({checkingLink:false})")
        assert page.locator("#air7-status").inner_text() == "10 of 10 switches reported"
        assert page.locator("#air7-gameMode").get_attribute("aria-checked") == "true"
        assert page.locator("#air7-groups [role=switch]:enabled").count() == 10
        page.evaluate("__budsUpdate({connected:false, vendor:false, hasAnc:false, productId:null})")
        assert page.locator("#page-air7").is_hidden()
        assert page.locator("#air7-open").is_hidden()
        page.evaluate("BudsApp.navigateTo('home')")
    if scenario == "history":
        page.emulate_media(reduced_motion="reduce")
        page.evaluate("""() => {
          const t = Date.now();
          __budsUpdate({connected:true, standard:false, missing:null, vendor:true, airControls:true,
            productId:0x066812, profileSession:8, connectionCard:false, outputName:"realme Buds Air8",
            battery:{left:63,right:57,case:40},batteryHistory:[
              [t-7200000,95,90,65],[t-6300000,90,85,-1],[t,63,57,40]
            ].join(";")});
          BudsApp.navigateTo("listening");
        }""")
        page.evaluate("""__budsUpdate({listening:{today:"2026-12-30",devices:[],battery:{},
            days:{"2026-12-30":[0,0,2,2]},lifetimeMinutes:125,pairPlayback:{"2026-12-30":2}}})""")
        assert page.locator("#listen-time").inner_text() == "2m"
        page.locator("#listen-chart").hover()
        assert page.locator("#listen-time").inner_text() == "2m"
        page.locator("#listen-chart").press("ArrowLeft")
        page.locator("#listen-chart").press("ArrowLeft")
        assert page.locator("#listen-time").inner_text() == "0m"
        assert page.locator("#listen-total").inner_text() == "2m"
        assert "2h" in page.locator("#played-life").inner_text()
        assert "7 days" in page.locator("#played-range").inner_text()
        page.locator('#listen-segmented [data-days="30"]').click()
        assert page.locator("#listen-range").inner_text() == "30 days"
        assert page.locator("#listen-time").inner_text() == "2m"
        page.evaluate("__budsUpdate({backupTime:Date.now(),backupExternal:true})")
        assert "Local backup" in page.locator("#automatic-status").inner_text()
        assert page.locator("#auto-history").inner_text() == "Stop file updates"
        for action in ("auto", "recover"):
            page.locator("#" + action + "-history").click(timeout=6000)
            assert page.evaluate("lastCall") == action + "_history"
        for action in ("backup", "restore"):
            page.locator("#" + action + "-listening").click(timeout=6000)
            assert page.evaluate("lastCall") == action + "_listening"
        expect(page.locator("#charge-readout")).to_contain_text("Left 63%")
        assert page.locator("#charge-plot circle").count() == 8
        assert page.locator("#charge-plot g path:not(.charge-grid)").count() == 2
        page.locator("#charge-position").press("ArrowLeft")
        expect(page.locator("#charge-readout")).to_contain_text("Case —")
        page.evaluate("__budsUpdate({profileSession:9,batteryHistory:''})")
        assert page.locator("#charge-history").is_hidden()
        page.evaluate("BudsApp.navigateTo('app_settings')")
        for key in ("caseAlert","readyAlert"):
            page.locator("#" + key).click()
            assert page.evaluate("lastCall") == "battery_option"
            assert page.evaluate("lastArgs") == [9,key,True]
        page.evaluate("__budsUpdate({readyAlert:true,caseAlert:true})")
        assert page.locator("#caseAlert").get_attribute("aria-checked") == "true"
        page.evaluate("__budsUpdate({connected:false,vendor:false})")
        assert page.locator("#readyAlert-row").is_hidden()
        page.evaluate("BudsApp.navigateTo('home')")
    if scenario in ("return", "handoff"):
        page.evaluate("""__budsUpdate({connected:true,standard:false,missing:null,vendor:true,
          deviceName:"realme Buds Air8",outputName:"realme Buds Air8",profileSession:41,
          productId:0x066812,airControls:true,connectionCard:false,alertLevel:30,
          curveMemories:[null,[1,2,0,0,0,-1],null],battery:{left:80,right:65,case:40}})""")
        expect(page.locator("#lane-right")).not_to_have_class("lane awaiting-lift")
        page.wait_for_function("!document.querySelector('#lane-right').classList.contains('awaiting-lift')")
        page.wait_for_timeout(1250)
        if scenario == "handoff":
            page.evaluate("""__budsUpdate({standard:true,vendor:false,airControls:false,
                outputName:"Owner’s realme Buds Air7 Pro",controlRecovery:true,
                productId:null,battery:{}})""")
            assert page.locator(".home-panel #home-lanes.pending").is_visible()
            assert page.locator("#media-panel").is_hidden()
            assert page.evaluate("BudsApp.state.battery") == {}
        page.evaluate("""__budsUpdate({connected:false,missing:"pairing",vendor:false,
            standard:false,profileSession:42,airControls:false,productId:null,battery:{}})""")
        expect(page.locator("#home-lanes")).to_have_class("lanes returning")
        page.wait_for_function("document.querySelector('#meter-right .drained')")
        assert not page.locator("#meter-left .drained").count()
        page.evaluate("__budsUpdate({mediaVolume:7})")
        page.wait_for_function("document.querySelector('#meter-left .drained')")
        assert not page.locator("#meter-case .drained").count()
        page.wait_for_function("document.querySelector('#meter-case .drained')")
        expect(page.locator("#home-lanes")).to_be_hidden()
        assert not page.locator(".drained").count()
        assert page.evaluate("BudsApp.state.battery") == {}
        page.evaluate("""__budsUpdate({connected:true,missing:null,vendor:true,airControls:true,
            profileSession:43,productId:0x066812,battery:{left:75,right:60,case:32}});
            BudsApp.navigateTo('equalizer')""")
        page.locator("#curve-slots button").nth(1).click()
        page.locator("#curve-load").click()
        assert page.evaluate("lastCall") == "curve_memory"
        assert page.evaluate("lastArgs") == [43,1,False]
        page.locator("#curve-save").click()
        assert page.evaluate("lastArgs") == [43,1,True]
        page.locator("#btn-hearing").click()
        assert page.locator("#hearing-modal.open").count()
        page.evaluate("__budsUpdate({profileSession:44})")
        assert not page.locator("#hearing-modal.open").count()
        page.evaluate("BudsApp.navigateTo('app_settings')")
        page.locator("#alert-level").select_option(label="40%")
        assert page.evaluate("lastCall") == "set_alert_level"
        assert page.evaluate("lastArgs") == [44,40]
        page.evaluate("BudsApp.navigateTo('home')")
    if scenario == "switch":
        page.emulate_media(reduced_motion="reduce")
        page.evaluate("""__budsUpdate({connected:true,vendor:true,airControls:true,missing:null,
            profileSession:1,deviceName:"realme Buds Air8",outputName:"realme Buds Air8",
            productId:0x066812,budColor:"white",battery:{left:100,right:100,case:40}})""")
        assert page.locator("#connection-card").is_visible()
        assert page.locator("#connection-card").evaluate("""el => el.getBoundingClientRect().right <=
            document.getElementById('device-picker').getBoundingClientRect().left""")
        page.evaluate("""__budsUpdate({connected:false,vendor:false,airControls:false,missing:"pairing",
            profileSession:2,deviceName:"realme Buds Air 7 Pro",outputName:"",productId:null,budColor:"black"})""")
        expect(page.locator("#topbar-title")).to_have_text("realme Buds Air8")
        assert page.locator("html").get_attribute("data-finish") == "white"
        assert page.locator("#home-avg-val").inner_text() == "Disconnected"
        assert page.locator("#connection-card").is_hidden()
        page.evaluate("""__budsUpdate({connected:true,standard:true,candidate:true,missing:null,
            profileSession:3,outputName:"realme Buds Air 7 Pro",budColor:"green",battery:{case:90}})""")
        assert page.locator("#home-lanes").is_hidden()
        assert not page.locator("#meter-case .on").count()
        assert page.locator("html").get_attribute("data-finish") == "green"
        page.evaluate("""__budsUpdate({vendor:true,airControls:true,standard:false,productId:0x064c12,
            battery:{left:85,right:75,case:90}})""")
        assert page.locator("#home-lanes").is_visible()
        assert page.locator("#meter-case .on").count() == 46
        assert page.locator("#topbar-title").text_content() == "realme Buds Air 7 Pro"
    if scenario == "pairing":
        page.evaluate('__budsUpdate({missing:"pairing"})')
        page.wait_for_timeout(1600)
        assert page.locator("#home-fix").is_visible()
        page.evaluate('__budsUpdate({missing:null, connected:true, standard:true, candidate:true, vendor:false, outputId:8})')
        assert page.locator("#media-panel").is_hidden()
        assert page.locator("#home-stage.is-searching").is_visible()
        page.wait_for_timeout(1200)
        assert page.locator("#home-stage .orb").count() == 1
        assert page.locator("#home-stage .orb.painted").get_attribute("data-design") == "silk"
        assert page.locator("#home-lanes").is_hidden()
        assert page.locator("#home-avg-val").inner_text() == "Connecting…"
        page.evaluate('__budsUpdate({mediaVolume:7})')
        page.locator("#home-action").wait_for(state="visible", timeout=15000)
        assert page.locator("#topbar-status-text").inner_text() == "Android audio"
    if scenario == "beta":
        page.emulate_media(reduced_motion="reduce")
        page.evaluate("""__budsUpdate({connected:true,standard:true,outputId:4,profileSession:41,
           missing:null,outputName:'Bluetooth',ambientScene:0,phoneTrim:Array(10).fill(1),earStrength:[100,100],
           sleepSeconds:0,dailyProfiles:[null,null,null],connectionCard:false});
           BudsApp.navigateTo('noise_control')""")
        page.locator("#ambient-choice").select_option("4")
        page.locator("#mix-layer").select_option("5")
        page.locator("#mix-background").check()
        page.locator("#ambient-play").click()
        assert page.evaluate("[lastCall,lastArgs]") == ["ambient",[41,4,True,5,35]]
        page.locator("#translate-tools summary").click()
        page.locator("#lang-get").click()
        assert page.evaluate("[lastCall,lastArgs]") == ["offline_translation",["en","hi","",True]]
        page.evaluate("receiveTranslation('Ready')")
        page.locator("#translate-text").fill("hello")
        page.locator("#lang-run").click()
        assert page.evaluate("lastArgs") == ["en","hi","hello",False]
        page.evaluate("receiveTranslation('नमस्ते')")
        assert page.locator("#lang-result").text_content()=="नमस्ते"
        page.locator("#daily summary").click()
        page.locator("#daily-name").fill("Overnight")
        page.locator("#daily-start").fill("22:00")
        page.locator("#daily-end").fill("06:00")
        page.locator("#daily-anc").select_option("OFF")
        page.locator("#daily-save").click()
        assert page.evaluate("lastCall")=="daily"
        assert page.evaluate("JSON.parse(lastArgs[2])")==dict(name="Overnight",start=1320,end=360,trim=[1]*10,noise="OFF")
        page.evaluate("""__budsUpdate({standard:false,vendor:true,battery:{left:32,right:66,charging_left:true},
             dischargeRate:[0,9],chargeMinutes:[18,null,null],runtimeTrend:[null,-6]});
             BudsApp.navigateTo('listening')""")
        assert "18 min" in page.locator("#beta-readings").text_content()
        assert "-6%" in page.locator("#beta-readings").text_content()
        page.evaluate("BudsApp.navigateTo('app_settings')")
        page.locator("#portable summary").click()
        page.locator("#save-all").click()
        assert page.evaluate("lastCall")=="save_all"
        page.evaluate("BudsApp.navigateTo('home')")
    if scenario == "tools":
        page.emulate_media(reduced_motion="reduce")
        page.evaluate("""__budsUpdate({connected:false,missing:'pairing',waveMotion:false});
            BudsApp.navigateTo('app_settings')""")
        page.locator("#home-motion").select_option("wave")
        assert page.evaluate("[lastCall,lastArgs]") == ["set_option", ["waveMotion",True]]
        page.evaluate("BudsApp.navigateTo('home')")
        expect(page.locator("#silk")).to_have_attribute("data-design","wave")
        still = page.evaluate("document.querySelector('#silk').toDataURL()")
        page.wait_for_timeout(250)
        assert page.evaluate("document.querySelector('#silk').toDataURL()") == still
        page.evaluate("""__budsUpdate({connected:true,standard:true,outputId:4,profileSession:27,
            missing:null,outputName:"Air 7 Pro",ambientScene:0}); BudsApp.navigateTo('noise_control')""")
        page.locator("#ambient-choice").select_option("2")
        page.locator("#ambient-play").click()
        assert page.evaluate("[lastCall,lastArgs]") == ["ambient",[27,2]]
        page.evaluate("__budsUpdate({ambientScene:2})")
        assert page.locator("#ambient-choice").is_disabled()
        page.locator("#ambient-play").click()
        assert page.evaluate("lastArgs") == [27,0]
        page.evaluate("__budsUpdate({ambientScene:0,connected:false,outputId:-1})")
        assert page.locator("#ambient-panel").is_hidden()
        page.locator("#translate-tools summary").click()
        page.locator("#translate-text").fill("  Hello नमस्ते  ")
        page.locator("#translate-go").click()
        assert page.evaluate("[lastCall,lastArgs]") == ["translate",["Hello नमस्ते"]]
        page.evaluate("BudsApp.navigateTo('home')")
    if scenario == "automation":
        page.emulate_media(reduced_motion="reduce")
        page.evaluate("""__budsUpdate({connected:true, standard:true, missing:null, vendor:false,
            outputId:8, outputName:"iQOO TWS 1e", connectionCard:false, profileSession:25,
            sleepSeconds:0, breakMinutes:0, autoSound:false, autoGame:false, gameMode:null,
            background:false, alertsAllowed:false}); BudsApp.navigateTo('noise_control')""")
        assert page.locator("#session-panel").is_visible()
        assert page.locator("#auto-game-row").is_hidden()
        assert page.locator("#sleep-select").evaluate("el=>getComputedStyle(el).color === getComputedStyle(document.body).color")
        page.locator("#sleep-select").select_option("15")
        assert page.evaluate("[lastCall, lastArgs]") == ["automation",[25,"sleep",15]]
        page.evaluate("__budsUpdate({sleepSeconds:895})")
        assert "remaining" in page.locator("#sleep-clock").inner_text()
        page.locator("#sleep-select").select_option("0")
        assert page.evaluate("lastArgs") == [25,"sleep",0]
        page.locator("#break-select").select_option("45")
        assert page.evaluate("lastArgs") == [25,"break_minutes",45]
        page.evaluate("__budsUpdate({sleepSeconds:0,breakMinutes:45})")
        assert page.locator("#allow-breaks").is_visible()
        page.locator("#auto-sound").click(timeout=6000)
        assert page.evaluate("lastArgs") == [25,"auto_sound",1]
        page.evaluate("""__budsUpdate({standard:false, vendor:true, productId:0x064c12,hasAnc:true,
            autoSound:true,autoTone:"Gaming",gameMode:false,airControls:true,alertsAllowed:true})""")
        assert page.locator("#allow-breaks").is_hidden()
        assert "Gaming" in page.locator("#auto-sound-hint").inner_text()
        page.locator("#auto-game").click(timeout=6000)
        assert page.evaluate("lastArgs") == [25,"auto_game",1]
        page.evaluate("__budsUpdate({connected:false,outputId:-1,profileSession:26})")
        assert page.locator("#session-panel").is_hidden()
        page.evaluate("BudsApp.navigateTo('home')")
    if scenario == "dock":
        page.evaluate("""__budsUpdate({connected:true,standard:false,vendor:true,hasAnc:true,
            profileSession:24,productId:0x064c12,airControls:true,connectionCard:false,missing:null,
            outputId:4,phoneTrim:Array(10).fill(0),earStrength:[100,100],hearingOn:true,
            hearing:{left:Array(6).fill(1),right:Array(6).fill(2)},trimOn:false})""")
        home = page.locator(".nav-home").bounding_box()
        eq = page.locator('.nav-pill [data-page="equalizer"]').bounding_box()
        y = home["y"] + 24
        page.mouse.move(home["x"] + home["width"]/2, y)
        page.mouse.down()
        page.mouse.move(eq["x"] + eq["width"]/2, y, steps=6)
        lens = page.locator("#nav-glide").bounding_box()
        assert abs(lens["x"]+lens["width"]/2-eq["x"]-eq["width"]/2)<2
        assert page.locator(".scrubbing .preview").get_attribute("data-page") == "equalizer"
        assert page.locator("#page-home").is_visible()
        page.mouse.up()
        expect(page.locator("#page-equalizer")).to_be_visible()
        page.locator("#trim-presets button",has_text="Gaming").click(timeout=6000)
        assert page.evaluate("lastCall") == "phone_tuning"
        assert page.evaluate("lastArgs") == [24,[-3,-2,-1,0,0,1,3,2,1,0],True,100,100]
        page.locator("#trim-details summary").click(timeout=5000)
        assert page.locator("#trim-sliders input").count() == 10
        page.locator("#trim-sliders input").first.press("ArrowRight")
        assert page.evaluate("lastArgs[1][0]") == -2.5
        page.locator("#ear-sliders input").first.press("ArrowLeft")
        assert page.evaluate("lastArgs.slice(-2)") == [95,100]
        page.evaluate("__budsUpdate({eqStatus:'refused'})")
        assert "blocked" in page.locator("#trim-status").inner_text()
        page.evaluate("BudsApp.navigateTo('home')")
    if scenario == "dashboard":
        page.set_viewport_size({"width": 320, "height": 720})
        page.evaluate("""__budsUpdate({missing:null, connected:true, standard:true, vendor:false,
            candidate:true, controlRecovery:true, outputId:8, outputName:"realme Buds Air 7 Pro",
            outputs:[{id:8, name:"realme Buds Air 7 Pro", kind:"air7pro", transport:"A2DP"},
                     {id:9, name:"iQOO TWS 1e", kind:"buds", transport:"A2DP"}],
            pairedOutputs:[{key:7, name:"Speaker <b>office</b>", kind:"speaker"}]})""")
        assert page.locator(".nav-pill .nav-item:visible").count() == 4
        assert page.locator("#monitor").is_hidden()
        page.locator("#device-picker").click(timeout=5000)
        assert page.locator("#monitor-audio").inner_text() == "Audio connected"
        assert page.locator("#monitor-controls").inner_text() == "Retrying controls"
        assert page.locator(".device-card").count() == 2
        assert page.locator("#monitor").evaluate("el => el.getBoundingClientRect().right <= innerWidth")
        assert page.locator("#paired-cards b").count() == 0
        page.locator("#device-cards .device-card:not(.selected) .device-heading").click(timeout=5000)
        assert page.evaluate("[lastCall,lastArgs]") == ["output_select", [9]]
        page.locator("#paired-cards button.row").click(timeout=5000)
        assert page.evaluate("[lastCall,lastArgs]") == ["connect_paired", [7]]
        page.evaluate("__budsUpdate({controlsPaused:true})")
        assert page.locator("#monitor-controls").inner_text() == "Controls paused"
        page.emulate_media(reduced_motion="reduce")
        page.evaluate("""__budsUpdate({standard:false,vendor:true,hasAnc:true,airControls:true,
            connectionCard:false,controlsPaused:false,controlRecovery:false,productId:0x064c12,
            battery:{left:0,right:78,case:null}})""")
        assert page.locator(".nav-pill .nav-item:visible").count() == 5
        assert page.locator(".device-level strong").all_text_contents() == ["0%", "78%"]
        assert page.locator(".device-track.low").count() == 1
        page.evaluate("BudsApp.navigateTo('home')")
        for tab in ("device_controls", "equalizer", "home"):
            item = page.locator('.nav-pill [data-page="' + tab + '"]')
            item.click(timeout=5000)
            assert item.get_attribute("aria-current") == "page"
            assert item.evaluate("""b => {
                const rect = b.getBoundingClientRect();
                const slider = document.getElementById("nav-glide").getBoundingClientRect();
                return Math.abs(rect.x-slider.x)<1 && rect.width>=44 && rect.height>=44;
            }""")
        page.evaluate("__budsUpdate({connected:false,vendor:false,hasAnc:false,outputId:-1,outputs:[],pairedOutputs:[]})")
        assert page.locator(".device-level").count() == 0
        page.locator("#device-picker").click(timeout=5000)
        assert page.locator("#monitor-audio").inner_text() == "Audio offline"
        assert page.locator("#page-devices").is_visible()
        page.evaluate("BudsApp.navigateTo('home')")
    if scenario == "reconnect":
        for verified in (True, False, True):
            page.evaluate("""verified => window.__budsUpdate({
                connected:true, missing:null, outputId:8, candidate:true,
                standard:!verified, vendor:verified, airControls:verified, hasAnc:verified,
                productId: verified ? 0x064c12 : null,
                battery:{left:verified ? 100 : null, right:verified ? 100 : null, case:null},
                outputName:"realme Buds Air 7 Pro", outputKind:"Bluetooth · A2DP"
            })""", verified)
            assert page.locator("#media-panel").is_hidden()
            assert page.locator("#home-stage").is_visible()
            if page.locator("#connection-card").is_visible():
                page.locator("#connection-close").click()
            assert page.locator("#topbar-status-text").inner_text() == ("Connected" if verified else "Connecting…")
            if verified:
                assert page.locator("#monitor-controls").inner_text() == "Controls ready"
                page.evaluate("BudsApp.navigateTo('app_settings')")
                assert "Tap Test" in page.locator("#connection-hint").inner_text()
                page.locator("#check-link").click(timeout=6000)
                assert page.evaluate("window.lastCall") == "check_link"
                page.evaluate("__budsUpdate({checkingLink:true})")
                assert page.locator("#copy-connection").is_disabled()
                page.evaluate("__budsUpdate({checkingLink:false, linkReport:'Firmware · 42 ms'})")
                assert "test results" in page.locator("#connection-hint").inner_text()
                assert page.locator("#link-report").inner_text() == "Firmware · 42 ms"
                page.locator("#copy-connection").click(timeout=6000)
                assert page.evaluate("window.lastCall") == "copy_connection"
                page.evaluate("__budsUpdate({linkReport:null}); BudsApp.navigateTo('home')")
            if not verified:
                page.evaluate("__budsUpdate({controlRecovery:true})")
                assert page.locator("#topbar-status-text").inner_text() == "Android audio"
                assert page.locator("#media-panel").is_hidden()
                page.locator("#device-picker").click(timeout=5000)
                assert page.locator("#control-pause").is_visible()
                assert page.locator("#resume-controls").is_hidden()
                page.evaluate("__budsUpdate({controlsPaused:true})")
                page.locator("#resume-controls").click(timeout=5000)
                assert page.evaluate("window.lastCall") == "reconnect"
                page.evaluate("__budsUpdate({controlsPaused:false,controlRecovery:false})")
                page.evaluate("BudsApp.navigateTo('app_settings')")
                page.locator("#copy-connection").click(timeout=4000)
                assert page.evaluate("window.lastCall") == "copy_connection"
                page.evaluate("BudsApp.navigateTo('home')")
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
