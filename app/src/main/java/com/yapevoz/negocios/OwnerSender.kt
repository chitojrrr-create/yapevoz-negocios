package com.yapevoz.negocios

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object OwnerSender {
    const val ACTION_OWNER_LOG_UPDATED = "com.yapevoz.negocios.OWNER_LOG_UPDATED"
    private const val CH_OWNER_ID = "checalo_owner_status"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val executor = Executors.newSingleThreadExecutor()
    private val flushing = AtomicBoolean(false)

    fun enqueueAndSend(
        ctx: Context,
        rawMessage: String,
        summary: String,
        source: String = "YAPE",
        isTest: Boolean = false
    ) {
        val appCtx = ctx.applicationContext
        val channel = Prefs.getChannel(appCtx)
        val pin = Prefs.getSecurityPin(appCtx)
        val ts = System.currentTimeMillis()
        val sig = if (pin.isNotEmpty()) Formatters.buildSignature(channel, ts, rawMessage, pin) else ""

        val payload = JSONObject().apply {
            put("app", "checalo")
            put("v", 2)
            put("source", source.uppercase())
            put("text", rawMessage)
            put("ts", ts)
            put("sig", sig)
            put("test", isTest)
        }.toString()

        PaymentDatabase.getInstance(appCtx).enqueueOwnerEvent(payload, summary)
        flushQueue(appCtx, notifySuccess = Prefs.isOwnerConfirmNotif(appCtx))
    }

    fun flushQueue(ctx: Context, notifySuccess: Boolean = Prefs.isOwnerConfirmNotif(ctx)) {
        val appCtx = ctx.applicationContext
        if (!flushing.compareAndSet(false, true)) return
        executor.execute {
            try {
                val db = PaymentDatabase.getInstance(appCtx)
                val channel = Prefs.getChannel(appCtx)
                val events = db.getPendingOwnerEvents()
                var hadFailure = false

                for (ev in events) {
                    val ok = tryPost(channel, ev.payloadJson)
                    val stamp = Formatters.formatDateTime(System.currentTimeMillis())
                    if (ok) {
                        db.removeQueuedOwnerEvent(ev.id)
                        Prefs.appendOwnerLog(appCtx, "✓ $stamp · Enviado: ${ev.summary}")
                        if (notifySuccess) {
                            showOwnerNotif(
                                appCtx,
                                (2000 + (ev.id % 500)).toInt(),
                                "Chécalo · Aviso enviado al cajero",
                                ev.summary,
                                isError = false
                            )
                        }
                    } else {
                        hadFailure = true
                        val nextAttempt = ev.attempts + 1
                        db.markQueueAttempt(ev.id, nextAttempt)
                        Prefs.appendOwnerLog(appCtx, "! $stamp · Sin red (pendiente): ${ev.summary}")
                        showOwnerNotif(
                            appCtx,
                            2999,
                            "Chécalo · Pendiente de envío",
                            "${ev.summary}. Toca Reintentar cuando vuelva tu señal.",
                            isError = true
                        )
                        break
                    }
                }
                if (!hadFailure) {
                    cancelErrorNotif(appCtx)
                }
                appCtx.sendBroadcast(Intent(ACTION_OWNER_LOG_UPDATED).setPackage(appCtx.packageName))
            } finally {
                flushing.set(false)
            }
        }
    }

    private fun tryPost(channel: String, payloadJson: String): Boolean {
        return try {
            val body = payloadJson.toRequestBody("text/plain; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("https://ntfy.sh/$channel")
                .post(body)
                .header("Title", "Checalo - Pago Confirmado")
                .build()
            client.newCall(req).execute().use { resp ->
                resp.isSuccessful
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CH_OWNER_ID) == null) {
                val ch = NotificationChannel(
                    CH_OWNER_ID,
                    "Chécalo · Confirmación de envíos (Dueño)",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun showOwnerNotif(ctx: Context, id: Int, title: String, text: String, isError: Boolean) {
        try {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val notif = NotificationCompat.Builder(ctx, CH_OWNER_ID)
                .setSmallIcon(R.drawable.ic_stat_checalo)
                .setColor(ContextCompat.getColor(ctx, R.color.checalo_cyan))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(if (isError) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()
            nm.notify(id, notif)
        } catch (_: SecurityException) {
        }
    }

    private fun cancelErrorNotif(ctx: Context) {
        try {
            ctx.getSystemService(NotificationManager::class.java).cancel(2999)
        } catch (_: Exception) {
        }
    }
}
