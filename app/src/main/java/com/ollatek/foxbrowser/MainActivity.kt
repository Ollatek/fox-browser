package com.ollatek.foxbrowser

import android.annotation.SuppressLint
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.ClipData
import android.app.DownloadManager
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.app.AlertDialog
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.view.Gravity
import android.widget.FrameLayout
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebSettings
import android.webkit.JavascriptInterface
import android.util.Xml
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.SafeBrowsingResponse
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebStorage
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.graphics.BitmapFactory
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.activity.OnBackPressedCallback
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private data class BrowserTab(
        val id: Int,
        val webView: WebView,
        var title: String = "New tab",
        var desktopMode: Boolean = false,
        var lastActiveAt: Long = System.currentTimeMillis()
    )

    private val tabs = mutableListOf<BrowserTab>()
    private val recentlyClosedTabs = ArrayDeque<Pair<String, String>>()
    private var nextTabId = 0
    private var activeTabId = -1

    private lateinit var addressBar: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var pageTitle: TextView
    private lateinit var tabStrip: LinearLayout
    private lateinit var tabOverviewLabel: TextView
    private lateinit var pageContainer: LinearLayout
    private lateinit var pullToRefresh: SwipeRefreshLayout
    private val homeRecoveryAttempts = mutableSetOf<Int>()
    private var startupHomePending = true
    private var startupHomeLoadIssued = false
    private var lastAppliedTheme = "System"
    private var browserRoot: LinearLayout? = null
    private var browserTopArea: LinearLayout? = null
    private var browserTabHeader: LinearLayout? = null
    private var browserBottomBar: LinearLayout? = null
    private var browserPageTitle: TextView? = null
    private lateinit var accountAvatar: ImageView
    private lateinit var accountLabel: TextView
    private val homeUrl = "https://fox.browser/home"
    private val browserPrefs by lazy { getSharedPreferences("fox_browser_data", MODE_PRIVATE) }
    private val newsExecutor = Executors.newSingleThreadExecutor()
    private val syncExecutor = Executors.newSingleThreadExecutor()
    private val syncHandler = Handler(Looper.getMainLooper())
    @Volatile private var cloudSyncInProgress = false
    private val cloudSyncPoll = object : Runnable {
        override fun run() {
            syncRemoteTabGroups()
            syncHandler.postDelayed(this, 30_000L)
        }
    }
    private val supabaseUrl = "https://yhqlbdpgdadapdqvcohp.supabase.co"
    private val supabasePublishableKey = "sb_publishable_F70KK0D8ieZ9vW6soqEKQw_r1_hYyCq"
    private data class NewsReaderRequest(val url: String, val title: String, val source: String, val published: String, val image: String)
    private var pendingNewsReader: NewsReaderRequest? = null
    private var splashOverlay: View? = null
    private var splashProgressView: ProgressBar? = null
    private var splashStartedAt = 0L
    private var splashProgress = 0
    private var splashPageReady = false
    private val splashHandler = Handler(Looper.getMainLooper())
    private val splashProgressTicker = object : Runnable {
        override fun run() {
            if (splashOverlay == null || splashPageReady) return
            splashProgress = (splashProgress + 2).coerceAtMost(88)
            splashProgressView?.setProgress(splashProgress, true)
            splashHandler.postDelayed(this, 55L)
        }
    }

    private val activeTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == activeTabId }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lastAppliedTheme = BrowserPrefs.theme(this)

        val navy = Color.rgb(13, 23, 39)
        val navySoft = Color.rgb(24, 39, 60)
        val orange = Color.rgb(245, 105, 55)
        val canvas = Color.rgb(246, 248, 251)
        val muted = Color.rgb(137, 151, 169)

        fun rounded(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
            android.graphics.drawable.GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(radius).toFloat()
                if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
            }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
            clipToPadding = false
        }

        val topArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(6))
            setBackgroundColor(navy)
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brandMark = ImageView(this).apply {
            setImageResource(R.drawable.fox_browser_generated)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                gravity = Gravity.CENTER_VERTICAL
                rightMargin = dp(10)
            }
            contentDescription = "Fox Browser logo"
        }
        val brandText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        brandText.addView(TextView(this).apply {
            text = "FOX BROWSER"
            textSize = 15f
            letterSpacing = 1.3f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        brandText.addView(TextView(this).apply {
            text = "Browse beyond the ordinary"
            textSize = 10f
            setTextColor(0xFF9EADC0.toInt())
        })
        val menuTop = TextView(this).apply {
            text = "⋮"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, dp(2), 0)
            setOnClickListener { showBrowserMenu() }
        }
        brandRow.addView(brandMark)
        brandRow.addView(brandText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        brandRow.addView(menuTop)
        topArea.addView(brandRow)

        // Signed-in account shortcut, shown in the browser's top home/header area.
        val accountRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(7), dp(12), dp(7))
            background = rounded(navySoft, 18)
            isClickable = true
            isFocusable = true
            setOnClickListener { startActivity(Intent(this@MainActivity, FoxAccountActivity::class.java)) }
        }
        accountAvatar = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xFFF56937.toInt())
            }
            clipToOutline = true
            setImageResource(android.R.drawable.sym_def_app_icon)
            contentDescription = "Fox account profile photo"
        }
        accountRow.addView(accountAvatar, LinearLayout.LayoutParams(dp(34), dp(34)))
        accountLabel = TextView(this).apply {
            text = "Sign in to Fox"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(10), 0, 0, 0)
            maxLines = 1
        }
        accountRow.addView(accountLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        accountRow.addView(TextView(this).apply {
            text = "›"
            textSize = 22f
            setTextColor(0xFFB7C4D5.toInt())
        })
        topArea.addView(accountRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })

        // Keep the address field as an internal controller; the visible search
        // experience is provided by the Fox homepage, avoiding a duplicate bar.
        addressBar = EditText(this).apply {
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
        }

        tabStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(235, 239, 245))
        }
        val tabHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(7), dp(16), dp(7))
            setBackgroundColor(Color.rgb(235, 239, 245))
            tabOverviewLabel = TextView(this@MainActivity).apply {
                text = "▦  1 open tab"
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(0xFF26364B.toInt())
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { showTabSwitcher() }
            }
            addView(tabOverviewLabel, LinearLayout.LayoutParams(0, dp(38), 1f))
            addView(TextView(this@MainActivity).apply {
                text = "＋ New tab"
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(0xFFCB542F.toInt())
                gravity = Gravity.CENTER
                setPadding(dp(14), 0, dp(14), 0)
                background = rounded(Color.WHITE, 12)
                setOnClickListener { createTab() }
            })
        }

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(orange)
        }
        pageTitle = TextView(this).apply {
            text = "Ready to browse"
            textSize = 11f
            setTextColor(muted)
            setPadding(dp(15), dp(7), dp(15), dp(7))
            maxLines = 1
            setBackgroundColor(Color.WHITE)
        }
        pageContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(7), dp(6), dp(7), dp(7))
            setBackgroundColor(Color.WHITE)
            elevation = dp(12).toFloat()
        }
        bottomBar.addView(makeBottomButton("‹", "Back") {
            activeTab?.webView?.let { if (it.canGoBack()) it.goBack() }
        })
        bottomBar.addView(makeBottomButton("›", "Forward") {
            activeTab?.webView?.let { if (it.canGoForward()) it.goForward() }
        })
        bottomBar.addView(makeBottomButton("⌂", "Home") { loadHomePage() })
        bottomBar.addView(makeBottomButton("▢", "Tabs") { showTabSwitcher() })
        bottomBar.addView(makeBottomButton("⋮", "Tools") { showBrowserMenu() })

        browserRoot = root
        browserTopArea = topArea
        browserTabHeader = tabHeader
        browserBottomBar = bottomBar
        browserPageTitle = pageTitle
        root.addView(topArea)
        root.addView(tabHeader)
        root.addView(progressBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))
        root.addView(pageTitle)
        pullToRefresh = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(orange)
            setProgressBackgroundColorSchemeColor(Color.WHITE)
            setOnChildScrollUpCallback { _, _ ->
                activeTab?.webView?.canScrollVertically(-1) == true
            }
            setOnRefreshListener {
                val webView = activeTab?.webView
                if (webView == null) {
                    isRefreshing = false
                } else {
                    progressBar.visibility = View.VISIBLE
                    if (webView.url == homeUrl || webView.url.isNullOrBlank() || webView.url == "about:blank") {
                        loadHomePage()
                    } else {
                        webView.reload()
                    }
                }
            }
        }
        pullToRefresh.addView(pageContainer, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        root.addView(pullToRefresh, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(bottomBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(64)
        ))

        window.statusBarColor = navy
        window.navigationBarColor = navy
        window.decorView.systemUiVisibility = 0
        root.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }
        val appFrame = FrameLayout(this)
        appFrame.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(appFrame)
        showAnimatedSplash(appFrame)

        addressBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                loadFromAddressBar()
                true
            } else false
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val webView = activeTab?.webView
                when {
                    webView?.canGoBack() == true -> webView.goBack()
                    tabs.size > 1 -> closeTab(activeTabId)
                    else -> finish()
                }
            }
        })

        val restoredUrls = savedInstanceState?.getStringArrayList(STATE_TAB_URLS)
        if (!restoredUrls.isNullOrEmpty()) {
            val restoredTimes = savedInstanceState.getLongArray(STATE_TAB_TIMES)
            restoredUrls.forEachIndexed { index, url ->
                createTab(url)
                restoredTimes?.getOrNull(index)?.let { tabs.last().lastActiveAt = it }
            }
            persistOpenTabs()
            val selected = savedInstanceState.getInt(STATE_ACTIVE_TAB, tabs.first().id)
            switchToTab(if (tabs.any { it.id == selected }) selected else tabs.first().id)
        } else {
            val restored = restorePersistedOpenTabs()
            if (restored.isEmpty()) createTab(homeUrl)
            else {
                restored.forEach { record -> createTab(record.optString("url", homeUrl), load = true) }
                switchToTab(tabs.first().id)
            }
        }
        // Once the initial tab has been selected and attached, make sure the
        // browser's own homepage is actually requested before the splash leaves.
        pageContainer.post {
            val tab = activeTab
            val notificationUrl = intent?.getStringExtra(FoxNewsNotificationWorker.EXTRA_URL)
            if (tab != null && notificationUrl?.startsWith("https://") == true) {
                startupHomePending = false
                pendingNewsReader = NewsReaderRequest(
                    notificationUrl,
                    intent?.getStringExtra(FoxNewsNotificationWorker.EXTRA_TITLE).orEmpty(),
                    intent?.getStringExtra(FoxNewsNotificationWorker.EXTRA_SOURCE).orEmpty(),
                    intent?.getStringExtra(FoxNewsNotificationWorker.EXTRA_PUBLISHED).orEmpty(),
                    ""
                )
                tab.webView.loadUrl(notificationUrl)
            } else {
                val currentUrl = tab?.webView?.url
                if (tab != null && (currentUrl.isNullOrBlank() || currentUrl == "about:blank" || currentUrl == homeUrl)) {
                    startupHomePending = true
                    if (!startupHomeLoadIssued) {
                        startupHomeLoadIssued = true
                        loadHomePage()
                    }
                } else {
                    startupHomePending = false
                }
            }
        }
    }

    private fun showAnimatedSplash(host: FrameLayout) {
        splashStartedAt = System.currentTimeMillis()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(5, 12, 62))
            isClickable = true
            isFocusable = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(20), dp(28), dp(20))
        }
        val artwork = ImageView(this).apply {
            setImageResource(R.drawable.fox_browser_generated)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Fox Browser fox and globe emblem"
            alpha = 0f
            scaleX = 0.72f
            scaleY = 0.72f
        }
        content.addView(artwork, LinearLayout.LayoutParams(dp(184), dp(184)))
        val brand = TextView(this).apply {
            text = "FOX BROWSER"
            textSize = 25f
            letterSpacing = 0.16f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            alpha = 0f
        }
        content.addView(brand, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18) })
        val tagline = TextView(this).apply {
            text = "BROWSE BEYOND THE ORDINARY"
            textSize = 10f
            letterSpacing = 0.18f
            gravity = Gravity.CENTER
            setTextColor(0xFF9EB5D7.toInt())
            alpha = 0f
        }
        content.addView(tagline, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(9) })
        overlay.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val meter = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            isIndeterminate = false
            progressTintList = android.content.res.ColorStateList.valueOf(0xFFFF7138.toInt())
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x665A77C8)
        }
        splashProgressView = meter
        val meterWidth = (resources.displayMetrics.widthPixels * 0.48f).toInt()
        overlay.addView(meter, FrameLayout.LayoutParams(
            meterWidth, dp(5), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = (resources.displayMetrics.heightPixels * 0.12f).toInt()
        })
        host.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        splashOverlay = overlay
        artwork.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(700L)
            .setInterpolator(android.view.animation.OvershootInterpolator(0.8f)).start()
        brand.animate().alpha(1f).setStartDelay(320L).setDuration(500L).start()
        tagline.animate().alpha(1f).setStartDelay(550L).setDuration(450L).start()
        meter.alpha = 0f
        meter.animate().alpha(1f).setStartDelay(650L).setDuration(350L).start()
        splashHandler.post(splashProgressTicker)
        // If the initial WebView is still blank, request Fox Home before
        // allowing the splash to disappear. A real page-finished callback
        // will complete the splash once the homepage has rendered.
        splashHandler.postDelayed({
            val tab = activeTab
            val url = tab?.webView?.url
            if (startupHomePending && tab != null &&
                (url.isNullOrBlank() || url == "about:blank")) {
                if (!startupHomeLoadIssued) {
                    startupHomeLoadIssued = true
                    loadHomePage()
                }
                splashHandler.postDelayed({
                    if (startupHomePending) {
                        // Last-resort visual fallback; the homepage request has
                        // already been issued, so never leave the user on about:blank.
                        completeSplashWhenReady()
                    }
                }, 10000L)
            } else {
                completeSplashWhenReady()
            }
        }, 12000L)
    }

    private fun completeSplashWhenReady() {
        if (splashOverlay == null || splashPageReady) return
        splashPageReady = true
        splashHandler.removeCallbacks(splashProgressTicker)
        val minimumDisplayTime = 2800L
        val remaining = (minimumDisplayTime - (System.currentTimeMillis() - splashStartedAt)).coerceAtLeast(0L)
        splashHandler.postDelayed({
            val overlay = splashOverlay ?: return@postDelayed
            splashProgress = 100
            splashProgressView?.setProgress(100, true)
            overlay.animate().alpha(0f).setStartDelay(180L).setDuration(420L)
                .withEndAction {
                    (overlay.parent as? ViewGroup)?.removeView(overlay)
                    splashOverlay = null
                    splashProgressView = null
                }.start()
        }, remaining)
    }

    private fun restorePersistedOpenTabs(): List<JSONObject> {
        val now = System.currentTimeMillis()
        val cutoff = now - INACTIVE_TAB_AGE_MS
        val saved = try { JSONArray(browserPrefs.getString(KEY_OPEN_TABS, "[]")) } catch (_: Exception) { JSONArray() }
        val inactive = readEntries(KEY_INACTIVE_TABS)
        val active = mutableListOf<JSONObject>()
        for (i in 0 until saved.length()) {
            val item = saved.optJSONObject(i) ?: continue
            val url = item.optString("url", homeUrl)
            val lastUsed = item.optLong("lastActiveAt", now)
            if (url != homeUrl && lastUsed < cutoff) inactive.put(item) else active.add(item)
        }
        browserPrefs.edit().putString(KEY_OPEN_TABS, "[]")
            .putString(KEY_INACTIVE_TABS, inactive.toString()).apply()
        return active
    }

    private fun persistOpenTabs() {
        if (tabs.isEmpty()) return
        val saved = JSONArray()
        tabs.forEach { tab ->
            val url = tab.webView.url?.takeIf { it.isNotBlank() } ?: homeUrl
            saved.put(JSONObject().put("url", url)
                .put("title", tab.webView.title ?: tab.title)
                .put("lastActiveAt", tab.lastActiveAt))
        }
        browserPrefs.edit().putString(KEY_OPEN_TABS, saved.toString()).apply()
    }

    private fun archiveExpiredTabs() {
        val tabSettings = getSharedPreferences("fox_browser_settings", MODE_PRIVATE)
        if (!tabSettings.getBoolean("auto_archive_inactive_tabs", true)) return
        val cutoff = System.currentTimeMillis() - INACTIVE_TAB_AGE_MS
        val inactive = readEntries(KEY_INACTIVE_TABS)
        val expired = tabs.filter { it.id != activeTabId && it.lastActiveAt < cutoff && it.webView.url != homeUrl }
        if (expired.isEmpty()) return
        expired.forEach { tab ->
            inactive.put(JSONObject().put("url", tab.webView.url ?: homeUrl)
                .put("title", tab.webView.title ?: tab.title).put("lastActiveAt", tab.lastActiveAt))
            pageContainer.removeView(tab.webView)
            tab.webView.stopLoading()
            tab.webView.destroy()
            tabs.remove(tab)
        }
        browserPrefs.edit().putString(KEY_INACTIVE_TABS, inactive.toString()).apply()
        persistOpenTabs()
        if (tabs.isEmpty()) createTab()
        else if (tabs.none { it.id == activeTabId }) switchToTab(tabs.first().id)
        refreshTabStrip()
        updateTabOverviewLabel()
    }

    private fun restoreInactiveTab(item: JSONObject) {
        val inactive = readEntries(KEY_INACTIVE_TABS)
        val url = item.optString("url", homeUrl)
        val remaining = JSONArray()
        for (i in 0 until inactive.length()) {
            val candidate = inactive.optJSONObject(i) ?: continue
            val same = candidate.optString("url") == url &&
                candidate.optLong("lastActiveAt") == item.optLong("lastActiveAt")
            if (!same) remaining.put(candidate)
        }
        browserPrefs.edit().putString(KEY_INACTIVE_TABS, remaining.toString()).apply()
        createTab(url)
        persistOpenTabs()
        dialogRefreshTabCards()
    }

    /**
     * Tries to hand well-known quick-access URLs to their Android apps.
     * Returns true only when an app launch succeeds; otherwise WebView handles
     * the original HTTPS URL normally.
     */
    private fun openQuickAccessApp(uri: Uri): Boolean {
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return false
        val packages = when {
            host == "youtube.com" || host.endsWith(".youtube.com") ->
                listOf("com.google.android.youtube")
            host == "web.whatsapp.com" || host == "whatsapp.com" || host.endsWith(".whatsapp.com") ->
                listOf("com.whatsapp")
            host == "facebook.com" || host.endsWith(".facebook.com") ->
                listOf("com.facebook.katana")
            host == "mail.google.com" || host == "gmail.com" || host.endsWith(".gmail.com") ->
                listOf("com.google.android.gm")
            host == "tiktok.com" || host.endsWith(".tiktok.com") ->
                listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
            host == "instagram.com" || host.endsWith(".instagram.com") ->
                listOf("com.instagram.android")
            host == "wikipedia.org" || host.endsWith(".wikipedia.org") ->
                listOf("org.wikipedia")
            host == "chatgpt.com" || host.endsWith(".chatgpt.com") ->
                listOf("com.openai.chatgpt")
            else -> return false
        }

        for (packageName in packages) {
            try {
                val appIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(appIntent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Try another package variant, then let WebView load the website.
            } catch (_: SecurityException) {
                // Some app versions do not expose a compatible URL handler.
            }
        }
        return false
    }

    private fun isKnownTrackerHost(host: String): Boolean {
        val trackerDomains = setOf(
            "doubleclick.net", "googlesyndication.com", "google-analytics.com",
            "googletagmanager.com", "connect.facebook.net", "facebook.net",
            "hotjar.com", "segment.io", "mixpanel.com", "clarity.ms",
            "scorecardresearch.com", "adnxs.com", "adsrvr.org",
            "taboola.com", "outbrain.com", "criteo.com", "quantserve.com"
        )
        return trackerDomains.any { host == it || host.endsWith(".$it") }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(initialUrl: String = homeUrl, load: Boolean = true) {
        val webView = WebView(this).apply {
            settings.javaScriptEnabled = BrowserPrefs.privacyEnabled(this@MainActivity, BrowserPrefs.KEY_JAVASCRIPT, true)
            addJavascriptInterface(NewsBridge(this), "FoxNews")
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = BrowserPrefs.privacyEnabled(this@MainActivity, BrowserPrefs.KEY_IMAGES, true)
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            CookieManager.getInstance().setAcceptCookie(
                BrowserPrefs.privacyEnabled(this@MainActivity, BrowserPrefs.KEY_COOKIES, true)
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                CookieManager.getInstance().setAcceptThirdPartyCookies(
                    this,
                    BrowserPrefs.privacyEnabled(this@MainActivity, BrowserPrefs.KEY_THIRD_PARTY_COOKIES, false)
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                settings.safeBrowsingEnabled =
                    BrowserPrefs.privacyEnabled(this@MainActivity, BrowserPrefs.KEY_SAFE_BROWSING, true)
                if (settings.safeBrowsingEnabled) WebView.startSafeBrowsing(this@MainActivity, null)
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?, request: WebResourceRequest?
                ): WebResourceResponse? {
                    val host = request?.url?.host?.lowercase() ?: return null
                    if (BrowserPrefs.privacyEnabled(this@MainActivity, BrowserPrefs.KEY_TRACKER_BLOCKING, true) &&
                        isKnownTrackerHost(host)) {
                        return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?, request: WebResourceRequest?
                ): Boolean {
                    val targetUri = request?.url ?: return false
                    val target = targetUri.toString()
                    if (request?.isForMainFrame == true &&
                        BrowserPrefs.privacyEnabled(this@MainActivity, BrowserPrefs.KEY_HTTPS_ONLY, false) &&
                        targetUri.scheme.equals("http", ignoreCase = true)) {
                        val secureUri = Uri.parse(target.replaceFirst("http://", "https://", ignoreCase = true))
                        view?.loadUrl(secureUri.toString())
                        Toast.makeText(this@MainActivity, "Trying secure HTTPS connection", Toast.LENGTH_SHORT).show()
                        return true
                    }
                    // Keep Google sign-in navigation inside Fox Browser.
                    // Some Google OAuth flows may still reject embedded WebViews;
                    // that restriction is imposed by Google, not by this browser.
                    when (target) {
                        "fox://bookmarks" -> { showSavedPages(false); return true }
                        "fox://history" -> { showSavedPages(true); return true }
                        "fox://downloads" -> { showDownloads(); return true }
                        "fox://home" -> { loadHomePage(); return true }
                    }
                    // Open supported quick-access services in their installed Android
                    // apps. If no compatible app is installed, keep browsing in WebView.
                    if (request?.isForMainFrame == true && openQuickAccessApp(targetUri)) return true
                    return false
                }

                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                    handler?.cancel()
                    if (activeTab?.webView === view) {
                        Toast.makeText(this@MainActivity, "Connection blocked: certificate security error", Toast.LENGTH_LONG).show()
                    }
                }

                override fun onSafeBrowsingHit(
                    view: WebView?, request: WebResourceRequest?,
                    threatType: Int, callback: SafeBrowsingResponse?
                ) {
                    callback?.backToSafety(true)
                    if (activeTab?.webView === view) {
                        Toast.makeText(this@MainActivity, "Fox blocked a potentially dangerous website", Toast.LENGTH_LONG).show()
                    }
                }

                override fun onPageStarted(
                    view: WebView?, url: String?, favicon: android.graphics.Bitmap?
                ) {
                    if (activeTab?.webView === view) {
                        if (url == homeUrl) {
                            addressBar.setText("")
                            // Start refreshing headlines as soon as Fox Home navigation
                            // begins, rather than waiting for the full page-finished event.
                            // The finished callback below remains a safe fallback.
                            fetchGlobalNews(view)
                        } else {
                            url?.let { addressBar.setText(it) }
                        }
                        pageTitle.text = if (url == homeUrl) "Fox Home" else "Loading…"
                        progressBar.visibility = View.VISIBLE
                    }
                    updateTabLabelFor(view)
                    val currentTab = tabs.firstOrNull { it.webView === view }
                    if (currentTab?.id == activeTabId) {
                        currentTab.lastActiveAt = System.currentTimeMillis()
                        persistOpenTabs()
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    // A WebView's initial about:blank callback can arrive before
                    // the queued first navigation. If startup is meant to show
                    // Fox Home, immediately replace that empty document.
                    if (url == "about:blank" && startupHomePending &&
                        activeTab?.webView === view) {
                        if (!startupHomeLoadIssued) {
                            startupHomeLoadIssued = true
                            loadHomePage()
                        }
                        return
                    }
                    if (!url.isNullOrBlank() && url != "about:blank") {
                        if (url == homeUrl) startupHomePending = false
                        completeSplashWhenReady()
                    }
                    updateTabLabelFor(view)
                    val request = pendingNewsReader
                    // The publisher may redirect the article URL (for example, to a
                    // canonical URL, regional edition, or mobile page). Keep the pending
                    // reader request and render the final loaded page regardless of URL.
                    if (request != null && view != null && activeTab?.webView === view) {
                        pendingNewsReader = null
                        pageTitle.text = "Fox News Reader"
                        renderNewsReader(view, request)
                        return
                    }
                    if (activeTab?.webView === view) {
                        pullToRefresh.isRefreshing = false
                        if (url == homeUrl) {
                            addressBar.setText("")
                            pageTitle.text = "Fox Home"
                            fetchGlobalNews(view)
                            val tab = tabs.firstOrNull { it.webView === view }
                            if (tab != null) {
                                view?.evaluateJavascript(
                                    "(function(){var b=document.body;return !b||!b.children.length||!b.innerText.trim();})()"
                                ) { result ->
                                    if (result == "true" && homeRecoveryAttempts.add(tab.id)) {
                                        view?.postDelayed({
                                            if (tabs.any { it.id == tab.id } && activeTab?.id == tab.id) {
                                                loadHomeInto(tab.webView)
                                            }
                                        }, 350L)
                                    } else if (result == "false") {
                                        homeRecoveryAttempts.remove(tab.id)
                                    }
                                }
                            }
                        } else {
                            pullToRefresh.isRefreshing = false
                            url?.let { addressBar.setText(it) }
                            pageTitle.text = view?.title ?: "Page loaded"
                            recordHistory(view?.title.orEmpty(), url.orEmpty())
                        }
                    }
                }
            }

            setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                startFileDownload(url, userAgent, contentDisposition, mimeType)
            })

            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest?) {
                    // Deny site camera, microphone and other web permissions by default.
                    request?.deny()
                }

                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (activeTab?.webView === view) {
                        progressBar.progress = newProgress
                        progressBar.visibility =
                            if (newProgress in 1..99) View.VISIBLE else View.GONE
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    val tab = tabs.firstOrNull { it.webView === view } ?: return
                    tab.title = title?.takeIf { it.isNotBlank() } ?: "New tab"
                    refreshTabStrip()
                    if (activeTabId == tab.id) pageTitle.text = tab.title
                }
            }
        }

        val tab = BrowserTab(nextTabId++, webView)
        tabs.add(tab)
        persistOpenTabs()
        switchToTab(tab.id)
        refreshTabStrip()
        if (load) {
            // Attach and lay out the WebView before loading its first document.
            pageContainer.post {
                if (tabs.any { it.webView === webView }) {
                    if (initialUrl == homeUrl) {
                        if (activeTab?.webView === webView) {
                            if (!startupHomeLoadIssued) startupHomeLoadIssued = true
                            loadHomePage()
                        }
                        else webView.loadDataWithBaseURL(homeUrl, homePageHtml(), "text/html", "UTF-8", null)
                    } else webView.loadUrl(initialUrl)
                }
            }
        }
    }

    private fun loadHomePage() {
        val webView = activeTab?.webView ?: return
        if (BrowserPrefs.homeMode(this) == "Custom website" && BrowserPrefs.customHome(this).isNotBlank()) {
            webView.loadUrl(BrowserPrefs.customHome(this))
        } else {
            loadHomeInto(webView)
        }
    }

    private fun loadHomeInto(webView: WebView) {
        webView.loadDataWithBaseURL(homeUrl, homePageHtml(), "text/html", "UTF-8", null)
    }

    private fun searchEngineBaseUrl(): String = when (BrowserPrefs.searchEngine(this)) {
        "Bing" -> "https://www.bing.com/search"
        "DuckDuckGo" -> "https://duckduckgo.com/"
        "Yahoo" -> "https://search.yahoo.com/search"
        else -> "https://www.google.com/search"
    }

    private fun searchEngineQueryParameter(): String = if (BrowserPrefs.searchEngine(this) == "Yahoo") "p" else "q"

    private fun homePageHtml(): String {
        val themeClass = when (BrowserPrefs.theme(this)) {
            "Dark" -> "dark"
            "Light" -> "light"
            else -> "system"
        }
        val cachedNews = browserPrefs.getString("cached_global_news", "[]") ?: "[]"
        return """
<!doctype html><html lang="en"><head>
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<meta name="theme-color" content="#101a2b"><title>Fox Home</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#f3f6fa;color:#172235;font-family:Arial,sans-serif}
.hero{background:linear-gradient(145deg,#101a2b,#1d3554);padding:28px 20px 34px;color:#fff;border-radius:0 0 26px 26px}
.brand{font-size:13px;letter-spacing:3px;font-weight:700;color:#a9c7e8}
h1{font-size:29px;line-height:1.15;margin:14px 0 7px;font-weight:700}
.sub{font-size:14px;color:#c7d5e5;margin:0 0 22px}
.search{display:flex;background:#fff;border-radius:14px;padding:5px;box-shadow:0 8px 24px #07132655}
.search input{min-width:0;flex:1;border:0;outline:0;padding:13px 12px;font-size:15px;color:#172235;background:transparent}
.search button{border:0;border-radius:10px;background:#e65b35;color:#fff;font-weight:700;padding:0 17px;font-size:14px}
main{padding:22px 17px 30px}.section{display:flex;justify-content:space-between;align-items:center;margin:4px 2px 13px}
h2{font-size:17px;margin:0;font-weight:700;color:#1c2b40}.muted{font-size:12px;color:#8290a2}
.sites{display:grid;grid-template-columns:repeat(4,1fr);gap:12px 9px;margin-bottom:27px}
.site{background:#fff;border:1px solid #e8edf3;border-radius:15px;padding:14px 4px 11px;text-align:center;text-decoration:none;color:#26364b;box-shadow:0 3px 10px #1d35540b}
.ico{width:42px;height:42px;border-radius:14px;margin:0 auto 8px;display:flex;align-items:center;justify-content:center;background:#f2f5f9;color:#24415f;font-weight:800;font-size:15px;overflow:hidden}.ico svg{width:27px;height:27px;display:block}.site{transition:transform .16s ease,box-shadow .16s ease}.site:active{transform:scale(.96)}.ico.youtube{background:#fff0f0}.ico.whatsapp{background:#e9f9ef}.ico.facebook{background:#edf4ff}.ico.gmail{background:#fff5f2}.ico.tiktok{background:#f0f1f3}.ico.instagram{background:#fff0f6}.ico.wikipedia{background:#f0f2f5}.ico.chatgpt{background:#e8f7f4}
.site span{font-size:11px;font-weight:600}.tools{display:grid;grid-template-columns:1fr 1fr;gap:11px}
.tool{display:flex;align-items:center;gap:12px;padding:15px 13px;background:#fff;border:1px solid #e8edf3;border-radius:15px;text-decoration:none;color:#203148;min-height:76px;box-shadow:0 3px 10px #1d35540b}
.tool .ico{flex:none;margin:0;width:39px;height:39px;background:#fff0e9;color:#c94c2d}
.tool b{display:block;font-size:13px;margin-bottom:4px}.tool small{font-size:10px;color:#8793a2}
.tip{margin-top:22px;padding:17px;border-radius:16px;background:#e8eff7;color:#29415c}.tip b{font-size:13px}
.tip p{font-size:12px;line-height:1.5;margin:6px 0 0;color:#61758c}
footer{text-align:center;color:#9aa6b4;font-size:11px;padding:5px 0 18px}a:active,button:active{opacity:.75}
.news-head{display:flex;align-items:center;justify-content:space-between;margin:26px 2px 13px}.news-head h2{display:flex;align-items:center;gap:8px}.live-dot{width:8px;height:8px;border-radius:50%;background:#e65342;display:inline-block;box-shadow:0 0 0 4px #e653421c}.refresh-news{border:0;background:#fff0e9;color:#c94c2d;border-radius:10px;padding:8px 11px;font-weight:700;font-size:11px}.news-filters{display:flex;gap:8px;margin:0 0 12px}.news-filter{border:1px solid #e3e9f0;background:#fff;color:#5c6d80;border-radius:20px;padding:8px 14px;font-size:11px;font-weight:700}.news-filter.active{background:#172b45;color:#fff;border-color:#172b45}.news-list{display:grid;gap:14px}.news-card{display:block;overflow:hidden;background:#fff;border:1px solid #e5ebf2;border-radius:18px;text-decoration:none;color:#203148;box-shadow:0 5px 18px #1d355410;transition:transform .16s ease}.news-card:active{transform:scale(.985)}.news-image-wrap{height:174px;position:relative;background:linear-gradient(135deg,#172b45,#42617f);overflow:hidden}.news-image{width:100%;height:100%;display:block;object-fit:cover}.news-image-fallback{height:100%;display:flex;align-items:center;justify-content:center;color:#dce8f5;font-size:38px;background:radial-gradient(circle at 75% 25%,#e5683d55,transparent 38%),linear-gradient(135deg,#14253c,#355777)}.news-image-label{position:absolute;left:12px;bottom:11px;background:#101a2bd9;color:#fff;padding:6px 9px;border-radius:7px;font-size:9px;font-weight:700;letter-spacing:1px}.news-content{padding:13px 14px 15px}.news-meta{display:flex;gap:7px;align-items:center;color:#e65b35;font-size:10px;font-weight:700;text-transform:uppercase;letter-spacing:.4px;margin-bottom:8px}.news-card b{font-size:14px;line-height:1.45;display:block}.news-time{font-size:10px;color:#8793a2;margin-top:9px;display:block}.news-state{padding:17px;text-align:center;background:#fff;border:1px solid #e8edf3;border-radius:14px;color:#8290a2;font-size:12px;line-height:1.5}
body.dark{background:#101a2b;color:#e8eef6}body.dark h2{color:#e8eef6}body.dark .muted,body.dark .tool small{color:#a8b6c8}body.dark .site,body.dark .tool,body.dark .news-card,body.dark .news-state{background:#1a2a40;color:#e8eef6;border-color:#30445e;box-shadow:none}body.dark .ico{background:#263a54;color:#e8eef6}body.dark .tip{background:#20334c;color:#e8eef6}body.dark .tip p{color:#b7c5d7}body.dark .news-filter{background:#1a2a40;color:#d9e3ef;border-color:#30445e}body.dark .news-filter.active{background:#e5683d;color:#fff;border-color:#e5683d}body.dark .refresh-news{background:#3a2c2a;color:#ffb39a}body.dark .news-time{color:#a8b6c8}body.dark .search{background:#1a2a40}body.dark .search input{color:#e8eef6}body.dark .search input::placeholder{color:#a8b6c8}body.dark .tool .ico{background:#3a2c2a;color:#ffb39a}@media(prefers-color-scheme:dark){body.system{background:#101a2b;color:#e8eef6}body.system h2{color:#e8eef6}body.system .muted,body.system .tool small{color:#a8b6c8}body.system .site,body.system .tool,body.system .news-card,body.system .news-state{background:#1a2a40;color:#e8eef6;border-color:#30445e;box-shadow:none}body.system .tip{background:#20334c;color:#e8eef6}body.system .tip p{color:#b7c5d7}body.system .news-filter{background:#1a2a40;color:#d9e3ef;border-color:#30445e}body.system .news-filter.active{background:#e5683d;color:#fff;border-color:#e5683d}body.system .search{background:#1a2a40}body.system .search input{color:#e8eef6}}
</style></head><body class="${themeClass}">
<section class="hero"><div class="brand">FOX BROWSER</div><h1>Browse beyond<br>the ordinary.</h1>
<p class="sub">A simpler, faster place to explore the web.</p>
<form class="search" action="${searchEngineBaseUrl()}" method="get">
<input name="${searchEngineQueryParameter()}" type="search" placeholder="Search or enter a website" autocomplete="off"><button type="submit">Search</button></form></section>
<main><div class="section"><h2>Quick access</h2><span class="muted">Your favourite places</span></div>
<div class="sites">
<a class="site" href="https://www.youtube.com"><div class="ico youtube"><svg viewBox="0 0 48 48" aria-hidden="true"><rect x="3" y="9" width="42" height="30" rx="9" fill="#FF0033"/><path d="M20 16.5v15L33 24z" fill="#fff"/></svg></div><span>YouTube</span></a>
<a class="site" href="https://web.whatsapp.com"><div class="ico whatsapp"><svg viewBox="0 0 48 48" aria-hidden="true"><path fill="#25D366" d="M24 4a19 19 0 0 0-16.4 28.6L5 43l10.7-2.5A19 19 0 1 0 24 4z"/><path fill="#fff" d="M18.2 14.8c-.5-1.1-1-1.1-1.5-1.1h-1.2c-.4 0-1.1.2-1.7.9s-2.2 2.1-2.2 5.1 2.2 5.9 2.5 6.3 4.3 6.9 10.6 9.4c5.2 2 6.3 1.6 7.4 1.5s3.5-1.4 4-2.8.5-2.6.3-2.8-.6-.4-1.3-.8l-4-1.9c-.5-.2-.9-.3-1.3.3s-1.5 1.9-1.9 2.3-.7.5-1.3.2a16 16 0 0 1-4.7-2.9 17.5 17.5 0 0 1-3.2-4c-.3-.6 0-.9.2-1.2l.9-1.1c.3-.4.4-.7.6-1.1s.1-.8 0-1.1z"/></svg></div><span>WhatsApp</span></a>
<a class="site" href="https://www.facebook.com"><div class="ico facebook"><svg viewBox="0 0 48 48" aria-hidden="true"><path fill="#1877F2" d="M24 4a20 20 0 1 0 2.8 39.8V28h-5v-5.8h5v-4.3c0-5 3-7.8 7.5-7.8 2.1 0 4.3.4 4.3.4v4.8h-2.4c-2.4 0-3.2 1.5-3.2 3.1v3.8h5.4l-.9 5.8H33v15.8A20 20 0 0 0 24 4z"/></svg></div><span>Facebook</span></a>
<a class="site" href="https://mail.google.com"><div class="ico gmail"><svg viewBox="0 0 48 48" aria-hidden="true"><path fill="#4285F4" d="M6 13v25h7V20z"/><path fill="#34A853" d="M35 20v18h7V13z"/><path fill="#EA4335" d="M6 13l3-3c1.5-1.5 3.8-1.5 5.4-.2L24 19l9.6-9.2c1.6-1.3 3.9-1.3 5.4.2l3 3-18 17z"/><path fill="#C5221F" d="M6 13l7 7v18H6z"/><path fill="#FBBC04" d="M35 20l7-7v25h-7z"/></svg></div><span>Gmail</span></a>
<a class="site" href="https://www.tiktok.com"><div class="ico tiktok"><svg viewBox="0 0 48 48" aria-hidden="true"><path fill="#25F4EE" d="M28 5h7c.4 4.2 2.7 7.2 7 8v7c-3.1-.1-6.1-1.2-8.5-3.1v13.5c0 7.3-5.4 12.1-12.1 12.1A11.4 11.4 0 0 1 10 31.1c0-6.4 5.2-11.4 11.8-11.4.8 0 1.6.1 2.4.3v7.3a5.4 5.4 0 1 0 3.8 5.2z"/><path fill="#FE2C55" d="M25 8h7c.4 4.2 2.7 7.2 7 8v7c-3.1-.1-6.1-1.2-8.5-3.1v13.5c0 7.3-5.4 12.1-12.1 12.1-2.8 0-5.3-1-7.2-2.7 1.8 1 3.8 1.5 5.8 1.5 6.7 0 12.1-4.8 12.1-12.1V18.7c-2.4-1.9-3.7-4.7-4.1-8.7z"/><path fill="#111" d="M25 5h7c.4 4.2 2.7 7.2 7 8v7c-3.1-.1-6.1-1.2-8.5-3.1v13.5c0 7.3-5.4 12.1-12.1 12.1A11.4 11.4 0 0 1 7 31.1c0-6.4 5.2-11.4 11.8-11.4.8 0 1.6.1 2.4.3v7.3a5.4 5.4 0 1 0 3.8 5.2z"/></svg></div><span>TikTok</span></a>
<a class="site" href="https://www.instagram.com"><div class="ico instagram"><svg viewBox="0 0 48 48" aria-hidden="true"><defs><linearGradient id="ig" x1="0" y1="1" x2="1" y2="0"><stop stop-color="#FFB02E"/><stop offset=".5" stop-color="#F02D75"/><stop offset="1" stop-color="#7655D9"/></linearGradient></defs><rect x="5" y="5" width="38" height="38" rx="11" fill="url(#ig)"/><rect x="13" y="13" width="22" height="22" rx="7" fill="none" stroke="#fff" stroke-width="3"/><circle cx="24" cy="24" r="5.5" fill="none" stroke="#fff" stroke-width="3"/><circle cx="32" cy="16" r="2" fill="#fff"/></svg></div><span>Instagram</span></a>
<a class="site" href="https://www.wikipedia.org"><div class="ico wikipedia"><svg viewBox="0 0 48 48" aria-hidden="true"><circle cx="24" cy="24" r="20" fill="#fff" stroke="#30363d" stroke-width="2"/><path fill="#30363d" d="M8 17h9v2h-2l4 12 4-12h-2v-2h9v2h-2l4 12 4-12h-2v-2h6v2h-2l-7 17h-2l-5-13-5 13h-2l-7-17h-2z"/></svg></div><span>Wikipedia</span></a>
<a class="site" href="https://chatgpt.com"><div class="ico chatgpt"><svg viewBox="0 0 48 48" aria-hidden="true"><path fill="none" stroke="#0D8B79" stroke-width="3.3" stroke-linecap="round" stroke-linejoin="round" d="M24 7a9 9 0 0 1 8.8 7.2 9 9 0 0 1 7.1 12.5 9 9 0 0 1-5.1 11.8A9 9 0 0 1 22 42a9 9 0 0 1-10.4-7.1 9 9 0 0 1-3.1-13.8A9 9 0 0 1 17 9.4 9 9 0 0 1 24 7z"/><path fill="none" stroke="#0D8B79" stroke-width="3" stroke-linecap="round" d="M24 15v18m-8-13 16 9M16 29l16-9"/></svg></div><span>ChatGPT</span></a>
</div><div class="news-head"><h2><span class="live-dot"></span>Top Stories</h2><button class="refresh-news" onclick="setFoxNewsLoading();window.FoxNews&&FoxNews.refresh()">↻ Refresh</button></div>
<div class="news-filters"><button class="news-filter active" onclick="filterFoxNews('All',this)">All</button><button class="news-filter" onclick="filterFoxNews('Nigeria',this)">🇳🇬 Nigeria</button><button class="news-filter" onclick="filterFoxNews('World',this)">🌍 World</button></div>
<div id="news-updated" style="font-size:10px;color:#8793a2;margin:0 0 12px 2px">Loading saved headlines…</div>
<div id="fox-news-list" class="news-list"><div class="news-state">Loading headlines…</div></div>
<div class="section" style="margin-top:27px"><h2>Your browser tools</h2><span class="muted">Manage your browsing</span></div>
<div class="tools">
<a class="tool" href="fox://bookmarks"><div class="ico">★</div><div><b>Bookmarks</b><small>Saved websites</small></div></a>
<a class="tool" href="fox://history"><div class="ico">◷</div><div><b>History</b><small>Recently visited</small></div></a>
<a class="tool" href="fox://downloads"><div class="ico">↓</div><div><b>Downloads</b><small>Your downloaded files</small></div></a>
<a class="tool" href="fox://home"><div class="ico">⌂</div><div><b>New tab</b><small>Start a fresh page</small></div></a>
</div><div class="tip"><b>Make the web yours</b><p>Save useful pages with ★ Save. Find them anytime in Bookmarks, or revisit pages from your History.</p></div></main>
<footer>FOX BROWSER · Made for everyday browsing</footer>
<script>
function setFoxNewsLoading(){const el=document.getElementById('news-updated');if(el)el.textContent='Checking for fresh headlines…';}
window.foxNewsItems=[];window.foxNewsRegion='All';
function filterFoxNews(region,button){window.foxNewsRegion=region;document.querySelectorAll('.news-filter').forEach(b=>b.classList.remove('active'));if(button)button.classList.add('active');renderFoxNews(window.foxNewsItems);}
setInterval(()=>{if(window.FoxNews)window.FoxNews.refresh();},60000);
function renderFoxNews(items){
 const el=document.getElementById('fox-news-list');if(!el)return;
 if(!items||!items.length){if(!el.children.length)el.innerHTML='<div class="news-state">Headlines are temporarily unavailable. Check your connection and try Refresh.</div>';return;}
 window.foxNewsItems=items;
 const visible=window.foxNewsRegion==='All'?items:items.filter(item=>(item.region||'World')===window.foxNewsRegion);
 el.innerHTML='';
 const stamp=document.getElementById('news-updated');if(stamp)stamp.textContent='Updated '+new Date().toLocaleTimeString();
 if(!visible.length){el.innerHTML='<div class="news-state">No '+window.foxNewsRegion+' headlines are available right now. Try Refresh.</div>';return;}
 visible.slice(0,12).forEach(item=>{
  const card=document.createElement('a');card.className='news-card';card.href='#';card.addEventListener('click',event=>{event.preventDefault();if(window.FoxNews)window.FoxNews.openArticle(item.url||'',item.title||'',item.source||'World News',item.published||'',item.image||'');});
  const imageWrap=document.createElement('div');imageWrap.className='news-image-wrap';
  if(item.image){
   const img=document.createElement('img');img.className='news-image';img.src=item.image;img.alt=item.title||'News photograph';img.loading='lazy';img.referrerPolicy='no-referrer';
   img.onerror=()=>{imageWrap.innerHTML='<div class="news-image-fallback">🌍</div>';};
   imageWrap.appendChild(img);
  }else{imageWrap.innerHTML='<div class="news-image-fallback">🌍</div>';}
  const imageLabel=document.createElement('span');imageLabel.className='news-image-label';imageLabel.textContent=(item.region||'World').toUpperCase()+' NEWS';imageWrap.appendChild(imageLabel);
  const content=document.createElement('div');content.className='news-content';
  const meta=document.createElement('div');meta.className='news-meta';meta.textContent=(item.region==='Nigeria'?'🇳🇬 Nigeria · ':'🌍 World · ')+(item.source||'News');
  const title=document.createElement('b');title.textContent=item.title||'News update';
  const time=document.createElement('span');time.className='news-time';time.textContent=item.published||'Latest update';
  content.append(meta,title,time);card.append(imageWrap,content);el.appendChild(card);
 });
}
try{const cached=JSON.parse(__CACHED_NEWS__);if(cached&&cached.length){renderFoxNews(cached);const stamp=document.getElementById('news-updated');if(stamp)stamp.textContent='Saved headlines · refreshing now';}}catch(e){}
</script></body></html>
    """.trimIndent().replace("__CACHED_NEWS__", JSONObject.quote(cachedNews))
    }


    private inner class NewsBridge(private val target: WebView) {
        @JavascriptInterface fun refresh() { runOnUiThread { fetchGlobalNews(target) } }
        @JavascriptInterface fun getCachedNews(): String = browserPrefs.getString("cached_global_news", "[]") ?: "[]"
        @JavascriptInterface fun openArticle(url: String, title: String, source: String, published: String, image: String) {
            runOnUiThread {
                if (!url.startsWith("https://")) Toast.makeText(this@MainActivity, "Article link unavailable", Toast.LENGTH_SHORT).show()
                else { pendingNewsReader = NewsReaderRequest(url, title, source, published, image); target.loadUrl(url) }
            }
        }
        @JavascriptInterface fun loadComments(articleUrl: String) {
            newsExecutor.execute {
                val rows = JSONArray()
                var error: String? = null
                var conn: HttpURLConnection? = null
                try {
                    val query = "/rest/v1/article_comments?select=id,display_name,comment,created_at&article_url=eq." + java.net.URLEncoder.encode(articleUrl, "UTF-8") + "&order=created_at.desc&limit=50"
                    conn = (URL(supabaseUrl + query).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"; connectTimeout = 10000; readTimeout = 10000
                        setRequestProperty("apikey", supabasePublishableKey)
                        setRequestProperty("Authorization", "Bearer " + supabasePublishableKey)
                    }
                    val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                    for (i in 0 until arr.length()) rows.put(arr.getJSONObject(i))
                } catch (e: Exception) { error = e.message ?: "Unable to load comments" }
                finally { conn?.disconnect() }
                val payload = JSONObject().put("comments", rows).put("error", error).toString()
                runOnUiThread { target.evaluateJavascript("window.foxCommentsLoaded && window.foxCommentsLoaded(${JSONObject.quote(payload)})", null) }
            }
        }
        @JavascriptInterface fun postComment(articleUrl: String, articleTitle: String, displayName: String, comment: String) {
            val name = displayName.trim(); val message = comment.trim()
            if (!articleUrl.startsWith("https://") || name.length !in 2..40 || message.length !in 2..1000) {
                runOnUiThread { target.evaluateJavascript("window.foxCommentPosted && window.foxCommentPosted(false, 'Please enter a valid name and comment.')", null) }
                return
            }
            newsExecutor.execute {
                var error: String? = null; var conn: HttpURLConnection? = null
                try {
                    conn = (URL(supabaseUrl + "/rest/v1/article_comments").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"; doOutput = true; connectTimeout = 10000; readTimeout = 10000
                        setRequestProperty("apikey", supabasePublishableKey)
                        setRequestProperty("Authorization", "Bearer " + supabasePublishableKey)
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Prefer", "return=minimal")
                    }
                    val body = JSONObject().put("article_url", articleUrl).put("article_title", articleTitle.take(300)).put("display_name", name).put("comment", message).toString()
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    val status = conn.responseCode
                    if (status !in 200..299) error = "Comment could not be posted (HTTP $status)."
                } catch (e: Exception) { error = e.message ?: "Unable to post comment" }
                finally { conn?.disconnect() }
                val errorArg = error?.let { JSONObject.quote(it) } ?: "null"
                runOnUiThread {
                    target.evaluateJavascript("window.foxCommentPosted && window.foxCommentPosted(${error == null}, $errorArg)", null)
                    if (error == null) target.evaluateJavascript("window.FoxNews && window.FoxNews.loadComments(${JSONObject.quote(articleUrl)})", null)
                }
            }
        }
    }

    private fun renderNewsReader(view: WebView, request: NewsReaderRequest) {
        val script = """
        (function(){
          const root=document.querySelector('[itemprop="articleBody"],article,main')||document.body;
          const title=document.querySelector('meta[property="og:title"]')?.content||document.title||__TITLE__;
          const desc=document.querySelector('meta[name="description"],meta[property="og:description"]')?.content||'';
          const blocks=[],images=[],seen=new Set();
          const addImage=img=>{let src=img.currentSrc||img.getAttribute('data-src')||img.getAttribute('data-lazy-src')||img.getAttribute('data-original')||img.getAttribute('src')||'';if(!src&&img.srcset)src=img.srcset.split(',')[0].trim().split(' ')[0];try{src=new URL(src,location.href).href}catch(e){return}if(!src.startsWith('https://')||/\.svg|pixel|tracking/i.test(src)||seen.has(src))return;seen.add(src);images.push(src);return src};
          root.querySelectorAll('h2,h3,p,blockquote,figure').forEach(node=>{
            const txt=(node.innerText||'').trim();
            if(node.tagName==='FIGURE'){const img=node.querySelector('img');if(img){const src=addImage(img);if(src)blocks.push('<figure><img src="'+src+'"><figcaption>'+(node.querySelector('figcaption')?.innerText||'')+'</figcaption></figure>')}return}
            if(txt.length>35){const tag=['H2','H3','BLOCKQUOTE'].includes(node.tagName)?node.tagName.toLowerCase():'p';blocks.push('<'+tag+'>'+txt.replace(/[&<>]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;'}[c]))+'</'+tag+'>');node.querySelectorAll('img').forEach(img=>{const src=addImage(img);if(src)blocks.push('<figure><img src="'+src+'"></figure>')})}
          });
          if(images.length===0)root.querySelectorAll('img').forEach(addImage);
          const hero=__IMAGE__;if(hero.startsWith('https://')&&!seen.has(hero)){seen.add(hero);images.unshift(hero)}
          const gallery=images.map(src=>'<figure><img loading="lazy" src="'+src+'"><figcaption>Article photograph</figcaption></figure>').join('');
          const original=__URL__;
          const css='*{box-sizing:border-box}body{margin:0;background:#f3f6fa;color:#1b2b40;font-family:Georgia,serif}.top{background:linear-gradient(145deg,#101a2b,#203b5b);color:white;padding:22px 20px 25px}.brand{font:700 11px Arial;letter-spacing:2px;color:#f5a17e}.kicker{font:700 10px Arial;color:#e5683d;margin-top:24px}h1{font:700 27px/1.2 Arial;margin:10px 0 12px}.meta{font:12px Arial;color:#c5d2e0}.actions{display:flex;gap:8px;flex-wrap:wrap;margin-top:18px}.actions a,.actions button{border:0;border-radius:10px;padding:10px 12px;font:700 11px Arial;text-decoration:none;background:white;color:#1d3048}.actions a{background:#e5683d;color:white}.content{max-width:720px;margin:auto;padding:20px 18px 45px}.dek{font:16px/1.6 Arial;color:#62748a}.article{font-size:18px;line-height:1.78}.article p{margin:0 0 20px}.article h2,.article h3{font:700 20px/1.35 Arial;margin:28px 0 12px}figure{margin:22px 0}figure img{width:100%;height:auto;max-height:480px;object-fit:cover;border-radius:14px;background:#e2e8ef}figcaption{font:11px Arial;color:#8290a2;margin-top:7px}.gallery{border-top:1px solid #dfe6ee;margin-top:28px;padding-top:15px}.footer{font:11px Arial;color:#8795a6;margin-top:28px}body.large .article{font-size:21px}body.dark{background:#111b29;color:#e7edf5}body.dark .dek{color:#aab8c9}.comments{font:14px Arial;margin:28px 0 34px;padding:22px 18px;background:#fff;border:2px solid #e5683d;border-top:7px solid #e5683d;border-radius:16px;box-shadow:0 8px 24px rgba(16,26,43,.09);scroll-margin-top:18px}.discussion-kicker{font:800 10px Arial;letter-spacing:2px;color:#e5683d;margin-bottom:9px}.comments h2{font:800 22px/1.2 Arial;margin:0 0 8px;color:#172b45}.comment-note,.comment-status{font:13px/1.5 Arial;color:#64748b;margin:0 0 12px}.comments input,.comments textarea{width:100%;padding:13px;border:1px solid #cbd5e1;border-radius:10px;font:14px Arial;margin:7px 0 10px}.comments textarea{min-height:110px;resize:vertical}.comments button{border:0;border-radius:10px;background:#e5683d;color:white;font:700 14px Arial;padding:13px 18px;min-height:46px}.comment-item{border-top:1px solid #e8edf3;padding:13px 0}.comment-author{font-weight:700}.comment-date{font-size:11px;color:#8795a6;margin-left:8px}.comment-text{white-space:pre-wrap;line-height:1.5;margin-top:6px}body.dark .comments{background:#192638;color:#e7edf5;border-color:#e5683d}body.dark .comments h2{color:#e7edf5}body.dark .comments input,body.dark .comments textarea{background:#111b29;color:#e7edf5}.comments input,.comments textarea{width:100%;padding:12px;border:1px solid #d7e0ea;border-radius:10px;font:14px Arial;margin:6px 0 10px}.comments textarea{min-height:90px}.comments button{border:0;border-radius:10px;background:#e5683d;color:white;font-weight:700;padding:12px 16px}.comment-item{border-top:1px solid #e8edf3;padding:13px 0}.comment-author{font-weight:700}.comment-date{font-size:11px;color:#8795a6;margin-left:8px}.comment-text{white-space:pre-wrap;line-height:1.5;margin-top:6px}body.dark .comments{background:#192638;color:#e7edf5}body.dark .comments input,body.dark .comments textarea{background:#111b29;color:#e7edf5}';
          const safeBlocks=blocks.length?blocks.join(''):'<p>Fox could not extract the full text from this publisher. Use the original article link to continue reading.</p>';
          document.open();document.write('<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>'+title+'</title><style>'+css+'</style></head><body><header class="top"><div class="brand">FOX BROWSER · NEWS READER</div><div class="kicker">__SOURCE__</div><h1>'+title+'</h1><div class="meta">__PUBLISHED__</div><div class="actions"><a href="'+original+'">Continue to official site ↗</a><button onclick="document.body.classList.toggle(\'large\')">A+ Text</button><button onclick="document.body.classList.toggle(\'dark\')">Reading theme</button></div></header><main class="content">'+(desc?'<p class="dek">'+desc+'</p>':'')+'<article class="article">'+safeBlocks+'</article><section class="comments" id="comments"><div class="discussion-kicker">HAVE YOUR SAY</div><h2>Join the Discussion <span id="comment-count">(0)</span></h2><p class="comment-note">Share your thoughts on this story. Your comment will be visible to other Fox Browser readers.</p><form id="comment-form"><input id="comment-name" maxlength="40" minlength="2" placeholder="Your display name" required><textarea id="comment-message" maxlength="1000" minlength="2" placeholder="What do you think about this story?" required></textarea><button id="comment-submit" type="submit">Post comment</button></form><div id="comment-status" class="comment-status">Loading comments…</div><div id="comment-list"></div></section><section class="gallery"><h2>More images from this story</h2>'+gallery+'</section><div class="footer">Content and photographs belong to the original publisher. Some publishers may limit access.</div></main><script>const articleUrl=__COMMENT_URL__;const articleTitle=__COMMENT_TITLE__;function esc(v){return String(v??"").replace(/[&<>"]/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}[c]))}window.foxCommentsLoaded=function(raw){const d=JSON.parse(raw),list=document.getElementById("comment-list"),status=document.getElementById("comment-status");if(d.error){status.textContent="Could not load comments. Check your connection.";return}const a=d.comments||[];document.getElementById("comment-count").textContent="("+a.length+")";status.textContent=a.length?"Latest comments":"Be the first to comment.";list.innerHTML=a.map(c=>'<div class="comment-item"><b class="comment-author">'+esc(c.display_name)+'</b><span class="comment-date">'+esc(new Date(c.created_at).toLocaleString())+'</span><div class="comment-text">'+esc(c.comment)+'</div></div>').join("")};window.foxCommentPosted=function(ok,msg){document.getElementById("comment-status").textContent=ok?"Comment posted.":(msg||"Unable to post comment.")};document.getElementById("comment-form").addEventListener("submit",e=>{e.preventDefault();const n=document.getElementById("comment-name").value.trim(),m=document.getElementById("comment-message").value.trim();document.getElementById("comment-status").textContent="Posting…";window.FoxNews.postComment(articleUrl,articleTitle,n,m)});window.FoxNews.loadComments(articleUrl);</script></body></html>');document.close();
        })();
        """.trimIndent()
            .replace("__TITLE__", JSONObject.quote(request.title))
            .replace("__IMAGE__", JSONObject.quote(request.image))
            .replace("__URL__", JSONObject.quote(request.url))
            .replace("__SOURCE__", request.source.uppercase().replace("<", "").replace(">", ""))
            .replace("__PUBLISHED__", request.published.replace("<", "").replace(">", ""))
            .replace("__COMMENT_URL__", JSONObject.quote(request.url))
            .replace("__COMMENT_TITLE__", JSONObject.quote(request.title))
        view.evaluateJavascript(script, null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openNewsNotification(intent)
    }

    private fun openNewsNotification(sourceIntent: Intent?) {
        val url = sourceIntent?.getStringExtra(FoxNewsNotificationWorker.EXTRA_URL) ?: return
        if (!url.startsWith("https://")) return
        val request = NewsReaderRequest(
            url,
            sourceIntent.getStringExtra(FoxNewsNotificationWorker.EXTRA_TITLE).orEmpty(),
            sourceIntent.getStringExtra(FoxNewsNotificationWorker.EXTRA_SOURCE).orEmpty(),
            sourceIntent.getStringExtra(FoxNewsNotificationWorker.EXTRA_PUBLISHED).orEmpty(),
            ""
        )
        val webView = activeTab?.webView ?: return
        pendingNewsReader = request
        webView.post { webView.loadUrl(url) }
    }

    @Volatile private var newsFetchInProgress = false

    private fun fetchGlobalNews(target: WebView?) {
        if (target == null || newsFetchInProgress) return
        newsFetchInProgress = true
        newsExecutor.execute {
            val feeds = listOf(
                Triple("Premium Times", "https://www.premiumtimesng.com/feed/", "Nigeria"),
                Triple("Channels TV", "https://www.channelstv.com/feed/", "Nigeria"),
                Triple("Punch", "https://punchng.com/feed/", "Nigeria"),
                Triple("TheCable", "https://www.thecable.ng/feed/", "Nigeria"),
                Triple("Al Jazeera", "https://www.aljazeera.com/xml/rss/all.xml", "World"),
                Triple("BBC World", "https://feeds.bbci.co.uk/news/world/rss.xml", "World"),
                Triple("The Guardian", "https://www.theguardian.com/world/rss", "World"),
                Triple("NPR World", "https://feeds.npr.org/1004/rss.xml", "World"),
                Triple("Deutsche Welle", "https://rss.dw.com/rdf/rss-en-all", "World"),
                Triple("France 24", "https://www.france24.com/en/rss", "World")
            )
            val articles = JSONArray()
            val sourceFeeds = mutableListOf<JSONArray>()
            fun publishAvailableHeadlines() {
                val partial = JSONArray()
                for (itemIndex in 0 until 8) {
                    for (sourceItems in sourceFeeds) {
                        if (itemIndex < sourceItems.length()) partial.put(sourceItems.getJSONObject(itemIndex))
                    }
                }
                if (partial.length() > 0) {
                    val partialPayload = partial.toString()
                    runOnUiThread {
                        if (!isFinishing) target.evaluateJavascript("window.renderFoxNews && window.renderFoxNews($partialPayload)", null)
                    }
                }
            }
            for ((source, feedUrl, region) in feeds) {
                val sourceArticles = JSONArray()
                try {
                    val connection = URL(feedUrl).openConnection() as HttpURLConnection
                    connection.connectTimeout = 1200
                    connection.readTimeout = 1400
                    connection.requestMethod = "GET"
                    connection.setRequestProperty("User-Agent", "FoxBrowser/1.0 (Android)")
                    connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
                    try {
                        connection.inputStream.use { stream ->
                            val parser = Xml.newPullParser()
                            parser.setInput(stream, null)
                            var event = parser.eventType
                            var inItem = false
                            var field = ""
                            var title = ""
                            var link = ""
                            var published = ""
                            var description = ""
                            var imageUrl = ""
                            while (event != XmlPullParser.END_DOCUMENT && sourceArticles.length() < 8) {
                                when (event) {
                                    XmlPullParser.START_TAG -> {
                                        val tag = parser.name.substringAfter(':').lowercase()
                                        when (tag) {
                                            "item", "entry" -> {
                                                inItem = true
                                                title = ""
                                                link = ""
                                                published = ""
                                                description = ""
                                                imageUrl = ""
                                            }
                                            "thumbnail", "content", "enclosure" -> if (inItem && imageUrl.isBlank()) {
                                                val candidate = parser.getAttributeValue(null, "url")
                                                    ?: parser.getAttributeValue(null, "href")
                                                if (!candidate.isNullOrBlank() && (candidate.startsWith("https://") || candidate.startsWith("http://"))) {
                                                    imageUrl = candidate
                                                }
                                            }
                                            "title", "link", "pubdate", "published", "updated", "description", "summary", "encoded" -> if (inItem) {
                                                field = tag
                                                if (tag == "link") {
                                                    val href = parser.getAttributeValue(null, "href")
                                                    if (!href.isNullOrBlank()) link = href
                                                }
                                            }
                                        }
                                    }
                                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inItem) {
                                        when (field) {
                                            "title" -> title += parser.text
                                            "link" -> link += parser.text
                                            "pubdate", "published", "updated" -> published += parser.text
                                            "description", "summary", "encoded" -> description += parser.text
                                        }
                                    }
                                    XmlPullParser.END_TAG -> {
                                        when (parser.name.substringAfter(':').lowercase()) {
                                            "title", "link", "pubdate", "published", "updated", "description", "summary", "encoded" -> field = ""
                                            "item", "entry" -> {
                                                if (imageUrl.isBlank()) {
                                                    val match = Regex("(?i)<img[^>]+src=['\"]([^'\"]+)['\"]").find(description)
                                                    imageUrl = match?.groupValues?.getOrNull(1).orEmpty()
                                                }
                                                if (title.isNotBlank() && link.startsWith("https://")) {
                                                    sourceArticles.put(JSONObject().apply {
                                                        put("title", title.trim())
                                                        put("url", link.trim())
                                                        put("source", source)
                                                        put("region", region)
                                                        put("published", published.trim())
                                                        put("image", imageUrl.trim())
                                                    })
                                                }
                                                inItem = false
                                            }
                                        }
                                    }
                                }
                                event = parser.next()
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                } catch (_: Exception) {
                    // A failed feed does not prevent headlines from other publishers.
                }
                sourceFeeds.add(sourceArticles)
                publishAvailableHeadlines()
            }
            // Round-robin sources so a prolific publisher cannot crowd out the others.
            for (itemIndex in 0 until 8) {
                for (sourceItems in sourceFeeds) {
                    if (itemIndex < sourceItems.length()) articles.put(sourceItems.getJSONObject(itemIndex))
                }
            }
            val payload = articles.toString()
            if (articles.length() > 0) {
                val cache = JSONArray()
                for (i in 0 until minOf(articles.length(), 36)) cache.put(articles.getJSONObject(i))
                browserPrefs.edit().putString("cached_global_news", cache.toString()).apply()
            }
            runOnUiThread {
                if (!isFinishing) {
                    target.evaluateJavascript("window.renderFoxNews && window.renderFoxNews($payload)", null)
                }
                newsFetchInProgress = false
            }
        }
    }

    private fun switchToTab(tabId: Int) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val previousIndex = tabs.indexOfFirst { it.id == activeTabId }
        val nextIndex = tabs.indexOf(tab)
        val direction = if (nextIndex >= previousIndex) 1f else -1f
        val oldView = activeTab?.webView
        activeTabId = tabId
        tab.lastActiveAt = System.currentTimeMillis()
        archiveExpiredTabs()
        persistOpenTabs()
        (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
        pageContainer.animate().cancel()
        pageContainer.alpha = 0.82f
        pageContainer.translationX = dp(24).toFloat() * direction
        pageContainer.removeAllViews()
        pageContainer.addView(tab.webView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        pageContainer.animate().alpha(1f).translationX(0f).setDuration(190).start()
        pullToRefresh.isRefreshing = false
        addressBar.setText(if (tab.webView.url == homeUrl) "" else tab.webView.url.orEmpty())
        pageTitle.text = if (tab.webView.url == homeUrl) "Fox Home" else (tab.webView.title ?: tab.title)
        progressBar.visibility = View.GONE
        refreshTabStrip()
        updateTabOverviewLabel()
    }

    private fun closeTab(tabId: Int) {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index < 0) return
        val closing = tabs[index]
        val closedUrl = closing.webView.url
        if (!closedUrl.isNullOrBlank() && closedUrl != homeUrl && !closedUrl.startsWith("data:")) {
            recentlyClosedTabs.addFirst(closedUrl to closing.title)
            while (recentlyClosedTabs.size > 10) recentlyClosedTabs.removeLast()
        }
        pageContainer.removeView(closing.webView)
        closing.webView.stopLoading()
        homeRecoveryAttempts.remove(closing.id)
        closing.webView.destroy()
        tabs.removeAt(index)
        persistOpenTabs()

        if (tabs.isEmpty()) {
            createTab()
            return
        }
        if (activeTabId == tabId) {
            val nextIndex = (index - 1).coerceAtLeast(0).coerceAtMost(tabs.lastIndex)
            switchToTab(tabs[nextIndex].id)
        } else {
            refreshTabStrip()
        }
    }

    private fun refreshTabStrip() {
        if (!::tabStrip.isInitialized) return
        tabStrip.removeAllViews()
        tabs.forEach { tab ->
            val selected = tab.id == activeTabId
            val tabButton = Button(this).apply {
                text = (if (selected) "● " else "") +
                    tab.title.take(13) + "  ×"
                textSize = 11f
                isAllCaps = false
                minHeight = dp(38)
                setPadding(dp(8), 0, dp(8), 0)
                setTextColor(if (selected) Color.WHITE else Color.DKGRAY)
                setBackgroundColor(
                    if (selected) Color.rgb(42, 49, 67) else Color.rgb(225, 228, 234)
                )
                setOnClickListener {
                    if (tab.id == activeTabId) closeTab(tab.id)
                    else switchToTab(tab.id)
                }
            }
            tabStrip.addView(tabButton, LinearLayout.LayoutParams(
                dp(142), dp(38)
            ).apply { marginEnd = dp(5) })
        }
    }

    private fun updateTabLabelFor(view: WebView?) {
        val tab = tabs.firstOrNull { it.webView === view } ?: return
        tab.title = view?.title?.takeIf { it.isNotBlank() } ?: "New tab"
        refreshTabStrip()
    }

    private fun loadFromAddressBar() {
        val input = addressBar.text.toString().trim()
        if (input.isBlank()) return
        val url = when {
            input.startsWith("https://", true) || input.startsWith("http://", true) -> input
            input.contains(".") && !input.contains(" ") -> "https://$input"
            else -> BrowserPrefs.searchUrl(this, input)
        }
        activeTab?.webView?.loadUrl(url)
        addressBar.clearFocus()
    }



    private fun addBookmark() {
        val webView = activeTab?.webView ?: return
        val url = webView.url
        if (url.isNullOrBlank() || url == homeUrl || url.startsWith("data:")) {
            Toast.makeText(this, "Open a webpage before saving a bookmark", Toast.LENGTH_SHORT).show()
            return
        }
        val entries = readEntries(KEY_BOOKMARKS)
        if ((0 until entries.length()).any { entries.optJSONObject(it)?.optString("url") == url }) {
            Toast.makeText(this, "This page is already bookmarked", Toast.LENGTH_SHORT).show()
            return
        }
        val pair = createFeatureDialog("Save bookmark", "Keep this page one tap away")
        val dialog = pair.first
        val body = pair.second
        body.addView(TextView(this).apply {
            text = "PAGE TITLE"
            textSize = 10f
            letterSpacing = 1.1f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF8492A4.toInt())
            setPadding(dp(3), 0, 0, dp(7))
        })
        val titleInput = EditText(this).apply {
            setText(webView.title?.takeIf { it.isNotBlank() } ?: url)
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = featureSurface(Color.WHITE, 13, 0xFFE5EAF0.toInt())
        }
        body.addView(titleInput, featureMargins(dp(50), bottom = 15))
        body.addView(TextView(this).apply {
            text = "WEBSITE ADDRESS"
            textSize = 10f
            letterSpacing = 1.1f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF8492A4.toInt())
            setPadding(dp(3), 0, 0, dp(7))
        })
        body.addView(TextView(this).apply {
            text = url
            textSize = 12f
            setTextColor(0xFF52657C.toInt())
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = featureSurface(0xFFEDF1F6.toInt(), 13)
        }, featureMargins(bottom = 20))
        body.addView(featureActionButton("Save bookmark", true) {
            val title = titleInput.text.toString().trim().ifBlank { url }
            entries.put(JSONObject().put("title", title).put("url", url))
            browserPrefs.edit().putString(KEY_BOOKMARKS, entries.toString()).apply()
            dialog.dismiss()
            Toast.makeText(this, "Bookmark saved", Toast.LENGTH_SHORT).show()
        })
        dialog.show()
    }

    private fun recordHistory(title: String, url: String) {
        if (url.isBlank() || url == "about:blank") return
        val items = readEntries(KEY_HISTORY)
        if (items.length() > 0 && items.optJSONObject(0)?.optString("url") == url) return
        items.put(JSONObject().put("title", title.ifBlank { url }).put("url", url))
        val limited = JSONArray()
        for (i in 0 until minOf(items.length(), 100)) limited.put(items.getJSONObject(i))
        browserPrefs.edit().putString(KEY_HISTORY, limited.toString()).apply()
    }

    private fun readEntries(key: String): JSONArray {
        return try { JSONArray(browserPrefs.getString(key, "[]")) }
        catch (_: Exception) { JSONArray() }
    }


    private fun showSavedPages(history: Boolean) {
        val key = if (history) KEY_HISTORY else KEY_BOOKMARKS
        val heading = if (history) "Browsing history" else "Bookmarks"
        val subtitle = if (history) "Pages you have recently visited" else "Your saved websites, all in one place"
        val entries = readEntries(key)
        val pair = createFeatureDialog(heading, subtitle)
        val dialog = pair.first
        val body = pair.second
        val search = EditText(this).apply {
            hint = if (history) "Search history" else "Search bookmarks"
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(15), dp(12), dp(15), dp(12))
            background = featureSurface(Color.WHITE, 14, 0xFFE5EAF0.toInt())
        }
        body.addView(search, featureMargins(dp(48), bottom = 12))
        val count = TextView(this).apply {
            text = entries.length().toString() + " SAVED ITEMS"
            textSize = 10f
            letterSpacing = 1.1f
            setTextColor(0xFF8492A4.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(3), 0, 0, dp(8))
        }
        body.addView(count)
        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(listContainer)
        fun render(query: String = "") {
            listContainer.removeAllViews()
            var shown = 0
            for (i in 0 until entries.length()) {
                val item = entries.optJSONObject(i) ?: continue
                val title = item.optString("title", item.optString("url"))
                val url = item.optString("url")
                if (!title.contains(query, true) && !url.contains(query, true)) continue
                shown++
                listContainer.addView(featureRow(if (history) "◷" else "★", title, url) {
                    if (url.isNotBlank()) {
                        activeTab?.webView?.loadUrl(url)
                        dialog.dismiss()
                    }
                }, featureMargins(bottom = 8))
            }
            if (shown == 0) listContainer.addView(featureEmptyState(
                if (entries.length() == 0) "Nothing here yet" else "No matching pages",
                if (history) "Websites you visit will appear here." else "Save a page with the bookmark tool to find it here."
            ))
            count.text = shown.toString() + " ITEMS"
        }
        render()
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { render(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        footer.addView(TextView(this).apply {
            text = "Fox Browser"
            textSize = 11f
            setTextColor(0xFF8492A4.toInt())
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        footer.addView(featureActionButton(if (history) "Clear history" else "Clear bookmarks", false) {
            browserPrefs.edit().remove(key).apply()
            dialog.dismiss()
            Toast.makeText(this, heading + " cleared", Toast.LENGTH_SHORT).show()
        })
        body.addView(footer)
        dialog.show()
    }

    private fun startFileDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        try {
            val downloadUri = Uri.parse(url)
            if (downloadUri.scheme != "http" && downloadUri.scheme != "https") {
                Toast.makeText(this, "This download link is not supported", Toast.LENGTH_LONG).show()
                return
            }

            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val sourcePage = activeTab?.webView?.url
            val request = DownloadManager.Request(downloadUri).apply {
                setTitle(fileName)
                setDescription("Downloading with Fox Browser")
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                setDestinationInExternalFilesDir(
                    this@MainActivity,
                    Environment.DIRECTORY_DOWNLOADS,
                    fileName
                )
                if (!mimeType.isNullOrBlank()) setMimeType(mimeType)

                // Many download hosts reject direct requests unless browser session
                // cookies, user agent and the page that initiated the download are sent.
                val cookieManager = android.webkit.CookieManager.getInstance()
                cookieManager.flush()
                val cookie = cookieManager.getCookie(url)
                if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
                if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                if (!sourcePage.isNullOrBlank()) addRequestHeader("Referer", sourcePage)
                addRequestHeader("Accept", "*/*")
            }

            // Keep Android's download notification visible while downloading.
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)

            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = manager.enqueue(request)
            if (downloadId == -1L) {
                Toast.makeText(this, "Android could not start this download", Toast.LENGTH_LONG).show()
            } else {
                showDownloadStartedNotification(downloadId, fileName)
                Toast.makeText(this, "Download started: $fileName", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Unable to start download: ${e.localizedMessage ?: "check the download link"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }


    private fun showDownloadStartedNotification(downloadId: Long, fileName: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7410)
            return
        }
        val channelId = "fox_downloads"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId, "Fox Browser downloads", android.app.NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Download activity and completion alerts" }
            getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            android.app.Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Download started")
            .setContentText(fileName)
            .setStyle(android.app.Notification.BigTextStyle().bigText("$fileName is downloading in Fox Browser."))
            .setOngoing(true)
            .setAutoCancel(false)
            .build()
        val notificationId = (downloadId % Int.MAX_VALUE).toInt()
        getSystemService(android.app.NotificationManager::class.java).notify(notificationId, notification)
    }

    private data class DownloadSnapshot(
        val id: Long,
        val title: String,
        val status: Int,
        val downloaded: Long,
        val total: Long
    )

    private fun readDownloadSnapshots(manager: DownloadManager): List<DownloadSnapshot> {
        val rows = mutableListOf<DownloadSnapshot>()
        val cursor = manager.query(DownloadManager.Query())
        try {
            val idColumn = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
            val titleColumn = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
            val statusColumn = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val downloadedColumn = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalColumn = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            while (cursor.moveToNext()) {
                rows.add(
                    DownloadSnapshot(
                        cursor.getLong(idColumn),
                        cursor.getString(titleColumn) ?: "Downloaded file",
                        cursor.getInt(statusColumn),
                        cursor.getLong(downloadedColumn).coerceAtLeast(0L),
                        cursor.getLong(totalColumn).coerceAtLeast(0L)
                    )
                )
            }
        } finally {
            cursor.close()
        }
        return rows
    }

    private fun formatDownloadBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
        return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    }

    private fun downloadStatusText(status: Int): String = when (status) {
        DownloadManager.STATUS_PENDING -> "Queued"
        DownloadManager.STATUS_RUNNING -> "Downloading"
        DownloadManager.STATUS_PAUSED -> "Paused"
        DownloadManager.STATUS_SUCCESSFUL -> "Completed"
        DownloadManager.STATUS_FAILED -> "Failed"
        else -> "Preparing"
    }

    private fun showDownloads() {
        val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        val initialRows = readDownloadSnapshots(manager)
        val pair = createFeatureDialog("Downloads", "Manage files saved from the web")
        val dialog = pair.first
        val body = pair.second
        body.addView(TextView(this).apply {
            text = initialRows.size.toString() + " FILE" + if (initialRows.size == 1) "" else "S"
            textSize = 10f
            letterSpacing = 1.1f
            setTextColor(0xFF8492A4.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(3), dp(2), 0, dp(10))
        })

        val progressViews = mutableMapOf<Long, ProgressBar>()
        val detailViews = mutableMapOf<Long, TextView>()
        val statusViews = mutableMapOf<Long, TextView>()
        val lastBytes = mutableMapOf<Long, Long>()
        val lastTimes = mutableMapOf<Long, Long>()
        val speedValues = mutableMapOf<Long, Long>()

        if (initialRows.isEmpty()) {
            body.addView(featureEmptyState("No downloads yet", "Files you download from websites will appear here, with live progress, file size and download speed."))
        } else {
            initialRows.forEach { row ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(13), dp(12), dp(13), dp(12))
                    background = featureSurface(Color.WHITE, 15, 0xFFE8EDF3.toInt())
                }
                val line = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                line.addView(TextView(this).apply {
                    text = "↓"
                    textSize = 23f
                    gravity = Gravity.CENTER
                    setTextColor(0xFFE5683D.toInt())
                    background = featureSurface(0xFFFFF0E9.toInt(), 12)
                }, LinearLayout.LayoutParams(dp(42), dp(42)))
                val labels = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(11), 0, 0, 0)
                }
                labels.addView(TextView(this).apply {
                    text = row.title
                    textSize = 13f
                    maxLines = 2
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(0xFF1D2D42.toInt())
                })
                val statusView = TextView(this).apply {
                    text = downloadStatusText(row.status)
                    textSize = 11f
                    setTextColor(0xFF8492A4.toInt())
                    setPadding(0, dp(4), 0, 0)
                }
                val detailView = TextView(this).apply {
                    text = if (row.total > 0) "${formatDownloadBytes(row.downloaded)} / ${formatDownloadBytes(row.total)} · 0 B/s · ${(row.downloaded * 100 / row.total).toInt()}%" else "${formatDownloadBytes(row.downloaded)} downloaded · Speed calculating…"
                    textSize = 10f
                    setTextColor(0xFF64758A.toInt())
                    setPadding(0, dp(3), 0, 0)
                }
                labels.addView(statusView)
                labels.addView(detailView)
                line.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                line.addView(TextView(this).apply {
                    text = "›"
                    textSize = 25f
                    setTextColor(0xFF8492A4.toInt())
                })
                card.addView(line)
                val meter = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = if (row.total > 0) (row.downloaded * 100 / row.total).toInt().coerceIn(0, 100) else 0
                    isIndeterminate = row.status == DownloadManager.STATUS_RUNNING && row.total <= 0
                    progressTintList = android.content.res.ColorStateList.valueOf(0xFFE5683D.toInt())
                }
                card.addView(meter, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5)).apply {
                    topMargin = dp(11)
                })
                progressViews[row.id] = meter
                detailViews[row.id] = detailView
                statusViews[row.id] = statusView
                card.setOnClickListener {
                    if (row.status == DownloadManager.STATUS_SUCCESSFUL) openDownloadedFile(manager, row.id)
                    else Toast.makeText(this, statusView.text, Toast.LENGTH_SHORT).show()
                }
                body.addView(card, featureMargins(bottom = 9))
            }
        }

        body.addView(featureActionButton("Refresh downloads", true) {
            dialog.dismiss()
            showDownloads()
        }, featureMargins(top = 8))

        val downloadHandler = Handler(Looper.getMainLooper())
        val updater = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val now = System.currentTimeMillis()
                val currentRows = readDownloadSnapshots(manager)
                currentRows.forEach { row ->
                    val previousBytes = lastBytes[row.id]
                    val previousTime = lastTimes[row.id]
                    if (previousBytes != null && previousTime != null && now > previousTime && row.downloaded >= previousBytes) {
                        speedValues[row.id] = ((row.downloaded - previousBytes) * 1000L / (now - previousTime)).coerceAtLeast(0L)
                    }
                    lastBytes[row.id] = row.downloaded
                    lastTimes[row.id] = now

                    val meter = progressViews[row.id] ?: return@forEach
                    val status = downloadStatusText(row.status)
                    statusViews[row.id]?.apply {
                        text = status
                        setTextColor(if (row.status == DownloadManager.STATUS_FAILED) 0xFFC34F42.toInt() else 0xFF8492A4.toInt())
                    }
                    val speed = speedValues[row.id] ?: 0L
                    val sizeText = if (row.total > 0) "${formatDownloadBytes(row.downloaded)} / ${formatDownloadBytes(row.total)}" else "${formatDownloadBytes(row.downloaded)} downloaded"
                    val speedText = if (row.status == DownloadManager.STATUS_RUNNING) "${formatDownloadBytes(speed)}/s" else status
                    val percent = if (row.total > 0) (row.downloaded * 100 / row.total).toInt().coerceIn(0, 100) else 0
                    detailViews[row.id]?.text = if (row.total > 0) "$sizeText · $speedText · $percent%" else "$sizeText · $speedText"
                    meter.isIndeterminate = row.status == DownloadManager.STATUS_RUNNING && row.total <= 0
                    if (!meter.isIndeterminate) meter.progress = percent
                }
                downloadHandler.postDelayed(this, 700L)
            }
        }
        dialog.setOnDismissListener { downloadHandler.removeCallbacks(updater) }
        dialog.show()
        downloadHandler.post(updater)
    }

    private fun openDownloadedFile(manager: DownloadManager, downloadId: Long) {
        try {
            val query = DownloadManager.Query().setFilterById(downloadId)
            manager.query(query).use { cursor ->
                if (!cursor.moveToFirst()) return
                val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                if (cursor.getInt(statusIndex) != DownloadManager.STATUS_SUCCESSFUL) {
                    Toast.makeText(this, "This download is not complete yet", Toast.LENGTH_SHORT).show()
                    return
                }
            }
            val uri = manager.getUriForDownloadedFile(downloadId) ?: return
            val mime = manager.getMimeTypeForDownloadedFile(downloadId) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareCurrentPage() {
        val url = activeTab?.webView?.url ?: return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(sendIntent, "Share page"))
    }

    private fun makeBottomButton(symbol: String, label: String, action: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(3))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(12).toFloat()
            }
            addView(TextView(this@MainActivity).apply {
                text = symbol
                textSize = 23f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(35, 49, 69))
            })
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(100, 112, 128))
            })
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
    }

    private fun showTabSwitcher() {
        archiveExpiredTabs()
        if (tabs.isEmpty()) {
            createTab()
            return
        }
        val scroll = android.widget.ScrollView(this).apply {
            setBackgroundColor(Color.rgb(239, 243, 248))
            isFillViewport = true
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(16))
        }
        val grid = android.widget.GridLayout(this).apply {
            columnCount = 2
            setPadding(dp(2), dp(2), dp(2), dp(10))
            useDefaultMargins = false
        }
        tabs.toList().forEachIndexed { index, tab ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = dp(15).toFloat()
                    setStroke(dp(1), if (tab.id == activeTabId) 0xFFF06A43.toInt() else 0xFFE1E7EF.toInt())
                }
                elevation = dp(2).toFloat()
            }
            val cardTop = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            cardTop.addView(TextView(this).apply {
                text = (index + 1).toString()
                textSize = 11f
                setTextColor(0xFF77869A.toInt())
            }, LinearLayout.LayoutParams(0, dp(28), 1f))
            cardTop.addView(TextView(this).apply {
                text = "×"
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(0xFF68778A.toInt())
                setOnClickListener {
                    closeTab(tab.id)
                    if (tabs.isEmpty()) createTab()
                    dialogRefreshTabCards()
                }
            }, LinearLayout.LayoutParams(dp(30), dp(30)))
            card.addView(cardTop)
            val preview = android.widget.ImageView(this).apply {
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(0xFFE8EDF3.toInt())
                contentDescription = "Preview of ${tab.title}"
                val source = tab.webView
                if (source.width > 0 && source.height > 0) {
                    try {
                        val bitmap = android.graphics.Bitmap.createBitmap(
                            360, 220, android.graphics.Bitmap.Config.RGB_565
                        )
                        val canvas = android.graphics.Canvas(bitmap)
                        canvas.scale(360f / source.width, 220f / source.height)
                        source.draw(canvas)
                        setImageBitmap(bitmap)
                    } catch (_: Exception) { }
                }
            }
            card.addView(preview, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(112)
            ))
            card.addView(TextView(this).apply {
                text = tab.title.ifBlank { "New tab" }
                textSize = 13f
                setTextColor(0xFF1B2A3E.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
                maxLines = 2
                setPadding(dp(2), dp(9), dp(2), dp(3))
            })
            card.addView(TextView(this).apply {
                text = tab.webView.url?.take(34) ?: "New tab"
                textSize = 10f
                setTextColor(0xFF8290A2.toInt())
                maxLines = 1
                setPadding(dp(2), 0, dp(2), dp(5))
            })
            card.setOnClickListener {
                switchToTab(tab.id)
                tabOverviewDialog?.dismiss()
            }
            val params = android.widget.GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = android.widget.GridLayout.spec(index % 2, 1f)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            }
            grid.addView(card, params)
        }
        content.addView(grid)
        val inactive = readEntries(KEY_INACTIVE_TABS)
        if (inactive.length() > 0) {
            content.addView(TextView(this).apply {
                text = "INACTIVE TABS  ·  " + inactive.length()
                textSize = 11f
                letterSpacing = 1.1f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(0xFF66778C.toInt())
                setPadding(dp(8), dp(15), dp(8), dp(8))
            })
            for (i in 0 until inactive.length()) {
                val item = inactive.optJSONObject(i) ?: continue
                val entry = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(8), dp(10))
                    background = featureSurface(Color.WHITE, 13, 0xFFE2E8F0.toInt())
                }
                val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                labels.addView(TextView(this).apply {
                    text = item.optString("title", "Inactive tab")
                    textSize = 12f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(0xFF1B2A3E.toInt())
                    maxLines = 1
                })
                labels.addView(TextView(this).apply {
                    text = item.optString("url")
                    textSize = 10f
                    setTextColor(0xFF8290A2.toInt())
                    maxLines = 1
                })
                entry.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                entry.addView(makeButton("Restore") { restoreInactiveTab(item) })
                content.addView(entry, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(4), dp(3), dp(4), dp(5))
                })
            }
        }
        scroll.addView(content)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Your tabs  ·  ${tabs.size}")
            .setView(scroll)
            .setPositiveButton("＋ New tab") { _, _ -> createTab() }
            .setNegativeButton("Done", null)
            .create()
        tabOverviewDialog = dialog
        dialog.setOnDismissListener { tabOverviewDialog = null }
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.96f).toInt(),
            (resources.displayMetrics.heightPixels * 0.78f).toInt()
        )
    }

    private var tabOverviewDialog: AlertDialog? = null

    private fun dialogRefreshTabCards() {
        tabOverviewDialog?.dismiss()
        showTabSwitcher()
    }

    private fun updateTabOverviewLabel() {
        if (!::tabOverviewLabel.isInitialized) return
        tabOverviewLabel.text = "▦  ${tabs.size} open tab${if (tabs.size == 1) "" else "s"}"
    }

    private fun openFoxTabGroups() {
        val snapshot = JSONArray()
        tabs.forEach { tab ->
            val url = tab.webView.url.orEmpty()
            if (url.startsWith("https://") || url.startsWith("http://")) {
                snapshot.put(JSONObject().put("url", url).put("title", tab.webView.title ?: tab.title))
            }
        }
        val intent = Intent(this, FoxTabGroupsActivity::class.java)
            .putExtra("current_tabs", snapshot.toString())
        startActivityForResult(intent, REQUEST_FOX_TAB_GROUPS)
    }

    @Deprecated("Use Activity Result APIs")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_FOX_TAB_GROUPS && resultCode == RESULT_OK) {
            val urls = data?.getStringArrayListExtra("restored_urls").orEmpty()
            if (urls.isNotEmpty()) {
                urls.forEach { url -> createTab(url) }
                Toast.makeText(this, "Opened ${urls.size} tabs from your Fox group", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val selectedTheme = BrowserPrefs.theme(this)
        if (selectedTheme != lastAppliedTheme) {
            lastAppliedTheme = selectedTheme
            applyBrowserTheme(selectedTheme)
        }
        refreshAccountHeader()
        val settings = getSharedPreferences("fox_browser_settings", MODE_PRIVATE)
        if (settings.getBoolean("auto_open_remote_tab_groups", false)) {
            syncHandler.removeCallbacks(cloudSyncPoll)
            syncRemoteTabGroups()
            syncHandler.postDelayed(cloudSyncPoll, 30_000L)
        }
    }

    private fun applyBrowserTheme(theme: String) {
        val dark = when (theme) {
            "Dark" -> true
            "Light" -> false
            else -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        val background = if (dark) Color.rgb(16, 26, 43) else Color.rgb(246, 248, 251)
        val surface = if (dark) Color.rgb(26, 42, 64) else Color.WHITE
        val text = if (dark) Color.rgb(232, 238, 246) else Color.rgb(38, 54, 75)
        val chrome = if (dark) Color.rgb(10, 18, 31) else Color.rgb(13, 23, 39)
        browserRoot?.setBackgroundColor(background)
        browserTopArea?.setBackgroundColor(chrome)
        browserTabHeader?.setBackgroundColor(surface)
        browserBottomBar?.setBackgroundColor(surface)
        browserPageTitle?.apply {
            setBackgroundColor(surface)
            setTextColor(if (dark) Color.rgb(168, 182, 200) else Color.rgb(137, 151, 169))
        }
        tabOverviewLabel.setTextColor(text)
        window.statusBarColor = chrome
        window.navigationBarColor = surface
        if (Build.VERSION.SDK_INT >= 26) {
            window.decorView.systemUiVisibility = if (!dark) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        }
        val current = activeTab?.webView
        if (current != null && (current.url == homeUrl || current.url == "about:blank")) {
            val cssClass = when (theme) { "Dark" -> "dark"; "Light" -> "light"; else -> "system" }
            current.evaluateJavascript("document.body.className = '" + cssClass + "';", null)
        }
    }

    private fun refreshAccountHeader() {
        if (!::accountAvatar.isInitialized || isFinishing || isDestroyed) return
        val session = Vault(this).read()
        val userId = session?.optString("user_id").orEmpty()
        if (userId.isBlank()) {
            accountLabel.text = "Sign in to Fox"
            accountAvatar.setImageResource(android.R.drawable.sym_def_app_icon)
            return
        }
        val metadata = session?.optJSONObject("user_metadata") ?: JSONObject()
        val displayName = metadata.optString("full_name",
            metadata.optString("name", metadata.optString("display_name", "My Fox account")))
        accountLabel.text = displayName.ifBlank { session?.optString("email").orEmpty().ifBlank { "My Fox account" } }
        val avatarUrl = metadata.optString("avatar_url", metadata.optString("picture", ""))
        if (avatarUrl.startsWith("https://")) {
            newsExecutor.execute {
                try {
                    val connection = URL(avatarUrl).openConnection() as HttpURLConnection
                    connection.connectTimeout = 10000
                    connection.readTimeout = 10000
                    val bitmap = connection.inputStream.use { BitmapFactory.decodeStream(it) }
                    connection.disconnect()
                    if (bitmap != null && !isFinishing && !isDestroyed) {
                        runOnUiThread { accountAvatar.setImageBitmap(bitmap) }
                    }
                } catch (_: Exception) { }
            }
        }
    }

    private fun syncRemoteTabGroups() {
        if (cloudSyncInProgress || isFinishing || isDestroyed) return
        cloudSyncInProgress = true
        syncExecutor.execute {
            try {
                val groups = FoxCloudSync.listGroups(this)
                    .filter { FoxCloudSync.isRemote(this, it) && !FoxCloudSync.isImported(this, it.id) }
                val urlsToOpen = mutableListOf<String>()
                groups.forEach { group ->
                    val urls = FoxCloudSync.groupTabs(this, group.id)
                    FoxCloudSync.markImported(this, group.id)
                    urls.forEach { urlsToOpen.add(it.first) }
                }
                if (urlsToOpen.isNotEmpty()) runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        urlsToOpen.forEach { createTab(it) }
                        Toast.makeText(this, "Synced ${urlsToOpen.size} tabs from another device", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) Toast.makeText(
                        this, e.message ?: "Fox cloud sync could not run", Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                cloudSyncInProgress = false
            }
        }
    }

    override fun onPause() {
        syncHandler.removeCallbacks(cloudSyncPoll)
        persistOpenTabs()
        super.onPause()
    }

    private fun showBrowserMenu() {
        val navy = Color.rgb(13, 23, 39)
        val navySoft = Color.rgb(25, 42, 64)
        val orange = Color.rgb(245, 105, 55)
        val ink = Color.rgb(29, 43, 62)
        val muted = Color.rgb(119, 134, 153)
        fun panel(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
            android.graphics.drawable.GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(radius).toFloat()
                if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
            }

        val actions: List<Triple<String, String, () -> Unit>> = listOf(
            Triple("⟳", "Reload page", { activeTab?.webView?.reload() }),
            Triple("⇄", "Fox tab groups", { openFoxTabGroups() }),
            Triple("☆", "Save bookmark", { addBookmark() }),
            Triple("★", "Bookmarks", { showSavedPages(false) }),
            Triple("◷", "History", { showSavedPages(true) }),
            Triple("↓", "Downloads", { showDownloads() }),
            Triple("↗", "Share page", { shareCurrentPage() }),
            Triple("⚙", "Settings", { startActivity(Intent(this, SettingsActivity::class.java)) }),
            Triple("⌕", "Find in page", { showFindInPage() }),
            Triple("▣", "Desktop site", { toggleDesktopSite() }),
            Triple("⧉", "Copy link", { copyCurrentPageLink() }),
            Triple("↶", "Restore tab", { restoreClosedTab() }),
            Triple("⌫", "Clear data", { confirmClearBrowsingData() }),
            Triple("▤", "Save to reading list", { addToReadingList() }),
            Triple("☷", "Reading list", { showReadingList() })
        )

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(Color.rgb(247, 249, 252), 24)
            setPadding(dp(16), dp(10), dp(16), dp(18))
        }
        val handle = View(this).apply {
            background = panel(0xFFD3DAE4.toInt(), 3)
        }
        sheet.addView(handle, LinearLayout.LayoutParams(dp(42), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(13)
        })

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(12))
        }
        val headingText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headingText.addView(TextView(this).apply {
            text = "Tools & features"
            textSize = 19f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ink)
        })
        headingText.addView(TextView(this).apply {
            text = "Everything you need for a better browsing experience"
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(3), 0, 0)
        })
        heading.addView(headingText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heading.addView(TextView(this).apply {
            text = "×"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(muted)
            background = panel(Color.WHITE, 20)
            setOnClickListener { browserToolsDialog?.dismiss() }
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        sheet.addView(heading)

        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            text = "QUICK ACTIONS"
            textSize = 10f
            letterSpacing = 1.2f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(muted)
            setPadding(dp(3), dp(3), 0, dp(9))
        })

        val grid = android.widget.GridLayout(this).apply {
            columnCount = 2
            useDefaultMargins = false
        }
        actions.forEachIndexed { index, item ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11), dp(11), dp(8), dp(11))
                background = panel(Color.WHITE, 15, 0xFFE8EDF3.toInt())
                elevation = dp(1).toFloat()
            }
            val icon = TextView(this).apply {
                text = item.first
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(if (index == 0) Color.WHITE else orange)
                background = panel(if (index == 0) orange else 0xFFFFF0E9.toInt(), 12)
            }
            tile.addView(icon, LinearLayout.LayoutParams(dp(42), dp(42)))
            tile.addView(TextView(this).apply {
                text = item.second
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ink)
                maxLines = 2
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(9), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            tile.setOnClickListener {
                browserToolsDialog?.dismiss()
                item.third.invoke()
            }
            val params = android.widget.GridLayout.LayoutParams().apply {
                width = 0
                height = dp(68)
                columnSpec = android.widget.GridLayout.spec(index % 2, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            grid.addView(tile, params)
        }
        content.addView(grid)
        content.addView(TextView(this).apply {
            text = "Fox Browser · More control, more privacy"
            textSize = 10f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(3))
        })
        scroll.addView(content)
        sheet.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val dialog = AlertDialog.Builder(this).setView(sheet).create()
        browserToolsDialog = dialog
        dialog.setOnDismissListener { browserToolsDialog = null }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setDimAmount(0.48f)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.78f).toInt())
            setGravity(Gravity.BOTTOM)
        }
    }

    private var browserToolsDialog: AlertDialog? = null

    private fun addToReadingList() {
        val webView = activeTab?.webView ?: return
        val url = webView.url
        if (url.isNullOrBlank() || url == homeUrl || url.startsWith("data:")) {
            Toast.makeText(this, "Open a webpage first", Toast.LENGTH_SHORT).show()
            return
        }
        val list = readEntries(KEY_READING_LIST)
        for (i in 0 until list.length()) {
            if (list.optJSONObject(i)?.optString("url") == url) {
                Toast.makeText(this, "Already in your reading list", Toast.LENGTH_SHORT).show()
                return
            }
        }
        list.put(JSONObject().put("title", webView.title ?: url).put("url", url).put("savedAt", System.currentTimeMillis()))
        browserPrefs.edit().putString(KEY_READING_LIST, list.toString()).apply()
        Toast.makeText(this, "Added to reading list", Toast.LENGTH_SHORT).show()
    }


    private fun showReadingList() {
        val entries = readEntries(KEY_READING_LIST)
        val pair = createFeatureDialog("Reading list", "Keep useful pages ready for later")
        val dialog = pair.first
        val body = pair.second
        val search = EditText(this).apply {
            hint = "Search saved pages"
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(15), dp(12), dp(15), dp(12))
            background = featureSurface(Color.WHITE, 14, 0xFFE5EAF0.toInt())
        }
        body.addView(search, featureMargins(dp(48), bottom = 12))
        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(listContainer)
        fun render(query: String = "") {
            listContainer.removeAllViews()
            var shown = 0
            for (i in 0 until entries.length()) {
                val item = entries.optJSONObject(i) ?: continue
                val title = item.optString("title", item.optString("url"))
                val url = item.optString("url")
                if (!title.contains(query, true) && !url.contains(query, true)) continue
                shown++
                listContainer.addView(featureRow("▤", title, url) {
                    if (url.isNotBlank()) activeTab?.webView?.loadUrl(url)
                    dialog.dismiss()
                }, featureMargins(bottom = 8))
            }
            if (shown == 0) listContainer.addView(featureEmptyState("Your reading list is empty", "Save articles and pages to read them whenever you have time."))
        }
        render()
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { render(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        body.addView(featureActionButton("Clear reading list", false) {
            browserPrefs.edit().remove(KEY_READING_LIST).apply()
            dialog.dismiss()
            Toast.makeText(this, "Reading list cleared", Toast.LENGTH_SHORT).show()
        }, featureMargins(top = 12))
        dialog.show()
    }


    private fun showFindInPage() {
        val webView = activeTab?.webView ?: return
        val pair = createFeatureDialog("Find in page", "Search for words on the current website")
        val dialog = pair.first
        val body = pair.second
        val search = EditText(this).apply {
            hint = "Type a word or phrase"
            textSize = 15f
            setSingleLine(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(15), dp(13), dp(15), dp(13))
            background = featureSurface(Color.WHITE, 14, 0xFFE5EAF0.toInt())
        }
        body.addView(search, featureMargins(dp(52), bottom = 12))
        val resultCount = TextView(this).apply {
            text = "Enter text to search this page"
            textSize = 12f
            setTextColor(0xFF8492A4.toInt())
            setPadding(dp(3), dp(2), 0, dp(12))
        }
        body.addView(resultCount)
        webView.setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            resultCount.text = if (numberOfMatches > 0) (activeMatchOrdinal + 1).toString() + " of " + numberOfMatches + " matches" else "No matches found"
        }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        controls.addView(featureActionButton("Previous", false) { webView.findNext(false) }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
        controls.addView(featureActionButton("Next", true) { webView.findNext(true) }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(6) })
        body.addView(controls)
        body.addView(featureActionButton("Clear search", false) {
            webView.clearMatches()
            search.setText("")
            resultCount.text = "Search cleared"
        }, featureMargins(top = 10))
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString().orEmpty()
                if (query.isBlank()) {
                    webView.clearMatches()
                    resultCount.text = "Enter text to search this page"
                } else webView.findAllAsync(query)
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                webView.findNext(true)
                true
            } else false
        }
        dialog.setOnDismissListener { webView.clearMatches() }
        dialog.show()
        search.requestFocus()
    }

    private fun toggleDesktopSite() {
        val tab = activeTab ?: return
        tab.desktopMode = !tab.desktopMode
        tab.webView.settings.useWideViewPort = tab.desktopMode
        tab.webView.settings.loadWithOverviewMode = tab.desktopMode
        tab.webView.settings.userAgentString = if (tab.desktopMode) {
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        } else WebSettings.getDefaultUserAgent(this)
        Toast.makeText(this, if (tab.desktopMode) "Desktop site enabled" else "Mobile site enabled", Toast.LENGTH_SHORT).show()
        tab.webView.reload()
    }

    private fun copyCurrentPageLink() {
        val url = activeTab?.webView?.url
        if (url.isNullOrBlank()) {
            Toast.makeText(this, "No page link to copy", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Page link", url))
        Toast.makeText(this, "Page link copied", Toast.LENGTH_SHORT).show()
    }

    private fun restoreClosedTab() {
        val previous = recentlyClosedTabs.removeFirstOrNull()
        if (previous == null) {
            Toast.makeText(this, "No recently closed tabs", Toast.LENGTH_SHORT).show()
            return
        }
        createTab(previous.first)
    }


    private fun confirmClearBrowsingData() {
        val pair = createFeatureDialog("Clear browsing data", "Choose what you want Fox Browser to remove")
        val dialog = pair.first
        val body = pair.second
        val options = arrayOf("Browsing history", "Cookies and site data", "Cached files")
        val descriptions = arrayOf(
            "Remove the list of websites you have visited",
            "Sign out of websites and remove stored site information",
            "Clear temporary images and files stored by websites"
        )
        val checks = options.indices.map { index ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                background = featureSurface(Color.WHITE, 14, 0xFFE8EDF3.toInt())
            }
            val check = android.widget.CheckBox(this).apply { isChecked = index == 0; buttonTintList = android.content.res.ColorStateList.valueOf(0xFFE5683D.toInt()) }
            row.addView(check)
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, 0, 0) }
            labels.addView(TextView(this).apply { text = options[index]; textSize = 13f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFF1D2D42.toInt()) })
            labels.addView(TextView(this).apply { text = descriptions[index]; textSize = 10f; setTextColor(0xFF8794A5.toInt()); setPadding(0, dp(4), 0, 0) })
            row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.setOnClickListener { check.isChecked = !check.isChecked }
            body.addView(row, featureMargins(bottom = 8))
            check
        }
        body.addView(featureActionButton("Clear selected data", true) {
            if (checks[0].isChecked) browserPrefs.edit().remove(KEY_HISTORY).apply()
            if (checks[1].isChecked) {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
            if (checks[2].isChecked) tabs.forEach { it.webView.clearCache(true) }
            tabs.forEach { it.webView.clearHistory() }
            dialog.dismiss()
            Toast.makeText(this, "Selected browsing data cleared", Toast.LENGTH_SHORT).show()
        }, featureMargins(top = 12))
        dialog.show()
    }


    private fun featureSurface(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun featureMargins(height: Int = ViewGroup.LayoutParams.WRAP_CONTENT, top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height).apply {
            if (top > 0) topMargin = dp(top)
            if (bottom > 0) bottomMargin = dp(bottom)
        }

    private fun createFeatureDialog(title: String, subtitle: String): Pair<AlertDialog, LinearLayout> {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(18))
            background = featureSurface(0xFFF5F7FA.toInt(), 25)
        }
        outer.addView(View(this).apply { background = featureSurface(0xFFD4DCE6.toInt(), 3) },
            LinearLayout.LayoutParams(dp(42), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(14) })
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(TextView(this).apply {
            text = title
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF17263B.toInt())
        })
        labels.addView(TextView(this).apply {
            text = subtitle
            textSize = 11f
            setTextColor(0xFF8391A3.toInt())
            setPadding(0, dp(4), 0, 0)
        })
        header.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "×"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(0xFF66768B.toInt())
            background = featureSurface(Color.WHITE, 18)
            setOnClickListener { featureDialogRef?.dismiss() }
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        outer.addView(header, featureMargins(bottom = 16))
        val scroll = android.widget.ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        outer.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val dialog = AlertDialog.Builder(this).setView(outer).create()
        featureDialogRef = dialog
        dialog.setOnDismissListener { if (featureDialogRef === dialog) featureDialogRef = null }
        dialog.setOnShowListener {
            dialog.window?.apply {
                setBackgroundDrawableResource(android.R.color.transparent)
                setDimAmount(0.48f)
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.82f).toInt())
                setGravity(Gravity.BOTTOM)
            }
        }
        return dialog to body
    }

    private var featureDialogRef: AlertDialog? = null

    private fun featureRow(icon: String, title: String, subtitle: String, action: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = featureSurface(Color.WHITE, 15, 0xFFE8EDF3.toInt())
        }
        row.addView(TextView(this).apply {
            text = icon
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(0xFFE5683D.toInt())
            background = featureSurface(0xFFFFF0E9.toInt(), 12)
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), 0, 0, 0) }
        labels.addView(TextView(this).apply {
            text = title
            textSize = 13f
            maxLines = 2
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF1D2D42.toInt())
        })
        labels.addView(TextView(this).apply {
            text = subtitle
            textSize = 10f
            maxLines = 1
            setTextColor(0xFF8794A5.toInt())
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply { text = "›"; textSize = 24f; setTextColor(0xFF9AA6B5.toInt()) })
        row.setOnClickListener { action() }
        return row
    }

    private fun featureEmptyState(title: String, message: String): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(34), dp(20), dp(34))
            background = featureSurface(Color.WHITE, 18, 0xFFE8EDF3.toInt())
        }
        box.addView(TextView(this).apply { text = "◌"; textSize = 36f; gravity = Gravity.CENTER; setTextColor(0xFFE5683D.toInt()) })
        box.addView(TextView(this).apply {
            text = title
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF1D2D42.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(5))
        })
        box.addView(TextView(this).apply {
            text = message
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(0xFF8794A5.toInt())
        })
        return box
    }

    private fun featureActionButton(label: String, primary: Boolean, action: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(if (primary) Color.WHITE else 0xFF56677D.toInt())
            background = featureSurface(if (primary) 0xFFE5683D.toInt() else Color.WHITE, 13,
                if (primary) Color.TRANSPARENT else 0xFFE3E9F0.toInt())
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { action() }
        }
    }

    private fun makeButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            minWidth = dp(42)
            setPadding(dp(5), 0, dp(5), 0)
            setOnClickListener { action() }
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onSaveInstanceState(outState: Bundle) {
        persistOpenTabs()
        outState.putStringArrayList(
            STATE_TAB_URLS,
            ArrayList(tabs.map { if (it.webView.url == homeUrl || it.webView.url.isNullOrBlank()) homeUrl else it.webView.url!! })
        )
        outState.putInt(STATE_ACTIVE_TAB, activeTabId)
        outState.putLongArray(STATE_TAB_TIMES, tabs.map { it.lastActiveAt }.toLongArray())
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        tabs.forEach {
            it.webView.stopLoading()
            it.webView.destroy()
        }
        tabs.clear()
        syncExecutor.shutdownNow()
        newsExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_FOX_TAB_GROUPS = 7401
        private const val STATE_TAB_URLS = "fox_tab_urls"
        private const val STATE_ACTIVE_TAB = "fox_active_tab"
        private const val STATE_TAB_TIMES = "fox_tab_last_active_times"
        private const val KEY_BOOKMARKS = "bookmarks"
        private const val KEY_HISTORY = "history"
        private const val KEY_READING_LIST = "reading_list"
        private const val KEY_OPEN_TABS = "open_tabs_session"
        private const val KEY_INACTIVE_TABS = "inactive_tabs"
        private const val INACTIVE_TAB_AGE_MS = 21L * 24L * 60L * 60L * 1000L
    }
}
