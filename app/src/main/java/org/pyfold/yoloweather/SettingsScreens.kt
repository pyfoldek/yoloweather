package org.pyfold.yoloweather

import org.pyfold.yoloweather.design.DesignGroup
import org.pyfold.yoloweather.design.slab
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.pyfold.yoloweather.design.*
import java.net.URI
import org.pyfold.yoloweather.design.R as D

private typealias Change = ((Settings) -> Settings) -> Unit

private val seeds = listOf(0xFF6750A4, 0xFF2F6FE4, 0xFF00897B, 0xFF3E8E41, 0xFFB58A00, 0xFFD8572A, 0xFFC2185B, 0xFF777777)

@Composable
fun SettingsScreens(at: String, ui: Ui, change: Change, doors: Doors, clearLog: () -> Unit, back: () -> Unit, open: (String) -> Unit) {
    when (at) {
        "look" -> LookScreen(ui, change, doors, back)
        "cards" -> CardsScreen(ui.settings, change, back)
        "privacy" -> PrivacyScreen(ui, change, back, open)
        "sent" -> SentScreen(ui, clearLog, back)
        "units" -> UnitsScreen(ui.settings, change, back)
        "about" -> AboutScreen(doors, back)
        else -> SettingsScreen(ui, doors, back, open)
    }
}

@Composable
fun SettingsScreen(ui: Ui, doors: Doors, back: () -> Unit, open: (String) -> Unit) = Page("Настройки", back) {
    item {
        Group {
            Line("Вид", text = "Цвет, форма, живое небо, значок", icon = D.drawable.ic_palette, onClick = { open("look") })
            Line("Главный экран и планы", text = "Какие карточки и в каком порядке", icon = D.drawable.ic_category, onClick = { open("cards") })
            Line("Единицы", text = "Градусы, ветер, давление", icon = R.drawable.ic_thermo, onClick = { open("units") })
        }
    }
    item {
        Group {
            Line("Приватность", text = "Приманки, округление, журнал сети", icon = D.drawable.ic_shield, onClick = { open("privacy") })
            Toggle("Предупреждения", ui.settings.alerts, "Осадки, заморозки, гроза и ветер", R.drawable.ic_bell, doors::alerts)
        }
    }
    item { Group { Line("О приложении", text = "Версия ${BuildConfig.VERSION_NAME}", icon = D.drawable.ic_info, onClick = { open("about") }) } }
}

@Composable
private fun Choice(list: List<Pair<String, String>>, chosen: String, pick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { for ((k, t) in list) Chip(t, chosen == k) { pick(k) } }
}

@Composable
fun LookScreen(ui: Ui, change: Change, doors: Doors, back: () -> Unit) {
    val l = ui.settings.look
    val c = MaterialTheme.colorScheme
    fun set(f: (Look) -> Look) = change { it.copy(look = f(it.look)) }
    Page("Вид", back) {
        item { DesignGroup() }
        item {
            Group(title = "Цвет") {
                Choice(listOf("own" to "Свой", "weather" to "По погоде", "wallpaper" to "Из обоев"), l.source) { v -> set { it.copy(source = v) } }
                if (l.source == "own") Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
                    for (seed in seeds) {
                        val on = l.seed == seed.toInt()
                        FigureBox(if (on) l.figure else "circle", scheme(Color(seed), true, false).primary, Modifier.size(58.dp), label = "Цвет", onClick = { set { it.copy(seed = seed.toInt()) } }) {
                            if (on) Glyph(D.drawable.ic_check, tint = Color.Black)
                        }
                    }
                }
                if (l.source == "weather") Text("Мороз синит, жара рыжит, дождь уводит в бирюзу.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            Group(title = "Тема") {
                Choice(listOf("system" to "Как в системе", "dark" to "Тёмная", "light" to "Светлая"), l.theme) { v -> set { it.copy(theme = v) } }
                Toggle("Чёрный фон", l.amoled, "В тёмной теме, бережёт AMOLED", D.drawable.ic_contrast) { v -> set { it.copy(amoled = v) } }
            }
        }
        item {
            Group(title = "Небо") {
                Toggle("Живое небо", l.alive, "Облака плывут, дождь идёт. Без него экономнее", R.drawable.ic_wind) { v -> set { it.copy(alive = v) } }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
                    for ((k, t) in Figures.names) FigureBox(k, if (l.figure == k) Color(0xFFFFC64D) else c.surfaceContainerHighest, Modifier.size(64.dp), label = "Солнце: $t", onClick = { set { it.copy(figure = k) } }) { if (l.figure == k) Glyph(D.drawable.ic_check, tint = Color(0xFF402D00)) }
                }
            }
        }
        item {
            Group(title = "Форма") {
                Scale("Скругление", D.drawable.ic_rounded_corner, l.corners, 0.4f..1.5f) { v -> set { it.copy(corners = v) } }
                Scale("Простор", D.drawable.ic_density_medium, l.density, 0.7f..1.4f) { v -> set { it.copy(density = v) } }
            }
        }
        item {
            Group(title = "Значок приложения") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp)) {
                    for ((k, color) in Doors.icons) FigureBox("square", Color(color), Modifier.size(66.dp), label = "Значок", onClick = { doors.icon(k) }) { WeatherIcon(2, true, 42.dp) }
                }
            }
        }
    }
}

