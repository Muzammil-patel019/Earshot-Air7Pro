/*
 * Vanilla JS Frontend Controller — realme Buds Air 7
 */

(() => {
  const prefersReducedMotion = () =>
    window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  const easeOutCubic = (t) => 1 - Math.pow(1 - t, 3);
  const activeTweens = new Map();

  function tween(key, duration, easing, onUpdate, onDone) {
    if (activeTweens.has(key)) {
      cancelAnimationFrame(activeTweens.get(key));
      activeTweens.delete(key);
    }
    if (prefersReducedMotion() || duration <= 0) {
      onUpdate(1);
      if (onDone) onDone();
      return;
    }
    const start = performance.now();
    function frame(now) {
      const raw = Math.min(1, (now - start) / duration);
      onUpdate(easing(raw));
      if (raw < 1) activeTweens.set(key, requestAnimationFrame(frame));
      else {
        activeTweens.delete(key);
        if (onDone) onDone();
      }
    }
    activeTweens.set(key, requestAnimationFrame(frame));
  }

  function api() {
    return window.pywebview && window.pywebview.api ? window.pywebview.api : null;
  }

  const state = {
    page: "home",
    connected: false,
    connDesc: "Searching...",
    deviceName: "realme Buds Air 7",
    ancMode: "OFF",
    lastAncLevel: "ANC_MAX",
    battery: { left: null, right: null, case: null, charging_left: false, charging_right: false, charging_case: false },
    gestures: {
      "left:double": 0x00,
      "left:triple": 0x00,
      "left:hold": 0x08,
      "right:double": 0x00,
      "right:triple": 0x00,
      "right:hold": 0x08,
    },
    ancCycleMask: 0x07,
    inEar: true,
    volumeEnhancer: false,
    spatialAudio: false,
    gameMode: false,
    hiRes: false,
    dualEnabled: true,
    devices: [],
    eqPreset: "Balanced",
    eqGains: [0, 0, 0, 0, 0, 0],
    eqApoText: "Checking Equalizer APO...",
    startup: false,
    themeOverride: "auto",
  };

  const GESTURE_LABELS = {
    0x00: "None",
    0x01: "Play/Pause",
    0x02: "Next track",
    0x03: "Previous track",
    0x04: "Voice Assistant",
    0x05: "Game mode",
    0x06: "Volume up",
    0x07: "Volume down",
    0x08: "Switch noise control modes",
  };

  const DOUBLE_OPTS = [0x01, 0x03, 0x02, 0x06, 0x07, 0x04, 0x05, 0x00];
  const TRIPLE_OPTS = [0x03, 0x02, 0x06, 0x07, 0x04, 0x05, 0x00];
  const HOLD_OPTS = [0x08, 0x04, 0x05, 0x00];
  const ANC_CYCLE_BITS = [
    { bit: 1, label: "Off" },
    { bit: 2, label: "Transparency" },
    { bit: 4, label: "Noise cancellation" },
  ];

  const EQ_BANDS = ["60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "7.5 kHz", "14 kHz"];
  const EQ_PRESETS = {
    "Balanced": [0, 0, 0, 0, 0, 0],
    "Bass Boost": [4.5, 3.0, 0.5, 0, 0.5, 1.0],
    "Serenade": [-1.0, 1.0, 3.0, 3.5, 2.0, 0.5],
    "Clear Vocals": [-2.0, -0.5, 2.5, 4.0, 2.5, 1.0],
    "Custom": [0, 0, 0, 0, 0, 0],
  };

  // ── Sidebar & Shared Sliding Highlight ─────────────────────────────────────
  const sidebar = document.getElementById("sidebar");
  const sidebarBackdrop = document.getElementById("sidebar-backdrop");
  const navScroll = document.getElementById("nav-scroll");
  const navHighlight = document.getElementById("nav-highlight");
  const navItems = Array.from(document.querySelectorAll(".nav-item"));
  const COMPACT_BP = 1050;
  let desktopCollapsed = false;
  let wasCompact = window.innerWidth <= COMPACT_BP;

  function isCompactMode() {
    return window.innerWidth <= COMPACT_BP;
  }

  function closeSidebarOverlay() {
    if (isCompactMode()) {
      sidebar.classList.add("collapsed");
      sidebarBackdrop.classList.remove("open");
      hideRailTooltip();
      requestAnimationFrame(() => moveNavHighlight(document.querySelector(".nav-item.active"), true));
    }
  }

  function syncSidebarResponsive(forceInit = false) {
    const compact = isCompactMode();
    if (compact) {
      if (forceInit || !wasCompact) {
        sidebar.classList.add("collapsed");
        sidebarBackdrop.classList.remove("open");
      }
    } else {
      sidebarBackdrop.classList.remove("open");
      sidebar.classList.toggle("collapsed", desktopCollapsed);
    }
    wasCompact = compact;
    requestAnimationFrame(() => moveNavHighlight(document.querySelector(".nav-item.active"), true));
  }

  function moveNavHighlight(targetBtn, immediate = false) {
    if (!targetBtn) return;
    const itemRect = targetBtn.getBoundingClientRect();
    const navRect = navScroll.getBoundingClientRect();
    const top = itemRect.top - navRect.top + navScroll.scrollTop;
    if (immediate || prefersReducedMotion()) {
      navHighlight.style.transition = "none";
      navHighlight.style.transform = `translate3d(0, ${top}px, 0)`;
      void navHighlight.offsetHeight;
      navHighlight.style.transition = "";
    } else {
      navHighlight.style.transform = `translate3d(0, ${top}px, 0)`;
    }
  }

  sidebar.addEventListener("transitionend", (e) => {
    if (e.target === sidebar && (e.propertyName === "width" || e.propertyName === "min-width")) {
      moveNavHighlight(document.querySelector(".nav-item.active"), true);
    }
  });
  document.fonts?.ready?.then(() => {
    moveNavHighlight(document.querySelector(".nav-item.active"), true);
  });

  document.getElementById("btn-hamburger").addEventListener("click", () => {
    sidebar.classList.toggle("collapsed");
    if (isCompactMode()) {
      sidebarBackdrop.classList.toggle("open", !sidebar.classList.contains("collapsed"));
    } else {
      desktopCollapsed = sidebar.classList.contains("collapsed");
      sidebarBackdrop.classList.remove("open");
    }
    hideRailTooltip();
    requestAnimationFrame(() => moveNavHighlight(document.querySelector(".nav-item.active"), true));
  });

  sidebarBackdrop.addEventListener("click", closeSidebarOverlay);
  window.addEventListener("resize", () => syncSidebarResponsive(false));
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && isCompactMode() && !sidebar.classList.contains("collapsed")) {
      closeSidebarOverlay();
    }
  });
  syncSidebarResponsive(true);

  if (typeof ResizeObserver !== "undefined") {
    new ResizeObserver(() => moveNavHighlight(document.querySelector(".nav-item.active"), true)).observe(navScroll);
  }

  const railTooltip = document.getElementById("rail-tooltip");
  let tipTimer = null;
  function hideRailTooltip() {
    if (tipTimer) { clearTimeout(tipTimer); tipTimer = null; }
    railTooltip.classList.remove("show");
  }
  navItems.forEach((btn) => {
    btn.addEventListener("mouseenter", () => {
      if (!sidebar.classList.contains("collapsed")) return;
      hideRailTooltip();
      tipTimer = setTimeout(() => {
        const rect = btn.getBoundingClientRect();
        railTooltip.textContent = btn.dataset.tip || "";
        railTooltip.style.left = `${rect.right + 10}px`;
        railTooltip.style.top = `${rect.top + rect.height / 2 - 14}px`;
        railTooltip.classList.add("show");
      }, 400);
    });
    btn.addEventListener("mouseleave", hideRailTooltip);
  });

  document.getElementById("device-chip").addEventListener("click", () => navigateTo("home"));

  // ── Cached Page Transitions ────────────────────────────────────────────────
  let navToken = 0;
  function navigateTo(pageKey, scrollTargetId = null) {
    if (!pageKey) return;
    const nextPage = document.getElementById(`page-${pageKey}`);
    if (!nextPage) return;

    if (state.page === pageKey) {
      if (scrollTargetId) {
        document.getElementById(scrollTargetId)?.scrollIntoView({ behavior: prefersReducedMotion() ? "auto" : "smooth" });
      }
      return;
    }

    const prevPage = document.getElementById(`page-${state.page}`);
    state.page = pageKey;
    closeActiveSelect(true);
    closeSidebarOverlay();

    navItems.forEach((btn) => {
      const active = btn.dataset.page === pageKey;
      btn.classList.toggle("active", active);
      if (active) btn.setAttribute("aria-current", "page");
      else btn.removeAttribute("aria-current");
    });
    moveNavHighlight(navItems.find((b) => b.dataset.page === pageKey));

    const token = ++navToken;
    document.querySelectorAll(".page").forEach((p) => {
      if (p !== prevPage && p !== nextPage) p.classList.remove("is-active", "is-entering", "is-leaving");
    });

    if (prefersReducedMotion()) {
      if (prevPage) prevPage.classList.remove("is-active", "is-entering", "is-leaving");
      nextPage.classList.remove("is-leaving", "is-entering");
      nextPage.classList.add("is-active");
      nextPage.scrollTop = 0;
      return;
    }

    if (prevPage) {
      prevPage.classList.remove("is-active", "is-entering");
      prevPage.classList.add("is-leaving");
      setTimeout(() => { if (token === navToken) prevPage.classList.remove("is-leaving"); }, 150);
    }

    nextPage.scrollTop = 0;
    nextPage.classList.remove("is-leaving", "is-active");
    nextPage.classList.add("is-entering");
    void nextPage.offsetHeight;
    requestAnimationFrame(() => {
      if (token !== navToken) return;
      nextPage.classList.remove("is-entering");
      nextPage.classList.add("is-active");
      if (scrollTargetId) {
        setTimeout(() => document.getElementById(scrollTargetId)?.scrollIntoView({ behavior: "smooth" }), 180);
      }
    });
  }

  navItems.forEach((btn) => btn.addEventListener("click", () => navigateTo(btn.dataset.page)));
  document.querySelectorAll("[data-goto]").forEach((btn) => btn.addEventListener("click", () => navigateTo(btn.dataset.goto)));
  document.querySelectorAll("[data-jump-page]").forEach((btn) => {
    btn.addEventListener("click", () => navigateTo(btn.dataset.jumpPage, btn.dataset.jumpSec));
  });

  // ── Home: Segmented Battery Tiles + Charging Widget ─────────────────────────
  const displayedBatt = { left: 0, right: 0, case: 0 };

  function buildMetersOnce() {
    ["left", "right", "case"].forEach((slot) => {
      const m = document.getElementById(`meter-${slot}`);
      if (!m) return;
      m.innerHTML = "";
      for (let i = 0; i < 12; i++) {
        const d = document.createElement("div");
        d.className = "batt-seg";
        m.appendChild(d);
      }
    });
    const segWrap = document.getElementById("home-seg-bars");
    segWrap.innerHTML = "";
    for (let i = 0; i < 24; i++) {
      const d = document.createElement("div");
      d.className = "seg-bar";
      segWrap.appendChild(d);
    }
    const chgWrap = document.getElementById("charging-meter");
    chgWrap.innerHTML = "";
    for (let i = 0; i < 32; i++) {
      const d = document.createElement("div");
      d.className = "charging-seg";
      chgWrap.appendChild(d);
    }
    const ncWrap = document.getElementById("nc-strength-meter");
    if (ncWrap) {
      ncWrap.innerHTML = "";
      for (let i = 0; i < 32; i++) {
        const d = document.createElement("div");
        d.className = "meter-seg";
        ncWrap.appendChild(d);
      }
    }
  }

  function lerpRgb(c1, c2, t) {
    const r = Math.round(c1[0] + (c2[0] - c1[0]) * t);
    const g = Math.round(c1[1] + (c2[1] - c1[1]) * t);
    const b = Math.round(c1[2] + (c2[2] - c1[2]) * t);
    return `rgb(${r},${g},${b})`;
  }

  function chargeGradientColor(idx, total) {
    const t = idx / Math.max(1, total - 1);
    return t < 0.45
      ? lerpRgb([27, 20, 112], [75, 63, 224], t / 0.45)
      : lerpRgb([75, 63, 224], [79, 216, 255], (t - 0.45) / 0.55);
  }

  function ancGradientColor(idx, total) {
    const t = idx / Math.max(1, total - 1);
    return t < 0.5
      ? lerpRgb([15, 118, 110], [16, 185, 129], t / 0.5)
      : lerpRgb([16, 185, 129], [110, 231, 183], (t - 0.5) / 0.5);
  }

  function updateStatSlot(slot, colorVar, pct, charging) {
    const valEl = document.getElementById(`batt-${slot}-val`);
    const chgEl = document.getElementById(`batt-${slot}-chg`);
    const segs = document.querySelectorAll(`#meter-${slot} .batt-seg`);

    if (pct == null) {
      valEl.textContent = "Not available";
      valEl.classList.add("muted");
      if (chgEl) chgEl.textContent = "";
      segs.forEach((s) => { s.style.background = "var(--track)"; });
      displayedBatt[slot] = 0;
      return;
    }

    valEl.classList.remove("muted");
    if (chgEl) chgEl.textContent = charging ? "Charging" : "";
    const lit = Math.round((pct / 100) * 12);
    segs.forEach((s, i) => {
      s.style.transitionDelay = prefersReducedMotion() ? "0ms" : `${i * 12}ms`;
      s.style.background = i < lit ? `var(${colorVar})` : "var(--track)";
    });

    const from = displayedBatt[slot] || 0;
    tween(`batt_${slot}`, 360, easeOutCubic, (t) => {
      const v = Math.round(from + (pct - from) * t);
      valEl.textContent = `${v}%`;
      if (t >= 1) displayedBatt[slot] = pct;
    });
  }

  function renderBattery() {
    const b = state.battery;
    updateStatSlot("left", "--sky", b.left, b.charging_left);
    updateStatSlot("right", "--amber", b.right, b.charging_right);
    updateStatSlot("case", "--arc-case", b.case, b.charging_case);

    // Average readiness segmented bar (Ref 3)
    const vals = [b.left, b.right].filter((v) => v != null);
    const avg = vals.length ? Math.round(vals.reduce((a, c) => a + c, 0) / vals.length) : null;
    document.getElementById("home-avg-val").textContent = avg == null ? "Not available" : `${avg}%`;
    document.getElementById("home-avg-badge").textContent = avg == null ? "Offline" : `↑ ${avg}%`;
    const litCount = avg == null ? 0 : Math.round((avg / 100) * 24);
    const segs = document.querySelectorAll("#home-seg-bars .seg-bar");
    segs.forEach((el, i) => {
      el.style.transitionDelay = prefersReducedMotion() ? "0ms" : `${i * 10}ms`;
      el.classList.toggle("lit", i < litCount);
    });

    // Ref 6 Charging Card (shown only while charging)
    const isCharging = !!(b.charging_left || b.charging_right || b.charging_case);
    const chgCard = document.getElementById("charging-card");
    chgCard.style.display = isCharging ? "block" : "none";
    chgCard.classList.toggle("active-charge", isCharging);
    if (isCharging) {
      const chgPct = b.charging_case && b.case != null
        ? b.case
        : (b.charging_left && b.left != null ? b.left : (b.right ?? 0));
      document.getElementById("charging-pct").textContent = `${chgPct}%`;
      document.getElementById("charging-target").textContent = state.deviceName;
      const chgLit = Math.round((chgPct / 100) * 32);
      const chgSegs = document.querySelectorAll("#charging-meter .charging-seg");
      chgSegs.forEach((el, i) => {
        el.style.transitionDelay = prefersReducedMotion() ? "0ms" : `${i * 10}ms`;
        if (i < chgLit) {
          el.classList.add("lit");
          el.style.background = chargeGradientColor(i, 32);
        } else {
          el.classList.remove("lit");
          el.style.background = "";
        }
      });
    }
  }

  // ── Sound Control (Ref 2 Segmented + Ref 4 Stepper + Effects) ──────────────
  const MODE_LABELS = {
    ANC_SMART: "ANC • Smart",
    ANC_MAX: "ANC • Max",
    ANC_MODERATE: "ANC • Moderate",
    ANC_MILD: "ANC • Mild",
    TRANSPARENCY: "Transparency",
    OFF: "Off",
  };
  const STEP_META = {
    ANC_MILD: { name: "Mild", sub: "LIGHT", segs: 8 },
    ANC_MODERATE: { name: "Moderate", sub: "BALANCED", segs: 16 },
    ANC_MAX: { name: "Max", sub: "DEEP -50DB", segs: 26 },
    ANC_SMART: { name: "Smart", sub: "ADAPTIVE", segs: 32 },
  };

  function selectAncMode(modeName) {
    state.ancMode = modeName;
    if (modeName.startsWith("ANC_")) state.lastAncLevel = modeName;
    renderAncMode();
    api()?.set_anc_mode(modeName);
  }

  function renderAncMode() {
    const m = state.ancMode;
    const isAnc = m.startsWith("ANC_");
    const group = isAnc ? "cancelling" : m === "TRANSPARENCY" ? "transparency" : "off";
    const label = MODE_LABELS[m] || "Off";

    document.getElementById("home-anc-val").textContent = label;
    document.getElementById("nc-mode-badge").textContent = label;

    const idx = group === "cancelling" ? 0 : group === "transparency" ? 1 : 2;
    document.getElementById("nc-thumb").style.transform = `translate3d(${idx * 100}%, 0, 0)`;
    document.querySelectorAll("#nc-segmented .segmented-btn").forEach((btn) => {
      const sel = btn.dataset.ncGroup === group;
      btn.classList.toggle("active", sel);
      btn.setAttribute("aria-selected", String(sel));
    });

    const meta = isAnc ? (STEP_META[m] || STEP_META.ANC_MAX) : { name: "Off", sub: "INACTIVE", segs: 0 };
    document.getElementById("nc-strength-big").textContent = meta.name;
    document.getElementById("nc-strength-sub").textContent = meta.sub;
    document.getElementById("nc-strength-wrap").style.opacity = isAnc ? "1" : "0.55";
    const ncMeter = document.getElementById("nc-strength-meter");
    if (ncMeter) ncMeter.setAttribute("aria-valuenow", String(meta.segs));

    document.querySelectorAll("#nc-strength-meter .meter-seg").forEach((el, i) => {
      el.style.transitionDelay = prefersReducedMotion() ? "0ms" : `${i * 8}ms`;
      el.style.background = i < meta.segs ? ancGradientColor(i, 32) : "var(--track)";
    });

    document.querySelectorAll(".stepper-lvl").forEach((btn) => {
      btn.className = btn.dataset.ancLevel === m ? "btn-primary stepper-lvl" : "btn-secondary stepper-lvl";
    });
  }

  document.querySelectorAll("#nc-segmented .segmented-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      const g = btn.dataset.ncGroup;
      selectAncMode(g === "cancelling" ? state.lastAncLevel : g === "transparency" ? "TRANSPARENCY" : "OFF");
    });
  });

  document.querySelectorAll(".stepper-lvl").forEach((btn) => {
    btn.addEventListener("click", () => selectAncMode(btn.dataset.ancLevel));
  });

  document.getElementById("nc-strength-meter").addEventListener("click", (e) => {
    const r = e.currentTarget.getBoundingClientRect();
    const rel = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width));
    const lvl = rel < 0.25 ? "ANC_MILD" : rel < 0.5 ? "ANC_MODERATE" : rel < 0.8 ? "ANC_MAX" : "ANC_SMART";
    selectAncMode(lvl);
  });

  document.getElementById("nc-strength-meter").addEventListener("keydown", (e) => {
    const levels = ["ANC_MILD", "ANC_MODERATE", "ANC_MAX", "ANC_SMART"];
    let idx = levels.indexOf(state.ancMode);
    if (idx < 0) idx = 2;
    if (e.key === "ArrowRight" || e.key === "ArrowUp") {
      e.preventDefault();
      selectAncMode(levels[Math.min(levels.length - 1, idx + 1)]);
    } else if (e.key === "ArrowLeft" || e.key === "ArrowDown") {
      e.preventDefault();
      selectAncMode(levels[Math.max(0, idx - 1)]);
    }
  });

  function renderSoundEffects() {
    [
      ["sw-vol-enhancer", null, state.volumeEnhancer],
      ["sw-spatial", "lbl-spatial-state", state.spatialAudio],
      ["sw-game-mode", "lbl-game-state", state.gameMode],
      ["sw-hi-res", "lbl-hires-state", state.hiRes],
    ].forEach(([swId, lblId, val]) => {
      const sw = document.getElementById(swId);
      if (sw) {
        sw.classList.toggle("on", !!val);
        sw.setAttribute("aria-checked", String(!!val));
        sw.setAttribute("aria-pressed", String(!!val));
      }
      if (lblId) {
        const lbl = document.getElementById(lblId);
        if (lbl) lbl.textContent = val ? "On" : "Off";
      }
    });
  }

  document.getElementById("sw-vol-enhancer").addEventListener("click", () => {
    state.volumeEnhancer = !state.volumeEnhancer; renderSoundEffects(); api()?.set_volume_enhancer(state.volumeEnhancer);
  });
  document.getElementById("sw-spatial").addEventListener("click", () => {
    state.spatialAudio = !state.spatialAudio; renderSoundEffects(); api()?.set_spatial_audio(state.spatialAudio);
  });
  document.getElementById("sw-game-mode").addEventListener("click", () => {
    state.gameMode = !state.gameMode; renderSoundEffects(); api()?.set_game_mode(state.gameMode);
  });
  document.getElementById("sw-hi-res").addEventListener("click", () => {
    state.hiRes = !state.hiRes; renderSoundEffects(); api()?.set_hi_res(state.hiRes);
  });

  // ── Equalizer (Charge-Info Style Segmented Meters per Band) ────────────────
  const eqPresetsEl = document.getElementById("eq-presets");
  const eqBandsEl = document.getElementById("eq-bands");
  const BAND_PALETTES = [
    [[180, 83, 9], [245, 158, 11], [253, 224, 71]],   // 60 Hz: Amber -> Gold
    [[194, 65, 12], [249, 115, 22], [253, 186, 116]], // 230 Hz: Warm Orange
    [[15, 118, 110], [20, 184, 166], [94, 234, 212]], // 910 Hz: Teal -> Mint
    [[29, 78, 216], [59, 130, 246], [147, 197, 253]], // 3.6 kHz: Cobalt -> Sky
    [[109, 40, 217], [139, 92, 246], [196, 181, 253]],// 7.5 kHz: Violet -> Lavender
    [[190, 24, 93], [236, 72, 153], [249, 168, 212]], // 14 kHz: Rose -> Pink
  ];

  function bandGradientColor(bandIdx, segIdx, total) {
    const [c0, c1, c2] = BAND_PALETTES[bandIdx];
    const t = segIdx / Math.max(1, total - 1);
    return t < 0.5 ? lerpRgb(c0, c1, t / 0.5) : lerpRgb(c1, c2, (t - 0.5) / 0.5);
  }

  function buildEqualizerUI() {
    eqPresetsEl.innerHTML = "";
    Object.keys(EQ_PRESETS).forEach((name) => {
      const b = document.createElement("button");
      b.className = "btn-secondary";
      b.textContent = name;
      b.dataset.preset = name;
      b.addEventListener("click", () => {
        state.eqPreset = name;
        if (name !== "Custom") state.eqGains = [...EQ_PRESETS[name]];
        renderEqualizer();
        pushEqToBackend();
      });
      eqPresetsEl.appendChild(b);
    });

    eqBandsEl.innerHTML = "";
    EQ_BANDS.forEach((label, idx) => {
      const box = document.createElement("div");
      box.className = "meter-box";
      box.innerHTML = `
        <div class="meter-head">
          <span class="mono" style="font-size:13px;color:var(--text-2);">${label}</span>
          <span class="mono-chip" id="eq-chip-${idx}">0.0 dB</span>
        </div>
        <div class="meter-bar-24" id="eq-meter-${idx}" tabindex="0" role="slider" aria-label="${label} equalizer gain" aria-valuemin="-6" aria-valuemax="6" aria-valuenow="0"></div>
      `;
      const meter = box.querySelector(`#eq-meter-${idx}`);
      for (let s = 0; s < 24; s++) {
        const seg = document.createElement("div");
        seg.className = "meter-seg";
        meter.appendChild(seg);
      }
      const updateFromX = (clientX) => {
        const rect = meter.getBoundingClientRect();
        const rel = Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
        const db = Math.round((-6 + rel * 12) * 2) / 2;
        state.eqGains[idx] = Math.max(-6, Math.min(6, db));
        state.eqPreset = "Custom";
        renderEqualizer();
      };
      meter.addEventListener("pointerdown", (e) => {
        meter.setPointerCapture(e.pointerId);
        meter.dataset.drag = "1";
        updateFromX(e.clientX);
      });
      meter.addEventListener("pointermove", (e) => {
        if (meter.dataset.drag === "1") updateFromX(e.clientX);
      });
      const end = () => {
        if (meter.dataset.drag === "1") {
          delete meter.dataset.drag;
          pushEqToBackend();
        }
      };
      meter.addEventListener("pointerup", end);
      meter.addEventListener("pointercancel", end);
      meter.addEventListener("keydown", (e) => {
        if (e.key === "ArrowRight" || e.key === "ArrowUp") {
          e.preventDefault();
          state.eqGains[idx] = Math.min(6, Math.round((state.eqGains[idx] + 0.5) * 2) / 2);
          state.eqPreset = "Custom";
          renderEqualizer();
          pushEqToBackend();
        } else if (e.key === "ArrowLeft" || e.key === "ArrowDown") {
          e.preventDefault();
          state.eqGains[idx] = Math.max(-6, Math.round((state.eqGains[idx] - 0.5) * 2) / 2);
          state.eqPreset = "Custom";
          renderEqualizer();
          pushEqToBackend();
        }
      });
      eqBandsEl.appendChild(box);
    });
  }

  function renderEqualizer() {
    document.getElementById("eq-apo-status").textContent = state.eqApoText;
    document.querySelectorAll("#eq-presets button").forEach((b) => {
      b.className = b.dataset.preset === state.eqPreset ? "btn-primary" : "btn-secondary";
    });
    state.eqGains.forEach((g, idx) => {
      const lit = Math.max(1, Math.round(((g + 6) / 12) * 24));
      const chip = document.getElementById(`eq-chip-${idx}`);
      if (chip) chip.textContent = `${g > 0 ? "+" : ""}${g.toFixed(1)} dB`;
      const segs = document.querySelectorAll(`#eq-meter-${idx} .meter-seg`);
      segs.forEach((s, i) => {
        s.style.background = i < lit ? bandGradientColor(idx, i, 24) : "var(--track)";
      });
    });
  }

  function pushEqToBackend() {
    api()?.set_eq(state.eqPreset, state.eqGains).then((res) => {
      if (res && res.status) {
        state.eqApoText = res.status;
        document.getElementById("eq-apo-status").textContent = res.status;
      }
    });
  }

  document.getElementById("btn-eq-reset").addEventListener("click", () => {
    state.eqPreset = "Balanced";
    state.eqGains = [0, 0, 0, 0, 0, 0];
    renderEqualizer();
    pushEqToBackend();
  });

  // ── Toast & Reusable <Select> Component ──────────────────────────────────
  const toastContainer = document.getElementById("toast-container");
  function showToast(message) {
    if (!toastContainer) return;
    const t = document.createElement("div");
    t.className = "toast";
    t.textContent = message;
    toastContainer.appendChild(t);
    requestAnimationFrame(() => t.classList.add("open"));
    setTimeout(() => {
      t.classList.remove("open");
      setTimeout(() => t.remove(), prefersReducedMotion() ? 0 : 180);
    }, 2600);
  }

  const selectPortal = document.getElementById("select-portal");
  const CHEVRONS_SVG = `<svg class="select-chevrons" viewBox="0 0 10 14" aria-hidden="true"><path d="M5 1.5L8.5 5.5H1.5L5 1.5Z" fill="currentColor"/><path d="M5 12.5L1.5 8.5H8.5L5 12.5Z" fill="currentColor"/></svg>`;
  let activeSelect = null;

  function closeActiveSelect(immediate = false, restoreFocus = false) {
    if (!activeSelect) return;
    const closing = activeSelect;
    activeSelect = null;
    closing.cleanup(immediate, restoreFocus);
  }

  function createSelect({ mountEl, rowEl, label, value, options, mutedValue = null, renderFooter = null, onChange }) {
    let currentValue = value;
    let isOpen = false;
    let menuEl = null;
    let closeTimer = null;
    let swapTimer = null;

    const trigger = document.createElement("button");
    trigger.type = "button";
    trigger.className = "select-trigger";
    trigger.setAttribute("role", "combobox");
    trigger.setAttribute("aria-expanded", "false");
    trigger.setAttribute("aria-haspopup", "listbox");
    trigger.setAttribute("aria-label", label);

    const labelSpan = document.createElement("span");
    labelSpan.className = "select-trigger-label";
    trigger.appendChild(labelSpan);
    trigger.insertAdjacentHTML("beforeend", CHEVRONS_SVG);
    mountEl.innerHTML = "";
    mountEl.appendChild(trigger);

    function getLabel(val) {
      return options.find((o) => o.value === val)?.label ?? String(val);
    }

    function syncTriggerText(animateSwap = false) {
      if (swapTimer) {
        clearTimeout(swapTimer);
        swapTimer = null;
        labelSpan.classList.remove("is-swapping");
      }
      const text = getLabel(currentValue);
      trigger.classList.toggle("is-muted", mutedValue !== null && currentValue === mutedValue);
      if (animateSwap && !prefersReducedMotion()) {
        labelSpan.classList.add("is-swapping");
        swapTimer = setTimeout(() => {
          swapTimer = null;
          labelSpan.textContent = text;
          labelSpan.classList.remove("is-swapping");
        }, 60);
      } else {
        labelSpan.textContent = text;
      }
    }
    syncTriggerText(false);

    function openMenu() {
      if (isOpen) return;
      closeActiveSelect(true, false);
      isOpen = true;
      trigger.setAttribute("aria-expanded", "true");

      menuEl = document.createElement("div");
      menuEl.className = "select-menu";

      const headerBtn = document.createElement("button");
      headerBtn.type = "button";
      headerBtn.className = "select-menu-header";
      headerBtn.setAttribute("aria-label", `${label} (${getLabel(currentValue)})`);
      headerBtn.innerHTML = `<span class="select-menu-header-label">${getLabel(currentValue)}</span>${CHEVRONS_SVG}`;
      headerBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        closeActiveSelect(false, true);
      });
      menuEl.appendChild(headerBtn);

      const listEl = document.createElement("div");
      listEl.className = "select-menu-list";
      listEl.setAttribute("role", "listbox");
      listEl.setAttribute("aria-label", label);

      let activeIdx = Math.max(0, options.findIndex((o) => o.value === currentValue));
      const optionEls = [];

      function updateActiveHighlight(scrollIntoView = false) {
        optionEls.forEach((btn, i) => {
          btn.classList.toggle("is-active", i === activeIdx);
          if (i === activeIdx && scrollIntoView) {
            btn.scrollIntoView({ block: "nearest" });
          }
        });
      }

      function updateScrollFades() {
        const canTop = listEl.scrollTop > 2;
        const canBottom = listEl.scrollTop + listEl.clientHeight < listEl.scrollHeight - 2;
        listEl.classList.toggle("can-scroll-top", canTop);
        listEl.classList.toggle("can-scroll-bottom", canBottom);
      }

      function selectOption(opt, idx) {
        activeIdx = idx;
        optionEls.forEach((btn, i) => {
          const sel = i === idx;
          btn.classList.toggle("is-selected", sel);
          btn.setAttribute("aria-selected", String(sel));
        });
        const prevVal = currentValue;
        currentValue = opt.value;
        syncTriggerText(true);
        const headerLbl = headerBtn.querySelector(".select-menu-header-label");
        if (headerLbl) headerLbl.textContent = opt.label;

        const delay = prefersReducedMotion() ? 0 : 120;
        closeTimer = setTimeout(() => closeActiveSelect(false, true), delay);

        try {
          const res = onChange?.(opt.value, prevVal);
          if (res && typeof res.then === "function") {
            res.then((ok) => {
              if (ok === false) {
                currentValue = prevVal;
                syncTriggerText(false);
                showToast("Couldn't update. Try again.");
              }
            }).catch(() => {
              currentValue = prevVal;
              syncTriggerText(false);
              showToast("Couldn't update. Try again.");
            });
          }
        } catch (_) {
          currentValue = prevVal;
          syncTriggerText(false);
          showToast("Couldn't update. Try again.");
        }
      }

      options.forEach((opt, idx) => {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = `select-option${opt.value === currentValue ? " is-selected" : ""}`;
        btn.style.setProperty("--opt-i", String(idx));
        btn.setAttribute("role", "option");
        btn.setAttribute("aria-selected", String(opt.value === currentValue));
        btn.innerHTML = `<span class="select-option-label">${opt.label}</span>`;
        btn.addEventListener("mouseenter", () => {
          activeIdx = idx;
          updateActiveHighlight(false);
        });
        btn.addEventListener("click", (e) => {
          e.stopPropagation();
          selectOption(opt, idx);
        });
        optionEls.push(btn);
        listEl.appendChild(btn);

        if (renderFooter) {
          const extra = renderFooter(opt.value);
          if (extra) listEl.appendChild(extra);
        }
      });

      listEl.addEventListener("scroll", updateScrollFades);
      menuEl.appendChild(listEl);
      selectPortal.appendChild(menuEl);

      // Position via trigger's getBoundingClientRect(), right-aligned with 16px margin
      const tRect = trigger.getBoundingClientRect();
      const menuW = Math.max(200, Math.round(tRect.width));
      menuEl.style.width = `${menuW}px`;
      const left = Math.max(16, Math.min(window.innerWidth - menuW - 16, tRect.right - menuW));
      menuEl.style.left = `${left}px`;

      const menuH = Math.min(320, menuEl.scrollHeight || 320);
      const roomBelow = window.innerHeight - tRect.top - 16;
      const flipUp = roomBelow < menuH && tRect.top - 16 >= menuH;
      if (flipUp) {
        menuEl.classList.add("flip-up");
        menuEl.style.top = `${Math.max(16, tRect.top - menuH - 4)}px`;
      } else {
        menuEl.style.top = `${Math.max(16, Math.min(window.innerHeight - menuH - 16, tRect.top))}px`;
      }

      updateActiveHighlight(false);
      updateScrollFades();

      if (prefersReducedMotion()) {
        menuEl.classList.add("open");
      } else {
        requestAnimationFrame(() => {
          if (menuEl) menuEl.classList.add("open");
        });
      }

      function onDocPointerDown(e) {
        if (menuEl && !menuEl.contains(e.target) && !trigger.contains(e.target) && !(rowEl && rowEl.contains(e.target))) {
          closeActiveSelect(false, false);
        }
      }

      function onDocKeyDown(e) {
        if (!isOpen) return;
        if (e.key === "Escape") {
          e.preventDefault();
          closeActiveSelect(false, true);
        } else if (e.key === "ArrowDown") {
          e.preventDefault();
          activeIdx = (activeIdx + 1) % options.length;
          updateActiveHighlight(true);
        } else if (e.key === "ArrowUp") {
          e.preventDefault();
          activeIdx = (activeIdx - 1 + options.length) % options.length;
          updateActiveHighlight(true);
        } else if (e.key === "Home") {
          e.preventDefault();
          activeIdx = 0;
          updateActiveHighlight(true);
        } else if (e.key === "End") {
          e.preventDefault();
          activeIdx = options.length - 1;
          updateActiveHighlight(true);
        } else if (e.key === "Enter" || (e.key === " " && e.target.tagName !== "INPUT")) {
          e.preventDefault();
          selectOption(options[activeIdx], activeIdx);
        } else if (e.key.length === 1 && /^[a-z0-9]$/i.test(e.key)) {
          const ch = e.key.toLowerCase();
          for (let offset = 1; offset <= options.length; offset++) {
            const idx = (activeIdx + offset) % options.length;
            if (options[idx].label.toLowerCase().startsWith(ch)) {
              activeIdx = idx;
              updateActiveHighlight(true);
              break;
            }
          }
        }
      }

      function onWindowResize() {
        closeActiveSelect(true, false);
      }

      document.addEventListener("pointerdown", onDocPointerDown);
      document.addEventListener("keydown", onDocKeyDown);
      window.addEventListener("resize", onWindowResize);

      activeSelect = {
        cleanup(immediate, restoreFocus) {
          if (!isOpen) return;
          isOpen = false;
          if (closeTimer) { clearTimeout(closeTimer); closeTimer = null; }
          trigger.setAttribute("aria-expanded", "false");
          document.removeEventListener("pointerdown", onDocPointerDown);
          document.removeEventListener("keydown", onDocKeyDown);
          window.removeEventListener("resize", onWindowResize);
          const elToRemove = menuEl;
          menuEl = null;
          if (elToRemove) {
            if (immediate || prefersReducedMotion()) {
              elToRemove.remove();
            } else {
              elToRemove.classList.remove("open");
              elToRemove.classList.add("closing");
              setTimeout(() => elToRemove.remove(), 130);
            }
          }
          if (restoreFocus) trigger.focus();
        },
      };
    }

    trigger.addEventListener("click", (e) => {
      e.stopPropagation();
      if (isOpen) closeActiveSelect(false, true);
      else openMenu();
    });

    trigger.addEventListener("keydown", (e) => {
      if (!isOpen && (e.key === "Enter" || e.key === " " || e.key === "ArrowDown" || e.key === "ArrowUp")) {
        e.preventDefault();
        openMenu();
      }
    });

    if (rowEl) {
      rowEl.addEventListener("click", (e) => {
        if (trigger.contains(e.target)) return;
        if (isOpen) closeActiveSelect(false, true);
        else openMenu();
      });
    }

    return {
      setValue(nextVal) {
        currentValue = nextVal;
        syncTriggerText(false);
      },
    };
  }

  // ── Device Controls & Touch Control Selects ────────────────────────────────
  const gestureSelects = {};
  const GESTURE_ROW_TITLES = { double: "double-tap action", triple: "triple-tap action", hold: "touch and hold action" };

  ["left", "right"].forEach((side) => {
    ["double", "triple", "hold"].forEach((gKey) => {
      const fullKey = `${side}:${gKey}`;
      const mountEl = document.getElementById(`select-${side}-${gKey}`);
      const rowEl = document.querySelector(`[data-gesture-side="${side}"][data-gesture-key="${gKey}"]`);
      if (!mountEl) return;

      const opts = (gKey === "double" ? DOUBLE_OPTS : gKey === "triple" ? TRIPLE_OPTS : HOLD_OPTS).map((code) => ({
        value: code,
        label: GESTURE_LABELS[code],
      }));

      gestureSelects[fullKey] = createSelect({
        mountEl,
        rowEl,
        label: `${side === "left" ? "Left" : "Right"} earbud, ${GESTURE_ROW_TITLES[gKey]}`,
        value: state.gestures[fullKey] ?? 0x00,
        options: opts,
        mutedValue: 0x00,
        renderFooter: gKey !== "hold" ? null : (optVal) => {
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
              let nextMask = state.ancCycleMask;
              if (cb.checked) nextMask |= bit; else nextMask &= ~bit;
              if (nextMask === 0) { cb.checked = true; return; }
              state.ancCycleMask = nextMask;
              api()?.set_anc_cycle(nextMask);
            });
            lbl.appendChild(cb);
            lbl.appendChild(document.createTextNode(label));
            cycleBox.appendChild(lbl);
          });
          return cycleBox;
        },
        onChange: (code, prevCode) => {
          state.gestures[fullKey] = code;
          const hintEl = document.getElementById(`val-${side}-${gKey}`);
          if (hintEl) hintEl.textContent = GESTURE_LABELS[code] || "None";
          const revert = () => {
            state.gestures[fullKey] = prevCode;
            if (hintEl) hintEl.textContent = GESTURE_LABELS[prevCode] || "None";
            return false;
          };
          const call = api()?.set_gesture(side, gKey, code);
          if (call && typeof call.then === "function") {
            return call.then((ok) => (ok === false ? revert() : true)).catch(revert);
          }
          return true;
        },
      });
    });
  });

  function renderDeviceControls() {
    ["left", "right"].forEach((side) => {
      ["double", "triple", "hold"].forEach((key) => {
        const fullKey = `${side}:${key}`;
        const code = state.gestures[fullKey] ?? 0x00;
        const el = document.getElementById(`val-${side}-${key}`);
        if (el) el.textContent = GESTURE_LABELS[code] || "None";
        gestureSelects[fullKey]?.setValue(code);
      });
    });
    const swInEar = document.getElementById("sw-in-ear");
    swInEar.classList.toggle("on", !!state.inEar);
    swInEar.setAttribute("aria-checked", String(!!state.inEar));
    swInEar.setAttribute("aria-pressed", String(!!state.inEar));
  }

  document.getElementById("sw-in-ear").addEventListener("click", () => {
    state.inEar = !state.inEar;
    renderDeviceControls();
    api()?.set_in_ear(state.inEar);
  });

  // ── Connections (Ref 2 Rows) ───────────────────────────────────────────────
  function renderConnections() {
    const swDual = document.getElementById("sw-dual");
    swDual.classList.toggle("on", !!state.dualEnabled);
    swDual.setAttribute("aria-checked", String(!!state.dualEnabled));
    swDual.setAttribute("aria-pressed", String(!!state.dualEnabled));

    const badge = document.getElementById("nav-conn-badge");
    const dot = document.getElementById("nav-dot-badge");
    const activeCount = state.devices.filter((d) => d.connected).length;
    if (activeCount > 0) {
      badge.style.display = "inline-block";
      badge.textContent = String(activeCount);
      dot.classList.add("visible");
    } else {
      badge.style.display = "none";
      dot.classList.remove("visible");
    }

    const list = document.getElementById("connections-list");
    list.innerHTML = "";
    if (!state.devices.length) {
      list.innerHTML = `<div class="row-hint" style="padding:18px 0;text-align:center;">${
        state.connected ? "No paired devices reported yet. Click Refresh." : "Connect your earbuds to view paired devices."
      }</div>`;
      return;
    }

    const sorted = [...state.devices].sort(
      (a, b) => Number(b.connected) - Number(a.connected) || Number(b.is_this_device) - Number(a.is_this_device)
    );

    sorted.forEach((d, idx) => {
      if (idx > 0) {
        const div = document.createElement("div");
        div.className = "hairline";
        div.style.margin = "4px 0";
        list.appendChild(div);
      }
      const row = document.createElement("div");
      row.className = "row-item";
      const meta = [d.connected ? "Connected" : "Disconnected", d.is_this_device ? "This PC" : null, d.is_playing ? "Playing" : null, d.mac]
        .filter(Boolean).join(" • ");
      row.innerHTML = `
        <div style="min-width:0;flex:1;">
          <div class="row-title">${d.name}</div>
          <div class="row-hint">${meta}</div>
        </div>
        <div class="conn-actions" style="display:flex;align-items:center;gap:8px;"></div>
      `;
      const actions = row.querySelector(".conn-actions");
      if (d.is_this_device) {
        const b = document.createElement("span");
        b.className = "mono-badge ok";
        b.textContent = "This PC";
        actions.appendChild(b);
      } else {
        const btnAct = document.createElement("button");
        btnAct.className = d.connected ? "btn-secondary" : "btn-primary";
        btnAct.textContent = d.connected ? "Disconnect" : "Connect";
        btnAct.addEventListener("click", () => api()?.device_action(d.mac_hex, d.connected ? 0 : 1));
        actions.appendChild(btnAct);

        const btnForget = document.createElement("button");
        btnForget.className = "btn-destructive";
        btnForget.textContent = "Forget";
        btnForget.addEventListener("click", () => api()?.device_action(d.mac_hex, 2));
        actions.appendChild(btnForget);
      }
      list.appendChild(row);
    });
  }

  document.getElementById("sw-dual").addEventListener("click", () => {
    state.dualEnabled = !state.dualEnabled; renderConnections(); api()?.set_dual_connection(state.dualEnabled);
  });
  document.getElementById("btn-refresh-conns").addEventListener("click", () => api()?.refresh_connections());

  // ── App Settings (Theme Override + Windows Accent) & Rename ────────────────
  function renderThemeSelector() {
    const idx = state.themeOverride === "auto" ? 0 : state.themeOverride === "dark" ? 1 : 2;
    document.getElementById("theme-thumb").style.transform = `translate3d(${idx * 100}%, 0, 0)`;
    document.querySelectorAll("#theme-segmented .segmented-btn").forEach((b) => {
      const sel = b.dataset.themeMode === state.themeOverride;
      b.classList.toggle("active", sel);
      b.setAttribute("aria-selected", String(sel));
    });
  }

  document.querySelectorAll("#theme-segmented .segmented-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.themeOverride = btn.dataset.themeMode;
      renderThemeSelector();
      api()?.set_theme_override(state.themeOverride);
    });
  });

  document.querySelectorAll('[role="tablist"]').forEach((tablist) => {
    tablist.addEventListener("keydown", (e) => {
      const tabs = Array.from(tablist.querySelectorAll('[role="tab"]'));
      const cur = tabs.indexOf(document.activeElement);
      if (cur < 0) return;
      let next = cur;
      if (e.key === "ArrowRight") next = (cur + 1) % tabs.length;
      else if (e.key === "ArrowLeft") next = (cur - 1 + tabs.length) % tabs.length;
      else if (e.key === "Home") next = 0;
      else if (e.key === "End") next = tabs.length - 1;
      else return;
      e.preventDefault();
      tabs[next].focus();
      tabs[next].click();
    });
  });

  document.getElementById("sw-startup").addEventListener("click", () => {
    state.startup = !state.startup;
    const sw = document.getElementById("sw-startup");
    sw.classList.toggle("on", state.startup);
    sw.setAttribute("aria-checked", String(state.startup));
    sw.setAttribute("aria-pressed", String(state.startup));
    api()?.set_startup(state.startup);
  });
  document.getElementById("btn-hide-tray").addEventListener("click", () => api()?.hide_to_tray());
  document.getElementById("btn-settings-reconnect").addEventListener("click", () => api()?.reconnect());
  document.getElementById("btn-reconnect").addEventListener("click", () => api()?.reconnect());
  document.getElementById("btn-exit-app").addEventListener("click", () => api()?.exit_app());

  const renameModal = document.getElementById("rename-modal");
  const renameInput = document.getElementById("rename-input");
  const submitRename = () => {
    const name = renameInput.value.trim();
    if (name) {
      state.deviceName = name;
      renderConnectionHeader();
      document.getElementById("charging-target").textContent = name;
      api()?.set_device_name(name);
    }
    renameModal.classList.remove("open");
  };
  document.getElementById("btn-rename").addEventListener("click", () => {
    renameInput.value = state.deviceName;
    renameModal.classList.add("open");
    renameInput.focus();
    renameInput.select();
  });
  document.getElementById("rename-cancel").addEventListener("click", () => renameModal.classList.remove("open"));
  document.getElementById("rename-save").addEventListener("click", submitRename);
  renameInput.addEventListener("keydown", (e) => {
    if (e.key === "Enter") submitRename();
    else if (e.key === "Escape") renameModal.classList.remove("open");
  });
  renameModal.addEventListener("click", (e) => {
    if (e.target === renameModal) renameModal.classList.remove("open");
  });

  function renderConnectionHeader() {
    document.getElementById("topbar-title").textContent = state.deviceName;
    document.getElementById("sidebar-device-name").textContent = state.deviceName;
    document.getElementById("home-device-name").textContent = state.deviceName;
    document.getElementById("details-name").textContent = state.deviceName;

    const badge = document.getElementById("home-conn-badge");
    badge.textContent = state.connected ? "Connected" : "Offline";
    badge.classList.toggle("ok", state.connected);

    document.getElementById("sidebar-dot").classList.toggle("connected", state.connected);
    document.getElementById("sidebar-status-txt").textContent = state.connected ? "Connected" : "Disconnected";

    const dStatus = document.getElementById("details-status");
    dStatus.textContent = state.connected ? "Connected" : "Disconnected";
    dStatus.classList.toggle("ok", state.connected);
  }

  window.__applyTheme = (theme) => {
    if (!theme) return;
    document.documentElement.setAttribute("data-theme", theme.mode === "Light" ? "light" : "dark");
    if (theme.accentHex) document.documentElement.style.setProperty("--blue", theme.accentHex);
    if (theme.override) state.themeOverride = theme.override;
    renderThemeSelector();
    document.getElementById("settings-theme-val").textContent =
      state.themeOverride === "auto" ? `Auto (Windows • ${theme.mode})` : `${theme.mode} (Manual)`;
  };

  window.__budsUpdate = (patch) => {
    if (!patch) return;
    if ("connected" in patch) state.connected = !!patch.connected;
    if ("connDesc" in patch) state.connDesc = patch.connDesc;
    if ("deviceName" in patch) state.deviceName = patch.deviceName;
    if ("ancMode" in patch) state.ancMode = patch.ancMode;
    if ("battery" in patch) state.battery = patch.battery;
    if ("gestures" in patch) state.gestures = { ...state.gestures, ...patch.gestures };
    if ("ancCycleMask" in patch) state.ancCycleMask = patch.ancCycleMask;
    if ("inEar" in patch) state.inEar = !!patch.inEar;
    if ("volumeEnhancer" in patch) state.volumeEnhancer = !!patch.volumeEnhancer;
    if ("spatialAudio" in patch) state.spatialAudio = !!patch.spatialAudio;
    if ("gameMode" in patch) state.gameMode = !!patch.gameMode;
    if ("hiRes" in patch) state.hiRes = !!patch.hiRes;
    if ("dualEnabled" in patch) state.dualEnabled = !!patch.dualEnabled;
    if ("devices" in patch) state.devices = patch.devices || [];
    if ("eqPreset" in patch) state.eqPreset = patch.eqPreset;
    if ("eqGains" in patch) state.eqGains = patch.eqGains;
    if ("eqApoText" in patch) {
      state.eqApoText = patch.eqApoText;
      document.getElementById("about-eq-apo").textContent = patch.eqApoText;
    }
    if ("startup" in patch) {
      state.startup = !!patch.startup;
      const sw = document.getElementById("sw-startup");
      sw.classList.toggle("on", state.startup);
      sw.setAttribute("aria-checked", String(state.startup));
      sw.setAttribute("aria-pressed", String(state.startup));
    }

    renderConnectionHeader();
    renderAncMode();
    renderSoundEffects();
    renderBattery();
    renderEqualizer();
    renderDeviceControls();
    renderConnections();
  };

  buildMetersOnce();
  buildEqualizerUI();
  renderConnectionHeader();
  renderAncMode();
  renderSoundEffects();
  renderBattery();
  renderEqualizer();
  renderDeviceControls();
  renderConnections();
  renderThemeSelector();
  moveNavHighlight(document.querySelector(".nav-item.active"), true);

  window.addEventListener("pywebviewready", () => {
    api()?.get_initial_state().then((init) => {
      if (init && init.theme) window.__applyTheme(init.theme);
      if (init && init.state) window.__budsUpdate(init.state);
    });
  });
})();
