// Presentation follows the active route. Hardware writes require a verified Air profile.
(() => {
  const app = window.BudsApp;
  const { $, state: s, api } = app;
  const current = () => s.profileSession ?? s.outputId;
  const verified = () => s.connected && s.vendor && !s.standard && s.airControls && s.hasAnc;
  const available = () => s.connected && !s.missing && app.isAir(s);
  let editing, restoring = false;
  function panel(open) {
    editing = open ? current() : undefined;
    $("color-panel").hidden = open;
    $("profile-panel").hidden = !open;
    $("page-color").dataset.title = open ? "Device profile" : "Colour";
    if (s.page === "color") {
      $("topbar-title").textContent = $("page-color").dataset.title;
      $("page-color").scrollTop = 0;
      if (!open) app.renderColor();
    }
  }
  app.showProfile = () => {
    if (!available()) return;
    if (!s.budColor) app.pickColor(app.colorOf(s));
    panel(true);
  };
  $("profile-next").onclick = app.showProfile;
  $("profile-back").onclick = () => panel(false);
  $("profile-done").onclick = () => app.navigateTo("home");
  document.addEventListener("buds:page", () => {
    if (s.page !== "color" && !$("profile-panel").hidden) panel(false);
  });
  for (const key of ["matchFinish", "connectionCard"]) {
    $(key).onchange = async () => {
      const session = current(), previous = s[key];
      s[key] = $(key).checked;
      app.renderColor();
      app.renderProfile();
      if (!await api()?.set_option(key, s[key]) && current() === session) {
        s[key] = previous;
        app.renderColor();
        app.renderProfile();
        app.showToast("Couldn’t save that preference.");
      }
    };
  }

  const modeLabel = mode => (mode || "Off").replace("ANC_", "ANC · ").replace(/_/g, " ");
  function differences() {
    const changes = [];
    if (!verified()) return changes;
    if (s.preferredNoise && s.preferredNoise !== s.ancMode)
      changes.push({label: modeLabel(s.preferredNoise), run: () => api().set_anc_mode(s.preferredNoise)});
    if (!s.touchLock) for (const [key, code] of Object.entries(s.preferredGestures || {})) {
      const [side, tap] = key.split(":");
      if (s.gestures?.[key] == null || s.gestures[key] === code ||
          !app.GESTURE_OPTIONS[tap]?.includes(code)) continue;
      changes.push({label: side + " " + tap + " · " + app.GESTURE_LABELS[code],
        run: () => api().set_gesture(side, tap, code)});
    }
    return changes;
  }
  $("profile-restore").onclick = async () => {
    if (restoring || !verified()) return;
    const session = current(), changes = differences();
    restoring = $("profile-restore").disabled = true;
    try {
      for (const change of changes) {
        if (!verified() || current() !== session || s.touchLock || !await change.run()) {
          app.showToast("Restore stopped. Check the current controls.");
          return;
        }
      }
      if (current() === session) app.showToast("Saved controls restored.");
    } finally {
      restoring = $("profile-restore").disabled = false;
    }
  };

  const card = $("connection-card");
  let announced = null, hideTimer;
  function dismiss() {
    clearTimeout(hideTimer);
    card.hidden = true;
  }
  $("connection-close").onclick = dismiss;
  document.addEventListener("buds:page", dismiss);
  document.addEventListener("visibilitychange", () => { if (document.hidden) dismiss(); });
  function connection() {
    if (!available()) {
      announced = null;
      dismiss();
      return;
    }
    if (s.connectionCard === false || document.hidden || !s.welcomed) {
      announced = current();
      dismiss();
      return;
    }
    if (app.checkingProfile) { dismiss(); return; }
    if (current() !== announced) {
      announced = current();
      clearTimeout(hideTimer);
      // On Home the card occupies the title area, leaving actions tappable.
      const host = s.page === "home" ? $("topbar-title").parentElement : document.body;
      if (host && card.parentElement !== host) host.append(card);
      card.hidden = false;
      hideTimer = setTimeout(dismiss, 3800);
    }
    if (card.hidden) return;
    $("connection-name").textContent = s.outputName || s.deviceName;
    const levels = s.vendor ? [["L", s.battery.left], ["R", s.battery.right], ["Case", s.battery.case]]
      .filter(([, n]) => Number.isFinite(n)).map(([k, n]) => k + " " + n + "%") : [];
    $("connection-levels").textContent = levels.join(" · ") || s.standardBattery || "Connected";
  }
  app.renderProfile = () => {
    connection();
    $("profile-next").hidden = !available();
    if (!$("profile-panel").hidden && (!available() || editing !== current())) panel(false);
    $("profile-name").textContent = s.outputName || s.deviceName;
    $("profile-model").textContent = (verified() ? "Verified · " + (s.productId ? s.productId.toString(16).padStart(6, "0").toUpperCase() : "Air") :
      app.checkingProfile ? "Checking controls" : "Android audio") + " · " + app.COLORS[app.colorOf(s)];
    $("profile-eq").textContent = s.eqPreset;
    $("profile-anc").hidden = $("profile-touch").hidden = !verified();
    $("profile-mode").textContent = modeLabel(s.ancMode);
    const changes = differences();
    $("profile-restore").hidden = !changes.length;
    $("profile-diff").textContent = changes.map(c => c.label).join(" / ");
    for (const key of ["matchFinish", "connectionCard"]) $(key).checked = s[key] !== false;
  };
})();