@Composable
private fun Scale(title: String, icon: Int, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    var now by remember(value) { mutableFloatStateOf(value) }
    Line(title, icon = icon) { Text("${Math.round(now * 100)}%", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium) }
    Slider(now, { now = it }, Modifier.padding(horizontal = 20.dp), valueRange = range, onValueChangeFinished = { onChange(now) })
}

@Composable
fun CardsScreen(s: Settings, change: Change, back: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Page("Главный экран", back) {
        item {
            Group(title = "Карточки") {
                val cards = s.look.cards
                for (k in cards + (Cards.names.keys - cards.toSet())) {
                    val on = k in cards
                    fun set(f: (List<String>) -> List<String>) = change { it.copy(look = it.look.copy(cards = f(it.look.cards))) }
                    Line(Cards.names[k].orEmpty(), text = if (on) null else "Скрыто", onClick = { set { if (on) it - k else it + k } }) {
                        if (on && cards.first() != k) RoundButton(D.drawable.ic_arrow_upward, "Выше: ${Cards.names[k]}", color = c.surfaceContainerHighest) { set { it.lift(k) } }
                        Glyph(if (on) D.drawable.ic_check else D.drawable.ic_add, tint = c.primary)
                    }
                }
            }
        }
        item {
            Group(title = "Планы") {
                for (p in Plans.all) Toggle(p.title, p.id in s.plans, icon = p.icon) { on -> change { it.copy(plans = if (on) it.plans + p.id else it.plans - p.id) } }
            }
        }
    }
}

@Composable
fun UnitsScreen(s: Settings, change: Change, back: () -> Unit) = Page("Единицы", back) {
    item { Group(title = "Температура") { Choice(listOf("c" to "Цельсий", "f" to "Фаренгейт"), if (s.fahrenheit) "f" else "c") { v -> change { it.copy(fahrenheit = v == "f") } } } }
    item { Group(title = "Ветер") { Choice(listOf("ms" to "м/с", "kmh" to "км/ч", "mph" to "миль/ч"), s.wind) { v -> change { it.copy(wind = v) } } } }
    item { Group(title = "Давление") { Choice(listOf("mm" to "мм рт. ст.", "hpa" to "гПа"), if (s.hpa) "hpa" else "mm") { v -> change { it.copy(hpa = v == "hpa") } } } }
}

