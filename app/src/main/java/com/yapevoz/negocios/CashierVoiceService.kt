package com.yapevoz.negocios

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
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
        const val STATUS_CHANNEL_ID = "checalo_status_channel"
        const val ALERT_CHANNEL_ID = "checalo_alerts_channel"
        const val STATUS_NOTIF_ID = 1001

        const val ACTION_PAYMENT_RECEIVED = "com.yapevoz.negocios.PAYMENT_RECEIVED"
        const val ACTION_STATUS_CHANGED = "com.yapevoz.negocios.STATUS_CHANGED"
        const val ACTION_SPEECH_STATE = "com.yapevoz.negocios.SPEECH_STATE"
        const val EXTRA_IS_SPEAKING = "extra_is_speaking"

        const val ACTION_STOP_SERVICE = "com.yapevoz.negocios.STOP_SERVICE"
        const val ACTION_REPEAT_PAYMENT = "com.yapevoz.negocios.REPEAT_PAYMENT"
        const val ACTION_TEST_ANNOUNCE = "com.yapevoz.negocios.TEST_ANNOUNCE"
        const val EXTRA_PAYMENT_ID = "extra_payment_id"

        const val STATE_OFF = "OFF"
        const val STATE_CONNECTING = "CONNECTING"
        const val STATE_ONLINE = "ONLINE"
        const val STATE_RECONNECTING = "RECONNECTING"

        @Volatile
        var isRunning = false

        @Volatile
        var connectionState = STATE_OFF

        @Volatile
        var isSpeakingNow = false
    }

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private val seenEventIds = LinkedHashSet<String>()

    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "checalo:announce")
        tts = TextToSpeech(this, this)
        createNotificationChannels()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val pe = Locale("es", "PE")
            val res = tts?.setLanguage(pe)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale("es", "ES"))
            }
            tts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    notifySpeechState(true)
                }
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == "checalo_end") {
                        notifySpeechState(false)
                        abandonFocus()
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    notifySpeechState(false)
                    abandonFocus()
                }
            })
            ttsReady = true
            pendingSpeech?.let {
                pendingSpeech = null
                speakPhrase(it)
            }
        }
    }

    private fun notifySpeechState(speaking: Boolean) {
        isSpeakingNow = speaking
        sendBroadcast(
            Intent(ACTION_SPEECH_STATE)
                .setPackage(packageName)
                .putExtra(EXTRA_IS_SPEAKING, speaking)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                Prefs.setCashierAutoStart(this, false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REPEAT_PAYMENT -> {
                val id = intent.getLongExtra(EXTRA_PAYMENT_ID, -1L)
                val db = PaymentDatabase.getInstance(this)
                val rec = if (id > 0L) db.getPaymentById(id) else db.getLastActivePayment()
                if (rec != null) {
                    val phrase = YapeParser.buildSpeechPhrase(this, rec.senderName, rec.amountCents, rec.securityCode, rec.source)
                    announce(phrase, vibrate = false)
                }
                if (!running.get()) startListeningIfNeeded()
                return START_STICKY
            }
            ACTION_TEST_ANNOUNCE -> {
                val phrase = YapeParser.buildSpeechPhrase(this, "María Pérez", 2500L, "482", "YAPE")
                announce(phrase, vibrate = true)
                if (!running.get()) startListeningIfNeeded()
                return START_STICKY
            }
        }
        startListeningIfNeeded()
        return START_STICKY
    }

    private fun startListeningIfNeeded() {
        Prefs.setCashierAutoStart(this, true)
        startForeground(STATUS_NOTIF_ID, buildStatusNotification())
        if (running.compareAndSet(false, true)) {
            isRunning = true
            updateState(STATE_CONNECTING)
            startListeningLoop()
        } else {
            refreshStatusNotification()
        }
    }

    private fun startListeningLoop() {
        workerThread = Thread {
            while (running.get()) {
                val channelName = Prefs.getChannel(this)
                try {
                    val request = Request.Builder()
                        .url("https://ntfy.sh/$channelName/json")
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            updateState(STATE_ONLINE)
                        } else {
                            updateState(STATE_RECONNECTING)
                        }
                        val body = response.body ?: return@use
                        val reader = BufferedReader(InputStreamReader(body.byteStream()))
                        var line: String? = reader.readLine()
                        while (running.get() && line != null) {
                            handleStreamLine(line)
                            line = reader.readLine()
                        }
                    }
                } catch (_: Exception) {
                    if (running.get()) updateState(STATE_RECONNECTING)
                }
                if (running.get()) {
                    updateState(STATE_RECONNECTING)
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
            val outer = JSONObject(jsonLine)
            if (outer.optString("event") != "message") return
            val eventId = outer.optString("id", "")
            if (eventId.isNotEmpty()) {
                synchronized(seenEventIds) {
                    if (!seenEventIds.add(eventId)) return
                    if (seenEventIds.size > 150) {
                        val first = seenEventIds.iterator().next()
                        seenEventIds.remove(first)
                    }
                }
            }

            val rawOuterMessage = outer.optString("message", "").trim()
            if (rawOuterMessage.isEmpty()) return

            var textToParse = rawOuterMessage
            var sourceHint: String? = null
            var isTest = false
            val requiredPin = Prefs.getSecurityPin(this)
            var parsedEnvelope = false

            if (rawOuterMessage.startsWith("{")) {
                try {
                    val inner = JSONObject(rawOuterMessage)
                    val appTag = inner.optString("app")
                    if (appTag == "checalo" || appTag == "yapevoz") {
                        parsedEnvelope = true
                        textToParse = inner.optString("text", "")
                        sourceHint = inner.optString("source", "").ifBlank { null }
                        val ts = inner.optLong("ts", 0L)
                        val sig = inner.optString("sig", "")
                        isTest = inner.optBoolean("test", false)

                        if (requiredPin.isNotEmpty()) {
                            val expected = Formatters.buildSignature(Prefs.getChannel(this), ts, textToParse, requiredPin)
                            if (sig.isEmpty() || sig != expected) return
                        }
                    }
                } catch (_: Exception) {
                }
            }

            if (!parsedEnvelope && requiredPin.isNotEmpty()) {
                return
            }

            val parsed = YapeParser.parse(textToParse, sourceHint) ?: return
            val dedupKey = YapeParser.buildDedupKey(parsed)
            val db = PaymentDatabase.getInstance(this)
            if (!isTest && db.isDuplicatePayment(dedupKey, 30_000L)) return

            val now = System.currentTimeMillis()
            val rowId = db.insertPayment(
                dedupKey = dedupKey,
                source = parsed.source,
                senderName = parsed.senderName,
                amountCents = parsed.amountCents,
                securityCode = parsed.securityCode,
                rawText = parsed.rawText,
                timestampMs = now,
                isTest = isTest
            )

            val phrase = YapeParser.buildSpeechPhrase(this, parsed.senderName, parsed.amountCents, parsed.securityCode, parsed.source)
            showPaymentAlertNotification(rowId, parsed.source, parsed.senderName, parsed.amountCents, parsed.securityCode, now)
            refreshStatusNotification()
            announce(phrase, vibrate = true)

            val uiIntent = Intent(ACTION_PAYMENT_RECEIVED)
                .setPackage(packageName)
                .putExtra(EXTRA_PAYMENT_ID, rowId)
            sendBroadcast(uiIntent)
        } catch (_: Exception) {
        }
    }

    private fun announce(text: String, vibrate: Boolean) {
        acquireShortWakeLock()
        notifySpeechState(true)
        if (vibrate) {
            try {
                val vib = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 220, 100, 260), -1))
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(450)
                }
            } catch (_: Exception) {
            }
        }

        mainHandler.post {
            requestFocus()
            if (Prefs.isPlayChime(this)) {
                playChimeThenSpeak(text)
            } else {
                speakPhrase(text)
            }
        }
    }

    private fun playChimeThenSpeak(text: String) {
        var spoke = false
        val triggerSpeak = {
            if (!spoke) {
                spoke = true
                speakPhrase(text)
            }
        }
        try {
            mediaPlayer?.release()
            val mp = MediaPlayer.create(this, R.raw.caja_registradora)
            if (mp == null) {
                triggerSpeak()
                return
            }
            mediaPlayer = mp
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setOnCompletionListener {
                it.release()
                if (mediaPlayer == it) mediaPlayer = null
                triggerSpeak()
            }
            mp.setOnErrorListener { player, _, _ ->
                player.release()
                if (mediaPlayer == player) mediaPlayer = null
                triggerSpeak()
                true
            }
            mp.start()
            mainHandler.postDelayed({ triggerSpeak() }, 1400L)
        } catch (_: Exception) {
            triggerSpeak()
        }
    }

    private fun speakPhrase(text: String) {
        if (!ttsReady) {
            pendingSpeech = text
            return
        }
        tts?.setSpeechRate(Prefs.getSpeechRate(this))
        val repeat = Prefs.isRepeatTwice(this)
        if (repeat) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "checalo_1")
            tts?.playSilentUtterance(750, TextToSpeech.QUEUE_ADD, "checalo_pause")
            tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "checalo_end")
        } else {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "checalo_end")
        }
    }

    private fun acquireShortWakeLock() {
        try {
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(15_000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun requestFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                focusRequest = req
                audioManager?.requestAudioFocus(req)
            }
        } catch (_: Exception) {
        }
    }

    private fun abandonFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
            }
        } catch (_: Exception) {
        }
    }

    private fun updateState(newState: String) {
        connectionState = newState
        refreshStatusNotification()
        sendBroadcast(Intent(ACTION_STATUS_CHANGED).setPackage(packageName))
    }

    private fun refreshStatusNotification() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(STATUS_NOTIF_ID, buildStatusNotification())
        } catch (_: Exception) {
        }
    }

    private fun buildStatusNotification(): Notification {
        val summary = PaymentDatabase.getInstance(this).getSummarySince(Formatters.startOfTodayMs())
        val stateLabel = when (connectionState) {
            STATE_ONLINE -> "En línea"
            STATE_RECONNECTING -> "Reconectando..."
            else -> "Conectando..."
        }
        val content = "$stateLabel · Hoy: ${summary.count} pagos (${Formatters.formatMoney(summary.totalCents)})"

        val openIntent = Intent(this, MainActivity::class.java)
        val openPi = PendingIntent.getActivity(
            this, 10, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, CashierVoiceService::class.java).apply { action = ACTION_STOP_SERVICE }
        val stopPi = PendingIntent.getService(
            this, 11, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, STATUS_CHANNEL_ID)
            .setContentTitle("Chécalo Activo")
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_stat_checalo)
            .setColor(ContextCompat.getColor(this, R.color.checalo_cyan))
            .setContentIntent(openPi)
            .addAction(0, "Detener", stopPi)
            .setOngoing(true)
            .build()
    }

    private fun showPaymentAlertNotification(
        rowId: Long,
        source: String,
        senderName: String,
        amountCents: Long,
        code: String?,
        timestampMs: Long
    ) {
        try {
            val walletLabel = if (source == "PLIN") "Plin" else "Yape"
            val money = Formatters.formatMoney(amountCents)
            val dateTime = Formatters.formatDateTime(timestampMs)
            val codePart = if (!code.isNullOrBlank()) " · Cód. $code" else ""
            val body = "$walletLabel de $senderName$codePart\n$dateTime"

            val viewIntent = Intent(this, MainActivity::class.java).apply {
                putExtra("open_tab", "history")
            }
            val viewPi = PendingIntent.getActivity(
                this, (rowId % 10000).toInt() + 100, viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val repeatIntent = Intent(this, CashierVoiceService::class.java).apply {
                action = ACTION_REPEAT_PAYMENT
                putExtra(EXTRA_PAYMENT_ID, rowId)
            }
            val repeatPi = PendingIntent.getService(
                this, (rowId % 10000).toInt() + 200, repeatIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_checalo)
                .setColor(ContextCompat.getColor(this, R.color.checalo_cyan))
                .setContentTitle("Chécalo · $walletLabel confirmado · $money")
                .setContentText("$senderName$codePart · ${Formatters.formatTime(timestampMs)}")
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(viewPi)
                .addAction(0, "Repetir voz", repeatPi)
                .addAction(0, "Ver historial", viewPi)
                .build()

            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(3000 + (rowId % 500).toInt(), notif)
        } catch (_: SecurityException) {
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val statusCh = NotificationChannel(
                STATUS_CHANNEL_ID,
                "Chécalo · Estado en segundo plano",
                NotificationManager.IMPORTANCE_LOW
            )
            val alertCh = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Chécalo · Alertas de pagos confirmados",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setSound(null, null)
                enableVibration(true)
            }
            nm.createNotificationChannel(statusCh)
            nm.createNotificationChannel(alertCh)
        }
    }

    override fun onDestroy() {
        running.set(false)
        isRunning = false
        connectionState = STATE_OFF
        notifySpeechState(false)
        workerThread?.interrupt()
        mainHandler.removeCallbacksAndMessages(null)
        mediaPlayer?.release()
        mediaPlayer = null
        tts?.stop()
        tts?.shutdown()
        abandonFocus()
        if (wakeLock?.isHeld == true) wakeLock?.release()
        sendBroadcast(Intent(ACTION_STATUS_CHANGED).setPackage(packageName))
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
