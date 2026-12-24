package com.example.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

data class NotificationPreferences(
    val messagesEnabled: Boolean = true,
    val callsEnabled: Boolean = true,
    val aiEnabled: Boolean = true,
    val statusEnabled: Boolean = true,
    val hidePreviews: Boolean = false
)

enum class AppNotificationKind {
    MESSAGE, CALL, AI, STATUS, SYSTEM
}

data class AppNotificationItem(
    val id: String,
    val kind: AppNotificationKind,
    val title: String,
    val body: String,
    val timestampMs: Long,
    val read: Boolean = false,
    val conversationId: String? = null,
    val callRoomId: String? = null
)

object ChatterNotificationManager {

    const val CHANNEL_MESSAGES = "chatter_messages"
    const val CHANNEL_CALLS = "chatter_calls"
    const val CHANNEL_AI = "chatter_ai"
    const val CHANNEL_STATUS = "chatter_status"

    const val EXTRA_OPEN_CONVERSATION_ID = "extra_open_conversation_id"
    const val EXTRA_OPEN_CALL_ROOM_ID = "extra_open_call_room_id"
    const val EXTRA_OPEN_TAB = "extra_open_tab"

    private const val PREFS_NAME = "chatter_notification_prefs"
    private const val KEY_MESSAGES = "notif_messages_enabled"
    private const val KEY_CALLS = "notif_calls_enabled"
    private const val KEY_AI = "notif_ai_enabled"
    private const val KEY_STATUS = "notif_status_enabled"
    private const val KEY_HIDE_PREVIEWS = "notif_hide_previews"

