package org.pyfold.yoloweather

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.pyfold.yoloweather.design.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.pyfold.yoloweather.design.R as D

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(ui: Ui, refresh: () -> Unit, settings: () -> Unit, places: () -> Unit, change: ((Settings) -> Settings) -> Unit, start: Int = 0) {
    val f = ui.forecast
    if (f == null) return Empty(ui, refresh, settings, places)
    val s = ui.settings
    val form = LocalForm.current
    // hours ahead chosen on the chart; another place starts from now again
    var ahead by remember(s.place?.id) { mutableIntStateOf(start) }
    val hours = remember(f, ui.time) { listOf(f.at(ui.time)) + f.hours.filter { it.time > ui.time }.take(24) }
    val shown = hours[ahead.coerceIn(0, hours.lastIndex)]
    val bars = WindowInsets.safeDrawing.asPaddingValues()
    PullToRefreshBox(ui.busy, refresh, Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp, bars.calculateTopPadding() + 8.dp, 12.dp, bars.calculateBottomPadding() + 104.dp),
            verticalArrangement = Arrangement.spacedBy(form.space(10)),
        ) {
            item(key = "hero") { Hero(ui, f, shown, ahead > 0, settings, places) { ahead = 0 } }
            items(s.look.cards, key = { it }) { card ->
                Box(Modifier.animateItem()) {
                    when (card) {
                        "hours" -> TimeCard(f, s, hours, ahead) { ahead = it }
                        "soon" -> SoonCard(f, ui.time)
                        "wear" -> WearCard(f, s, ui.time, change)
                        "voices" -> VoicesCard(f, s, ui.time)
                        "details" -> Details(f, s, shown)
                        "sun" -> SunCard(f, ui.time)
                    }
                }
            }
            item(key = "source") {
                Text(
                    "Open-Meteo, обновлено в ${f.clock(f.at)} по времени места",
                    Modifier.fillMaxWidth().padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Empty(ui: Ui, refresh: () -> Unit, settings: () -> Unit, places: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp).padding(bottom = 90.dp)) {
        RoundButton(D.drawable.ic_settings, "Настройки", Modifier.align(Alignment.End), onClick = settings)
        Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            FigureBox("cookie", c.primaryContainer, Modifier.size(180.dp), turning = false) { WeatherIcon(2, true, 104.dp) }
            Spacer(Modifier.height(6.dp))
            if (ui.settings.place == null) {
                Text("Где смотрим погоду?", style = MaterialTheme.typography.headlineSmall)
                Text("Без аккаунта и рекламы. Точное место приложение не узнаёт и не отправляет.", color = c.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                BigButton("Выбрать место", Modifier.fillMaxWidth(), R.drawable.ic_place, onClick = places)
            } else if (ui.busy) {
                Text("Загружаю погоду", style = MaterialTheme.typography.headlineSmall)
            } else {
                Text("Погоды пока нет", style = MaterialTheme.typography.headlineSmall)
                Text("Проверь связь и попробуй ещё раз.", color = c.onSurfaceVariant)
                BigButton("Обновить", Modifier.fillMaxWidth(), D.drawable.ic_refresh, onClick = refresh)
            }
        }
    }
}

@Composable
private fun Hero(ui: Ui, f: Forecast, h: Hour, moved: Boolean, settings: () -> Unit, places: () -> Unit, back: () -> Unit) {
    val s = ui.settings
    val form = LocalForm.current
    val d = f.day(h.time)
    val dusk = d != null && d.light > 0 && minOf(abs(h.time - d.sunrise), abs(h.time - d.sunset)) < 2400
    val phase = remember(f.dayOf(h.time)) { moon(h.time) }
    val glass = Color.White.copy(alpha = 0.18f)
    Box(Modifier.fillMaxWidth().clip(form.shape(40))) {
        Sky(h, dusk, phase, s.look.figure, s.look.alive, Modifier.matchParentSize())
        CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Tile(Modifier.weight(1f, false), glass, CircleShape, PaddingValues(horizontal = 18.dp, vertical = 14.dp), places) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Glyph(if (s.place?.here == true) R.drawable.ic_locate else R.drawable.ic_place, tint = Color.White, size = 22.dp)
                            Text(s.place?.name.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Tile(color = glass, shape = CircleShape, padding = PaddingValues(13.dp), onClick = settings, modifier = Modifier.semantics { contentDescription = "Настройки" }) { Glyph(D.drawable.ic_settings, tint = Color.White, size = 26.dp) }
                }
                Spacer(Modifier.height(form.space(58)))
                AnimatedContent(
                    s.degrees(h.temp),
                    transitionSpec = { (slideInVertically(Motion.move()) { it / 4 } + fadeIn(Motion.press())) togetherWith (slideOutVertically(Motion.move()) { -it / 4 } + fadeOut(Motion.press())) },
                    label = "temp",
                ) { Text(it, Modifier.padding(start = 8.dp), fontSize = 124.sp, lineHeight = 124.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-6).sp, maxLines = 1) }
                Column(Modifier.padding(horizontal = 10.dp)) {
                    Text(words(h.code, h.day), style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(4.dp))
                    val more = if (moved) null else f.sinceYesterday(ui.time)?.let { v ->
                        when {
                            v >= 1 -> "на ${s.delta(v).drop(1)} теплее вчера"
                            v <= -1 -> "на ${s.delta(v).drop(1)} холоднее вчера"
                            else -> "как вчера"
                        }
                    }
                    Text("Ощущается ${s.degrees(h.feels + s.comfort)}" + if (more != null) ", $more" else "", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    if (moved) {
                        Pill(glass, D.drawable.ic_close, "${f.dayName(h.time, ui.time)}, ${f.clock(h.time)}", back)
                    } else if (d != null) {
                        Pill(glass, D.drawable.ic_arrow_upward, s.degrees(d.max))
                        Pill(glass, D.drawable.ic_arrow_downward, s.degrees(d.min))
                    }
                    Pill(glass, R.drawable.ic_wind, s.speed(h.wind))
                    if (h.chance >= 20 && !moved) Pill(glass, R.drawable.ic_umbrella, "${h.chance}%")
                }
            }
        }
    }
}

