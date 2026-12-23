package org.pyfold.yoloweather

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Everything that is worked out on the phone from the forecast. */
enum class Kind { CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, STORM }

fun kind(code: Int) = when (code) {
    0, 1 -> Kind.CLEAR
    2 -> Kind.PARTLY
    3 -> Kind.CLOUDY
    45, 48 -> Kind.FOG
    in 71..77, 85, 86 -> Kind.SNOW
    in 95..99 -> Kind.STORM
    in 51..67, in 80..82 -> Kind.RAIN
    else -> Kind.CLOUDY
}

fun words(code: Int, day: Boolean = true) = when (code) {
    0 -> if (day) "Солнечно" else "Ясно"
    1 -> "Почти ясно"
    2 -> "Переменная облачность"
    3 -> "Пасмурно"
    45, 48 -> "Туман"
    51, 53, 55 -> "Морось"
    56, 57, 66, 67 -> "Ледяной дождь"
    61 -> "Небольшой дождь"
    63 -> "Дождь"
    65 -> "Сильный дождь"
    71 -> "Небольшой снег"
    73, 77 -> "Снег"
    75 -> "Сильный снег"
    80, 81 -> "Ливень"
    82 -> "Сильный ливень"
    85, 86 -> "Снегопад"
    95 -> "Гроза"
    96, 99 -> "Гроза с градом"
    else -> "Облачно"
}

private val ru = Locale.forLanguageTag("ru")

fun Settings.degrees(c: Float) = (if (fahrenheit) c * 9 / 5 + 32 else c).roundToInt().let { if (it < 0) "−${-it}°" else "$it°" }

/** A difference of temperatures, always with its sign. */
fun Settings.delta(c: Float): String {
    val v = (if (fahrenheit) c * 9 / 5 else c).roundToInt()
    return if (v < 0) "−${-v}°" else "+$v°"
}

fun Settings.speed(ms: Float) = when (wind) {
    "kmh" -> "${(ms * 3.6f).roundToInt()} км/ч"
    "mph" -> "${(ms * 2.237f).roundToInt()} миль/ч"
    else -> "${ms.roundToInt()} м/с"
}

fun Settings.weight(p: Float) = if (hpa) "${p.roundToInt()} гПа" else "${(p * 0.750062f).roundToInt()} мм"

fun Forecast.clock(time: Long) = Math.floorMod(time + offset, DAY).let { "%d:%02d".format(it / HOUR, it % HOUR / 60) }

fun Forecast.date(time: Long): LocalDate = LocalDate.ofEpochDay(dayOf(time))

fun Forecast.dayName(time: Long, now: Long) = when (dayOf(time) - dayOf(now)) {
    -1L -> "Вчера"
    0L -> "Сегодня"
    1L -> "Завтра"
    else -> date(time).dayOfWeek.getDisplayName(TextStyle.FULL, ru).replaceFirstChar { it.uppercase() }
}

fun Forecast.dateName(time: Long) = date(time).let { "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.FULL, ru)}" }

fun side(from: Int) = listOf("северный", "северо-восточный", "восточный", "юго-восточный", "южный", "юго-западный", "западный", "северо-западный")[((from + 22.5) / 45).toInt() % 8]

fun span(seconds: Long) = "${seconds / HOUR} ч ${seconds % HOUR / 60} мин"

fun plural(n: Int, one: String, few: String, many: String) = when {
    n % 100 in 11..14 -> many
    n % 10 == 1 -> one
    n % 10 in 2..4 -> few
    else -> many
}

/** When it starts, when it ends. */
fun Forecast.soonWords(time: Long): String {
    val step = 900L
    val left = soon.mapIndexed { i, v -> soonFrom + i * step to v }.filter { it.first + step > time }
    if (left.isEmpty()) return "Нет свежих данных об осадках"
    val snow = kind(at(time).code) == Kind.SNOW || at(time).temp < 0.5f
    val name = if (snow) "Снег" else "Дождь"
    val wet = left.firstOrNull { it.second >= 0.05f }
    fun minutes(t: Long) = ((t - time) / 60).coerceAtLeast(1).let { "${((it + 4) / 5) * 5} мин" }
    if (wet == null) return "Ближайшие часы без осадков"
    if (wet.first <= time) {
        val end = left.firstOrNull { it.first > time && it.second < 0.05f } ?: return "$name не закончится в ближайшие часы"
        return "$name закончится через ${minutes(end.first)}"
    }
    return "$name начнётся через ${minutes(wet.first)}"
}

