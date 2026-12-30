package com.yapevoz.negocios

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class QrFullscreenActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvLastAlert: TextView
    private lateinit var overlay: LinearLayout
    private lateinit var tvOverlayWallet: TextView
    private lateinit var tvOverlayAmount: TextView
    private lateinit var tvOverlaySender: TextView
    private val handler = Handler(Looper.getMainLooper())

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == CashierVoiceService.ACTION_PAYMENT_RECEIVED) {
                val id = intent.getLongExtra(CashierVoiceService.EXTRA_PAYMENT_ID, -1L)
                val rec = if (id > 0L) PaymentDatabase.getInstance(this@QrFullscreenActivity).getPaymentById(id) else null
                if (rec != null) {
                    val walletLabel = if (rec.source == "PLIN") "PLIN CONFIRMADO" else "YAPE CONFIRMADO"
                    val codeTxt = if (!rec.securityCode.isNullOrBlank()) " · Cód. ${rec.securityCode}" else ""
                    val money = Formatters.formatMoney(rec.amountCents)
                    tvLastAlert.text = "Último (${rec.source}): ${rec.senderName} · $money (${Formatters.formatTime(rec.timestampMs)})"
                    tvOverlayWallet.text = walletLabel
                    tvOverlayAmount.text = money
                    tvOverlaySender.text = "${rec.senderName}$codeTxt"
                    showBannerAnimated()
                }
            }
            updateStatusText()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val lp = window.attributes
        lp.screenBrightness = 0.92f
        window.attributes = lp

        setContentView(R.layout.activity_qr_fullscreen)

        tvStatus = findViewById(R.id.tvQrFsStatus)
        tvLastAlert = findViewById(R.id.tvQrFsLastAlert)
        overlay = findViewById(R.id.overlayQrPayment)
        tvOverlayWallet = findViewById(R.id.tvOverlayQrWallet)
        tvOverlayAmount = findViewById(R.id.tvOverlayQrAmount)
        tvOverlaySender = findViewById(R.id.tvOverlayQrSender)

        findViewById<TextView>(R.id.tvQrFsBusinessName).text = Prefs.getBusinessName(this)
        findViewById<Button>(R.id.btnCloseQrFs).setOnClickListener { finish() }
        overlay.setOnClickListener { hideBannerAnimated() }

        val iv = findViewById<ImageView>(R.id.ivQrFullscreen)
        Prefs.getQrUri(this)?.let {
            try {
                iv.setImageURI(Uri.parse(it))
            } catch (_: Exception) {
            }
        }

        PaymentDatabase.getInstance(this).getLastActivePayment()?.let {
            tvLastAlert.text = "Último (${it.source}): ${it.senderName} · ${Formatters.formatMoney(it.amountCents)} (${Formatters.formatDateTime(it.timestampMs)})"
        }
        updateStatusText()
    }

    private fun showBannerAnimated() {
        handler.removeCallbacksAndMessages(null)
        overlay.animate().cancel()
        overlay.visibility = View.VISIBLE
        overlay.translationY = -260f
        overlay.alpha = 0f
        overlay.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(300L)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .start()
        handler.postDelayed({ hideBannerAnimated() }, 4500L)
    }

    private fun hideBannerAnimated() {
        handler.removeCallbacksAndMessages(null)
        overlay.animate()
            .translationY(-260f)
            .alpha(0f)
            .setDuration(240L)
            .withEndAction { overlay.visibility = View.GONE }
            .start()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction(CashierVoiceService.ACTION_PAYMENT_RECEIVED)
            addAction(CashierVoiceService.ACTION_STATUS_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        updateStatusText()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
    }

    private fun updateStatusText() {
        tvStatus.text = when (CashierVoiceService.connectionState) {
            CashierVoiceService.STATE_ONLINE -> "En línea · Alarma de voz activa"
            CashierVoiceService.STATE_RECONNECTING -> "Reconectando..."
            CashierVoiceService.STATE_CONNECTING -> "Conectando..."
            else -> "Alarma apagada"
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
