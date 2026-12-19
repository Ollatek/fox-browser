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

class TabsAndGroupsActivity : ComponentActivity() {
    private val navy = 0xFF0D1727.toInt()
    private val orange = 0xFFF56937.toInt()
    private val ink = 0xFF17263B.toInt()
    private val muted = 0xFF8290A2.toInt()
    private val canvas = 0xFFF3F6FA.toInt()
    private val prefs by lazy { getSharedPreferences("fox_browser_settings", MODE_PRIVATE) }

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
            setPadding(dp(17), dp(13), dp(18), dp(16))
            setBackgroundColor(navy)
        }
        header.addView(TextView(this).apply {
            text = "‹"
            textSize = 31f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(46)))
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        heading.addView(TextView(this).apply {
            text = "Tabs and tab groups"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        heading.addView(TextView(this).apply {
            text = "Manage your tabs and group preferences"
            textSize = 11f
            setTextColor(0xFFAAB8CA.toInt())
            setPadding(0, dp(3), 0, 0)
        })
        header.addView(heading)
        root.addView(header)

        val scroll = ScrollView(this).apply { overScrollMode = ScrollView.OVER_SCROLL_NEVER }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(28))
        }
        content.addView(TextView(this).apply {
            text = "TAB MANAGEMENT"
            textSize = 10f
            letterSpacing = 1.25f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF65758B.toInt())
            setPadding(dp(3), 0, 0, dp(10))
        })

        settingCard(
            content,
            "◷",
            "Move inactive tabs",
            "Automatically move tabs you have not used for 21 days into the Inactive section. You can restore an inactive tab whenever you need it.",
            "auto_archive_inactive_tabs",
            true
        )

        content.addView(TextView(this).apply {
            text = "TAB GROUPS"
            textSize = 10f
            letterSpacing = 1.25f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF65758B.toInt())
            setPadding(dp(3), dp(18), 0, dp(10))
        })

        settingCard(
            content,
            "⇄",
            "Automatically open tab groups from other devices",
            "Keep this turned on if you want Fox Browser to open tab groups shared from your other devices when account and cloud synchronisation become available.",
            "auto_open_remote_tab_groups",
            false
        )

        content.addView(TextView(this).apply {
            text = "Cross-device tab groups are not connected yet. This switch currently saves your preference only. Fox account and cloud synchronisation will be handled as a separate development step."
            textSize = 11f
            setTextColor(muted)
            setPadding(dp(4), dp(5), dp(4), 0)
        })
        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)
    }

    private fun settingCard(
        parent: LinearLayout,
        icon: String,
        title: String,
        description: String,
        key: String,
        defaultValue: Boolean
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(14), dp(12), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), 0xFFE5EAF0.toInt())
            }
            elevation = dp(1).toFloat()
        }
        card.addView(TextView(this).apply {
            text = icon
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(orange)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFFFFF0E9.toInt())
                cornerRadius = dp(12).toFloat()
            }
        }, LinearLayout.LayoutParams(dp(42), dp(42)))

        val labels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, dp(8), 0)
        }
        labels.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink)
        })
        labels.addView(TextView(this).apply {
            text = description
            textSize = 10.5f
            setTextColor(muted)
            setPadding(0, dp(5), 0, 0)
        })
        card.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val toggle = Switch(this).apply {
            isChecked = prefs.getBoolean(key, defaultValue)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(key, checked).apply()
                Toast.makeText(
                    this@TabsAndGroupsActivity,
                    if (checked) "Setting enabled" else "Setting disabled",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        card.addView(toggle)
        parent.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(9) })
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
