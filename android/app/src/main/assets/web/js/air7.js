// One place to inspect the switches actually reported by profile 064C12.
(() => {
  const app = window.BudsApp;
  const { $, state, api } = app;
  const groups = [
    ["Sound", [
      ["dynamicBass", "Dynamic Bass"],
      ["volumeEnhancer", "Volume enhancer"],
      ["spatialAudio", "Spatial audio"],
      ["windNoise", "Wind noise reduction"],
      ["hiRes", "High-definition audio", "LHDC requires a compatible phone."],
      ["gameMode", "Game mode", "Reduces audio delay."],
    ]],
    ["Calls and connections", [
      ["inEar", "Auto play and pause"],
      ["autoAnswer", "Auto-answer calls", "Picks up calls while wearing the buds."],
      ["dualEnabled", "Dual-device connection"],
      ["findPhone", "Find my phone", "Phone ringing may require realme Link."],
    ]],
  ];
  const active = () => state.connected && state.hasAnc && !state.standard && state.productId === 0x064c12;
  const controls = [];
  const busy = new Set();
  for (const [index, [title, switches]] of groups.entries()) {
    const heading = document.createElement("h2");
    heading.className = "group-title";
    heading.textContent = title;
    const rows = document.createElement("div");
    rows.className = "rows rise";
    rows.style.setProperty("--i", index + 1);
    $("air7-groups").append(heading, rows);
    for (const [key, label, hint] of switches) {
      const row = document.createElement("div");
      row.className = "row";
      row.innerHTML = '<div class="row-text"><div class="row-title"></div><div class="row-hint"></div></div>' +
        '<span class="row-hint">No report</span><button class="pill-switch" role="switch" aria-checked="false"></button>';
      row.querySelector(".row-title").textContent = label;
      row.querySelector(".row-hint").textContent = hint || "";
      const button = row.querySelector("button");
      button.id = "air7-" + key;
      button.setAttribute("aria-label", label);
      const mark = document.createElement("i");
      $("air7-meter").append(mark);
      controls.push({ key, button, mark, unknown: row.querySelector("span") });
      rows.append(row);
      button.onclick = async () => {
        if (!active() || typeof state[key] !== "boolean" || busy.has(key)) return;
        busy.add(key);
        button.disabled = true;
        try {
          // The native bridge reads back the setting and pushes a fresh snapshot.
          if (!(await api()?.set_switch(key, !state[key]))) app.showToast(label + " not confirmed.");
        } finally {
          busy.delete(key);
          app.renderAir7();
        }
      };
    }
  }

  $("air7-fit").onclick = () => {
    app.navigateTo("app_settings");
    requestAnimationFrame(() => $("fit-start").scrollIntoView({block:"center"}));
  };
  $("air7-refresh").onclick = async () => {
    if (!active() || state.checkingLink) return;
    $("air7-refresh").disabled = true;
    const ok = await api()?.check_link();
    if (!ok) app.showToast("Finish other tests and check your connection.");
    app.renderAir7();
  };
  app.renderAir7 = () => {
    $("air7-open").hidden = !active();
    if (!active()) {
      if (state.page === "air7") app.navigateTo("app_settings");
      return;
    }
    let count = 0;
    for (const {key, button, mark, unknown} of controls) {
      const known = typeof state[key] === "boolean";
      if (known) count++;
      unknown.hidden = known;
      button.hidden = !known;
      button.disabled = !known || busy.has(key) || !!state.checkingLink;
      mark.classList.toggle("reported", known);
      app.setSwitch(button.id, known && state[key]);
    }
    const status = count + " of " + controls.length + " switches reported";
    $("air7-count").textContent = status;
    $("air7-status").textContent = state.checkingLink ? "Reading earbuds…" : status;
    $("air7-refresh").disabled = !!(busy.size || state.checkingLink || state.fitRunning || state.ringing);
  };
})();
