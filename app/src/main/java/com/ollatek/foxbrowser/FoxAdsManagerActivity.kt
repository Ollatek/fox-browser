package com.ollatek.foxbrowser

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

class FoxAdsManagerActivity : ComponentActivity() {
    private val campaignExecutor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("fox_browser_data", MODE_PRIVATE) }
    private lateinit var list: LinearLayout
    private var selectedImageData = ""
    private var imageStatus: TextView? = null
    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedImageData = compressImage(uri)
            imageStatus?.text = if (selectedImageData.isNotBlank()) "Promotional image attached" else "Could not load image. Try another file."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            setBackgroundColor(0xFFF4F6FA.toInt())
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply { text = "Sponsored campaigns"; textSize = 22f; setTextColor(0xFF17263B.toInt()); setTypeface(null, android.graphics.Typeface.BOLD) })
        titles.addView(TextView(this).apply { text = "Manage paid promotions on Fox Home"; textSize = 12f; setTextColor(0xFF7D899A.toInt()); setPadding(0, dp(4), 0, 0) })
        header.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply { text = "×"; textSize = 27f; gravity = Gravity.CENTER; setTextColor(0xFF5B687A.toInt()); setOnClickListener { finish() } }, LinearLayout.LayoutParams(dp(40), dp(42)))
        root.addView(header)
        root.addView(TextView(this).apply {
            text = "Choose a 7, 14 or 30 day promotion and pay securely with Paystack. Every paid campaign still requires administrator approval before it appears on Fox Browser."
            textSize = 11f; setTextColor(0xFF76512B.toInt()); setPadding(dp(12), dp(11), dp(12), dp(11))
            background = rounded(0xFFFFF1D9.toInt(), 12)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14); bottomMargin = dp(12) })
        val add = button("+  Create campaign", true) { showEditor(null) }
        root.addView(add, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(12) })
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        renderCampaigns()
        syncLocalCampaignsToCloud()
    }

    private fun syncLocalCampaignsToCloud() {
        campaignExecutor.execute {
            try {
                if (FoxAuth.refresh(this@FoxAdsManagerActivity) == null) return@execute
                val campaigns = readCampaigns()
                var changed = false
                for (i in 0 until campaigns.length()) {
                    val item = campaigns.optJSONObject(i) ?: continue
                    val state = item.optString("cloudStatus")
                    if (state in listOf("Pending approval", "Approved", "Awaiting payment", "Payment initiated", "Awaiting payment setup", "Payment setup failed")) continue
                    try {
                        FoxCampaignCloud.submit(this@FoxAdsManagerActivity, item)
                        item.put("cloudStatus", "Pending approval")
                        changed = true
                    } catch (_: Exception) {
                        item.put("cloudStatus", "Sync failed")
                        changed = true
                    }
                }
                if (changed) {
                    saveCampaigns(campaigns)
                    runOnUiThread { if (!isFinishing) renderCampaigns() }
                }
            } catch (_: Exception) { }
        }
    }

    private fun updateCloudStatus(campaignId: String, status: String) {
        val campaigns = readCampaigns()
        for (i in 0 until campaigns.length()) {
            val item = campaigns.optJSONObject(i) ?: continue
            if (item.optString("id") == campaignId) item.put("cloudStatus", status)
        }
        saveCampaigns(campaigns)
    }

    private fun renderCampaigns() {
        list.removeAllViews()
        val campaigns = readCampaigns()
        if (campaigns.length() == 0) {
            val empty = TextView(this).apply {
                text = "No campaigns yet\n\nCreate your first sponsored promotion. It can include an image, advertiser name, destination link and campaign dates."
                textSize = 14f; gravity = Gravity.CENTER; setTextColor(0xFF7C899A.toInt()); setPadding(dp(22), dp(45), dp(22), dp(45))
                background = rounded(0xFFFFFFFF.toInt(), 16)
            }
            list.addView(empty)
            return
        }
        for (i in 0 until campaigns.length()) {
            val item = campaigns.optJSONObject(i) ?: continue
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(13), dp(14), dp(13))
                background = rounded(0xFFFFFFFF.toInt(), 16)
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            info.addView(TextView(this).apply { text = item.optString("title", "Untitled campaign"); textSize = 15f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(0xFF1B2A40.toInt()) })
            info.addView(TextView(this).apply {
                val status = if (item.optBoolean("enabled", true)) "Enabled" else "Paused"
                text = "${item.optString("advertiser")}  •  $status  •  ${item.optString("cloudStatus", "Not submitted")}"
                textSize = 11f; setTextColor(0xFF8793A3.toInt()); setPadding(0, dp(5), 0, 0)
            })
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply { text = "✎"; textSize = 22f; setTextColor(0xFFE5683D.toInt()); setPadding(dp(12), dp(4), dp(4), dp(4)); setOnClickListener { if (item.optString("cloudStatus") == "Approved") toast("Approved campaigns are managed by the administrator. Create a new campaign to submit changes.") else showEditor(item) } })
            card.addView(row)
            card.addView(TextView(this).apply {
                text = "Impressions: ${item.optInt("impressions")}    Clicks: ${item.optInt("clicks")}"
                textSize = 11f; setTextColor(0xFF69788D.toInt()); setPadding(0, dp(11), 0, dp(7))
            })
            val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val isPending = item.optString("cloudStatus") != "Approved"
            val toggle = if (isPending) {
                button("Pay / retry", true) { startPayment(item) }
            } else {
                button("Managed by admin", false) { }
            }
            if (!isPending) toggle.isEnabled = false
            controls.addView(toggle, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) })
            controls.addView(button("Delete", false) {
                AlertDialog.Builder(this@FoxAdsManagerActivity).setTitle("Delete campaign?")
                    .setMessage("This promotion will be removed from this device.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ ->
                        campaignExecutor.execute {
                            try {
                                if (item.optString("cloudStatus") == "Pending approval") {
                                    FoxCampaignCloud.deletePending(this@FoxAdsManagerActivity, item.optString("id"))
                                }
                                val updated = JSONArray()
                                for (j in 0 until campaigns.length()) if (j != i) updated.put(campaigns.optJSONObject(j))
                                saveCampaigns(updated)
                                runOnUiThread { if (!isFinishing) renderCampaigns() }
                            } catch (error: Exception) {
                                runOnUiThread { toast("Could not delete cloud campaign: " + (error.message ?: "Please try again")) }
                            }
                        }
                    }.show()
            }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(6) })
            card.addView(controls)
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }

    private fun startPayment(item: JSONObject) {
        val campaignId = item.optString("id")
        val startDate = item.optString("startDate")
        if (startDate.isBlank() || startDate == "null") {
            toast("Edit this campaign and choose its start date before paying.")
            showEditor(item)
            return
        }
        val options = arrayOf("7 days — ₦5,000", "14 days — ₦9,000", "30 days — ₦15,000")
        val values = intArrayOf(7, 14, 30)
        val current = values.indexOf(item.optInt("durationDays", 7)).takeIf { it >= 0 } ?: 0
        AlertDialog.Builder(this).setTitle("Choose campaign duration")
            .setSingleChoiceItems(options, current, null)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue to payment") { dialog, _ ->
                val selected = (dialog as AlertDialog).listView.checkedItemPosition.coerceIn(0, 2)
                val duration = values[selected]
                item.put("durationDays", duration)
                val all = readCampaigns()
                for (i in 0 until all.length()) {
                    val saved = all.optJSONObject(i) ?: continue
                    if (saved.optString("id") == campaignId) saved.put("durationDays", duration)
                }
                saveCampaigns(all)
                campaignExecutor.execute {
                    try {
                        FoxCampaignCloud.submit(this@FoxAdsManagerActivity, item)
                        val checkout = FoxCampaignCloud.initializePayment(this@FoxAdsManagerActivity, campaignId, duration)
                        runOnUiThread {
                            if (!isFinishing) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(checkout.optString("authorization_url"))))
                        }
                    } catch (error: Exception) {
                        runOnUiThread { if (!isFinishing) toast(error.message ?: "Could not start payment.") }
                    }
                }
            }.show()
    }

    private fun showEditor(existing: JSONObject?) {
        selectedImageData = existing?.optString("imageData").orEmpty()
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(12), dp(18), dp(8)) }
        fun field(hintText: String, value: String = "") = EditText(this).apply {
            hint = hintText; setSingleLine(true); textSize = 14f; setText(value)
            setPadding(dp(12), dp(10), dp(12), dp(10)); background = rounded(0xFFF1F4F8.toInt(), 10)
        }
        val promotionTitles = listOf(
            "Select a promotion title",
            "Special Offer — Limited Time Only",
            "Exclusive Deal Just for You",
            "Get 50% Off Today",
            "Save Big on Your Next Purchase",
            "Buy One, Get One Free",
            "Up to 70% Off Selected Items",
            "New Arrival — Shop Now",
            "Introducing Our Latest Product",
            "Don't Miss This Amazing Deal",
            "Limited Stock — Order Now",
            "Free Delivery on Your Order",
            "Enjoy Free Shipping",
            "Best Prices Guaranteed",
            "Upgrade Today — Get More Value",
            "Discover Our Premium Services",
            "Book Now and Save",
            "Register Today — Limited Slots",
            "Download the App Today",
            "Try It Free Today",
            "Join Thousands of Happy Customers",
            "Your Trusted Partner for Quality Service",
            "Celebrate With Our Special Offer",
            "Weekend Sale — Shop Now",
            "Flash Sale — Ends Soon",
            "Back in Stock — Get Yours Now",
            "Refer a Friend and Get Rewarded",
            "Other — Enter Your Own Title"
        )
        val titleSpinner = Spinner(this)
        val titleAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, promotionTitles).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        titleSpinner.adapter = titleAdapter
        val savedTitle = existing?.optString("title").orEmpty()
        val savedIndex = promotionTitles.indexOf(savedTitle).takeIf { it > 0 } ?: promotionTitles.lastIndex
        titleSpinner.setSelection(savedIndex)
        titleSpinner.background = rounded(0xFFF1F4F8.toInt(), 10)
        body.addView(TextView(this).apply {
            text = "Promotion title"; textSize = 12f; setTextColor(0xFF53647A.toInt())
            setPadding(dp(2), dp(2), 0, dp(5))
        })
        body.addView(titleSpinner, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(7) })
        val customTitle = field("Enter your own promotion title", if (savedIndex == promotionTitles.lastIndex) savedTitle else "")
        customTitle.visibility = if (savedIndex == promotionTitles.lastIndex) View.VISIBLE else View.GONE
        body.addView(customTitle, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        titleSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                customTitle.visibility = if (position == promotionTitles.lastIndex) View.VISIBLE else View.GONE
            }
        }
        val advertiser = field("Advertiser / business name", existing?.optString("advertiser").orEmpty())
        val destination = field("Destination URL (https://...)", existing?.optString("destination").orEmpty())
        var startDateValue = existing?.optString("startDate").orEmpty()
        val durationOptions = listOf("7 days — ₦5,000", "14 days — ₦9,000", "30 days — ₦15,000")
        val durationValues = listOf(7, 14, 30)
        val durationSpinner = Spinner(this)
        durationSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, durationOptions).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val savedDuration = existing?.optInt("durationDays", 7) ?: 7
        durationSpinner.setSelection(durationValues.indexOf(savedDuration).takeIf { it >= 0 } ?: 0)
        durationSpinner.background = rounded(0xFFFFF3EE.toInt(), 13)
        val dateHeading = TextView(this).apply {
            text = "Campaign schedule and pricing"
            textSize = 12f; setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF53647A.toInt()); setPadding(dp(2), dp(5), 0, dp(7))
        }
        body.addView(advertiser, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        body.addView(destination, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        body.addView(dateHeading)
        body.addView(TextView(this).apply {
            text = "Choose a start date and campaign duration. The end date will be calculated automatically."
            textSize = 11f; setTextColor(0xFF8793A3.toInt()); setPadding(dp(2), 0, 0, dp(8))
        })
        val dateRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val start = datePickerField("START DATE", startDateValue) { startDateValue = it }
        dateRow.addView(start, LinearLayout.LayoutParams(0, dp(76), 1f).apply { marginEnd = dp(6) })
        dateRow.addView(durationSpinner, LinearLayout.LayoutParams(0, dp(76), 1f).apply { marginStart = dp(6) })
        body.addView(dateRow, LinearLayout.LayoutParams(-1, dp(76)).apply { bottomMargin = dp(12) })
        val pick = button("Choose promotional image", false) { imagePicker.launch(arrayOf("image/*")) }
        body.addView(pick, LinearLayout.LayoutParams(-1, dp(44)))
        imageStatus = TextView(this).apply {
            text = if (selectedImageData.isNotBlank()) "Promotional image attached" else "Image optional — JPG or PNG recommended"
            textSize = 11f; setTextColor(0xFF77869A.toInt()); setPadding(0, dp(7), 0, dp(4))
        }
        body.addView(imageStatus)
        val enabled = CheckBox(this).apply { text = "Request activation after approval"; isChecked = existing?.optBoolean("requestedEnabled", true) ?: true; textSize = 13f }
        body.addView(enabled)
        val scroll = ScrollView(this).apply { addView(body) }
        val dialog = AlertDialog.Builder(this).setTitle(if (existing == null) "New campaign" else "Edit campaign")
            .setView(scroll).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val cleanTitle = if (titleSpinner.selectedItemPosition == promotionTitles.lastIndex) customTitle.text.toString().trim() else promotionTitles[titleSpinner.selectedItemPosition]
                val cleanAdvertiser = advertiser.text.toString().trim()
                val cleanUrl = destination.text.toString().trim()
                val datePattern = Regex("^\\d{4}-\\d{2}-\\d{2}$")
                if (cleanTitle.isBlank() || cleanTitle == promotionTitles.first() || cleanAdvertiser.isBlank()) { toast("Select a promotion title and enter the advertiser name"); return@setOnClickListener }
                if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) { toast("Enter a valid destination beginning with https://"); return@setOnClickListener }
                if (startDateValue.isBlank() || !datePattern.matches(startDateValue)) {
                    toast("Choose a campaign start date"); return@setOnClickListener
                }
                val campaigns = readCampaigns()
                val item = existing ?: JSONObject().put("id", UUID.randomUUID().toString()).put("impressions", 0).put("clicks", 0)
                item.put("title", cleanTitle).put("advertiser", cleanAdvertiser).put("destination", cleanUrl)
                    .put("startDate", startDateValue).put("endDate", "")
                    .put("durationDays", durationValues[durationSpinner.selectedItemPosition])
                    .put("requestedEnabled", enabled.isChecked).put("enabled", false)
                    .put("imageData", selectedImageData).put("cloudStatus", "Uploading")
                if (existing == null) campaigns.put(item)
                saveCampaigns(campaigns)
                val campaignId = item.optString("id")
                dialog.dismiss()
                renderCampaigns()
                toast("Submitting campaign to the Fox advertising network…")
                campaignExecutor.execute {
                    try {
                        FoxCampaignCloud.submit(this@FoxAdsManagerActivity, item)
                        updateCloudStatus(campaignId, "Awaiting payment")
                        val checkout = FoxCampaignCloud.initializePayment(
                            this@FoxAdsManagerActivity, campaignId, item.optInt("durationDays", 7)
                        )
                        updateCloudStatus(campaignId, "Payment initiated")
                        runOnUiThread {
                            if (!isFinishing) {
                                renderCampaigns()
                                toast("Opening secure Paystack checkout…")
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(checkout.optString("authorization_url"))))
                            }
                        }
                    } catch (error: Exception) {
                        val detail = error.message ?: "Cloud submission failed"
                        updateCloudStatus(campaignId, when {
                            detail.contains("Sign in", true) -> "Sign in required"
                            detail.contains("being configured", true) -> "Awaiting payment setup"
                            else -> "Payment setup failed"
                        })
                        runOnUiThread {
                            if (!isFinishing) {
                                renderCampaigns()
                                toast(if (detail.contains("being configured", true)) "Campaign saved. Paystack activation is still being configured." else "Campaign saved, but payment could not start: " + detail)
                                if (detail.contains("Sign in", true)) startActivity(Intent(this@FoxAdsManagerActivity, FoxAccountActivity::class.java))
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun datePickerField(label: String, initialValue: String, onDateSelected: (String) -> Unit): TextView {
        val field = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFF24364D.toInt())
            setPadding(dp(11), dp(10), dp(8), dp(8))
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(0xFFFFF3EE.toInt(), 13)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        fun showValue(value: String) {
            field.text = "📅  $label\\n" + if (value.isBlank()) "Tap to choose date" else value
        }
        showValue(initialValue)
        field.setOnClickListener {
            val calendar = Calendar.getInstance()
            if (initialValue.isNotBlank()) {
                try {
                    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(initialValue)
                    if (parsed != null) calendar.time = parsed
                } catch (_: Exception) { }
            }
            DatePickerDialog(this, { _, year, month, day ->
                val chosen = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day)
                showValue(chosen)
                onDateSelected(chosen)
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).apply {
                setTitle(if (label == "START DATE") "Choose promotion start date" else "Choose promotion end date")
                show()
            }
        }
        return field
    }

    private fun compressImage(uri: Uri): String {
        return try {
            val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return ""
            val maxSide = 900
            val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
            val resized = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
            val output = ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, 76, output)
            if (resized !== bitmap) resized.recycle()
            bitmap.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) { "" }
    }

    private fun readCampaigns() = JSONArray(prefs.getString("sponsored_campaigns", "[]") ?: "[]")
    private fun saveCampaigns(array: JSONArray) { prefs.edit().putString("sponsored_campaigns", array.toString()).apply() }
    private fun toast(message: String) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show() }
    private fun rounded(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun button(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f; isAllCaps = false
        setTextColor(if (primary) 0xFFFFFFFF.toInt() else 0xFF34445A.toInt())
        background = rounded(if (primary) 0xFFE5683D.toInt() else 0xFFE5EAF0.toInt(), 11)
        setOnClickListener { action() }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
