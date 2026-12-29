// The colours the earbuds come in, and the picker for them.
(() => {
  const app = window.BudsApp;
  const { $, api, state, makeBuds, paintBuds } = app;

  const COLORS = {
    grey: "Metallic Grey",
    gold: "Glory Beige",
    red: "Fiery Red",
    green: "Racing Green",
    white: "Pearl White",
    black: "Black",
    blue: "Sky Blue",
  };
  // Firmware colour IDs vary by market. Keep the chosen finish locally.
  const route = s => (s.outputName || "").toLowerCase().replace(/[^a-z0-9]/g, "");
  const isAir = s => !!(s.airControls || route(s).startsWith("realmebudsair"));
  function colorOf(s) {
    if (Object.prototype.hasOwnProperty.call(COLORS, s.budColor)) return s.budColor;
    const pro = s.productId === 0x064c12 || route(s).startsWith("realmebudsair7pro");
    return isAir(s) && !pro ? "white" : "green";
  }

  let view = "raised";
  let preview = null; // built the first time the picker is opened

  function renderColor() {
    const { page } = state;
    const color = colorOf(state);
    const offline = page === "home" && app.offlineAir;
    const finish = offline ? offline.color : color;
    paintBuds(finish, offline ? offline.model : state.productId);
    document.documentElement.dataset.artwork = finish;
    document.documentElement.dataset.finish = offline
      ? (offline.match === false ? "" : offline.color)
      : (state.matchFinish === false || !isAir(state) ? "" : color);

    $("color-name").textContent = COLORS[color] ?? "Which one is yours?";
    const setup = $("setup-air");
    setup.hidden = !state.connected || !isAir(state) || !!state.budColor || !!state.missing;
    setup.textContent = "Set up " + (state.outputName || "your earbuds");
    $("color-hint").textContent = state.outputName
      ? state.outputName + (state.finishByName ? " · Saved by Bluetooth name" : " · Choose the colour shown in Earshot")
      : "Choose a default colour for your Air 7 Pro.";
    document.querySelectorAll(".color-options input").forEach((input) => {
      input.checked = input.value === color;
    });

    if (page !== $("color-buds").closest(".page").id.slice(5)) return;
    if (!preview) {
      preview = makeBuds($("color-buds"), {
        scale: 5,
        caseScale: 3.08,
        keepCase: true,
        rest: { x: 13.2, z: 1.5, yaw: -32, pitch: 5, lean: -7, size: 1 },
        left: { z: -2.5 },
      });
      preview.follow?.($("color-panel"));
    }
    const docked = view !== "raised";
    preview.show(true, { left: true, right: true }, { left:docked, right:docked, closed:view === "closed" });
  }

  $("face-front").onclick = () => preview?.faceFront();
  const views = $("case-views").querySelectorAll("button");
  views.forEach(button => button.onclick = () => {
    view = button.dataset.view;
    views.forEach(item => {
      item.classList.toggle("active", item === button);
      item.setAttribute("aria-pressed", String(item === button));
    });
    renderColor();
  });

  function pickColor(picked) {
    state.budColor = picked;
    app.renderDetails();
    api()?.set_bud_color(state.budColor);
  }
  $("color-options")?.addEventListener("change", (e) => pickColor(e.target.value));

  $("color-done").onclick = () => {
    if (!state.budColor) pickColor(colorOf(state));
    app.navigateTo("home");
  };

  Object.assign(app, { isAir, COLORS, colorOf, renderColor, pickColor });
})();
