package com.ollatek.foxbrowser

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.xmlpull.v1.XmlPullParser
import android.util.Xml
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class FoxNewsNotificationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private data class Headline(val title: String, val url: String, val source: String, val published: String, val time: Long)

    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("fox_browser_settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 &&
            applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        val feeds = listOf(
            "Premium Times" to "https://www.premiumtimesng.com/feed/",
            "Channels TV" to "https://www.channelstv.com/feed/",
            "Punch" to "https://punchng.com/feed/",
            "TheCable" to "https://www.thecable.ng/feed/",
            "Al Jazeera" to "https://www.aljazeera.com/xml/rss/all.xml",
            "BBC World" to "https://feeds.bbci.co.uk/news/world/rss.xml",
            "The Guardian" to "https://www.theguardian.com/world/rss",
            "NPR World" to "https://feeds.npr.org/1004/rss.xml",
            "Deutsche Welle" to "https://rss.dw.com/rdf/rss-en-all",
            "France 24" to "https://www.france24.com/en/rss"
        )
        val headlines = mutableListOf<Headline>()
        for ((source, feedUrl) in feeds) {
            try {
                val connection = URL(feedUrl).openConnection() as HttpURLConnection
                connection.connectTimeout = 7000
                connection.readTimeout = 9000
                connection.setRequestProperty("User-Agent", "FoxBrowser/1.0 (Android)")
                connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
                try {
                    connection.inputStream.use { stream ->
                        val parser = Xml.newPullParser()
                        parser.setInput(stream, null)
                        var event = parser.eventType
                        var inItem = false
                        var currentTag = ""
                        var title = ""
                        var link = ""
                        var pubDate = ""
                        while (event != XmlPullParser.END_DOCUMENT) {
                            when (event) {
                                XmlPullParser.START_TAG -> {
                                    currentTag = parser.name.lowercase(Locale.ROOT)
                                    if (currentTag == "item" || currentTag == "entry") {
                                        inItem = true
                                        title = ""; link = ""; pubDate = ""
                                    } else if (inItem && currentTag == "link" && link.isBlank()) {
                                        val href = parser.getAttributeValue(null, "href")
                                        if (!href.isNullOrBlank()) link = href
                                    }
                                }
                                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inItem) {
                                    val value = parser.text?.trim().orEmpty()
                                    when (currentTag) {
                                        "title" -> if (title.isBlank()) title = value
                                        "link" -> if (link.isBlank()) link = value
                                        "pubdate", "published", "updated" -> if (pubDate.isBlank()) pubDate = value
                                    }
                                }
                                XmlPullParser.END_TAG -> {
                                    val tag = parser.name.lowercase(Locale.ROOT)
                                    if (inItem && (tag == "item" || tag == "entry")) {
                                        if (title.isNotBlank() && link.startsWith("https://")) {
                                            headlines.add(Headline(title, link, source, pubDate, parseDate(pubDate)))
                                        }
                                        inItem = false
                                    }
                                    currentTag = ""
                                }
                            }
                            event = parser.next()
                        }
                    }
                } finally { connection.disconnect() }
            } catch (_: Exception) { }
        }

        val latest = headlines.maxByOrNull { it.time } ?: headlines.firstOrNull() ?: return Result.retry()
        val previousUrl = prefs.getString(KEY_LAST_URL, null)
        if (latest.url == previousUrl) return Result.success()

        createChannel()
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_URL, latest.url)
            putExtra(EXTRA_TITLE, latest.title)
            putExtra(EXTRA_SOURCE, latest.source)
            putExtra(EXTRA_PUBLISHED, latest.published)
        }
        val pending = PendingIntent.getActivity(
            applicationContext, latest.url.hashCode(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Latest news · ${latest.source}")
            .setContentText(latest.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(latest.title))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_NEWS)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        return try {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
            prefs.edit().putString(KEY_LAST_URL, latest.url).apply()
            Result.success()
        } catch (_: SecurityException) { Result.success() }
    }

    private fun parseDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss z", "yyyy-MM-dd'T'HH:mm:ssXXX")
        for (pattern in patterns) try {
            return SimpleDateFormat(pattern, Locale.US).parse(value)?.time ?: 0L
        } catch (_: Exception) { }
        return 0L
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(CHANNEL_ID, "Fox News Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Breaking and newly published headlines from Fox Browser news sources"
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val KEY_ENABLED = "news_notifications_enabled"
        const val KEY_LAST_URL = "news_notifications_last_url"
        const val EXTRA_URL = "fox_news_notification_url"
        const val EXTRA_TITLE = "fox_news_notification_title"
        const val EXTRA_SOURCE = "fox_news_notification_source"
        const val EXTRA_PUBLISHED = "fox_news_notification_published"
        private const val CHANNEL_ID = "fox_news_alerts"
        private const val NOTIFICATION_ID = 6101
        private const val WORK_NAME = "fox_news_notifications"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = PeriodicWorkRequestBuilder<FoxNewsNotificationWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, androidx.work.ExistingPeriodicWorkPolicy.UPDATE, request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
