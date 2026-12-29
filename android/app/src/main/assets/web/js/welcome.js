// The introduction. It shows once, and only says what isn't plain to see in the app itself.
(() => {
  const app = window.BudsApp;
  const { $, api, state } = app;

  const PLACES = [
    ["listening", "How long you listen each day"],
    ["noise_control", "Noise cancelling and transparency"],
    ["equalizer", "Bass, voices and your hearing profile"],
    ["device_controls", "What a tap does, and touch lock"],
  ];
  const STEPS = [
    {
      picture: "buds",
      title: () =>
        state.connected && !needs() ? "Welcome to Earshot Pro" : (needs()?.title ?? "Welcome to Earshot Pro"),
      text: () =>
        state.connected && !needs()
          ? `Connected to ${state.deviceName}.`
          : (needs()?.text ?? "Take your buds out of the case. Earshot connects by itself."),
      extra: () => needs()?.button && [needs().button, () => api()?.fix(state.missing)],
    },
    {
      picture: "list",
      title: () => "The buttons below",
      text: () => "Hold one to see its name. Everything else is in Settings, at the top right.",
    },
    {
      picture: null,
      title: () => "Do you use it on a PC too?",
      text: () =>
        "Pair the two once, and your equalizer, colour and Stats stay the same on both, over your own Wi-Fi.",
      extra: () => ["Scan QR code", pair],
      skip: () => !!state.sync.name,
    },
  ];
  const needs = () => (state.connected && state.missing !== "permission" ? null : app.MISSING[state.missing]);

  const YOURS = {
    picture: "buds",
    yours: true,
    title: () => "Make them yours",
    text: () => "Give your buds a name and choose their colour. You can change both later.",
  };
  STEPS.splice(1, 0, YOURS);

  const nameInput = $("welcome-name");
  const colors = $("color-options").cloneNode(true);
  colors.removeAttribute("id");
  colors.querySelectorAll("input").forEach((input) => (input.name = "welcome-color"));
  colors.addEventListener("change", (e) => app.pickColor(e.target.value));
  $("welcome-yours").append(colors);

  function keepName() {
    const name = nameInput.value.trim();
    if (!steps[at]?.yours || !name || name === state.deviceName) return;
    state.deviceName = name;
    app.renderConnectionHeader();
    api()?.set_device_name(name);
  }

  const modal = $("welcome-modal");
  let steps = [];
  let at = 0;
  let buds = null; // built the first time it is needed
  let offered = false;

  /** Android's own questions, right where the first page explains them. Each is asked once. */
  const asked = new Set();
  function askAndroid() {
    const { missing } = state;
    const isFirst = modal.classList.contains("open") && at === 0 && !document.hidden;
    if (!isFirst || !["permission", "bluetooth"].includes(missing) || asked.has(missing)) return;
    asked.add(missing);
    setTimeout(() => api()?.fix(missing), 700); // enough to read the title
  }

  function pair() {
    close();
    app.navigateTo("app_settings");
    app.scanPc();
  }

  function renderWelcome() {
    if (!offered && state.welcomed === false) {
      offered = true;
      open();
    }
    if (!modal.classList.contains("open")) return;
    askAndroid();
    $("welcome-list").querySelectorAll(".welcome-item").forEach((el,i) => {
      el.hidden=!!state.standard && ["noise_control","device_controls"].includes(PLACES[i][0]);
    });
    const step = steps[at];
    const extra = step.extra?.();
    $("welcome-title").textContent = step.title();
    $("welcome-text").textContent = step.text();
    $("welcome-buds").hidden = step.picture !== "buds";
    $("welcome-list").hidden = step.picture !== "list";
    $("welcome-yours").hidden = !step.yours;
    $("welcome-buds").classList.toggle("is-small", !!step.yours);
    $("welcome-extra").hidden = !extra;
    $("welcome-extra").textContent = extra?.[0] ?? "";
    $("welcome-next").textContent = at === steps.length - 1 ? "Done" : "Next";
    $("welcome-skip").hidden = at === steps.length - 1;
    $("welcome-dots").replaceChildren(
      ...steps.map((_, i) => {
        const dot = document.createElement("i");
        dot.classList.toggle("is-on", i === at);
        return dot;
      }),
    );
  }

  function open() {
    steps = STEPS.filter((step) => !step.skip?.() && (!step.yours || !state.connected || state.productId===0x064c12));
    at = 0;
    nameInput.value = state.deviceName;
    modal.classList.add("open");
    buds ??= app.makeBuds($("welcome-buds"), {
      scale: 4.6,
      rest: { x: 12.5, z: 1.5, yaw: -20, pitch: 2, lean: 0, size: 1 },
      left: { z: -2.5 },
    });
    buds.show(true, { left: true, right: true });
    renderWelcome();
    $("welcome-next").focus();
  }

  function close() {
    if (!modal.classList.contains("open")) return false;
    keepName();
    modal.classList.remove("open");
    buds.show(false, {});
    state.welcomed = true;
    api()?.set_option("welcomed", true);
    return true;
  }

  PLACES.forEach(([page, about]) => {
    const button = document.querySelector(`.nav-pill [data-page="${page}"]`);
    const item = document.createElement("div");
    const text = document.createElement("div");
    item.className = "welcome-item";
    text.innerHTML = '<div class="row-title"></div><div class="row-hint"></div>';
    text.firstChild.textContent = button.getAttribute("aria-label");
    text.lastChild.textContent = about;
    item.append(button.querySelector("svg").cloneNode(true), text);
    $("welcome-list").append(item);
  });
  nameInput.addEventListener("keydown", (e) => {
    if (e.key === "Enter") $("welcome-next").click();
  });
  $("welcome-extra").addEventListener("click", () => steps[at].extra()[1]());
  $("welcome-skip").addEventListener("click", close);
  $("welcome-next").addEventListener("click", () => {
    if (at === steps.length - 1) close();
    else {
      keepName();
      at += 1;
      renderWelcome();
    }
  });
  $("btn-welcome").addEventListener("click", open);

  Object.assign(app, { renderWelcome, closeWelcome: close });
})();
