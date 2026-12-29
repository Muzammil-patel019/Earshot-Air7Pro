// Only show data reported by the current firmware session.
(() => {
  const app = window.BudsApp;
  const { $, api, state: s, GESTURE_LABELS } = app;
  const choice = $("stored-choice"), action = $("stored-op"), name = $("stored-name");
  const submit = $("stored-confirm"), bass = $("bass-level"), factory = $("factory-eq");
  let signature, confirmDelete = false, busy = false;
  const entry = () => s.devicePresets?.find(p => p.id === Number(choice.value));
  const operation = () => entry() ? action.value : "add";

  function form() {
    const p = entry(), op = operation();
    action.hidden = !p;
    action.querySelector('[value="delete"]').disabled = !!p?.selected;
    name.hidden = op !== "add" && op !== "rename";
    submit.disabled = busy || (op === "delete" && !!p?.selected);
    submit.classList.toggle("btn-danger", op === "delete");
    submit.textContent = busy ? "Checking…" : ({
      add:"Save & apply", select:"Apply", rename:"Rename", update:"Replace curve",
      delete:confirmDelete ? "Confirm deletion" : "Delete"
    })[op];
    $("stored-status").textContent = p ?
      (p.selected ? "Active · " : "") + p.gains.join(" / ") + " dB" :
      "Save the curve above as a new six-band preset.";
    $("stored-help").textContent = op === "delete" ? "Permanent. Only inactive presets can be deleted." :
      op === "rename" ? "Use a unique name up to 24 UTF-8 bytes." :
      (op === "update" ? "Overwrites this preset with the curve above. " : "") +
      "Applies on the earbuds and resets phone EQ to flat.";
  }

  function resetForm() {
    confirmDelete = false;
    name.value = operation() === "rename" ? entry().name : "";
    form();
  }
  choice.onchange = () => { action.value = "select"; resetForm(); };
  action.onchange = resetForm;
  submit.onclick = async () => {
    const op = operation(), id = entry()?.id ?? -1, value = name.value.trim();
    if (!name.hidden && (!value || new TextEncoder().encode(value).length > 24)) {
      app.showToast("Enter a name up to 24 UTF-8 bytes.");
      return;
    }
    if (op === "delete" && !confirmDelete) { confirmDelete = true; form(); return; }
    busy = choice.disabled = action.disabled = name.disabled = true;
    form();
    const ok = await api()?.edit_preset(op, id, value);
    busy = choice.disabled = action.disabled = name.disabled = confirmDelete = false;
    if (ok) { action.value = "select"; name.value = ""; }
    form();
    app.showToast(ok ? "Confirmed by earbuds" : "Change not confirmed. Check the name and refresh.");
  };

  for (let n = -5; n <= 5; n++) bass.add(new Option((n > 0 ? "+" : "") + n, n));
  bass.onchange = async () => {
    bass.disabled = true;
    if (!(await api()?.bass_level(Number(bass.value)))) app.showToast("Bass level not confirmed.");
    bass.value = s.bassLevel;
    bass.disabled = false;
  };

  $("check-link").onclick = async () => {
    if (!(await api()?.check_link())) app.showToast("Finish other tests and check your connection.");
  };

  app.renderHardware = () => {
    $("link-row").hidden = !s.hasAnc;
    $("copy-connection").disabled = !!s.checkingLink;
    $("connection-hint").textContent = !s.hasAnc ? "Recent connections and disconnects" :
      s.checkingLink ? "Copy will be available when the check finishes." :
      s.linkReport ? "Includes test results, reported firmware and connection history." :
      "Tap Test above to include results with firmware and connection history.";
    $("check-link").disabled = !!(s.checkingLink || s.fitRunning || s.ringing);
    $("link-report").textContent = s.checkingLink ? "Waiting for earbud replies…" :
      s.linkReport || "Measure control response times without changing settings.";
    const pro = s.productId === 0x064c12, onePlus = s.productId === 0x065414;
    $("sensor-row").hidden = !pro;
    const wear = value => value == null ? "unknown" : value ? "in ear" : "out";
    $("wear-status").textContent = "Left " + wear(s.wornLeft) + " · Right " + wear(s.wornRight);
    $("touch-status").textContent = s.touchSide ?
      ["Last touch", s.touchSide === 1 ? "Left" : "Right", ["Double tap","Triple tap","Hold"][s.touchType-2],
        GESTURE_LABELS[s.touchAction] || "Other"].join(" · ") : "Waiting for a touch report";
    $("codec-hint").textContent = pro ?
      "Allows LHDC if your phone supports it. Check the active codec in Android Developer options during playback." :
      "A higher-quality Bluetooth codec, when supported";
    $("bass-level-row").hidden = s.bassLevel == null;
    if (!bass.disabled) bass.value = s.bassLevel;
    const labels = onePlus ? ["Original","Serenade","Bass"] : ["Original","Deep Bass","Serenade","Clear Bass"];
    if (factory.dataset.model !== String(s.productId)) {
      factory.dataset.model = String(s.productId);
      factory.replaceChildren(new Option("Choose",""), ...labels.map((label,i) => new Option(label,i)));
    }
    const active = s.devicePresets?.find(p => p.selected)?.name || labels[s.hardwareEq];
    $("factory-hint").textContent = (s.eqOnBuds ? "Active · EarshotPro. " : active ? "Active · " + active + ". " : "") +
      "Selecting a preset resets phone EQ to flat.";
    $("stored-row").hidden = !s.hasAnc || !s.devicePresets;
    const next = JSON.stringify([s.outputId, s.productId, s.devicePresets]);
    if (next !== signature) {
      signature = next;
      const entries = s.devicePresets || [];
      choice.replaceChildren(new Option("New preset",""), ...entries.map(p => new Option(p.name, p.id)));
      choice.value = entries.find(p => p.selected)?.id ?? "";
      action.value = "select";
      resetForm();
    }
  };
})();