@Composable
private fun Pill(color: Color, icon: Int, text: String, onClick: (() -> Unit)? = null) {
    Tile(color = color, shape = CircleShape, padding = PaddingValues(horizontal = 13.dp, vertical = 11.dp), onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon, tint = Color.White, size = 20.dp)
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
fun Head(icon: Int, title: String, text: String? = null, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Badge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (text != null) Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        end()
    }
}

/** The next day under a finger: the whole screen shows the hour that is touched. */
@Composable
private fun TimeCard(f: Forecast, s: Settings, hours: List<Hour>, ahead: Int, onAhead: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val touch = LocalHapticFeedback.current
    val measure = rememberTextMeasurer()
    val now by rememberUpdatedState(ahead)
    val last = hours.lastIndex
    if (last < 2) return
    val dark = darkTheme()
    val small = MaterialTheme.typography.labelMedium.copy(color = c.onSurfaceVariant)
    val bold = MaterialTheme.typography.titleSmall.copy(color = c.onSurface)
    val x by animateFloatAsState(ahead.toFloat(), Motion.move(), label = "x")
    fun pick(at: Float, width: Float) {
        val i = (at / width * last).roundToInt().coerceIn(0, last)
        if (i != now) {
            touch.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onAhead(i)
        }
    }
    Tile(Modifier.fillMaxWidth()) {
        Head(R.drawable.ic_clock, "Машина времени", if (ahead == 0) "Веди пальцем по графику" else "${f.clock(hours[ahead.coerceAtMost(last)].time)}, ${words(hours[ahead.coerceAtMost(last)].code).lowercase()}")
        Spacer(Modifier.height(12.dp))
        Canvas(
            Modifier.fillMaxWidth().height(178.dp)
                .pointerInput(last) { detectTapGestures { pick(it.x, size.width.toFloat()) } }
                .pointerInput(last) { detectHorizontalDragGestures(onDragStart = { pick(it.x, size.width.toFloat()) }) { p, _ -> p.consume(); pick(p.position.x, size.width.toFloat()) } }
                .semantics {
                    contentDescription = "Час прогноза"
                    stateDescription = hours[ahead.coerceAtMost(last)].let { "${f.clock(it.time)}, ${s.degrees(it.temp)}, ${words(it.code)}" }
                    progressBarRangeInfo = ProgressBarRangeInfo(ahead.toFloat(), 0f..last.toFloat(), last - 1)
                    setProgress { onAhead(it.roundToInt().coerceIn(0, last)); true }
                },
        ) {
            val lo = hours.minOf { it.temp }
            val hi = hours.maxOf { it.temp }.coerceAtLeast(lo + 3)
            val up = 66.dp.toPx()
            val down = size.height - 40.dp.toPx()
            val step = size.width / last
            // a smooth curve through every hour, without steps between them
            fun slope(i: Int) = (hours[(i + 1).coerceAtMost(last)].temp - hours[(i - 1).coerceAtLeast(0)].temp) / 6 / (hi - lo) * (up - down)
            fun p(i: Int) = Offset(i * step, down - (hours[i].temp - lo) / (hi - lo) * (down - up))
            val line = Path().apply {
                moveTo(p(0).x, p(0).y)
                for (i in 1..last) {
                    val a = p(i - 1)
                    val b = p(i)
                    cubicTo(a.x + step / 3, a.y + slope(i - 1), b.x - step / 3, b.y - slope(i), b.x, b.y)
                }
            }
            val floor = size.height - 22.dp.toPx()
            val fill = Path().apply { addPath(line); lineTo(size.width, floor); lineTo(0f, floor); close() }
            clipPathRound(floor) {
                drawPath(fill, Brush.verticalGradient(listOf(c.primary.copy(alpha = 0.38f), c.primary.copy(alpha = 0.04f)), up, floor))
                for (i in 0..last) if (hours[i].rain >= 0.05f) {
                    val tall = (6 + hours[i].rain.coerceAtMost(4f) * 11).dp.toPx()
                    drawRoundRect(Color(0xFF4FA3FF).copy(alpha = 0.75f), Offset(i * step - step * 0.32f, floor - tall), Size(step * 0.64f, tall), CornerRadius(step * 0.3f))
                }
            }
            drawPath(line, c.primary, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            for (i in 0..last step 6) {
                val left = (i * step).coerceIn(17.dp.toPx(), size.width - 17.dp.toPx())
                val icon = 30.dp.toPx()
                translate(left - icon / 2, 0f) { drawContext.withSize(Size(icon, icon)) { weather(kind(hours[i].code), hours[i].day, moon(hours[i].time), cloudInk(dark), moonInk(dark)) } }
                val deg = measure.measure(s.degrees(hours[i].temp), bold)
                drawText(deg, topLeft = Offset((left - deg.size.width / 2).coerceIn(0f, size.width - deg.size.width), 33.dp.toPx()))
                val t = measure.measure(if (i == 0) "Сейчас" else f.clock(hours[i].time), small)
                drawText(t, topLeft = Offset((left - t.size.width / 2).coerceIn(0f, size.width - t.size.width), size.height - t.size.height))
            }
            val i = x.toInt().coerceIn(0, last - 1)
            val part = (x - i).coerceIn(0f, 1f)
            val at = Offset(x.coerceIn(0f, last.toFloat()) * step, (1 - part).let { q ->
                q * q * q * p(i).y + 3 * q * q * part * (p(i).y + slope(i)) + 3 * q * part * part * (p(i + 1).y - slope(i + 1)) + part * part * part * p(i + 1).y
            })
            val dot = Offset(at.x.coerceIn(11.dp.toPx(), size.width - 11.dp.toPx()), at.y)
            drawLine(c.primary.copy(alpha = 0.35f), dot, Offset(dot.x, floor), 3.dp.toPx(), StrokeCap.Round)
            drawCircle(c.surfaceContainer, 11.dp.toPx(), dot)
            drawCircle(c.primary, 8.dp.toPx(), dot)
        }
    }
}

private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.clipPathRound(floor: Float, draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    val r = 14.dp.toPx()
    val shape = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, floor, CornerRadius(r))) }
    drawContext.canvas.save()
    drawContext.canvas.clipPath(shape)
    draw()
    drawContext.canvas.restore()
}

