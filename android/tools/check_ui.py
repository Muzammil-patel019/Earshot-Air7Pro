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
        window.webglAttempts = [];
        const getContext = HTMLCanvasElement.prototype.getContext;
        HTMLCanvasElement.prototype.getContext = function(type, ...params) {
          if (type === "webgl") {
            webglAttempts.push(this.id);
            if (window.noGPU) throw new Error("WebGL unavailable");
          }
          return getContext.call(this, type, ...params);
        };
        window.EarshotAndroid = {call(id, op, args) {
          calls.push([op,...JSON.parse(args)]);
          queueMicrotask(() => window.__answer(id, true));
        }};""")
    url = 'http://127.0.0.1:%d/' % server.server_port
    # The WebView sends a native state patch first. 3D can start only after that UI frame.
    for suffix in ('?flat', ''):
        page.goto(url + suffix)
        page.emulate_media(reduced_motion='no-preference')
        page.evaluate("""delete Element.prototype.checkVisibility;
            window.noGPU = true; __budsUpdate({
            connected:false, welcomed:false, missing:'permission', hasAnc:false, outputId:-1
        })""")
        assert page.evaluate("window.__earshotStarted === true && webglAttempts.length === 0")
        page.evaluate("__enableModels()")
        page.wait_for_timeout(450)
        assert page.locator('#welcome-modal.open').is_visible()
        assert page.locator('.welcome-stills').is_visible()
        if suffix:
            page.screenshot(path='without-3d.png')
        attempts = page.evaluate("webglAttempts.length")
        assert attempts == 0 if suffix else attempts > 0
        page.locator('#welcome-skip').click()
        page.locator('#device-picker').click()
        assert page.is_visible('#device-fix')
        page.locator('#btn-back').click()
        assert page.is_visible('#page-home')
        assert not errors, errors
    page.emulate_media(reduced_motion=os.getenv('MOTION', 'reduce'))
    page.goto(url)
    page.evaluate("""__budsUpdate({
        productId:0x064c12, connected:true, vendor:true, hasAnc:true, airControls:true,
        battery:{left:76,right:90,case:88}, outputName:"realme Buds Air 7 Pro",
        outputs:[{id:2,name:"realme Buds Air 7 Pro",kind:"air7pro",transport:"A2DP"},
                 {id:3,name:"iQOO TWS 1e",kind:"buds",transport:"A2DP"}],
        pairedOutputs:[{key:42,name:"realme Buds Wireless 5 ANC",kind:"neckband"}],
        outputId:2, standard:false, abilities:{eq:true,ring:true}, ancMode:"ANC_SMART",
        hardwareEq:4, devicePresets:[{id:4,name:"Late night",gains:[1,2,0,-1,0,1],selected:true},
          {id:5,name:"Office",gains:[0,1,0,0,0,0],selected:false}],
        firmware:{left:"1.0"}, dynamicBass:true, findPhone:false, wornLeft:true,wornRight:false,
        touchSide:2,touchType:3,touchAction:6, fitAvailable:true, factoryAvailable:true
    })""")

    assert page.evaluate("window.__earshotStarted === true && webglAttempts.length === 0")
    page.evaluate("__enableModels()")

    def view(name, delay=850):
        page.evaluate('(p)=>BudsApp.navigateTo(p)', name)
        page.wait_for_timeout(delay)
        assert not errors, errors
        page.screenshot(path=name+'-page.png')

    page.wait_for_timeout(1400)
    page.screenshot(path='home.png')
    dock = page.locator('.bar .nav-item:visible')
    assert [item.get_attribute('aria-label') for item in dock.all()] == [
        'Home','Stats','Sound','Equalizer','Controls']
    assert page.evaluate("webglAttempts") == ['home-buds']
    page.locator('#device-picker').click()
    page.wait_for_timeout(750)
    assert page.locator('.device-card').count() == 2
    assert page.locator('#paired-cards .row').count() == 1
    assert page.is_visible('#add-device')
    assert page.inner_text('#device-battery') == 'L 76% · R 90% · Case 88%'
    page.screenshot(path='devices.png')
    page.evaluate("BudsApp.applyTheme({mode:'Light'})")
    page.set_viewport_size({'width':320,'height':700})
    page.wait_for_timeout(500)
    page.screenshot(path='devices-small.png')
    assert page.evaluate('document.querySelector("#page-devices").scrollWidth <= 320')
    assert page.evaluate("""[...document.querySelectorAll('.bar button')].every(el =>
        el.offsetWidth >= 44 && el.getBoundingClientRect().right <= 320)""")
    page.evaluate("BudsApp.applyTheme({mode:'Dark'})")
    page.set_viewport_size({'width':393,'height':852})
    page.locator('.device-mode[data-mode=OFF]').click()
    assert page.evaluate("calls.at(-1)") == ['set_anc_mode','OFF']
    assert page.get_attribute('.device-mode[data-mode=OFF]','aria-pressed') == 'true'
    page.locator('.device-mode[data-mode=ANC]').click()
    assert page.evaluate("calls.at(-1)") == ['set_anc_mode','ANC_SMART']
    page.locator('.device-card:not(.selected) .device-heading').click()
    assert page.evaluate("calls.at(-1)") == ['output_select',3]
    page.locator('#paired-cards .row').click()
    assert page.evaluate("calls.at(-1)") == ['connect_paired',42]
    page.locator('#route-picker').click()
    assert page.evaluate("calls.at(-1)") == ['switch_playback']
    page.locator('.device-shortcuts button').first.click()
    assert page.locator('#page-device_controls').is_visible()
    page.locator('.bar [data-page=noise_control]').click()
    assert page.is_visible('#page-noise_control')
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
    page.evaluate("""__budsUpdate({standard:true,deviceName:"iQOO TWS 1e",outputName:"iQOO TWS 1e",vendor:false,hasAnc:false,
        outputs:[{id:3,name:"iQOO TWS 1e",kind:"buds",transport:"A2DP"}], outputId:3,
        pairedOutputs:[{key:23,name:"realme Buds Air 7 Pro",kind:"air7pro"}],
        outputKind:"Bluetooth · A2DP",productId:null,devicePresets:null,standardBattery:"85% · 82%",battery:{},
        mediaVolume:5,mediaMax:15,fitAvailable:false,factoryAvailable:false,abilities:{}})""")
    view('home')
    assert page.locator('#media-panel').is_hidden()
    view('noise_control')
    assert page.locator('#media-panel').is_visible()
    assert page.inner_text('#media-battery') == '85% · 82%'
    assert not page.locator('#stored-row').is_visible()
    view("app_settings")
    page.locator("#tone-right").click()
    assert page.evaluate("calls.at(-1)") == ["check_channel", True]
    assert not page.locator("#link-row").is_visible()
    view('devices')
    assert page.is_visible('#paired-cards .row')
    assert not page.locator('.device-mode').count()
    assert page.is_visible('.nav-home.active') and not page.is_visible('#nav-controls')
    assert 'realme Buds Air 7 Pro' in page.inner_text('#paired-cards')
    page.locator('#paired-cards .row').click()
    assert page.evaluate("calls.at(-1)") == ['connect_paired',23]
    page.locator('#refresh-outputs').click()
    assert page.evaluate("calls.at(-1)") == ['refresh_outputs']
    # A second output joins while the current selection stays unchanged.
    page.evaluate('''__budsUpdate({outputs:[...BudsApp.state.outputs,
        {id:8, name:'realme Buds Air 7 Pro',kind:'air7pro',transport:'LE Audio'}],pairedOutputs:[]})''')
    assert page.locator('.device-card').count() == 2
    assert 'iQOO TWS 1e' in page.inner_text('.device-card.selected')
    assert not page.is_visible('#paired-group')
    page.locator('.device-card:not(.selected) .device-heading').click()
    assert page.evaluate("calls.at(-1)") == ['output_select',8]
    page.locator('#add-device').click()
    assert page.evaluate("calls.at(-1)") == ['open_bluetooth']
    view('noise_control')
    assert page.is_visible('#phone-sound') and not page.is_visible('#sec-anc')
    page.locator('#phone-sound [data-channel=left]').click()
    assert page.evaluate("calls.at(-1)") == ['check_channel', False]
    page.locator('#phone-sound [data-goto=devices]').click()
    page.evaluate('__budsUpdate({missing:"permission",pairedOutputs:[]})')
    assert page.is_visible('#device-fix') and page.is_visible('.device-card')
    page.locator('#device-fix').click()
    assert page.evaluate("calls.at(-1)") == ["fix","permission"]
    page.evaluate('__budsUpdate({outputs:[],outputId:-1,connected:false,standard:false,missing:"pairing"})')
    assert page.is_visible("#device-message") and not page.is_visible("#route-picker")
    page.evaluate('__budsUpdate({missing:"bluetooth"})')
    page.locator('#device-fix').click()
    assert page.evaluate("calls.at(-1)") == ["fix","bluetooth"]
    page.evaluate('__budsUpdate({missing:"pairing"})')
    page.evaluate("""__budsUpdate({pairedOutputs:[{key:11,name:'<i>Bluetooth</i> long name',kind:'buds'}]})""")
    assert not page.locator('#paired-cards i').count()
    assert not page.is_visible('#device-message') and page.is_visible('#paired-cards')
    page.set_viewport_size({'width':320, 'height':650})
    assert page.evaluate('document.querySelector("#page-devices").scrollWidth <= 320')
    assert dock.count() == 4
    assert not errors, errors
    browser.close()
server.shutdown()
print('Web UI checks passed')
