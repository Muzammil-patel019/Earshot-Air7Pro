// Android owns pairing and media routing. Earshot monitors one available output.
(() => {
  const app = window.BudsApp;
  const { $, state, api } = app;

  const node = (tag, cls, text) => {
    const el = document.createElement(tag);
    el.className = cls;
    if (text != null) el.textContent = text;
    return el;
  };
  function action(cls, title, run) {
    const b = node("button", cls, title);
    b.onclick = run;
    return b;
  }

  const icons = {
    buds: '<path d="M9 9a4 4 0 1 0-4 4v5a2 2 0 0 0 4 0zM15 9a4 4 0 1 1 4 4v5a2 2 0 0 1-4 0zM5 9h.5M19 9h-.5"/>',
    neckband: '<path d="M6 18C2 10 3 3 12 3s10 7 6 15M8 21l-2-4m10 4 2-4M7 6v6m10-6v6"/><circle cx="7" cy="13" r="1.5"/><circle cx="17" cy="13" r="1.5"/>',
    headphones: '<path d="M3 15v-3a9 9 0 1 1 18 0v3"/><rect x="3" y="12" width="5" height="9" rx="2"/><rect x="16" y="12" width="5" height="9" rx="2"/>',
    speaker: '<rect x="5" y="2" width="14" height="20" rx="3"/><circle cx="12" cy="14.5" r="4"/><circle cx="12" cy="6" r="1"/>',
  };
  const modes = [
    ["ANC", "Noise cancellation", '<circle cx="12" cy="8" r="3"/><path d="M5 21a7 6 0 0 1 14 0zM7 13a7 7 0 1 1 10 0"/>'],
    ["OFF", "Off", '<circle cx="12" cy="8" r="3"/><path d="M5 21a7 6 0 0 1 14 0z"/>'],
    ["TRANSPARENCY", "Transparency", '<circle cx="12" cy="8" r="3"/><path d="M5 21a7 6 0 0 1 14 0z"/><path stroke-dasharray="1 3" d="M7 13a7 7 0 1 1 10 0"/>'],
  ];
  const svg = (paths, size = 24) => {
    const image = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    image.setAttribute("viewBox", "0 0 " + size + " " + size);
    image.setAttribute("aria-hidden", "true");
    image.innerHTML = paths; // fixed artwork only, device names use textContent
    return image;
  };
  let serial = 0;
  function thumbnail(kind) {
    if (kind !== "air7pro") {
      const icon = svg(icons[kind] || icons.headphones);
      icon.classList.add("device-art");
      return icon;
    }
    const id = "finish-" + ++serial;
    const image = svg(`
      <defs><linearGradient id="${id}">
        <stop stop-color="#173f36"/><stop offset=".18" stop-color="#68baa2"/>
        <stop offset=".45" stop-color="#9adbc4"/><stop offset=".72" stop-color="#4f9986"/>
        <stop offset="1" stop-color="#20463f"/>
      </linearGradient></defs>
      <g fill="url(#${id})">
        <rect x="4" y="7" width="56" height="34" rx="10"/>
        <rect x="6" y="10" width="52" height="29" rx="8" fill="#172422"/>
        <rect x="3" y="37" width="58" height="22" rx="9"/>
        <rect x="4" y="37" width="56" height="15" rx="7" fill="#111716"/>
        <circle cx="21" cy="30" r="9"/><rect x="16" y="25" width="9" height="24" rx="4"/>
        <circle cx="43" cy="19" r="9"/><rect x="39" y="14" width="9" height="25" rx="4"/>
        <rect x="28" y="54" width="8" height="2" rx="1" fill="#a3ff99"/>
      </g>`, 64);
    image.classList.add("device-art", "case", app.colorOf(state));
    return image;
  }

  function quickModes() {
    const group = node("div", "device-modes");
    for (const [mode, title, drawing] of modes) {
      const button = action("device-mode", title, () =>
        app.selectAncMode(mode === "ANC" ? state.lastAncLevel : mode));
      button.dataset.mode = mode;
      button.prepend(svg(drawing));
      group.append(button);
    }
    return group;
  }
  app.renderDeviceModes = () => {
    const mode = state.ancMode?.startsWith("ANC_") ? "ANC" : state.ancMode;
    document.querySelectorAll(".device-mode").forEach(b =>
      b.setAttribute("aria-pressed", String(b.dataset.mode === mode)));
  };

  async function monitorOutput(row) {
    if (!await api()?.output_select(row.id)) {
      app.showToast("Device unavailable. Check Bluetooth and try again.");
      api()?.refresh_outputs();
    }
  }

  async function connectPair(row) {
    if (!await api()?.connect_paired(row.key)) {
      app.showToast("Refresh the list and try again.");
      api()?.refresh_outputs();
    }
  }

  function dashboard(outputs, saved) {
    const active = state.connected && state.outputId >= 0;
    const audio = $("monitor-audio"), controls = $("monitor-controls");
    audio.textContent = active ? "Audio connected" : "Audio offline";
    audio.classList.toggle("live", !!active);
    const ready = active && state.vendor && !state.standard;
    controls.classList.toggle("live", !!ready);
    controls.textContent = !active ? "Controls offline" : ready ? "Controls ready"
      : state.controlsPaused ? "Controls paused" : state.controlRecovery ? "Retrying controls"
      : app.checkingProfile ? "Checking controls" : "Media only";
    $("monitor-count").textContent = (outputs.length + saved.length || "Add") + " ›";
    $("monitor-count").setAttribute("aria-label", "My devices, " + (outputs.length + saved.length));
    const strip = $("monitor-others");
    const chip = (row, paired) => {
      const b = action("monitor-chip", null, () => paired ? connectPair(row) : monitorOutput(row));
      b.append(thumbnail(row.kind), node("span", "", row.name),
        node("small", "", paired ? "Connect" : "Monitor"));
      return b;
    };
    strip.replaceChildren(...outputs.filter(r => r.id !== state.outputId).map(r => chip(r, false)),
      ...saved.map(r => chip(r, true)));
    strip.hidden = !strip.childElementCount;
  }

  function connectedCard(row) {
    const current = row.id === state.outputId;
    const card = node("article", "panel device-card" + (current ? " selected" : ""));
    const header = action("device-heading", null, () =>
      current ? app.navigateTo("home") : monitorOutput(row));
    const label = node("span", "row-text");
    label.append(node("span", "row-title", row.name),
      node("span", "row-hint", (current ? "Monitoring" : "Connected") + " · " + row.transport));
    header.append(thumbnail(row.kind), label);
    card.append(header);
    if (!current) {
      header.append(node("span", "btn", "Select"));
      return card;
    }
    const open = svg('<path d="m9 5 7 7-7 7"/>');
    open.classList.add("chevron");
    header.append(open);
    const battery = node("span", "device-battery");
    battery.id = "device-battery";
    card.append(battery);
    if (state.hasAnc && state.connected && !state.standard) card.append(quickModes());
    const shortcuts = node("div", "device-shortcuts");
    const controls = !$("nav-controls").hidden;
    shortcuts.append(
      action("btn", controls ? "Device controls" : "Media controls",
        () => app.navigateTo(controls ? "device_controls" : "home")),
      action("btn", "Equalizer", () => app.navigateTo("equalizer")));
    card.append(shortcuts);
    if (app.isAir(state)) {
      card.append(action("btn device-finish", state.budColor
        ? "Profile · " + app.COLORS[app.colorOf(state)] : "Set up earbuds",
        () => { app.navigateTo("color"); if (state.budColor) app.showProfile(); }));
    }
    return card;
  }

  function pairedRow(row) {
    const button = action("row", null, () => connectPair(row));
    button.append(thumbnail(row.kind), node("span", "row-title", row.name), node("span", "btn", "Connect"));
    return button;
  }

  let previous = "";
  app.renderDevices = () => {
    const s = state, outputs = s.outputs || [], saved = s.pairedOutputs || [];
    const signature = JSON.stringify([outputs, saved, s.outputId, s.hasAnc, s.connected,
      s.standard, s.vendor, s.controlRecovery, s.controlsPaused, app.checkingProfile, s.airControls, s.outputName, $("nav-controls").hidden, s.budColor]);
    // Keep the focused control in place during battery and ANC updates.
    if (signature !== previous) {
      dashboard(outputs, saved);
      $("device-count").textContent = outputs.length + " connected" + (saved.length ? " · " + saved.length + " more paired" : "");
      $("device-cards").replaceChildren(...outputs.map(connectedCard));
      $("paired-cards").replaceChildren(...saved.map(pairedRow));
      $("paired-group").hidden = !saved.length;
      previous = signature;
      app.renderDeviceModes();
    }
    if ($("device-battery")) {
      const battery = $("device-battery");
      const parts = s.vendor ? [["Left",s.battery?.left],["Right",s.battery?.right],["Case",s.battery?.case]]
        .filter(([,pct]) => Number.isFinite(pct) && pct >= 0 && pct <= 100) : [];
      const summary = parts.length ? "" : s.standardBattery || "";
      const key = JSON.stringify([parts, summary]);
      if (battery.dataset.readings !== key) {
        battery.dataset.readings = key;
        battery.hidden = !parts.length && !summary;
        battery.textContent = summary;
        for (const [name, pct] of parts) {
          const cell = node("span", "device-level");
          const meter = node("span", "device-track");
          meter.setAttribute("aria-hidden", "true");
          meter.style.setProperty("--charge", pct + "%");
          if (pct <= 15) meter.classList.add("low");
          cell.append(node("span", "", name), node("strong", "", pct + "%"), meter);
          battery.append(cell);
        }
      }
    }
    const issue = s.missing !== "pairing" && app.MISSING[s.missing];
    $("device-message").hidden = !issue && !!(outputs.length || saved.length);
    $("device-message-title").textContent = issue?.title || "No audio devices yet";
    $("device-message-text").textContent = issue?.text || "Pair your earbuds, headphones or speaker in Android Bluetooth settings.";
    $("device-fix").hidden = !!issue && !issue.button;
    $("device-fix").textContent = issue?.button || "Open Bluetooth settings";
    $("device-fix").onclick = () => issue ? api()?.fix(s.missing) : api()?.open_bluetooth();
    $("route-picker").hidden = !outputs.length;
  };

  $("add-device").onclick = $("pair-device").onclick = () => api()?.open_bluetooth();
  $("refresh-outputs").onclick = () => api()?.refresh_outputs();
  $("route-picker").onclick = () => api()?.switch_playback();
})();
