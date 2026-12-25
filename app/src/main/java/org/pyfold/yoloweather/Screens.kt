package org.pyfold.yoloweather

import org.pyfold.yoloweather.design.DockPaint
import org.pyfold.yoloweather.design.slab
import org.pyfold.yoloweather.design.Wall
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.pyfold.yoloweather.design.*
import org.pyfold.yoloweather.design.R as D

enum class Tab(val title: String, val icon: Int) {
    HOME("Сейчас", R.drawable.ic_sun),
    DAYS("Дни", R.drawable.ic_days),
    PLANS("Планы", R.drawable.ic_walk),
    PLACES("Места", R.drawable.ic_place),
}

@Composable
fun Screens(ui: Ui, model: Model, doors: Doors) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf("") }
    LaunchedEffect(ui.message) {
        if (ui.message.isNotEmpty()) {
            said = ui.message
            delay(3500)
            model.say("")
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            model.tick()
        }
    }
    LaunchedEffect(tab) { if (tab == Tab.PLACES) model.refresh(every = true) }
    BackHandler(page != null || tab != Tab.HOME) { if (page != null) page = if (page == "settings") null else "settings" else tab = Tab.HOME }
    Frame {
        AnimatedContent(
            page ?: tab.name,
            transitionSpec = { (fadeIn(Motion.fade()) + scaleIn(Motion.move(), 0.96f)) togetherWith fadeOut(Motion.fade()) },
            label = "screen",
        ) { at ->
            when (at) {
                "HOME" -> HomeScreen(ui, { model.refresh(force = true) }, { page = "settings" }, { tab = Tab.PLACES }, model::change)
                "DAYS" -> DaysScreen(ui)
                "PLANS" -> PlansScreen(ui)
                "PLACES" -> PlacesScreen(ui, model::find, model::findOnline, doors::locate, { model.add(it); tab = Tab.HOME }, model::change) { tab = Tab.HOME }
                else -> SettingsScreens(at, ui, model::change, doors, model::clearLog, { page = if (at == "settings") null else "settings" }) { page = it }
            }
        }
        AnimatedVisibility(page == null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(Motion.move()) { it }, exit = slideOutVertically(Motion.move()) { it }) { Dock(tab) { tab = it } }
        AnimatedVisibility(
            ui.message.isNotEmpty(), Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
            enter = slideInVertically(Motion.move()) { -it * 2 } + fadeIn(), exit = scaleOut(Motion.move(), 0.9f) + fadeOut(),
        ) {
            Box(Modifier.slab(LocalForm.current.shape(24), MaterialTheme.colorScheme.inverseSurface).padding(horizontal = 22.dp, vertical = 16.dp)) {
                Text(said, color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
fun Frame(content: @Composable BoxScope.() -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), content = content)
    }
}

/** The floating bar: the tab in use opens up to show its name. */
@Composable
fun Dock(tab: Tab, onTab: (Tab) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.navigationBarsPadding().padding(bottom = 12.dp).slab(CircleShape, DockPaint.back).padding(7.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        for (t in Tab.entries) {
            val on = t == tab
            val source = remember { MutableInteractionSource() }
            val back by animateColorAsState(if (on) DockPaint.chosen else DockPaint.rest, Motion.fade(), label = "back")
            val ink by animateColorAsState(DockPaint.ink(on), Motion.fade(), label = "ink")
            Row(
                Modifier.springy(source, 0.92f).slab(CircleShape, back)
                    .clickable(source, null, role = Role.Tab) { onTab(t) }.semantics { contentDescription = t.title }
                    .height(56.dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(t.icon, tint = ink, size = 26.dp)
                AnimatedVisibility(on, enter = expandHorizontally(Motion.move()) + fadeIn(), exit = shrinkHorizontally(Motion.move()) + fadeOut()) {
                    Text(t.title, Modifier.padding(start = 9.dp), color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/** A list under a large title. */
@Composable
fun Page(title: String, back: (() -> Unit)? = null, actions: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) = Wall(title) {
    val bars = WindowInsets.safeDrawing.asPaddingValues()
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(12.dp, bars.calculateTopPadding() + 8.dp, 12.dp, bars.calculateBottomPadding() + if (back == null) 104.dp else 20.dp),
        verticalArrangement = Arrangement.spacedBy(LocalForm.current.space(10)),
    ) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (back != null) RoundButton(D.drawable.ic_arrow_back, "Назад", onClick = back)
                Text(title, Modifier.weight(1f).padding(start = if (back == null) 10.dp else 0.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                actions()
            }
        }
        content()
    }
}

@Composable
private fun Nothing(text: String) = Tile(Modifier.fillMaxWidth()) { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
fun DaysScreen(ui: Ui, first: Long? = null) {
    val f = ui.forecast
    val s = ui.settings
    var open by remember { mutableStateOf(first) }
    Page("Дни") {
        if (f == null) {
            item { Nothing("Сначала выбери место, и здесь появится прогноз на 10 дней.") }
            return@Page
        }
        val days = f.ahead(ui.time)
        if (days.isEmpty()) return@Page
        val lo = days.minOf { it.min }
        val hi = days.maxOf { it.max }
        items(days, key = { it.time }) { d ->
            val c = MaterialTheme.colorScheme
            val shown = open == d.time
            Tile(Modifier.fillMaxWidth(), if (shown) c.surfaceContainerHigh else c.surfaceContainer, padding = PaddingValues(horizontal = 16.dp, vertical = LocalForm.current.space(13)), onClick = { open = if (shown) null else d.time }) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    WeatherIcon(d.code, true, 46.dp)
                    Column(Modifier.weight(1f)) {
                        Text(f.dayName(d.time, ui.time), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(f.dateName(d.time) + if (d.chance >= 20) ", ${d.chance}%" else "", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(s.degrees(d.min), Modifier.width(40.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
                    Canvas(Modifier.width(48.dp).height(12.dp)) {
                        val r = CornerRadius(size.height / 2)
                        drawRoundRect(c.surfaceContainerHighest, cornerRadius = r)
                        val a = (d.min - lo) / (hi - lo).coerceAtLeast(1f) * size.width
                        val b = ((d.max - lo) / (hi - lo).coerceAtLeast(1f) * size.width).coerceAtLeast(a + size.height).coerceAtMost(size.width)
                        // the colours belong to temperatures, so days can be compared at a glance
                        drawRoundRect(Brush.horizontalGradient(listOf(heat(d.min), heat(d.max)), a, b), Offset(a.coerceAtMost(b - size.height), 0f), Size(b - a.coerceAtMost(b - size.height), size.height), r)
                    }
                    Text(s.degrees(d.max), Modifier.width(40.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
                AnimatedVisibility(shown, enter = expandVertically(Motion.move()) + fadeIn(), exit = shrinkVertically(Motion.move()) + fadeOut()) { DayMore(f, s, d) }
            }
        }
    }
}

fun heat(t: Float): Color {
    val stops = listOf(-25f to Color(0xFF7B61FF), -8f to Color(0xFF4F8DFF), 3f to Color(0xFF3FC1E0), 13f to Color(0xFF5CC98A), 21f to Color(0xFFF2C14E), 29f to Color(0xFFF08A3C), 38f to Color(0xFFE0455A))
    if (t <= stops.first().first) return stops.first().second
    val i = stops.indexOfFirst { it.first >= t }
    if (i < 0) return stops.last().second
    val (a, x) = stops[i - 1]
    val (b, y) = stops[i]
    return androidx.compose.ui.graphics.lerp(x, y, (t - a) / (b - a))
}

@Composable
private fun DayMore(f: Forecast, s: Settings, d: Day) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
        Text(
            listOfNotNull(
                words(d.code), if (d.rain >= 0.1f) "осадки %.1f мм".format(d.rain).replace('.', ',') else null, "ветер до ${s.speed(d.wind)}",
                if (d.uv >= 3) "УФ до ${Math.round(d.uv)}" else null, if (d.light in 1 until DAY) "солнце ${f.clock(d.sunrise)}–${f.clock(d.sunset)}" else null,
            ).joinToString(", "),
            color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
            for (h in f.hours.filter { f.dayOf(it.time) == f.dayOf(d.time) && f.hourOf(it.time) % 2 == 0 }) {
                Column(Modifier.slab(LocalForm.current.shape(20), c.surfaceContainerHighest).padding(horizontal = 11.dp, vertical = 11.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
                    Text(f.clock(h.time), color = c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    WeatherIcon(h.code, h.day, 32.dp, phase = moon(h.time))
                    Text(s.degrees(h.temp), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
fun PlansScreen(ui: Ui) {
    val f = ui.forecast
    val s = ui.settings
    val found = remember(f, ui.time, s.plans, s.comfort) {
        if (f == null) emptyList() else Plans.all.filter { it.id in s.plans }.map { it to Plans.best(it, f, ui.time, s.comfort) }.sortedByDescending { it.second.second?.score ?: 0f }
    }
    Page("Лучшее время") {
        if (f == null) item { Nothing("Сначала выбери место: лучшее время считается по его погоде.") }
        else if (found.isEmpty()) item { Nothing("Все занятия скрыты. Вернуть их можно в настройках, в разделе «Планы».") }
        items(found, key = { it.first.id }) { (p, r) ->
            val (scores, w) = r
            if (f == null || w == null) return@items
            val c = MaterialTheme.colorScheme
            val good = w.score >= 0.25f
            Tile(Modifier.fillMaxWidth().animateItem()) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Badge(p.icon, size = 52.dp, color = if (good) c.primaryContainer else c.surfaceContainerHighest, ink = if (good) c.onPrimaryContainer else c.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text(p.title, color = c.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
                        Text(if (good) "${f.dayName(w.from, ui.time)}, ${f.clock(w.from)}–${f.clock(w.to)}" else "Лучше отложить", style = MaterialTheme.typography.titleLarge)
                        Text(if (good) Plans.verdict(w.score) + if (w.score < 0.75f && w.reason.isNotEmpty()) ", мешает: ${w.reason}" else "" else "Два дня мешает: ${w.reason}", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (good) {
                    Spacer(Modifier.height(14.dp))
                    Canvas(Modifier.fillMaxWidth().height(30.dp)) {
                        val step = size.width / scores.size
                        scores.forEachIndexed { i, v ->
                            val tall = size.height * (0.2f + 0.8f * v)
                            val time = f.hours.first { it.time > ui.time - HOUR }.time + i * HOUR
                            drawRoundRect(if (time in w.from until w.to) c.primary else c.primary.copy(alpha = 0.16f + 0.2f * v), Offset(i * step + step * 0.14f, size.height - tall), Size(step * 0.72f, tall), CornerRadius(step * 0.36f))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 5.dp), Arrangement.SpaceBetween) { for (t in listOf("Сейчас", "Через сутки", "Через двое")) Text(t, color = c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }
}

@Composable
fun PlacesScreen(ui: Ui, find: (String) -> Unit, online: (String) -> Unit, locate: () -> Unit, add: (Place) -> Unit, change: ((Settings) -> Settings) -> Unit, done: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var edit by remember { mutableStateOf(false) }
    val s = ui.settings
    val c = MaterialTheme.colorScheme
    Page("Места", actions = { if (s.places.isNotEmpty() && text.isEmpty()) RoundButton(if (edit) D.drawable.ic_check else D.drawable.ic_edit, if (edit) "Готово" else "Изменить список") { edit = !edit } }) {
        item(key = "field") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(text, "Город или координаты", Modifier.weight(1f), D.drawable.ic_search) { text = it; find(it) }
                if (text.isEmpty()) RoundButton(R.drawable.ic_locate, "Моё место", color = c.primaryContainer, onClick = locate) else RoundButton(D.drawable.ic_close, "Очистить") { text = ""; find("") }
            }
        }
        if (text.isNotBlank()) {
            val point = coordinates(text)
            if (point != null || ui.found.isNotEmpty()) item(key = "found") {
                Group {
                    if (point != null) Line("Точка на карте", text = "${point.first}, ${point.second}", icon = R.drawable.ic_place, onClick = { add(Place("p:$text", "Моя точка", text.trim(), point.first, point.second)); text = "" })
                    for (p in ui.found) Line(p.name, text = p.region, icon = R.drawable.ic_place, onClick = { add(p); text = "" })
                }
            }
            if (point == null) item(key = "online") {
                BigButton(if (ui.searching) "Ищу" else "Искать в сети", Modifier.fillMaxWidth(), D.drawable.ic_public, quiet = ui.found.isNotEmpty(), enabled = !ui.searching && text.trim().length > 1) { online(text) }
            }
            item(key = "note") { Text("Крупные города ищутся прямо на телефоне. При поиске в сети слово увидит сервер Open-Meteo.", Modifier.padding(horizontal = 14.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        } else {
            if (s.places.isEmpty()) item { Nothing("Найди город или нажми на круглую кнопку, чтобы взять примерное место с телефона.") }
            items(s.places, key = { it.id }) { p ->
                val f = ui.forecasts[p.id]
                val h = f?.at(ui.time)
                Box(Modifier.animateItem().fillMaxWidth()) {
                    val (a, b) = if (h != null) skyColors(kind(h.code), h.day, false) else c.surfaceContainerHighest.let { Color(0xFF45566F) to Color(0xFF66788F) }
                    val source = remember { MutableInteractionSource() }
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        Row(
                            Modifier.fillMaxWidth().springy(source).clip(LocalForm.current.shape(30)).background(Brush.horizontalGradient(listOf(a, b)))
                                .clickable(source, null, role = Role.Button) { change { it.copy(chosen = p.id) }; done() }
                                .heightIn(min = LocalForm.current.space(96)).padding(horizontal = 18.dp, vertical = 14.dp),
                            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                        ) {
                            if (h != null) Canvas(Modifier.size(52.dp)) { weather(kind(h.code), h.day, moon(h.time), Color.White.copy(alpha = 0.85f)) } else Glyph(R.drawable.ic_place, tint = Color.White, size = 36.dp)
                            Column(Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(p.name, Modifier.weight(1f, false), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (p.id == s.place?.id) Glyph(D.drawable.ic_check, tint = Color.White, size = 20.dp)
                                }
                                Text(if (h != null) "${f.clock(ui.time)}, ${words(h.code, h.day).lowercase()}" else p.region, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (edit) {
                                RoundButton(D.drawable.ic_arrow_upward, "Выше: ${p.name}", color = Color.White.copy(alpha = 0.2f)) { change { it.copy(places = it.places.lift(p)) } }
                                RoundButton(D.drawable.ic_delete, "Удалить: ${p.name}", color = Color.White.copy(alpha = 0.2f)) { change { it.copy(places = it.places - p) } }
                            } else if (h != null) {
                                Text(s.degrees(h.temp), style = MaterialTheme.typography.displaySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun <T> List<T>.lift(x: T): List<T> {
    val i = indexOf(x)
    return if (i < 1) this else toMutableList().apply { removeAt(i); add(i - 1, x) }
}

/** "55.75, 37.62", also with a decimal comma when a space divides the numbers. */
fun coordinates(text: String): Pair<Double, Double>? {
    val m = Regex("""^\s*(-?\d{1,2}(?:[.,]\d+)?)(?:\s*[,;]\s+|\s+|[,;](?=-?\d{1,3}\.))(-?\d{1,3}(?:[.,]\d+)?)\s*$""").find(text) ?: return null
    val (lat, lon) = m.destructured.toList().map { it.replace(',', '.').toDouble() }
    return if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
}
