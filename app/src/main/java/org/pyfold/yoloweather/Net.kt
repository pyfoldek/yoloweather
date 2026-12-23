package org.pyfold.yoloweather

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

/** The points of one request; only the phone knows that [real] is the one that matters. */
data class Crowd(val points: List<Pair<Double, Double>>, val real: Int)

object Net {
    private const val WEATHER = "https://api.open-meteo.com/v1/forecast"
    private const val AIR = "https://air-quality-api.open-meteo.com/v1/air-quality"
    private const val SEARCH = "https://geocoding-api.open-meteo.com/v1/search"
    private const val NOW = "temperature_2m,apparent_temperature,relative_humidity_2m,is_day,precipitation,weather_code,surface_pressure,wind_speed_10m,wind_direction_10m,wind_gusts_10m,cloud_cover"
    private const val HOURLY = "$NOW,precipitation_probability,uv_index,visibility"
    private const val DAILY = "weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max"
    val models = listOf("ecmwf_ifs025" to "ECMWF", "gfs_seamless" to "GFS", "icon_seamless" to "ICON")

    fun round(v: Double, grid: Double) = (v / grid).roundToLong() * grid

    /**
     * The same place always gets the same company in the same order: decoys that changed
     * from one request to the next would point at the only one that stays.
     */
    fun crowd(place: Place, s: Settings): Crowd {
        val lat = round(place.lat, s.grid)
        val lon = round(place.lon, s.grid)
        if (s.decoys == 0) return Crowd(listOf(lat to lon), 0)
        val dice = Random(s.salt xor ((lat * 1000).roundToLong() * 1_000_003 + (lon * 1000).roundToLong()))
        // the crowd gathers around a random city nearby, so that its middle doesn't give the place away
        val anchor = Cities.near(lat, lon).filter { it.second > 40 }.take(12).random(dice).first
        val others = Cities.near(anchor.lat, anchor.lon).map { it.first }
            .filter { Cities.distance(lat, lon, it.lat, it.lon) > 40 }.take(s.decoys * 3).shuffled(dice).take(s.decoys)
            .map { round(it.lat + dice.nextDouble(-0.3, 0.3), s.grid) to round(it.lon + dice.nextDouble(-0.3, 0.3), s.grid) }
        val i = dice.nextInt(others.size + 1)
        return Crowd(others.toMutableList().apply { add(i, lat to lon) }, i)
    }

    private fun Crowd.query() = "latitude=" + points.joinToString(",") { "%.2f".format(Locale.US, it.first) } +
        "&longitude=" + points.joinToString(",") { "%.2f".format(Locale.US, it.second) } + "&timezone=auto&timeformat=unixtime"

    fun weatherUrl(c: Crowd) = "$WEATHER?${c.query()}&wind_speed_unit=ms&past_days=1&forecast_days=10&current=$NOW&hourly=$HOURLY&daily=$DAILY&minutely_15=precipitation&forecast_minutely_15=12"
    fun voicesUrl(c: Crowd) = "$WEATHER?${c.query()}&forecast_days=6&daily=temperature_2m_max,precipitation_sum&models=" + models.joinToString(",") { it.first }
    fun airUrl(c: Crowd) = "$AIR?${c.query()}&current=european_aqi,pm2_5,pm10"
    fun searchUrl(text: String) = "$SEARCH?count=8&language=ru&name=" + URLEncoder.encode(text, "UTF-8")

