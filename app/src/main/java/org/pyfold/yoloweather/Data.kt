package org.pyfold.yoloweather

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

@Serializable
data class Place(val id: String, val name: String, val region: String = "", val lat: Double, val lon: Double, val here: Boolean = false)

/** One hour of weather, always in °C, m/s, hPa and mm; units are chosen when it is shown. */
@Serializable
data class Hour(
    val time: Long,
    val temp: Float,
    val feels: Float,
    val code: Int,
    val day: Boolean,
    val rain: Float = 0f,
    val chance: Int = 0,
    val wind: Float = 0f,
    val from: Int = 0,
    val gust: Float = 0f,
    val humidity: Int = 0,
    val uv: Float = 0f,
    val cloud: Int = 0,
    val pressure: Float = 0f,
    /** Metres, or -1 when the source doesn't know. */
    val sight: Float = -1f,
)

@Serializable
data class Day(
    val time: Long,
    val code: Int,
    val max: Float,
    val min: Float,
    val sunrise: Long = 0,
    val sunset: Long = 0,
    val uv: Float = 0f,
    val rain: Float = 0f,
    val chance: Int = 0,
    val wind: Float = 0f,
) {
    /** Zero in the polar night and on the polar day. */
    val light: Long get() = (sunset - sunrise).coerceAtLeast(0)
}

/** What every model says about one day. */
@Serializable
data class Voices(val time: Long, val max: List<Float>, val rain: List<Float>) {
    val spread: Float get() = if (max.isEmpty()) 0f else max.max() - max.min()
    val wet: Int get() = rain.count { it >= 0.5f }
}

@Serializable
data class Air(val index: Int, val fine: Float, val coarse: Float)

@Serializable
data class Forecast(
    val at: Long,
    val offset: Int,
    val now: Hour,
    val hours: List<Hour>,
    val days: List<Day>,
    val soonFrom: Long = 0,
    /** Millimetres in every quarter of an hour since [soonFrom]. */
    val soon: List<Float> = emptyList(),
    val voices: List<Voices> = emptyList(),
    val air: Air? = null,
) {
    /** The weather at a moment: measured while it is fresh, then what was forecast. */
    fun at(time: Long): Hour = if (time - now.time in -HOUR..HOUR / 2) now else hours.lastOrNull { it.time <= time } ?: hours.firstOrNull() ?: now

    fun next(time: Long, count: Int): List<Hour> = hours.filter { it.time > time - HOUR }.take(count)

    /** Days since today, without yesterday. */
    fun ahead(time: Long): List<Day> = days.filter { dayOf(it.time) >= dayOf(time) }

    fun day(time: Long): Day? = days.firstOrNull { dayOf(it.time) == dayOf(time) }

    fun dayOf(time: Long) = Math.floorDiv(time + offset, DAY)

    fun hourOf(time: Long) = (Math.floorMod(time + offset, DAY) / HOUR).toInt()

    /** Warmer or colder than at the same hour yesterday. */
    fun sinceYesterday(time: Long): Float? {
        val then = hours.firstOrNull { time - DAY - it.time in 0 until HOUR } ?: return null
        return at(time).temp - then.temp
    }
}

const val HOUR = 3600L
const val DAY = 86400L

@Serializable
data class Look(
    val seed: Int = 0xFF6750A4.toInt(),
    /** "own", "wallpaper" or "weather". */
    val source: String = "own",
    val theme: String = "system",
    val amoled: Boolean = false,
    val corners: Float = 1f,
    val density: Float = 1f,
    val figure: String = "cookie",
    val alive: Boolean = true,
    val cards: List<String> = Cards.all.map { it.first },
)

object Cards {
    val all = listOf(
        "hours" to "Машина времени", "soon" to "Осадки за 3 часа", "wear" to "Что надеть", "voices" to "Спор моделей",
        "details" to "Подробности", "sun" to "Солнце и луна",
    )
    val names = all.toMap()
}

@Serializable
data class Settings(
    val places: List<Place> = emptyList(),
    val chosen: String = "",
    val look: Look = Look(),
    val fahrenheit: Boolean = false,
    /** "ms", "kmh" or "mph". */
    val wind: String = "ms",
    val hpa: Boolean = false,
    /** How much warmer (+) or colder (-) this person feels than the average one. */
    val comfort: Float = 0f,
    /** Coordinates are rounded to this many degrees before they leave the phone. */
    val grid: Double = 0.1,
    val decoys: Int = 3,
    val salt: Long = 0,
    val secure: Boolean = false,
    val alerts: Boolean = false,
    val plans: List<String> = Plans.all.map { it.id },
) {
    val place: Place? get() = places.firstOrNull { it.id == chosen } ?: places.firstOrNull()
}

/** One request that left the phone. */
@Serializable
data class Sent(val at: Long, val url: String, val bytes: Int, val ok: Boolean)

data class Ui(
    val settings: Settings = Settings(),
    val forecasts: Map<String, Forecast> = emptyMap(),
    val busy: Boolean = false,
    val message: String = "",
    val log: List<Sent> = emptyList(),
    val found: List<Place> = emptyList(),
    val searching: Boolean = false,
    val time: Long = 0,
) {
    val forecast: Forecast? get() = settings.place?.let { forecasts[it.id] }
}
