package com.ollatek.foxbrowser

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity

class PrivacySecurityActivity : ComponentActivity() {
    private val navy = 0xFF0D1727.toInt()
    private val ink = 0xFF17263B.toInt()
    private val muted = 0xFF718096.toInt()
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFFF3F6FA.toInt()) }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(14)); setBackgroundColor(navy)
        }
        header.addView(TextView(this).apply {
            text = "‹"; textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(44)))
        header.addView(TextView(this).apply {
            text = "Privacy & Security"; textSize = 19f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE); setPadding(dp(8), 0, 0, 0)
        })
        root.addView(header)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(30)) }
        scroll.addView(list); root.addView(scroll); setContentView(root)

        panel("PRIVACY CONTROLS", "Choose what websites can store and load.")
        toggle("Cookies", "Allow websites to save cookies. Turning this off may sign you out or break some websites.", BrowserPrefs.KEY_COOKIES, true)
        toggle("Third-party cookies", "Allow cookies from other domains embedded in a page. Off is the more private setting.", BrowserPrefs.KEY_THIRD_PARTY_COOKIES, false)
        toggle("JavaScript", "Many modern websites need JavaScript. Turning it off can break pages and Fox Home features.", BrowserPrefs.KEY_JAVASCRIPT, true)
        toggle("Load images", "Turn off automatic image loading to reduce data use and limit some page content.", BrowserPrefs.KEY_IMAGES, true)

        panel("SECURITY PROTECTION", "Protection applied while websites load.")
        toggle("HTTPS-only mode", "Automatically retry main-page HTTP links using HTTPS. Some sites may not support HTTPS.", BrowserPrefs.KEY_HTTPS_ONLY, false)
        toggle("Safe Browsing", "Use Android WebView Safe Browsing checks where supported to block known dangerous sites.", BrowserPrefs.KEY_SAFE_BROWSING, true)

        panel("PROTECTION ALREADY ACTIVE", "These safeguards are enforced by Fox Browser.")
        status("Mixed content blocking", "Insecure HTTP resources are blocked inside secure HTTPS pages.")
        status("Local file access restriction", "Web pages cannot freely access files or content stored on your phone.")
        status("Pop-up restriction", "Automatic JavaScript pop-up windows and multiple-window browsing are disabled.")
        status("Website permission requests", "Camera, microphone and other WebView permission requests are denied by default.")
        status("Certificate error blocking", "Pages with invalid TLS/SSL certificates are blocked; there is no bypass.")

        panel("PRIVACY NOTICE & LIMITS", "What Fox Browser currently does—and does not—protect.")
        note("Fox Browser stores browsing data such as history, bookmarks, tabs, cookies and cached website data on your device to provide browser functions. Cookies and website storage may be used by sites for sign-in, preferences and analytics. You can restrict cookies, third-party cookies, JavaScript and images here.\n\nFox Browser does not anonymise your traffic. Websites, your network provider and services you use may still receive information such as your IP address and requests. Search providers receive searches submitted to them.\n\nFox Browser currently does not provide a full tracker-blocking list, private/incognito profile, per-site permission approvals, VPN, antivirus scan or password manager. HTTPS-only mode retries main-page HTTP navigation; it cannot guarantee every subresource or redirect uses HTTPS. Safe Browsing depends on Android System WebView support and its threat data. Use Clear browsing data in the browser menu to remove selected local browsing information.")
    }

    private fun panel(title: String, subtitle: String) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(3), dp(17), dp(3), dp(9)) }
        box.addView(TextView(this).apply { text = title; textSize = 10f; letterSpacing = 1.1f; setTypeface(null, Typeface.BOLD); setTextColor(0xFF65758B.toInt()) })
        box.addView(TextView(this).apply { text = subtitle; textSize = 11f; setTextColor(muted); setPadding(0, dp(3), 0, 0) })
        list.addView(box)
    }

    private fun toggle(title: String, description: String, key: String, default: Boolean) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(12), dp(10), dp(12)); background = rounded(Color.WHITE)
        }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, dp(8), 0) }
        labels.addView(TextView(this).apply { text = title; textSize = 13f; setTypeface(null, Typeface.BOLD); setTextColor(ink) })
        labels.addView(TextView(this).apply { text = description; textSize = 10f; setTextColor(muted); setPadding(0, dp(4), 0, 0) })
        card.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(Switch(this).apply {
            isChecked = BrowserPrefs.privacyEnabled(this@PrivacySecurityActivity, key, default)
            setOnCheckedChangeListener { _, checked ->
                BrowserPrefs.setPrivacyEnabled(this@PrivacySecurityActivity, key, checked)
                Toast.makeText(this@PrivacySecurityActivity, "Saved. Applies to new pages and tabs.", Toast.LENGTH_SHORT).show()
            }
        })
        list.addView(card, marginBottom(8))
    }

    private fun status(title: String, description: String) {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(11), dp(13), dp(11)); background = rounded(Color.WHITE) }
        card.addView(TextView(this).apply { text = "✓  $title"; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(0xFF247A55.toInt()) })
        card.addView(TextView(this).apply { text = description; textSize = 10f; setTextColor(muted); setPadding(0, dp(4), 0, 0) })
        list.addView(card, marginBottom(8))
    }

    private fun note(value: String) {
        val card = TextView(this).apply {
            text = value; textSize = 11f; setTextColor(ink); setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(14), dp(14), dp(14), dp(14)); background = rounded(Color.WHITE)
        }
        list.addView(card, marginBottom(8))
    }

    private fun rounded(color: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(14).toFloat(); setStroke(dp(1), 0xFFE5EAF0.toInt())
    }
    private fun marginBottom(value: Int) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(value) }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