/** Clothes for the coming hours: by the coldest of them, for this very person. */
fun wear(f: Forecast, s: Settings, time: Long): Pair<String, List<String>> {
    val next = f.next(time, 10).ifEmpty { listOf(f.now) }
    val feels = next.minOf { it.feels } + s.comfort
    val top = next.maxOf { it.feels } + s.comfort
    val main = when {
        feels >= 25 -> "Майка и шорты"
        feels >= 19 -> "Футболка"
        feels >= 14 -> "Лонгслив или рубашка"
        feels >= 9 -> "Худи или лёгкая куртка"
        feels >= 3 -> "Куртка и кофта"
        feels >= -4 -> "Тёплая куртка"
        feels >= -13 -> "Зимняя куртка и свитер"
        else -> "Пуховик и термобельё"
    }
    val more = buildList {
        if (feels < 5) add("Шапка")
        if (feels < -1) add("Перчатки")
        if (feels < -9) add("Шарф")
        if (next.any { it.chance >= 45 && it.rain >= 0.1f && kind(it.code) != Kind.SNOW }) add("Зонт")
        if (next.any { kind(it.code) == Kind.SNOW }) add("Непромокаемая обувь")
        if (next.any { it.uv >= 3 }) add("Очки и крем от солнца")
        if (next.any { it.gust >= 14 } && feels >= 5) add("Ветровка")
        if (top - feels >= 8) add("Слои: разница ${s.delta(top - feels).drop(1)}")
    }
    return main to more
}

/** Phase of the moon: 0 is new, 0.5 is full. */
fun moon(time: Long): Float = Math.floorMod(time - 947182440L, 2551443L) / 2551443f

fun moonWords(p: Float) = when {
    p < 0.03 || p > 0.97 -> "Новолуние"
    p < 0.22 -> "Растущий серп"
    p < 0.28 -> "Первая четверть"
    p < 0.47 -> "Растущая луна"
    p < 0.53 -> "Полнолуние"
    p < 0.72 -> "Убывающая луна"
    p < 0.78 -> "Последняя четверть"
    else -> "Убывающий серп"
}

fun airWords(i: Int) = when {
    i <= 20 -> "Отлично"
    i <= 40 -> "Хорошо"
    i <= 60 -> "Средне"
    i <= 80 -> "Плохо"
    i <= 100 -> "Очень плохо"
    else -> "Опасно"
}

fun uvWords(v: Float) = when {
    v < 3 -> "Низкий"
    v < 6 -> "Средний"
    v < 8 -> "Высокий"
    v < 11 -> "Очень высокий"
    else -> "Опасный"
}

/** Something to do outside. Every factor is 0..1; the weakest one is the reason to wait. */
class Plan(val id: String, val title: String, val icon: Int, val length: Int, val factors: (Hour, Int, Forecast, Float) -> List<Pair<String, Float>>)

data class Window(val from: Long, val to: Long, val score: Float, val reason: String)

object Plans {
    /** 1 inside [lo]..[hi], falling to 0 over [soft] outside. */
    private fun ok(v: Float, lo: Float, hi: Float, soft: Float) = when {
        v < lo -> 1 - (lo - v) / soft
        v > hi -> 1 - (v - hi) / soft
        else -> 1f
    }.coerceIn(0f, 1f)

    private fun dry(h: Hour) = "осадки" to minOf(1 - h.chance / 110f, 1 - h.rain * 1.5f).coerceIn(0f, 1f)
    private fun warm(h: Hour, own: Float, lo: Float, hi: Float, soft: Float) = (if (h.feels + own < lo) "холодно" else "жарко") to ok(h.feels + own, lo, hi, soft)
    private fun calm(h: Hour, max: Float, soft: Float) = "ветер" to ok(h.wind, 0f, max, soft)
    private fun wake(f: Forecast, h: Hour) = "ночь" to if (f.hourOf(h.time) in 7..21) 1f else 0f
    private fun light(h: Hour) = "темно" to if (h.day) 1f else 0f

