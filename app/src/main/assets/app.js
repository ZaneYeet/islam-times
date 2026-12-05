(function () {
  "use strict";

  const Core = window.NoorCore;
  const Bridge = window.NoorBridge || null;

  const PREFS_KEY = "noor_prefs_v1";
  const CACHE_KEY = "noor_cache_v1";

  const DEFAULT_PREFS = {
    lat: 21.4225,
    lon: 39.8262,
    city: "Makkah",
    autoLocation: true,
    method: 4, // Umm al-Qura default until user picks
    school: 0, // 0 = Shafi'i, 1 = Hanafi
    sound: "off", // "off" | "full" | "10sec" | "takbir"
    alarms: {
      Fajr: false,
      Dhuhr: false,
      Asr: false,
      Maghrib: false,
      Isha: false
    },
    use24h: false
  };

  let prefs = loadPrefs();
  let cache = loadCache();
  let lastScrollY = 0;
  let searchTimer = null;

  const el = {
    cityTrigger: document.getElementById("cityTrigger"),
    cityLabel: document.getElementById("cityLabel"),
    statusBadge: document.getElementById("statusBadge"),
    settingsBtn: document.getElementById("settingsBtn"),
    heroStack: document.getElementById("heroStack"),
    heroCard: document.getElementById("heroCard"),
    heroRole: document.getElementById("heroRole"),
    heroName: document.getElementById("heroName"),
    heroTime: document.getElementById("heroTime"),
    secondHeroCard: document.getElementById("secondHeroCard"),
    secondHeroRole: document.getElementById("secondHeroRole"),
    secondHeroName: document.getElementById("secondHeroName"),
    secondHeroTime: document.getElementById("secondHeroTime"),
    drawerToggle: document.getElementById("drawerToggle"),
    drawerList: document.getElementById("drawerList"),
    drawerInner: document.getElementById("drawerInner"),
    bottomPill: document.getElementById("bottomPill"),
    pillPrimary: document.getElementById("pillPrimary"),
    pillCountdown: document.getElementById("pillCountdown"),
    pillEndLabel: document.getElementById("pillEndLabel"),
    pillEndValue: document.getElementById("pillEndValue"),
    pillNextLabel: document.getElementById("pillNextLabel"),
    pillNextValue: document.getElementById("pillNextValue"),
    sheetBackdrop: document.getElementById("sheetBackdrop"),
    sheetPanel: document.getElementById("sheetPanel"),
    sheetClose: document.getElementById("sheetClose"),
    citySearchInput: document.getElementById("citySearchInput"),
    gpsBtn: document.getElementById("gpsBtn"),
    cityResults: document.getElementById("cityResults"),
    schoolSeg: document.getElementById("schoolSeg"),
    methodGrid: document.getElementById("methodGrid"),
    soundSeg: document.getElementById("soundSeg"),
    alarmPrayers: document.getElementById("alarmPrayers")
  };

  function loadPrefs() {
    try {
      const raw = localStorage.getItem(PREFS_KEY);
      if (!raw) return structuredClone(DEFAULT_PREFS);
      const parsed = JSON.parse(raw);
      return {
        ...DEFAULT_PREFS,
        ...parsed,
        alarms: { ...DEFAULT_PREFS.alarms, ...(parsed.alarms || {}) }
      };
    } catch (_) {
      return structuredClone(DEFAULT_PREFS);
    }
  }

  function savePrefs() {
    try {
      localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
    } catch (_) {}
  }

  function loadCache() {
    try {
      const raw = localStorage.getItem(CACHE_KEY);
      return raw ? JSON.parse(raw) : { key: "", days: {} };
    } catch (_) {
      return { key: "", days: {} };
    }
  }

  function saveCache() {
    try {
      localStorage.setItem(CACHE_KEY, JSON.stringify(cache));
    } catch (_) {}
  }

  function cacheKeyForPrefs() {
    return `${prefs.lat.toFixed(2)},${prefs.lon.toFixed(2)}|m=${prefs.method}|s=${prefs.school}`;
  }

  function haptic(kind) {
    if (Bridge && typeof Bridge.haptic === "function") {
      Bridge.haptic(kind || "click");
    }
  }

  window.__setSafeInsets = function (topDp, bottomDp) {
    document.documentElement.style.setProperty("--safe-top", `${topDp}px`);
    document.documentElement.style.setProperty("--safe-bottom", `${bottomDp}px`);
  };

  window.__onNativeLocation = function (loc) {
    if (!loc || typeof loc.lat !== "number" || typeof loc.lon !== "number") return;
    prefs.lat = loc.lat;
    prefs.lon = loc.lon;
    prefs.city = loc.city && loc.city.trim() ? loc.city.trim() : `${loc.lat.toFixed(2)}°, ${loc.lon.toFixed(2)}°`;
    prefs.autoLocation = true;
    savePrefs();
    renderPrefsUI();
    ensure60DayCache(true);
  };

  window.__onNativeLocationError = function () {
    el.statusBadge.textContent = "Manual";
    renderPrefsUI();
    ensure60DayCache(false);
  };

  function countCachedAhead(daysMap, now) {
    let count = 0;
    for (let i = 0; i < 62; i++) {
      const d = new Date(now.getFullYear(), now.getMonth(), now.getDate() + i);
      if (daysMap[Core.dateKey(d)]) count++;
    }
    return count;
  }

  async function ensure60DayCache(forceRefresh) {
    const key = cacheKeyForPrefs();
    const now = new Date();
    const sameKey = cache.key === key;
    const ahead = sameKey ? countCachedAhead(cache.days, now) : 0;

    if (!forceRefresh && sameKey && ahead >= 55) {
      el.statusBadge.textContent = "60d cached";
      renderTick();
      syncAlarms();
      return;
    }

    el.statusBadge.textContent = "Syncing...";
    const mergedDays = sameKey ? Core.pruneOldDays(cache.days, now) : {};

    // Fetch current month + next 2 months to guarantee >= 60 days offline coverage
    const months = [];
    for (let offset = 0; offset < 3; offset++) {
      const mDate = new Date(now.getFullYear(), now.getMonth() + offset, 1);
      months.push({ year: mDate.getFullYear(), month: mDate.getMonth() + 1 });
    }

    try {
      const responses = await Promise.all(
        months.map(({ year, month }) =>
          fetch(
            `https://api.aladhan.com/v1/calendar/${year}/${month}?latitude=${encodeURIComponent(
              prefs.lat
            )}&longitude=${encodeURIComponent(prefs.lon)}&method=${prefs.method}&school=${prefs.school}`
          ).then((r) => {
            if (!r.ok) throw new Error(`HTTP ${r.status}`);
            return r.json();
          })
        )
      );

      for (const res of responses) {
        if (res && Array.isArray(res.data)) {
          Object.assign(mergedDays, Core.compactAladhanMonth(res.data));
        }
      }

      cache = { key, fetchedAt: Date.now(), days: Core.pruneOldDays(mergedDays, now) };
      saveCache();
      el.statusBadge.textContent = "60d cached";
      renderTick();
      syncAlarms();
    } catch (_) {
      const fallbackCount = countCachedAhead(cache.days || {}, now);
      el.statusBadge.textContent = fallbackCount > 0 ? `Offline · ${fallbackCount}d` : "Offline";
      renderTick();
    }
  }

  function renderTick() {
    const now = new Date();
    const nowMs = now.getTime();
    const todayKey = Core.dateKey(now);
    const tomDate = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
    const tomKey = Core.dateKey(tomDate);

    const todayTimings = cache.days && cache.days[todayKey];
    const tomorrowTimings = cache.days && cache.days[tomKey];

    el.cityLabel.textContent = prefs.city || "Select city";

    if (!todayTimings) {
      el.heroName.textContent = "Waiting for data";
      el.heroTime.textContent = "--:--";
      el.secondHeroName.textContent = "--";
      el.secondHeroTime.textContent = "--:--";
      el.pillPrimary.textContent = "Connect to cache 60 days";
      el.pillCountdown.textContent = "--";
      return;
    }

    const state = Core.resolvePrayerViewState(nowMs, todayTimings, tomorrowTimings, now);

    // Order Hero and Second Hero: if Dhuhr active & Asr <= 1h, Second Hero (Dhuhr) sits ABOVE Hero (Asr)
    if (state.secondHeroAbove) {
      if (el.heroStack.firstElementChild !== el.secondHeroCard) {
        el.heroStack.insertBefore(el.secondHeroCard, el.heroCard);
      }
    } else {
      if (el.heroStack.firstElementChild !== el.heroCard) {
        el.heroStack.insertBefore(el.heroCard, el.secondHeroCard);
      }
    }

    el.heroRole.textContent = state.hero.role;
    el.heroName.textContent = state.hero.name;
    el.heroTime.textContent = Core.formatTime(state.hero.timeMs, prefs.use24h);

    el.secondHeroRole.textContent = state.secondHero.role;
    el.secondHeroName.textContent = state.secondHero.name;
    el.secondHeroTime.textContent = Core.formatTime(state.secondHero.timeMs, prefs.use24h);

    // Collapsed drawer items (includes Sunrise & Last Third of the Night)
    el.drawerInner.innerHTML = state.collapsedItems
      .map((item) => {
        const isSpecial = item.key === "Sunrise" || item.key === "LastThird";
        return `
          <div class="prayer-row ${isSpecial ? "special" : ""}">
            <div class="prayer-row-left">
              <span class="prayer-row-name">${item.name}</span>
              <span class="prayer-row-note">${item.note}</span>
            </div>
            <span class="prayer-row-time">${Core.formatTime(item.timeMs, prefs.use24h)}</span>
          </div>
        `;
      })
      .join("");

    // Bottom Liquid Glass Pill
    if (state.currentPrayer && state.currentEndMs != null) {
      const remEnd = state.currentEndMs - nowMs;
      el.pillPrimary.textContent = `${state.currentPrayer} ends in`;
      el.pillCountdown.textContent = Core.formatDuration(remEnd);
      el.pillEndLabel.textContent = `${state.currentPrayer} ends (${state.currentEndName})`;
      el.pillEndValue.textContent = Core.formatTime(state.currentEndMs, prefs.use24h);
    } else {
      const remNext = (state.nextPrayerMs || nowMs) - nowMs;
      el.pillPrimary.textContent = `${state.nextPrayerName} starts in`;
      el.pillCountdown.textContent = Core.formatDuration(remNext);
      el.pillEndLabel.textContent = "Fajr ended (Sunrise)";
      el.pillEndValue.textContent = Core.formatTime(state.timestamps.Sunrise, prefs.use24h);
    }

    const remNextStart = state.nextPrayerMs != null ? Core.formatDuration(state.nextPrayerMs - nowMs) : "--";
    el.pillNextLabel.textContent = `${state.nextPrayerName} starts`;
    el.pillNextValue.textContent = `${Core.formatTime(state.nextPrayerMs, prefs.use24h)} · ${remNextStart}`;
  }

  function syncAlarms() {
    if (!Bridge || typeof Bridge.scheduleAlarms !== "function") return;
    const now = new Date();
    const nowMs = now.getTime();
    const todayKey = Core.dateKey(now);
    const tomDate = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
    const tomKey = Core.dateKey(tomDate);
    const todayTimings = cache.days && cache.days[todayKey];
    const tomTimings = cache.days && cache.days[tomKey];
    if (!todayTimings) return;

    const payload = Core.PRAYER_ORDER.map((name) => {
      let triggerAt = Core.parseAladhanTime(todayTimings[name], now);
      if (triggerAt != null && triggerAt <= nowMs && tomTimings) {
        triggerAt = Core.parseAladhanTime(tomTimings[name], tomDate);
      }
      return {
        name,
        enabled: Boolean(prefs.alarms[name]) && prefs.sound !== "off",
        sound: prefs.sound,
        triggerAt: triggerAt || 0,
        timeLabel: Core.formatTime(triggerAt, prefs.use24h)
      };
    });

    Bridge.scheduleAlarms(JSON.stringify(payload));
  }

  function renderPrefsUI() {
    el.cityLabel.textContent = prefs.city || "Select city";

    el.schoolSeg.querySelectorAll(".seg-btn").forEach((btn) => {
      btn.classList.toggle("active", Number(btn.dataset.school) === prefs.school);
    });

    el.methodGrid.querySelectorAll(".method-btn").forEach((btn) => {
      btn.classList.toggle("active", Number(btn.dataset.method) === prefs.method);
    });

    el.soundSeg.querySelectorAll(".seg-btn").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.sound === prefs.sound);
    });

    const alarmsDisabled = prefs.sound === "off";
    el.alarmPrayers.innerHTML = Core.PRAYER_ORDER.map((name) => {
      const on = Boolean(prefs.alarms[name]);
      return `<button class="alarm-chip ${on && !alarmsDisabled ? "active" : ""}" data-prayer="${name}" type="button" ${
        alarmsDisabled ? "disabled" : ""
      }>${name}</button>`;
    }).join("");
  }

  async function searchCities(query) {
    const q = query.trim();
    if (q.length < 2) {
      el.cityResults.innerHTML = "";
      return;
    }
    try {
      const res = await fetch(
        `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(q)}&count=6&language=en&format=json`
      );
      const data = await res.json();
      const list = Array.isArray(data.results) ? data.results : [];
      el.cityResults.replaceChildren(
        ...list.map((c) => {
          const btn = document.createElement("button");
          btn.className = "city-option";
          btn.type = "button";
          btn.dataset.lat = String(c.latitude);
          btn.dataset.lon = String(c.longitude);
          btn.dataset.city = String(c.name || "");
          btn.textContent = [c.name, c.admin1, c.country].filter(Boolean).join(", ");
          return btn;
        })
      );
    } catch (_) {
      el.cityResults.innerHTML = "";
    }
  }

  function openSheet() {
    haptic("click");
    el.sheetBackdrop.classList.add("open");
    el.sheetBackdrop.setAttribute("aria-hidden", "false");
  }

  function closeSheet() {
    haptic("tick");
    el.sheetBackdrop.classList.remove("open");
    el.sheetBackdrop.setAttribute("aria-hidden", "true");
  }

  function bindEvents() {
    el.bottomPill.addEventListener("click", () => {
      haptic("click");
      const expanded = el.bottomPill.classList.toggle("expanded");
      el.bottomPill.setAttribute("aria-expanded", String(expanded));
    });

    el.drawerToggle.addEventListener("click", () => {
      haptic("tick");
      const isOpen = el.drawerList.classList.toggle("open");
      el.drawerToggle.setAttribute("aria-expanded", String(isOpen));
    });

    el.cityTrigger.addEventListener("click", openSheet);
    el.settingsBtn.addEventListener("click", openSheet);
    el.sheetClose.addEventListener("click", closeSheet);
    el.sheetBackdrop.addEventListener("click", (e) => {
      if (e.target === el.sheetBackdrop) closeSheet();
    });

    el.gpsBtn.addEventListener("click", () => {
      haptic("confirm");
      if (Bridge && typeof Bridge.requestLocation === "function") {
        Bridge.requestLocation();
      }
      closeSheet();
    });

    el.citySearchInput.addEventListener("input", () => {
      clearTimeout(searchTimer);
      searchTimer = setTimeout(() => searchCities(el.citySearchInput.value), 260);
    });

    el.cityResults.addEventListener("click", (e) => {
      const btn = e.target.closest(".city-option");
      if (!btn) return;
      haptic("confirm");
      prefs.lat = parseFloat(btn.dataset.lat);
      prefs.lon = parseFloat(btn.dataset.lon);
      prefs.city = btn.dataset.city;
      prefs.autoLocation = false;
      savePrefs();
      el.cityResults.innerHTML = "";
      el.citySearchInput.value = "";
      renderPrefsUI();
      ensure60DayCache(true);
      closeSheet();
    });

    el.schoolSeg.addEventListener("click", (e) => {
      const btn = e.target.closest(".seg-btn");
      if (!btn) return;
      haptic("tick");
      prefs.school = Number(btn.dataset.school);
      savePrefs();
      renderPrefsUI();
      ensure60DayCache(true);
    });

    el.methodGrid.addEventListener("click", (e) => {
      const btn = e.target.closest(".method-btn");
      if (!btn) return;
      haptic("tick");
      prefs.method = Number(btn.dataset.method);
      savePrefs();
      renderPrefsUI();
      ensure60DayCache(true);
    });

    el.soundSeg.addEventListener("click", (e) => {
      const btn = e.target.closest(".seg-btn");
      if (!btn) return;
      haptic("tick");
      prefs.sound = btn.dataset.sound;
      savePrefs();
      renderPrefsUI();
      syncAlarms();
    });

    el.alarmPrayers.addEventListener("click", (e) => {
      const btn = e.target.closest(".alarm-chip");
      if (!btn || btn.disabled) return;
      haptic("confirm");
      const name = btn.dataset.prayer;
      prefs.alarms[name] = !prefs.alarms[name];
      savePrefs();
      renderPrefsUI();
      syncAlarms();
    });

    // Forward scroll velocity to Kotlin AGSL RenderEffect
    window.addEventListener(
      "scroll",
      () => {
        const y = window.scrollY;
        const delta = y - lastScrollY;
        lastScrollY = y;
        if (Bridge && typeof Bridge.onScrollDelta === "function" && Math.abs(delta) > 0.5) {
          Bridge.onScrollDelta(delta);
        }
      },
      { passive: true }
    );
  }

  function init() {
    renderPrefsUI();
    bindEvents();
    ensure60DayCache(false);

    if (prefs.autoLocation && Bridge && typeof Bridge.requestLocation === "function") {
      Bridge.requestLocation();
    }

    setInterval(renderTick, 1000);
    renderTick();
  }

  init();
})();
