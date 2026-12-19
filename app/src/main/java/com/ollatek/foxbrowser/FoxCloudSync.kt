package com.ollatek.foxbrowser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object FoxCloudSync {
    private fun now(): String = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
    private const val BASE = "https://yhqlbdpgdadapdqvcohp.supabase.co"
    private const val API_KEY = "sb_publishable_F70KK0D8ieZ9vW6soqEKQw_r1_h1YyCq"
    private const val PREFS = "fox_cloud_sync"

    data class Group(val id: String, val name: String, val sourceDeviceId: String?)

    private data class Session(val accessToken: String, val userId: String)

    private fun session(context: Context): Session {
        val saved = FoxAuth.refresh(context) ?: error("Sign in to your Fox account before syncing tab groups.")
        val token = saved.optString("access_token")
        val userId = saved.optString("user_id")
        if (token.isBlank() || userId.isBlank()) error("Your Fox session is incomplete. Please sign in again.")
        return Session(token, userId)
    }

    fun deviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString("device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString("device_id", created).apply()
        return created
    }

    private fun request(context: Context, path: String, method: String = "GET", body: JSONArray? = null): String {
        val s = session(context)
        val c = URL("$BASE/rest/v1/$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("apikey", API_KEY)
        c.setRequestProperty("Authorization", "Bearer ${s.accessToken}")
        c.setRequestProperty("Accept", "application/json")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal")
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        try {
            val code = c.responseCode
            val raw = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = try { JSONObject(raw).optString("message", JSONObject(raw).optString("hint", "HTTP $code")) }
                    catch (_: Exception) { "HTTP $code" }
                error("Fox cloud sync failed: $detail")
            }
            return raw
        } finally {
            c.disconnect()
        }
    }

    fun saveGroup(context: Context, name: String, tabs: JSONArray): String {
        val s = session(context)
        val device = deviceId(context)
        val deviceRows = JSONArray().put(JSONObject()
            .put("id", device).put("user_id", s.userId)
            .put("device_name", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL)
            .put("platform", "android")
            .put("last_seen_at", now())
            .put("updated_at", now()))
        request(context, "fox_devices?on_conflict=id", "POST", deviceRows)

        val groupId = UUID.randomUUID().toString()
        val now = now()
        val groupRows = JSONArray().put(JSONObject()
            .put("id", groupId).put("user_id", s.userId)
            .put("name", name.trim()).put("source_device_id", device)
            .put("created_at", now).put("updated_at", now))
        request(context, "fox_tab_groups?on_conflict=id", "POST", groupRows)

        val rows = JSONArray()
        for (i in 0 until tabs.length()) {
            val tab = tabs.optJSONObject(i) ?: continue
            val url = tab.optString("url")
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            rows.put(JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("group_id", groupId).put("user_id", s.userId)
                .put("url", url).put("title", tab.optString("title", ""))
                .put("position", rows.length())
                .put("created_at", now).put("updated_at", now))
        }
        if (rows.length() > 0) request(context, "fox_tabs?on_conflict=id", "POST", rows)
        return groupId
    }

    fun listGroups(context: Context): List<Group> {
        val device = deviceId(context)
        request(context, "fox_devices?on_conflict=id", "POST", JSONArray().put(JSONObject()
            .put("id", device)
            .put("user_id", session(context).userId)
            .put("device_name", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL)
            .put("platform", "android")
            .put("last_seen_at", now())
            .put("updated_at", now())))
        val raw = request(context, "fox_tab_groups?select=id,name,source_device_id,updated_at&deleted_at=is.null&order=updated_at.desc")
        val data = JSONArray(raw)
        return (0 until data.length()).mapNotNull { i ->
            val item = data.optJSONObject(i) ?: return@mapNotNull null
            Group(item.optString("id"), item.optString("name"), item.optString("source_device_id").takeIf { it.isNotBlank() && it != "null" })
        }
    }

    fun groupTabs(context: Context, groupId: String): List<Pair<String, String>> {
        val raw = request(context, "fox_tabs?select=url,title,position&group_id=eq.$groupId&order=position.asc")
        val data = JSONArray(raw)
        return (0 until data.length()).mapNotNull { i ->
            val item = data.optJSONObject(i) ?: return@mapNotNull null
            val url = item.optString("url")
            if (url.startsWith("https://") || url.startsWith("http://")) url to item.optString("title") else null
        }
    }

    fun isImported(context: Context, groupId: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet("imported_groups", emptySet())?.contains(groupId) == true

    fun markImported(context: Context, groupId: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet("imported_groups", emptySet())?.toMutableSet() ?: mutableSetOf()
        ids.add(groupId)
        prefs.edit().putStringSet("imported_groups", ids).apply()
    }

    fun isRemote(context: Context, group: Group): Boolean = group.sourceDeviceId != deviceId(context)
}
