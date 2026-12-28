// The Find my buds page: when and where the earbuds disconnected.
(() => {
  const app = window.BudsApp;
  const { $, api, state } = app;

  function moment(time) {
    const then = new Date(time);
    const clock = then.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
    const midnight = new Date().setHours(0, 0, 0, 0);
    if (time >= midnight) return [clock, "Today"];
    if (time >= midnight - 86400000) return [clock, "Yesterday"];
    return [clock, then.toLocaleDateString([], { weekday: "long", day: "numeric", month: "long" })];
  }

  function renderLastSeen() {
    const { lastSeen, lastSeenOn, mayLocate, connected } = state;
    const known = lastSeenOn && lastSeen;
    const [clock, day] = known ? moment(lastSeen.time) : [];
    const placed = known && lastSeen.latitude != null;

    $("settings-seen").textContent = !lastSeenOn
      ? "Off"
      : connected
        ? "With you now"
        : known
          ? `${day}, ${clock}`
          : "Nothing saved yet";
    $("seen-word").textContent = connected ? "With you" : known ? clock : "Not yet";
    $("seen-sub").textContent = connected
      ? lastSeenOn
        ? "The place is saved when they disconnect."
        : "Turn on Remember the place, and it is saved when they disconnect."
      : !known
        ? "Turn on Remember the place, and it is saved when your buds disconnect."
        : placed
          ? `${day}. The place is right to about ${lastSeen.accuracy} m.`
          : `${day}. The place isn't known.`;
    $("btn-seen-map").hidden = connected || !placed;
    app.setSwitch("sw-last-seen", lastSeenOn);

    const needs = lastSeenOn && mayLocate !== "always";
    $("row-seen-allow").hidden = !needs;
    $("seen-allow-title").textContent =
      mayLocate === "no" ? "Allow location" : "Allow location all the time";
    $("seen-allow-hint").textContent =
      mayLocate === "no"
        ? "Without it only the time is saved"
        : "Otherwise it only works while Earshot is open";
  }

  $("sw-last-seen").addEventListener("click", () => {
    state.lastSeenOn = !state.lastSeenOn;
    if (!state.lastSeenOn) state.lastSeen = null;
    renderLastSeen();
    api()?.set_option("lastSeenOn", state.lastSeenOn);
    if (state.lastSeenOn && state.mayLocate === "no") api()?.fix("location");
  });
  $("btn-seen-allow").addEventListener("click", () => api()?.fix("location"));
  $("btn-seen-map").addEventListener("click", () => api()?.open_map());

  Object.assign(app, { renderLastSeen });
})();
