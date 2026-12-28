const assert = require("node:assert/strict");
const Core = require("../app/src/main/assets/prayer-core.js");

const TODAY = {
  Fajr: "04:30 (PKT)",
  Sunrise: "05:50 (PKT)",
  Dhuhr: "12:15 (PKT)",
  Asr: "15:45 (PKT)",
  Maghrib: "18:00 (PKT)",
  Isha: "19:20 (PKT)"
};

const TOMORROW = {
  Fajr: "04:30 (PKT)",
  Sunrise: "05:51 (PKT)",
  Dhuhr: "12:15 (PKT)",
  Asr: "15:45 (PKT)",
  Maghrib: "18:00 (PKT)",
  Isha: "19:20 (PKT)"
};

function at(y, m, d, h, min) {
  return new Date(y, m - 1, d, h, min, 0, 0);
}

// 1. Standard Dhuhr (>1h before Asr) -> Dhuhr is Hero, Asr is Second Hero below
{
  const now = at(2026, 12, 5, 13, 0);
  const state = Core.resolvePrayerViewState(now.getTime(), TODAY, TOMORROW, now);
  assert.equal(state.hero.name, "Dhuhr");
  assert.equal(state.secondHero.name, "Asr");
  assert.equal(state.secondHeroAbove, false);
  assert.equal(state.currentEndName, "Asr");
}

// 2. Special Dhuhr/Asr <= 1h rule -> Asr is Hero, Dhuhr is Second Hero ABOVE Asr
{
  const now = at(2026, 12, 5, 15, 0); // 45m before Asr (15:45)
  const state = Core.resolvePrayerViewState(now.getTime(), TODAY, TOMORROW, now);
  assert.equal(state.hero.name, "Asr");
  assert.equal(state.secondHero.name, "Dhuhr");
  assert.equal(state.secondHeroAbove, true);
  assert.equal(state.currentPrayer, "Dhuhr");
  assert.equal(state.currentEndName, "Asr");
}

// 3. Exact 1h boundary (14:45 -> 60m before 15:45) triggers special rule
{
  const now = at(2026, 12, 5, 14, 45);
  const state = Core.resolvePrayerViewState(now.getTime(), TODAY, TOMORROW, now);
  assert.equal(state.hero.name, "Asr");
  assert.equal(state.secondHero.name, "Dhuhr");
  assert.equal(state.secondHeroAbove, true);
}

// 4. Last Third of the Night math: 18:00 to 04:30 = 10.5h; +7h = 01:00 next day
{
  const now = at(2026, 12, 5, 13, 0);
  const state = Core.resolvePrayerViewState(now.getTime(), TODAY, TOMORROW, now);
  const expectedLastThird = at(2026, 12, 6, 1, 0).getTime();
  assert.equal(state.timestamps.LastThird, expectedLastThird);

  const keys = state.collapsedItems.map((i) => i.key);
  assert.ok(keys.includes("Sunrise"), "Sunrise must be in collapsed drawer");
  assert.ok(keys.includes("LastThird"), "LastThird must be in collapsed drawer");
}

// 5. Post-Sunrise gap before Dhuhr -> currentPrayer is null, next is Dhuhr
{
  const now = at(2026, 12, 5, 9, 30);
  const state = Core.resolvePrayerViewState(now.getTime(), TODAY, TOMORROW, now);
  assert.equal(state.currentPrayer, null);
  assert.equal(state.nextPrayerName, "Dhuhr");
  assert.equal(state.hero.name, "Dhuhr");
}

// 6. Aladhan month compaction & pruning
{
  const compacted = Core.compactAladhanMonth([
    { date: { gregorian: { date: "04-12-2026" } }, timings: TODAY },
    { date: { gregorian: { date: "05-12-2026" } }, timings: TODAY },
    { date: { gregorian: { date: "06-12-2026" } }, timings: TOMORROW }
  ]);
  assert.equal(compacted["2026-12-05"].Fajr, "04:30");

  const pruned = Core.pruneOldDays(
    { "2026-12-01": TODAY, "2026-12-04": TODAY, "2026-12-05": TODAY },
    at(2026, 12, 5, 10, 0)
  );
  assert.equal(pruned["2026-12-01"], undefined);
  assert.ok(pruned["2026-12-04"]);
  assert.ok(pruned["2026-12-05"]);
}

// 7. Qibla bearing & Kaaba distance verification
{
  const delhi = Core.computeQiblaBearing(28.6139, 77.2090);
  assert.ok(delhi > 263 && delhi < 270, `Expected Delhi Qibla ~266°, got ${delhi}`);

  const london = Core.computeQiblaBearing(51.5074, -0.1278);
  assert.ok(london > 116 && london < 122, `Expected London Qibla ~119°, got ${london}`);

  const nyc = Core.computeQiblaBearing(40.7128, -74.0060);
  assert.ok(nyc > 56 && nyc < 62, `Expected NYC Qibla ~58°, got ${nyc}`);

  const distDelhi = Core.computeKaabaDistanceKm(28.6139, 77.2090);
  assert.ok(distDelhi > 3700 && distDelhi < 3950, `Expected Delhi->Makkah ~3830 km, got ${distDelhi}`);
}

// 8. Semver version comparison for GitHub auto-updater
{
  assert.equal(Core.compareVersions("1.2.5", "1.2.4"), 1);
  assert.equal(Core.compareVersions("v1.3.0", "1.2.5"), 1);
  assert.equal(Core.compareVersions("1.2.5", "v1.2.5"), 0);
  assert.equal(Core.compareVersions("1.2.4", "1.2.5"), -1);
  assert.equal(Core.compareVersions("1.10.0", "1.9.9"), 1);
}

console.log("All 8 Noor prayer-core test suites passed.");
