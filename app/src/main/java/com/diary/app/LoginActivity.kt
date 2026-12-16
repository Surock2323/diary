package com.diary.app

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

class LoginActivity : Activity() {
    private lateinit var web: WebView
    private val h = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            val ck = CookieManager.getInstance().getCookie("https://school.mos.ru") ?: ""
            val m = ck.split(";").map { it.trim() }.associate { val i = it.indexOf('='); if (i > 0) it.substring(0, i) to it.substring(i + 1) else it to "" }
            val t = m["aupd_token"] ?: ""
            if (t.isNotEmpty()) {
                getSharedPreferences("mesh", Context.MODE_PRIVATE).edit().putString("t", t).putString("r", m["aupd_refresh_token"] ?: "").apply()
                finish()
            } else h.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.javaScriptCanOpenWindowsAutomatically = true
        web.settings.userAgentString = web.settings.userAgentString.replace("; wv", "").replace(Regex("Version/\\S+ "), "")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url.toString()
                return !(u.startsWith("http://") || u.startsWith("https://"))
            }
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        setContentView(web)
        web.loadUrl("https://school.mos.ru/")
        h.postDelayed(poll, 1500)
    }

    override fun onDestroy() { h.removeCallbacks(poll); super.onDestroy() }
}
