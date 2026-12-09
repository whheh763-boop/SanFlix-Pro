package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.net.HttpURLConnection
import java.net.URL

object SanFlixNotificationConstants {
    const val GLOBAL_TOPIC = "sanflix_all_users"
    const val CHANNEL_ID = "sanflix_alerts_channel"
    const val CHANNEL_NAME = "SanFlix-Pro Alerts"
    const val CHANNEL_DESC = "New movie/series releases, Live TV additions, and app updates"

    const val EXTRA_DEEP_LINK_TYPE = "sanflix_deep_link_type"
    const val EXTRA_DEEP_LINK_ID = "sanflix_deep_link_id"

    const val TYPE_MOVIE = "movie"
    const val TYPE_SERIES = "series"
    const val TYPE_LIVE_TV = "live_tv"
    const val TYPE_APP_UPDATE = "app_update"
}

object NotificationTopicManager {
    private const val TAG = "SanFlixFCM"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(SanFlixNotificationConstants.CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    SanFlixNotificationConstants.CHANNEL_ID,
                    SanFlixNotificationConstants.CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = SanFlixNotificationConstants.CHANNEL_DESC
                    enableLights(true)
                    lightColor = android.graphics.Color.RED
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun syncGlobalTopicSubscription(enabled: Boolean) {
        val firebaseInitialized = runCatching { FirebaseApp.getInstance() }.isSuccess
        if (!firebaseInitialized) {
            Log.d(TAG, "FCM topic sync skipped: FirebaseApp not initialized")
            return
        }
        try {
            val messaging = FirebaseMessaging.getInstance()
            if (enabled) {
                messaging.subscribeToTopic(SanFlixNotificationConstants.GLOBAL_TOPIC)
                    .addOnSuccessListener {
                        Log.i(TAG, "Subscribed to FCM topic: ${SanFlixNotificationConstants.GLOBAL_TOPIC}")
                    }
                    .addOnFailureListener { err ->
                        Log.w(TAG, "Topic subscribe notice: ${err.message}")
                    }
            } else {
                messaging.unsubscribeFromTopic(SanFlixNotificationConstants.GLOBAL_TOPIC)
                    .addOnSuccessListener {
                        Log.i(TAG, "Unsubscribed from FCM topic: ${SanFlixNotificationConstants.GLOBAL_TOPIC}")
                    }
                    .addOnFailureListener { err ->
                        Log.w(TAG, "Topic unsubscribe notice: ${err.message}")
                    }
            }
        } catch (e: Exception) {
            Log.w(TAG, "FCM topic sync skipped: ${e.message}")
        }
    }

    fun showSystemAlert(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        posterBitmap: Bitmap?,
        deepLinkType: String,
        targetId: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(SanFlixNotificationConstants.EXTRA_DEEP_LINK_TYPE, deepLinkType)
            putExtra(SanFlixNotificationConstants.EXTRA_DEEP_LINK_ID, targetId)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, SanFlixNotificationConstants.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText(body)
            .setColor(0xFFE50914.toInt())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (posterBitmap != null) {
            builder
                .setLargeIcon(posterBitmap)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(posterBitmap)
                        .bigLargeIcon(null as Bitmap?)
                        .setBigContentTitle(title)
                        .setSummaryText(body)
                )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (se: SecurityException) {
            Log.w(TAG, "Notification permission missing: ${se.message}")
        }
    }
}

class SanFlixMessagingService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "SanFlixFCM"
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.i(TAG, "FCM token refreshed")
        NotificationTopicManager.syncGlobalTopicSubscription(enabled = true)
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val title = data["title"]
            ?: remoteMessage.notification?.title
            ?: "SanFlix-Pro Alert"
        val body = data["body"]
            ?: data["message"]
            ?: remoteMessage.notification?.body
            ?: "New content is now available on SanFlix-Pro."
        val posterUrl = data["poster_url"]
            ?: data["image_url"]
            ?: remoteMessage.notification?.imageUrl?.toString()
            ?: ""
        val deepLinkType = data["type"]
            ?: data["category"]
            ?: SanFlixNotificationConstants.TYPE_MOVIE
        val targetId = data["target_id"]
            ?: data["movie_id"]
            ?: ""

        val bitmap = if (posterUrl.startsWith("http://") || posterUrl.startsWith("https://")) {
            downloadBitmapSafely(posterUrl)
        } else {
            null
        }

        val notifId = (targetId.ifBlank { title }).hashCode()
        NotificationTopicManager.showSystemAlert(
            context = applicationContext,
            notificationId = notifId,
            title = title,
            body = body,
            posterBitmap = bitmap,
            deepLinkType = deepLinkType.lowercase(),
            targetId = targetId
        )
    }

    private fun downloadBitmapSafely(urlString: String): Bitmap? {
        return try {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_000
                readTimeout = 4_000
                doInput = true
                connect()
            }
            conn.inputStream.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not load notification poster bitmap: ${e.message}")
            null
        }
    }
}
