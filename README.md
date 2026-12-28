# Islam Times

> **Disclaimer:** 100% vibecoded.

A minimal, AMOLED-black & gold Android prayer-time app built in **Kotlin + JavaScript** with **zero external Gradle dependencies** and a **~1.23 MB** APK (including the full recited Adhan audio).

<p align="center">
  <img src="docs/home.jpg" alt="Islam Times Today" width="180" />
  <img src="docs/drawer.jpg" alt="All Times Drawer with Sunrise & Tahajjud" width="180" />
  <img src="docs/pill-expanded.jpg" alt="Expanded Countdown Pill" width="180" />
  <img src="docs/alarms.jpg" alt="Prayer Alarms Page" width="180" />
  <img src="docs/location-fiqh.png" alt="Location & Fiqh Sheet" width="180" />
</p>

## Highlights

- **Ultra-Light Footprint (~1.23 MB APK)**: Pure `android.app.Activity` + `WebView` with R8/ProGuard code and resource shrinking — zero Jetpack/Compose/Retrofit/Play Services bloat.
- **Privacy-First Permissions & No Background Services**: Uses `INTERNET` and `ACCESS_COARSE_LOCATION` (approximate location only) on Home. `ACCESS_FINE_LOCATION` (precise GPS) is requested **only** on the Nearby Mosques page and stopped immediately when you leave it. Alarm/notification permissions are requested only when enabling Azan alarms.
- **AMOLED Black & Gold UI**: Designed for OLED screens (`#000000` canvas with `#D4AF37` gold accents), Material 3 Expressive spring physics, live Hero progress hairline, and native haptic feedback.
- **Smart Hero Hierarchy**:
  - Current prayer is the **Hero**; next prayer is the **Second Hero**.
  - **Dhuhr → Asr 1-Hour Rule**: When `Dhuhr` is active and `Asr` is ≤ 1 hour away, `Asr` automatically promotes to the **Hero** while `Dhuhr` stays visible **above** it as the Second Hero.
- **Collapsed Drawer (Sunrise & Tahajjud)**:
  - Keeps remaining prayers collapsed below the heroes.
  - Includes **Sunrise** (so you know when Fajr ends) and **Last Third of the Night (Tahajjud)**, calculated mathematically in JS from `Maghrib` to next `Fajr` with zero extra API calls.
- **Compact Bottom Pill**: Narrow, taller floating capsule showing a live countdown until the current prayer ends (or until the next prayer starts). Tap to expand and view both the current prayer's end time and the next prayer's start time.
- **Material 3 Expressive FAB Menu & Kiswah Qibla Finder (v1.2.4)**:
  - Bottom-right `56dp` rounded-square FAB morphs into a circle on tap and spawns two staggered pill actions: **Masjid** and **Qibla**.
  - **100% Offline Qibla Compass**: great-circle bearing and distance to Makkah calculated in JS with live Android `SensorManager` tracking (active only on the Qibla page), smooth shortest-angle rotation, and one-shot haptic alignment feedback (±5°).
  - Styled after the **Kiswah** (Kaaba covering cloth): jet-black silk weave, gold Hizam & silver-wire embroidery rings, 8-point geometric accents, a miniature Kaaba pointer with gold belt and door, and a soft breathing gold glow when aligned.
- **Nearby Mosques Page (v1.2.0)**:
  - Opened from the bottom-right FAB menu (with a bottom-left return-to-home button).
  - Queries **5 free no-signup sources in parallel** (ArcGIS World Geocoding, Photon, OpenStreetMap Overpass with 3 raced mirrors, Nominatim, and Wikipedia Geosearch) and streams results progressively with `localStorage` caching and lazy scrolling.
  - Displays **ghost shimmer skeletons** while loading mosques and inline ghost placeholders until **OSRM** road distances load, showing clean **min–max distance ranges** (e.g. `1.4–2.0 km`) instead of single exact numbers.
  - Shows Jamaat timings **only** when explicitly listed on OpenStreetMap, includes a **Street View** verification warning, and opens each mosque directly in **Google Maps** (biased by name around its coordinates).
- **60-Day Offline Cache**: Fetches 3 calendar months from the Aladhan API and caches them compactly in `localStorage` for offline access.
- **Flexible Location & Fiqh Settings**:
  - Automatic approximate location via Android `LocationManager` + manual city search via Open-Meteo Geocoding.
  - Instant pill toggle between **Shafi'i** and **Hanafi** (later Asr), plus **Karachi**, **MWL**, **ISNA**, and **Umm al-Qura** calculation methods.
- **Dedicated Prayer Alarms Page (Off by Default)**:
  - Per-namaz **Auto** (prayer time) or **Custom** time picker for Fajr, Dhuhr, Asr, Maghrib, and Isha.
  - Real CC0 recited Adhan audio (**Full**, **10s**, **2× Takbir**) or **Voice (TTS)** that speaks each prayer dynamically (e.g. `"Asr time. Asr time."`), plus a **Test 1m** button.
- **Built-in GitHub Auto-Updater (v1.2.5)**:
  - Silently checks GitHub Releases for newer versions (plus a manual **Check** button in `Location & Fiqh`).
  - Downloads and launches the Android installer directly from `ZaneYeet/islam-times` over HTTPS using a zero-dependency `ApkFileProvider` and strict host/APK validation.

## Build & Test

```bash
# Run prayer-core unit tests
node tests/prayer-core.test.js

# Build release APK
gradle assembleRelease
```