    val all = listOf(
        Plan("walk", "Прогулка", R.drawable.ic_walk, 2) { h, _, f, own -> listOf(dry(h), warm(h, own, 12f, 25f, 32f), calm(h, 6f, 10f), "темно" to (if (h.day) 1f else 0.75f), wake(f, h)) },
        Plan("run", "Пробежка", R.drawable.ic_run, 1) { h, _, f, own -> listOf(dry(h), warm(h, own, 4f, 16f, 20f), calm(h, 5f, 9f), wake(f, h)) },
        Plan("bike", "Велосипед", R.drawable.ic_bike, 2) { h, _, f, own -> listOf(dry(h), warm(h, own, 12f, 26f, 14f), calm(h, 4f, 7f), light(h), wake(f, h)) },
        Plan("laundry", "Сушка белья на улице", R.drawable.ic_shirt, 4) { h, _, f, _ -> listOf(dry(h), "холодно" to ok(h.temp, 12f, 45f, 12f), "сыро" to ok(h.humidity.toFloat(), 0f, 60f, 35f), light(h), wake(f, h)) },
        Plan("car", "Мойка машины", R.drawable.ic_car, 1) { h, i, f, _ ->
            val after = f.hours.subList(i, (i + 30).coerceAtMost(f.hours.size))
            listOf("скоро осадки" to (1 - after.sumOf { it.rain.toDouble() }.toFloat() / 3).coerceIn(0f, 1f), "мороз" to ok(h.temp, 3f, 40f, 6f), wake(f, h))
        },
        Plan("grill", "Шашлыки", R.drawable.ic_grill, 3) { h, _, f, own -> listOf(dry(h), warm(h, own, 15f, 28f, 16f), calm(h, 5f, 6f), "ночь" to if (f.hourOf(h.time) in 11..21) 1f else 0f) },
        Plan("photo", "Фото в мягком свете", R.drawable.ic_photo, 1) { h, _, f, _ ->
            val d = f.day(h.time)
            val gap = if (d == null || d.light == 0L) 24f else minOf(abs(h.time + 1800 - d.sunrise), abs(h.time + 1800 - d.sunset)) / 3600f
            listOf(dry(h), "нет низкого солнца" to ok(gap, 0f, 0.8f, 1f), "облака" to ok(h.cloud.toFloat(), 5f, 60f, 45f))
        },
        Plan("stars", "Звёзды", R.drawable.ic_star4, 2) { h, _, _, _ ->
            val full = 1 - abs(moon(h.time) - 0.5f) * 2
            listOf("светло" to (if (h.day) 0f else 1f), "облака" to ok(h.cloud.toFloat(), 0f, 12f, 55f), "яркая луна" to 1 - full * 0.35f, dry(h))
        },
    )

    fun score(p: Plan, f: Forecast, i: Int, own: Float): Pair<Float, String> {
        val all = p.factors(f.hours[i], i, f, own)
        val worst = all.minBy { it.second }
        return all.fold(1f) { a, b -> a * b.second } to worst.first
    }

    /** Every hour of the next two days, and the best time among them. */
    fun best(p: Plan, f: Forecast, time: Long, own: Float): Pair<List<Float>, Window?> {
        val start = f.hours.indexOfFirst { it.time > time - HOUR }
        if (start < 0) return emptyList<Float>() to null
        val scores = (start until minOf(start + 48, f.hours.size)).map { score(p, f, it, own) }
        if (scores.size < p.length) return scores.map { it.first } to null
        val at = (0..scores.size - p.length).maxBy { i -> scores.subList(i, i + p.length).map { it.first }.average() }
        val part = scores.subList(at, at + p.length)
        val value = part.map { it.first }.average().toFloat()
        // when nothing fits, the night isn't what stands in the way
        val reason = (if (value > 0) part else scores).filter { it.second != "ночь" }.groupingBy { it.second }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
        return scores.map { it.first } to Window(f.hours[start + at].time, f.hours[start + at].time + p.length * HOUR, value, reason)
    }

    fun verdict(v: Float) = when {
        v >= 0.75f -> "Отлично"
        v >= 0.5f -> "Хорошо"
        v >= 0.25f -> "Терпимо"
        else -> "Лучше отложить"
    }
}
