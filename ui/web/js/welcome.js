// The introduction. It shows once, and only says what isn't plain to see in the app itself.
(() => {
  const app = window.BudsApp;
  const { $, api, state } = app;

  const TRAY = `
    <svg viewBox="0 0 300 96" aria-hidden="true">
      <rect class="tray-bar" x="0.5" y="24.5" width="299" height="47" rx="12" />
      <path class="tray-other" d="M30 51l7-7 7 7M71 53a8 8 0 0 1 12 0M67 48a14 14 0 0 1 20 0M74 57h6M184 44h4l6-5v18l-6-5h-4zM199 43.500a7 7 0 0 1 0 9" />
      <rect class="tray-spot" x="112" y="28" width="40" height="40" rx="10" />
      <image href="icon.webp" x="119" y="35" width="26" height="26" />
      <text x="226" y="52">20:45</text>
    </svg>`;
  const STEPS = [
    {
      picture: "buds",
      title: "Welcome to Earshot",
      text: () =>
        state.connected
          ? `Connected to ${state.deviceName}. Everything your buds can do is in the menu on the left.`
          : "Pair your buds with Windows once, in its Bluetooth settings. After that Earshot connects by itself when you take them out of the case.",
      extra: () => (state.connected ? null : ["Bluetooth settings", () => api()?.open_bluetooth()]),
    },
    {
      picture: "tray",
      title: "It stays next to the clock",
      text: () =>
        "Closing the window doesn't quit Earshot. Click its icon to open it again, or right-click it to change the noise mode quickly.",
    },
    {
      picture: null,
      title: "Do you have it on your phone too?",
      text: () =>
        "Pair the two once, and your equalizer, colour and Stats stay the same on both, over your own Wi-Fi.",
      extra: () => ["Pair a phone", pair],
      skip: () => !!state.sync.name,
    },
  ];

  const YOURS = {
    picture: "buds",
    yours: true,
    title: "Make them yours",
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

  function pair() {
    close();
    app.navigateTo("app_settings");
    app.pairPhone();
  }

  function renderWelcome() {
    if (!offered && state.welcomed === false) {
      offered = true;
      open();
    }
    if (!modal.classList.contains("open")) return;
    const step = steps[at];
    const extra = step.extra?.();
    $("welcome-title").textContent = step.title;
    $("welcome-text").textContent = step.text();
    $("welcome-buds").hidden = step.picture !== "buds";
    $("welcome-tray").hidden = step.picture !== "tray";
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
    steps = STEPS.filter((step) => !step.skip?.());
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
    if (!modal.classList.contains("open")) return;
    keepName();
    modal.classList.remove("open");
    buds.show(false, {});
    state.welcomed = true;
    api()?.finish_welcome();
  }

  $("welcome-tray").innerHTML = TRAY;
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
  document.addEventListener("keydown", (e) => e.key === "Escape" && close());
  $("btn-welcome").addEventListener("click", open);

  Object.assign(app, { renderWelcome });
})();
