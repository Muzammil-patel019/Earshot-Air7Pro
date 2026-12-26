(() => {
  const { $, api, applyTheme } = window.BudsApp;
  const TICKS = 60;
  let timer = 0;

  const ticks = Array.from({ length: TICKS }, (_, i) => {
    const tick = document.createElement("i");
    tick.style.setProperty("--n", i);
    return tick;
  });
  $("ring").append(...ticks);

  window.__lockStop = () => clearInterval(timer);

  window.__lockStart = ({ seconds, theme }) => {
    applyTheme(theme);
    const end = performance.now() + seconds * 1000;
    const update = () => {
      const left = Math.max(0, end - performance.now()) / 1000;
      $("count").textContent = Math.ceil(left);
      const lit = Math.ceil((left / seconds) * TICKS);
      ticks.forEach((tick, i) => tick.classList.toggle("off", i >= lit));
    };
    clearInterval(timer);
    update();
    timer = setInterval(update, 50);
  };

  $("stay").addEventListener("click", () => api()?.cancel_walk_lock());
})();
