package com.ollatek.foxbrowser

import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity

class SettingsActivity : ComponentActivity() {
    private val engines = arrayOf("Google", "Bing", "DuckDuckGo", "Yahoo")
    private val themes = arrayOf("System", "Light", "Dark")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    private fun render() {
        val dark = BrowserPrefs.theme(this) == "Dark"
        val bg = if (dark) 0xFF101522.toInt() else 0xFFF5F7FA.toInt()
        val card = if (dark) 0xFF1B2638.toInt() else 0xFFFFFFFF.toInt()
        val fg = if (dark) 0xFFF5F7FA.toInt() else 0xFF172235.toInt()
        val muted = if (dark) 0xFFB8C3D1.toInt() else 0xFF68778B.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundColor(0xFF101522.toInt())
        }
        header.addView(TextView(this).apply {
            text = "‹"
            textSize = 30f
            setTextColor(-1)
            setPadding(0, 0, 20, 0)
            setOnClickListener { finish() }
        })
        header.addView(TextView(this).apply {
            text = "Settings"
            textSize = 22f
            setTextColor(-1)
        })
        root.addView(header)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 18, 16, 28)
        }
        content.addView(section("GENERAL", fg))
        content.addView(row("Default search engine", BrowserPrefs.searchEngine(this),
            "Used for searches from the address bar and homepage.", card, fg, muted) {
            choose("Search engine", engines, BrowserPrefs.searchEngine(this)) {
                BrowserPrefs.setSearchEngine(this, it)
                render()
            }
        })
        content.addView(row("Appearance", BrowserPrefs.theme(this),
            "Choose light, dark or follow your device setting.", card, fg, muted) {
            choose("Appearance", themes, BrowserPrefs.theme(this)) {
                BrowserPrefs.setTheme(this, it)
                render()
            }
        })
        content.addView(section("HOMEPAGE", fg))
        content.addView(row("Start page", BrowserPrefs.homeMode(this),
            "Choose Fox Home or a custom website.", card, fg, muted) {
            choose("Start page", arrayOf("Fox Home", "Custom website"),
                BrowserPrefs.homeMode(this)) { mode ->
                if (mode == "Fox Home") {
                    BrowserPrefs.setHomepage(this, mode)
                    render()
                } else {
                    val input = EditText(this).apply {
                        hint = "https://example.com"
                        setSingleLine(true)
                        setText(BrowserPrefs.customHome(this@SettingsActivity))
                    }
                    AlertDialog.Builder(this)
                        .setTitle("Custom homepage")
                        .setView(input)
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Save") { _, _ ->
                            var url = input.text.toString().trim()
                            if (url.isNotEmpty()) {
                                if (!url.startsWith("https://") && !url.startsWith("http://")) {
                                    url = "https://" + url
                                }
                                BrowserPrefs.setHomepage(this, mode, url)
                                render()
                            } else {
                                Toast.makeText(this, "Enter a website address", Toast.LENGTH_SHORT).show()
                            }
                        }.show()
                }
            }
        })
        content.addView(section("ABOUT", fg))
        content.addView(row("Fox Browser", "Version 1.5.0",
            "Browse Faster. Browse Smarter. Browse Freely.", card, fg, muted) {})
        val scroll = ScrollView(this)
        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)
    }

    private fun section(label: String, color: Int) = TextView(this).apply {
        text = label
        textSize = 12f
        letterSpacing = 1.2f
        setTextColor(color)
        setPadding(4, 22, 4, 9)
    }

    private fun row(
        title: String, value: String, description: String,
        background: Int, foreground: Int, secondary: Int,
        action: () -> Unit
    ) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(16, 15, 16, 15)
        setBackgroundColor(background)
        addView(TextView(this@SettingsActivity).apply {
            text = title
            textSize = 16f
            setTextColor(foreground)
        })
        addView(TextView(this@SettingsActivity).apply {
            text = value
            textSize = 13f
            setTextColor(0xFFE8753D.toInt())
            setPadding(0, 5, 0, 3)
        })
        addView(TextView(this@SettingsActivity).apply {
            text = description
            textSize = 12f
            setTextColor(secondary)
        })
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 9 }
        elevation = 1f
    }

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
