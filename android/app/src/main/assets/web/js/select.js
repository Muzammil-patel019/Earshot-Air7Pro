(() => {
  const app = window.BudsApp;
  const { $, prefersReducedMotion } = app;

  const toastContainer = $("toast-container");
  const selectPortal = $("select-portal");
  const CHEVRONS_SVG = `<svg class="select-chevrons" viewBox="0 0 10 14" aria-hidden="true"><path d="M5 1.5L8.5 5.5H1.5L5 1.5Z" fill="currentColor"/><path d="M5 12.5L1.5 8.5H8.5L5 12.5Z" fill="currentColor"/></svg>`;
  let activeSelect = null;

  function showToast(message) {
    const t = document.createElement("div");
    t.className = "toast";
    t.textContent = message;
    toastContainer.appendChild(t);
    requestAnimationFrame(() => t.classList.add("open"));
    setTimeout(() => {
      t.classList.remove("open");
      setTimeout(() => t.remove(), prefersReducedMotion() ? 0 : 180);
    }, 2600);
  }

  function closeActiveSelect(immediate = false, restoreFocus = false) {
    if (!activeSelect) return false;
    const closing = activeSelect;
    activeSelect = null;
    closing.cleanup(immediate, restoreFocus);
    return true;
  }

  function createSelect({
    mountEl,
    rowEl,
    label,
    value,
    options,
    mutedValue = null,
    nameOf = String, // for a value that isn't one of the options
    renderFooter = null,
    canOpen = () => true,
    onChange,
  }) {
    let currentValue = value;
    let isOpen = false;
    let menuEl = null;
    let closeTimer = 0;
    let swapTimer = 0;

    const trigger = document.createElement("button");
    trigger.type = "button";
    trigger.className = "select-trigger";
    trigger.setAttribute("role", "combobox");
    trigger.setAttribute("aria-expanded", "false");
    trigger.setAttribute("aria-haspopup", "listbox");
    trigger.setAttribute("aria-label", label);

    const labelSpan = document.createElement("span");
    labelSpan.className = "select-trigger-label";
    trigger.appendChild(labelSpan);
    trigger.insertAdjacentHTML("beforeend", CHEVRONS_SVG);
    mountEl.innerHTML = "";
    mountEl.appendChild(trigger);

    function getLabel(val) {
      return options.find((o) => o.value === val)?.label ?? nameOf(val);
    }

    function syncTriggerText(animateSwap = false) {
      clearTimeout(swapTimer);
      labelSpan.classList.remove("is-swapping");
      const text = getLabel(currentValue);
      trigger.classList.toggle(
        "is-muted",
        (mutedValue !== null && currentValue === mutedValue) || currentValue == null,
      );
      if (animateSwap && !prefersReducedMotion()) {
        labelSpan.classList.add("is-swapping");
        swapTimer = setTimeout(() => {
          labelSpan.textContent = text;
          labelSpan.classList.remove("is-swapping");
        }, 60);
      } else {
        labelSpan.textContent = text;
      }
    }
    syncTriggerText(false);

    function openMenu() {
      if (isOpen || !canOpen()) return;
      closeActiveSelect(true, false);
      isOpen = true;
      trigger.setAttribute("aria-expanded", "true");

      menuEl = document.createElement("div");
      menuEl.className = "select-menu";

      const headerBtn = document.createElement("button");
      headerBtn.type = "button";
      headerBtn.className = "select-menu-header";
      headerBtn.setAttribute("aria-label", `${label} (${getLabel(currentValue)})`);
      headerBtn.innerHTML = `<span class="select-menu-header-label">${getLabel(currentValue)}</span>${CHEVRONS_SVG}`;
      headerBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        closeActiveSelect(false, true);
      });
      menuEl.appendChild(headerBtn);

      const listEl = document.createElement("div");
      listEl.className = "select-menu-list";
      listEl.setAttribute("role", "listbox");
      listEl.setAttribute("aria-label", label);

      let activeIdx = Math.max(
        0,
        options.findIndex((o) => o.value === currentValue),
      );
      const optionEls = [];

      function updateActiveHighlight(scrollIntoView = false) {
        optionEls.forEach((btn, i) => {
          btn.classList.toggle("is-active", i === activeIdx);
          if (i === activeIdx && scrollIntoView) {
            btn.scrollIntoView({ block: "nearest" });
          }
        });
      }

      function updateScrollFades() {
        const canTop = listEl.scrollTop > 2;
        const canBottom = listEl.scrollTop + listEl.clientHeight < listEl.scrollHeight - 2;
        listEl.classList.toggle("can-scroll-top", canTop);
        listEl.classList.toggle("can-scroll-bottom", canBottom);
      }

      function selectOption(opt, idx) {
        activeIdx = idx;
        optionEls.forEach((btn, i) => {
          const sel = i === idx;
          btn.classList.toggle("is-selected", sel);
          btn.setAttribute("aria-selected", String(sel));
        });
        const prevVal = currentValue;
        currentValue = opt.value;
        syncTriggerText(true);
        headerBtn.querySelector(".select-menu-header-label").textContent = opt.label;

        const delay = prefersReducedMotion() ? 0 : 120;
        closeTimer = setTimeout(() => closeActiveSelect(false, true), delay);

        const revert = () => {
          currentValue = prevVal;
          syncTriggerText(false);
          showToast("Couldn't update. Try again.");
        };

        onChange(opt.value, prevVal)?.then((ok) => {
          if (ok === false) revert();
        }, revert);
      }

      options.forEach((opt, idx) => {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = `select-option${opt.value === currentValue ? " is-selected" : ""}`;
        btn.style.setProperty("--opt-i", String(idx));
        btn.setAttribute("role", "option");
        btn.setAttribute("aria-selected", String(opt.value === currentValue));
        btn.innerHTML = `<span class="select-option-label">${opt.label}</span>`;
        btn.addEventListener("mouseenter", () => {
          activeIdx = idx;
          updateActiveHighlight(false);
        });
        btn.addEventListener("click", (e) => {
          e.stopPropagation();
          selectOption(opt, idx);
        });
        optionEls.push(btn);
        listEl.appendChild(btn);

        if (renderFooter) {
          const extra = renderFooter(opt.value);
          if (extra) listEl.appendChild(extra);
        }
      });

      listEl.addEventListener("scroll", updateScrollFades);
      menuEl.appendChild(listEl);
      selectPortal.appendChild(menuEl);

      // Anchor menu right-aligned to the trigger with a 16px viewport margin.
      const tRect = trigger.getBoundingClientRect();
      const menuW = Math.max(240, Math.round(tRect.width));
      menuEl.style.width = `${menuW}px`;
      const left = Math.max(16, Math.min(window.innerWidth - menuW - 16, tRect.right - menuW));
      menuEl.style.left = `${left}px`;

      const menuH = Math.min(420, menuEl.scrollHeight || 420);
      const roomBelow = window.innerHeight - tRect.top - 16;
      const flipUp = roomBelow < menuH && tRect.top - 16 >= menuH;
      if (flipUp) {
        menuEl.classList.add("flip-up");
        menuEl.style.top = `${Math.max(16, tRect.top - menuH - 4)}px`;
      } else {
        menuEl.style.top = `${Math.max(16, Math.min(window.innerHeight - menuH - 16, tRect.top))}px`;
      }

      updateActiveHighlight(false);
      updateScrollFades();

      if (prefersReducedMotion()) {
        menuEl.classList.add("open");
      } else {
        requestAnimationFrame(() => {
          if (menuEl) menuEl.classList.add("open");
        });
      }

      function onDocPointerDown(e) {
        if (
          menuEl &&
          !menuEl.contains(e.target) &&
          !trigger.contains(e.target) &&
          !(rowEl && rowEl.contains(e.target))
        ) {
          closeActiveSelect(false, false);
        }
      }

      function onDocKeyDown(e) {
        if (e.key === "Escape") {
          e.preventDefault();
          closeActiveSelect(false, true);
        } else if (e.key === "ArrowDown") {
          e.preventDefault();
          activeIdx = (activeIdx + 1) % options.length;
          updateActiveHighlight(true);
        } else if (e.key === "ArrowUp") {
          e.preventDefault();
          activeIdx = (activeIdx - 1 + options.length) % options.length;
          updateActiveHighlight(true);
        } else if (e.key === "Home") {
          e.preventDefault();
          activeIdx = 0;
          updateActiveHighlight(true);
        } else if (e.key === "End") {
          e.preventDefault();
          activeIdx = options.length - 1;
          updateActiveHighlight(true);
        } else if (e.key === "Enter" || (e.key === " " && e.target.tagName !== "INPUT")) {
          e.preventDefault();
          selectOption(options[activeIdx], activeIdx);
        } else if (e.key.length === 1 && /^[a-z0-9]$/i.test(e.key)) {
          const ch = e.key.toLowerCase();
          for (let offset = 1; offset <= options.length; offset++) {
            const idx = (activeIdx + offset) % options.length;
            if (options[idx].label.toLowerCase().startsWith(ch)) {
              activeIdx = idx;
              updateActiveHighlight(true);
              break;
            }
          }
        }
      }

      function onWindowResize() {
        closeActiveSelect(true, false);
      }

      document.addEventListener("pointerdown", onDocPointerDown);
      document.addEventListener("keydown", onDocKeyDown);
      window.addEventListener("resize", onWindowResize);

      activeSelect = {
        cleanup(immediate, restoreFocus) {
          if (!isOpen) return;
          isOpen = false;
          clearTimeout(closeTimer);
          trigger.setAttribute("aria-expanded", "false");
          document.removeEventListener("pointerdown", onDocPointerDown);
          document.removeEventListener("keydown", onDocKeyDown);
          window.removeEventListener("resize", onWindowResize);
          const elToRemove = menuEl;
          menuEl = null;
          if (elToRemove) {
            if (immediate || prefersReducedMotion()) {
              elToRemove.remove();
            } else {
              elToRemove.classList.remove("open");
              elToRemove.classList.add("closing");
              setTimeout(() => elToRemove.remove(), 130);
            }
          }
          if (restoreFocus) trigger.focus();
        },
      };
    }

    trigger.addEventListener("click", (e) => {
      e.stopPropagation();
      if (isOpen) closeActiveSelect(false, true);
      else openMenu();
    });

    trigger.addEventListener("keydown", (e) => {
      if (
        !isOpen &&
        (e.key === "Enter" || e.key === " " || e.key === "ArrowDown" || e.key === "ArrowUp")
      ) {
        e.preventDefault();
        openMenu();
      }
    });

    if (rowEl) {
      rowEl.addEventListener("click", (e) => {
        if (trigger.contains(e.target)) return;
        if (isOpen) closeActiveSelect(false, true);
        else openMenu();
      });
    }

    return {
      setValue(nextVal) {
        currentValue = nextVal;
        syncTriggerText(false);
      },
    };
  }

  Object.assign(app, { showToast, closeActiveSelect, createSelect });
})();
