package com.ollatek.foxbrowser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object FoxCampaignCloud {
    private const val BASE = "https://yhqlbdpgdadapdqvcohp.supabase.co"
    private const val API_KEY = "sb_publishable_F70KK0D8ieZ9vW6soqEKQw_r1_hYyCq"

    private fun request(context: Context, path: String, method: String = "GET", body: JSONObject? = null, authenticated: Boolean = false): String {
        val connection = URL("$BASE/rest/v1/$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.setRequestProperty("apikey", API_KEY)
        connection.setRequestProperty("Accept", "application/json")
        if (authenticated) {
            val session = FoxAuth.refresh(context) ?: error("Sign in to your Fox account before submitting a campaign.")
            val token = session.optString("access_token")
            if (token.isBlank()) error("Your Fox account session is incomplete. Please sign in again.")
            connection.setRequestProperty("Authorization", "Bearer $token")
        }
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Prefer", "resolution=merge-duplicates,return=representation")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        try {
            val status = connection.responseCode
            val raw = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = try {
                    val error = JSONObject(raw)
                    error.optString("message", error.optString("hint", "HTTP $status"))
                } catch (_: Exception) { "HTTP $status" }
                error(message)
            }
            return raw
        } finally {
            connection.disconnect()
        }
    }

    fun submit(context: Context, campaign: JSONObject) {
        val session = FoxAuth.refresh(context) ?: error("Sign in to your Fox account before submitting a campaign.")
        val userId = session.optString("user_id")
        if (userId.isBlank()) error("Your Fox account session is incomplete. Please sign in again.")
        val id = campaign.optString("id").ifBlank { error("Campaign ID is missing.") }
        val start = campaign.optString("startDate").takeIf { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
        val end = campaign.optString("endDate").takeIf { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
        val body = JSONObject()
            .put("id", id)
            .put("owner_id", userId)
            .put("title", campaign.optString("title"))
            .put("advertiser", campaign.optString("advertiser"))
            .put("destination", campaign.optString("destination"))
            .put("start_date", start ?: JSONObject.NULL)
            .put("end_date", end ?: JSONObject.NULL)
            .put("image_data", campaign.optString("imageData"))
            .put("status", "pending")
            .put("enabled", false)
        request(context, "fox_sponsored_campaigns?on_conflict=id", "POST", body, authenticated = true)
    }


    fun initializePayment(context: Context, campaignId: String, durationDays: Int): JSONObject {
        if (durationDays !in 1..365) error("Choose a valid campaign duration between 1 and 365 days.")
        val session = FoxAuth.refresh(context) ?: error("Sign in to your Fox account before paying.")
        val token = session.optString("access_token")
        if (token.isBlank()) error("Your Fox account session is incomplete. Please sign in again.")
        val connection = URL("$BASE/functions/v1/fox-payments").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 25000
        connection.setRequestProperty("apikey", API_KEY)
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.doOutput = true
        val payload = JSONObject().put("action", "initialize")
            .put("campaign_id", campaignId).put("duration_days", durationDays)
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val raw = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val result = JSONObject(raw.ifBlank { "{}" })
            if (status !in 200..299) error(result.optString("error", "Could not start Paystack checkout."))
            if (result.optString("authorization_url").isBlank()) error("Paystack did not return a checkout link.")
            return result
        } finally {
            connection.disconnect()
        }
    }

    fun deletePending(context: Context, campaignId: String) {
        request(context, "fox_sponsored_campaigns?id=eq.$campaignId", "DELETE", authenticated = true)
    }

    fun isCampaignAdmin(context: Context): Boolean {
        val session = FoxAuth.refresh(context) ?: return false
        val userId = session.optString("user_id")
        if (userId.isBlank()) return false
        val rows = JSONArray(request(
            context,
            "fox_campaign_admins?select=user_id&user_id=eq.$userId",
            authenticated = true
        ))
        return rows.length() > 0
    }

    fun fetchAdminCampaigns(context: Context): JSONArray {
        if (!isCampaignAdmin(context)) error("Administrator access is required.")
        val campaigns = JSONArray(request(
            context,
            "fox_sponsored_campaigns?select=id,owner_id,title,advertiser,destination,start_date,end_date,image_data,status,enabled,payment_status,payment_reference,price_kobo,duration_days,impressions,clicks,created_at,rejection_reason&order=created_at.desc",
            authenticated = true
        ))
        val payments = JSONArray(request(
            context,
            "fox_ad_payments?select=campaign_id,reference,amount_kobo,status,refund_status,refund_reference,refund_amount_kobo,refunded_at,created_at&order=created_at.desc",
            authenticated = true
        ))
        val latest = HashMap<String, JSONObject>()
        for (i in 0 until payments.length()) {
            val payment = payments.optJSONObject(i) ?: continue
            val campaignId = payment.optString("campaign_id")
            if (campaignId.isNotBlank() && !latest.containsKey(campaignId)) latest[campaignId] = payment
        }
        for (i in 0 until campaigns.length()) {
            val campaign = campaigns.optJSONObject(i) ?: continue
            val payment = latest[campaign.optString("id")]
            if (payment != null) {
                campaign.put("ad_payment_status", payment.optString("status"))
                campaign.put("ad_payment_reference", payment.optString("reference"))
                campaign.put("ad_payment_amount_kobo", payment.optLong("amount_kobo"))
                campaign.put("refund_status", payment.optString("refund_status", "not_requested"))
                campaign.put("refund_reference", payment.optString("refund_reference"))
                campaign.put("refund_amount_kobo", payment.optLong("refund_amount_kobo"))
                campaign.put("refunded_at", payment.optString("refunded_at"))
            }
        }
        return campaigns
    }

    private fun paymentAction(context: Context, action: String, campaignId: String, status: String = "", reason: String = ""): JSONObject {
        val session = FoxAuth.refresh(context) ?: error("Sign in to your Fox account first.")
        val token = session.optString("access_token")
        if (token.isBlank()) error("Your Fox account session has expired. Sign in again.")
        val connection = URL("$BASE/functions/v1/fox-payments").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.setRequestProperty("apikey", API_KEY)
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.doOutput = true
        val body = JSONObject().put("action", action).put("campaign_id", campaignId)
        if (status.isNotBlank()) body.put("status", status)
        if (reason.isNotBlank()) body.put("reason", reason)
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val result = JSONObject(raw.ifBlank { "{}" })
            if (code !in 200..299) error(result.optString("error", "Administrator action failed."))
            return result
        } finally {
            connection.disconnect()
        }
    }

    fun moderateCampaign(context: Context, campaignId: String, status: String, reason: String = ""): JSONObject {
        if (status !in listOf("approved", "rejected", "paused")) error("Invalid campaign action.")
        if (!isCampaignAdmin(context)) error("Administrator access is required.")
        return paymentAction(context, "moderate_campaign", campaignId, status, reason)
    }

    fun issueCampaignRefund(context: Context, campaignId: String): JSONObject {
        if (!isCampaignAdmin(context)) error("Administrator access is required.")
        return paymentAction(context, "issue_refund", campaignId)
    }

    fun refreshCampaignRefund(context: Context, campaignId: String): JSONObject {
        if (!isCampaignAdmin(context)) error("Administrator access is required.")
        return paymentAction(context, "check_refund", campaignId)
    }


    fun fetchPricing(context: Context, activeOnly: Boolean = true): JSONArray {
        val filter = if (activeOnly) "&active=eq.true" else ""
        return JSONArray(request(context, "fox_ad_pricing?select=duration_days,amount_kobo,currency,active&order=duration_days.asc$filter"))
    }

    fun savePricing(context: Context, rows: JSONArray): JSONObject {
        if (!isCampaignAdmin(context)) error("Administrator access is required.")
        return paymentAction(context, "update_pricing", "", reason = rows.toString())
    }

    fun fetchPublic(context: Context): JSONArray {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val raw = request(
            context,
            "fox_sponsored_campaigns?select=id,title,advertiser,destination,start_date,end_date,image_data,impressions,clicks&status=eq.approved&enabled=eq.true&payment_status=eq.paid&order=created_at.desc"
        )
        val source = JSONArray(raw)
        val active = JSONArray()
        for (index in 0 until source.length()) {
            val item = source.optJSONObject(index) ?: continue
            val start = item.optString("start_date").takeIf { it.isNotBlank() && it != "null" }
            val end = item.optString("end_date").takeIf { it.isNotBlank() && it != "null" }
            if (start != null && today < start) continue
            if (end != null && today > end) continue
            active.put(JSONObject()
                .put("id", item.optString("id"))
                .put("title", item.optString("title"))
                .put("advertiser", item.optString("advertiser"))
                .put("destination", item.optString("destination"))
                .put("startDate", start ?: "")
                .put("endDate", end ?: "")
                .put("imageData", item.optString("image_data"))
                .put("impressions", item.optLong("impressions"))
                .put("clicks", item.optLong("clicks")))
        }
        return active
    }
}
