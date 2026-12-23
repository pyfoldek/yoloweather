package org.pyfold.yoloweather

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private fun open(context: Context): PendingIntent =
    PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        update(context)
        Hourly.plan(context)
    }

    override fun onDisabled(context: Context) = Hourly.plan(context)

    companion object {
        private fun ids(context: Context) = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, Widget::class.java))

        fun any(context: Context) = ids(context).isNotEmpty()

        fun update(context: Context) {
            val ids = ids(context)
            if (ids.isEmpty()) return
            val store = Store.get(context)
            val s = store.settings
            val views = RemoteViews(context.packageName, R.layout.widget)
            val f = s.place?.let { store.forecast(it.id) }
            val time = System.currentTimeMillis() / 1000
            if (f == null) {
                views.setTextViewText(R.id.temp, "–")
                views.setTextViewText(R.id.title, "Погоды пока нет")
                views.setTextViewText(R.id.text, "Открой YoloWeather и выбери место")
            } else {
                val h = f.at(time)
                val image = ImageBitmap(168, 168)
                CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(168f, 168f)) { weather(kind(h.code), h.day, moon(time)) }
                views.setImageViewBitmap(R.id.image, image.asAndroidBitmap())
                views.setTextViewText(R.id.temp, s.degrees(h.temp))
                views.setTextViewText(R.id.title, s.place?.name.orEmpty())
                val d = f.day(time)
                val soon = if (time - f.at < 2 * HOUR && f.soon.any { it >= 0.05f }) f.soonWords(time) else words(h.code, h.day)
                views.setTextViewText(R.id.text, soon + if (d == null) "" else ", ${s.degrees(d.min)}…${s.degrees(d.max)}")
            }
            views.setOnClickPendingIntent(android.R.id.background, open(context))
            AppWidgetManager.getInstance(context).updateAppWidget(ids, views)
        }
    }
}

/** Runs only while there is a widget or the warnings are on. Never asks where the phone is. */
class Hourly : JobService() {
    private val scope = CoroutineScope(Job() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            val store = Store.get(this@Hourly)
            val failed = runCatching {
                store.settings.place?.let {
                    val f = store.load(it)
                    if (store.settings.alerts) Alerts.check(this@Hourly, f, store.settings)
                }
            }.isFailure
            runCatching { Widget.update(this@Hourly) }
            jobFinished(params, failed)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.cancel()
        return true
    }

    companion object {
        fun plan(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!Store.get(context).settings.alerts && !Widget.any(context)) return jobs.cancel(1)
            if (jobs.getPendingJob(1) != null) return
            jobs.schedule(
                JobInfo.Builder(1, ComponentName(context, Hourly::class.java)).setPeriodic(HOUR * 1000)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build(),
            )
        }
    }
}

object Alerts {
    /** What is worth a warning now: a kind, a title and a text. */
    fun find(f: Forecast, s: Settings, time: Long): List<Triple<String, String, String>> = buildList {
        val first = f.soon.withIndex().firstOrNull { f.soonFrom + it.index * 900L + 900 > time && it.value >= 0.1f }
        if (first != null) {
            val at = f.soonFrom + first.index * 900L
            if (at > time && at - time < 80 * 60) add(Triple("rain", f.soonWords(time), "Около ${f.clock(at)}"))
        }
        val next = f.next(time, 14)
        val frost = next.firstOrNull { it.temp < 0 }
        if (frost != null && f.at(time).temp >= 1) add(Triple("frost", "Ночью ниже нуля", "С ${f.clock(frost.time)}, до ${s.degrees(next.minOf { it.temp })}. Может быть скользко"))
        val storm = next.take(6).firstOrNull { kind(it.code) == Kind.STORM }
        val gust = next.take(8).maxByOrNull { it.gust }
        if (storm != null) add(Triple("storm", "Ожидается гроза", "Около ${f.clock(storm.time)}"))
        else if (gust != null && gust.gust >= 17) add(Triple("storm", "Сильный ветер", "Порывы до ${s.speed(gust.gust)} около ${f.clock(gust.time)}"))
    }

    fun check(context: Context, f: Forecast, s: Settings) {
        val m = context.getSystemService(NotificationManager::class.java)
        if (!m.areNotificationsEnabled()) return
        m.createNotificationChannel(NotificationChannel("alerts", "Предупреждения о погоде", NotificationManager.IMPORTANCE_DEFAULT))
        val time = System.currentTimeMillis() / 1000
        val said = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
        for ((kind, title, text) in find(f, s, time)) {
            if (time - said.getLong(kind, 0) < 8 * HOUR) continue
            said.edit().putLong(kind, time).apply()
            m.notify(
                kind.hashCode(),
                android.app.Notification.Builder(context, "alerts").setSmallIcon(if (kind == "rain") R.drawable.ic_umbrella else if (kind == "frost") R.drawable.ic_thermo else R.drawable.ic_wind)
                    .setContentTitle(title).setContentText(text).setContentIntent(open(context)).setAutoCancel(true).build(),
            )
        }
    }
}
