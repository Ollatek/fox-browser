package com.ollatek.foxbrowser

import android.app.AlertDialog
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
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

        panel("FOX PROTECTION", "Core safeguards for safer browsing.")
        status("Safe Browsing", "Uses Android System WebView's threat service to warn about or block known phishing, malware and unwanted software pages when supported.")
        status("Secure connection checks", "Invalid HTTPS/TLS certificates are blocked. Fox Browser never offers a bypass for certificate errors.")
        status("Website permission shield", "Camera, microphone and other website permission requests are denied by default.")
        status("Pop-up and mixed-content protection", "Automatic pop-up windows are restricted and insecure HTTP resources are blocked inside HTTPS pages.")

        panel("PRIVACY & TRACKING", "Limit the data websites can store and third-party trackers can collect.")
        toggle("Block known trackers", "Blocks requests to a built-in list of common advertising and analytics domains. Some embedded content or site analytics may not load.", BrowserPrefs.KEY_TRACKER_BLOCKING, true)
        toggle("Cookies", "Allow websites to save sign-in and preference cookies. Turning this off may sign you out of websites.", BrowserPrefs.KEY_COOKIES, true)
        toggle("Third-party cookies", "Allow cookies from other domains embedded in a page. Keep this off for stronger privacy.", BrowserPrefs.KEY_THIRD_PARTY_COOKIES, false)
        toggle("JavaScript", "Many modern websites need JavaScript. Disabling it can break websites and Fox Home features.", BrowserPrefs.KEY_JAVASCRIPT, true)
        toggle("Load images", "Disable automatic image loading to reduce data use and limit some page content.", BrowserPrefs.KEY_IMAGES, true)

        panel("CONNECTION SECURITY", "Prefer encrypted connections and safer page loading.")
        toggle("HTTPS-only mode", "When you open an HTTP page, Fox retries the main page using HTTPS. Sites without HTTPS may not open.", BrowserPrefs.KEY_HTTPS_ONLY, false)
        toggle("Safe Browsing", "Enable Android WebView checks for known phishing, malware and unwanted software URLs. Requires WebView support and updated threat data.", BrowserPrefs.KEY_SAFE_BROWSING, true)

        panel("YOUR BROWSING DATA", "Remove locally stored website data from this device.")
        actionCard("Clear cookies & site data", "Signs you out of websites and removes website storage such as local data. Does not delete bookmarks.", "CLEAR SITE DATA") {
            AlertDialog.Builder(this)
                .setTitle("Clear cookies and site data?")
                .setMessage("This will sign you out of websites and remove locally stored website data. Your bookmarks and saved reading list will remain.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear data") { _, _ ->
                    CookieManager.getInstance().removeAllCookies {
                        CookieManager.getInstance().flush()
                    }
                    WebStorage.getInstance().deleteAllData()
                    Toast.makeText(this, "Cookies and website data cleared", Toast.LENGTH_LONG).show()
                }
                .show()
        }

        panel("ADDITIONAL SAFEGUARDS", "Restrictions that are always applied by Fox Browser.")
        status("Local file access restriction", "Web pages cannot freely access files or content stored on your phone.")
        status("Third-party cookies off by default", "Cross-site cookies are disabled unless you explicitly enable them.")
        status("Mixed content blocking", "Insecure HTTP resources are blocked inside secure HTTPS pages.")
        status("No certificate bypass", "Pages with invalid TLS/SSL certificates are cancelled instead of allowing an unsafe override.")

        panel("PRIVACY TRANSPARENCY", "Understand what these protections can and cannot do.")
        note("Fox Browser keeps browsing history, bookmarks, tabs and some website data on your device to provide browser features. Websites and your network provider may still see your IP address and connection requests. Search providers receive the searches you submit.\n\nTracker blocking uses a small built-in list of known advertising and analytics domains; it is not a complete tracker database and cannot identify every malicious or tracking site. Safe Browsing depends on Android System WebView and its available threat data. No browser can guarantee that every harmful website will be detected.\n\nFox Browser does not currently provide a VPN, anonymous browsing, full antivirus scanning, password manager, or a separate incognito profile. HTTPS-only mode retries main-frame HTTP navigation; it cannot guarantee every redirect or embedded resource is HTTPS. For best protection, keep Android and Android System WebView updated.")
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

    private fun actionCard(title: String, description: String, buttonText: String, action: () -> Unit) {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(12), dp(13), dp(12)); background = rounded(Color.WHITE) }
        card.addView(TextView(this).apply { text = title; textSize = 13f; setTypeface(null, Typeface.BOLD); setTextColor(ink) })
        card.addView(TextView(this).apply { text = description; textSize = 10f; setTextColor(muted); setPadding(0, dp(4), 0, dp(9)) })
        card.addView(Button(this).apply { text = buttonText; isAllCaps = false; setOnClickListener { action() } })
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
