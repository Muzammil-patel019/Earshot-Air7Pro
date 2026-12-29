// The colours the earbuds come in, and the picker for them.
(() => {
  const app = window.BudsApp;
  const { $, api, state, makeBuds, paintBuds } = app;

  const COLORS = {
    grey: "Metallic Grey",
    gold: "Glory Beige",
    red: "Fiery Red",
    green: "Racing Green",
  };
  // Firmware colour IDs vary by market. Keep the chosen finish locally.
  const colorOf = ({ budColor }) => Object.prototype.hasOwnProperty.call(COLORS, budColor) ? budColor : "green";

  let view = "raised";
  let preview = null; // built the first time the picker is opened

  function renderColor() {
    const { page } = state;
    const color = colorOf(state);
    paintBuds(color ?? "green");

    $("color-name").textContent = COLORS[color] ?? "Which one is yours?";
    $("color-hint").textContent = "Choose the finish of your Air 7 Pro.";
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

  Object.assign(app, { COLORS, colorOf, renderColor, pickColor });
})();
