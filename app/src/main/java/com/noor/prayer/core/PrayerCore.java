package com.noor.prayer.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java prayer-time calculation, Qibla bearing, distance range, and version utilities.
 * Zero external dependencies.
 */
public final class PrayerCore {

    public static final class MethodOption {
        public final int id;
        public final String name;
        public final String label;

        public MethodOption(int id, String name, String label) {
            this.id = id;
            this.name = name;
            this.label = label;
        }
    }

    public static final class SchoolOption {
        public final int id;
        public final String name;

        public SchoolOption(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    public static final class HeroEntry {
        public final String name;
        public final Long timeMs;
        public final String role;

        public HeroEntry(String name, Long timeMs, String role) {
            this.name = name;
            this.timeMs = timeMs;
            this.role = role;
        }
    }

    public static final class DrawerItem {
        public final String key;
        public final String name;
        public final Long timeMs;
        public final String note;

        public DrawerItem(String key, String name, Long timeMs, String note) {
            this.key = key;
            this.name = name;
            this.timeMs = timeMs;
            this.note = note;
        }
    }

    public static final class DayTimings {
        public final String fajr;
        public final String sunrise;
        public final String dhuhr;
        public final String asr;
        public final String maghrib;
        public final String isha;

        public DayTimings(String fajr, String sunrise, String dhuhr,
                          String asr, String maghrib, String isha) {
            this.fajr = fajr;
            this.sunrise = sunrise;
            this.dhuhr = dhuhr;
            this.asr = asr;
            this.maghrib = maghrib;
            this.isha = isha;
        }

        public String get(String key) {
            switch (key) {
                case "Fajr": return fajr;
                case "Sunrise": return sunrise;
                case "Dhuhr": return dhuhr;
                case "Asr": return asr;
                case "Maghrib": return maghrib;
                case "Isha": return isha;
                default: return null;
            }
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("Fajr", fajr);
                obj.put("Sunrise", sunrise);
                obj.put("Dhuhr", dhuhr);
                obj.put("Asr", asr);
                obj.put("Maghrib", maghrib);
                obj.put("Isha", isha);
            } catch (Exception ignored) {
            }
            return obj;
        }

        public static DayTimings fromJson(JSONObject obj) {
            if (obj == null) return null;
            return new DayTimings(
                    cleanTime(obj.optString("Fajr", "")),
                    cleanTime(obj.optString("Sunrise", "")),
                    cleanTime(obj.optString("Dhuhr", "")),
                    cleanTime(obj.optString("Asr", "")),
                    cleanTime(obj.optString("Maghrib", "")),
                    cleanTime(obj.optString("Isha", ""))
            );
        }
    }

    public static final class PrayerViewState {
        public final HeroEntry hero;
        public final HeroEntry secondHero;
        public final boolean secondHeroAbove;
        public final String currentPrayer;
        public final String currentEndName;
        public final Long currentEndMs;
        public final String nextPrayerName;
        public final Long nextPrayerMs;
        public final Map<String, Long> timestamps;
        public final List<DrawerItem> collapsedItems;

        public PrayerViewState(HeroEntry hero, HeroEntry secondHero, boolean secondHeroAbove,
                               String currentPrayer, String currentEndName, Long currentEndMs,
                               String nextPrayerName, Long nextPrayerMs,
                               Map<String, Long> timestamps, List<DrawerItem> collapsedItems) {
            this.hero = hero;
            this.secondHero = secondHero;
            this.secondHeroAbove = secondHeroAbove;
            this.currentPrayer = currentPrayer;
            this.currentEndName = currentEndName;
            this.currentEndMs = currentEndMs;
            this.nextPrayerName = nextPrayerName;
            this.nextPrayerMs = nextPrayerMs;
            this.timestamps = timestamps;
            this.collapsedItems = collapsedItems;
        }
    }

    public static final MethodOption[] METHODS = new MethodOption[]{
            new MethodOption(1, "Karachi", "University of Islamic Sciences, Karachi"),
            new MethodOption(3, "MWL", "Muslim World League"),
            new MethodOption(2, "ISNA", "Islamic Society of North America"),
            new MethodOption(4, "Umm al-Qura", "Umm al-Qura University, Makkah")
    };

    public static final SchoolOption[] SCHOOLS = new SchoolOption[]{
            new SchoolOption(0, "Shafi'i"),
            new SchoolOption(1, "Hanafi")
    };

    public static final String[] PRAYER_ORDER = new String[]{"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"};

    public static final double KAABA_LAT = 21.4225;
    public static final double KAABA_LON = 39.8262;
    private static final long ONE_HOUR_MS = 60L * 60L * 1000L;
    private static final long ONE_DAY_MS = 24L * ONE_HOUR_MS;

