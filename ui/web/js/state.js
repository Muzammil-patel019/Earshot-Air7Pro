// What the pages show, and small helpers every window uses.
window.BudsApp = (() => {
  const $ = (id) => document.getElementById(id);
  const api = () => window.pywebview?.api;
  const prefersReducedMotion = () => matchMedia("(prefers-reduced-motion: reduce)").matches;

  // Python sends the real values once the page has loaded; see `self.state` in gui.py.
  const state = {
    page: "home",
    connected: false,
    deviceName: "realme Buds Air 7",
    ancMode: "OFF",
    lastAncLevel: "ANC_MAX",
    battery: {
      left: null,
      right: null,
      case: null,
      charging_left: false,
      charging_right: false,
      charging_case: false,
    },
    batteryEstimate: { left: null, right: null }, // minutes
    gestures: {}, // empty until the buds have reported them
    ancCycleMask: 0x0b,
    inEar: true,
    volumeEnhancer: false,
    spatialAudio: false,
    gameMode: false,
    hiRes: false,
    dualEnabled: true,
    devices: [],
    eqPreset: "Balanced",
    eqGains: [0, 0, 0, 0, 0, 0],
    eqCustomGains: null,
    eqApoText: "Checking Equalizer APO...",
    startup: false,
    connectCard: true,
    liveFolder: null,
    walkLock: false,
    walkLockDelay: 10,
    themeOverride: "auto",
    version: "",
  };

  // Codes as the buds use them. The last three exist on other models that share the protocol.
  const GESTURE_LABELS = {
    0x00: "None",
    0x01: "Play/Pause",
    0x03: "Voice Assistant",
    0x04: "Voice Assistant",
    0x05: "Previous track",
    0x06: "Next track",
    0x08: "Switch noise control modes",
    0x0b: "Volume up",
    0x0c: "Volume down",
    0x0d: "Switch device",
    0x11: "Game mode",
    0x1a: "AI translate",
    0x1b: "AI translate",
    0x1f: "AI assistant",
  };

  // What the Buds Air 7 accepts for each gesture
  const GESTURE_OPTIONS = {
    double: [0x01, 0x06, 0x05, 0x04, 0x00],
    triple: [0x06, 0x05, 0x0b, 0x0c, 0x04, 0x11, 0x00],
    hold: [0x08, 0x04, 0x11, 0x00],
  };
  const ANC_CYCLE_BITS = [
    { bit: 1, label: "Off" },
    { bit: 2, label: "Transparency" },
    { bit: 8, label: "Noise cancellation" },
  ];

  const EQ_PRESETS = {
    Balanced: [0, 0, 0, 0, 0, 0],
    "Bass Boost": [4.5, 3.0, 0.5, 0, 0.5, 1.0],
    Serenade: [-1.0, 1.0, 3.0, 3.5, 2.0, 0.5],
    "Clear Vocals": [-2.0, -0.5, 2.5, 4.0, 2.5, 1.0],
    Custom: [0, 0, 0, 0, 0, 0],
  };

  const applyTheme = ({ mode }) =>
    document.documentElement.setAttribute("data-theme", mode === "Light" ? "light" : "dark");

  // Arrow keys, Home and End move through a row of tabs.
  function addTabKeys(tablist) {
    tablist.addEventListener("keydown", (e) => {
      const tabs = [...tablist.querySelectorAll('[role="tab"]')];
      const at = tabs.indexOf(document.activeElement);
      const next = {
        ArrowRight: (at + 1) % tabs.length,
        ArrowLeft: (at - 1 + tabs.length) % tabs.length,
        Home: 0,
        End: tabs.length - 1,
      }[e.key];
      if (at < 0 || next == null) return;
      e.preventDefault();
      tabs[next].focus();
      tabs[next].click();
    });
  }

  return {
    $,
    api,
    prefersReducedMotion,
    state,
    GESTURE_LABELS,
    GESTURE_OPTIONS,
    ANC_CYCLE_BITS,
    EQ_PRESETS,
    applyTheme,
    addTabKeys,
  };
})();