    fun get(url: String, log: (Sent) -> Unit): JsonElement {
        val http = URL(url).openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 10_000
            http.readTimeout = 15_000
            http.useCaches = false
            // by default Android names the phone's model and build here
            http.setRequestProperty("User-Agent", "Mozilla/5.0")
            if (http.responseCode != 200) throw IOException("HTTP ${http.responseCode}")
            val body = http.inputStream.use { it.readBytes() }
            log(Sent(System.currentTimeMillis() / 1000, url, body.size, true))
            return json.parseToJsonElement(body.decodeToString())
        } catch (e: IOException) {
            log(Sent(System.currentTimeMillis() / 1000, url, 0, false))
            throw e
        } finally {
            http.disconnect()
        }
    }

    /** One place comes as an object, several as a list. */
    fun pick(all: JsonElement, c: Crowd): JsonObject = (if (all is JsonArray) all[c.real] else all).jsonObject

    private fun JsonElement?.f(or: Float = 0f): Float = (this as? kotlinx.serialization.json.JsonPrimitive)?.floatOrNull ?: or
    private fun JsonElement?.l(): Long = (this as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull ?: 0L
    private fun JsonObject.list(name: String): List<JsonElement> = (this[name] as? JsonArray) ?: emptyList()

    fun weather(o: JsonObject, at: Long): Forecast {
        val c = o.getValue("current").jsonObject
        val h = o.getValue("hourly").jsonObject
        val d = o.getValue("daily").jsonObject
        val soon = o["minutely_15"] as? JsonObject
        fun columns(from: JsonObject, names: List<String>) = names.associateWith { from.list(it) }
        val hc = columns(h, HOURLY.split(','))
        fun hour(time: Long, get: (String) -> JsonElement?) = Hour(
            time, get("temperature_2m").f(), get("apparent_temperature").f(), get("weather_code").f().toInt(), get("is_day").f() > 0.5f,
            get("precipitation").f(), get("precipitation_probability").f().toInt(), get("wind_speed_10m").f(), get("wind_direction_10m").f().toInt(),
            get("wind_gusts_10m").f(), get("relative_humidity_2m").f().toInt(), get("uv_index").f(), get("cloud_cover").f().toInt(),
            get("surface_pressure").f(), get("visibility").f(-1f),
        )
        val hours = h.getValue("time").jsonArray.mapIndexedNotNull { i, t ->
            // the end of the range may be empty
            if (hc.getValue("temperature_2m").getOrNull(i).let { it == null || it is JsonNull }) null else hour(t.l()) { hc.getValue(it).getOrNull(i) }
        }
        val dc = columns(d, DAILY.split(','))
        val days = d.getValue("time").jsonArray.mapIndexedNotNull { i, t ->
            fun g(n: String) = dc.getValue(n).getOrNull(i)
            if (g("temperature_2m_max").let { it == null || it is JsonNull }) return@mapIndexedNotNull null
            Day(t.l(), g("weather_code").f().toInt(), g("temperature_2m_max").f(), g("temperature_2m_min").f(), g("sunrise").l(), g("sunset").l(),
                g("uv_index_max").f(), g("precipitation_sum").f(), g("precipitation_probability_max").f().toInt(), g("wind_speed_10m_max").f())
        }
        val time = c["time"].l()
        val here = hours.lastOrNull { it.time <= time }
        val now = hour(time) { c[it] }.copy(chance = here?.chance ?: 0, uv = here?.uv ?: 0f, sight = here?.sight ?: -1f)
        return Forecast(at, o["utc_offset_seconds"].l().toInt(), now, hours, days, soon?.list("time")?.firstOrNull().l(), soon?.list("precipitation").orEmpty().map { it.f() })
    }

    fun voices(o: JsonObject): List<Voices> {
        val d = o.getValue("daily").jsonObject
        return d.getValue("time").jsonArray.mapIndexedNotNull { i, t ->
            fun all(n: String) = models.map { d.list("${n}_${it.first}").getOrNull(i).f(Float.NaN) }
            val max = all("temperature_2m_max")
            // a model that is silent about a day would shift the others
            if (max.any { it.isNaN() }) null else Voices(t.l(), max, all("precipitation_sum").map { if (it.isNaN()) 0f else it })
        }
    }

    fun air(o: JsonObject): Air? {
        val c = o["current"] as? JsonObject ?: return null
        val i = c["european_aqi"]
        return if (i == null || i is JsonNull) null else Air(i.f().toInt(), c["pm2_5"].f(), c["pm10"].f())
    }

    fun places(o: JsonElement): List<Place> = o.jsonObject.list("results").map { it.jsonObject }.map {
        fun s(n: String) = it[n]?.jsonPrimitive?.content.orEmpty()
        Place("g:" + s("id"), s("name"), listOf(s("admin1"), s("country")).filter(String::isNotEmpty).distinct().joinToString(", "), it["latitude"].f().toDouble(), it["longitude"].f().toDouble())
    }
}
