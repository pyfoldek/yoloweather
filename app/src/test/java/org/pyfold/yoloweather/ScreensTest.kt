package org.pyfold.yoloweather

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild
import java.io.File
import kotlin.math.PI
import kotlin.math.cos

/** Draws the screens to `build/screens`, to look at them without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "ru-rRU-w411dp-h891dp-night-420dpi")
abstract class Shots {
    @get:Rule
    val rule = createComposeRule()
    private val real = Build.FINGERPRINT

    @Before fun before() = ShadowBuild.setFingerprint("screens")
    @After fun after() = ShadowBuild.setFingerprint(real)

    protected val doors = object : Doors {
        override fun locate() = Unit
        override fun alerts(on: Boolean) = Unit
        override fun web(url: String) = Unit
        override fun icon(name: String) = Unit
    }

    private val midnight = 1781816400L // 19 June 2026 in Moscow
    protected fun made(code: Int = 2, warm: Float = 21f, at: Int = 14, wet: Boolean = false): Pair<Forecast, Long> {
        val time = midnight + at * HOUR + 600
        val codes = listOf(code, code, 3, 61, 1, 0, 2, 80, 95, 3)
        val hours = List(11 * 24) { i ->
            val d = i / 24 - 1
            val h = i % 24
            val c = if (d <= 0) code else codes[d % 10]
            val t = warm + d * 0.8f - 6 * cos((h - 3) * PI / 12).toFloat() + if (d < 0) -3 else 0
            val r = if (kind(c) in setOf(Kind.RAIN, Kind.STORM, Kind.SNOW)) (if (h % 5 < 3) 1.4f else 0.2f) else if (d == 0 && h in 18..20) 0.8f else 0f
            Hour(midnight + (i - 24) * HOUR, t, t - 1.5f, if (r > 0 && kind(c) == Kind.PARTLY) 61 else c, h in 4..20, r, if (r > 0) 75 else 5, 3 + h % 4f, 230, 8f, 58, if (h in 10..15) 5.2f else 0.5f, if (kind(c) == Kind.CLEAR) 5 else 45, 1009 + i * 0.2f, 18000f)
        }
        val days = List(11) { i ->
            val part = hours.subList(i * 24, i * 24 + 24)
            val m = midnight + (i - 1) * DAY
            Day(m, codes[(i + 9) % 10].let { if (i <= 1) code else it }, part.maxOf { it.temp }, part.minOf { it.temp }, m + 13440 - i * 20, m + 76680 + i * 30, 5.4f, part.sumOf { it.rain.toDouble() }.toFloat(), part.maxOf { it.chance }, 6f)
        }
        val voices = List(6) { i -> days[i + 1].max.let { Voices(days[i + 1].time, listOf(it, it - 0.4f - i * 0.7f, it + i * 0.5f), listOf(0f, 0f, 1f)) } }
        val now = hours[24 + at].copy(time = time - 600)
        return Forecast(time - 300, 10800, now, hours, days, time - 600, if (wet) listOf(0f, 0f, 0.2f, 0.7f, 1.4f, 1.1f, 0.5f, 0.2f, 0f, 0f, 0f, 0f) else List(12) { 0f }, voices, Air(34, 9f, 18f)) to time
    }

    private val town = Cities.search("Казань").first()
    protected fun ui(f: Pair<Forecast, Long> = made(), look: Look = Look()): Ui {
        val other = listOf("Санкт-Петербург" to made(61, 13f), "Батуми" to made(0, 27f), "Якутск" to made(73, -22f, 23)).map { (n, w) -> Cities.search(n).first() to w.first }
        return Ui(Settings(listOf(town) + other.map { it.first }, town.id, look, salt = 5), mapOf(town.id to f.first) + other.associate { it.first.id to it.second }, time = f.second)
    }

    protected fun shoot(name: String, ui: Ui = ui(), dark: Boolean = true, tab: Tab? = null, scroll: Int = 0, content: @Composable (Ui) -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            LookTheme(ui, dark) {
                Frame {
                    content(ui)
                    if (tab != null) Box(Modifier.align(Alignment.BottomCenter)) { Dock(tab) {} }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        if (scroll > 0) {
            rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex)).onFirst().performScrollToIndex(scroll)
            rule.mainClock.advanceTimeBy(1500)
        }
        val view = (rule.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(b)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Composable protected fun Home(u: Ui, start: Int = 0) = HomeScreen(u, {}, {}, {}, {}, start)
}

class HomeShots : Shots() {
    @Test fun day() = shoot("01-home", tab = Tab.HOME) { Home(it) }
    @Test fun below() = shoot("02-home-below", ui(made(wet = true)), tab = Tab.HOME, scroll = 2) { Home(it) }
    @Test fun lower() = shoot("03-home-lower", tab = Tab.HOME, scroll = 5) { Home(it) }
    @Test fun rain() = shoot("04-rain", ui(made(63, 12f, wet = true), Look(source = "weather")), tab = Tab.HOME) { Home(it) }
    @Test fun snow() = shoot("05-snow", ui(made(73, -9f, 22), Look(source = "weather", amoled = true)), tab = Tab.HOME) { Home(it) }
    @Test fun night() = shoot("06-night", ui(made(0, 16f, 23)), tab = Tab.HOME) { Home(it) }
    @Test fun moved() = shoot("07-moved", tab = Tab.HOME) { Home(it, 7) }
}

class OtherShots : Shots() {
    @Test fun light() = shoot("08-light", ui(made(0, 25f), Look(seed = 0xFF00897B.toInt(), figure = "flower")), false, Tab.HOME) { Home(it) }
    @Test fun lightBelow() = shoot("09-light-below", ui(made(0, 25f), Look(seed = 0xFFD8572A.toInt())), false, Tab.HOME, 2) { Home(it) }
    @Test fun empty() = shoot("10-empty", Ui(), tab = Tab.HOME) { Home(it) }
    @Test fun days() = shoot("11-days", tab = Tab.DAYS) { DaysScreen(it, it.forecast!!.ahead(it.time)[1].time) }
    @Test fun plans() = shoot("12-plans", tab = Tab.PLANS) { PlansScreen(it) }
    @Test fun places() = shoot("13-places", tab = Tab.PLACES) { PlacesScreen(it, {}, {}, {}, {}, {}, {}) }
}

class SettingsShots : Shots() {
    @Test fun settings() = shoot("14-settings") { SettingsScreen(it, doors, {}, {}) }
    @Test fun look() = shoot("15-look") { LookScreen(it, {}, doors, {}) }
    @Test fun privacy() = shoot("16-privacy") { PrivacyScreen(it, {}, {}, {}) }
    @Test fun cards() = shoot("17-cards") { CardsScreen(it.settings, {}, {}) }
    @Test fun sent() = shoot("18-sent", ui().let { it.copy(log = listOf(Sent(1781860000, Net.weatherUrl(Net.crowd(it.settings.place!!, it.settings)), 91000, true), Sent(1781860000, Net.airUrl(Net.crowd(it.settings.place!!, it.settings)), 900, true), Sent(1781850000, Net.searchUrl("Суздаль"), 0, false))) }) { SentScreen(it, {}, {}) }
}
