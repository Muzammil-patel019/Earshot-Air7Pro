// Android media controls and capability-based visibility. Never invent a device battery.
(() => {
  const app = window.BudsApp;
  const { $, state, api } = app;
  $("copy-connection").onclick = async () => {
    if (await api()?.copy_connection()) app.showToast("Bluetooth report copied");
  };
  $("resume-controls").onclick = $("retry-btn").onclick = () => { api()?.reconnect(); app.showToast("Checking for device controls…"); };
  $("allow-nearby").onclick = () => api()?.fix("permission");
  $("open-bt").onclick = () => api()?.open_bluetooth();
  $("launch-link").onclick = () => api()?.realme_link();
  $("output-choice").onchange = e => api()?.output_select(Number(e.target.value));
  $("battery-read").onclick = async () => {
    if (!(await api()?.standard_battery())) app.showToast("Battery Service unavailable. Check Nearby devices access.");
  };
  document.querySelectorAll("[data-media]").forEach(b => b.onclick = async () => {
    if (!(await api()?.media_key(b.dataset.media))) app.showToast("No Bluetooth media output available.");
  });
  const channels = document.querySelectorAll("[data-channel]");
  for (const button of channels) button.onclick = async () => {
    channels.forEach(b => b.disabled = true);
    button.classList.add("btn-solid");
    const ok = await api()?.check_channel(button.dataset.channel === "right");
    button.classList.remove("btn-solid");
    channels.forEach(b => b.disabled = false);
    if (!ok) app.showToast("Pause playback and check your audio output and volume.");
  };
  let previous = "";
  let until = 0;
  function clock() {
    const seconds = Math.max(0,Math.ceil((until-Date.now())/1000));
    $("sleep-clock").textContent = !until ? "Off" : !seconds ? "Finishing…" :
      Math.floor(seconds/60) + ":" + String(seconds%60).padStart(2,"0") + " remaining";
  }
  setInterval(() => {
    if (until && state.page === "noise_control") clock();
  },1000);
  async function configure(name, value) {
    const route = state.profileSession;
    if (!await api()?.automation(route,name,Number(value)) && route === state.profileSession) {
      renderSession();
      app.showToast("Couldn’t change automation. Check the device connection.");
    }
  }
  $("sleep-select").onchange = e => configure("sleep", e.target.value);
  $("break-select").onchange = e => configure("break_minutes", e.target.value);
  $("auto-sound").onclick = () => configure("auto_sound", !state.autoSound);
  $("auto-game").onclick = () => configure("auto_game", !state.autoGame);
  $("allow-breaks").onclick = () => api()?.alert_settings();
  function renderSession() {
    const s = state;
    $("session-panel").hidden = !s.connected || s.outputId < 0 || s.sleepSeconds == null;
    if ($("session-panel").hidden) { until = 0; return; }
    until = s.sleepSeconds > 0 ? Date.now() + s.sleepSeconds*1000 : 0;
    clock();
    const select = $("sleep-select");
    if (until && !select.querySelector('[value="-1"]')) select.add(new Option("Running","-1",false,false),0);
    const running = select.querySelector('[value="-1"]');
    if (running) { running.disabled = true; running.hidden = true; }
    select.value = until ? "-1" : "0";
    $("break-select").value = String(s.breakMinutes || 0);
    $("allow-breaks").hidden = !s.breakMinutes || s.alertsAllowed !== false;
    $("session-background").hidden = s.background !== false;
    app.setSwitch("auto-sound",s.autoSound);
    app.setSwitch("auto-game",s.autoGame);
    $("auto-sound-hint").textContent = !s.autoSound ? "Use saved settings" :
      s.autoTone ? s.autoTone + (s.eqStatus === "refused" ? " · Phone effects blocked" : " · Detected") :
      "Waiting for tagged playback";
    $("auto-game-row").hidden = s.gameMode == null && !s.autoGame;
    $("auto-game-hint").textContent = s.gameFailed ? "Couldn’t verify the change. Check Game mode below." :
      s.gameMode == null ? "Waiting for earbud controls" :
      s.gameOwned ? "Low latency enabled by Earshot" :
      "Switches earbud latency for game audio. Manual changes turn automation off.";
  }
  $("ambient-play").onclick = async () => {
    const scene = state.ambientScene ? 0 : Number($("ambient-choice").value);
    const options = scene && ($("mix-background").checked || Number($("mix-layer").value))
      ? [$("mix-background").checked, Number($("mix-layer").value), Number($("mix-slider").value)] : [];
    if (!await api()?.ambient(state.profileSession, scene, ...options))
      app.showToast("Pause other audio and check Bluetooth and media volume.");
  };
  $("translate-text").oninput = () => {
    $("translate-go").textContent = $("translate-text").value.trim() ? "Translate phrase" : "Open Google Translate";
  };
  $("translate-go").onclick = async () => {
    if (!await api()?.translate($("translate-text").value.trim()))
      app.showToast("Install Google Translate or a compatible translator.");
  };
  app.renderAudio = () => {
    const playing = !!state.ambientScene;
    $("ambient-panel").hidden = !playing && (!state.connected || !(state.outputId >= 0));
    $("ambient-choice").disabled = $("mix-background").disabled = playing;
    if (playing) $("ambient-choice").value = String(state.ambientScene);
    $("ambient-play").textContent = playing ? "Stop sound" : "Play sound";
    $("ambient-status").textContent = playing ? "Playing on " + state.outputName :
      state.ambientError ? "Playback interrupted. Check the audio output." : "Offline sounds";
    renderSession();
    const s=state, basic=!!s.standard, pro=s.productId===0x064c12;
    const verified=!!(s.hasAnc ?? pro);
    document.body.classList.toggle("basic", basic);
    document.body.classList.toggle("checking-profile", !!app.checkingProfile);
    document.body.classList.toggle("other-model",!!s.connected && !basic && !s.airControls && !pro);
    document.body.classList.toggle("no-gestures",s.connected && s.airControls===false);
    $("control-pause").hidden=!(basic && (s.controlRecovery || s.controlsPaused) && !s.missing);
    $("resume-controls").hidden=!s.controlsPaused;
    $("control-title").textContent=s.controlsPaused ? "Earbud controls paused" : "Restoring earbud controls";
    $("control-note").textContent=s.controlsPaused
      ? "The control link dropped three times. Close other earbud apps and try again."
      : "Android audio is connected. Playback and volume are still available.";
    $("retry-profile").hidden=!(basic && (s.vendor || s.candidate || s.controlsPaused) && !s.missing);
    $("retry-note").textContent=s.productId ? "Unrecognized product ID " + s.productId.toString(16).toUpperCase().padStart(6,"0") : "Close other earbud apps, then retry if advanced controls do not appear.";
    $("permission-row").hidden=s.missing!=="permission";
    $("btn-add-tile").closest(".row").hidden=basic;
    $("btn-add-widget").closest(".row").hidden=basic;
    $("alerts-title").hidden=basic;
    $("alerts-title").nextElementSibling.hidden=basic;
    $("nc-strength-wrap").hidden=s.productId===0x200005;
    $("media-panel").hidden=!s.connected;
    $("battery-read").closest(".row").hidden=!basic;
    $("output-title").textContent=s.outputName || "Connect your earbuds";
    $("output-note").textContent=basic ? "Android controls available. Advanced controls require a compatible firmware profile." :
      verified ? "Device controls available over Bluetooth" : "Use Android to pair or switch audio outputs";
    $("audio-device").textContent=s.outputName || "Wireless audio";
    $("audio-kind").textContent=s.outputKind || "Bluetooth audio";
    const rows=s.outputs || [], signature=JSON.stringify(rows);
    $("channel-row").hidden = !(s.outputId >= 0);
    $("output-picker").hidden=rows.length < 2;
    if (signature!==previous) {
      $("output-choice").replaceChildren(...rows.map(r=>new Option(r.name,String(r.id))));
      previous=signature;
    }
    $("output-choice").value=String(s.outputId);
    $("media-volume").textContent="Media volume · "+(s.mediaVolume??0)+" / "+(s.mediaMax??0);
    $("media-progress").value=s.mediaMax ? s.mediaVolume*100/s.mediaMax : 0;
    document.querySelector("#phone-sound [data-channel]").closest(".row").hidden=!(s.outputId >= 0);
    $("phone-sound").hidden=verified;
    $("sec-anc").hidden=$("device-effects").hidden=!verified;
    const controls = verified && (s.airControls || s.inEar!=null || s.findPhone!=null || s.autoAnswer!=null);
    $("nav-controls").hidden=!controls;
    $("nav-glide").style.setProperty("--items",controls ? 5 : 4);
    $("battery-read").disabled=!!s.readingBattery;
    const reported = [["L",s.battery?.left],["R",s.battery?.right],["Case",s.battery?.case]].filter(([,pct])=>pct!=null);
    $("media-battery").textContent=s.readingBattery ? "Checking…" : (s.vendor && reported.length ? reported.map(([part,pct])=>part+" "+pct+"%").join(" · ") : s.standardBattery || "Requires Bluetooth Battery Service");
    $("model-label").textContent=pro ? "Air 7 Pro · RMA2407" : verified ? s.hardwareName : "Device profile";
    if (basic) $("profile-detail").textContent=(s.vendor ? "Unrecognized device. " : "") + "Playback, media volume, EQ and hearing profile. Enable Stay connected for background playback estimates where Android allows.";
    $("vendor-link").hidden=!(pro || /realme/i.test(s.outputName||""));
    $("pro-slide").hidden=!pro;
    $("profile-check").closest(".row").hidden=!s.connected;
    document.querySelector('#page-app_settings [data-goto="color"]').hidden=!!s.connected && !app.isAir(s) && !pro;
    document.querySelector('[data-goto="connections"]').hidden=basic || s.productId===0x200005;
    if (s.hasAnc!=null) {
      for (const [id,key] of [["sw-in-ear","inEar"],["sw-vol-enhancer","volumeEnhancer"],["sw-spatial","spatialAudio"],["sw-game-mode","gameMode"],["sw-hi-res","hiRes"]])
        $(id).closest(".row").hidden=s.connected && (!verified || s[key]==null || (id==="sw-vol-enhancer" && s.productId===0x066812));
      $("sec-anc").inert=!verified;
    }
    if ((!controls && s.page==="device_controls") || (basic && s.page==="connections")) app.navigateTo("home");
  };
})();
