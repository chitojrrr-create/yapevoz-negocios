package com.yapevoz.negocios

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var etChannel: EditText
    private lateinit var cardOwner: MaterialCardView
    private lateinit var cardCashier: MaterialCardView
    private lateinit var tvOwnerPermStatus: TextView
    private lateinit var tvCashierStatus: TextView
    private lateinit var tvLastYape: TextView
    private lateinit var tvDailyTotal: TextView
    private lateinit var cbRepeatTwice: CheckBox
    private lateinit var ivQrPreview: ImageView

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val httpClient = OkHttpClient()
    private val executor = Executors.newSingleThreadExecutor()

    private val pickQrLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            Prefs.setQrUri(this, uri.toString())
            showQrImage(uri)
        }
    }

    private val paymentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshCashierStats()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tts = TextToSpeech(this, this)
        requestNotificationPermissionIfNeeded()

        etChannel = findViewById(R.id.etChannel)
        cardOwner = findViewById(R.id.cardOwner)
        cardCashier = findViewById(R.id.cardCashier)
        tvOwnerPermStatus = findViewById(R.id.tvOwnerPermStatus)
        tvCashierStatus = findViewById(R.id.tvCashierStatus)
        tvLastYape = findViewById(R.id.tvLastYape)
        tvDailyTotal = findViewById(R.id.tvDailyTotal)
        cbRepeatTwice = findViewById(R.id.cbRepeatTwice)
        ivQrPreview = findViewById(R.id.ivQrPreview)

        etChannel.setText(Prefs.getChannel(this))
        cbRepeatTwice.isChecked = Prefs.isRepeatTwice(this)

        findViewById<Button>(R.id.btnSaveChannel).setOnClickListener {
            Prefs.setChannel(this, etChannel.text.toString())
            etChannel.setText(Prefs.getChannel(this))
            Toast.makeText(this, "Código guardado: ${Prefs.getChannel(this)}", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnModeOwner).setOnClickListener {
            Prefs.setMode(this, "owner")
            updateModeVisibility()
        }

        findViewById<Button>(R.id.btnModeCashier).setOnClickListener {
            Prefs.setMode(this, "cashier")
            updateModeVisibility()
        }

        findViewById<Button>(R.id.btnOpenNotifSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        findViewById<Button>(R.id.btnSimulateYape).setOnClickListener {
            sendTestPayment()
        }

        cbRepeatTwice.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setRepeatTwice(this, isChecked)
        }

        findViewById<Button>(R.id.btnStartCashier).setOnClickListener {
            val svcIntent = Intent(this, CashierVoiceService::class.java)
            ContextCompat.startForegroundService(this, svcIntent)
            tvCashierStatus.text = "ACTIVO: Escuchando pagos en vivo (incluso con pantalla apagada)"
            Toast.makeText(this, "Alarma de voz activada", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnStopCashier).setOnClickListener {
            stopService(Intent(this, CashierVoiceService::class.java))
            tvCashierStatus.text = "Servicio detenido"
        }

        findViewById<Button>(R.id.btnTestVoice).setOnClickListener {
            if (ttsReady) {
                tts?.speak(
                    "Se confirmó el Yape de María Pérez por 25 soles. Código 4 8 2",
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "test_voice"
                )
            } else {
                Toast.makeText(this, "Inicializando voz en español...", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnPickQr).setOnClickListener {
            pickQrLauncher.launch(arrayOf("image/*"))
        }

        Prefs.getQrUri(this)?.let { showQrImage(Uri.parse(it)) }
        updateModeVisibility()
        refreshCashierStats()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(CashierVoiceService.ACTION_PAYMENT_RECEIVED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(paymentReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(paymentReceiver, filter)
        }
        updatePermissionStatus()
        refreshCashierStats()
        tvCashierStatus.text = if (CashierVoiceService.isRunning) {
            "ACTIVO: Escuchando pagos en vivo"
        } else {
            "Servicio apagado"
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(paymentReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("es", "PE"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale("es", "ES"))
            }
            ttsReady = true
        }
    }

    private fun updateModeVisibility() {
        val isOwner = Prefs.getMode(this) == "owner"
        cardOwner.visibility = if (isOwner) View.VISIBLE else View.GONE
        cardCashier.visibility = if (isOwner) View.GONE else View.VISIBLE
    }

    private fun updatePermissionStatus() {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
        tvOwnerPermStatus.text = if (enabled) {
            "Permiso ACTIVO: Leyendo notificaciones reales de Yape"
        } else {
            "Permiso PENDIENTE: Toca el botón de abajo y activa YapeVoz Negocios"
        }
    }

    private fun refreshCashierStats() {
        tvLastYape.text = Prefs.getLastYape(this)
        val total = Prefs.getDailyTotal(this)
        val count = Prefs.getDailyCount(this)
        tvDailyTotal.text = "Caja del día: S/ %.2f (%d pagos)".format(total, count)
    }

    private fun showQrImage(uri: Uri) {
        ivQrPreview.setImageURI(uri)
        ivQrPreview.visibility = View.VISIBLE
    }

    private fun sendTestPayment() {
        val channel = Prefs.getChannel(this)
        val sample = "Yape! María Pérez te envió un pago por S/ 25.00. El cód. de seguridad es: 482"
        executor.execute {
            try {
                val body = sample.toRequestBody("text/plain; charset=utf-8".toMediaType())
                val req = Request.Builder().url("https://ntfy.sh/$channel").post(body).build()
                httpClient.newCall(req).execute().use {
                    runOnUiThread {
                        Toast.makeText(this, "Yape de prueba enviado al canal $channel", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Error de red: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
