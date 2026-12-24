package org.pyfold.yoloweather

import android.content.Context
import android.content.Intent
import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.security.SecureRandom

/** The files of the app. Shared by the screens, the widget and the hourly job. */
class Store private constructor(context: Context) {
    private val app = context.applicationContext
    private val dir = File(context.filesDir, "weather").apply { mkdirs() }
    private val network = Mutex()

    @Volatile var settings: Settings = (read("settings", Settings.serializer()) ?: Settings()).let {
        if (it.salt != 0L) it else it.copy(salt = SecureRandom().nextLong()).also { s -> write("settings", Settings.serializer(), s) }
    }
        private set

    private var sent: List<Sent> = read("sent", ListSerializer(Sent.serializer())).orEmpty()

    private fun <T> read(name: String, how: KSerializer<T>): T? = runCatching { json.decodeFromString(how, AtomicFile(File(dir, "$name.json")).readFully().decodeToString()) }.getOrNull()

    @Synchronized
    private fun <T> write(name: String, how: KSerializer<T>, value: T) {
        val f = AtomicFile(File(dir, "$name.json"))
        val out = f.startWrite()
        try {
            out.write(json.encodeToString(how, value).encodeToByteArray())
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
            throw e
        }
    }

    @Synchronized
    fun change(f: (Settings) -> Settings): Settings {
        val old = settings
        settings = f(old)
        write("settings", Settings.serializer(), settings)
        for (p in old.places) if (settings.places.none { it.id == p.id }) File(dir, file(p.id) + ".json").delete()
        return settings
    }

    private fun file(id: String) = "place-" + id.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")

    fun forecast(id: String): Forecast? = read(file(id), Forecast.serializer())

    @Synchronized fun log(): List<Sent> = sent

    @Synchronized
    fun clearLog() {
        sent = emptyList()
        write("sent", ListSerializer(Sent.serializer()), sent)
    }

    @Synchronized
    private fun log(s: Sent) {
        sent = (listOf(s) + sent).take(60)
        write("sent", ListSerializer(Sent.serializer()), sent)
    }

    /** Asks for the weather. The models and the air are extras: without them the forecast still counts. */
    suspend fun load(place: Place): Forecast = network.withLock {
        withContext(Dispatchers.IO) {
            val crowd = Net.crowd(place, settings)
            coroutineScope {
                val voices = async { extra { Net.voices(Net.pick(Net.get(Net.voicesUrl(crowd), ::log), crowd)) } }
                val air = async { extra { Net.air(Net.pick(Net.get(Net.airUrl(crowd), ::log), crowd)) } }
                val main = Net.weather(Net.pick(Net.get(Net.weatherUrl(crowd), ::log), crowd), System.currentTimeMillis() / 1000)
                val all = main.copy(voices = voices.await().orEmpty(), air = air.await())
                // the place may have been removed meanwhile
                if (settings.places.any { it.id == place.id }) write(file(place.id), Forecast.serializer(), all)
                if (place.id == settings.chosen) app.sendBroadcast(
                    // for the YoloAOD lock screen: the kind of weather and the time, never the place
                    Intent("org.pyfold.yoloweather.NOW").setPackage("com.android.systemui").putExtra("code", all.now.code).putExtra("time", all.now.time),
                )
                all
            }
        }
    }

    private inline fun <T> extra(f: () -> T): T? = try {
        f()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    suspend fun search(text: String): List<Place> = withContext(Dispatchers.IO) { Net.places(Net.get(Net.searchUrl(text), ::log)) }

    companion object {
        @Volatile private var one: Store? = null
        fun get(context: Context): Store = one ?: synchronized(this) { one ?: Store(context.applicationContext).also { one = it } }
    }
}