    private PrayerCore() {
    }

    public static String cleanTime(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        int spaceIdx = trimmed.indexOf(' ');
        return spaceIdx > 0 ? trimmed.substring(0, spaceIdx) : trimmed;
    }

    public static Long parseAladhanTime(String timeStr, Calendar baseDate) {
        String clean = cleanTime(timeStr);
        String[] parts = clean.split(":");
        if (parts.length < 2) return null;
        try {
            int h = Integer.parseInt(parts[0].trim());
            int m = Integer.parseInt(parts[1].trim());
            Calendar c = (Calendar) baseDate.clone();
            c.set(Calendar.HOUR_OF_DAY, h);
            c.set(Calendar.MINUTE, m);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            return c.getTimeInMillis();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String formatTime(Long ms, boolean use24h) {
        if (ms == null) return "--:--";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        int h = c.get(Calendar.HOUR_OF_DAY);
        int m = c.get(Calendar.MINUTE);
        if (use24h) {
            return String.format(Locale.US, "%02d:%02d", h, m);
        }
        String suffix = h >= 12 ? "PM" : "AM";
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return String.format(Locale.US, "%d:%02d %s", h12, m, suffix);
    }

    public static String formatDuration(long ms) {
        if (ms <= 0L) return "0m";
        long totalSec = ms / 1000L;
        long h = totalSec / 3600L;
        long m = (totalSec % 3600L) / 60L;
        long s = totalSec % 60L;
        if (h > 0L) return String.format(Locale.US, "%dh %dm", h, m);
        if (m > 0L) return String.format(Locale.US, "%dm %02ds", m, s);
        return String.format(Locale.US, "%ds", s);
    }

    public static String dateKey(Calendar date) {
        int y = date.get(Calendar.YEAR);
        int m = date.get(Calendar.MONTH) + 1;
        int d = date.get(Calendar.DAY_OF_MONTH);
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d);
    }

    public static Long computeLastThirdMs(Long maghribMs, Long nextFajrMs) {
        if (maghribMs == null || nextFajrMs == null) return null;
        long endMs = nextFajrMs;
        if (endMs <= maghribMs) {
            endMs += ONE_DAY_MS;
        }
        long nightDuration = endMs - maghribMs;
        return Math.round(maghribMs + (nightDuration * 2.0) / 3.0);
    }

    public static Map<String, Long> buildDayTimestamps(DayTimings dayTimings, Calendar baseDate, DayTimings tomorrowTimings) {
        Map<String, Long> t = new HashMap<>();
        String[] keys = new String[]{"Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"};
        for (String key : keys) {
            t.put(key, parseAladhanTime(dayTimings.get(key), baseDate));
        }

        Calendar nextDate = (Calendar) baseDate.clone();
        nextDate.add(Calendar.DAY_OF_MONTH, 1);

        Long fajr = t.get("Fajr");
        Long nextFajr = tomorrowTimings != null
                ? parseAladhanTime(tomorrowTimings.fajr, nextDate)
                : (fajr != null ? fajr + ONE_DAY_MS : null);

        t.put("NextFajr", nextFajr);
        t.put("LastThird", computeLastThirdMs(t.get("Maghrib"), nextFajr));
        return t;
    }

    public static PrayerViewState resolvePrayerViewState(
            long nowMs, DayTimings todayTimings, DayTimings tomorrowTimings, Calendar nowDate) {

        Calendar base = nowDate != null ? nowDate : Calendar.getInstance();
        if (nowDate == null) base.setTimeInMillis(nowMs);

        Map<String, Long> ts = buildDayTimestamps(todayTimings, base, tomorrowTimings);
        Calendar nextDate = (Calendar) base.clone();
        nextDate.add(Calendar.DAY_OF_MONTH, 1);
        Map<String, Long> tomTs = tomorrowTimings != null
                ? buildDayTimestamps(tomorrowTimings, nextDate, null)
                : null;

        long fajr = safe(ts.get("Fajr"));
        long sunrise = safe(ts.get("Sunrise"));
        long dhuhr = safe(ts.get("Dhuhr"));
        long asr = safe(ts.get("Asr"));
        long maghrib = safe(ts.get("Maghrib"));
        long isha = safe(ts.get("Isha"));
        Long nextFajr = ts.get("NextFajr");

        String currentPrayer;
        Long currentStartMs;
        String currentEndName;
        Long currentEndMs;
        String nextPrayerName;
        Long nextPrayerMs;

        if (nowMs < fajr) {
            currentPrayer = "Isha";
            currentStartMs = ts.get("Isha") != null ? isha - ONE_DAY_MS : null;
            currentEndName = "Fajr";
            currentEndMs = ts.get("Fajr");
            nextPrayerName = "Fajr";
            nextPrayerMs = ts.get("Fajr");
        } else if (nowMs < sunrise) {
            currentPrayer = "Fajr";
            currentStartMs = ts.get("Fajr");
            currentEndName = "Sunrise";
            currentEndMs = ts.get("Sunrise");
            nextPrayerName = "Dhuhr";
            nextPrayerMs = ts.get("Dhuhr");
        } else if (nowMs < dhuhr) {
            currentPrayer = null;
            currentStartMs = ts.get("Sunrise");
            currentEndName = "Dhuhr";
            currentEndMs = ts.get("Dhuhr");
            nextPrayerName = "Dhuhr";
            nextPrayerMs = ts.get("Dhuhr");
        } else if (nowMs < asr) {
            currentPrayer = "Dhuhr";
            currentStartMs = ts.get("Dhuhr");
            currentEndName = "Asr";
            currentEndMs = ts.get("Asr");
            nextPrayerName = "Asr";
            nextPrayerMs = ts.get("Asr");
        } else if (nowMs < maghrib) {
            currentPrayer = "Asr";
            currentStartMs = ts.get("Asr");
            currentEndName = "Maghrib";
            currentEndMs = ts.get("Maghrib");
            nextPrayerName = "Maghrib";
            nextPrayerMs = ts.get("Maghrib");
        } else if (nowMs < isha) {
            currentPrayer = "Maghrib";
            currentStartMs = ts.get("Maghrib");
            currentEndName = "Isha";
            currentEndMs = ts.get("Isha");
            nextPrayerName = "Isha";
            nextPrayerMs = ts.get("Isha");
        } else {
            currentPrayer = "Isha";
            currentStartMs = ts.get("Isha");
            currentEndName = "Fajr";
            currentEndMs = nextFajr;
            nextPrayerName = "Fajr";
            nextPrayerMs = nextFajr;
        }

        HeroEntry hero;
        HeroEntry secondHero;
        boolean secondHeroAbove = false;

        long asrRemaining = asr - nowMs;
        if ("Dhuhr".equals(currentPrayer) && asrRemaining > 0L && asrRemaining <= ONE_HOUR_MS) {
            // Dhuhr -> Asr 1-hour promotion rule
            hero = new HeroEntry("Asr", ts.get("Asr"), "Upcoming");
            secondHero = new HeroEntry("Dhuhr", ts.get("Dhuhr"), "Current");
            secondHeroAbove = true;
        } else if (currentPrayer != null) {
            hero = new HeroEntry(currentPrayer, currentStartMs, "Current");
            Long secMs = ("Fajr".equals(nextPrayerName) && nowMs >= isha && tomTs != null)
                    ? tomTs.get("Fajr")
                    : nextPrayerMs;
            secondHero = new HeroEntry(nextPrayerName, secMs, "Next");
        } else {
            hero = new HeroEntry("Dhuhr", ts.get("Dhuhr"), "Next");
            secondHero = new HeroEntry("Asr", ts.get("Asr"), "Later");
        }

        Set<String> heroNames = new HashSet<>();
        heroNames.add(hero.name);
        heroNames.add(secondHero.name);

        List<DrawerItem> allRows = new ArrayList<>();
        allRows.add(new DrawerItem("Fajr", "Fajr", ts.get("Fajr"), "Dawn"));
        allRows.add(new DrawerItem("Sunrise", "Sunrise", ts.get("Sunrise"), "Fajr ends · Ishraq"));
        allRows.add(new DrawerItem("Dhuhr", "Dhuhr", ts.get("Dhuhr"), "Midday"));
        allRows.add(new DrawerItem("Asr", "Asr", ts.get("Asr"), "Afternoon"));
        allRows.add(new DrawerItem("Maghrib", "Maghrib", ts.get("Maghrib"), "Sunset"));
        allRows.add(new DrawerItem("Isha", "Isha", ts.get("Isha"), "Night"));
        allRows.add(new DrawerItem("LastThird", "Last Third", ts.get("LastThird"), "Tahajjud"));

        List<DrawerItem> collapsed = new ArrayList<>();
        for (DrawerItem row : allRows) {
            if (!heroNames.contains(row.key)) {
                collapsed.add(row);
            }
        }

        return new PrayerViewState(
                hero, secondHero, secondHeroAbove,
                currentPrayer, currentEndName, currentEndMs,
                nextPrayerName, nextPrayerMs, ts, collapsed
        );
    }

    public static Map<String, DayTimings> compactAladhanMonth(JSONArray apiData) {
        Map<String, DayTimings> out = new HashMap<>();
        if (apiData == null) return out;
        for (int i = 0; i < apiData.length(); i++) {
            JSONObject day = apiData.optJSONObject(i);
            if (day == null) continue;
            JSONObject dateObj = day.optJSONObject("date");
            JSONObject greg = dateObj != null ? dateObj.optJSONObject("gregorian") : null;
            JSONObject timings = day.optJSONObject("timings");
            if (greg == null || timings == null) continue;
            String dStr = greg.optString("date", "");
            String[] parts = dStr.split("-");
            if (parts.length != 3) continue;
            String iso = parts[2] + "-" + parts[1] + "-" + parts[0];
            out.put(iso, DayTimings.fromJson(timings));
        }
        return out;
    }

    public static Map<String, DayTimings> pruneOldDays(Map<String, DayTimings> daysMap, Calendar todayDate) {
        Calendar yesterday = (Calendar) todayDate.clone();
        yesterday.add(Calendar.DAY_OF_MONTH, -1);
        String minKey = dateKey(yesterday);
        Map<String, DayTimings> pruned = new HashMap<>();
        if (daysMap == null) return pruned;
        for (Map.Entry<String, DayTimings> entry : daysMap.entrySet()) {
            if (entry.getKey().compareTo(minKey) >= 0) {
                pruned.put(entry.getKey(), entry.getValue());
            }
        }
        return pruned;
    }

    public static Map<String, DayTimings> jsonToDaysMap(JSONObject obj) {
        Map<String, DayTimings> map = new HashMap<>();
        if (obj == null) return map;
        Iterator<String> it = obj.keys();
        while (it.hasNext()) {
            String key = it.next();
            DayTimings dt = DayTimings.fromJson(obj.optJSONObject(key));
            if (dt != null) map.put(key, dt);
        }
        return map;
    }

    public static JSONObject daysMapToJson(Map<String, DayTimings> map) {
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<String, DayTimings> e : map.entrySet()) {
                obj.put(e.getKey(), e.getValue().toJson());
            }
        } catch (Exception ignored) {
        }
        return obj;
    }

