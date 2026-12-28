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
  let mosqueLoc = null;
  let qiblaBearingDeg = 0;
  let currentHeadingDeg = null;
  let wasQiblaAligned = false;

  const MOSQUES_CACHE_KEY = "noor_mosques_cache_v1";
  const MOSQUES_PAGE_SIZE = 10;
  let allMosquesData = [];
  let renderedMosquesCount = 0;
  let mosqueLazyObserver = null;

  const el = {
    todayView: document.getElementById("todayView"),
    alarmsView: document.getElementById("alarmsView"),
    mosquesView: document.getElementById("mosquesView"),
    qiblaView: document.getElementById("qiblaView"),
    fabMenuScrim: document.getElementById("fabMenuScrim"),
    fabMenuRoot: document.getElementById("fabMenuRoot"),
    fabMenuItems: document.getElementById("fabMenuItems"),
    fabMenuToggle: document.getElementById("fabMenuToggle"),
    fabMosquesBtn: document.getElementById("fabMosquesBtn"),
    fabQiblaBtn: document.getElementById("fabQiblaBtn"),
    backFromMosquesBtn: document.getElementById("backFromMosquesBtn"),
    backFromQiblaBtn: document.getElementById("backFromQiblaBtn"),
    qiblaCityBadge: document.getElementById("qiblaCityBadge"),
    qiblaStatusPill: document.getElementById("qiblaStatusPill"),
    qiblaDial: document.getElementById("qiblaDial"),
    qiblaNeedle: document.getElementById("qiblaNeedle"),
    qiblaRing: document.getElementById("qiblaRing"),
    qiblaBearingValue: document.getElementById("qiblaBearingValue"),
    qiblaDistanceValue: document.getElementById("qiblaDistanceValue"),
    qiblaHint: document.getElementById("qiblaHint"),
    refreshMosquesBtn: document.getElementById("refreshMosquesBtn"),
    mosquesStatus: document.getElementById("mosquesStatus"),
    mosquesStatusText: document.getElementById("mosquesStatusText"),
    mosquesList: document.getElementById("mosquesList"),
    precisePromptBanner: document.getElementById("precisePromptBanner"),
    precisePromptText: document.getElementById("precisePromptText"),
    enablePreciseBtn: document.getElementById("enablePreciseBtn"),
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
    updateBanner: document.getElementById("updateBanner"),
    updateBannerText: document.getElementById("updateBannerText"),
    updateInstallBtn: document.getElementById("updateInstallBtn"),
    updateRowStatus: document.getElementById("updateRowStatus"),
    checkUpdateBtn: document.getElementById("checkUpdateBtn"),
    soundSeg: document.getElementById("soundSeg"),
    soundHint: document.getElementById("soundHint"),
    alarmList: document.getElementById("alarmList"),
    alarmPermBanner: document.getElementById("alarmPermBanner"),
    grantAlarmPermBtn: document.getElementById("grantAlarmPermBtn"),
    testAzanBtn: document.getElementById("testAzanBtn"),
    testAzanStatus: document.getElementById("testAzanStatus")
  };

  function cloneDefaultPrefs() {
    return JSON.parse(JSON.stringify(DEFAULT_PREFS));
  }

  function setChildren(parent, nodes) {
    if (!parent) return;
    parent.textContent = "";
    if (!nodes) return;
    for (let i = 0; i < nodes.length; i++) {
      parent.appendChild(nodes[i]);
    }
  }

  function firstSuccess(promises) {
    return new Promise((resolve, reject) => {
      let remaining = promises.length;
      if (remaining === 0) {
        reject(new Error("empty"));
        return;
      }
      for (let i = 0; i < promises.length; i++) {
        Promise.resolve(promises[i]).then(resolve, () => {
          remaining--;
          if (remaining === 0) reject(new Error("all failed"));
        });
      }
    });
  }

  function loadPrefs() {
    try {
      const raw = localStorage.getItem(PREFS_KEY);
      if (!raw) return cloneDefaultPrefs();
      const parsed = JSON.parse(raw);
      return {
        ...DEFAULT_PREFS,
        ...parsed,
        alarms: { ...DEFAULT_PREFS.alarms, ...(parsed.alarms || {}) },
        customTimes: { ...DEFAULT_PREFS.customTimes, ...(parsed.customTimes || {}) }
      };
    } catch (_) {
      return cloneDefaultPrefs();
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

  function setFabMenuOpen(open) {
    if (!el.fabMenuRoot) return;
    el.fabMenuRoot.classList.toggle("open", open);
    if (el.fabMenuToggle) el.fabMenuToggle.setAttribute("aria-expanded", String(open));
    if (el.fabMenuItems) el.fabMenuItems.setAttribute("aria-hidden", String(!open));
    if (el.fabMenuScrim) {
      el.fabMenuScrim.hidden = !open;
      el.fabMenuScrim.classList.toggle("open", open);
    }
  }

  function compassDirLabel(deg) {
    const dirs = ["N", "NE", "E", "SE", "S", "SW", "W", "NW"];
    return dirs[Math.round(((deg % 360) + 360) % 360 / 45) % 8];
  }

  function shortestAngleDelta(fromDeg, toDeg) {
    return ((toDeg - fromDeg + 540) % 360) - 180;
  }

  function openQiblaPage() {
    qiblaBearingDeg = Core.computeQiblaBearing(prefs.lat, prefs.lon);
    const distKm = Math.round(Core.computeKaabaDistanceKm(prefs.lat, prefs.lon));
    if (el.qiblaCityBadge) el.qiblaCityBadge.textContent = prefs.city || "Current";
    if (el.qiblaBearingValue) {
      el.qiblaBearingValue.textContent = `${Math.round(qiblaBearingDeg)}° ${compassDirLabel(qiblaBearingDeg)}`;
    }
    if (el.qiblaDistanceValue) {
      el.qiblaDistanceValue.textContent = `${distKm.toLocaleString()} km to Makkah`;
    }
    if (el.qiblaNeedle) {
      el.qiblaNeedle.style.transform = `rotate(${qiblaBearingDeg}deg)`;
    }
    wasQiblaAligned = false;

    const sensorOk = Bridge && typeof Bridge.startCompass === "function" ? Bridge.startCompass() : false;
    if (!sensorOk) {
      if (el.qiblaStatusPill) {
        el.qiblaStatusPill.textContent = "No compass sensor";
        el.qiblaStatusPill.classList.remove("aligned");
      }
      if (el.qiblaHint) {
        el.qiblaHint.textContent = "Face the bearing shown above relative to true north.";
      }
    } else if (el.qiblaStatusPill) {
      el.qiblaStatusPill.textContent = "Rotate to align";
      el.qiblaStatusPill.classList.remove("aligned");
    }
  }

  window.__onCompassHeading = function (headingDeg) {
    if (typeof headingDeg !== "number" || Number.isNaN(headingDeg)) return;
    if (currentHeadingDeg == null) {
      currentHeadingDeg = headingDeg;
    } else {
      currentHeadingDeg = currentHeadingDeg + shortestAngleDelta(currentHeadingDeg, headingDeg) * 0.25;
    }

    if (el.qiblaDial) {
      el.qiblaDial.style.transform = `rotate(${-currentHeadingDeg}deg)`;
    }

    const diff = shortestAngleDelta(currentHeadingDeg, qiblaBearingDeg);
    const absDiff = Math.abs(diff);
    const aligned = absDiff <= 5;

    if (aligned && !wasQiblaAligned) {
      haptic("confirm");
    }
    wasQiblaAligned = aligned;

    if (el.qiblaStatusPill) {
      el.qiblaStatusPill.classList.toggle("aligned", aligned);
      el.qiblaStatusPill.textContent = aligned
        ? "Aligned with Qibla"
        : `Turn ${Math.round(absDiff)}° ${diff > 0 ? "right" : "left"}`;
    }
    if (el.qiblaRing) {
      el.qiblaRing.classList.toggle("aligned", aligned);
    }
  };

  function switchPage(page) {
    haptic("click");
    setFabMenuOpen(false);
    const showAlarms = page === "alarms";
    const showMosques = page === "mosques";
    const showQibla = page === "qibla";
    const showToday = !showAlarms && !showMosques && !showQibla;

    el.todayView.hidden = !showToday;
    el.alarmsView.hidden = !showAlarms;
    if (el.mosquesView) el.mosquesView.hidden = !showMosques;
    if (el.qiblaView) el.qiblaView.hidden = !showQibla;
    if (el.fabMenuRoot) el.fabMenuRoot.hidden = !showToday;
    el.pillDock.classList.toggle("hidden-dock", !showToday);

    window.scrollTo({ top: 0, behavior: "instant" });
    if (showAlarms) renderAlarmsPage();
    if (showMosques) {
      openMosquesPage();
    } else if (Bridge && typeof Bridge.stopPreciseLocation === "function") {
      Bridge.stopPreciseLocation();
    }
    if (showQibla) {
      openQiblaPage();
    } else if (Bridge && typeof Bridge.stopCompass === "function") {
      Bridge.stopCompass();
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

  window.__onAlarmPermissionsChanged = function () {
    refreshAlarmPermissionUI();
  };

  function haversineMeters(lat1, lon1, lat2, lon2) {
    const R = 6371000;
    const dLat = ((lat2 - lat1) * Math.PI) / 180;
    const dLon = ((lon2 - lon1) * Math.PI) / 180;
    const a =
      Math.sin(dLat / 2) * Math.sin(dLat / 2) +
      Math.cos((lat1 * Math.PI) / 180) *
        Math.cos((lat2 * Math.PI) / 180) *
        Math.sin(dLon / 2) *
        Math.sin(dLon / 2);
    return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  }

  function fetchWithTimeout(url, timeoutMs) {
    if (typeof AbortController !== "function") {
      return fetch(url);
    }
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs || 5000);
    return fetch(url, { signal: controller.signal }).finally(() => clearTimeout(timer));
  }

  function loadMosquesCache(lat, lon) {
    try {
      const raw = localStorage.getItem(MOSQUES_CACHE_KEY);
      if (!raw) return null;
      const parsed = JSON.parse(raw);
      const key = `${lat.toFixed(2)},${lon.toFixed(2)}`;
      if (parsed && parsed.key === key && Array.isArray(parsed.list)) return parsed.list;
    } catch (_) {}
    return null;
  }

  function saveMosquesCache(lat, lon, list) {
    try {
      localStorage.setItem(
        MOSQUES_CACHE_KEY,
        JSON.stringify({ key: `${lat.toFixed(2)},${lon.toFixed(2)}`, at: Date.now(), list: list.slice(0, 50) })
      );
    } catch (_) {}
  }

  window.__onMapPreciseLocation = function (loc) {
    if (!loc || typeof loc.lat !== "number" || typeof loc.lon !== "number") return;
    mosqueLoc = { lat: loc.lat, lon: loc.lon };
    if (el.precisePromptBanner) el.precisePromptBanner.hidden = true;
    fetchNearbyMosques(loc.lat, loc.lon);
  };

  window.__onMapPreciseError = function (msg) {
    if (el.precisePromptText && msg) {
      el.precisePromptText.textContent = msg;
    }
  };

  function openMosquesPage() {
    const startLat = (mosqueLoc && mosqueLoc.lat) || prefs.lat;
    const startLon = (mosqueLoc && mosqueLoc.lon) || prefs.lon;

    const hasFine = Bridge && typeof Bridge.hasPreciseLocation === "function" && Bridge.hasPreciseLocation();
    if (el.precisePromptBanner) {
      el.precisePromptBanner.hidden = Boolean(hasFine);
    }

    const cached = loadMosquesCache(startLat, startLon);
    if (cached && cached.length > 0) {
      renderMosquesList(cached);
    } else {
      renderMosqueGhosts(5);
    }

    if (hasFine && Bridge && typeof Bridge.requestPreciseLocation === "function") {
      setMosquesStatus("Locking precise GPS...");
      Bridge.requestPreciseLocation();
    } else {
      fetchNearbyMosques(startLat, startLon);
    }
  }

  function renderMosqueGhosts(count) {
    if (!el.mosquesList) return;
    disconnectMosqueObserver();
    const cards = [];
    for (let i = 0; i < (count || 5); i++) {
      const card = document.createElement("div");
      card.className = "ghost-card";
      card.setAttribute("aria-hidden", "true");

      const info = document.createElement("div");
      info.className = "ghost-info";

      const title = document.createElement("div");
      title.className = "ghost-block ghost-title";
      const meta = document.createElement("div");
      meta.className = "ghost-block ghost-meta";
      const sub = document.createElement("div");
      sub.className = "ghost-block ghost-sub";
      info.append(title, meta, sub);

      const pill = document.createElement("div");
      pill.className = "ghost-block ghost-pill";

      card.append(info, pill);
      cards.push(card);
    }
    setChildren(el.mosquesList, cards);
  }

  function setMosquesStatus(text) {
    if (!el.mosquesStatus) return;
    el.mosquesStatus.hidden = !text;
    el.mosquesStatusText.textContent = text || "";
  }

  async function fetchFromArcGIS(lat, lon) {
    const terms = ["mosque", "masjid"];
    const found = [];
    await Promise.all(
      terms.map(async (q) => {
        try {
          const url = `https://geocode.arcgis.com/arcgis/rest/services/World/GeocodeServer/findAddressCandidates?f=json&singleLine=${encodeURIComponent(
            q
          )}&location=${encodeURIComponent(`${lon},${lat}`)}&maxLocations=25&outFields=PlaceName,Place_addr`;
          const res = await fetchWithTimeout(url, 4500);
          if (!res.ok) return;
          const json = await res.json();
          const candidates = Array.isArray(json.candidates) ? json.candidates : [];
          for (const c of candidates) {
            const loc = c.location;
            if (!loc || typeof loc.y !== "number" || typeof loc.x !== "number") continue;
            const dist = haversineMeters(lat, lon, loc.y, loc.x);
            if (dist > 15000) continue;
            const attrs = c.attributes || {};
            found.push({
              id: `arc-${loc.y.toFixed(4)},${loc.x.toFixed(4)}`,
              name: attrs.PlaceName || (c.address ? c.address.split(",")[0] : "Masjid"),
              addr: attrs.Place_addr || "",
              source: "ArcGIS",
              lat: loc.y,
              lon: loc.x
            });
          }
        } catch (_) {}
      })
    );
    return found;
  }

  function extractOsmJamaatTimings(tags) {
    if (!tags || typeof tags !== "object") return null;
    const map = {};
    const lookups = {
      Fajr: ["jamaat:fajr", "iqama:fajr", "iqamah:fajr", "prayer:fajr", "fajr"],
      Dhuhr: ["jamaat:dhuhr", "iqama:dhuhr", "iqamah:dhuhr", "prayer:dhuhr", "dhuhr"],
      Asr: ["jamaat:asr", "iqama:asr", "iqamah:asr", "prayer:asr", "asr"],
      Maghrib: ["jamaat:maghrib", "iqama:maghrib", "iqamah:maghrib", "prayer:maghrib", "maghrib"],
      Isha: ["jamaat:isha", "iqama:isha", "iqamah:isha", "prayer:isha", "isha"]
    };
    for (const [prayer, keys] of Object.entries(lookups)) {
      for (const k of keys) {
        const val = tags[k];
        if (typeof val === "string" && /\d{1,2}:\d{2}/.test(val)) {
          map[prayer] = val.trim();
          break;
        }
      }
    }
    return Object.keys(map).length > 0 ? map : null;
  }

  async function fetchFromOverpass(lat, lon) {
    const query = `[out:json][timeout:10];(nwr(around:12000,${lat},${lon})["amenity"="place_of_worship"]["religion"="muslim"];nwr(around:12000,${lat},${lon})["building"="mosque"];nwr(around:12000,${lat},${lon})["amenity"="place_of_worship"]["name"~"masjid|mosque|jama|idgah|dargah|markaz|madrassa",i];);out center 50;`;
    const endpoints = [
      "https://overpass-api.de/api/interpreter",
      "https://overpass.kumi.systems/api/interpreter",
      "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
    ];

    try {
      const json = await firstSuccess(
        endpoints.map(async (base) => {
          const res = await fetchWithTimeout(`${base}?data=${encodeURIComponent(query)}`, 6000);
          if (!res.ok) throw new Error("fail");
          const data = await res.json();
          if (!Array.isArray(data.elements)) throw new Error("empty");
          return data;
        })
      );
      return json.elements
        .map((item) => {
          const mLat = item.lat != null ? item.lat : item.center && item.center.lat;
          const mLon = item.lon != null ? item.lon : item.center && item.center.lon;
          if (mLat == null || mLon == null) return null;
          const tags = item.tags || {};
          return {
            id: `ov-${item.type}-${item.id}`,
            name: tags.name || tags["name:en"] || tags["name:hi"] || tags["name:ur"] || "Masjid",
            addr: tags["addr:street"] || tags["addr:suburb"] || "",
            source: "OSM",
            jamaat: extractOsmJamaatTimings(tags),
            lat: Number(mLat),
            lon: Number(mLon)
          };
        })
        .filter(Boolean);
    } catch (_) {
      return [];
    }
  }

  async function fetchFromPhoton(lat, lon) {
    const terms = ["masjid", "mosque", "jama masjid", "idgah", "dargah"];
    const found = [];
    await Promise.all(
      terms.map(async (q) => {
        try {
          const res = await fetchWithTimeout(
            `https://photon.komoot.io/api/?q=${encodeURIComponent(q)}&lat=${encodeURIComponent(
              lat
            )}&lon=${encodeURIComponent(lon)}&limit=20`,
            4500
          );
          if (!res.ok) return;
          const json = await res.json();
          const features = Array.isArray(json.features) ? json.features : [];
          for (const f of features) {
            const coords = f.geometry && f.geometry.coordinates;
            const props = f.properties || {};
            if (!Array.isArray(coords) || coords.length < 2) continue;
            const mLon = Number(coords[0]);
            const mLat = Number(coords[1]);
            if (haversineMeters(lat, lon, mLat, mLon) > 20000) continue;
            found.push({
              id: `ph-${props.osm_type || "n"}-${props.osm_id || `${mLat.toFixed(4)},${mLon.toFixed(4)}`}`,
              name: props.name || "Masjid",
              addr: [props.street, props.district, props.city].filter(Boolean).join(", "),
              source: "Photon",
              lat: mLat,
              lon: mLon
            });
          }
        } catch (_) {}
      })
    );
    return found;
  }

  async function fetchFromNominatim(lat, lon) {
    const d = 0.15;
    const viewbox = `${lon - d},${lat + d},${lon + d},${lat - d}`;
    const terms = ["masjid", "mosque"];
    const found = [];
    await Promise.all(
      terms.map(async (q) => {
        try {
          const res = await fetchWithTimeout(
            `https://nominatim.openstreetmap.org/search?q=${encodeURIComponent(
              q
            )}&format=jsonv2&limit=25&viewbox=${encodeURIComponent(viewbox)}&bounded=1`,
            5000
          );
          if (!res.ok) return;
          const list = await res.json();
          if (!Array.isArray(list)) return;
          for (const item of list) {
            const mLat = parseFloat(item.lat);
            const mLon = parseFloat(item.lon);
            if (Number.isNaN(mLat) || Number.isNaN(mLon)) continue;
            found.push({
              id: `nom-${item.place_id}`,
              name: item.name || (item.display_name ? item.display_name.split(",")[0] : "Masjid"),
              addr: "",
              source: "Nominatim",
              lat: mLat,
              lon: mLon
            });
          }
        } catch (_) {}
      })
    );
    return found;
  }

  async function fetchFromWikipedia(lat, lon) {
    try {
      const url = `https://en.wikipedia.org/w/api.php?action=query&list=geosearch&gscoord=${encodeURIComponent(
        `${lat}|${lon}`
      )}&gsradius=10000&gslimit=30&format=json&origin=*`;
      const res = await fetchWithTimeout(url, 4500);
      if (!res.ok) return [];
      const json = await res.json();
      const pages = (json.query && json.query.geosearch) || [];
      return pages
        .filter((p) => /masjid|mosque|idgah|dargah|jama|imambara/i.test(p.title || ""))
        .map((p) => ({
          id: `wp-${p.pageid}`,
          name: p.title,
          addr: "",
          source: "Wikipedia",
          lat: p.lat,
          lon: p.lon
        }));
    } catch (_) {
      return [];
    }
  }

  function deduplicateMosques(items, userLat, userLon) {
    const sourceRank = { OSM: 4, Photon: 3, Nominatim: 2, ArcGIS: 1, Wikipedia: 0 };
    const unique = [];
    for (const m of items) {
      const dist = haversineMeters(userLat, userLon, m.lat, m.lon);
      const dupIdx = unique.findIndex((u) => haversineMeters(u.lat, u.lon, m.lat, m.lon) < 55);
      if (dupIdx === -1) {
        unique.push({
          ...m,
          distanceMeters: Math.round(dist),
          roadMeters: null,
          minMeters: null,
          maxMeters: null
        });
      } else {
        const existing = unique[dupIdx];
        const newRank = sourceRank[m.source] || 0;
        const oldRank = sourceRank[existing.source] || 0;
        // Prefer OSM exact pin & preserve any real Jamaat timings from either source
        if (newRank > oldRank || (m.jamaat && !existing.jamaat)) {
          const d = Math.round(newRank > oldRank ? dist : existing.distanceMeters);
          unique[dupIdx] = {
            ...existing,
            ...(newRank > oldRank ? m : {}),
            jamaat: existing.jamaat || m.jamaat || null,
            distanceMeters: d,
            roadMeters: existing.roadMeters || null,
            minMeters: existing.minMeters || null,
            maxMeters: existing.maxMeters || null
          };
        }
      }
    }
    return unique.sort((a, b) => a.distanceMeters - b.distanceMeters).slice(0, 50);
  }

  function formatDistanceRange(m) {
    if (m.minMeters == null || m.maxMeters == null) return null;
    const minM = Math.max(0, m.minMeters);
    const maxM = Math.max(minM, m.maxMeters);
    if (maxM < 1000) {
      const lo = Math.max(50, Math.round(minM / 50) * 50);
      const hi = Math.max(lo + 50, Math.round(maxM / 50) * 50);
      return `${lo}–${hi} m`;
    }
    const loKm = (minM / 1000).toFixed(1);
    const hiKm = (maxM / 1000).toFixed(1);
    if (loKm === hiKm) {
      const bumped = (parseFloat(hiKm) + 0.1).toFixed(1);
      return `${loKm}–${bumped} km`;
    }
    return `${loKm}–${hiKm} km`;
  }

  async function enrichWithRoadDistances(userLat, userLon, mosques) {
    if (!mosques.length) return mosques;
    // OSRM public table API returns real road distances for up to 25 mosques in one request
    const batch = mosques.slice(0, 25);
    const coords = [`${userLon},${userLat}`, ...batch.map((m) => `${m.lon},${m.lat}`)].join(";");
    const url = `https://router.project-osrm.org/table/v1/driving/${coords}?sources=0&annotations=distance`;
    try {
      const res = await fetchWithTimeout(url, 4500);
      if (!res.ok) return mosques.map((m) => ({ ...m, roadChecked: true }));
      const json = await res.json();
      const row = json && Array.isArray(json.distances) && json.distances[0];
      if (!Array.isArray(row) || row.length < batch.length + 1) {
        return mosques.map((m) => ({ ...m, roadChecked: true }));
      }

      const updated = mosques.map((m, idx) => {
        if (idx < batch.length && typeof row[idx + 1] === "number" && row[idx + 1] > 0) {
          const straight = m.distanceMeters;
          const road = Math.round(row[idx + 1]);
          return {
            ...m,
            distanceMeters: Math.round((straight + road) / 2),
            roadMeters: road,
            minMeters: Math.min(straight, road),
            maxMeters: Math.max(straight, road),
            roadChecked: true
          };
        }
        return { ...m, roadChecked: true };
      });
      return updated.sort((a, b) => a.distanceMeters - b.distanceMeters);
    } catch (_) {
      return mosques.map((m) => ({ ...m, roadChecked: true }));
    }
  }

  function createMosqueCard(m, now) {
    const card = document.createElement("div");
    card.className = "mosque-list-card";

    const head = document.createElement("div");
    head.className = "mosque-card-head";

    const info = document.createElement("div");
    info.className = "mosque-card-info";

    const nameEl = document.createElement("div");
    nameEl.className = "mosque-name";
    nameEl.textContent = m.name;

    const distLabel = formatDistanceRange(m);
    const metaEl = document.createElement("div");
    metaEl.className = "mosque-meta";
    if (distLabel) {
      metaEl.textContent = `${distLabel} · ${m.source || "OSM"}`;
    } else if (!m.roadChecked) {
      const ghost = document.createElement("span");
      ghost.className = "ghost-block ghost-inline-dist";
      ghost.setAttribute("aria-hidden", "true");
      metaEl.append(ghost, ` · ${m.source || "OSM"}`);
    } else {
      metaEl.textContent = m.source || "OSM";
    }

    info.append(nameEl, metaEl);
    if (m.addr) {
      const subEl = document.createElement("div");
      subEl.className = "mosque-sub";
      subEl.textContent = m.addr;
      info.append(subEl);
    }

    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "directions-btn";
    btn.textContent = "Google Maps";
    btn.addEventListener("click", () => {
      haptic("confirm");
      if (Bridge && typeof Bridge.openGoogleMapsPlace === "function") {
        Bridge.openGoogleMapsPlace(m.lat, m.lon, m.name || "Masjid");
      }
    });

    head.append(info, btn);
    card.append(head);

    // Only show Jamaat timings if the mosque explicitly provides them
    if (m.jamaat && typeof m.jamaat === "object") {
      const available = Core.PRAYER_ORDER.filter((p) => m.jamaat[p]);
      if (available.length > 0) {
        const grid = document.createElement("div");
        grid.className = "mosque-timings";
        for (const pName of available) {
          const slot = document.createElement("div");
          slot.className = "mosque-slot";
          const sn = document.createElement("div");
          sn.className = "mosque-slot-name";
          sn.textContent = pName;
          const st = document.createElement("div");
          st.className = "mosque-slot-time";
          const ms = Core.parseAladhanTime(m.jamaat[pName], now);
          st.textContent = ms != null ? Core.formatTime(ms, prefs.use24h) : m.jamaat[pName];
          slot.append(sn, st);
          grid.append(slot);
        }
        const note = document.createElement("div");
        note.className = "mosque-sub";
        note.textContent = "Jamaat timings (listed on OpenStreetMap)";
        card.append(grid, note);
      }
    }

    return card;
  }

  function disconnectMosqueObserver() {
    if (mosqueLazyObserver) {
      mosqueLazyObserver.disconnect();
      mosqueLazyObserver = null;
    }
  }

  function appendNextMosquesBatch() {
    if (!el.mosquesList) return;
    const oldSentinel = el.mosquesList.querySelector(".mosque-sentinel");
    if (oldSentinel) oldSentinel.remove();

    const now = new Date();
    const slice = allMosquesData.slice(renderedMosquesCount, renderedMosquesCount + MOSQUES_PAGE_SIZE);
    for (const m of slice) {
      el.mosquesList.appendChild(createMosqueCard(m, now));
    }
    renderedMosquesCount += slice.length;

    disconnectMosqueObserver();
    if (renderedMosquesCount < allMosquesData.length) {
      const sentinel = document.createElement("button");
      sentinel.type = "button";
      sentinel.className = "map-tool-pill mosque-sentinel";
      sentinel.textContent = `Load more (${allMosquesData.length - renderedMosquesCount} left)`;
      sentinel.addEventListener("click", appendNextMosquesBatch);
      el.mosquesList.appendChild(sentinel);

      if (typeof IntersectionObserver === "function") {
        mosqueLazyObserver = new IntersectionObserver(
          (entries) => {
            if (entries.some((entry) => entry.isIntersecting)) {
              appendNextMosquesBatch();
            }
          },
          { rootMargin: "180px" }
        );
        mosqueLazyObserver.observe(sentinel);
      }
    }
  }

  function renderMosquesList(mosques) {
    if (!el.mosquesList) return;
    disconnectMosqueObserver();
    allMosquesData = Array.isArray(mosques) ? mosques : [];
    renderedMosquesCount = 0;

    if (!allMosquesData.length) {
      const empty = document.createElement("div");
      empty.className = "mosques-empty";
      empty.textContent = "No mosques found nearby. Try Refresh or update to precise GPS.";
      setChildren(el.mosquesList, [empty]);
      return;
    }

    setChildren(el.mosquesList, []);
    appendNextMosquesBatch();
  }

  async function fetchNearbyMosques(lat, lon) {
    if (allMosquesData.length === 0) {
      renderMosqueGhosts(5);
    }
    setMosquesStatus("Searching 5 free sources...");
    const bag = [];
    let completed = 0;

    const tasks = [
      fetchFromArcGIS(lat, lon),
      fetchFromPhoton(lat, lon),
      fetchFromOverpass(lat, lon),
      fetchFromNominatim(lat, lon),
      fetchFromWikipedia(lat, lon)
    ];

    // Stream results progressively as soon as each source responds
    await Promise.all(
      tasks.map((p) =>
        p
          .then((list) => {
            completed++;
            if (Array.isArray(list) && list.length > 0) {
              bag.push(...list);
              const deduped = deduplicateMosques(bag, lat, lon);
              renderMosquesList(deduped);
              saveMosquesCache(lat, lon, deduped);
              setMosquesStatus(`Found ${deduped.length} mosques (${completed}/${tasks.length} sources)`);
            }
          })
          .catch(() => {
            completed++;
          })
      )
    );

    let finalList = deduplicateMosques(bag, lat, lon);
    renderMosquesList(finalList);
    if (finalList.length > 0) {
      setMosquesStatus(`${finalList.length} mosques · updating road distances...`);
      finalList = await enrichWithRoadDistances(lat, lon, finalList);
      renderMosquesList(finalList);
      saveMosquesCache(lat, lon, finalList);
    }
    setMosquesStatus(finalList.length > 0 ? `${finalList.length} mosques nearby` : "No mosques found");
  }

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

    setChildren(
      el.drawerInner,
      state.collapsedItems.map((item) => {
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

    setChildren(
      el.alarmList,
      Core.PRAYER_ORDER.map((name) => {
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
      setChildren(
        el.cityResults,
        list.map((c) => {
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

    if (el.fabMenuToggle) {
      el.fabMenuToggle.addEventListener("click", () => {
        haptic("tick");
        const isOpen = el.fabMenuRoot && el.fabMenuRoot.classList.contains("open");
        setFabMenuOpen(!isOpen);
      });
    }
    if (el.fabMenuScrim) {
      el.fabMenuScrim.addEventListener("click", () => {
        haptic("tick");
        setFabMenuOpen(false);
      });
    }
    if (el.fabMosquesBtn) {
      el.fabMosquesBtn.addEventListener("click", () => switchPage("mosques"));
    }
    if (el.fabQiblaBtn) {
      el.fabQiblaBtn.addEventListener("click", () => switchPage("qibla"));
    }
    if (el.backFromMosquesBtn) {
      el.backFromMosquesBtn.addEventListener("click", () => switchPage("today"));
    }
    if (el.backFromQiblaBtn) {
      el.backFromQiblaBtn.addEventListener("click", () => switchPage("today"));
    }
    if (el.enablePreciseBtn) {
      el.enablePreciseBtn.addEventListener("click", () => {
        haptic("confirm");
        if (Bridge && typeof Bridge.requestPreciseLocation === "function") {
          Bridge.requestPreciseLocation();
        }
      });
    }
    if (el.refreshMosquesBtn) {
      el.refreshMosquesBtn.addEventListener("click", () => {
        haptic("tick");
        const lat = (mosqueLoc && mosqueLoc.lat) || prefs.lat;
        const lon = (mosqueLoc && mosqueLoc.lon) || prefs.lon;
        fetchNearbyMosques(lat, lon);
      });
    }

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

  const UPDATE_API_URL = "https://api.github.com/repos/ZaneYeet/islam-times/releases/latest";
  const TRUSTED_APK_PREFIX = "https://github.com/ZaneYeet/islam-times/releases/download/";
  let availableUpdate = null;

  function getInstalledVersion() {
    if (Bridge && typeof Bridge.getAppVersion === "function") {
      return Bridge.getAppVersion();
    }
    return "1.2.5";
  }

  window.__onUpdateProgress = function (pct) {
    if (el.updateBannerText) {
      el.updateBannerText.textContent = `Downloading update... ${pct}%`;
    }
    if (el.updateInstallBtn) {
      el.updateInstallBtn.disabled = true;
      el.updateInstallBtn.textContent = `${pct}%`;
    }
  };

  window.__onUpdateReady = function () {
    if (el.updateBannerText && availableUpdate) {
      el.updateBannerText.textContent = `v${availableUpdate.version} ready to install`;
    }
    if (el.updateInstallBtn) {
      el.updateInstallBtn.disabled = false;
      el.updateInstallBtn.textContent = "Install";
    }
  };

  window.__onUpdateError = function (msg) {
    if (msg === "PERMISSION_REQUIRED") {
      if (el.updateBannerText) el.updateBannerText.textContent = "Allow 'Install unknown apps' to update";
      if (el.updateInstallBtn) {
        el.updateInstallBtn.disabled = false;
        el.updateInstallBtn.textContent = "Allow";
      }
      if (Bridge && typeof Bridge.requestInstallPermission === "function") {
        Bridge.requestInstallPermission();
      }
      return;
    }
    if (el.updateBannerText) el.updateBannerText.textContent = `Update failed: ${msg || "Try again"}`;
    if (el.updateInstallBtn) {
      el.updateInstallBtn.disabled = false;
      el.updateInstallBtn.textContent = "Retry";
    }
  };

  async function checkForGitHubUpdate(manual) {
    const current = getInstalledVersion();
    if (el.updateRowStatus && !manual) {
      el.updateRowStatus.textContent = `Version ${current}`;
    } else if (el.updateRowStatus && manual) {
      el.updateRowStatus.textContent = "Checking GitHub...";
    }

    try {
      const res = await fetchWithTimeout(UPDATE_API_URL, 6000);
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const json = await res.json();
      const latestTag = String(json.tag_name || "").replace(/^v/i, "").trim();
      const assets = Array.isArray(json.assets) ? json.assets : [];
      const apkAsset = assets.find(
        (a) =>
          a &&
          typeof a.browser_download_url === "string" &&
          a.browser_download_url.startsWith(TRUSTED_APK_PREFIX) &&
          a.browser_download_url.toLowerCase().endsWith(".apk")
      );

      if (latestTag && apkAsset && Core.compareVersions(latestTag, current) > 0) {
        availableUpdate = { version: latestTag, url: apkAsset.browser_download_url };
        if (el.updateBanner) el.updateBanner.hidden = false;
        if (el.updateBannerText) el.updateBannerText.textContent = `Update available · v${latestTag}`;
        if (el.updateInstallBtn) {
          el.updateInstallBtn.disabled = false;
          el.updateInstallBtn.textContent = "Update";
        }
        if (el.updateRowStatus) el.updateRowStatus.textContent = `v${latestTag} available (current v${current})`;
      } else {
        availableUpdate = null;
        if (el.updateBanner) el.updateBanner.hidden = true;
        if (el.updateRowStatus) el.updateRowStatus.textContent = `Up to date (v${current})`;
      }
    } catch (_) {
      if (manual && el.updateRowStatus) {
        el.updateRowStatus.textContent = `Could not reach GitHub (v${current})`;
      }
    }
  }

  function startUpdateDownload() {
    if (!availableUpdate || !Bridge) return;
    if (typeof Bridge.canInstallUpdates === "function" && !Bridge.canInstallUpdates()) {
      if (typeof Bridge.requestInstallPermission === "function") {
        Bridge.requestInstallPermission();
      }
      if (el.updateBannerText) el.updateBannerText.textContent = "Allow install permission, then tap Update";
      return;
    }
    if (typeof Bridge.downloadAndInstallUpdate === "function") {
      if (el.updateBannerText) el.updateBannerText.textContent = "Starting download...";
      if (el.updateInstallBtn) el.updateInstallBtn.disabled = true;
      Bridge.downloadAndInstallUpdate(availableUpdate.url);
    }
  }

  function init() {
    renderPrefsUI();
    bindEvents();
    ensure60DayCache(false);

    if (prefs.autoLocation && Bridge && typeof Bridge.requestLocation === "function") {
      Bridge.requestLocation();
    }

    if (el.updateInstallBtn) {
      el.updateInstallBtn.addEventListener("click", () => {
        haptic("confirm");
        startUpdateDownload();
      });
    }
    if (el.checkUpdateBtn) {
      el.checkUpdateBtn.addEventListener("click", () => {
        haptic("tick");
        checkForGitHubUpdate(true);
      });
    }

    // Silent background check for newer GitHub releases
    setTimeout(() => checkForGitHubUpdate(false), 2500);

    setInterval(renderTick, 1000);
    renderTick();
  }

  init();
})();
