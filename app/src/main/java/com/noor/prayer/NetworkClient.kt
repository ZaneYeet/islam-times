package com.noor.prayer

import com.noor.prayer.core.PrayerCore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern

/**
 * Pure Kotlin HTTPS client with strict timeouts, bounded response reads,
 * and zero third-party dependencies.
 */
object NetworkClient {

    private const val MAX_JSON_BYTES = 2 * 1024 * 1024 // 2 MB cap prevents OOM on malicious/broken responses
    private const val USER_AGENT = "IslamTimes/1.2.5 (Android)"
    const val TRUSTED_RELEASE_PREFIX = "https://github.com/ZaneYeet/islam-times/releases/download/"

    private val TIME_PATTERN = Pattern.compile("\\d{1,2}:\\d{2}")
    private val WIKI_MOSQUE_PATTERN = Pattern.compile("masjid|mosque|idgah|dargah|jama|imambara", Pattern.CASE_INSENSITIVE)

    val executor = Executors.newCachedThreadPool()

    data class CityCandidate(val name: String, val label: String, val lat: Double, val lon: Double)
    data class UpdateInfo(val version: String, val apkUrl: String)

    private fun httpGetString(urlStr: String, timeoutMs: Int = 6000): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            if (url.protocol != "https") return null
            conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val bis = BufferedInputStream(conn.inputStream)
            val baos = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = bis.read(buf)
                if (n <= 0) break
                total += n
                if (total > MAX_JSON_BYTES) return null
                baos.write(buf, 0, n)
            }
            baos.toString("UTF-8")
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun fetchThreeMonthsCalendar(lat: Double, lon: Double, method: Int, school: Int): Map<String, PrayerCore.DayTimings>? {
        val now = Calendar.getInstance()
        val merged = mutableMapOf<String, PrayerCore.DayTimings>()
        var okCount = 0

        for (offset in 0 until 3) {
            val c = (now.clone() as Calendar).apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, offset)
            }
            val year = c.get(Calendar.YEAR)
            val month = c.get(Calendar.MONTH) + 1
            val url = "https://api.aladhan.com/v1/calendar/$year/$month" +
                "?latitude=${enc(lat.toString())}&longitude=${enc(lon.toString())}" +
                "&method=$method&school=$school"
            val body = httpGetString(url, 8000) ?: continue
            val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
            val data = root.optJSONArray("data") ?: continue
            merged.putAll(PrayerCore.compactAladhanMonth(data))
            okCount++
        }

        return if (okCount > 0) PrayerCore.pruneOldDays(merged, now) else null
    }

    fun searchCities(query: String): List<CityCandidate> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${enc(q)}&count=6&language=en&format=json"
        val body = httpGetString(url, 5500) ?: return emptyList()
        return runCatching {
            val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
            val out = mutableListOf<CityCandidate>()
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val name = item.optString("name", "").trim()
                val lat = item.optDouble("latitude", Double.NaN)
                val lon = item.optDouble("longitude", Double.NaN)
                if (name.isEmpty() || lat.isNaN() || lon.isNaN()) continue
                val label = listOf(name, item.optString("admin1", ""), item.optString("country", ""))
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                out.add(CityCandidate(name, label, lat, lon))
            }
            out
        }.getOrDefault(emptyList())
    }

    fun checkLatestUpdate(): UpdateInfo? {
        val body = httpGetString("https://api.github.com/repos/ZaneYeet/islam-times/releases/latest", 6000)
            ?: return null
        return runCatching {
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").removePrefix("v").removePrefix("V").trim()
            val assets = json.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val dl = a.optString("browser_download_url", "")
                if (dl.startsWith(TRUSTED_RELEASE_PREFIX) && dl.lowercase(Locale.US).endsWith(".apk")) {
                    return UpdateInfo(tag, dl)
                }
            }
            null
        }.getOrNull()
    }

    fun fetchNearbyMosquesProgressive(
        lat: Double,
        lon: Double,
        onPartial: (List<MosqueItem>, Int, Int) -> Unit,
        onComplete: (List<MosqueItem>) -> Unit
    ) {
        val bag = mutableListOf<MosqueItem>()
        val completed = AtomicInteger(0)
        val totalSources = 5

        val tasks: List<() -> List<MosqueItem>> = listOf(
            { fetchFromArcGIS(lat, lon) },
            { fetchFromPhoton(lat, lon) },
            { fetchFromOverpass(lat, lon) },
            { fetchFromNominatim(lat, lon) },
            { fetchFromWikipedia(lat, lon) }
        )

        val finishIfDone = {
            val done = completed.incrementAndGet()
            val snapshot = synchronized(bag) { deduplicateMosques(bag.toList(), lat, lon) }
            if (snapshot.isNotEmpty()) {
                onPartial(snapshot, done, totalSources)
            }
            if (done >= totalSources) {
                val finalList = if (snapshot.isNotEmpty()) {
                    enrichWithRoadDistances(lat, lon, snapshot)
                } else {
                    emptyList()
                }
                onComplete(finalList)
            }
        }

        for (task in tasks) {
            executor.execute {
                val found = runCatching { task() }.getOrDefault(emptyList())
                if (found.isNotEmpty()) {
                    synchronized(bag) { bag.addAll(found) }
                }
                finishIfDone()
            }
        }
    }

    private fun fetchFromArcGIS(lat: Double, lon: Double): List<MosqueItem> {
        val out = mutableListOf<MosqueItem>()
        for (q in listOf("mosque", "masjid")) {
            val url = "https://geocode.arcgis.com/arcgis/rest/services/World/GeocodeServer/findAddressCandidates" +
                "?f=json&singleLine=${enc(q)}&location=${enc("$lon,$lat")}&maxLocations=25&outFields=PlaceName,Place_addr"
            val body = httpGetString(url, 4500) ?: continue
            runCatching {
                val cands = JSONObject(body).optJSONArray("candidates") ?: return@runCatching
                for (i in 0 until cands.length()) {
                    val c = cands.optJSONObject(i) ?: continue
                    val loc = c.optJSONObject("location") ?: continue
                    val mLat = loc.optDouble("y", Double.NaN)
                    val mLon = loc.optDouble("x", Double.NaN)
                    if (mLat.isNaN() || mLon.isNaN()) continue
                    if (PrayerCore.haversineMeters(lat, lon, mLat, mLon) > 15_000.0) continue
                    val attrs = c.optJSONObject("attributes")
                    val name = attrs?.optString("PlaceName", "").orEmpty()
                        .ifBlank { c.optString("address", "Masjid").substringBefore(",") }
                    out.add(
                        MosqueItem(
                            id = String.format(Locale.US, "arc-%.4f,%.4f", mLat, mLon),
                            name = name.ifBlank { "Masjid" },
                            addr = attrs?.optString("Place_addr", "").orEmpty(),
                            source = "ArcGIS",
                            lat = mLat,
                            lon = mLon
                        )
                    )
                }
            }
        }
        return out
    }

    private fun extractOsmJamaat(tags: JSONObject?): Map<String, String>? {
        if (tags == null) return null
        val lookups = mapOf(
            "Fajr" to listOf("jamaat:fajr", "iqama:fajr", "iqamah:fajr", "prayer:fajr", "fajr"),
            "Dhuhr" to listOf("jamaat:dhuhr", "iqama:dhuhr", "iqamah:dhuhr", "prayer:dhuhr", "dhuhr"),
            "Asr" to listOf("jamaat:asr", "iqama:asr", "iqamah:asr", "prayer:asr", "asr"),
            "Maghrib" to listOf("jamaat:maghrib", "iqama:maghrib", "iqamah:maghrib", "prayer:maghrib", "maghrib"),
            "Isha" to listOf("jamaat:isha", "iqama:isha", "iqamah:isha", "prayer:isha", "isha")
        )
        val map = mutableMapOf<String, String>()
        for ((prayer, keys) in lookups) {
            for (k in keys) {
                val valStr = tags.optString(k, "").trim()
                if (valStr.isNotEmpty() && TIME_PATTERN.matcher(valStr).find()) {
                    map[prayer] = valStr
                    break
                }
            }
        }
        return if (map.isEmpty()) null else map
    }

    private fun fetchFromOverpass(lat: Double, lon: Double): List<MosqueItem> {
        val query = "[out:json][timeout:10];(nwr(around:12000,$lat,$lon)[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"];" +
            "nwr(around:12000,$lat,$lon)[\"building\"=\"mosque\"];" +
            "nwr(around:12000,$lat,$lon)[\"amenity\"=\"place_of_worship\"][\"name\"~\"masjid|mosque|jama|idgah|dargah|markaz|madrassa\",i];);out center 50;"
        val endpoints = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
        )
        val encoded = enc(query)
        val winner = AtomicBoolean(false)
        val resultRef = java.util.concurrent.atomic.AtomicReference<List<MosqueItem>>(emptyList())
        val latch = java.util.concurrent.CountDownLatch(1)
        val failed = AtomicInteger(0)

        for (base in endpoints) {
            executor.execute {
                val body = httpGetString("$base?data=$encoded", 6000)
                val parsed = if (body != null) parseOverpass(body) else null
                if (parsed != null && winner.compareAndSet(false, true)) {
                    resultRef.set(parsed)
                    latch.countDown()
                } else if (failed.incrementAndGet() >= endpoints.size) {
                    latch.countDown()
                }
            }
        }
        runCatching { latch.await(6500, java.util.concurrent.TimeUnit.MILLISECONDS) }
        return resultRef.get()
    }

    private fun parseOverpass(body: String): List<MosqueItem>? = runCatching {
        val elements = JSONObject(body).optJSONArray("elements") ?: return null
        val out = mutableListOf<MosqueItem>()
        for (i in 0 until elements.length()) {
            val item = elements.optJSONObject(i) ?: continue
            val center = item.optJSONObject("center")
            val mLat = if (item.has("lat")) item.optDouble("lat") else center?.optDouble("lat") ?: Double.NaN
            val mLon = if (item.has("lon")) item.optDouble("lon") else center?.optDouble("lon") ?: Double.NaN
            if (mLat.isNaN() || mLon.isNaN()) continue
            val tags = item.optJSONObject("tags")
            val name = listOf("name", "name:en", "name:hi", "name:ur")
                .mapNotNull { tags?.optString(it, "")?.takeIf { s -> s.isNotBlank() } }
                .firstOrNull() ?: "Masjid"
            val addr = tags?.optString("addr:street", "").orEmpty()
                .ifBlank { tags?.optString("addr:suburb", "").orEmpty() }
            out.add(
                MosqueItem(
                    id = "ov-${item.optString("type")}-${item.optLong("id")}",
                    name = name,
                    addr = addr,
                    source = "OSM",
                    lat = mLat,
                    lon = mLon,
                    jamaat = extractOsmJamaat(tags)
                )
            )
        }
        out
    }.getOrNull()

    private fun fetchFromPhoton(lat: Double, lon: Double): List<MosqueItem> {
        val out = mutableListOf<MosqueItem>()
        for (q in listOf("masjid", "mosque", "jama masjid", "idgah")) {
            val url = "https://photon.komoot.io/api/?q=${enc(q)}&lat=${enc(lat.toString())}&lon=${enc(lon.toString())}&limit=20"
            val body = httpGetString(url, 4500) ?: continue
            runCatching {
                val features = JSONObject(body).optJSONArray("features") ?: return@runCatching
                for (i in 0 until features.length()) {
                    val f = features.optJSONObject(i) ?: continue
                    val coords = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                    if (coords.length() < 2) continue
                    val mLon = coords.optDouble(0, Double.NaN)
                    val mLat = coords.optDouble(1, Double.NaN)
                    if (mLat.isNaN() || mLon.isNaN()) continue
                    if (PrayerCore.haversineMeters(lat, lon, mLat, mLon) > 20_000.0) continue
                    val props = f.optJSONObject("properties")
                    val addr = listOf(
                        props?.optString("street", "").orEmpty(),
                        props?.optString("district", "").orEmpty(),
                        props?.optString("city", "").orEmpty()
                    ).filter { it.isNotBlank() }.joinToString(", ")
                    out.add(
                        MosqueItem(
                            id = "ph-${props?.optString("osm_type", "n")}-${props?.optString("osm_id", "$mLat,$mLon")}",
                            name = props?.optString("name", "").orEmpty().ifBlank { "Masjid" },
                            addr = addr,
                            source = "Photon",
                            lat = mLat,
                            lon = mLon
                        )
                    )
                }
            }
        }
        return out
    }

    private fun fetchFromNominatim(lat: Double, lon: Double): List<MosqueItem> {
        val d = 0.15
        val viewbox = "${lon - d},${lat + d},${lon + d},${lat - d}"
        val out = mutableListOf<MosqueItem>()
        for (q in listOf("masjid", "mosque")) {
            val url = "https://nominatim.openstreetmap.org/search?q=${enc(q)}&format=jsonv2&limit=25" +
                "&viewbox=${enc(viewbox)}&bounded=1"
            val body = httpGetString(url, 5000) ?: continue
            runCatching {
                val arr = JSONArray(body)
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val mLat = item.optString("lat").toDoubleOrNull() ?: continue
                    val mLon = item.optString("lon").toDoubleOrNull() ?: continue
                    val name = item.optString("name", "").ifBlank {
                        item.optString("display_name", "Masjid").substringBefore(",")
                    }
                    out.add(
                        MosqueItem(
                            id = "nom-${item.optLong("place_id")}",
                            name = name.ifBlank { "Masjid" },
                            addr = "",
                            source = "Nominatim",
                            lat = mLat,
                            lon = mLon
                        )
                    )
                }
            }
        }
        return out
    }

    private fun fetchFromWikipedia(lat: Double, lon: Double): List<MosqueItem> {
        val url = "https://en.wikipedia.org/w/api.php?action=query&list=geosearch" +
            "&gscoord=${enc("$lat|$lon")}&gsradius=10000&gslimit=30&format=json"
        val body = httpGetString(url, 4500) ?: return emptyList()
        return runCatching {
            val pages = JSONObject(body).optJSONObject("query")?.optJSONArray("geosearch") ?: return emptyList()
            val out = mutableListOf<MosqueItem>()
            for (i in 0 until pages.length()) {
                val p = pages.optJSONObject(i) ?: continue
                val title = p.optString("title", "")
                if (!WIKI_MOSQUE_PATTERN.matcher(title).find()) continue
                out.add(
                    MosqueItem(
                        id = "wp-${p.optLong("pageid")}",
                        name = title,
                        addr = "",
                        source = "Wikipedia",
                        lat = p.optDouble("lat"),
                        lon = p.optDouble("lon")
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun deduplicateMosques(items: List<MosqueItem>, userLat: Double, userLon: Double): List<MosqueItem> {
        val rank = mapOf("OSM" to 4, "Photon" to 3, "Nominatim" to 2, "ArcGIS" to 1, "Wikipedia" to 0)
        val unique = mutableListOf<MosqueItem>()
        for (m in items) {
            val dist = PrayerCore.haversineMeters(userLat, userLon, m.lat, m.lon).toInt()
            val dupIdx = unique.indexOfFirst { PrayerCore.haversineMeters(it.lat, it.lon, m.lat, m.lon) < 55.0 }
            if (dupIdx == -1) {
                unique.add(m.copy(distanceMeters = dist))
            } else {
                val existing = unique[dupIdx]
                val newRank = rank[m.source] ?: 0
                val oldRank = rank[existing.source] ?: 0
                if (newRank > oldRank || (m.jamaat != null && existing.jamaat == null)) {
                    val base = if (newRank > oldRank) m else existing
                    unique[dupIdx] = base.copy(
                        jamaat = existing.jamaat ?: m.jamaat,
                        distanceMeters = if (newRank > oldRank) dist else existing.distanceMeters
                    )
                }
            }
        }
        return unique.sortedBy { it.distanceMeters }.take(50)
    }

    private fun enrichWithRoadDistances(userLat: Double, userLon: Double, mosques: List<MosqueItem>): List<MosqueItem> {
        if (mosques.isEmpty()) return mosques
        val batch = mosques.take(25)
        val coords = (listOf("$userLon,$userLat") + batch.map { "${it.lon},${it.lat}" }).joinToString(";")
        val url = "https://router.project-osrm.org/table/v1/driving/$coords?sources=0&annotations=distance"
        val body = httpGetString(url, 4500) ?: return mosques.map { it.copy(roadChecked = true) }
        return runCatching {
            val row = JSONObject(body).optJSONArray("distances")?.optJSONArray(0)
                ?: return mosques.map { it.copy(roadChecked = true) }
            if (row.length() < batch.size + 1) return mosques.map { it.copy(roadChecked = true) }
            mosques.mapIndexed { idx, m ->
                if (idx < batch.size) {
                    val roadD = row.optDouble(idx + 1, -1.0)
                    if (roadD > 0) {
                        val straight = m.distanceMeters
                        val road = roadD.toInt()
                        m.copy(
                            distanceMeters = (straight + road) / 2,
                            roadMeters = road,
                            minMeters = minOf(straight, road),
                            maxMeters = maxOf(straight, road),
                            roadChecked = true
                        )
                    } else m.copy(roadChecked = true)
                } else m.copy(roadChecked = true)
            }.sortedBy { it.distanceMeters }
        }.getOrDefault(mosques.map { it.copy(roadChecked = true) })
    }
}