    public static double computeQiblaBearing(double lat, double lon) {
        double phi1 = Math.toRadians(lat);
        double phi2 = Math.toRadians(KAABA_LAT);
        double dLam = Math.toRadians(KAABA_LON - lon);
        double y = Math.sin(dLam);
        double x = Math.cos(phi1) * Math.tan(phi2) - Math.sin(phi1) * Math.cos(dLam);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }

    public static double computeKaabaDistanceKm(double lat, double lon) {
        return haversineMeters(lat, lon, KAABA_LAT, KAABA_LON) / 1000.0;
    }

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        final double R = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2.0) * Math.sin(dLat / 2.0)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2.0) * Math.sin(dLon / 2.0);
        return R * 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }

    public static String compassDirLabel(double deg) {
        String[] dirs = new String[]{"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        double norm = ((deg % 360.0) + 360.0) % 360.0;
        int idx = ((int) Math.round(norm / 45.0)) % 8;
        return dirs[idx];
    }

    public static double shortestAngleDelta(double fromDeg, double toDeg) {
        return ((toDeg - fromDeg + 540.0) % 360.0) - 180.0;
    }

    public static String formatDistanceRange(Integer minMeters, Integer maxMeters) {
        if (minMeters == null || maxMeters == null) return null;
        int minM = Math.max(0, minMeters);
        int maxM = Math.max(minM, maxMeters);
        if (maxM < 1000) {
            int lo = Math.max(50, Math.round(minM / 50f) * 50);
            int hi = Math.max(lo + 50, Math.round(maxM / 50f) * 50);
            return lo + "–" + hi + " m";
        }
        String loKm = String.format(Locale.US, "%.1f", minM / 1000.0);
        String hiKm = String.format(Locale.US, "%.1f", maxM / 1000.0);
        if (loKm.equals(hiKm)) {
            hiKm = String.format(Locale.US, "%.1f", Double.parseDouble(hiKm) + 0.1);
        }
        return loKm + "–" + hiKm + " km";
    }

    public static int compareVersions(String a, String b) {
        String[] pa = stripLeadingV(a).split("\\.");
        String[] pb = stripLeadingV(b).split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? parseIntSafe(pa[i]) : 0;
            int vb = i < pb.length ? parseIntSafe(pb[i]) : 0;
            if (va > vb) return 1;
            if (va < vb) return -1;
        }
        return 0;
    }

    private static String stripLeadingV(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.startsWith("v") || t.startsWith("V")) return t.substring(1);
        return t;
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static long safe(Long value) {
        return value != null ? value : 0L;
    }
}
