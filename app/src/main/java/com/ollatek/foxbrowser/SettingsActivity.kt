package com.ollatek.foxbrowser

import android.app.AlertDialog
import android.app.DownloadManager
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity

class SettingsActivity : ComponentActivity() {
    private val engines = arrayOf("Google", "Bing", "DuckDuckGo", "Yahoo")
    private val themes = arrayOf("System", "Light", "Dark")
    private val navy = 0xFF0D1727.toInt()
    private val orange = 0xFFF56937.toInt()
    private val ink = 0xFF17263B.toInt()
    private val muted = 0xFF8290A2.toInt()
    private val canvas = 0xFFF3F6FA.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        render()
    }

    private lateinit var contentView: LinearLayout

    private fun render() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(canvas) }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(17), dp(13), dp(18), dp(16)); setBackgroundColor(navy)
        }
        header.addView(TextView(this).apply {
            text = "‹"; textSize = 31f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(46)))
        val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, 0, 0) }
        heading.addView(TextView(this).apply { text = "Settings"; textSize = 21f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
        heading.addView(TextView(this).apply {
            text = "Make Fox Browser work your way"; textSize = 11f
            setTextColor(0xFFAAB8CA.toInt()); setPadding(0, dp(3), 0, 0)
        })
        header.addView(heading); root.addView(header)

        val scroll = ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER }
        contentView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(17), dp(16), dp(30))
        }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16)); background = surface(0xFF192B43.toInt(), 19)
        }
        hero.addView(TextView(this).apply {
            text = "🦊"; textSize = 31f; gravity = Gravity.CENTER; background = surface(0xFF304762.toInt(), 14)
        }, LinearLayout.LayoutParams(dp(54), dp(54)))
        val heroText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(13), 0, 0, 0) }
        heroText.addView(TextView(this).apply { text = "Your Fox. Your rules."; textSize = 16f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
        heroText.addView(TextView(this).apply {
            text = "Privacy, safety and a browsing experience built around you."
            textSize = 11f; setTextColor(0xFFB9C7D8.toInt()); setPadding(0, dp(5), 0, 0)
        })
        hero.addView(heroText); contentView.addView(hero, margins(bottom = 8))

        section("YOU AND GOOGLE", "Your browser profile and Google-related services")
        row("●", "Fox account", "Sign in or create an account", "Manage your Fox account and prepare to sync across devices.") {
            startActivity(Intent(this, FoxAccountActivity::class.java))
        }
        row("G", "Google services", "Search provider and web sign-in", "Review how Google services work in Fox Browser.") {
            info("Google services", "Google is the default search provider when selected. Websites may offer their own Google sign-in. Fox Browser cannot read or display accounts signed into individual websites.")
        }

        section("BASICS", "The essentials for everyday browsing")
        row("⌕", "Search engine", BrowserPrefs.searchEngine(this), "Choose the provider used when you search from the address bar.") {
            choose("Search engine", engines, BrowserPrefs.searchEngine(this)) { BrowserPrefs.setSearchEngine(this, it); render() }
        }
        row("◈", "Privacy and security", "Cookies, tracking and browsing protection", "Review Fox Browser's current privacy protections.") {
            info("Privacy and security", "Current protections include Safe Browsing where supported by Android WebView, blocking mixed-content loads, disabling file and content access for web pages, and disabling third-party cookies. Private browsing and per-site tracking controls are not yet available.")
        }
        row("✓", "Safety check", "Review browser security", "Check the security features currently enabled.") {
            info("Safety check", "Fox Browser uses HTTPS where a website supports it, blocks mixed content, disables third-party cookies and restricts local file access. This is an overview, not an antivirus scan. Keep Android and Fox Browser updated.")
        }
        row("▣", "Default browser", "Choose Fox as your phone's browser", "Set or review the Android default browser app.") { requestDefaultBrowser() }
        row("⌨", "Autofill and passwords", "Android Autofill service", "Use a trusted password manager to fill sign-in forms.") { openAutofillSettings() }

        section("ADVANCED", "More control over your browsing experience")
        row("▦", "Tabs and tab groups", "Tab management", "Manage inactive tabs and tab group preferences.") {
            startActivity(Intent(this, TabsAndGroupsActivity::class.java))
        }
        toggleRow("📰", "Latest news alerts", "Get new headlines in your phone notification panel. Checks for fresh news about every 30 minutes.", FoxNewsNotificationWorker.KEY_ENABLED)
        row("♧", "Notification permissions", "Android notification settings", "Allow or manage Fox Browser notifications on your phone.") { openAppNotifications() }
        row("◐", "Appearance", BrowserPrefs.theme(this), "Choose a light, dark or system theme.") {
            choose("Appearance", themes, BrowserPrefs.theme(this)) { selected -> BrowserPrefs.setTheme(this, selected); finish() }
        }
        row("A", "Accessibility", "Android accessibility options", "Use system tools such as magnification, captions and screen readers.") {
            openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS, "Accessibility settings are unavailable on this device.")
        }
        row("⚑", "Site settings", "Website permissions", "Review camera, microphone, location and other website access.") {
            info("Site settings", "A per-website permissions dashboard is not yet implemented. Android app permissions can be reviewed in Fox Browser's App info. Until site permission controls are added, do not grant a website access unless you trust it.")
        }
        row("文", "Languages", "English", "Choose the browser language.") {
            info("Languages", "The current Fox Browser interface is available in English. Additional translated interface languages are not yet included.")
        }
        row("↓", "Downloads", "Downloaded files", "Open Android's downloads list to manage saved files.") {
            try { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
            catch (_: Exception) { openSystemSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "Could not open Downloads.") }
        }

        section("ABOUT", "Fox Browser information")
        row("🦊", "About Fox Browser", versionLabel(), "Version, app information and browser details.") {
            info("About Fox Browser", "Fox Browser\n${versionLabel()}\n\nA mobile browser designed around speed, privacy and control.")
        }
        scroll.addView(contentView); root.addView(scroll); setContentView(root)
    }

    private fun versionLabel(): String = try {
        val info = if (Build.VERSION.SDK_INT >= 33)
            packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") packageManager.getPackageInfo(packageName, 0)
        "Version ${info.versionName ?: "1.5.3"}"
    } catch (_: Exception) { "Version 1.5.3" }

    private fun requestDefaultBrowser() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = getSystemService(RoleManager::class.java)
            if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                if (manager.isRoleHeld(RoleManager.ROLE_BROWSER)) info("Default browser", "Fox Browser is currently selected as your default browser.")
                else try { startActivity(manager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)) }
                catch (_: Exception) { info("Default browser", "Open Android Settings to choose Fox Browser as your default browser.") }
                return
            }
        }
        openSystemSettings(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, "Choose Fox Browser under the Browser app setting in Android.")
    }

    private fun openAutofillSettings() {
        val actions = listOf("android.settings.REQUEST_SET_AUTOFILL_SERVICE", "android.settings.AUTOFILL_SETTINGS")
        for (action in actions) try { startActivity(Intent(action)); return } catch (_: Exception) {}
        info("Autofill and passwords", "Choose a trusted password manager in Android Settings > Passwords, passkeys and accounts. Fox Browser does not keep a separate unencrypted password store.")
    }

    private fun openAppNotifications() {
        val intent = if (Build.VERSION.SDK_INT >= 26)
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        try { startActivity(intent) } catch (_: Exception) { info("Notifications", "Open Fox Browser App info in Android Settings to manage notifications.") }
    }

    private fun openSystemSettings(action: String, fallback: String) {
        try { startActivity(Intent(action)) } catch (_: Exception) { info("Android settings", fallback) }
    }

    private fun section(title: String, subtitle: String) {
        contentView.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(3), dp(19), dp(3), dp(9))
            addView(TextView(this@SettingsActivity).apply {
                text = title; textSize = 10f; letterSpacing = 1.25f
                setTypeface(null, Typeface.BOLD); setTextColor(0xFF65758B.toInt())
            })
            addView(TextView(this@SettingsActivity).apply {
                text = subtitle; textSize = 11f; setTextColor(muted); setPadding(0, dp(3), 0, 0)
            })
        })
    }

    private fun row(icon: String, title: String, value: String, description: String, action: () -> Unit) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12)); background = surface(Color.WHITE, 15, 0xFFE5EAF0.toInt())
        }
        item.addView(TextView(this).apply {
            text = icon; textSize = 20f; gravity = Gravity.CENTER; setTextColor(orange)
            background = surface(0xFFFFF0E9.toInt(), 12)
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), 0, dp(6), 0) }
        labels.addView(TextView(this).apply { text = title; textSize = 13f; setTypeface(null, Typeface.BOLD); setTextColor(ink) })
        labels.addView(TextView(this).apply { text = value; textSize = 11f; setTextColor(orange); setPadding(0, dp(4), 0, dp(3)) })
        labels.addView(TextView(this).apply { text = description; textSize = 10f; setTextColor(muted); maxLines = 2 })
        item.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        item.addView(TextView(this).apply { text = "›"; textSize = 24f; setTextColor(0xFF9AA6B5.toInt()) })
        item.elevation = dp(1).toFloat(); item.setOnClickListener { action() }
        contentView.addView(item, margins(bottom = 8))
    }

    private fun toggleRow(icon: String, title: String, description: String, key: String) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = surface(Color.WHITE, 15, 0xFFE5EAF0.toInt())
        }
        item.addView(TextView(this).apply {
            text = icon
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(orange)
            background = surface(0xFFFFF0E9.toInt(), 12)
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, dp(8), 0)
        }
        labels.addView(TextView(this).apply {
            text = title
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink)
        })
        labels.addView(TextView(this).apply {
            text = description
            textSize = 10f
            setTextColor(muted)
            setPadding(0, dp(4), 0, 0)
        })
        item.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = Switch(this).apply {
            isChecked = getSharedPreferences("fox_browser_settings", MODE_PRIVATE).getBoolean(key, false)
            setOnCheckedChangeListener { _, checked ->
                getSharedPreferences("fox_browser_settings", MODE_PRIVATE).edit().putBoolean(key, checked).apply()
                if (key == FoxNewsNotificationWorker.KEY_ENABLED) {
                    if (checked && Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQUEST_NEWS_NOTIFICATION_PERMISSION)
                    } else if (checked) {
                        FoxNewsNotificationWorker.schedule(this@SettingsActivity)
                        Toast.makeText(this@SettingsActivity, "News alerts enabled", Toast.LENGTH_SHORT).show()
                    } else {
                        FoxNewsNotificationWorker.cancel(this@SettingsActivity)
                        Toast.makeText(this@SettingsActivity, "News alerts disabled", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(this@SettingsActivity,
                        if (checked) "Preference enabled" else "Preference disabled",
                        Toast.LENGTH_SHORT).show()
                }
            }
        }
        item.addView(toggle)
        contentView.addView(item, margins(bottom = 8))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NEWS_NOTIFICATION_PERMISSION) {
            val granted = grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) {
                FoxNewsNotificationWorker.schedule(this)
                Toast.makeText(this, "News alerts enabled", Toast.LENGTH_SHORT).show()
            } else {
                getSharedPreferences("fox_browser_settings", MODE_PRIVATE).edit()
                    .putBoolean(FoxNewsNotificationWorker.KEY_ENABLED, false).apply()
                Toast.makeText(this, "Allow notifications to receive news alerts", Toast.LENGTH_LONG).show()
                render()
            }
        }
    }

    private fun info(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
    }

    private fun choose(title: String, values: Array<String>, current: String, selected: (String) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(values, values.indexOf(current).coerceAtLeast(0)) { dialog, which ->
                selected(values[which]); dialog.dismiss()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun surface(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun margins(bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            if (bottom > 0) bottomMargin = dp(bottom)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_NEWS_NOTIFICATION_PERMISSION = 8201
    }
}
