// A newer version of Earshot on GitHub: the button to install it, and the check in About.
(() => {
  const app = window.BudsApp;
  const { $, api, state } = app;

  let opening = false;
  let checked = false;

  function renderUpdate() {
    const { version, size, progress, failed } = state.update;
    const busy = progress != null;
    const megabytes = size ? `, ${(size / 1048576).toFixed(size < 10485760 ? 1 : 0)} MB` : "";
    $("row-update").hidden = !version;
    $("update-title").textContent = `Earshot ${version} is ready`;
    $("btn-update").disabled = busy;
    $("btn-update").textContent = busy ? `${progress}%` : "Update";
    document
      .querySelector(".nav-settings")
      .classList.toggle("has-news", !!version || state.crashed);
    $("row-crash").hidden = !state.crashed;
    $("update-hint").textContent = busy
      ? `Downloading, ${progress}%`
      : failed
        ? "The download didn't work. Try again."
        : version
          ? `${version} is ready${megabytes}`
          : checked
            ? "This is the newest version"
            : "Looks for a newer one by itself";
    $("btn-update-check").textContent = version ? "Update" : "Check now";
    $("btn-update-check").disabled = busy;
    if (failed && opening) app.showToast("Couldn't download the update. Try again.");
    opening = busy;
  }

  $("btn-crash-hide").addEventListener("click", () => api()?.forget_crash());
  $("btn-crash-copy").addEventListener("click", async () => {
    if (await api()?.copy_crash()) app.showToast("Report copied");
  });

  const install = () => api()?.install_update();
  $("btn-update").addEventListener("click", install);
  $("btn-update-check").addEventListener("click", async () => {
    if (state.update.version) {
      install();
      return;
    }
    checked = !!(await api()?.check_for_update());
    if (!checked) app.showToast("Couldn't reach GitHub. Try again later.");
    renderUpdate();
  });

  Object.assign(app, { renderUpdate });
})();
