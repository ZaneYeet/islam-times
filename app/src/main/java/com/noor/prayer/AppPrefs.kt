package com.noor.prayer

import android.content.Context
import android.content.SharedPreferences
import com.noor.prayer.core.PrayerCore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class UserPrefs(
    var lat: Double = 21.4225,
    var lon: Double = 39.8262,
    var city: String = "Makkah",
    var autoLocation: Boolean = true,
    var method: Int = 4,
    var school: Int = 0,
    var sound: String = "off",
    var alarms: MutableMap<String, Boolean> = mutableMapOf(
        "Fajr" to false,
        "Dhuhr" to false,
        "Asr" to false,
        "Maghrib" to false,
        "Isha" to false
    ),
    var customTimes: MutableMap<String, String> = mutableMapOf(
        "Fajr" to "",
        "Dhuhr" to "",
        "Asr" to "",
        "Maghrib" to "",
        "Isha" to ""
    ),
    var use24h: Boolean = false
) {
    fun cacheKey(): String =
        String.format(Locale.US, "%.2f,%.2f|m=%d|s=%d", lat, lon, method, school)

    fun hasAnyActiveAlarm(): Boolean =
        sound != "off" && PrayerCore.PRAYER_ORDER.any { alarms[it] == true }
}

data class MosqueItem(
    val id: String,
    val name: String,
    val addr: String,
    val source: String,
    val lat: Double,
    val lon: Double,
    val jamaat: Map<String, String>? = null,
    val distanceMeters: Int = 0,
    val roadMeters: Int? = null,
    val minMeters: Int? = null,
    val maxMeters: Int? = null,
    val roadChecked: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("addr", addr)
        put("source", source)
        put("lat", lat)
        put("lon", lon)
        put("distanceMeters", distanceMeters)
        if (roadMeters != null) put("roadMeters", roadMeters)
        if (minMeters != null) put("minMeters", minMeters)
        if (maxMeters != null) put("maxMeters", maxMeters)
        put("roadChecked", roadChecked)
        if (!jamaat.isNullOrEmpty()) {
            val jObj = JSONObject()
            jamaat.forEach { (k, v) -> jObj.put(k, v) }
            put("jamaat", jObj)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject?): MosqueItem? {
            if (obj == null) return null
            val lat = obj.optDouble("lat", Double.NaN)
            val lon = obj.optDouble("lon", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) return null
            val jObj = obj.optJSONObject("jamaat")
            val jamaatMap = if (jObj != null) {
                val m = mutableMapOf<String, String>()
                jObj.keys().forEach { k -> m[k] = jObj.optString(k, "") }
                if (m.isEmpty()) null else m
            } else null
            return MosqueItem(
                id = obj.optString("id", ""),
                name = obj.optString("name", "Masjid"),
                addr = obj.optString("addr", ""),
                source = obj.optString("source", "OSM"),
                lat = lat,
                lon = lon,
                jamaat = jamaatMap,
                distanceMeters = obj.optInt("distanceMeters", 0),
                roadMeters = if (obj.has("roadMeters")) obj.optInt("roadMeters") else null,
                minMeters = if (obj.has("minMeters")) obj.optInt("minMeters") else null,
                maxMeters = if (obj.has("maxMeters")) obj.optInt("maxMeters") else null,
                roadChecked = obj.optBoolean("roadChecked", false)
            )
        }
    }
}

class AppPrefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun load(): UserPrefs {
        val raw = sp.getString(KEY_PREFS, null) ?: return UserPrefs()
        return runCatching {
            val obj = JSONObject(raw)
            val p = UserPrefs(
                lat = obj.optDouble("lat", 21.4225),
                lon = obj.optDouble("lon", 39.8262),
                city = obj.optString("city", "Makkah"),
                autoLocation = obj.optBoolean("autoLocation", true),
                method = obj.optInt("method", 4),
                school = obj.optInt("school", 0),
                sound = obj.optString("sound", "off"),
                use24h = obj.optBoolean("use24h", false)
            )
            obj.optJSONObject("alarms")?.let { a ->
                PrayerCore.PRAYER_ORDER.forEach { p.alarms[it] = a.optBoolean(it, false) }
            }
            obj.optJSONObject("customTimes")?.let { c ->
                PrayerCore.PRAYER_ORDER.forEach { p.customTimes[it] = c.optString(it, "") }
            }
            p
        }.getOrDefault(UserPrefs())
    }

    fun save(p: UserPrefs) {
        val obj = JSONObject().apply {
            put("lat", p.lat)
            put("lon", p.lon)
            put("city", p.city)
            put("autoLocation", p.autoLocation)
            put("method", p.method)
            put("school", p.school)
            put("sound", p.sound)
            put("use24h", p.use24h)
            put("alarms", JSONObject().apply { p.alarms.forEach { (k, v) -> put(k, v) } })
            put("customTimes", JSONObject().apply { p.customTimes.forEach { (k, v) -> put(k, v) } })
        }
        sp.edit().putString(KEY_PREFS, obj.toString()).apply()
    }

    data class PrayerCache(
        val key: String = "",
        val fetchedAt: Long = 0L,
        val days: Map<String, PrayerCore.DayTimings> = emptyMap()
    )

    fun loadCache(): PrayerCache {
        val raw = sp.getString(KEY_CACHE, null) ?: return PrayerCache()
        return runCatching {
            val obj = JSONObject(raw)
            PrayerCache(
                key = obj.optString("key", ""),
                fetchedAt = obj.optLong("fetchedAt", 0L),
                days = PrayerCore.jsonToDaysMap(obj.optJSONObject("days"))
            )
        }.getOrDefault(PrayerCache())
    }

    fun saveCache(cache: PrayerCache) {
        val obj = JSONObject().apply {
            put("key", cache.key)
            put("fetchedAt", cache.fetchedAt)
            put("days", PrayerCore.daysMapToJson(cache.days))
        }
        sp.edit().putString(KEY_CACHE, obj.toString()).apply()
    }

    fun loadMosquesCache(lat: Double, lon: Double): List<MosqueItem>? {
        val raw = sp.getString(KEY_MOSQUES, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val expectedKey = String.format(Locale.US, "%.2f,%.2f", lat, lon)
            if (obj.optString("key") != expectedKey) return null
            val arr = obj.optJSONArray("list") ?: return null
            val out = mutableListOf<MosqueItem>()
            for (i in 0 until arr.length()) {
                MosqueItem.fromJson(arr.optJSONObject(i))?.let { out.add(it) }
            }
            out
        }.getOrNull()
    }

    fun saveMosquesCache(lat: Double, lon: Double, list: List<MosqueItem>) {
        val key = String.format(Locale.US, "%.2f,%.2f", lat, lon)
        val arr = JSONArray()
        list.take(50).forEach { arr.put(it.toJson()) }
        val obj = JSONObject().apply {
            put("key", key)
            put("at", System.currentTimeMillis())
            put("list", arr)
        }
        sp.edit().putString(KEY_MOSQUES, obj.toString()).apply()
    }

    companion object {
        private const val PREF_NAME = "noor_prayer_store"
        private const val KEY_PREFS = "noor_prefs_v1"
        private const val KEY_CACHE = "noor_cache_v1"
        private const val KEY_MOSQUES = "noor_mosques_cache_v1"
    }
}
