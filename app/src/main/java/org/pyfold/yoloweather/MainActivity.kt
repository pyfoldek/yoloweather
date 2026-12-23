package org.pyfold.yoloweather

import android.Manifest
import android.app.Application
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.location.LocationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.pyfold.yoloweather.design.Form
import org.pyfold.yoloweather.design.YoloTheme
import kotlin.coroutines.resume

private fun seconds() = System.currentTimeMillis() / 1000

class Model(private val app: Application) : AndroidViewModel(app) {
    private val store = Store.get(app)

    // the saved forecast is there before the first frame
    private val state = MutableStateFlow(Ui(store.settings, store.settings.place?.let { p -> store.forecast(p.id)?.let { mapOf(p.id to it) } }.orEmpty(), time = seconds()))
    val ui = state.asStateFlow()
    private var loading: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val rest = store.settings.places.mapNotNull { p -> store.forecast(p.id)?.let { p.id to it } }.toMap()
            state.update { it.copy(forecasts = rest + it.forecasts, log = store.log()) }
        }
    }

    fun say(text: String) = state.update { it.copy(message = text) }

    fun tick() = state.update { it.copy(time = seconds()) }

    fun change(f: (Settings) -> Settings) {
        val old = store.settings
        val now = store.change(f)
        state.update { it.copy(settings = now, forecasts = it.forecasts.filterKeys { k -> now.places.any { p -> p.id == k } }) }
        if (old.alerts != now.alerts) Hourly.plan(app)
        viewModelScope.launch(Dispatchers.IO) { Widget.update(app) }
        if (old.place != now.place || old.grid != now.grid || old.decoys != now.decoys) refresh(force = old.grid != now.grid || old.decoys != now.decoys)
    }

    fun add(place: Place) {
        change { s -> s.copy(places = s.places.filter { it.id != place.id } + place, chosen = place.id) }
        state.update { it.copy(found = emptyList()) }
    }

    /** Loads the chosen place, or [every] place, when what is known is older than half an hour. */
    fun refresh(force: Boolean = false, every: Boolean = false) {
        tick()
        loading?.cancel()
        loading = viewModelScope.launch {
            try {
                if (store.settings.place?.here == true && allowed()) follow()
                val s = store.settings
                val old = (if (every) s.places else listOfNotNull(s.place)).filter { p -> force || (state.value.forecasts[p.id]?.at ?: 0) < seconds() - 1800 }
                if (old.isEmpty()) return@launch
                state.update { it.copy(busy = true) }
                for (p in old) {
                    val f = store.load(p)
                    state.update { it.copy(forecasts = it.forecasts + (p.id to f), time = seconds(), log = store.log()) }
                }
                withContext(Dispatchers.IO) { Widget.update(app) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                say(if (state.value.forecast != null) "Нет связи, показан сохранённый прогноз" else "Не удалось загрузить погоду")
            } finally {
                // a newer load that replaced this one shows its own progress
                if (loading === coroutineContext[Job]) state.update { it.copy(busy = false, log = store.log()) }
            }
        }
    }

    fun allowed() = app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun locate() {
        viewModelScope.launch {
            state.update { it.copy(busy = true) }
            val at = where()
            state.update { it.copy(busy = false) }
            if (at == null) say("Место не определилось. Проверь, включена ли геолокация") else add(spot(at))
        }
    }

    private fun spot(l: Location): Place {
        val (city, far) = Cities.near(l.latitude, l.longitude).first()
        // what is kept on the phone is rounded as well
        return Place("here", if (far < 40) city.name else "Моё место", if (far < 40) "Рядом со мной" else "", Net.round(l.latitude, 0.01), Net.round(l.longitude, 0.01), true)
    }

    /** "Here" goes along with the phone, but only when it has really moved. */
    private suspend fun follow() {
        val p = store.settings.place ?: return
        val now = spot(where() ?: return)
        if (Cities.distance(p.lat, p.lon, now.lat, now.lon) < 8) return
        val s = store.change { s -> s.copy(places = s.places.map { if (it.id == "here") now else it }) }
        state.update { it.copy(settings = s, forecasts = it.forecasts - "here") }
    }

    @Suppress("MissingPermission")
    private suspend fun where(): Location? {
        if (!allowed()) return null
        val m = app.getSystemService(LocationManager::class.java) ?: return null
        val known = m.getProviders(true)
        known.mapNotNull { runCatching { m.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let { if (System.currentTimeMillis() - it.time < 20 * 60_000) return it }
        val from = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in known } ?: return null
        return withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine { c ->
                val stop = CancellationSignal()
                c.invokeOnCancellation { stop.cancel() }
                runCatching { LocationManagerCompat.getCurrentLocation(m, from, stop, app.mainExecutor) { if (c.isActive) c.resume(it) } }.onFailure { if (c.isActive) c.resume(null) }
            }
        }
    }

    fun find(text: String) = state.update { it.copy(found = Cities.search(text)) }

    fun findOnline(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            state.update { it.copy(searching = true) }
            val r = runCatching { store.search(text.trim()) }
            state.update { it.copy(searching = false, found = r.getOrDefault(it.found), log = store.log()) }
            if (r.isFailure) say("Поиск не ответил") else if (r.getOrThrow().isEmpty()) say("Ничего не нашлось")
        }
    }

    fun clearLog() {
        store.clearLog()
        state.update { it.copy(log = emptyList()) }
    }
}

