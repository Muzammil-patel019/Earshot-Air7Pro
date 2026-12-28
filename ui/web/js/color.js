// The colours the earbuds come in, and the picker for them.
(() => {
  const app = window.BudsApp;
  const { $, api, state, makeBuds, paintBuds } = app;

  const COLORS = {
    grey: "Slate Grey",
    gold: "Ivory Gold",
    purple: "Lavender Purple",
    green: "Moss Green",
  };
  // The buds only report a number for their colour. The other three numbers are not known yet.
  const CODES = { 6: "grey" };

  // The colour someone picked, or else the one their buds report.
  const colorOf = ({ budColor, colorId }) => (COLORS[budColor] ? budColor : CODES[colorId]);

  let preview = null; // built the first time the picker is opened

  function renderColor() {
    const { budColor, colorId, page } = state;
    const color = colorOf(state);
    const reported = CODES[colorId];
    paintBuds(color ?? "grey");

    $("color-name").textContent = COLORS[color] ?? "Which one is yours?";
    $("color-hint").textContent =
      reported && color === reported
        ? "Read from your earbuds"
        : reported
          ? `Your earbuds say they are ${COLORS[reported]}`
          : colorId != null && !budColor
            ? `This app doesn't know your earbuds' colour code (${colorId}) yet`
            : "Shown everywhere in the app";
    document.querySelectorAll(".color-options input").forEach((input) => {
      input.checked = input.value === color;
    });

    if (page !== $("color-buds").closest(".page").id.slice(5)) return;
    if (!preview) {
      preview = makeBuds($("color-buds"), {
        scale: 5,
        caseScale: 2.9,
        keepCase: true,
        rest: { x: 13.2, z: 1.5, yaw: -20, pitch: 2, lean: 0, size: 1 },
        left: { z: -2.5 },
      });
      preview.follow?.($("color-panel"));
    }
    preview.show(true, { left: true, right: true });
  }

  function pickColor(picked) {
    // Picking what the buds report anyway goes back to following them.
    state.budColor = picked === CODES[state.colorId] ? null : picked;
    app.renderDetails();
    api()?.set_bud_color(state.budColor);
  }
  $("color-options")?.addEventListener("change", (e) => pickColor(e.target.value));

  Object.assign(app, { COLORS, colorOf, renderColor, pickColor });
})();
