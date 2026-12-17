package com.diary.app

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.DayOfWeek
import java.time.LocalDate

class AuthEx : Exception()

class MainActivity : Activity() {
    private lateinit var web: WebView
    private val base = "https://school.mos.ru/api/family/web/v1/"

    private fun token(): String = getSharedPreferences("mesh", Context.MODE_PRIVATE).getString("t", "") ?: ""

    inner class Bridge {
        @JavascriptInterface fun hasToken(): Boolean = token().isNotEmpty()
        @JavascriptInterface fun login() { runOnUiThread { startActivity(Intent(this@MainActivity, LoginActivity::class.java)) } }
        @JavascriptInterface fun logout() { getSharedPreferences("mesh", Context.MODE_PRIVATE).edit().clear().apply() }
        @JavascriptInterface fun saveSched(j: String) {
            getSharedPreferences("mesh", Context.MODE_PRIVATE).edit().putString("sched", j).apply()
            LessonWidget.refresh(this@MainActivity)
        }
        @JavascriptInterface fun pinWidget() {
            val m = AppWidgetManager.getInstance(this@MainActivity)
            if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(ComponentName(this@MainActivity, LessonWidget::class.java), null, null)
        }
        @JavascriptInterface fun sync() { Thread { doSync() }.start() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.addJavascriptInterface(Bridge(), "Android")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    override fun onResume() {
        super.onResume()
        if (web.url != null) web.evaluateJavascript("window.onResumeApp&&onResumeApp()", null)
    }

    private fun get(path: String, tok: String, pid: String?, sub: String = "familyweb"): String {
        val c = URL(if (path.startsWith("http")) path else base + path).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("Authorization", "Bearer $tok")
        c.setRequestProperty("Auth-Token", tok)
        c.setRequestProperty("X-Mes-Subsystem", sub)
        c.setRequestProperty("Accept", "application/json")
        if (pid != null) c.setRequestProperty("Profile-Id", pid)
        val code = c.responseCode
        if (code == 401 || code == 403) throw AuthEx()
        if (code !in 200..299) throw Exception("HTTP $code: $path")
        return c.inputStream.bufferedReader().readText()
    }

    private fun push(o: JSONObject) {
        runOnUiThread { web.evaluateJavascript("window.onSync(" + JSONObject.quote(o.toString()) + ")", null) }
    }

    private fun doSync() {
        val out = JSONObject()
        try {
            val tok = token()
            val prof = JSONObject(get("profile", tok, null))
            val p = prof.optJSONObject("profile") ?: prof
            val pid = p.opt("id").toString()
            val kids = p.optJSONArray("children")
            val sid = if (kids != null && kids.length() > 0) kids.getJSONObject(0).opt("id").toString() else pid
            val today = LocalDate.now()
            out.put("hw", get("homeworks?student_id=$sid&from=${today.minusDays(7)}&to=${today.plusDays(21)}", tok, pid))
            out.put("marks", get("marks?student_id=$sid&from=${today.minusDays(90)}&to=$today", tok, pid))
            val sch = JSONObject()
            val mon = today.with(DayOfWeek.MONDAY)
            for (i in 0 until 14) {
                val d = mon.plusDays(i.toLong())
                if (d.dayOfWeek == DayOfWeek.SUNDAY) continue
                try { sch.put(d.toString(), get("schedule?student_id=$sid&date=$d", tok, pid)) } catch (e: AuthEx) { throw e } catch (e: Exception) { }
            }
            out.put("sched", sch)
            fun tryGet(k: String, f: () -> String) { try { out.put(k, f()) } catch (e: AuthEx) { throw e } catch (e: Exception) { } }
            val guid = listOf(kids?.optJSONObject(0), p).filterNotNull().map { o -> listOf("person_id", "personId", "contingent_guid").map { o.optString(it) }.firstOrNull { it.isNotEmpty() } ?: "" }.firstOrNull { it.isNotEmpty() } ?: ""
            tryGet("att") { get("attendance?student_id=$sid&from=$today&to=$today", tok, pid) }
            tryGet("emias") { get("https://school.mos.ru/api/ej/core/family/v1/emias_medical_recommendations", tok, pid) }
            if (guid.isNotEmpty()) {
                tryGet("bal") { get("https://school.mos.ru/api/food/meals/v3/clients/balance?clientIds=" + URLEncoder.encode("{\"personId\":\"$guid\"}", "UTF-8"), tok, pid, "familymp") }
                tryGet("rew") { get("https://school.mos.ru/api/portfolio/app/persons/$guid/rewards/list?size=50", tok, pid, "familymp") }
            }
        } catch (e: AuthEx) {
            out.put("err", "auth")
        } catch (e: Exception) {
            out.put("err", e.message ?: "ошибка сети")
        }
        push(out)
    }
}
