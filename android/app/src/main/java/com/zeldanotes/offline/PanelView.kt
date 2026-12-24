package com.zeldanotes.offline

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

class PanelView(private val activity: MainActivity) : FrameLayout(activity) {
    private val web: WebView
    private val empty: LinearLayout
    private val loading: LinearLayout
    private var loaded = false
    private var failed = false
    private var wasRunning = false

    init {
        setBackgroundColor(Pal.CREAM_BG)
        web = WebView(activity)
        addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        loading = buildLoading()
        addView(loading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        empty = buildEmpty()
        addView(empty, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setupWeb()
        syncWithBus()
    }

    private fun buildLoading(): LinearLayout {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Pal.CREAM_BG)
            visibility = View.GONE
        }
        val pb = ProgressBar(activity).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(Pal.FOREST)
        }
        box.addView(pb, LinearLayout.LayoutParams(activity.dpI(34f), activity.dpI(34f)))
        val tv = activity.textView(I18n.s("Loading data panel…", "正在载入数据面板…"), 13f, Pal.INK_SOFT)
        box.addView(tv, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(12f) })
        return box
    }

    private fun buildEmpty(): LinearLayout {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Pal.CREAM_BG)
            setPadding(activity.dpI(36f), activity.dpI(24f), activity.dpI(36f), activity.dpI(24f))
        }
        val iconBg = LinearLayout(activity).apply {
            gravity = Gravity.CENTER
            background = activity.rRect(Pal.PARCHMENT, 26f)
        }
        val ic = activity.icon(R.drawable.ic_map, 36f, Pal.FOREST_MID)
        iconBg.addView(ic, LinearLayout.LayoutParams(activity.dpI(36f), activity.dpI(36f)))
        box.addView(iconBg, LinearLayout.LayoutParams(activity.dpI(74f), activity.dpI(74f)))
        val title = activity.textView(I18n.s("Service not started", "服务未启动"), 20f, Pal.INK, serif = true, bold = true, gravity = Gravity.CENTER)
        box.addView(title, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(16f) })
        val sub = activity.textView(
            I18n.s(
                "Start the local service and this becomes the full Zelda Notes data panel.\nMap · Collectible Atlas · Hall of Fallen Foes · Threads of Time · Ocarina…",
                "启动本地服务后，这里就是完整的 Zelda Notes 数据面板。\n地图 · 收集图鉴 · 万魔殿 · 时之轨迹 · 吹奏笛子…"
            ),
            12.5f, Pal.INK_SOFT, gravity = Gravity.CENTER
        )
        sub.setLineSpacing(activity.dp(3f), 1f)
        box.addView(sub, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(8f) })
        val btn = activity.textView(I18n.s("Go to Home to start", "去首页启动"), 13.5f, Pal.CREAM_TEXT, medium = true, gravity = Gravity.CENTER).apply {
            background = activity.ripple(activity.rGradient(intArrayOf(Pal.FOREST_MID, Pal.FOREST), 22f))
            setPadding(activity.dpI(26f), activity.dpI(11f), activity.dpI(26f), activity.dpI(11f))
            setOnClickListener { activity.switchTab(0) }
        }
        box.addView(btn, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(18f) })
        return box
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWeb() {
        web.setBackgroundColor(Pal.CREAM_BG)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            @Suppress("DEPRECATION")
            setMediaPlaybackRequiresUserGesture(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("http://127.0.0.1:6678") || url.startsWith("http://localhost:6678")) return false
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) {
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!loaded) loading.visibility = View.VISIBLE
                // Best-effort early sync so the first render already uses the app language.
                val target = I18n.webLang()
                view?.evaluateJavascript("try{localStorage.setItem('zn_lang','$target')}catch(e){}", null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                loaded = true
                failed = false
                loading.visibility = View.GONE
                // Keep the built-in web panel's language in sync with the app setting.
                val target = I18n.webLang()
                view?.evaluateJavascript(
                    "(function(){try{if(localStorage.getItem('zn_lang')!=='$target'){localStorage.setItem('zn_lang','$target');location.reload();}}catch(e){}})()",
                    null
                )
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    failed = true
                    loaded = false
                    loading.visibility = View.GONE
                    syncWithBus()
                }
            }
        }
    }

    fun syncWithBus() {
        val running = Bus.phase == Phase.RUNNING
        if (running) {
            empty.visibility = View.GONE
            if (!wasRunning && (!loaded || failed)) {
                loadPanel()
            } else if (failed) {
                empty.visibility = View.VISIBLE
            }
        } else {
            empty.visibility = View.VISIBLE
            loading.visibility = View.GONE
            if (wasRunning) {
                // service stopped: force a fresh load on next start
                loaded = false
            }
        }
        wasRunning = running
    }

    fun ensureLoaded() {
        if (Bus.phase == Phase.RUNNING && (!loaded || failed)) {
            empty.visibility = View.GONE
            loadPanel()
        }
        syncWithBus()
    }

    private fun loadPanel() {
        failed = false
        loaded = false
        loading.visibility = View.VISIBLE
        web.visibility = View.VISIBLE
        web.loadUrl("http://127.0.0.1:6678/")
    }

    fun canGoBack(): Boolean = web.canGoBack()
    fun goBack(): Boolean {
        if (web.canGoBack()) {
            web.goBack()
            return true
        }
        return false
    }
}
