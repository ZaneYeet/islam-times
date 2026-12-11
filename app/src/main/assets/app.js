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
    method: 4,
    school: 0,
    sound: "off", // "off" | "full" | "10sec" | "takbir" | "tts"
    alarms: {
      Fajr: false,
      Dhuhr: false,
      Asr: false,
      Maghrib: false,
      Isha: false
    },
    customTimes: {
      Fajr: "",
      Dhuhr: "",
      Asr: "",
      Maghrib: "",
      Isha: ""
    },
    use24h: false
  };

  let prefs = loadPrefs();
  let cache = loadCache();
  let lastScrollY = 0;
  let searchTimer = null;

  const el = {
    todayView: document.getElementById("todayView"),
    alarmsView: document.getElementById("alarmsView"),
    cityTrigger: document.getElementById("cityTrigger"),
    cityLabel: document.getElementById("cityLabel"),
    statusBadge: document.getElementById("statusBadge"),
    openAlarmsBtn: document.getElementById("openAlarmsBtn"),
    alarmActiveDot: document.getElementById("alarmActiveDot"),
    backTodayBtn: document.getElementById("backTodayBtn"),
    heroStack: document.getElementById("heroStack"),
    heroCard: document.getElementById("heroCard"),
    heroRole: document.getElementById("heroRole"),
    heroName: document.getElementById("heroName"),
    heroTime: document.getElementById("heroTime"),
    heroProgressFill: document.getElementById("heroProgressFill"),
    secondHeroCard: document.getElementById("secondHeroCard"),
    secondHeroRole: document.getElementById("secondHeroRole"),
    secondHeroName: document.getElementById("secondHeroName"),
    secondHeroTime: document.getElementById("secondHeroTime"),
    drawerToggle: document.getElementById("drawerToggle"),
    drawerList: document.getElementById("drawerList"),
    drawerInner: document.getElementById("drawerInner"),
    pillDock: document.getElementById("pillDock"),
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
    soundHint: document.getElementById("soundHint"),
    alarmList: document.getElementById("alarmList"),
    alarmPermBanner: document.getElementById("alarmPermBanner"),
    grantAlarmPermBtn: document.getElementById("grantAlarmPermBtn"),
    testAzanBtn: document.getElementById("testAzanBtn"),
    testAzanStatus: document.getElementById("testAzanStatus")
  };

  function loadPrefs() {
    try {
      const raw = localStorage.getItem(PREFS_KEY);
      if (!raw) return structuredClone(DEFAULT_PREFS);
      const parsed = JSON.parse(raw);
      return {
        ...DEFAULT_PREFS,
        ...parsed,
        alarms: { ...DEFAULT_PREFS.alarms, ...(parsed.alarms || {}) },
        customTimes: { ...DEFAULT_PREFS.customTimes, ...(parsed.customTimes || {}) }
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

  function switchPage(page) {
    haptic("click");
    const showAlarms = page === "alarms";
    el.todayView.hidden = showAlarms;
    el.alarmsView.hidden = !showAlarms;
    el.pillDock.classList.toggle("hidden-dock", showAlarms);
    window.scrollTo({ top: 0, behavior: "instant" });
    if (showAlarms) renderAlarmsPage();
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

  window.__onAlarmPermissionsChanged = function () {
    refreshAlarmPermissionUI();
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
      renderAlarmsPage();
      syncAlarms();
      return;
    }

    el.statusBadge.textContent = "Syncing...";
    const mergedDays = sameKey ? Core.pruneOldDays(cache.days, now) : {};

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
      renderAlarmsPage();
      syncAlarms();
    } catch (_) {
      const fallbackCount = countCachedAhead(cache.days || {}, now);
      el.statusBadge.textContent = fallbackCount > 0 ? `Offline · ${fallbackCount}d` : "Offline";
      renderTick();
      renderAlarmsPage();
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
      el.pillPrimary.textContent = "Connect to cache";
      el.pillCountdown.textContent = "--";
      return;
    }

    const state = Core.resolvePrayerViewState(nowMs, todayTimings, tomorrowTimings, now);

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

    if (el.heroProgressFill && state.currentPrayer && state.hero.timeMs != null && state.currentEndMs != null) {
      const span = Math.max(1, state.currentEndMs - state.hero.timeMs);
      const pct = Math.max(0, Math.min(100, ((nowMs - state.hero.timeMs) / span) * 100));
      el.heroProgressFill.style.width = `${pct.toFixed(1)}%`;
    } else if (el.heroProgressFill) {
      el.heroProgressFill.style.width = "0%";
    }

    el.secondHeroRole.textContent = state.secondHero.role;
    el.secondHeroName.textContent = state.secondHero.name;
    el.secondHeroTime.textContent = Core.formatTime(state.secondHero.timeMs, prefs.use24h);

    el.drawerInner.replaceChildren(
      ...state.collapsedItems.map((item) => {
        const isSpecial = item.key === "Sunrise" || item.key === "LastThird";
        const row = document.createElement("div");
        row.className = `prayer-row ${isSpecial ? "special" : ""}`;

        const left = document.createElement("div");
        left.className = "prayer-row-left";
        const n = document.createElement("span");
        n.className = "prayer-row-name";
        n.textContent = item.name;
        const note = document.createElement("span");
        note.className = "prayer-row-note";
        note.textContent = item.note;
        left.append(n, note);

        const t = document.createElement("span");
        t.className = "prayer-row-time";
        t.textContent = Core.formatTime(item.timeMs, prefs.use24h);

        row.append(left, t);
        return row;
      })
    );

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

  function resolveAlarmTriggerMs(name, now, todayTimings, tomTimings) {
    const nowMs = now.getTime();
    const tomDate = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
    const custom = (prefs.customTimes && prefs.customTimes[name]) || "";
    if (custom) {
      let t = Core.parseAladhanTime(custom, now);
      if (t != null && t <= nowMs) {
        t = Core.parseAladhanTime(custom, tomDate);
      }
      return t;
    }
    if (!todayTimings) return null;
    let triggerAt = Core.parseAladhanTime(todayTimings[name], now);
    if (triggerAt != null && triggerAt <= nowMs && tomTimings) {
      triggerAt = Core.parseAladhanTime(tomTimings[name], tomDate);
    }
    return triggerAt;
  }

  function syncAlarms() {
    const anyOn = prefs.sound !== "off" && Core.PRAYER_ORDER.some((n) => Boolean(prefs.alarms[n]));
    if (el.alarmActiveDot) el.alarmActiveDot.hidden = !anyOn;

    if (!Bridge || typeof Bridge.scheduleAlarms !== "function") return;
    const now = new Date();
    const todayKey = Core.dateKey(now);
    const tomDate = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
    const tomKey = Core.dateKey(tomDate);
    const todayTimings = cache.days && cache.days[todayKey];
    const tomTimings = cache.days && cache.days[tomKey];

    const payload = Core.PRAYER_ORDER.map((name) => {
      const triggerAt = resolveAlarmTriggerMs(name, now, todayTimings, tomTimings);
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

  function refreshAlarmPermissionUI() {
    if (!el.alarmPermBanner) return;
    const hasPerm = !Bridge || typeof Bridge.hasAlarmPermissions !== "function" || Bridge.hasAlarmPermissions();
    el.alarmPermBanner.hidden = hasPerm;
  }

  function renderAlarmsPage() {
    if (!el.alarmList) return;
    const now = new Date();
    const todayTimings = cache.days && cache.days[Core.dateKey(now)];

    el.soundSeg.querySelectorAll(".seg-btn").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.sound === prefs.sound);
    });

    const hints = {
      off: "Alarms are off. Select a sound mode to enable prayer alarms.",
      full: "Plays the full recited Adhan.",
      "10sec": "Plays the opening 10 seconds of the Adhan.",
      takbir: "Plays the opening Allahu Akbar twice.",
      tts: "Speaks e.g. 'Asr time. Asr time.' using your phone's voice."
    };
    if (el.soundHint) el.soundHint.textContent = hints[prefs.sound] || "";

    refreshAlarmPermissionUI();

    el.alarmList.replaceChildren(
      ...Core.PRAYER_ORDER.map((name) => {
        const enabled = Boolean(prefs.alarms[name]);
        const customVal = (prefs.customTimes && prefs.customTimes[name]) || "";
        const isCustom = customVal.length > 0;
        const autoMs = todayTimings ? Core.parseAladhanTime(todayTimings[name], now) : null;
        const autoLabel = Core.formatTime(autoMs, prefs.use24h);

        const card = document.createElement("div");
        card.className = `alarm-item ${enabled && prefs.sound !== "off" ? "enabled" : ""}`;

        const top = document.createElement("div");
        top.className = "alarm-item-top";

        const info = document.createElement("div");
        const title = document.createElement("div");
        title.className = "alarm-item-title";
        title.textContent = name;
        const sub = document.createElement("div");
        sub.className = "alarm-item-sub";
        sub.textContent = isCustom ? `Custom · ${customVal} (Prayer ${autoLabel})` : `Prayer time · ${autoLabel}`;
        info.append(title, sub);

        const sw = document.createElement("button");
        sw.type = "button";
        sw.className = `alarm-switch ${enabled ? "on" : ""}`;
        sw.setAttribute("aria-label", `Toggle ${name} alarm`);
        sw.addEventListener("click", () => {
          haptic("confirm");
          prefs.alarms[name] = !prefs.alarms[name];
          if (prefs.alarms[name] && prefs.sound === "off") {
            prefs.sound = "10sec";
          }
          savePrefs();
          if (prefs.alarms[name] && Bridge && typeof Bridge.hasAlarmPermissions === "function" && !Bridge.hasAlarmPermissions()) {
            Bridge.requestAlarmPermissions();
          }
          renderAlarmsPage();
          syncAlarms();
        });

        top.append(info, sw);

        const controls = document.createElement("div");
        controls.className = "alarm-item-controls";

        const chips = document.createElement("div");
        chips.className = "mode-chips";

        const autoBtn = document.createElement("button");
        autoBtn.type = "button";
        autoBtn.className = `mini-chip ${!isCustom ? "active" : ""}`;
        autoBtn.textContent = "Auto";
        autoBtn.addEventListener("click", () => {
          haptic("tick");
          prefs.customTimes[name] = "";
          savePrefs();
          renderAlarmsPage();
          syncAlarms();
        });

        const customBtn = document.createElement("button");
        customBtn.type = "button";
        customBtn.className = `mini-chip ${isCustom ? "active" : ""}`;
        customBtn.textContent = "Custom";
        customBtn.addEventListener("click", () => {
          haptic("tick");
          if (!prefs.customTimes[name]) {
            const fallback = todayTimings && todayTimings[name] ? String(todayTimings[name]).slice(0, 5) : "05:30";
            prefs.customTimes[name] = fallback;
            savePrefs();
            renderAlarmsPage();
            syncAlarms();
          }
        });

        chips.append(autoBtn, customBtn);
        controls.append(chips);

        if (isCustom) {
          const input = document.createElement("input");
          input.type = "time";
          input.className = "time-input";
          input.value = customVal;
          input.addEventListener("change", () => {
            prefs.customTimes[name] = input.value || "";
            savePrefs();
            renderAlarmsPage();
            syncAlarms();
          });
          controls.append(input);
        }

        card.append(top, controls);
        return card;
      })
    );
  }

  function renderPrefsUI() {
    el.cityLabel.textContent = prefs.city || "Select city";

    el.schoolSeg.querySelectorAll(".seg-btn").forEach((btn) => {
      btn.classList.toggle("active", Number(btn.dataset.school) === prefs.school);
    });

    el.methodGrid.querySelectorAll(".method-btn").forEach((btn) => {
      btn.classList.toggle("active", Number(btn.dataset.method) === prefs.method);
    });

    const anyOn = prefs.sound !== "off" && Core.PRAYER_ORDER.some((n) => Boolean(prefs.alarms[n]));
    if (el.alarmActiveDot) el.alarmActiveDot.hidden = !anyOn;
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
      if (el.pillDock) el.pillDock.classList.toggle("expanded", expanded);
      el.bottomPill.setAttribute("aria-expanded", String(expanded));
    });

    el.drawerToggle.addEventListener("click", () => {
      haptic("tick");
      const isOpen = el.drawerList.classList.toggle("open");
      el.drawerToggle.setAttribute("aria-expanded", String(isOpen));
    });

    el.cityTrigger.addEventListener("click", openSheet);
    el.openAlarmsBtn.addEventListener("click", () => switchPage("alarms"));
    el.backTodayBtn.addEventListener("click", () => switchPage("today"));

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
      renderAlarmsPage();
      if (prefs.sound !== "off" && Bridge && typeof Bridge.hasAlarmPermissions === "function" && !Bridge.hasAlarmPermissions()) {
        Bridge.requestAlarmPermissions();
      }
      syncAlarms();
    });

    if (el.grantAlarmPermBtn) {
      el.grantAlarmPermBtn.addEventListener("click", () => {
        haptic("click");
        if (Bridge && typeof Bridge.requestAlarmPermissions === "function") {
          Bridge.requestAlarmPermissions();
        }
      });
    }

    if (el.testAzanBtn) {
      el.testAzanBtn.addEventListener("click", () => {
        haptic("confirm");
        if (!Bridge) return;
        if (typeof Bridge.hasAlarmPermissions === "function" && !Bridge.hasAlarmPermissions()) {
          Bridge.requestAlarmPermissions();
          el.testAzanStatus.hidden = false;
          el.testAzanStatus.textContent = "Grant permission, then tap Test 1m again.";
          return;
        }
        if (typeof Bridge.scheduleTestAzan === "function") {
          const triggerAt = Bridge.scheduleTestAzan(prefs.sound, "Asr");
          el.testAzanStatus.hidden = false;
          el.testAzanStatus.textContent = `Test alarm set for ${Core.formatTime(triggerAt, prefs.use24h)} (in 1 min)`;
        }
      });
    }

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
