(function (root) {
  "use strict";

  const METHODS = [
    { id: 1, name: "Karachi", label: "University of Islamic Sciences, Karachi" },
    { id: 3, name: "MWL", label: "Muslim World League" },
    { id: 2, name: "ISNA", label: "Islamic Society of North America" },
    { id: 4, name: "Umm al-Qura", label: "Umm al-Qura University, Makkah" }
  ];

  const SCHOOLS = [
    { id: 0, name: "Shafi'i" },
    { id: 1, name: "Hanafi" }
  ];

  const PRAYER_ORDER = ["Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"];

  function parseAladhanTime(timeStr, baseDate) {
    // Aladhan returns e.g. "05:14 (PKT)" or "05:14"
    const clean = String(timeStr || "").split(" ")[0].trim();
    const parts = clean.split(":");
    if (parts.length < 2) return null;
    const h = parseInt(parts[0], 10);
    const m = parseInt(parts[1], 10);
    if (Number.isNaN(h) || Number.isNaN(m)) return null;
    const d = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate(), h, m, 0, 0);
    return d.getTime();
  }

  function formatTime(ms, use24h) {
    if (ms == null || Number.isNaN(ms)) return "--:--";
    const d = new Date(ms);
    let h = d.getHours();
    const m = String(d.getMinutes()).padStart(2, "0");
    if (use24h) {
      return `${String(h).padStart(2, "0")}:${m}`;
    }
    const suffix = h >= 12 ? "PM" : "AM";
    h = h % 12 || 12;
    return `${h}:${m} ${suffix}`;
  }

  function formatDuration(ms) {
    if (ms <= 0) return "0m";
    const totalSec = Math.floor(ms / 1000);
    const h = Math.floor(totalSec / 3600);
    const m = Math.floor((totalSec % 3600) / 60);
    const s = totalSec % 60;
    if (h > 0) return `${h}h ${m}m`;
    if (m > 0) return `${m}m ${String(s).padStart(2, "0")}s`;
    return `${s}s`;
  }

  function dateKey(date) {
    const y = date.getFullYear();
    const m = String(date.getMonth() + 1).padStart(2, "0");
    const d = String(date.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
  }

  // Mathematical Last Third of the Night (Tahajjud) from Maghrib to next Fajr
  function computeLastThirdMs(maghribMs, nextFajrMs) {
    if (maghribMs == null || nextFajrMs == null) return null;
    let endMs = nextFajrMs;
    if (endMs <= maghribMs) {
      endMs += 24 * 3600 * 1000;
    }
    const nightDuration = endMs - maghribMs;
    return Math.round(maghribMs + (nightDuration * 2) / 3);
  }

  function buildDayTimestamps(dayTimings, baseDate, tomorrowTimings) {
    const t = {};
    for (const key of ["Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"]) {
      t[key] = parseAladhanTime(dayTimings[key], baseDate);
    }
    const nextDate = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate() + 1);
    const nextFajr = tomorrowTimings
      ? parseAladhanTime(tomorrowTimings.Fajr, nextDate)
      : (t.Fajr != null ? t.Fajr + 24 * 3600 * 1000 : null);

    t.NextFajr = nextFajr;
    t.LastThird = computeLastThirdMs(t.Maghrib, nextFajr);
    return t;
  }

  /**
   * Computes the complete UI state for `nowMs`:
   * - hero: { name, timeMs, label }
   * - secondHero: { name, timeMs, label }
   * - secondHeroAbove: boolean (true when current is Dhuhr and Asr <= 1h away)
   * - currentPrayer: string | null
   * - currentEndName: string
   * - currentEndMs: number | null
   * - nextPrayerName: string
   * - nextPrayerMs: number | null
   * - collapsedItems: array of { key, name, timeMs, note }
   */
  function resolvePrayerViewState(nowMs, todayTimings, tomorrowTimings, nowDate) {
    const base = nowDate || new Date(nowMs);
    const ts = buildDayTimestamps(todayTimings, base, tomorrowTimings);
    const nextDate = new Date(base.getFullYear(), base.getMonth(), base.getDate() + 1);
    const tomTs = tomorrowTimings ? buildDayTimestamps(tomorrowTimings, nextDate, null) : null;

    let currentPrayer = null;
    let currentStartMs = null;
    let currentEndName = "";
    let currentEndMs = null;
    let nextPrayerName = "Fajr";
    let nextPrayerMs = ts.NextFajr;

    if (nowMs < ts.Fajr) {
      // Pre-Fajr (still in previous night's Isha window)
      currentPrayer = "Isha";
      currentStartMs = ts.Isha != null ? ts.Isha - 24 * 3600 * 1000 : null;
      currentEndName = "Fajr";
      currentEndMs = ts.Fajr;
      nextPrayerName = "Fajr";
      nextPrayerMs = ts.Fajr;
    } else if (nowMs < ts.Sunrise) {
      currentPrayer = "Fajr";
      currentStartMs = ts.Fajr;
      currentEndName = "Sunrise";
      currentEndMs = ts.Sunrise;
      nextPrayerName = "Dhuhr";
      nextPrayerMs = ts.Dhuhr;
    } else if (nowMs < ts.Dhuhr) {
      // Between Sunrise and Dhuhr (no active fard prayer)
      currentPrayer = null;
      currentStartMs = ts.Sunrise;
      currentEndName = "Dhuhr";
      currentEndMs = ts.Dhuhr;
      nextPrayerName = "Dhuhr";
      nextPrayerMs = ts.Dhuhr;
    } else if (nowMs < ts.Asr) {
      currentPrayer = "Dhuhr";
      currentStartMs = ts.Dhuhr;
      currentEndName = "Asr";
      currentEndMs = ts.Asr;
      nextPrayerName = "Asr";
      nextPrayerMs = ts.Asr;
    } else if (nowMs < ts.Maghrib) {
      currentPrayer = "Asr";
      currentStartMs = ts.Asr;
      currentEndName = "Maghrib";
      currentEndMs = ts.Maghrib;
      nextPrayerName = "Maghrib";
      nextPrayerMs = ts.Maghrib;
    } else if (nowMs < ts.Isha) {
      currentPrayer = "Maghrib";
      currentStartMs = ts.Maghrib;
      currentEndName = "Isha";
      currentEndMs = ts.Isha;
      nextPrayerName = "Isha";
      nextPrayerMs = ts.Isha;
    } else {
      currentPrayer = "Isha";
      currentStartMs = ts.Isha;
      currentEndName = "Fajr";
      currentEndMs = ts.NextFajr;
      nextPrayerName = "Fajr";
      nextPrayerMs = ts.NextFajr;
    }

    let hero;
    let secondHero;
    let secondHeroAbove = false;

    const oneHourMs = 60 * 60 * 1000;
    const asrRemaining = ts.Asr - nowMs;

    if (currentPrayer === "Dhuhr" && asrRemaining > 0 && asrRemaining <= oneHourMs) {
      // Special rule: Dhuhr active & Asr <= 1h away -> Asr is Hero, Dhuhr is Second Hero ABOVE Asr
      hero = { name: "Asr", timeMs: ts.Asr, role: "Upcoming" };
      secondHero = { name: "Dhuhr", timeMs: ts.Dhuhr, role: "Current" };
      secondHeroAbove = true;
    } else if (currentPrayer != null) {
      hero = { name: currentPrayer, timeMs: currentStartMs, role: "Current" };
      const secMs = nextPrayerName === "Fajr" && nowMs >= ts.Isha && tomTs ? tomTs.Fajr : nextPrayerMs;
      secondHero = { name: nextPrayerName, timeMs: secMs, role: "Next" };
    } else {
      // Post-Sunrise gap before Dhuhr
      hero = { name: "Dhuhr", timeMs: ts.Dhuhr, role: "Next" };
      secondHero = { name: "Asr", timeMs: ts.Asr, role: "Later" };
    }

    const heroNames = new Set([hero.name, secondHero.name]);
    const allRows = [
      { key: "Fajr", name: "Fajr", timeMs: ts.Fajr, note: "Dawn" },
      { key: "Sunrise", name: "Sunrise", timeMs: ts.Sunrise, note: "Fajr ends · Ishraq" },
      { key: "Dhuhr", name: "Dhuhr", timeMs: ts.Dhuhr, note: "Midday" },
      { key: "Asr", name: "Asr", timeMs: ts.Asr, note: "Afternoon" },
      { key: "Maghrib", name: "Maghrib", timeMs: ts.Maghrib, note: "Sunset" },
      { key: "Isha", name: "Isha", timeMs: ts.Isha, note: "Night" },
      { key: "LastThird", name: "Last Third", timeMs: ts.LastThird, note: "Tahajjud" }
    ];

    // Collapsed drawer shows all other times (always keeping Sunrise & Last Third visible inside)
    const collapsedItems = allRows.filter((row) => !heroNames.has(row.key));

    return {
      hero,
      secondHero,
      secondHeroAbove,
      currentPrayer,
      currentEndName,
      currentEndMs,
      nextPrayerName,
      nextPrayerMs,
      timestamps: ts,
      collapsedItems
    };
  }

  function compactAladhanMonth(apiData) {
    const out = {};
    if (!Array.isArray(apiData)) return out;
    for (const day of apiData) {
      const g = day && day.date && day.date.gregorian;
      const timings = day && day.timings;
      if (!g || !g.date || !timings) continue;
      // g.date is "DD-MM-YYYY"
      const parts = g.date.split("-");
      if (parts.length !== 3) continue;
      const iso = `${parts[2]}-${parts[1]}-${parts[0]}`;
      out[iso] = {
        Fajr: String(timings.Fajr || "").split(" ")[0],
        Sunrise: String(timings.Sunrise || "").split(" ")[0],
        Dhuhr: String(timings.Dhuhr || "").split(" ")[0],
        Asr: String(timings.Asr || "").split(" ")[0],
        Maghrib: String(timings.Maghrib || "").split(" ")[0],
        Isha: String(timings.Isha || "").split(" ")[0]
      };
    }
    return out;
  }

  function pruneOldDays(daysMap, todayDate) {
    const yesterday = new Date(todayDate.getFullYear(), todayDate.getMonth(), todayDate.getDate() - 1);
    const minKey = dateKey(yesterday);
    const pruned = {};
    for (const k of Object.keys(daysMap || {})) {
      if (k >= minKey) pruned[k] = daysMap[k];
    }
    return pruned;
  }

  const KAABA_LAT = 21.4225;
  const KAABA_LON = 39.8262;

  function toRad(deg) {
    return (deg * Math.PI) / 180;
  }

  function toDeg(rad) {
    return (rad * 180) / Math.PI;
  }

  function computeQiblaBearing(lat, lon) {
    const phi1 = toRad(lat);
    const phi2 = toRad(KAABA_LAT);
    const dLam = toRad(KAABA_LON - lon);
    const y = Math.sin(dLam);
    const x = Math.cos(phi1) * Math.tan(phi2) - Math.sin(phi1) * Math.cos(dLam);
    const brng = (toDeg(Math.atan2(y, x)) + 360) % 360;
    return brng;
  }

  function computeKaabaDistanceKm(lat, lon) {
    const R = 6371;
    const dLat = toRad(KAABA_LAT - lat);
    const dLon = toRad(KAABA_LON - lon);
    const a =
      Math.sin(dLat / 2) * Math.sin(dLat / 2) +
      Math.cos(toRad(lat)) * Math.cos(toRad(KAABA_LAT)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
    return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  }

  function compareVersions(a, b) {
    const pa = String(a || "").replace(/^v/i, "").split(".").map((n) => parseInt(n, 10) || 0);
    const pb = String(b || "").replace(/^v/i, "").split(".").map((n) => parseInt(n, 10) || 0);
    const len = Math.max(pa.length, pb.length);
    for (let i = 0; i < len; i++) {
      const va = pa[i] || 0;
      const vb = pb[i] || 0;
      if (va > vb) return 1;
      if (va < vb) return -1;
    }
    return 0;
  }

  const api = {
    METHODS,
    SCHOOLS,
    PRAYER_ORDER,
    parseAladhanTime,
    formatTime,
    formatDuration,
    dateKey,
    computeLastThirdMs,
    buildDayTimestamps,
    resolvePrayerViewState,
    compactAladhanMonth,
    pruneOldDays,
    computeQiblaBearing,
    computeKaabaDistanceKm,
    compareVersions
  };

  if (typeof module !== "undefined" && module.exports) {
    module.exports = api;
  } else {
    root.NoorCore = api;
  }
})(typeof window !== "undefined" ? window : globalThis);
