# Islam Times

> **Disclaimer:** 100% vibecoded.

A minimal, AMOLED-black & gold Android prayer-time app built in **Kotlin + JavaScript** with **zero external Gradle dependencies** and an APK size under **510 KB**.

<p align="center">
  <img src="docs/screenshot-home.jpg" alt="Islam Times Home" width="260" />
  <img src="docs/screenshot-pill.jpg" alt="Expanded Countdown Pill" width="260" />
  <img src="docs/screenshot-sheet.jpg" alt="Location, Fiqh & Azan Settings" width="260" />
</p>

## Highlights

- **Ultra-Light Footprint (~500 KB APK)**: Pure `android.app.Activity` + `WebView` with R8/ProGuard code and resource shrinking — zero Jetpack/Compose/Retrofit/Play Services bloat.
- **Privacy-First Permissions**: Requests **only** `INTERNET` and `ACCESS_COARSE_LOCATION` (approximate location). **Zero** background services or continuous tracking.
- **Native Android 13+ AGSL Shaders**: Applies `RenderEffect.createRuntimeShaderEffect()` directly to the `WebView` for scroll-driven edge bending, radial touch magnification, rim refraction, and custom 5-tap AGSL blur.
- **AMOLED Black & Gold UI**: Designed for OLED screens (`#000000` canvas with `#D4AF37` gold accents), Material 3 Expressive spring physics, and native haptic feedback.
- **Smart Hero Hierarchy**:
  - Current prayer is the **Hero**; next prayer is the **Second Hero**.
  - **Dhuhr → Asr 1-Hour Rule**: When `Dhuhr` is active and `Asr` is ≤ 1 hour away, `Asr` automatically promotes to the **Hero** while `Dhuhr` stays visible **above** it as the Second Hero.
- **Collapsed Drawer (Sunrise & Tahajjud)**:
  - Keeps remaining prayers collapsed below the heroes.
  - Includes **Sunrise** (so you know when Fajr ends) and **Last Third of the Night (Tahajjud)**, calculated mathematically in JS from `Maghrib` to next `Fajr` with zero extra API calls.
- **Interactive Bottom Pill**: Shows a live countdown until the current prayer ends (or until the next prayer starts). Tap to expand with spring motion and view both the current prayer's end time and the next prayer's start time.
- **60-Day Offline Cache**: Fetches 3 calendar months from the Aladhan API and caches them compactly in `localStorage` for offline access.
- **Flexible Location & Fiqh Settings**:
  - Automatic approximate location via Android `LocationManager` + manual city search via Open-Meteo Geocoding.
  - Instant pill toggle between **Shafi'i** and **Hanafi** (later Asr), plus **Karachi**, **MWL**, **ISNA**, and **Umm al-Qura** calculation methods.
- **Azan Alarms (Off by Default)**: Optional `AlarmManager` prayer alarms supporting **Full**, **10s**, and **2× Takbir** audio modes without any background service.

## Build & Test

```bash
# Run prayer-core unit tests
node tests/prayer-core.test.js

# Build release APK
gradle assembleRelease
```
