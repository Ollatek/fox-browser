package com.ollatek.foxbrowser

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class FoxTabGroupsActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val navy = 0xFF0D1727.toInt()
    private val orange = 0xFFF56937.toInt()
    private val ink = 0xFF17263B.toInt()
    private val muted = 0xFF8290A2.toInt()
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private lateinit var saveButton: Button
    private val tabs by lazy {
        try { JSONArray(intent.getStringExtra("current_tabs") ?: "[]") }
        catch (_: Exception) { JSONArray() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        render()
        loadGroups()
    }

    private fun render() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFFF3F6FA.toInt()) }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15), dp(12), dp(16), dp(14))
            setBackgroundColor(navy)
        }
        header.addView(TextView(this).apply {
            text = "‹"; textSize = 30f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(44)))
        header.addView(TextView(this).apply {
            text = "Fox tab groups"; textSize = 19f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        })
        root.addView(header)

        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(18), dp(16), dp(24)) }
        body.addView(TextView(this).apply {
            text = "Save and access your tab groups on any device signed in to the same Fox account."
            textSize = 13f; setTextColor(muted)
        })
        status = TextView(this).apply { textSize = 12f; setTextColor(orange); setPadding(0, dp(10), 0, dp(10)) }
        body.addView(status)
        saveButton = Button(this).apply {
            text = "＋  Save current tabs as a group"; isAllCaps = false
            setOnClickListener { promptSaveGroup() }
        }
        body.addView(saveButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(20) })
        body.addView(TextView(this).apply {
            text = "SAVED TAB GROUPS"; textSize = 10f; letterSpacing = 1.2f
            setTypeface(null, Typeface.BOLD); setTextColor(0xFF65758B.toInt()); setPadding(dp(2), 0, 0, dp(10))
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(list)
        scroll.addView(body)
        root.addView(scroll)
        setContentView(root)
    }

    private fun promptSaveGroup() {
        if (tabs.length() == 0) {
            status.text = "There are no open tabs to save."
            return
        }
        val input = EditText(this).apply { hint = "e.g. Work research"; setSingleLine(true); setPadding(dp(14), dp(12), dp(14), dp(12)) }
        AlertDialog.Builder(this)
            .setTitle("Name this tab group")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) { status.text = "Enter a name for this group."; return@setPositiveButton }
                saveButton.isEnabled = false
                status.text = "Saving tabs securely to your Fox account…"
                worker.execute {
                    try {
                        FoxCloudSync.saveGroup(this, name, tabs)
                        runOnUiThread {
                            status.text = "Tab group saved and ready to sync across your devices."
                            saveButton.isEnabled = true
                            loadGroups()
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            status.text = e.message ?: "Could not save this tab group."
                            saveButton.isEnabled = true
                        }
                    }
                }
            }.show()
    }

    private fun loadGroups() {
        status.text = "Loading your saved tab groups…"
        worker.execute {
            try {
                val groups = FoxCloudSync.listGroups(this)
                runOnUiThread {
                    list.removeAllViews()
                    if (groups.isEmpty()) {
                        list.addView(TextView(this).apply {
                            text = "No saved groups yet. Save your open tabs to see them here."
                            textSize = 12f; setTextColor(muted); setPadding(dp(12), dp(16), dp(12), dp(16))
                        })
                    }
                    groups.forEach { group ->
                        val card = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(14), dp(13), dp(14), dp(12))
                            background = android.graphics.drawable.GradientDrawable().apply {
                                setColor(Color.WHITE); cornerRadius = dp(15).toFloat()
                                setStroke(dp(1), 0xFFE3E9F0.toInt())
                            }
                        }
                        card.addView(TextView(this).apply {
                            text = group.name; textSize = 14f; setTypeface(null, Typeface.BOLD); setTextColor(ink)
                        })
                        card.addView(TextView(this).apply {
                            text = if (FoxCloudSync.isRemote(this@FoxTabGroupsActivity, group)) "Saved from another device" else "Saved on this device"
                            textSize = 10f; setTextColor(muted); setPadding(0, dp(4), 0, dp(8))
                        })
                        val restore = Button(this).apply {
                            text = "Open group"; isAllCaps = false
                            setOnClickListener { restoreGroup(group.id) }
                        }
                        card.addView(restore, LinearLayout.LayoutParams(-1, -2))
                        list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
                    }
                    status.text = "Your groups are stored privately in your Fox account."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = e.message ?: "Could not load your saved groups." }
            }
        }
    }

    private fun restoreGroup(id: String) {
        status.text = "Opening tab group…"
        worker.execute {
            try {
                val tabs = FoxCloudSync.groupTabs(this, id)
                if (tabs.isEmpty()) error("This group has no restorable web pages.")
                FoxCloudSync.markImported(this, id)
                val urls = ArrayList(tabs.map { it.first })
                runOnUiThread {
                    setResult(RESULT_OK, Intent().putStringArrayListExtra("restored_urls", urls))
                    finish()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = e.message ?: "Could not open this tab group." }
            }
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