    private const val TEST_NOTIFICATION_ID = 9001

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val messagesChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "Messages",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming chat messages and group room replies"
            enableVibration(true)
            setShowBadge(true)
        }

        val callsChannel = NotificationChannel(
            CHANNEL_CALLS,
            "Incoming Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Voice and video call alerts"
            enableVibration(true)
            setShowBadge(true)
        }

        val aiChannel = NotificationChannel(
            CHANNEL_AI,
            "Chatter AI",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "AI summaries, replies, and assistant updates"
            setShowBadge(false)
        }

        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            "Pulse Updates",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "New 24-hour status updates from contacts"
            setShowBadge(false)
        }

        manager.createNotificationChannels(
            listOf(messagesChannel, callsChannel, aiChannel, statusChannel)
        )
    }

    fun hasSystemPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun loadPreferences(context: Context): NotificationPreferences {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return NotificationPreferences(
            messagesEnabled = prefs.getBoolean(KEY_MESSAGES, true),
            callsEnabled = prefs.getBoolean(KEY_CALLS, true),
            aiEnabled = prefs.getBoolean(KEY_AI, true),
            statusEnabled = prefs.getBoolean(KEY_STATUS, true),
            hidePreviews = prefs.getBoolean(KEY_HIDE_PREVIEWS, false)
        )
    }

    fun savePreferences(context: Context, prefsValue: NotificationPreferences) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_MESSAGES, prefsValue.messagesEnabled)
            .putBoolean(KEY_CALLS, prefsValue.callsEnabled)
            .putBoolean(KEY_AI, prefsValue.aiEnabled)
            .putBoolean(KEY_STATUS, prefsValue.statusEnabled)
            .putBoolean(KEY_HIDE_PREVIEWS, prefsValue.hidePreviews)
            .apply()
    }

    fun showMessageNotification(
        context: Context,
        conversationId: String,
        title: String,
        senderName: String,
        messageText: String,
        unreadCount: Int,
        isAppLocked: Boolean
    ): Boolean {
        val settings = loadPreferences(context)
        if (!settings.messagesEnabled || !hasSystemPermission(context)) return false
        createChannels(context)

        val concealBody = settings.hidePreviews || isAppLocked
        val visibleText = if (concealBody) {
            if (unreadCount > 1) "$unreadCount new messages" else "New message"
        } else {
            SecurityGuard.sanitizeText(messageText, 240).ifBlank { "Sent a message" }
        }
        val visibleTitle = if (isAppLocked) "Chatter" else SecurityGuard.sanitizeText(title, 80).ifBlank { "New message" }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CONVERSATION_ID, conversationId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            conversationId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val selfPerson = Person.Builder().setName("You").build()
        val senderPerson = Person.Builder()
            .setName(if (isAppLocked) "Chatter" else senderName.ifBlank { visibleTitle })
            .build()

        val style = NotificationCompat.MessagingStyle(selfPerson)
            .setConversationTitle(if (title != senderName && !isAppLocked) visibleTitle else null)
            .addMessage(visibleText, System.currentTimeMillis(), senderPerson)

        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_chatter)
            .setContentTitle(visibleTitle)
            .setContentText(visibleText)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(
                if (concealBody) NotificationCompat.VISIBILITY_PRIVATE
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setNumber(unreadCount.coerceAtLeast(1))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return safeNotify(context, notificationIdForConversation(conversationId), notification)
    }

    fun showIncomingCallNotification(
        context: Context,
        roomId: String,
        callerName: String,
        callType: String,
        isAppLocked: Boolean
    ): Boolean {
        val settings = loadPreferences(context)
        if (!settings.callsEnabled || !hasSystemPermission(context)) return false
        createChannels(context)

        val label = if (callType == "video") "Incoming video call" else "Incoming voice call"
        val title = if (isAppLocked) "Chatter" else SecurityGuard.sanitizeText(callerName, 80).ifBlank { "Someone" }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CALL_ROOM_ID, roomId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ("call_$roomId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_notification_chatter)
            .setContentTitle(title)
            .setContentText(label)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()

        return safeNotify(context, notificationIdForCall(roomId), notification)
    }

    fun showAiNotification(context: Context, title: String, body: String): Boolean {
        val settings = loadPreferences(context)
        if (!settings.aiEnabled || !hasSystemPermission(context)) return false
        createChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, MainTab.AI.name)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            "chatter_ai_tab".hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_AI)
            .setSmallIcon(R.drawable.ic_notification_chatter)
            .setContentTitle(SecurityGuard.sanitizeText(title, 80))
            .setContentText(SecurityGuard.sanitizeText(body, 240))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return safeNotify(context, "ai_${System.currentTimeMillis()}".hashCode(), notification)
    }

    fun showStatusNotification(
        context: Context,
        statusId: String,
        authorName: String,
        previewText: String,
        isAppLocked: Boolean
    ): Boolean {
        val settings = loadPreferences(context)
        if (!settings.statusEnabled || !hasSystemPermission(context)) return false
        createChannels(context)

        val concealBody = settings.hidePreviews || isAppLocked
        val title = if (isAppLocked) "Chatter" else SecurityGuard.sanitizeText(authorName, 80).ifBlank { "New Pulse update" }
        val body = if (concealBody) "Shared a new Pulse update" else SecurityGuard.sanitizeText(previewText, 180).ifBlank { "Shared a new Pulse update" }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, MainTab.UPDATES.name)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ("status_$statusId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_notification_chatter)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return safeNotify(context, 70_000 + (statusId.hashCode() and 0x7FFF), notification)
    }

    fun showTestNotification(context: Context): Boolean {
        if (!hasSystemPermission(context)) return false
        createChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            TEST_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_chatter)
            .setContentTitle("Chatter notifications are live")
            .setContentText("Messages, calls, and AI updates will appear right here.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return safeNotify(context, TEST_NOTIFICATION_ID, notification)
    }

    fun cancelConversationNotification(context: Context, conversationId: String) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationIdForConversation(conversationId))
        }
    }

    fun cancelCallNotification(context: Context, roomId: String) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationIdForCall(roomId))
        }
    }

    fun notificationIdForConversation(conversationId: String): Int =
        10_000 + (conversationId.hashCode() and 0x7FFF)

    fun notificationIdForCall(roomId: String): Int =
        50_000 + (roomId.hashCode() and 0x7FFF)

    private fun safeNotify(
        context: Context,
        id: Int,
        notification: android.app.Notification
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
