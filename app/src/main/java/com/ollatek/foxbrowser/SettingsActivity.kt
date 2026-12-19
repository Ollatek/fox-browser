package com.ollatek.foxbrowser

import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity

class SettingsActivity : ComponentActivity() {
    private val engines = arrayOf("Google", "Bing", "DuckDuckGo", "Yahoo")
    private val themes = arrayOf("System", "Light", "Dark")
    private val navy = 0xFF101A2B.toInt()
    private val orange = 0xFFE5683D.toInt()
    private val ink = 0xFF17263B.toInt()
    private val muted = 0xFF8290A2.toInt()
    private val canvas = 0xFFF4F6F9.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        render()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(15), dp(18), dp(17))
            setBackgroundColor(navy)
        }
        header.addView(TextView(this).apply {
            text = "‹"
            textSize = 31f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(46)))
        val headText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, 0, 0) }
        headText.addView(TextView(this).apply {
            text = "Settings"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        headText.addView(TextView(this).apply {
            text = "Make Fox Browser work your way"
            textSize = 11f
            setTextColor(0xFFAAB8CA.toInt())
            setPadding(0, dp(3), 0, 0)
        })
        header.addView(headText)
        root.addView(header)

        val scroll = ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_NEVER }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(30))
        }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(17), dp(16), dp(17))
            background = surface(0xFF1B2D46.toInt(), 18)
        }
        hero.addView(TextView(this).apply {
            text = "🦊"
            textSize = 32f
            gravity = Gravity.CENTER
            background = surface(0xFF304762.toInt(), 15)
        }, LinearLayout.LayoutParams(dp(56), dp(56)))
        val heroLabels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(13), 0, 0, 0) }
        heroLabels.addView(TextView(this).apply {
            text = "Your Fox. Your rules."
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        heroLabels.addView(TextView(this).apply {
            text = "Personalise search, appearance and your start page."
            textSize = 11f
            setTextColor(0xFFB9C7D8.toInt())
            setPadding(0, dp(5), 0, 0)
        })
        hero.addView(heroLabels)
        content.addView(hero, margins(bottom = 12))

        content.addView(section("BROWSING PREFERENCES", "Choose how you explore"))
        content.addView(row("⌕", "Default search engine", BrowserPrefs.searchEngine(this),
            "Choose the search provider used by Fox.", "Change") {
            choose("Search engine", engines, BrowserPrefs.searchEngine(this)) {
                BrowserPrefs.setSearchEngine(this, it)
                render()
            }
        })
        content.addView(row("◐", "Appearance", BrowserPrefs.theme(this),
            "Use a light, dark or system appearance.", "Customise") {
            choose("Appearance", themes, BrowserPrefs.theme(this)) {
                BrowserPrefs.setTheme(this, it)
                render()
            }
        })

        content.addView(section("HOMEPAGE", "Choose what opens in a new tab"))
        content.addView(row("⌂", "Start page", BrowserPrefs.homeMode(this),
            "Use Fox Home or set your preferred website.", "Configure") {
            choose("Start page", arrayOf("Fox Home", "Custom website"), BrowserPrefs.homeMode(this)) { mode ->
                if (mode == "Fox Home") {
                    BrowserPrefs.setHomepage(this, mode)
                    render()
                } else {
                    val input = EditText(this).apply {
                        hint = "https://example.com"
                        setSingleLine(true)
                        setText(BrowserPrefs.customHome(this@SettingsActivity))
                        setPadding(dp(14), dp(12), dp(14), dp(12))
                    }
                    AlertDialog.Builder(this)
                        .setTitle("Custom homepage")
                        .setView(input)
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Save") { _, _ ->
                            var url = input.text.toString().trim()
                            if (url.isNotEmpty()) {
                                if (!url.startsWith("https://") && !url.startsWith("http://")) url = "https://" + url
                                BrowserPrefs.setHomepage(this, mode, url)
                                render()
                            } else Toast.makeText(this, "Enter a website address", Toast.LENGTH_SHORT).show()
                        }.show()
                }
            }
        })

        content.addView(section("ABOUT FOX", "Browser information"))
        content.addView(row("🦊", "Fox Browser", "Version 1.5.2",
            "Browse faster. Browse smarter. Browse freely.", "About") {
            AlertDialog.Builder(this)
                .setTitle("Fox Browser")
                .setMessage("A modern mobile browser designed around speed, privacy and control.")
                .setPositiveButton("OK", null)
                .show()
        })
        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)
    }

    private fun section(title: String, subtitle: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(3), dp(19), dp(3), dp(9))
        addView(TextView(this@SettingsActivity).apply {
            text = title
            textSize = 10f
            letterSpacing = 1.2f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF6D7C90.toInt())
        })
        addView(TextView(this@SettingsActivity).apply {
            text = subtitle
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(3), 0, 0)
        })
    }

    private fun row(
        icon: String, title: String, value: String, description: String,
        actionLabel: String, action: () -> Unit
    ) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(13), dp(13), dp(13), dp(13))
        background = surface(Color.WHITE, 16, 0xFFE7ECF2.toInt())
        val iconView = TextView(this@SettingsActivity).apply {
            text = icon
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(orange)
            background = surface(0xFFFFF0E9.toInt(), 12)
        }
        addView(iconView, LinearLayout.LayoutParams(dp(43), dp(43)))
        val labels = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, dp(7), 0)
        }
        labels.addView(TextView(this@SettingsActivity).apply {
            text = title
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink)
        })
        labels.addView(TextView(this@SettingsActivity).apply {
            text = value
            textSize = 11f
            setTextColor(orange)
            setPadding(0, dp(4), 0, dp(3))
        })
        labels.addView(TextView(this@SettingsActivity).apply {
            text = description
            textSize = 10f
            setTextColor(muted)
            maxLines = 2
        })
        addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(this@SettingsActivity).apply {
            text = "›"
            textSize = 25f
            setTextColor(0xFF9AA6B5.toInt())
        })
        elevation = dp(1).toFloat()
        setOnClickListener { action() }
        layoutParams = margins(bottom = 9)
    }

    private fun surface(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun margins(bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            if (bottom > 0) bottomMargin = dp(bottom)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun choose(title: String, values: Array<String>, current: String, selected: (String) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(values, values.indexOf(current).coerceAtLeast(0)) { dialog, which ->
                selected(values[which])
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
