package com.yapevoz.negocios

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CashierVoiceService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val CHANNEL_ID = "yapevoz_cashier_channel"
        const val ACTION_PAYMENT_RECEIVED = "com.yapevoz.negocios.PAYMENT_RECEIVED"
        var isRunning = false
    }

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null

    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        createNotificationChannel()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val pe = Locale("es", "PE")
            val res = tts?.setLanguage(pe)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale("es", "ES"))
            }
            tts?.setSpeechRate(1.0f)
            ttsReady = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channelName = Prefs.getChannel(this)
        startForeground(1001, buildForegroundNotification("Escuchando canal: $channelName"))
        if (running.compareAndSet(false, true)) {
            isRunning = true
            startListeningLoop(channelName)
        }
        return START_STICKY
    }

    private fun startListeningLoop(channelName: String) {
        workerThread = Thread {
            while (running.get()) {
                try {
                    val request = Request.Builder()
                        .url("https://ntfy.sh/$channelName/json")
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        val body = response.body ?: return@use
                        val reader = BufferedReader(InputStreamReader(body.byteStream()))
                        var line: String? = reader.readLine()
                        while (running.get() && line != null) {
                            handleStreamLine(line)
                            line = reader.readLine()
                        }
                    }
                } catch (_: Exception) {
                }
                if (running.get()) {
                    try {
                        Thread.sleep(4000)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        }.also { it.start() }
    }

    private fun handleStreamLine(jsonLine: String) {
        try {
            val obj = JSONObject(jsonLine)
            if (obj.optString("event") != "message") return
            val message = obj.optString("message", "").trim()
            if (message.isEmpty()) return

            val parsed = YapeParser.parse(message)
            val speechText = if (parsed != null) {
                val summary = "${parsed.senderName} - S/ %.2f".format(parsed.amount) +
                    if (!parsed.securityCode.isNullOrBlank()) " (Cód: ${parsed.securityCode})" else ""
                Prefs.recordPayment(this, summary, parsed.amount)
                YapeParser.buildSpeechPhrase(parsed)
            } else {
                Prefs.recordPayment(this, message, 0.0)
                "Se confirmó un Yape. $message"
            }

            announcePayment(speechText)
            sendBroadcast(Intent(ACTION_PAYMENT_RECEIVED).setPackage(packageName))
        } catch (_: Exception) {
        }
    }

    private fun announcePayment(text: String) {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
        } catch (_: Exception) {
        }

        try {
            val vib = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(400)
            }
        } catch (_: Exception) {
        }

        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yape_1")
            if (Prefs.isRepeatTwice(this)) {
                tts?.playSilentUtterance(700, TextToSpeech.QUEUE_ADD, "pause_1")
                tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "yape_2")
            }
        }
    }

    private fun buildForegroundNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("YapeVoz Negocios Activo")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alarma de Voz Yape",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        running.set(false)
        isRunning = false
        workerThread?.interrupt()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
