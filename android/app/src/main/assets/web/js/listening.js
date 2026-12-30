// The Stats page: time in your ears per day, how it was spent, and how long a charge lasts.
(() => {
  const app = window.BudsApp;
  const { $, api, state } = app;

  const KINDS = [
    [0, "Noise cancelling"],
    [1, "Transparency"],
    [2, "Noise control off"],
  ];
  const DAY = 86400000;
  let range = 7;
  let device = "all"; // or "own" or "others"
  let picked = 0; // the bar that is showing, counted from the left
  let days = [];

  function duration(minutes) {
    if (minutes > 0 && minutes < .5) return "<1m";
    const all = Math.round(minutes);
    if (all < 60) return `${all}m`;
    return `${Math.floor(all / 60)}h${all % 60 ? `\u2009${all % 60}m` : ""}`;
  }
  const sum = (list) => list.reduce((a, b) => a + b, 0);
  const dateOf = (key) => {
    const [y, m, d] = key.split("-").map(Number);
    return Date.UTC(y, m - 1, d);
  };
  const words = (time, options) =>
    new Date(time).toLocaleDateString("en-GB", { ...options, timeZone: "UTC" });

  /** Minutes of each kind and in an ear, for each day on the chosen device. */
  function daysOf(which) {
    const { days: all, devices } = state.listening;
    if (which === "all" || devices.length < 2) return all;
    if (which === "own") return devices[0].days;
    const total = {};
    devices.slice(1).forEach((other) =>
      Object.entries(other.days).forEach(([date, row]) => {
        const [a, b, c, worn] = total[date] ?? [0, 0, 0, 0];
        total[date] = [a + row[0], b + row[1], c + row[2], Math.max(worn, row[3])];
      }),
    );
    return total;
  }

  function readDays() {
    const { today } = state.listening;
    const saved = daysOf(device);
    const last = dateOf(today);
    return Array.from({ length: range }, (_, i) => {
      const time = last - (range - 1 - i) * DAY;
      const row = saved[new Date(time).toISOString().slice(0, 10)] ?? [0, 0, 0, 0];
      const kinds = row.slice(0, 3);
      const sound = sum(kinds);
      return { time, kinds, sound, total: Math.max(sound, row[3] ?? 0) };
    });
  }

  // The top of the chart is a round number of hours, or half an hour on quiet weeks.
  const ceiling = (most) => (most <= 30 ? 30 : Math.ceil(most / 60) * 60);

  function dayName(day, i) {
    if (i === range - 1) return "today";
    if (i === range - 2) return "yesterday";
    return words(day.time, { weekday: "long", day: "numeric", month: "long" });
  }
  const whenOf = (day, i) => (i < range - 2 ? `on ${dayName(day, i)}` : dayName(day, i));

  function pick(i) {
    picked = Math.max(0, Math.min(range - 1, i));
    const day = days[picked];
    const log = state.listening;
    const pair = log.pairPlayback || {};
    const playback = d => pair[new Date(d.time).toISOString().slice(0, 10)] || 0;
    $("listen-range").textContent = range + " days";
    $("played-life").textContent = log.lifetimeMinutes == null ? "—" : duration(log.lifetimeMinutes);
    $("played-pair").hidden = !Object.keys(pair).length;
    $("played-name").textContent = state.outputName || state.deviceName;
    $("played-day").textContent = "Played " + whenOf(day, picked) + " · " + duration(playback(day));
    $("played-range").textContent = "Last " + range + " days · " + duration(sum(days.map(playback)));
    $("played-note").textContent = "Lifetime includes previously saved playback. Device estimates start with Test23 and follow the monitored output. Android-only playback counts under noise control off.";
    $("listen-time").textContent = duration(day.total);
    $("listen-day").textContent = `In your ears ${whenOf(day, picked)}`;
    $("listen-sound").textContent = duration(day.sound);
    $("listen-quiet").textContent = duration(Math.round(day.total) - Math.round(day.sound));
    [...$("listen-bars").children].forEach((bar, n) =>
      bar.classList.toggle("is-picked", n === picked),
    );
    const chart = $("listen-chart");
    chart.setAttribute("aria-valuenow", String(picked + 1));
    const sound = `${duration(day.sound)} with sound`;
    chart.setAttribute(
      "aria-valuetext",
      `${dayName(day, picked)}: ${duration(day.total)}, ${sound}`,
    );
  }

  function drawBars() {
    const top = ceiling(Math.max(...days.map((day) => day.total)));
    $("listen-top").textContent = duration(top);
    $("listen-half").textContent = duration(top / 2);
    const bars = $("listen-bars");
    if (bars.children.length !== range)
      bars.replaceChildren(
        ...days.map(() => {
          const bar = document.createElement("div");
          bar.className = "listen-bar";
          const fill = document.createElement("i");
          fill.append(document.createElement("b"));
          bar.append(fill, document.createElement("span"));
          return bar;
        }),
      );
    days.forEach((day, i) => {
      const [fill, label] = bars.children[i].children;
      // Even a minute leaves a mark, so a quiet day differs from a silent one.
      const height = day.total ? Math.max(2, (day.total / top) * 100) : 0;
      fill.style.height = `${height}%`;
      fill.firstChild.style.height = `${day.total ? (day.sound / day.total) * 100 : 0}%`;
      const every = range === 7 || (range - 1 - i) % 7 === 0;
      label.textContent = !every
        ? ""
        : words(day.time, range === 7 ? { weekday: "short" } : { day: "numeric", month: "short" });
    });
    $("listen-chart").setAttribute("aria-valuemax", String(range));
  }

  function meter(name, value, share) {
    const row = document.createElement("div");
    row.className = "listen-row";
    const title = Object.assign(document.createElement("span"), { textContent: name });
    const read = Object.assign(document.createElement("span"), { textContent: value });
    read.className = "num";
    const track = document.createElement("div");
    const fill = document.createElement("i");
    track.className = "listen-track";
    fill.style.width = `${share * 100}%`;
    track.append(fill);
    row.append(title, read, track);
    return row;
  }

  const slider = $("charge-position");
  const plot = $("charge-plot");
  const hour = t => new Date(t).toLocaleTimeString([], {hour:"2-digit",minute:"2-digit"});
  let records = [], lastHistory, lastSession;
  const xAt = t => 5 + 290 * (t - records[0][0]) / Math.max(1, records[records.length-1][0] - records[0][0]);
  function inspectReading() {
    const row = records[Number(slider.value)];
    if (!row) return;
    const values = ["Left", "Right", "Case"].map((label,i) =>
      label + " " + (row[i+1] < 0 ? "—" : row[i+1] + "%"));
    $("charge-readout").replaceChildren(...values.map(textContent =>
      Object.assign(document.createElement("span"), {textContent})));
    $("charge-marker").setAttribute("transform", "translate(" + xAt(row[0]) + " 0)");
    slider.setAttribute("aria-valuetext", [hour(row[0]), ...values].join(", "));
    $("charge-caption").textContent = hour(row[0]) + (records.length === 1
      ? " · Next reading in a new 15-minute interval."
      : " · Slide to inspect readings. Gaps mean no report.");
  }
  slider.oninput = inspectReading;
  function renderHistory() {
    const section = $("charge-history");
    const data = state.batteryHistory || "";
    section.hidden = !state.connected || !state.vendor || state.standard || !data;
    if (section.hidden) return;
    $("charge-name").textContent = state.outputName || state.deviceName;
    if (data === lastHistory && lastSession === state.profileSession) return;
    const selected = lastSession === state.profileSession && +slider.value < records.length-1
      ? records[+slider.value][0] : null;
    lastSession = state.profileSession;
    lastHistory = data;
    records = data.split(";").map(item => item.split(",").map(Number));
    const end = records.length - 1;
    slider.max = end;
    slider.disabled = !end;
    const index = records.findIndex(row => row[0] === selected);
    slider.value = index < 0 ? end : index;
    $("charge-start").textContent = hour(records[0][0]);
    $("charge-end").textContent = end ? hour(records[end][0]) : "";
    // Three separate tracks keep equal levels readable. Only join neighbouring reports.
    let svg = "";
    for (let lane=1; lane<=3; lane++) {
      const base = 35 + 38*(lane-1);
      svg += '<g><path class="charge-grid" d="M5 ' + base + 'h290"/>';
      let prev;
      for (const row of records) {
        if (row[lane] < 0) { prev = null; continue; }
        const x = xAt(row[0]), y = base - row[lane]*.29;
        if (prev && row[0]-prev.time <= 1800000)
          svg += '<path d="M' + prev.x + ' ' + prev.y + 'L' + x + ' ' + y + '"/>';
        svg += '<circle cx="' + x + '" cy="' + y + '" r="1.9"/>';
        prev = {x,y,time:row[0]};
      }
      svg += "</g>";
    }
    plot.innerHTML = svg + '<path id="charge-marker" d="M0 1V114"/>';
    inspectReading();
  }

  function renderListening() {
    if (state.page !== "listening") return;
    renderHistory();
    $("automatic-status").textContent = state.backupFailed
      ? "Automatic backup failed. Check storage or choose a new file."
      : state.backupTime ? "Local backup · " + new Date(state.backupTime).toLocaleString()
      : "Automatic backup starts when listening history is recorded.";
    $("auto-history").textContent = state.backupExternal ? "Stop file updates" : "Choose auto file";
    $("recover-history").disabled = !state.backupTime;
    const several = state.listening.devices.length > 1;
    if (!several) device = "all";
    $("device-segmented").hidden = !several;
    if (several) app.setSegment("device-segmented", "device-thumb", (d) => d.device === device);
    $("listen-note").textContent =
      device === "all"
        ? "Time on both devices at once counts only once here."
        : "Time without sound counts on every device your buds are connected to.";
    $("listen-note").hidden = !several;
    const wasLast = !days.length || picked === days.length - 1;
    days = readDays();
    drawBars();
    pick(wasLast ? range - 1 : picked);

    const total = sum(days.map((day) => day.total));
    const heard = sum(days.map((day) => day.sound));
    const best = days.reduce((a, b) => (b.total > a.total ? b : a));
    $("listen-average").textContent = duration(total / range);
    $("listen-total").textContent = duration(total);
    $("listen-best").textContent = total ? duration(best.total) : "None yet";

    $("listen-kinds").replaceChildren(
      ...KINDS.map(([at, name]) => {
        const minutes = sum(days.map((day) => day.kinds[at]));
        return meter(name, duration(minutes), heard ? minutes / heard : 0);
      }),
    );

    const b = state.battery;
    const live = state.vendor && !state.standard && b.left != null && b.right != null;
    const gap = Math.abs(b.left - b.right);
    $("battery-balance").textContent = live
      ? "Now · Left " + b.left + "% · Right " + b.right + "% · " +
        (gap ? (b.left < b.right ? "Left" : "Right") + " lower by " + gap + " percentage points" : "Even charge")
      : "";
    const months = Object.entries(state.listening.battery).sort().reverse().slice(0, 6);
    const longest = Math.max(1, ...months.flatMap(([,m]) => [m.off || 0, m.noise || 0]));
    $("listen-battery").replaceChildren(
      ...months.flatMap(([month, { noise, off }]) => {
        const name = words(dateOf(`${month}-01`), { month: "long", year: "numeric" });
        return [
          noise &&
            meter(`${name}, noise control on`, duration(noise), Math.min(1, noise / longest)),
          off && meter(`${name}, noise control off`, duration(off), Math.min(1, off / longest)),
        ].filter(Boolean);
      }),
    );
    $("listen-battery-note").textContent = months.length
      ? "Estimated playback per charge across your listening history. Bars are relative to your longest estimate."
      : "Appears once you've used about 15% of a charge while listening.";
  }

  $("auto-history").onclick = () => api()?.auto_history();
  $("recover-history").onclick = () => api()?.recover_history();
  $("backup-listening").onclick = () => api()?.backup_listening();
  $("restore-listening").onclick = () => api()?.restore_listening();
  document.querySelectorAll("#listen-segmented .segmented-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      range = Number(btn.dataset.days);
      days = [];
      document
        .querySelectorAll("#listen-segmented .segmented-btn")
        .forEach((b) => b.setAttribute("aria-selected", String(b === btn)));
      app.setSegment("listen-segmented", "listen-thumb", (d) => Number(d.days) === range);
      renderListening();
    });
  });

  document.querySelectorAll("#device-segmented .segmented-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      device = btn.dataset.device;
      renderListening();
    });
  });
  setInterval(() => {
    if (app.onScreen("listening")) api()?.refresh_listening();
  }, 20000);

  // Point at a day, drag across them, or use the arrow keys.
  const chart = $("listen-chart");
  const pointed = (e) => {
    const r = $("listen-bars").getBoundingClientRect();
    pick(Math.floor(((e.clientX - r.left) / r.width) * range));
  };
  // A vertical scroll or a mouse passing over the graph must not select an empty day.
  let start = null;
  chart.addEventListener("pointerdown", e => {
    if (!e.isPrimary || e.button !== 0) return;
    start = { id:e.pointerId, x:e.clientX, y:e.clientY };
    chart.setPointerCapture(e.pointerId);
  });
  chart.addEventListener("pointermove", e => {
    if (start?.id !== e.pointerId) return;
    const dx = Math.abs(e.clientX - start.x), dy = Math.abs(e.clientY - start.y);
    if (dy > 8 && dy > dx) start = null;
    else if (dx > 8) pointed(e);
  });
  chart.addEventListener("pointerup", e => {
    if (start?.id === e.pointerId) { pointed(e); start = null; }
  });
  chart.addEventListener("lostpointercapture", e => {
    if (start?.id === e.pointerId) start = null;
  });
  chart.addEventListener("keydown", (e) => {
    const next = { ArrowLeft: picked - 1, ArrowRight: picked + 1, Home: 0, End: range - 1 }[e.key];
    if (next == null) return;
    e.preventDefault();
    pick(next);
  });

  Object.assign(app, { renderListening });
})();
