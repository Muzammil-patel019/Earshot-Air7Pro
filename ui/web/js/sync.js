// Pairing with Earshot on a phone: the row in App settings, and the window with the code.
(() => {
  const app = window.BudsApp;
  const { $, api, state } = app;

  const modal = $("pair-modal");
  let shown = null; // the code in the window
  let wasWaiting = false;

  function ago(time) {
    const minutes = Math.floor((Date.now() - time) / 60000);
    if (minutes < 2) return "just now";
    if (minutes < 60) return `${minutes} minutes ago`;
    const hours = Math.floor(minutes / 60);
    if (hours < 24) return hours === 1 ? "an hour ago" : `${hours} hours ago`;
    return new Date(time).toLocaleDateString("en-GB", { day: "numeric", month: "long" });
  }

  function renderSync() {
    const { code, name, time, live, waiting } = state.sync;
    $("sync-hint").textContent = live
      ? `In sync with ${name}`
      : name
        ? `Last synced with ${name} ${ago(time)}. It goes on when Earshot is open there, on the same Wi-Fi`
        : waiting
          ? "Waiting for your phone"
          : "Keeps name, colour, equalizer, hearing profile and Stats the same, over your own Wi-Fi";
    $("btn-sync").classList.toggle("btn-stop", !!name);
    $("btn-sync").textContent = name ? "Stop" : waiting ? "Show code" : "Pair a phone";

    if (code && code !== shown) {
      $("pair-picture").innerHTML = app.qrPicture(`EARSHOT:${code.replaceAll(" ", "")}`);
      $("pair-code").textContent = code;
    }
    shown = code;
    if (wasWaiting && !waiting && modal.classList.contains("open")) {
      modal.classList.remove("open");
      app.showToast(name ? `Paired with ${name}` : "No phone used the code. Try again.");
    }
    wasWaiting = waiting;
  }

  function pairPhone() {
    if (!state.sync.waiting) api()?.pair_phone();
    modal.classList.add("open");
  }

  $("btn-sync").addEventListener("click", () => {
    if (state.sync.name) api()?.stop_sync();
    else pairPhone();
  });
  $("pair-copy").addEventListener("click", () => app.copyText($("pair-code")));
  $("pair-cancel").addEventListener("click", () => {
    modal.classList.remove("open");
    api()?.stop_sync();
  });
  const hide = () => modal.classList.remove("open"); // the code stays good for ten minutes
  modal.addEventListener("click", (e) => e.target === modal && hide());
  document.addEventListener("keydown", (e) => e.key === "Escape" && hide());
  setInterval(() => app.onScreen("app_settings") && renderSync(), 30000);

  Object.assign(app, { renderSync, pairPhone });
})();
