// Springs, rolling digits, rulers and the light on panel edges.
(() => {
  const app = window.BudsApp;
  const reduced = app.prefersReducedMotion;

  // Springs

  // An interrupted move keeps its speed.
  const springs = new Map();
  let frameId = 0;
  let lastTime = 0;

  function step(now) {
    const dt = Math.min(0.032, (now - lastTime) / 1000 || 0.016) / 4;
    lastTime = now;
    let moving = false;
    springs.forEach((s) => {
      if (!s.moving) return;
      for (let i = 0; i < 4; i++) {
        s.v += (s.k * (s.target - s.x) - s.c * s.v) * dt;
        s.x += s.v * dt;
      }
      if (Math.abs(s.v) < 0.004 && Math.abs(s.target - s.x) < 0.0008) {
        s.x = s.target;
        s.v = 0;
        s.moving = false;
      } else moving = true;
      s.draw(s.x);
    });
    frameId = moving ? requestAnimationFrame(step) : 0;
  }

  function springTo(key, target, draw, { k = 300, c = 25 } = {}) {
    const s = springs.get(key);
    if (!s || reduced()) {
      springs.set(key, { x: target, v: 0, target, k, c, draw, moving: false });
      draw(target);
      return;
    }
    if (s.target === target && !s.moving && s.x === target) return;
    Object.assign(s, { target, k, c, draw, moving: true });
    if (!frameId) {
      lastTime = performance.now();
      frameId = requestAnimationFrame(step);
    }
  }

  function jumpTo(key, x, draw) {
    springs.set(key, { x, v: 0, target: x, k: 300, c: 25, draw, moving: false });
    draw(x);
  }

  // Rolling digits

  // Each digit is a 0-9 strip. Only the digits that changed move.
  const STRIP = "0123456789"
    .split("")
    .map((d) => `<i>${d}</i>`)
    .join("");

  function rollNumber(el, value, unit = "") {
    el._words = null;
    const text = String(value);
    let wrap = el.querySelector(".roll");
    if (!wrap || el.dataset.unit !== unit) {
      el.dataset.unit = unit;
      el.innerHTML = `<span class="roll" aria-hidden="true"></span>${
        unit ? `<span class="unit" aria-hidden="true">${unit}</span>` : ""
      }<span class="sr"></span>`;
      wrap = el.querySelector(".roll");
    }
    el.querySelector(".sr").textContent = text + unit;
    while (wrap.children.length > text.length) wrap.firstElementChild.remove();
    while (wrap.children.length < text.length) {
      const col = document.createElement("span");
      col.className = "digit";
      col.innerHTML = `<b>${STRIP}</b>`;
      wrap.prepend(col);
      void col.offsetHeight; // start from 0 so a new digit rolls in
    }
    [...wrap.children].forEach((col, i) => {
      col.style.setProperty("--d", text[i]);
      col.style.setProperty("--n", text.length - i);
    });
  }

  // Words leave upwards and the new ones rise in.
  function swapWords(el, text) {
    if (el._words === text) return;
    const first = el._words == null;
    el._words = text;
    // Never animate inside a hidden page: Chromium can leave the text stuck as hidden.
    if (
      first ||
      reduced() ||
      document.hidden ||
      !el.checkVisibility({ visibilityProperty: true })
    ) {
      if (!el._leaving) el.textContent = text;
      return;
    }
    if (el._leaving) return; // already on its way out: the newest words come in next
    el._leaving = el.animate(
      [
        { opacity: 1, transform: "none" },
        { opacity: 0, transform: "translateY(-6px)" },
      ],
      { duration: 100, easing: "ease-in", fill: "forwards" },
    );
    setTimeout(() => {
      el._leaving.cancel();
      el._leaving = null;
      if (el._words == null) return;
      el.textContent = el._words;
      el.animate(
        [
          { opacity: 0, transform: "translateY(8px)" },
          { opacity: 1, transform: "none" },
        ],
        { duration: 260, easing: "cubic-bezier(0.2, 0.8, 0.2, 1)" },
      );
    }, 100);
  }

  // Rulers

  // Ticks near the playhead rise.
  function makeRuler(
    el,
    { count, vertical = false, major = () => false, reach = 0.05, litFrom = 0 },
  ) {
    const bed = document.createElement("div");
    bed.className = "ruler-ticks";
    const ticks = [];
    for (let i = 0; i < count; i++) {
      const t = document.createElement("i");
      if (major(i)) t.className = "major";
      bed.appendChild(t);
      ticks.push(t);
    }
    const head = document.createElement("div");
    head.className = "playhead";
    head.innerHTML =
      '<svg viewBox="0 0 12 10" aria-hidden="true"><path d="M1.6 0h8.8c1 0 1.6 1 1 1.9L7 9.2c-.5.8-1.5.8-2 0L.6 1.9C0 1 .6 0 1.6 0Z"/></svg>';
    el.append(bed, head);

    let size = 0;
    let pos = 0;
    const lifted = new Set();
    function draw(p) {
      pos = p;
      if (!size) return;
      const at = vertical ? 1 - p : p;
      head.style.transform = vertical
        ? `translate3d(0, ${at * size}px, 0)`
        : `translate3d(${at * size}px, 0, 0)`;
      for (let i = 0; i < count; i++) {
        const d = i / (count - 1) - at;
        const v = vertical ? 1 - i / (count - 1) : i / (count - 1);
        ticks[i].classList.toggle(
          "on",
          p >= litFrom
            ? v >= litFrom - 0.001 && v <= p + 0.001
            : v <= litFrom + 0.001 && v >= p - 0.001,
        );
        const lift = Math.exp(-(d * d) / (2 * reach * reach));
        if (lift > 0.02) {
          ticks[i].style.transform = vertical
            ? `scaleX(${1 + lift * 0.9})`
            : `scaleY(${1 + lift * 0.55})`;
          lifted.add(i);
        } else if (lifted.delete(i)) ticks[i].style.transform = "";
      }
    }
    new ResizeObserver(() => {
      size = vertical ? bed.clientHeight : bed.clientWidth;
      draw(pos);
    }).observe(bed);
    return {
      ticks,
      draw,
      at(e) {
        const r = bed.getBoundingClientRect();
        const raw = vertical ? 1 - (e.clientY - r.top) / r.height : (e.clientX - r.left) / r.width;
        return Math.max(0, Math.min(1, raw));
      },
    };
  }

  // Light on edges

  function lightEdges(root = document) {
    root.querySelectorAll(".panel").forEach((panel) => {
      if (panel.querySelector(":scope > .edge")) return;
      const edge = document.createElement("div");
      edge.className = "edge";
      edge.innerHTML = "<b></b>";
      panel.prepend(edge);
      const beam = edge.firstElementChild;
      let queued = false;
      panel.addEventListener("pointermove", (e) => {
        if (queued || reduced()) return;
        queued = true;
        requestAnimationFrame(() => {
          queued = false;
          const r = panel.getBoundingClientRect();
          beam.style.transform = `translate3d(${e.clientX - r.left}px, ${e.clientY - r.top}px, 0)`;
        });
      });
    });
  }

  const onScreen = (page) => app.state.page === page && document.visibilityState === "visible";

  Object.assign(app, { springTo, jumpTo, rollNumber, swapWords, makeRuler, lightEdges, onScreen });
})();
