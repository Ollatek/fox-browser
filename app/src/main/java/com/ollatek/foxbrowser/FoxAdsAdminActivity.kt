package com.ollatek.foxbrowser

import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.ImageView
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class FoxAdsAdminActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var content: LinearLayout
    private lateinit var summary: TextView
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF3F6FA.toInt())
            setPadding(dp(18), dp(16), dp(18), dp(18))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBox.addView(TextView(this).apply {
            text = "Ad approval centre"; textSize = 22f; setTextColor(0xFF17263B.toInt()); setTypeface(null, Typeface.BOLD)
        })
        titleBox.addView(TextView(this).apply {
            text = "Review and manage Fox sponsored campaigns"; textSize = 12f; setTextColor(0xFF7D899A.toInt()); setPadding(0, dp(4), 0, 0)
        })
        header.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(actionButton("Refresh", false) { loadCampaigns() }, LinearLayout.LayoutParams(dp(92), dp(40)))
        root.addView(header)
        root.addView(actionButton("Manage ad pricing", true) { openPricingManager() }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(10) })
        summary = TextView(this).apply {
            text = "Connecting to the Fox advertising network…"
            textSize = 12f; setTextColor(0xFF76512B.toInt()); setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(0xFFFFF1D9.toInt(), 13)
        }
        root.addView(summary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14); bottomMargin = dp(12) })
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        loadCampaigns()
    }


    private fun openPricingManager() {
        summary.text = "Loading advertising prices…"
        worker.execute {
            try {
                val rows = FoxCampaignCloud.fetchPricing(this@FoxAdsAdminActivity, false)
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
                    val scroll = ScrollView(this).apply { addView(panel) }
                    val durationFields = mutableListOf<EditText>()
                    val priceFields = mutableListOf<EditText>()
                    val activeFields = mutableListOf<android.widget.CheckBox>()
                    fun addRow(days: Int, amountNaira: Long, active: Boolean) {
                        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(9), dp(10), dp(9)); background = rounded(0xFFF3F6FA.toInt(), 10) }
                        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                        val daysField = EditText(this).apply { hint = "Days"; setText(if (days == 0) "" else days.toString()); inputType = android.text.InputType.TYPE_CLASS_NUMBER; textSize = 13f }
                        val priceField = EditText(this).apply { hint = "Price in ₦"; setText(if (amountNaira == 0L) "" else amountNaira.toString()); inputType = android.text.InputType.TYPE_CLASS_NUMBER; textSize = 13f }
                        line.addView(daysField, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
                        line.addView(priceField, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
                        val enabled = android.widget.CheckBox(this).apply { text = "Available to advertisers"; isChecked = active; textSize = 12f }
                        card.addView(line); card.addView(enabled)
                        panel.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
                        durationFields.add(daysField); priceFields.add(priceField); activeFields.add(enabled)
                    }
                    for (i in 0 until rows.length()) {
                        val row = rows.optJSONObject(i) ?: continue
                        addRow(row.optInt("duration_days"), row.optLong("amount_kobo") / 100, row.optBoolean("active", true))
                    }
                    addRow(0, 0, true)
                    panel.addView(TextView(this).apply {
                        text = "Edit existing packages or use the final blank row to add a new package. Prices are in Nigerian naira. Deactivate a package to hide it without deleting its history."
                        textSize = 11f; setTextColor(0xFF718096.toInt()); setPadding(0, dp(5), 0, dp(5))
                    })
                    val dialog = AlertDialog.Builder(this).setTitle("Sponsored ad pricing").setView(scroll)
                        .setNegativeButton("Cancel", null).setPositiveButton("Save pricing", null).create()
                    dialog.setOnShowListener {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                            val payload = JSONArray()
                            val seen = mutableSetOf<Int>()
                            for (i in durationFields.indices) {
                                val dayText = durationFields[i].text.toString().trim()
                                val priceText = priceFields[i].text.toString().trim()
                                if (dayText.isBlank() && priceText.isBlank()) continue
                                val days = dayText.toIntOrNull()
                                val naira = priceText.toLongOrNull()
                                if (days == null || days !in 1..365 || naira == null || naira <= 0) { toast("Enter a duration from 1 to 365 days and a price above ₦0."); return@setOnClickListener }
                                if (!seen.add(days)) { toast("Each campaign duration must be unique."); return@setOnClickListener }
                                payload.put(JSONObject().put("duration_days", days).put("amount_kobo", naira * 100).put("currency", "NGN").put("active", activeFields[i].isChecked))
                            }
                            if (payload.length() == 0) { toast("Add at least one pricing package."); return@setOnClickListener }
                            dialog.dismiss()
                            summary.text = "Saving updated advertising prices…"
                            worker.execute {
                                try {
                                    FoxCampaignCloud.savePricing(this@FoxAdsAdminActivity, payload)
                                    val refreshed = FoxCampaignCloud.fetchAdminCampaigns(this@FoxAdsAdminActivity)
                                    runOnUiThread { renderCampaigns(refreshed); toast("Sponsored ad prices updated successfully.") }
                                } catch (error: Exception) {
                                    runOnUiThread { toast(error.message ?: "Could not save pricing.") }
                                }
                            }
                        }
                    }
                    dialog.show()
                }
            } catch (error: Exception) {
                runOnUiThread { toast(error.message ?: "Could not load pricing.") }
            }
        }
    }

    private fun loadCampaigns() {
        if (loading) return
        loading = true
        summary.text = "Checking administrator permissions and loading campaigns…"
        worker.execute {
            try {
                val session = FoxAuth.refresh(this@FoxAdsAdminActivity)
                if (session == null) {
                    runOnUiThread {
                        loading = false
                        showAccessMessage("Sign in to your Fox account to access campaign approvals.", true)
                    }
                    return@execute
                }
                val isAdmin = FoxCampaignCloud.isCampaignAdmin(this@FoxAdsAdminActivity)
                if (!isAdmin) {
                    runOnUiThread {
                        loading = false
                        showAccessMessage("This Fox account has not been granted administrator access yet. Ask the project owner to add your account to the Fox campaign administrators list.", false)
                    }
                    return@execute
                }
                val campaigns = FoxCampaignCloud.fetchAdminCampaigns(this@FoxAdsAdminActivity)
                runOnUiThread {
                    loading = false
                    renderCampaigns(campaigns)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    loading = false
                    showAccessMessage(error.message ?: "Could not load campaign approvals. Check your connection and try again.", false)
                }
            }
        }
    }

    private fun showAccessMessage(message: String, signIn: Boolean) {
        summary.text = message
        content.removeAllViews()
        content.addView(TextView(this).apply {
            text = if (signIn) "Fox account sign-in required" else "Administrator access required"
            textSize = 18f; setTypeface(null, Typeface.BOLD); setTextColor(0xFF17263B.toInt())
            setPadding(0, dp(18), 0, dp(8))
        })
        content.addView(TextView(this).apply {
            text = if (signIn) "Sign in with the Fox account that should manage advertising approvals. After signing in, return here and tap Refresh."
                else "The approval dashboard is protected by Supabase Row Level Security. A normal Fox account cannot approve, reject or activate campaigns."
            textSize = 13f; setTextColor(0xFF66758A.toInt()); setPadding(0, 0, 0, dp(16))
        })
        if (signIn) content.addView(actionButton("Sign in to Fox account", true) {
            startActivity(Intent(this, FoxAccountActivity::class.java))
        }, LinearLayout.LayoutParams(-1, dp(46)))
        content.addView(actionButton("Try again", false) { loadCampaigns() }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(9) })
    }

    private fun renderCampaigns(campaigns: JSONArray) {
        content.removeAllViews()
        var pending = 0
        var approved = 0
        var rejected = 0
        var impressions = 0L
        var clicks = 0L
        for (i in 0 until campaigns.length()) {
            val item = campaigns.optJSONObject(i) ?: continue
            when (item.optString("status")) {
                "pending" -> pending++
                "approved" -> approved++
                "rejected" -> rejected++
            }
            impressions += item.optLong("impressions")
            clicks += item.optLong("clicks")
        }
        summary.text = "$pending awaiting review  •  $approved approved  •  $rejected rejected\n$impressions impressions  •  $clicks clicks"
        if (campaigns.length() == 0) {
            content.addView(TextView(this).apply {
                text = "No campaigns have been submitted yet."
                textSize = 15f; setTextColor(0xFF66758A.toInt()); gravity = Gravity.CENTER
                setPadding(dp(12), dp(42), dp(12), dp(42))
            })
            return
        }
        for (i in 0 until campaigns.length()) {
            val item = campaigns.optJSONObject(i) ?: continue
            val status = item.optString("status", "pending")
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = rounded(0xFFFFFFFF.toInt(), 15)
                elevation = dp(2).toFloat()
            }
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(this).apply {
                text = item.optString("title", "Untitled promotion")
                textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(0xFF17263B.toInt())
            }, LinearLayout.LayoutParams(0, -2, 1f))
            top.addView(TextView(this).apply {
                text = status.uppercase()
                textSize = 10f; setTypeface(null, Typeface.BOLD)
                setTextColor(when (status) { "approved" -> 0xFF16804A.toInt(); "rejected" -> 0xFFB42318.toInt(); else -> 0xFFB76A13.toInt() })
                setPadding(dp(8), dp(5), dp(8), dp(5))
                background = rounded(when (status) { "approved" -> 0xFFE7F6ED.toInt(); "rejected" -> 0xFFFDECEC.toInt(); else -> 0xFFFFF2DC.toInt() }, 20)
            })
            card.addView(top)
            val advertiserName = item.optString("advertiser").ifBlank { "Not provided" }
            val destinationUrl = item.optString("destination").ifBlank { "Not provided" }
            addInfo(card, "Advertiser: $advertiserName")
            addInfo(card, "Destination: $destinationUrl")
            val start = item.optString("start_date").takeIf { it.isNotBlank() && it != "null" } ?: "Not set"
            val end = item.optString("end_date").takeIf { it.isNotBlank() && it != "null" } ?: "Not set"
            addInfo(card, "Schedule: $start to $end")
            val paymentStatus = item.optString("payment_status", "unpaid").uppercase()
            val amountNaira = item.optLong("price_kobo") / 100
            addInfo(card, "Payment: $paymentStatus" + if (amountNaira > 0) "  •  ₦${String.format("%,d", amountNaira)}" else "")
            val refundStatus = item.optString("refund_status", "not_requested").ifBlank { "not_requested" }
            if (refundStatus != "not_requested") {
                addInfo(card, "Refund: " + refundStatus.replace("_", " ").uppercase())
                item.optString("refund_reference").takeIf { it.isNotBlank() && it != "null" }?.let { addInfo(card, "Refund reference: $it") }
            }
            item.optString("rejection_reason").takeIf { it.isNotBlank() && it != "null" }?.let { addInfo(card, "Rejection reason: $it") }
            addInfo(card, "Duration: " + item.optInt("duration_days").takeIf { it > 0 }?.let { "$it days" }.orEmpty().ifBlank { "Not selected" })
            addInfo(card, "Performance: ${item.optLong("impressions")} impressions  •  ${item.optLong("clicks")} clicks")
            addInfo(card, "Submitted by: ${item.optString("owner_id")}")
            card.addView(actionButton("Preview full advertisement", false) { showCampaignPreview(item) }, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(11) })
            if (status == "pending" || status == "approved") {
                val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                if (status == "pending") {
                    if (paymentStatus == "PAID") {
                        buttons.addView(actionButton("Approve", true) { confirmAction(item, "approved", "Approve this campaign?") },
                            LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(5) })
                    } else {
                        val paymentRequired = actionButton("Payment required", false) { }
                        paymentRequired.isEnabled = false
                        buttons.addView(paymentRequired, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(5) })
                    }
                    buttons.addView(actionButton("Reject", false) { confirmAction(item, "rejected", "Reject this campaign?") },
                        LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(5) })
                } else {
                    buttons.addView(actionButton(if (item.optBoolean("enabled")) "Pause campaign" else "Activate campaign", false) {
                        confirmAction(item, if (item.optBoolean("enabled")) "paused" else "approved",
                            if (item.optBoolean("enabled")) "Pause this campaign?" else "Activate this campaign?")
                    }, LinearLayout.LayoutParams(-1, dp(42)))
                }
                card.addView(buttons, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(12) })
            }
            val paidStatus = item.optString("ad_payment_status", "").ifBlank { item.optString("payment_status", "unpaid") }
            if (status == "rejected" && (paidStatus.equals("paid", ignoreCase = true) || paidStatus.equals("refunded", ignoreCase = true))) {
                when (refundStatus) {
                    "not_requested", "failed" -> card.addView(actionButton("Issue full refund", true) {
                        confirmRefund(item)
                    }, LinearLayout.LayoutParams(-1, dp(43)).apply { topMargin = dp(10) })
                    "pending", "processing", "needs_attention" -> card.addView(actionButton("Check refund status", false) {
                        checkRefund(item)
                    }, LinearLayout.LayoutParams(-1, dp(43)).apply { topMargin = dp(10) })
                    "processed" -> card.addView(TextView(this).apply {
                        text = "FULL REFUND COMPLETED"
                        textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(0xFF16804A.toInt())
                        setPadding(0, dp(12), 0, 0)
                    })
                }
            }
            content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(11) })
        }
    }

    private fun showCampaignPreview(item: JSONObject) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val imageData = item.optString("image_data").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        if (imageData.isNotBlank()) {
            try {
                val encoded = imageData.substringAfter("base64,", imageData)
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap != null) {
                    panel.addView(ImageView(this).apply {
                        setImageBitmap(bitmap)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        adjustViewBounds = true
                        contentDescription = "Advertisement product image"
                    }, LinearLayout.LayoutParams(-1, dp(220)).apply { bottomMargin = dp(14) })
                }
            } catch (_: Exception) {
                panel.addView(TextView(this).apply {
                    text = "The attached image could not be previewed."
                    setTextColor(0xFFB42318.toInt()); textSize = 12f
                })
            }
        } else {
            panel.addView(TextView(this).apply {
                text = "No product image was attached to this campaign."
                setTextColor(0xFFB76A13.toInt()); textSize = 12f
                setPadding(dp(12), dp(14), dp(12), dp(14))
                background = rounded(0xFFFFF2DC.toInt(), 10)
            })
        }
        fun detail(label: String, value: String) {
            panel.addView(TextView(this).apply {
                text = label
                textSize = 10f; setTextColor(0xFF8793A3.toInt())
                setPadding(0, dp(8), 0, dp(2))
            })
            panel.addView(TextView(this).apply {
                text = value.ifBlank { "Not provided" }
                textSize = 14f; setTextColor(0xFF17263B.toInt())
            })
        }
        detail("PROMOTIONAL TITLE / AD CONTENT", item.optString("title"))
        detail("ADVERTISER / BUSINESS NAME", item.optString("advertiser"))
        detail("DESTINATION URL", item.optString("destination"))
        detail("CAMPAIGN START DATE", item.optString("start_date").takeIf { it.isNotBlank() && it != "null" } ?: "Not selected")
        detail("CAMPAIGN END DATE", item.optString("end_date").takeIf { it.isNotBlank() && it != "null" } ?: "Not selected")
        detail("SUBMITTED", item.optString("created_at"))
        detail("CAMPAIGN STATUS", item.optString("status").uppercase())
        detail("ADVERTISER ACCOUNT ID", item.optString("owner_id"))
        val scroll = ScrollView(this).apply { addView(panel) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Advertisement compliance preview")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .setNeutralButton("Open destination", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val url = item.optString("destination")
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) { toast("No app can open this destination.") }
            }
        }
        dialog.show()
    }

    private fun confirmAction(item: JSONObject, action: String, question: String) {
        val reasonInput = if (action == "rejected") EditText(this).apply {
            hint = "Explain why this advert was rejected"
            minLines = 2
            setPadding(dp(14), dp(12), dp(14), dp(12))
        } else null
        val builder = AlertDialog.Builder(this)
            .setTitle(when (action) { "rejected" -> "Reject advertisement"; "paused" -> "Pause campaign"; else -> "Approve advertisement" })
            .setMessage(question + "\n\n" + item.optString("title") + if (reasonInput != null) "\n\nA rejection reason is required. No refund will be issued automatically." else "")
            .setNegativeButton("Cancel", null)
            .setPositiveButton(when (action) { "rejected" -> "Reject advert"; "paused" -> "Pause campaign"; else -> "Approve" }) { _, _ ->
                val reason = reasonInput?.text?.toString()?.trim().orEmpty()
                if (action == "rejected" && reason.length < 5) {
                    toast("Please enter a clear rejection reason.")
                    return@setPositiveButton
                }
                summary.text = "Updating campaign…"
                worker.execute {
                    try {
                        FoxCampaignCloud.moderateCampaign(this@FoxAdsAdminActivity, item.optString("id"), action, reason)
                        val refreshed = FoxCampaignCloud.fetchAdminCampaigns(this@FoxAdsAdminActivity)
                        runOnUiThread { renderCampaigns(refreshed); toast(if (action == "rejected") "Advert rejected. No refund has been issued." else "Campaign approved.") }
                    } catch (error: Exception) {
                        runOnUiThread { toast(error.message ?: "Could not update campaign.") }
                    }
                }
            }
        if (reasonInput != null) builder.setView(reasonInput)
        builder.show()
    }

    private fun confirmRefund(item: JSONObject) {
        val amount = item.optLong("ad_payment_amount_kobo", item.optLong("price_kobo")) / 100
        AlertDialog.Builder(this)
            .setTitle("Issue full refund?")
            .setMessage("This will request a full refund of ₦${String.format("%,d", amount)} for:\n\n${item.optString("title")}\n\nThe advert will remain rejected and disabled. Once Paystack accepts the request, the refund status will be tracked here. This action may not be reversible.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Issue refund") { _, _ ->
                summary.text = "Submitting refund request to Paystack…"
                worker.execute {
                    try {
                        val result = FoxCampaignCloud.issueCampaignRefund(this@FoxAdsAdminActivity, item.optString("id"))
                        val status = result.optString("refund_status", "pending")
                        val refreshed = FoxCampaignCloud.fetchAdminCampaigns(this@FoxAdsAdminActivity)
                        runOnUiThread {
                            renderCampaigns(refreshed)
                            toast(if (status == "processed") "Paystack confirms the refund is processed." else "Refund request submitted. Status: ${status.replace("_", " ")}.")
                        }
                    } catch (error: Exception) {
                        runOnUiThread { toast(error.message ?: "Could not submit refund request.") }
                    }
                }
            }.show()
    }

    private fun checkRefund(item: JSONObject) {
        summary.text = "Checking refund status with Paystack…"
        worker.execute {
            try {
                FoxCampaignCloud.refreshCampaignRefund(this@FoxAdsAdminActivity, item.optString("id"))
                val refreshed = FoxCampaignCloud.fetchAdminCampaigns(this@FoxAdsAdminActivity)
                runOnUiThread { renderCampaigns(refreshed); toast("Refund status refreshed.") }
            } catch (error: Exception) {
                runOnUiThread { toast(error.message ?: "Could not check refund status.") }
            }
        }
    }

    private fun addInfo(parent: LinearLayout, value: String) {
        parent.addView(TextView(this).apply {
            text = value; textSize = 11f; setTextColor(0xFF6C7A8D.toInt())
            setPadding(0, dp(5), 0, 0)
        })
    }

    private fun actionButton(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f; isAllCaps = false
        setTextColor(if (primary) 0xFFFFFFFF.toInt() else 0xFF34445A.toInt())
        background = rounded(if (primary) 0xFFE5683D.toInt() else 0xFFE5EAF0.toInt(), 11)
        setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
