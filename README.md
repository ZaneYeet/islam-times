# Islam Times

> **Disclaimer:** 100% vibecoded.

A minimal, AMOLED/amulet-black & gold Android prayer-time app built in **pure Java & Kotlin** with **zero WebView**, **zero external Gradle dependencies**, **Liquid Glass** surfaces, and **Material 3 Expressive** motion.

> *Updated screenshots of the native pure Java & Kotlin build coming soon.*

## Highlights

- **Pure Java & Kotlin (Zero WebView, Zero Bloat)**: Completely ported away from HTML/CSS/JS WebView to native Android views (`android.app.Activity`, custom `Drawable`, custom `Canvas`), eliminating the entire WebView / `JavascriptInterface` attack surface while keeping **zero external Gradle dependencies**.
- **Liquid Glass & Amulet Black + Gold Theme**: Designed for OLED screens (`#000000` canvas with `#D4AF37` gold accents), custom `LiquidGlassDrawable` obsidian smoke surfaces with champagne-gold specular rim highlights, and inner top sheen hairlines applied chrome-first (Hero card, countdown pill, FAB menu, top bar, bottom sheet). Optional AGSL `RuntimeShader` optical refraction runs on Android 13+ phones with ≥ 4 GB RAM.
- **Material 3 Expressive Motion & Android 8.0+ Support**:
  - Supports **Android 8.0 (API 26) through Android 15 (API 35)** with full API guards for lockscreen flags, window insets, location, alarms, and notifications.
  - **Automatic Low-End Animation Disabling**: `NoorMotion` automatically collapses animations to instant swaps on **Android 8.0/8.1**, **Android Go / low-RAM devices**, **< 2.5 GB RAM**, **≤ 2 CPU cores**, **Battery Saver mode**, or system **Reduced Motion**.
  - `KiswahCompassView` skips hardware layer allocation on low-end / Android 8 devices to conserve GPU memory.
- **Smart Hero Hierarchy**:
  - Current prayer is the **Hero** with a live progress hairline; next prayer is the **Second Hero**.
  - **Dhuhr → Asr 1-Hour Rule**: When `Dhuhr` is active and `Asr` is ≤ 1 hour away, `Asr` automatically promotes to the **Hero** while `Dhuhr` stays visible **above** it as the Second Hero.
- **Collapsed Drawer (Sunrise & Tahajjud)**:
  - Keeps remaining prayers collapsed below the heroes.
  - Includes **Sunrise** (so you know when Fajr ends) and **Last Third of the Night (Tahajjud)**, calculated mathematically in pure Java (`PrayerCore.java`) from `Maghrib` to next `Fajr` with zero extra API calls.
- **Compact Bottom Pill**: Narrow floating Liquid Glass capsule showing a live countdown until the current prayer ends (or until the next prayer starts). Tap to expand and view both times.
- **Material 3 Expressive FAB Menu & Kiswah Qibla Finder**:
  - Bottom-right `56dp` rounded-square FAB morphs into a circle on tap and spawns staggered **Masjid** and **Qibla** action pills.
  - **100% Offline Qibla Compass**: great-circle bearing and distance to Makkah calculated in Java with live Android `SensorManager` tracking (active only on the Qibla page), smooth shortest-angle rotation, and one-shot haptic alignment feedback (±5°).
  - Styled after the **Kiswah** (Kaaba covering cloth): jet-black silk jacquard weave, gold Hizam & silver-wire embroidery rings, 8-point geometric star, miniature Kaaba pointer, and breathing gold glow when aligned.
- **Nearby Mosques Page**:
  - Queries **5 free no-signup sources in parallel** (ArcGIS World Geocoding, Photon, OpenStreetMap Overpass with 3 raced mirrors, Nominatim, and Wikipedia Geosearch) with progressive streaming, caching, and pagination.
  - Displays skeleton shimmer placeholders while loading and **min–max OSRM road distance ranges** (e.g. `1.4–2.0 km`).
  - Shows Jamaat timings **only** when explicitly listed on OpenStreetMap, includes a **Street View** verification warning, and opens each mosque directly in **Google Maps**.
- **60-Day Offline Cache**: Fetches 3 calendar months from the Aladhan API via native `HttpURLConnection` (HTTPS-only, 2 MB response cap) and caches compactly in `SharedPreferences`.
- **Flexible Location & Fiqh Settings**:
  - Liquid Glass modal bottom sheet with drag-to-dismiss, automatic approximate location (`LocationManager`) + manual city search (Open-Meteo Geocoding).
  - Instant pill toggle between **Shafi'i** and **Hanafi**, plus **Karachi**, **MWL**, **ISNA**, and **Umm al-Qura** calculation methods.
- **Dedicated Prayer Alarms Page (Off by Default)**:
  - Per-namaz **Auto** (prayer time) or **Custom** native `TimePickerDialog` for Fajr, Dhuhr, Asr, Maghrib, and Isha.
  - Real CC0 recited Adhan audio (**Full**, **10s**, **2× Takbir**) or **Voice (TTS)** that speaks each prayer dynamically, plus a **Test 1m** button.
- **Built-in GitHub Update Check**:
  - Checks GitHub Releases for newer versions (plus a manual **Check** button in `Location & Fiqh`) and opens the release page safely in your browser — **no `REQUEST_INSTALL_PACKAGES` permission** and no in-app APK dropper behavior (Play Protect-friendly).

## Security Hardening

- Zero WebView / `JavascriptInterface` / DOM / `file://` attack surface.
- No `REQUEST_INSTALL_PACKAGES` or APK `FileProvider` (browser-based update links only).
- `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, and `PendingIntent.FLAG_IMMUTABLE` everywhere.
- Privacy-first permissions: `ACCESS_COARSE_LOCATION` on Home; `ACCESS_FINE_LOCATION` requested **only** on Nearby Mosques and stopped immediately on exit; compass sensor unregistered immediately on exit.

## Build

```bash
# Build release APK
gradle assembleRelease
```

Release APK output: `app/build/outputs/apk/release/app-release.apk`