/** Lets a drawing that fills its scope be put into a part of a larger one. */
private inline fun androidx.compose.ui.graphics.drawscope.DrawContext.withSize(s: Size, draw: () -> Unit) {
    val old = size
    size = s
    draw()
    size = old
}

@Composable
private fun SoonCard(f: Forecast, time: Long) {
    val c = MaterialTheme.colorScheme
    Tile(Modifier.fillMaxWidth()) {
        Head(R.drawable.ic_umbrella, f.soonWords(time), if (f.soon.any { it >= 0.05f }) "Каждый столбик: 15 минут" else null)
        if (f.soon.any { it >= 0.05f }) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().height(64.dp), Arrangement.spacedBy(5.dp), Alignment.Bottom) {
                val top = f.soon.max().coerceAtLeast(0.6f)
                for (v in f.soon) {
                    Box(Modifier.weight(1f).height((10 + 54 * (v / top)).dp).clip(LocalForm.current.shape(9)).background(if (v >= 0.05f) c.primary else c.surfaceContainerHighest))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) {
                for (i in listOf(0, 1, 2, 3)) Text(f.clock(f.soonFrom + i * HOUR), color = c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WearCard(f: Forecast, s: Settings, time: Long, change: ((Settings) -> Settings) -> Unit) {
    val c = MaterialTheme.colorScheme
    val (main, more) = remember(f, s.comfort, s.fahrenheit, time) { wear(f, s, time) }
    Tile(Modifier.fillMaxWidth()) {
        Head(R.drawable.ic_shirt, main, if (s.comfort == 0f) "На ближайшие 10 часов" else "С поправкой на тебя: ${s.delta(s.comfort)}")
        if (more.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in more) Text(m, Modifier.clip(CircleShape).background(c.secondaryContainer).padding(horizontal = 16.dp, vertical = 10.dp), color = c.onSecondaryContainer, style = MaterialTheme.typography.titleSmall)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Как тебе в такой одежде?", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun move(by: Float) = change { it.copy(comfort = (it.comfort + by).coerceIn(-6f, 6f)) }
            BigButton("Мёрзну", Modifier.weight(1f), quiet = true) { move(-1f) }
            BigButton("Жарко", Modifier.weight(1f), quiet = true) { move(1f) }
            if (s.comfort != 0f) RoundButton(D.drawable.ic_refresh, "Сбросить поправку", Modifier.align(Alignment.CenterVertically)) { change { it.copy(comfort = 0f) } }
        }
    }
}

@Composable
private fun VoicesCard(f: Forecast, s: Settings, time: Long) {
    val c = MaterialTheme.colorScheme
    val days = f.voices.filter { f.dayOf(it.time) >= f.dayOf(time) }.take(5)
    if (days.isEmpty()) return
    val worst = days.maxBy { it.spread }
    val calm = worst.spread < 2.5f
    Tile(Modifier.fillMaxWidth()) {
        Head(R.drawable.ic_voices, if (calm) "Модели согласны" else "Модели спорят", if (calm) "Прогнозу на эти дни можно верить" else "Больше всего про ${f.dayName(worst.time, time).lowercase()}: разница ${s.delta(worst.spread).drop(1)}")
        Spacer(Modifier.height(12.dp))
        val lo = days.minOf { it.max.min() }
        val hi = days.maxOf { it.max.max() }.coerceAtLeast(lo + 4)
        val inks = listOf(c.primary, c.tertiary, c.onSurface)
        for (d in days) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) { contentDescription = Net.models.mapIndexed { i, m -> "${m.second} ${s.degrees(d.max[i])}" }.joinToString() },
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Text(if (f.dayOf(d.time) - f.dayOf(time) > 1) f.date(d.time).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.forLanguageTag("ru")).replaceFirstChar(Char::uppercase) else f.dayName(d.time, time), Modifier.width(74.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Canvas(Modifier.weight(1f).height(26.dp)) {
                    val r = 8.dp.toPx()
                    fun px(v: Float) = r + (v - lo) / (hi - lo) * (size.width - 2 * r)
                    drawRoundRect(c.surfaceContainerHighest, Offset(0f, center.y - 5.dp.toPx()), Size(size.width, 10.dp.toPx()), CornerRadius(5.dp.toPx()))
                    drawLine(c.primaryContainer, Offset(px(d.max.min()), center.y), Offset(px(d.max.max()), center.y), 18.dp.toPx(), StrokeCap.Round)
                    d.max.forEachIndexed { i, v -> drawCircle(inks[i], 6.dp.toPx(), Offset(px(v), center.y)) }
                }
                Text(if (d.spread < 0.5f) s.degrees(d.max.average().toFloat()) else "±" + s.delta(d.spread / 2).drop(1), Modifier.width(42.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.titleSmall, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
            }
        }
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(16.dp)) {
            Net.models.forEachIndexed { i, m ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(11.dp).clip(CircleShape).background(inks[i]))
                    Text(m.second, color = c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun Details(f: Forecast, s: Settings, h: Hour) {
    val gap = LocalForm.current.space(10)
    val left: List<@Composable (Modifier) -> Unit> = buildList {
        add { m -> Fact(m, "Ветер", s.speed(h.wind), "${side(h.from).replaceFirstChar(Char::uppercase)}, порывы ${s.speed(h.gust)}", R.drawable.ic_wind, turn = h.from + 180f) }
        add { m -> Fact(m, "Влажность", "${h.humidity}%", if (h.humidity < 35) "Сухо" else if (h.humidity <= 65) "Комфортно" else "Сыро", R.drawable.ic_drop, h.humidity / 100f) }
        add { m -> Fact(m, "УФ-индекс", "${h.uv.roundToInt()}", uvWords(h.uv), R.drawable.ic_sun, h.uv / 11) }
        add { m -> Fact(m, "Давление", s.weight(h.pressure), f.pressureTrend(h), R.drawable.ic_gauge) }
        if (h.sight >= 0) add { m -> Fact(m, "Видимость", if (h.sight >= 1000) "${(h.sight / 1000).roundToInt()} км" else "${h.sight.roundToInt()} м", if (h.sight >= 10000) "Далеко" else if (h.sight >= 3000) "Средне" else "Плохо", R.drawable.ic_eye) }
        f.air?.let { a -> add { m -> Fact(m, "Воздух сейчас", "${a.index}", "${airWords(a.index)}, PM2.5: ${a.fine.roundToInt()}", R.drawable.ic_air, a.index / 100f) } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (pair in left.chunked(2)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(gap)) { for (t in pair) t(Modifier.weight(1f).fillMaxHeight()) }
    }
}

private fun Forecast.pressureTrend(h: Hour): String {
    val later = hours.firstOrNull { it.time >= h.time + 6 * HOUR } ?: return "Без изменений"
    val d = later.pressure - h.pressure
    return if (d > 1.5f) "Растёт" else if (d < -1.5f) "Падает" else "Без изменений"
}

@Composable
private fun Fact(modifier: Modifier, title: String, value: String, text: String, icon: Int, level: Float? = null, turn: Float? = null) {
    val c = MaterialTheme.colorScheme
    val part by animateFloatAsState((level ?: 0f).coerceIn(0.04f, 1f), Motion.move(), label = "level")
    val angle by animateFloatAsState(turn ?: 0f, Motion.move(), label = "turn")
    Tile(modifier.semantics(mergeDescendants = true) {}, padding = PaddingValues(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (turn != null) {
                FigureBox("cookie", c.primaryContainer, Modifier.size(40.dp)) { Glyph(D.drawable.ic_arrow_upward, Modifier.rotate(angle), c.onPrimaryContainer, 22.dp) }
            } else {
                Badge(icon, size = 40.dp)
            }
            Text(title, color = c.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(10.dp))
        Text(value, style = MaterialTheme.typography.headlineLarge, maxLines = 1)
        Text(text, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (level != null) {
            Spacer(Modifier.weight(1f).heightIn(min = 10.dp))
            Box(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(c.surfaceContainerHighest)) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(CircleShape).background(c.primary)) }
        }
    }
}

@Composable
private fun SunCard(f: Forecast, time: Long) {
    val c = MaterialTheme.colorScheme
    val d = f.day(time) ?: return
    val phase = moon(time)
    Tile(Modifier.fillMaxWidth()) {
        if (d.light in 1 until DAY) {
            val past = f.day(time - DAY)
            val diff = if (past != null) (d.light - past.light) / 60 else 0
            Head(R.drawable.ic_sun, "Световой день ${span(d.light)}", if (diff == 0L) "Как вчера" else "На ${abs(diff)} мин ${if (diff > 0) "длиннее" else "короче"}, чем вчера")
            Spacer(Modifier.height(10.dp))
            val part = ((time - d.sunrise).toFloat() / d.light)
            Canvas(Modifier.fillMaxWidth().height(96.dp)) {
                val r = 13.dp.toPx()
                val base = size.height - 6.dp.toPx()
                fun at(k: Float) = Offset(center.x - cos(k * PI).toFloat() * (size.width / 2 - r), base - sin(k * PI).toFloat() * (base - r * 1.2f))
                val arc = Path().apply { moveTo(at(0f).x, at(0f).y); for (i in 1..60) at(i / 60f).let { lineTo(it.x, it.y) } }
                drawPath(arc, c.surfaceContainerHighest, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
                if (part > 0) {
                    val done = Path().apply { moveTo(at(0f).x, at(0f).y); for (i in 1..60) at(i / 60f * part.coerceAtMost(1f)).let { lineTo(it.x, it.y) } }
                    drawPath(done, c.primary, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
                }
                if (part in 0f..1f) {
                    drawCircle(c.surfaceContainer, r + 3.dp.toPx(), at(part))
                    drawCircle(Color(0xFFFFC64D), r, at(part))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) {
                Text("Восход ${f.clock(d.sunrise)}", style = MaterialTheme.typography.titleSmall)
                Text("Закат ${f.clock(d.sunset)}", style = MaterialTheme.typography.titleSmall)
            }
        } else {
            Head(R.drawable.ic_sun, if (f.at(time).day) "Полярный день" else "Полярная ночь", "Солнце сегодня не пересекает горизонт")
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().clip(LocalForm.current.shape(20)).background(c.surfaceContainerHigh).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            WeatherIcon(0, false, 40.dp, phase = phase)
            Text(moonWords(phase), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("${((1 - cos(phase * 2 * PI)) * 50).roundToInt()}% света", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