@Composable
fun PrivacyScreen(ui: Ui, change: Change, back: () -> Unit, open: (String) -> Unit) {
    val s = ui.settings
    val c = MaterialTheme.colorScheme
    Page("Приватность", back) {
        item {
            Group(title = "Что видит сервер погоды") {
                val crowd = remember(s.place, s.grid, s.decoys, s.salt) { s.place?.let { Net.crowd(it, s) } }
                Text(
                    if (crowd == null) "Пока ничего: место не выбрано."
                    else if (s.decoys == 0) "Одну точку, округлённую до ${gridWords(s.grid)}."
                    else "${crowd.points.size} ${plural(crowd.points.size, "точка", "точки", "точек")} вместе. Какая из них твоя, знает только телефон.",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium,
                )
                if (crowd != null) FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                    crowd.points.forEachIndexed { i, p ->
                        val mine = i == crowd.real
                        Text("%.2f, %.2f".format(java.util.Locale.US, p.first, p.second), Modifier.slab(CircleShape, if (mine) c.primary else c.surfaceContainerHighest).padding(horizontal = 14.dp, vertical = 9.dp), color = if (mine) c.onPrimary else c.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        item {
            Group(title = "Приманки") {
                Choice(listOf("0" to "Нет", "1" to "1", "3" to "3", "5" to "5"), "${s.decoys}") { v -> change { it.copy(decoys = v.toInt()) } }
                Text("Чужие города, погода в которых спрашивается вместе с твоим. Тратят немного трафика.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            Group(title = "Округление места") {
                Choice(listOf("0.01" to "1 км", "0.1" to "11 км", "0.25" to "28 км"), "${s.grid}") { v -> change { it.copy(grid = v.toDouble()) } }
                Text("В горах и у моря большое округление заметно портит прогноз.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            Group {
                Line("Журнал сети", text = "Каждый запрос, который ушёл с телефона", icon = D.drawable.ic_public, onClick = { open("sent") })
                Toggle("Скрыть в списке приложений", s.secure, "Запрещает и снимки экрана", D.drawable.ic_visibility_off) { v -> change { it.copy(secure = v) } }
            }
        }
        item { Text("Чего приложение скрыть не может: сервер видит IP-адрес, по нему примерно понятен город или провайдер. Помогает VPN.", Modifier.padding(horizontal = 16.dp), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
    }
}

private fun gridWords(g: Double) = if (g < 0.05) "1 км" else if (g < 0.2) "11 км" else "28 км"

@Composable
fun SentScreen(ui: Ui, clear: () -> Unit, back: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Page("Журнал сети", back, { if (ui.log.isNotEmpty()) RoundButton(D.drawable.ic_delete, "Очистить журнал", onClick = clear) }) {
        if (ui.log.isEmpty()) item { Tile(Modifier.fillMaxWidth()) { Text("Запросов ещё не было.", color = c.onSurfaceVariant) } }
        items(ui.log.size) { i ->
            val s = ui.log[i]
            val u = remember(s.url) { URI(s.url) }
            Tile(Modifier.fillMaxWidth()) {
                val what = when { "air" in u.host -> "Воздух"; "geocoding" in u.host -> "Поиск места"; "models=" in s.url -> "Спор моделей"; else -> "Погода" }
                Head(if (s.ok) D.drawable.ic_public else D.drawable.ic_warning, what, java.text.SimpleDateFormat("d MMM, H:mm", java.util.Locale.forLanguageTag("ru")).format(java.util.Date(s.at * 1000)) + if (s.ok) ", ${(s.bytes + 512) / 1024} КБ" else ", без ответа")
                Spacer(Modifier.height(10.dp))
                Text(u.host + "\n" + u.query.split('&').filter { it.startsWith("lat") || it.startsWith("lon") || it.startsWith("name") }.joinToString("\n"), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun AboutScreen(doors: Doors, back: () -> Unit) = Page("О приложении", back) {
    item {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(112.dp).slab(LocalForm.current.shape(36), Color(0xFF4F378B)), Alignment.Center) { WeatherIcon(2, true, 76.dp) }
            Text("YoloWeather", style = MaterialTheme.typography.headlineSmall)
            Text(BuildConfig.VERSION_NAME, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    item {
        Group {
            Line("Без аккаунта и аналитики", text = "Настройки и прогноз лежат только в телефоне", icon = D.drawable.ic_lock)
            Line("Только примерное место", text = "Точную геолокацию приложение даже не может запросить", icon = R.drawable.ic_locate)
            Line("Погода: Open-Meteo", text = "Данные под лицензией CC BY 4.0, для некоммерческого использования", icon = D.drawable.ic_public, onClick = { doors.web("https://open-meteo.com") })
        }
    }
    item {
        Text("Осадки по 15 минут точнее всего в Центральной Европе и Северной Америке. В других местах они рассчитаны из почасового прогноза.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
