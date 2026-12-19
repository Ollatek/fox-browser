package com.ollatek.foxbrowser

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

class FoxDownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
        if (downloadId < 0L) return

        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(downloadId)
        val cursor = manager.query(query)
        var fileName = "Your file"
        var successful = false
        try {
            if (cursor.moveToFirst()) {
                val titleIndex = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                if (titleIndex >= 0) fileName = cursor.getString(titleIndex) ?: fileName
                successful = statusIndex >= 0 &&
                    cursor.getInt(statusIndex) == DownloadManager.STATUS_SUCCESSFUL
            }
        } finally {
            cursor.close()
        }

        val notificationId = (downloadId % Int.MAX_VALUE).toInt()
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        notificationManager.cancel(notificationId)

        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return

        val channelId = "fox_downloads"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId, "Fox Browser downloads", android.app.NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Download activity and completion alerts" }
            notificationManager.createNotificationChannel(channel)
        }

        val completedUri: Uri? = if (successful) manager.getUriForDownloadedFile(downloadId) else null
        val openIntent = if (completedUri != null) {
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(completedUri, manager.getMimeTypeForDownloadedFile(downloadId) ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            context.packageManager.getLaunchIntentForPackage(context.packageName)
        }
        val pendingIntent = openIntent?.let {
            PendingIntent.getActivity(
                context, notificationId, it,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            android.app.Notification.Builder(context, channelId)
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(if (successful) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if (successful) "Download complete" else "Download failed")
            .setContentText(fileName)
            .setStyle(android.app.Notification.BigTextStyle().bigText(
                if (successful) "$fileName has been downloaded. Tap to open it."
                else "$fileName could not be downloaded."
            ))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        notificationManager.notify(notificationId, notification)
    }
}
