package com.diary.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.IsoFields

class LessonWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = refresh(ctx)

    companion object {
        fun refresh(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, LessonWidget::class.java))
            if (ids.isEmpty()) return
            val (v, next) = build(ctx)
            ids.forEach { m.updateAppWidget(it, v) }
            val pi = PendingIntent.getBroadcast(ctx, 0,
                Intent(ctx, LessonWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setAndAllowWhileIdle(AlarmManager.RTC, next + 500, pi)
        }

        private fun build(ctx: Context): Pair<RemoteViews, Long> {
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            val zone = ZoneId.systemDefault()
            val now = LocalDateTime.now()
            var next = now.plusMinutes(30).atZone(zone).toInstant().toEpochMilli()
            var title = "Нет данных"; var label = ""; var target = 0L
            try {
                val sched = JSONObject(ctx.getSharedPreferences("mesh", Context.MODE_PRIVATE).getString("sched", "{}") ?: "{}")
                val par = if (LocalDate.now().get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) % 2 == 1) "odd" else "even"
                val arr = sched.optJSONObject(par)?.optJSONArray((now.dayOfWeek.value % 7).toString())
                title = "Уроков нет"
                if (arr != null && arr.length() > 0) {
                    val ls = (0 until arr.length()).map { arr.getJSONObject(it) }.sortedBy { it.getString("s") }
                    title = "Уроки окончены"
                    for (l in ls) {
                        val s = LocalDate.now().atTime(LocalTime.parse(l.getString("s")))
                        val e = LocalDate.now().atTime(LocalTime.parse(l.getString("e")))
                        if (now.isBefore(s)) { title = l.getString("n"); label = "ДО НАЧАЛА"; target = s.atZone(zone).toInstant().toEpochMilli(); break }
                        if (now.isBefore(e)) { title = l.getString("n"); label = "ДО КОНЦА УРОКА"; target = e.atZone(zone).toInstant().toEpochMilli(); break }
                    }
                }
            } catch (e: Exception) { title = "Открой приложение" }
            v.setTextViewText(R.id.ttl, title)
            v.setTextViewText(R.id.lbl, label)
            if (target > 0) {
                val mn = Math.max(1, (target - System.currentTimeMillis() + 59999) / 60000)
                next = now.plusMinutes(1).withSecond(0).withNano(0).atZone(zone).toInstant().toEpochMilli()
                v.setViewVisibility(R.id.chr, View.VISIBLE)
                v.setTextViewText(R.id.chr, if (mn >= 60) "${mn / 60} ч ${mn % 60} мин" else "$mn мин")
            } else v.setViewVisibility(R.id.chr, View.GONE)
            return Pair(v, next)
        }
    }
}
