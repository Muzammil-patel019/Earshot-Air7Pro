// The rows in Settings that pair this phone with Earshot on a PC.
(() => {
  const app = window.BudsApp;
  const { $, api, state } = app;

  function ago(time) {
    const minutes = Math.floor((Date.now() - time) / 60000);
    if (minutes < 2) return "just now";
    if (minutes < 60) return `${minutes} minutes ago`;
    const hours = Math.floor(minutes / 60);
    if (hours < 24) return hours === 1 ? "an hour ago" : `${hours} hours ago`;
    return new Date(time).toLocaleDateString("en-GB", { day: "numeric", month: "long" });
  }

  function renderSync() {
    const { name, time, live, waiting } = state.sync;
    $("sync-hint").textContent = live
      ? `In sync with ${name}`
      : name
        ? `Last synced with ${name} ${ago(time)}. It goes on when both are on the same Wi-Fi`
        : waiting
          ? "Looking for your PC. Both need to be on the same Wi-Fi"
          : "Keeps name, colour, equalizer, hearing profile and Stats the same, over your own Wi-Fi";
    if (wasWaiting && name) app.showToast(`Paired with ${name}`);
    wasWaiting = waiting;
    $("sync-scan").hidden = !!name || waiting;
    $("sync-enter").hidden = !!name || waiting;
    $("btn-sync-stop").hidden = !name && !waiting;
    $("btn-sync-stop").classList.toggle("btn-stop", !!name);
    $("btn-sync-stop").textContent = name ? "Stop" : "Cancel";
  }

  let wasWaiting = false;
  const input = $("sync-input");
  const pair = async () => {
    input.blur();
    if (await api()?.sync_with(input.value)) input.value = "";
    else app.showToast("That code isn't right. Check each letter.");
  };
  $("btn-sync").addEventListener("click", pair);
  const scan = () => app.scanCode((code) => api()?.sync_with(code));
  $("btn-scan").addEventListener("click", scan);
  input.addEventListener("keydown", (e) => {
    if (e.key === "Enter") pair();
  });
  $("btn-sync-stop").addEventListener("click", () => api()?.stop_sync());
  setInterval(() => app.onScreen("app_settings") && renderSync(), 30000);

  Object.assign(app, { renderSync, scanPc: scan });
})();
