(() => {
  const app = window.BudsApp;
  const {
    $,
    prefersReducedMotion,
    api,
    state,
    applyTheme,
    addTabKeys,
    GESTURE_LABELS,
    GESTURE_OPTIONS,
    ANC_CYCLE_BITS,
    COLORS,
    colorOf,
    renderColor,
    renderListening,
    renderShare,
    renderUpdate,
    renderHearing,
    renderSync,
    renderWelcome,
    renderLastSeen,
    createSelect,
    buildEqualizerUI,
    renderEqualizer,
    springTo,
    rollNumber,
    swapWords,
    makeRuler,
    makeBuds,
    makeNoise,
    onScreen,
  } = app;

  function setSwitch(id, on) {
    const sw = $(id);
    if (sw.classList.contains("on") === !!on) return;
    sw.classList.toggle("on", !!on);
    sw.setAttribute("aria-checked", String(!!on));
    if (sw.checkVisibility && !sw.checkVisibility()) return;
    sw.classList.remove("moved");
    void sw.offsetWidth;
    sw.classList.add("moved"); // the thumb stretches on its way across
    sw.onanimationend = () => sw.classList.remove("moved");
  }

  function setSegment(segId, thumbId, isSelected) {
    document.querySelectorAll(`#${segId} .segmented-btn`).forEach((b, i) => {
      const sel = isSelected(b.dataset);
      b.classList.toggle("active", sel);
      b.setAttribute("aria-selected", String(sel));
      if (sel) $(thumbId).style.transform = `translate3d(${i * 100}%, 0, 0)`;
    });
  }

  // Shows a change at once, then puts back the last accepted value if the earbuds didn't get it.
  const pendingSettings = {};
  Object.assign(app, { setSwitch, setSegment, sendSetting, selectAncMode, renderDetails, renderConnectionHeader });

  function sendSetting(key, next, render, call) {
    if (!state.connected) {
      render();
      app.showToast("Connect your earbuds first.");
      return;
    }
    const p = (pendingSettings[key] ??= { accepted: state[key], seq: 0 });
    const seq = ++p.seq;
    state[key] = next;
    render();
    const settle = (ok) => {
      if (ok !== false) p.accepted = next;
      if (seq !== p.seq) return;
      delete pendingSettings[key];
      if (ok === false) {
        state[key] = p.accepted;
        render();
        app.showToast("Couldn't update. Try again.");
      }
    };
    Promise.resolve(call()).then(settle, () => settle(false));
  }

  // Home

  const TICKS = 51; // one per 2%
  const LOW = 20;
  const laneTicks = {};

  ["left", "right", "case"].forEach((slot) => {
    laneTicks[slot] = Array.from({ length: TICKS }, (_, i) => {
      const t = document.createElement("i");
      t.style.setProperty("--w", i);
      if (i % 25 === 0) t.className = "major";
      $(`meter-${slot}`).appendChild(t);
      return t;
    });
  });

  function formatMinutes(minutes) {
    if (minutes == null) return "";
    if (minutes < 10) return "Under 10 min";
    const rounded = Math.round(minutes / 5) * 5;
    if (rounded < 60) return `${rounded} min`;
    const rest = rounded % 60;
    return `${Math.floor(rounded / 60)}h${rest ? `\u2009${rest}m` : ""}`;
  }

  // Small changes in the time estimate wait 30 seconds, so the number doesn't flicker.
  const shownEst = {};
  function steadyMinutes(key, mins) {
    const prev = shownEst[key];
    if (
      mins != null &&
      prev?.mins != null &&
      Math.abs(mins - prev.mins) < 20 &&
      mins < 10 === prev.mins < 10 &&
      Date.now() - prev.at < 30000
    )
      return prev.mins;
    shownEst[key] = { mins, at: Date.now() };
    return mins;
  }

  function renderLane(slot, pct, charging, note) {
    const known = pct != null;
    const low = known && pct <= LOW && !charging;
    const lane = $(`lane-${slot}`);
    lane.classList.toggle("is-charging", !!charging);
    lane.classList.toggle("is-low", low);
    lane.classList.toggle("is-empty", !known);
    const last = known ? Math.round(pct / 2) : -1;
    laneTicks[slot].forEach((t, i) => {
      t.classList.toggle("on", i <= last && pct > 0);
      t.classList.toggle("head", i === last && pct > 0);
    });
    const val = $(`batt-${slot}-val`);
    if (known) rollNumber(val, pct, "%");
    else swapWords(val, "Not available");
    swapWords(
      $(`batt-${slot}-est`),
      charging ? "Charging" : low ? `Low${note ? `, ${note.replace("Under ", "<")}` : ""}` : note,
    );
  }

  const MISSING = {
    permission: {
      title: "Allow Bluetooth access",
      text: "Android calls this permission Nearby devices.",
      button: "Allow",
    },
    bluetooth: {
      title: "Bluetooth is off",
      text: "Turn it on to connect to your buds.",
      button: "Turn on",
    },
    pairing: {
      title: "Pair your buds",
      text: "Open the case and hold its button for 3 seconds. Select your buds in Bluetooth settings.",
      button: "Bluetooth settings",
    },
    unsupported: { title: "No Bluetooth", text: "This device can't connect to earbuds." },
  };
  Object.assign(app, { MISSING });
  $("home-fix").addEventListener("click", () => api()?.fix(state.missing));

  // Keep only artwork and a label across a route removal. Never retain battery
  // readings, writable settings or permissions from the previous session.
  let lastAir = null;
  let hasTracks = false;
  const reconnect = {
    title: "Disconnected",
    text: "Open the case to reconnect your earbuds.",
    button: "Bluetooth settings",
  };
  function updateHomeDevice() {
    if (state.connected) {
      const session = state.profileSession ?? state.outputId;
      if (lastAir && lastAir.session !== session) {
        hasTracks = false;
        homeBuds.resetPose();
        for (const side of ["left", "right"]) delete shownEst[side];
      }
      lastAir = app.isAir(state) ? {
        session, model: state.productId, name: state.deviceName, color: colorOf(state), match: state.matchFinish
      } : null;
    }
    app.offlineAir = !state.connected ? lastAir : null;
  }

  // Only the visible tracks unwind. Never feed a simulated level into
  // state, the widget, alerts or listening history.
  let returning = false;
  const homeBuds = makeBuds($("home-buds"), {
    scale: 5.6,
    rest: { x: 13.2, z: 1.5, yaw: -30, pitch: 6, lean: -6, size: 1 },
    left: { z: -2.5 },
    caseScale: 2.45,
    onMeter: (side, visible) => $("lane-" + side).classList.toggle("awaiting-lift", !visible),
    onClosing(active) {
      $("home-stage").classList.toggle("is-closing", active);
      returning = active && !!lastAir && !$("home-lanes").hidden && state.page === "home";
      $("home-lanes").classList.toggle("returning", returning);
      if (!active) {
        for (const ticks of Object.values(laneTicks))
          for (const tick of ticks) tick.classList.remove("drained");
        if (!state.connected) queueMicrotask(renderBattery);
      }
    },
    onDrain(side, remaining) {
      if (!returning) return;
      const filled = laneTicks[side].filter(t => t.classList.contains("on"));
      const count = Math.ceil(filled.length * remaining);
      filled.forEach((tick, i) => tick.classList.toggle("drained", i >= count));
      if (!remaining) $("lane-" + side).classList.add("awaiting-lift");
    },
  });

  // Android may announce A2DP several seconds before the control socket is ready.
  // Defer the media-only message. Keep hardware controls gated by the verified state.
  let pendingRoute = null;
  let profileTimer;
  function updateProfileWait() {
    const route = !state.controlRecovery && !state.controlsPaused && state.standard && state.candidate && !state.vendor && !state.missing
      ? JSON.stringify([state.profileSession ?? state.outputId, state.outputName]) : null;
    if (route === pendingRoute) return;
    pendingRoute = route;
    clearTimeout(profileTimer);
    app.checkingProfile = route !== null;
    if (route) profileTimer = setTimeout(() => {
      app.checkingProfile = false;
      renderAll();
    }, 8000);
  }

  // A route name selects artwork only. Android Battery Service readings
  // are anonymous and must never be assigned to a particular earbud.
  function renderBattery() {
    const basic = state.connected && state.standard;
    const mediaAir = basic && lastAir && !state.missing;
    // Keep only the drawn tracks while Android audio survives a control loss.
    // No readings are copied back to the device state or history.
    const pending = mediaAir && !state.vendor && hasTracks;
    const on = state.connected && (!basic || (mediaAir && (!app.checkingProfile || pending)));
    const b = on && (!basic || state.vendor) ? state.battery : {};
    const lanes = $("home-lanes");
    const stage = $("home-stage");
    const action = $("home-action");
    action.hidden = true;
    document.body.classList.toggle("home-quiet", !state.connected || !!basic);
    lanes.classList.toggle("pending", !!pending);
    if (on) $("lane-case").classList.remove("awaiting-lift");
    stage.classList.toggle("is-on", on);
    // Charging buds are sitting in the case, so that's where they are shown.
    homeBuds.show(
      on,
      { left: b.left != null || b.right == null, right: b.right != null || b.left == null },
      { left: !!b.charging_left, right: !!b.charging_right },
    );
    if (pending || (returning && !on)) {
      $("home-fix").hidden = true;
      $("home-avg-val").classList.add("is-words");
      swapWords($("home-avg-val"), pending ? "Audio connected" : "Disconnecting…");
      swapWords($("home-avg-sub"), pending ? "Last reading · Battery updates paused" : "Returning to the case");
      if (pending && state.controlsPaused) {
        action.hidden = false;
        action.textContent = "My devices";
        action.onclick = () => app.navigateTo("devices");
      }
      swapWords($("home-avg-est"), "Not available");
      $("home-glow").dataset.tone = "none";
      homeBuds.setStatus("none");
      return;
    }
    if (!on) for (const side of ["left","right"]) $("lane-" + side).classList.add("awaiting-lift");
    const minutes = {};
    ["left", "right"].forEach((side) => {
      const live = on && b[side] > 0 && !b[`charging_${side}`];
      minutes[side] = steadyMinutes(side, live ? state.batteryEstimate[side] : null);
      const time = formatMinutes(minutes[side]);
      renderLane(
        side,
        b[side],
        b[`charging_${side}`],
        time || (on && b[side] == null ? "Take it out to read" : ""),
      );
    });
    renderLane("case", b.case, b.charging_case, on && b.case == null ? "Open it to read" : "");

    const buds = [b.left, b.right].filter((v) => v != null);
    const lowest = buds.length ? Math.min(...buds) : null;
    const hero = $("home-avg-val");
    hasTracks = !!lastAir && lowest != null;
    if (basic && !state.missing && !app.checkingProfile && lowest == null) {
      lanes.hidden = $("home-fix").hidden = true;
      hero.classList.add("is-words");
      hero.classList.remove("shimmer");
      const retry = state.controlsPaused || state.controlRecovery;
      swapWords(hero, "Audio connected");
      swapWords($("home-avg-sub"), retry ? "Earbud controls are temporarily unavailable." :
        state.standardBattery || "Playback and volume are available in Sound.");
      action.hidden = false;
      action.textContent = retry ? "My devices" : "Open Sound";
      action.onclick = () => app.navigateTo(retry ? "devices" : "noise_control");
      swapWords($("home-avg-est"), "Not available");
      stage.classList.remove("is-searching", "no-left", "no-right");
      $("home-glow").dataset.tone = "none";
      homeBuds.setStatus("none");
      homeBuds.setCaseLight(false);
      return;
    }
    const showNumber = on && lowest != null;
    hero.classList.toggle("is-words", !showNumber);
    const need = on ? null : app.offlineAir && state.missing === "pairing"
      ? reconnect : MISSING[state.missing];
    hero.classList.toggle("shimmer", !on && !need);
    if (showNumber) rollNumber(hero, lowest, "%");
    else swapWords(hero, on ? "Battery not available" : (need?.title ?? (app.checkingProfile ? "Connecting…" : "Looking for your buds")));
    lanes.hidden = !on || !!need || (mediaAir && lowest == null);
    $("home-fix").hidden = !need?.button;
    $("home-fix").textContent = need?.button ?? "";
    swapWords(
      $("home-avg-sub"),
      !on
        ? (need?.text ?? (app.checkingProfile ? "Checking earbud controls and battery levels." : "Take them out of the case, close to this phone."))
        : lowest == null
          ? "Your buds are connected but haven't reported a level."
          : buds.length === 1
            ? `${b.left != null ? "Left" : "Right"} earbud only`
            : b.left === b.right
              ? "Both earbuds"
              : `${b.left < b.right ? "Left" : "Right"} earbud, the lower of the two`,
    );

    const mins = [minutes.left, minutes.right].filter((v) => v != null);
    const budCharging = b.charging_left || b.charging_right;
    swapWords(
      $("home-avg-est"),
      mins.length
        ? formatMinutes(Math.min(...mins))
        : on && budCharging
          ? "Charging"
          : "Not available",
    );

    const charging = budCharging || b.charging_case;
    const tone = !on
      ? "none"
      : charging
        ? "live"
        : lowest == null
          ? "none"
          : lowest <= LOW
            ? "low"
            : "signal";
    $("home-glow").dataset.tone = tone;

    stage.classList.toggle("is-searching", !!app.checkingProfile);
    if (app.checkingProfile) homeBuds.prepare();
    stage.classList.toggle("no-left", on && b.left == null && b.right != null);
    stage.classList.toggle("no-right", on && b.right == null && b.left != null);
    homeBuds.setCaseLight(b.case != null && b.case <= LOW && !b.charging_case);
    homeBuds.setStatus(tone);
  }

  // Sound control

  const LEVELS = ["ANC_MILD", "ANC_MODERATE", "ANC_MAX"];
  const MODES = {
    ANC_MILD: ["Mild", "Takes the edge off the noise around you."],
    ANC_MODERATE: ["Moderate", "Balanced for most places."],
    ANC_MAX: ["Max", "As quiet as it gets."],
    ANC_SMART: ["Smart", "Adapts to the noise around you."],
    TRANSPARENCY: ["Transparency", "Lets the outside in."],
    OFF: ["Off", "No cancelling, just your music."],
  };
  const strength = $("nc-strength-meter");
  const noise = makeNoise($("nc-noise"));
  const strengthRuler = makeRuler(strength, {
    count: 61,
    major: (i) => i % 30 === 0,
    reach: 0.028,
  });
  // The ruler and the picture of the noise always move together.
  const drawStrength = (p) => {
    strengthRuler.draw(p);
    noise.setStrength(Math.max(0, Math.min(1, p)));
  };
  let fixedLevel = "ANC_MAX"; // where the playhead rests when Smart is off
  let draggingStrength = false;

  function selectAncMode(modeName) {
    sendSetting("ancMode", modeName, renderAncMode, () => api()?.set_anc_mode(modeName));
  }

  // Smart has no fixed strength, so the playhead wanders instead of resting.
  let drifting = false;
  function drift(now) {
    if (state.ancMode !== "ANC_SMART" || !onScreen("noise_control") || prefersReducedMotion()) {
      drifting = false;
      return;
    }
    const t = now / 1000;
    const p = 0.56 + 0.24 * Math.sin(t * 0.7) + 0.1 * Math.sin(t * 1.63);
    springTo("anc", p, drawStrength, { k: 14, c: 8 });
    requestAnimationFrame(drift);
  }
  function startDrift() {
    if (drifting) return;
    drifting = true;
    requestAnimationFrame(drift);
  }

  function renderAncMode() {
    const m = MODES[state.ancMode] ? state.ancMode : "OFF";
    const isAnc = m.startsWith("ANC_");
    const smart = m === "ANC_SMART";
    if (isAnc) state.lastAncLevel = m;
    if (LEVELS.includes(m)) fixedLevel = m;
    const group = isAnc ? "cancelling" : m === "TRANSPARENCY" ? "transparency" : "off";
    const [name, about] = MODES[m];

    swapWords($("home-anc-val"), name);
    swapWords($("nc-strength-big"), name);
    swapWords($("nc-strength-sub"), about);
    setSegment("nc-segmented", "nc-thumb", (d) => d.ncGroup === group);

    $("nc-strength-wrap").classList.toggle("is-idle", !isAnc);
    $("nc-strength-wrap").classList.toggle("is-smart", smart);
    setSwitch("sw-smart", smart);
    strength.setAttribute("aria-valuenow", String(LEVELS.indexOf(fixedLevel)));
    strength.setAttribute(
      "aria-valuetext",
      smart ? "Smart, adjusts by itself" : MODES[fixedLevel][0],
    );
    document.querySelectorAll(".stepper-lvl").forEach((btn) => {
      const sel = btn.dataset.ancLevel === m;
      btn.classList.toggle("active", sel);
      btn.setAttribute("aria-pressed", String(sel));
    });

    app.renderDeviceModes();
    noise.setMode(group, smart, state.connected);
    if (draggingStrength) return;
    if (smart && !prefersReducedMotion()) startDrift();
    else springTo("anc", smart ? 0.5 : LEVELS.indexOf(fixedLevel) / 2, drawStrength);
  }

  document.querySelectorAll("#nc-segmented .segmented-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      const g = btn.dataset.ncGroup;
      selectAncMode(
        g === "cancelling" ? state.lastAncLevel : g === "transparency" ? "TRANSPARENCY" : "OFF",
      );
    });
  });
  document.querySelectorAll(".stepper-lvl").forEach((btn) => {
    btn.addEventListener("click", () => selectAncMode(btn.dataset.ancLevel));
  });
  $("sw-smart").addEventListener("click", () =>
    selectAncMode(state.ancMode === "ANC_SMART" ? fixedLevel : "ANC_SMART"),
  );

  strength.addEventListener("pointerdown", (e) => {
    if (e.button) return;
    if (!state.connected) {
      app.showToast("Connect your earbuds first.");
      return;
    }
    strength.setPointerCapture(e.pointerId);
    draggingStrength = true;
    springTo("anc", strengthRuler.at(e), drawStrength, { k: 700, c: 48 });
  });
  strength.addEventListener("pointermove", (e) => {
    if (draggingStrength) springTo("anc", strengthRuler.at(e), drawStrength, { k: 700, c: 48 });
  });
  const dropStrength = (e) => {
    if (!draggingStrength) return;
    draggingStrength = false;
    if (e.type === "pointercancel") renderAncMode();
    else selectAncMode(LEVELS[Math.round(strengthRuler.at(e) * 2)]);
  };
  strength.addEventListener("pointerup", dropStrength);
  strength.addEventListener("pointercancel", dropStrength);
  strength.addEventListener("keydown", (e) => {
    const step = { ArrowRight: 1, ArrowUp: 1, ArrowLeft: -1, ArrowDown: -1 }[e.key];
    if (!step) return;
    e.preventDefault();
    const at = LEVELS.indexOf(fixedLevel);
    selectAncMode(LEVELS[Math.max(0, Math.min(2, at + step))]);
  });

  const EFFECTS = [
    ["sw-bass", "dynamicBass"],
    ["sw-phone", "findPhone"],
    ["sw-wind", "windNoise"],
    ["sw-voice", "voiceEnhancement"],
    ["sw-vol-enhancer", "volumeEnhancer"],
    ["sw-spatial", "spatialAudio"],
    ["sw-game-mode", "gameMode"],
    ["sw-hi-res", "hiRes"],
  ];
  const verified = () => state.connected && (state.hasAnc ?? state.productId === 0x064c12);
  const fitText = {
    1: "Good seal in both ears.",
    2: "Refit the left tip. The right seal is good.",
    3: "Refit the right tip. The left seal is good.",
    4: "Refit both tips, then try again.",
    "-1": "Test interrupted. Check both buds and retry.",
    "-2": "No result received. Reconnect and retry.",
  };
  function renderPro() {
    const id = state.productId?.toString(16).toUpperCase().padStart(6, "0");
    $("profile-detail").textContent = verified() ? "Verified · " + id :
      id ? "Read only · " + id :
      state.connected ? "Read only · No product ID. Close realme Link and refresh." :
      "Pair in Bluetooth settings, then close realme Link.";
    $("profile-check").disabled = !state.connected;
    $("profile-info").textContent = state.connected && state.productId === 0x064c12 ?
      [state.firmware.left || state.firmware.right || "Firmware pending",
       state.dynamicBass == null ? "Bass pending" : "Bass reported",
       state.findPhone == null ? "Phone shortcut pending" : "Phone shortcut reported"].join(" · ") : "";
    $("fit-start").textContent = state.fitRunning ? "Stop" : "Start";
    $("fit-start").closest(".row").hidden = state.fitAvailable === false;
    $("fit-start").disabled = !verified() || !!state.ringing;
    $("fit-status").textContent = !verified() ? "Requires a verified Air 7 Pro connection." :
      state.fitRunning ? "Checking the seal. Keep still…" :
      fitText[state.fitResult] || "Wear both buds and pause music. The buds will play a test tone.";
    $("factory-row").hidden = !verified() || state.factoryAvailable === false;
    $("row-bass").hidden = !verified() || state.dynamicBass == null;
    $("row-phone").hidden = !verified() || state.findPhone == null;
  }
  $("fit-start").addEventListener("click", async () => {
    if (!verified()) return;
    if (!(await api()?.fit_test(!state.fitRunning))) app.showToast("Check both earbuds and try again.");
  });
  $("profile-check").addEventListener("click", () => api()?.refresh_details());
  $("factory-eq").addEventListener("change", async e => {
    const field = e.currentTarget;
    if (field.value === "" || !verified()) return;
    field.disabled = true;
    const ok = await api()?.factory_eq(Number(field.value));
    app.showToast(ok ? field.selectedOptions[0].text + " applied" : "Preset not confirmed by earbuds.");
    field.value = "";
    field.disabled = false;
  });
  function renderSoundEffects() {
    renderPro();
    $("row-wind").hidden = state.windNoise == null;
    $("row-voice").hidden = state.voiceEnhancement == null;
    EFFECTS.forEach(([id, key]) => setSwitch(id, state[key]));
  }
  EFFECTS.forEach(([id, key]) => {
    $(id).addEventListener("click", () => {
      const next = !state[key];
      sendSetting(key, next, renderSoundEffects, () => api()?.set_switch(key, next));
    });
  });

  // Device controls

  const gestureSelects = {};
  const GESTURE_ROW_TITLES = {
    double: "double-tap action",
    triple: "triple-tap action",
    hold: "touch and hold action",
  };

  ["left", "right"].forEach((side) => {
    ["double", "triple", "hold"].forEach((gKey) => {
      const fullKey = `${side}:${gKey}`;
      const mountEl = $(`select-${side}-${gKey}`);
      const rowEl = document.querySelector(
        `[data-gesture-side="${side}"][data-gesture-key="${gKey}"]`,
      );

      const options = GESTURE_OPTIONS[gKey].map((code) => ({
        value: code,
        label: GESTURE_LABELS[code],
      }));

      gestureSelects[fullKey] = createSelect({
        mountEl,
        rowEl,
        label: `${side === "left" ? "Left" : "Right"} earbud, ${GESTURE_ROW_TITLES[gKey]}`,
        value: state.gestures[fullKey],
        nameOf: (code) =>
          code != null
            ? GESTURE_LABELS[code] || "Set in realme Link"
            : state.connected
              ? "Reading..."
              : "Not connected",
        options,
        mutedValue: 0x00,
        canOpen: () => {
          if (!verified() || state.airControls === false) return false;
          if (state.productId === 0x066812) {
            const air8 = {double:[1,6,4,0],triple:[5,6,11,12,4,17,0],hold:[8,11,12,4,17,0]};
            options.splice(0,options.length,...air8[gKey].map(value=>({value,label:GESTURE_LABELS[value]})));
          } else {
            options.splice(0,options.length,...GESTURE_OPTIONS[gKey].map(value=>({value,label:GESTURE_LABELS[value]})));
          }
          return true;
        },
        renderFooter:
          gKey !== "hold"
            ? null
            : (optVal) => {
                if (optVal !== 0x08) return null;
                const cycleBox = document.createElement("div");
                cycleBox.className = "select-cycle-group";
                ANC_CYCLE_BITS.forEach(({ bit, label }) => {
                  const lbl = document.createElement("label");
                  lbl.className = "select-cycle-item";
                  const cb = document.createElement("input");
                  cb.type = "checkbox";
                  cb.checked = !!(state.ancCycleMask & bit);
                  cb.addEventListener("change", () => {
                    const nextMask = cb.checked
                      ? state.ancCycleMask | bit
                      : state.ancCycleMask & ~bit;
                    // Stepping through modes needs at least two of them.
                    if (ANC_CYCLE_BITS.filter(({ bit }) => nextMask & bit).length < 2) {
                      cb.checked = true;
                      return;
                    }
                    sendSetting(
                      "ancCycleMask",
                      nextMask,
                      () =>
                        cycleBox.querySelectorAll("input").forEach((box, i) => {
                          box.checked = !!(state.ancCycleMask & ANC_CYCLE_BITS[i].bit);
                        }),
                      () => api()?.set_anc_cycle(nextMask),
                    );
                  });
                  lbl.appendChild(cb);
                  lbl.appendChild(document.createTextNode(label));
                  cycleBox.appendChild(lbl);
                });
                return cycleBox;
              },
        onChange: (code, prevCode) => {
          state.gestures[fullKey] = code;
          if (code !== 0x00) pairBuds.act(side, TAPS[gKey]);
          const revert = () => {
            state.gestures[fullKey] = prevCode;
            return false;
          };
          return api()
            ?.set_gesture(side, gKey, code)
            .then((ok) => (ok === false ? revert() : true), revert);
        },
      });
    });
  });

  function renderDeviceControls() {
    const { touchLock, gestures } = state;
    Object.entries(gestureSelects).forEach(([key, select]) =>
      select.setValue(touchLock?.[key] ?? gestures[key]),
    );
    setSwitch("sw-touch-lock", !!touchLock);
    document.querySelectorAll(".bud-col").forEach((col) => {
      col.inert = !!touchLock;
    });
    setSwitch("sw-in-ear", state.inEar);
    $("row-auto-answer").hidden = state.autoAnswer == null;
    setSwitch("sw-auto-answer", state.autoAnswer);
  }

  const TAPS = { double: 2, triple: 3, hold: 0 };
  // The side whose settings are showing comes forward.
  const pairBuds = makeBuds($("controls-buds"), {
    scale: 4.7,
    rest: { x: 10.2, z: 1.5, yaw: -30, pitch: 6, lean: -6, size: 1 },
    left: { z: -2.5 },
  });
  pairBuds.show(true, { left: true, right: true });
  function showSide(side) {
    const other = side === "left" ? "right" : "left";
    const { sign, home } = pairBuds.buds[side];
    const spring = { k: 90, c: 19 };
    pairBuds.stopActing();
    pairBuds.move(side, { yaw: sign * -30, x: home.x * 0.8, size: 1.06, alpha: 1 }, spring);
    pairBuds.move(
      other,
      {
        yaw: pairBuds.buds[other].home.yaw,
        x: pairBuds.buds[other].home.x,
        size: 0.95,
        alpha: 0.3,
      },
      spring,
    );
    setSegment("side-segmented", "side-thumb", (d) => d.side === side);
    document.querySelectorAll(".bud-col").forEach((col) => {
      col.hidden = col.dataset.side !== side;
    });
  }
  document.querySelectorAll("#side-segmented .segmented-btn").forEach((btn) => {
    btn.addEventListener("click", () => showSide(btn.dataset.side));
  });
  showSide("left");
  // Opening a gesture's choices shows it on the bud.
  document.querySelectorAll(".tap-row").forEach((row) => {
    row.addEventListener("click", () => {
      if (state.connected) pairBuds.act(row.dataset.gestureSide, TAPS[row.dataset.gestureKey]);
    });
  });

  $("sw-in-ear").addEventListener("click", () => {
    const next = !state.inEar;
    sendSetting("inEar", next, renderDeviceControls, () => api()?.set_switch("inEar", next));
  });

  $("sw-auto-answer").addEventListener("click", () => {
    const next = !state.autoAnswer;
    sendSetting("autoAnswer", next, renderDeviceControls, () =>
      api()?.set_switch("autoAnswer", next),
    );
  });

  // Connections

  const map = $("conn-map");
  const MAP_LIMIT = 8;
  const LOOK_EVERY = 1500; // while the page is on screen
  const PATIENCE = 12000; // for a device to come or go
  const DISCONNECT = 0;
  const CONNECT = 1;
  const FORGET = 2;
  const asked = new Map(); // the address of a device, and what was asked of it
  let shownDevices = "";
  let knownOpen = false;

  function make(tag, className, text = "") {
    const el = document.createElement(tag);
    el.className = className;
    el.textContent = text;
    return el;
  }

  const isHere = (d) => d.connected || (d.is_this_device && state.connected);
  const connectedDevices = () =>
    state.devices
      .filter(isHere)
      .sort((a, b) => Number(b.is_this_device) - Number(a.is_this_device));

  // The buds sit in the middle with one line out to each device they are connected to.
  function drawMap() {
    const w = map.clientWidth;
    const h = map.clientHeight;
    if (!w) return;
    map.replaceChildren();
    const devices = connectedDevices().slice(0, MAP_LIMIT);
    const rx = w / 2 - 52;
    const ry = h / 2 - 46;
    devices.forEach((d, i) => {
      const angle =
        ((devices.length === 1 ? 0 : 180) + (i * 360) / devices.length) * (Math.PI / 180);
      const x = Math.cos(angle) * rx;
      const y = Math.sin(angle) * ry;
      const line = make("div", "map-line is-on");
      line.style.width = `${Math.hypot(x, y) - 17}px`;
      line.style.setProperty("--a", `${Math.atan2(y, x)}rad`);
      line.style.setProperty("--i", i);
      const node = make("div", `map-node is-on${y < -ry * 0.3 ? " is-up" : ""}`);
      node.style.translate = `${x}px ${y}px`;
      node.style.setProperty("--i", i);
      const ring = make("span", "map-ring");
      ring.innerHTML = '<svg viewBox="0 0 24 24"><path d="m7 12.5 3.5 3.5 7-8"/></svg>';
      node.append(ring, make("span", "map-name", d.name));
      map.append(line, node);
    });
    map.append(make("div", `map-core${state.connected ? " is-on" : ""}`));
  }

  function playMap() {
    map.classList.remove("is-drawn");
    void map.offsetWidth;
    map.classList.add("is-drawn");
  }

  function askDevice(device, action) {
    asked.set(device.mac_hex, action);
    setTimeout(() => {
      if (!asked.delete(device.mac_hex)) return;
      app.showToast(`${device.name} didn't respond. Is it on and close by?`);
      renderConnections();
    }, PATIENCE);
    renderConnections();
    api()?.device_action(device.mac_hex, action);
  }

  function deviceRow(d) {
    const row = make("div", "row");
    const text = make("div", "row-text");
    const doing = asked.get(d.mac_hex);
    const status = [
      d.is_this_device && "This phone",
      d.is_playing && (d.is_this_device ? "playing now" : "Playing now"),
    ];
    const hint = ["Disconnecting...", "Connecting...", "Forgetting..."][doing];
    text.append(
      make("div", "row-title", d.name),
      make(
        "div",
        "row-hint",
        hint ?? (status.filter(Boolean).join(", ") || (isHere(d) ? "Connected" : "")),
      ),
    );
    row.append(text);
    if (d.is_this_device) return row;
    const actions = make("div", "row-buttons");
    const button = (name, className, action) => {
      const el = make("button", className, name);
      el.disabled = doing != null || !state.connected;
      el.addEventListener("click", () => askDevice(d, action));
      actions.append(el);
    };
    if (isHere(d)) button("Disconnect", "btn", DISCONNECT);
    else {
      button("Forget", "btn btn-danger", FORGET);
      button("Connect", "btn", CONNECT);
    }
    row.append(actions);
    return row;
  }

  /** Forgets what was asked once it has happened. */
  function settleAsked() {
    asked.forEach((action, code) => {
      const device = state.devices.find((d) => d.mac_hex === code);
      const done =
        action === FORGET ? !device : !!device && device.connected === (action === CONNECT);
      if (done || !state.connected) asked.delete(code);
    });
  }

  function renderConnections() {
    $("sw-dual").disabled = state.dualEnabled == null || !verified();
    $("sw-dual").closest(".row").hidden = state.dualEnabled == null;
    setSwitch("sw-dual", state.dualEnabled);
    settleAsked();
    const signature = JSON.stringify([state.connected, state.devices, [...asked], knownOpen]);
    if (signature === shownDevices) return;
    shownDevices = signature;

    const here = connectedDevices();
    const known = state.devices.filter((d) => !isHere(d));
    $("settings-connections").textContent = here.length
      ? here.map((d) => d.name).join(", ")
      : "Phones and computers your buds use";
    map.parentElement.classList.toggle("is-empty", !here.length);
    $("conn-count").textContent = here.length
      ? `Connected to ${here.length === 1 ? "one device" : `${here.length} devices`}`
      : state.connected
        ? "Asking your buds..."
        : "Connect your buds to see which devices they are using.";
    const drawn = JSON.stringify(here.map((d) => [d.mac_hex, d.name]));
    if (map.dataset.drawn !== drawn || !here.length) {
      map.dataset.drawn = drawn;
      drawMap();
      if (onScreen("connections")) playMap();
    }

    $("connections-list").replaceChildren(...here.map(deviceRow));
    $("btn-known").hidden = !known.length;
    $("btn-known").setAttribute("aria-expanded", String(knownOpen));
    $("known-title").textContent = `Not connected now (${known.length})`;
    $("known-list").hidden = !knownOpen || !known.length;
    $("known-list").replaceChildren(...known.map(deviceRow));
  }
  let mapWasHidden = true;
  new ResizeObserver(() => {
    drawMap();
    if (map.clientWidth && mapWasHidden) playMap(); // the page has just opened
    mapWasHidden = !map.clientWidth;
  }).observe(map);

  $("btn-known").addEventListener("click", () => {
    knownOpen = !knownOpen;
    renderConnections();
  });
  $("sw-dual").addEventListener("click", () => {
    const next = !state.dualEnabled;
    sendSetting("dualEnabled", next, renderConnections, () =>
      api()?.set_switch("dualEnabled", next),
    );
  });
  // The buds only tell about some changes by themselves.
  setInterval(() => {
    if (state.connected && onScreen("connections")) api()?.look_at_connections();
  }, LOOK_EVERY);

  // App settings

  const renderThemeSelector = () =>
    setSegment("theme-segmented", "theme-thumb", (d) => d.themeMode === state.themeOverride);

  document.querySelectorAll("#theme-segmented .segmented-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.themeOverride = btn.dataset.themeMode;
      renderThemeSelector();
      api()?.set_theme_override(state.themeOverride);
    });
  });

  document.querySelectorAll('[role="tablist"]').forEach(addTabKeys);

  const OPTIONS = [
    ["sw-background", "background"],
    ["sw-low-alert", "lowAlert"],
    ["sw-away-alert", "awayAlert"],
  ];
  const batteryOptions = ["caseAlert", "readyAlert"];
  for (const key of batteryOptions) $(key).onclick = async () => {
    const session = state.profileSession;
    const ok = await api()?.battery_option(session, key, !state[key]);
    if (!ok && session === state.profileSession) app.showToast("Connect your earbuds and try again.");
  };
  $("home-motion").onchange = async e => {
    const wave = e.target.value === "wave";
    if (await api()?.set_option("waveMotion", wave)) state.waveMotion = wave;
    renderOptions();
  };
  const renderOptions = () => {
    $("home-motion").value = state.waveMotion ? "wave" : "silk";
    if ($("silk").dataset.design !== $("home-motion").value) app.syncSilk?.();
    for (const key of batteryOptions) {
      $(key + "-row").hidden = !state.vendor || state.standard || state.profileSession == null;
      setSwitch(key, state[key]);
    }
    OPTIONS.forEach(([id, key]) => setSwitch(id, state[key]));
    $("alert-level").value = (state.alertLevel || 20) + "%";
    $("alert-level").hidden = !state.vendor || state.standard;
  };
  $("alert-level").onchange = async e => {
    if (!await api()?.set_alert_level(state.profileSession, parseInt(e.target.value, 10))) renderOptions();
  };
  OPTIONS.forEach(([id, key]) => {
    $(id).addEventListener("click", () => {
      state[key] = !state[key];
      renderOptions();
      api()?.set_option(key, state[key]);
    });
  });
  $("btn-add-tile").addEventListener("click", async () => {
    if (!(await api()?.add_tile())) {
      app.showToast("Edit quick settings and drag in Noise control.");
    }
  });
  $("btn-add-widget").addEventListener("click", async () => {
    if (!(await api()?.add_widget()))
      app.showToast("Hold an empty spot on your home screen, then choose Widgets.");
  });
  $("btn-website").addEventListener("click", () => api()?.open_website());

  $("btn-reconnect").addEventListener("click", (e) => {
    api()?.reconnect();
    if (!prefersReducedMotion())
      e.currentTarget
        .querySelector("svg")
        .animate([{ transform: "rotate(0)" }, { transform: "rotate(360deg)" }], {
          duration: 700,
          easing: "cubic-bezier(0.3, 0.7, 0.2, 1)",
        });
  });

  const renameModal = $("rename-modal");
  const renameInput = $("rename-input");
  const submitRename = () => {
    const name = renameInput.value.trim();
    if (name) {
      state.deviceName = name;
      renderConnectionHeader();
      api()?.set_device_name(name);
    }
    renameModal.classList.remove("open");
  };
  $("btn-rename").addEventListener("click", () => {
    renameInput.value = state.deviceName;
    renameModal.classList.add("open");
    renameInput.focus();
  });
  $("rename-cancel").addEventListener("click", () => renameModal.classList.remove("open"));
  $("rename-save").addEventListener("click", submitRename);
  renameInput.addEventListener("keydown", (e) => {
    if (e.key === "Enter") submitRename();
  });
  renameModal.addEventListener("click", (e) => {
    if (e.target === renameModal) renameModal.classList.remove("open");
  });

  // Find my buds

  function renderRing() {
    $("row-ring").hidden = !state.abilities.ring || !state.connected;
    $("btn-ring").textContent = state.ringing ? "Stop" : "Play sound";
    $("btn-ring").classList.toggle("btn-solid", state.ringing);
  }
  $("btn-ring").addEventListener("click", async () => {
    if (!state.connected) {
      app.showToast("Connect your earbuds first.");
      return;
    }
    const next = !state.ringing;
    if (next && (await api()?.is_worn())) {
      app.showToast("Remove both earbuds and check their connection before ringing.");
      return;
    }
    sendSetting("ringing", next, renderRing, () => api()?.ring_buds(next));
  });

  // Charge reminder

  function renderReminder() {
    setSwitch("sw-reminder", state.reminder);
    $("reminder-options").inert = !state.reminder;
    setSegment(
      "reminder-segmented",
      "reminder-thumb",
      (d) => Number(d.hour) === state.reminderHour,
    );
  }
  $("sw-reminder").addEventListener("click", () => {
    state.reminder = !state.reminder;
    renderReminder();
    api()?.set_option("reminder", state.reminder);
  });
  document.querySelectorAll("#reminder-segmented .segmented-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.reminderHour = Number(btn.dataset.hour);
      renderReminder();
      api()?.set_reminder_hour(state.reminderHour);
    });
  });

  // Touch lock

  $("sw-touch-lock").addEventListener("click", () => {
    const locked = !!state.touchLock;
    if (!locked && state.connected && !Object.values(state.gestures).some(Boolean)) {
      app.showToast(
        Object.keys(state.gestures).length
          ? "Every gesture is already set to None."
          : "Still reading your gestures. Try again in a moment.",
      );
      return;
    }
    sendSetting("touchLock", locked ? null : { ...state.gestures }, renderDeviceControls, () =>
      api()?.set_touch_lock(!locked),
    );
  });

  // Device details

  function renderDetails() {
    const { left, right, case: box } = state.firmware;
    const buds = left && right && left !== right ? `Left ${left}, right ${right}` : left || right;
    renderColor();
    $("settings-color").textContent = COLORS[colorOf(state)] ?? "Choose the one you have";
    Object.entries({ firmware: buds, "case-firmware": box }).forEach(([id, text]) => {
      const el = $(`details-${id}`);
      el.textContent = text || "Not available";
      el.classList.toggle("muted", !text);
    });
  }

  // Shared header and updates

  function renderTitle() {
    swapWords($("topbar-title"), $(`page-${state.page}`).dataset.title || app.offlineAir?.name || state.deviceName);
    const isHome = state.page === "home";
    $("topbar-status").hidden = !isHome;
    $("add-device").hidden = state.page !== "devices";
    $("device-picker").hidden = !isHome;
    $("btn-rename").hidden = !isHome || !state.connected || state.productId !== 0x064c12;
    $("btn-reconnect").hidden = !isHome || state.connected || !!state.missing;
    $("btn-back").hidden = !app.parentOf(state.page);
  }

  function renderConnectionHeader() {
    renderTitle();
    $("topbar-status-text").textContent = app.checkingProfile ? "Connecting…" : state.standard ? "Android audio" : verified() ? "Connected" : state.connected ? "Read only · Check Settings" : "Not connected";
    $("topbar-dot").classList.toggle("connected", state.connected && !app.checkingProfile);
    $("about-version").textContent = state.version;
  }

  document.addEventListener("buds:page", () => {
    renderTitle();
    if (state.page === "device_controls" && !state.standard) api()?.refresh_touch_controls();
    if (state.page === "connections" && state.connected) api()?.refresh_connections();
    if (state.page === "listening") {
      renderListening();
      api()?.refresh_listening();
    }
    if (state.page === "about") api()?.refresh_details();
    if (state.page === "color" || app.offlineAir) renderColor();
    if (state.page === "devices") api()?.refresh_outputs();
    if (state.page === "noise_control" && state.hasAnc) {
      renderAncMode();
      noise.play();
    }
  });
  document.addEventListener("visibilitychange", () => {
    document.documentElement.classList.toggle("is-hidden", document.hidden);
    if (!document.hidden) renderAncMode();
  });

  window.__applyTheme = (theme) => {
    applyTheme(theme);
    state.themeOverride = theme.override;
    renderThemeSelector();
    $("settings-theme-val").textContent =
      state.themeOverride === "auto"
        ? `Follows your phone, currently ${theme.mode.toLowerCase()}`
        : `Always ${theme.mode.toLowerCase()}`;
  };

  window.__budsUpdate = (patch) => {
    Object.assign(state, patch);
    renderAll();
    window.__earshotStarted = true;
  };

  function renderAll() {
    updateHomeDevice();
    updateProfileWait();
    renderListening();
    renderShare();
    renderLastSeen();
    renderHearing();
    renderSync();
    renderRing();
    renderReminder();
    renderConnectionHeader();
    renderOptions();
    renderAncMode();
    renderSoundEffects();
    renderBattery();
    renderEqualizer();
    renderDeviceControls();
    renderUpdate();
    renderConnections();
    renderDetails();
    app.renderAudio();
    app.renderBeta();
    app.renderDevices();
    renderWelcome();
    app.renderHardware();
    app.renderAir7();
    app.renderProfile();
  }

  setSegment("listen-segmented", "listen-thumb", (d) => d.days === "7");
  buildEqualizerUI();
  renderThemeSelector();
  renderAll();

  // Back closes what is open first. False lets Android leave the app.
  window.__back = () => {
    if (renameModal.classList.contains("open")) {
      renameModal.classList.remove("open");
      return true;
    }
    if (app.closeScanner() || app.closeWelcome() || app.closeHearing()) return true;
    if (app.closeActiveSelect() || app.closeEqPopover()) return true;
    if (state.page === "home") return false;
    app.navigateTo(app.parentOf(state.page) ?? "home");
    return true;
  };

  // Room for the status bar at the top, and the gesture bar or keyboard at the bottom.
  window.__insets = (top, bottom) => {
    document.documentElement.style.setProperty("--inset-top", `${top}px`);
    document.documentElement.style.setProperty("--inset-bottom", `${bottom}px`);
    document.documentElement.classList.toggle("is-typing", bottom > 120);
  };
})();