interface Doors {
    fun locate()
    fun alerts(on: Boolean)
    fun web(url: String)
    fun icon(name: String)

    companion object {
        val icons = listOf("Violet" to 0xFF4F378B, "Blue" to 0xFF1E5BC6, "Green" to 0xFF00513A, "Black" to 0xFF000000)
    }
}

class MainActivity : ComponentActivity(), Doors {
    private val model: Model by viewModels()
    private val place = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) model.locate() else model.say("Без разрешения место можно найти поиском") }
    private val notes = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) model.change { it.copy(alerts = true) } else model.say("Уведомления запрещены в настройках телефона")
    }

    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        setContent {
            val ui by model.ui.collectAsStateWithLifecycle()
            val look = ui.settings.look
            val dark = when (look.theme) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(style, style)
            }
            LaunchedEffect(ui.settings.secure) {
                if (ui.settings.secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            LookTheme(ui, dark) { Screens(ui, model, this) }
        }
    }

    override fun onStart() {
        super.onStart()
        model.refresh()
    }

    override fun locate() = if (model.allowed()) model.locate() else place.launch(Manifest.permission.ACCESS_COARSE_LOCATION)

    override fun alerts(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notes.launch(Manifest.permission.POST_NOTIFICATIONS)
        else model.change { it.copy(alerts = on) }
    }

    override fun web(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.onFailure { model.say("Не удалось открыть") }
    }

    override fun icon(name: String) {
        // the new one first: the launcher must never see the app without an icon
        for ((n) in Doors.icons.sortedByDescending { it.first == name }) {
            packageManager.setComponentEnabledSetting(
                ComponentName(packageName, "org.pyfold.yoloweather.Icon$n"),
                if (n == name) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}

/** The colour of the app when it follows the weather. */
fun mood(h: Hour): Color = when {
    kind(h.code) == Kind.STORM -> Color(0xFF7A4FD0)
    !h.day -> Color(0xFF4D55B8)
    kind(h.code) == Kind.RAIN -> Color(0xFF2B7A9B)
    kind(h.code) == Kind.SNOW -> Color(0xFF4C8FC9)
    kind(h.code) == Kind.CLOUDY || kind(h.code) == Kind.FOG -> Color(0xFF5B7290)
    h.temp >= 26 -> Color(0xFFD8722A)
    h.temp >= 14 -> Color(0xFF3E8E41)
    else -> Color(0xFF2F6FE4)
}

@Composable
fun LookTheme(ui: Ui, dark: Boolean, content: @Composable () -> Unit) {
    val look = ui.settings.look
    val context = LocalContext.current
    val weather = if (look.source == "weather") ui.forecast?.at(ui.time)?.let(::mood) else null
    val seed = remember(look.seed, look.source, weather) {
        val wall = if (look.source == "wallpaper") runCatching { WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb() }.getOrNull() else null
        weather ?: Color(wall ?: look.seed)
    }
    YoloTheme(seed, dark, look.amoled, Form(look.corners, look.density), content)
}
