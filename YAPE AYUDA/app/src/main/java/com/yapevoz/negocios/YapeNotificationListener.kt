package com.yapevoz.negocios

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.Executors

class YapeNotificationListener : NotificationListenerService() {

    private val client = OkHttpClient()
    private val executor = Executors.newSingleThreadExecutor()
    private val yapePackages = setOf(
        "com.bcp.innovacxion.yapeapp"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (Prefs.getMode(this) != "owner") return
        if (sbn.packageName !in yapePackages) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()

        val fullMessage = listOf(title, bigText.ifBlank { text })
            .filter { it.isNotBlank() }
            .joinToString(" ")

        // Solo reenviar si realmente es un pago confirmado de Yape
        val parsed = YapeParser.parse(fullMessage) ?: return
        sendToNtfy(parsed.rawText)
    }

    private fun sendToNtfy(message: String) {
        val channel = Prefs.getChannel(this)
        executor.execute {
            try {
                val body = message.toRequestBody("text/plain; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url("https://ntfy.sh/$channel")
                    .post(body)
                    .header("Title", "Yape Confirmado")
                    .build()
                client.newCall(request).execute().use { }
            } catch (_: Exception) {
            }
        }
    }
}
