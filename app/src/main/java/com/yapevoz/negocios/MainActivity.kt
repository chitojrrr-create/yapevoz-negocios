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
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvHeaderSubtitle: TextView
    private lateinit var tvHeaderBadge: TextView
    private lateinit var vHeaderDot: View
    private lateinit var bottomNav: BottomNavigationView

    private lateinit var tabLive: ScrollView
    private lateinit var tabHistory: LinearLayout
    private lateinit var tabQr: ScrollView
    private lateinit var tabSettings: ScrollView
    private lateinit var panelOwner: ScrollView

    private lateinit var tvCashierLiveStatus: TextView
    private lateinit var tvLiveChannelInfo: TextView
    private lateinit var tvLastDateTime: TextView
    private lateinit var tvLastSender: TextView
    private lateinit var tvLastAmount: TextView
    private lateinit var tvLastCode: TextView
    private lateinit var tvShiftTotal: TextView
    private lateinit var tvShiftCount: TextView
    private lateinit var tvTodayTotalInfo: TextView

    private lateinit var chipFilterAll: TextView
    private lateinit var chipFilterToday: TextView
    private lateinit var chipFilterYesterday: TextView
    private lateinit var chipFilterMonth: TextView
    private lateinit var etSearchHistory: EditText
    private lateinit var tvHistorySummaryTotal: TextView
    private lateinit var tvHistorySummaryCount: TextView
    private lateinit var tvHistoryEmpty: TextView
    private lateinit var rvHistory: RecyclerView
    private lateinit var historyAdapter: PaymentAdapter
    private var currentFilter: DateFilter = DateFilter.ALL

    private lateinit var etBusinessName: EditText
    private lateinit var ivQrPreview: ImageView
    private lateinit var tvQrPlaceholder: TextView

    private lateinit var etChannel: EditText
    private lateinit var etSecurityPin: EditText
    private lateinit var cbPlayChime: CheckBox
    private lateinit var cbFirstNameOnly: CheckBox
    private lateinit var cbRepeatTwice: CheckBox
    private lateinit var rgSpeechRate: RadioGroup
    private lateinit var rbRateSlow: RadioButton
    private lateinit var rbRateNormal: RadioButton
    private lateinit var rbRateFast: RadioButton
    private lateinit var etSpeechTemplate: EditText

    private lateinit var tvOwnerPermStatus: TextView
    private lateinit var cbOwnerConfirmNotif: CheckBox
    private lateinit var tvOwnerPendingStatus: TextView
    private lateinit var etOwnerChannel: EditText
    private lateinit var etOwnerPin: EditText
    private lateinit var tvOwnerLog: TextView

    private lateinit var overlayPayment: LinearLayout
    private lateinit var tvOverlayAmount: TextView
    private lateinit var tvOverlaySender: TextView
    private lateinit var tvOverlayMeta: TextView
    private val uiHandler = Handler(Looper.getMainLooper())

    private val pickQrLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            Prefs.setQrUri(this, uri.toString())
            updateQrPreview()
            Toast.makeText(this, "QR guardado correctamente", Toast.LENGTH_SHORT).show()
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                CashierVoiceService.ACTION_PAYMENT_RECEIVED -> {
                    val rowId = intent.getLongExtra(CashierVoiceService.EXTRA_PAYMENT_ID, -1L)
                    refreshCashierUi()
                    refreshHistoryList()
                    if (Prefs.getMode(this@MainActivity) == "cashier" && rowId > 0L) {
                        PaymentDatabase.getInstance(this@MainActivity).getPaymentById(rowId)?.let {
                            showPaymentOverlay(it)
                        }
                    }
                }
                CashierVoiceService.ACTION_STATUS_CHANGED -> refreshStatusIndicators()
                OwnerSender.ACTION_OWNER_LOG_UPDATED -> refreshOwnerUi()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Checalo)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        requestNotificationPermissionIfNeeded()
        bindViews()
        setupListeners()
        handleDeepLink(intent)

        loadFieldsFromPrefs()
        applyModeUi()
        refreshCashierUi()
        refreshHistoryList()
        refreshOwnerUi()

        if (intent?.getStringExtra("open_tab") == "history" && Prefs.getMode(this) == "cashier") {
            bottomNav.selectedItemId = R.id.nav_history
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
        if (intent.getStringExtra("open_tab") == "history" && Prefs.getMode(this) == "cashier") {
            bottomNav.selectedItemId = R.id.nav_history
        }
    }

    private fun handleDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        val schemeOk = data.scheme == "checalo" || data.scheme == "yapevoz"
        if (schemeOk && data.host == "pair") {
            val ch = data.getQueryParameter("ch").orEmpty()
            val pin = data.getQueryParameter("pin").orEmpty()
            if (ch.isNotBlank()) {
                Prefs.setChannel(this, ch)
                Prefs.setSecurityPin(this, pin)
                loadFieldsFromPrefs()
                refreshCashierUi()
                Toast.makeText(this, "Vinculado al canal: ${Prefs.getChannel(this)}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun bindViews() {
        tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle)
        tvHeaderBadge = findViewById(R.id.tvHeaderBadge)
        vHeaderDot = findViewById(R.id.vHeaderDot)
        bottomNav = findViewById(R.id.bottomNav)

        tabLive = findViewById(R.id.tabLive)
        tabHistory = findViewById(R.id.tabHistory)
        tabQr = findViewById(R.id.tabQr)
        tabSettings = findViewById(R.id.tabSettings)
        panelOwner = findViewById(R.id.panelOwner)

        tvCashierLiveStatus = findViewById(R.id.tvCashierLiveStatus)
        tvLiveChannelInfo = findViewById(R.id.tvLiveChannelInfo)
        tvLastDateTime = findViewById(R.id.tvLastDateTime)
        tvLastSender = findViewById(R.id.tvLastSender)
        tvLastAmount = findViewById(R.id.tvLastAmount)
        tvLastCode = findViewById(R.id.tvLastCode)
        tvShiftTotal = findViewById(R.id.tvShiftTotal)
        tvShiftCount = findViewById(R.id.tvShiftCount)
        tvTodayTotalInfo = findViewById(R.id.tvTodayTotalInfo)

        chipFilterAll = findViewById(R.id.chipFilterAll)
        chipFilterToday = findViewById(R.id.chipFilterToday)
        chipFilterYesterday = findViewById(R.id.chipFilterYesterday)
        chipFilterMonth = findViewById(R.id.chipFilterMonth)
        etSearchHistory = findViewById(R.id.etSearchHistory)
        tvHistorySummaryTotal = findViewById(R.id.tvHistorySummaryTotal)
        tvHistorySummaryCount = findViewById(R.id.tvHistorySummaryCount)
        tvHistoryEmpty = findViewById(R.id.tvHistoryEmpty)
        rvHistory = findViewById(R.id.rvHistory)

        historyAdapter = PaymentAdapter { rec -> showPaymentActionDialog(rec) }
        rvHistory.layoutManager = LinearLayoutManager(this)
        rvHistory.adapter = historyAdapter

        etBusinessName = findViewById(R.id.etBusinessName)
        ivQrPreview = findViewById(R.id.ivQrPreview)
        tvQrPlaceholder = findViewById(R.id.tvQrPlaceholder)

        etChannel = findViewById(R.id.etChannel)
        etSecurityPin = findViewById(R.id.etSecurityPin)
        cbPlayChime = findViewById(R.id.cbPlayChime)
        cbFirstNameOnly = findViewById(R.id.cbFirstNameOnly)
        cbRepeatTwice = findViewById(R.id.cbRepeatTwice)
        rgSpeechRate = findViewById(R.id.rgSpeechRate)
        rbRateSlow = findViewById(R.id.rbRateSlow)
        rbRateNormal = findViewById(R.id.rbRateNormal)
        rbRateFast = findViewById(R.id.rbRateFast)
        etSpeechTemplate = findViewById(R.id.etSpeechTemplate)

        tvOwnerPermStatus = findViewById(R.id.tvOwnerPermStatus)
        cbOwnerConfirmNotif = findViewById(R.id.cbOwnerConfirmNotif)
        tvOwnerPendingStatus = findViewById(R.id.tvOwnerPendingStatus)
        etOwnerChannel = findViewById(R.id.etOwnerChannel)
        etOwnerPin = findViewById(R.id.etOwnerPin)
        tvOwnerLog = findViewById(R.id.tvOwnerLog)

        overlayPayment = findViewById(R.id.overlayPayment)
        tvOverlayAmount = findViewById(R.id.tvOverlayAmount)
        tvOverlaySender = findViewById(R.id.tvOverlaySender)
        tvOverlayMeta = findViewById(R.id.tvOverlayMeta)
    }

    private fun setupListeners() {
        bottomNav.setOnItemSelectedListener { item ->
            if (Prefs.getMode(this) == "cashier") {
                showCashierTab(item.itemId)
            }
            true
        }

        findViewById<Button>(R.id.btnStartCashier).setOnClickListener {
            val svcIntent = Intent(this, CashierVoiceService::class.java)
            ContextCompat.startForegroundService(this, svcIntent)
            Toast.makeText(this, "Alarma de voz activada", Toast.LENGTH_SHORT).show()
            refreshStatusIndicators()
        }

        findViewById<Button>(R.id.btnStopCashier).setOnClickListener {
            Prefs.setCashierAutoStart(this, false)
            stopService(Intent(this, CashierVoiceService::class.java))
            refreshStatusIndicators()
        }

        findViewById<Button>(R.id.btnTestVoiceLive).setOnClickListener {
            val svc = Intent(this, CashierVoiceService::class.java).apply {
                action = CashierVoiceService.ACTION_TEST_ANNOUNCE
            }
            ContextCompat.startForegroundService(this, svc)
        }

        findViewById<Button>(R.id.btnRepeatLast).setOnClickListener {
            val last = PaymentDatabase.getInstance(this).getLastActivePayment()
            if (last == null) {
                Toast.makeText(this, "Aún no hay ningún Yape para repetir", Toast.LENGTH_SHORT).show()
            } else {
                val svc = Intent(this, CashierVoiceService::class.java).apply {
                    action = CashierVoiceService.ACTION_REPEAT_PAYMENT
                    putExtra(CashierVoiceService.EXTRA_PAYMENT_ID, last.id)
                }
                ContextCompat.startForegroundService(this, svc)
            }
        }

        findViewById<Button>(R.id.btnShareShift).setOnClickListener { shareShiftClosing() }
        findViewById<Button>(R.id.btnResetShift).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Iniciar nuevo turno")
                .setMessage("Se reiniciará solo el contador del turno actual a S/ 0.00. Todos los Yapes seguirán guardados con su fecha y monto en la pestaña Historial.")
                .setPositiveButton("Reiniciar turno") { _, _ ->
                    Prefs.resetShiftNow(this)
                    refreshCashierUi()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        chipFilterAll.setOnClickListener { setFilter(DateFilter.ALL) }
        chipFilterToday.setOnClickListener { setFilter(DateFilter.TODAY) }
        chipFilterYesterday.setOnClickListener { setFilter(DateFilter.YESTERDAY) }
        chipFilterMonth.setOnClickListener { setFilter(DateFilter.THIS_MONTH) }

        etSearchHistory.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshHistoryList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        findViewById<Button>(R.id.btnShareHistory).setOnClickListener { shareHistoryWhatsApp() }
        findViewById<Button>(R.id.btnExportCsv).setOnClickListener { shareHistoryCsv() }

        findViewById<Button>(R.id.btnSaveBusinessName).setOnClickListener {
            Prefs.setBusinessName(this, etBusinessName.text.toString())
            Toast.makeText(this, "Nombre guardado", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnPickQr).setOnClickListener {
            pickQrLauncher.launch(arrayOf("image/*"))
        }
        findViewById<Button>(R.id.btnOpenQrFullscreen).setOnClickListener {
            if (Prefs.getQrUri(this) == null) {
                Toast.makeText(this, "Primero carga la imagen de tu QR", Toast.LENGTH_SHORT).show()
            } else {
                startActivity(Intent(this, QrFullscreenActivity::class.java))
            }
        }

        findViewById<Button>(R.id.btnSwitchOwner).setOnClickListener {
            Prefs.setMode(this, "owner")
            applyModeUi()
            refreshOwnerUi()
        }
        findViewById<Button>(R.id.btnSwitchCashier).setOnClickListener {
            Prefs.setMode(this, "cashier")
            applyModeUi()
            refreshCashierUi()
        }
        findViewById<Button>(R.id.btnSaveChannel).setOnClickListener {
            Prefs.setChannel(this, etChannel.text.toString())
            Prefs.setSecurityPin(this, etSecurityPin.text.toString())
            loadFieldsFromPrefs()
            refreshCashierUi()
            Toast.makeText(this, "Conexión guardada: ${Prefs.getChannel(this)}", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnSharePairLink).setOnClickListener { sharePairingInfo() }

        findViewById<Button>(R.id.btnPreset1).setOnClickListener {
            etSpeechTemplate.setText("Se confirmó el Yape de {nombre} por {monto}")
        }
        findViewById<Button>(R.id.btnPreset2).setOnClickListener {
            etSpeechTemplate.setText("Yape recibido: {monto} de {nombre}")
        }
        findViewById<Button>(R.id.btnPreset3).setOnClickListener {
            etSpeechTemplate.setText("Chécalo: se confirmó el Yape de {nombre} por {monto}")
        }
        findViewById<Button>(R.id.btnSaveVoiceSettings).setOnClickListener {
            Prefs.setPlayChime(this, cbPlayChime.isChecked)
            Prefs.setFirstNameOnly(this, cbFirstNameOnly.isChecked)
            Prefs.setRepeatTwice(this, cbRepeatTwice.isChecked)
            val rate = when (rgSpeechRate.checkedRadioButtonId) {
                R.id.rbRateSlow -> 0.85f
                R.id.rbRateFast -> 1.15f
                else -> 1.0f
            }
            Prefs.setSpeechRate(this, rate)
            Prefs.setSpeechTemplate(this, etSpeechTemplate.text.toString())
            Toast.makeText(this, "Voz guardada, reproduciendo prueba...", Toast.LENGTH_SHORT).show()
            val svc = Intent(this, CashierVoiceService::class.java).apply {
                action = CashierVoiceService.ACTION_TEST_ANNOUNCE
            }
            ContextCompat.startForegroundService(this, svc)
        }

        findViewById<Button>(R.id.btnBatterySettings).setOnClickListener { openAppSettings() }
        findViewById<Button>(R.id.btnClearAllHistory).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Borrar todo el historial")
                .setMessage("Esta acción eliminará permanentemente todos los registros de Yapes guardados en este celular. ¿Deseas continuar?")
                .setPositiveButton("Sí, borrar todo") { _, _ ->
                    PaymentDatabase.getInstance(this).clearAllPayments()
                    refreshCashierUi()
                    refreshHistoryList()
                    Toast.makeText(this, "Historial eliminado", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        findViewById<Button>(R.id.btnOpenNotifSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        cbOwnerConfirmNotif.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setOwnerConfirmNotif(this, isChecked)
        }
        findViewById<Button>(R.id.btnSimulateYape).setOnClickListener {
            val sample = "Yape! María Pérez te envió un pago por S/ 25.00. El cód. de seguridad es: 482"
            OwnerSender.enqueueAndSend(this, sample, "PRUEBA · María Pérez · S/ 25.00 (Cód. 482)", isTest = true)
            Toast.makeText(this, "Enviando Yape de prueba...", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnRetryOwnerQueue).setOnClickListener {
            OwnerSender.flushQueue(this)
            Toast.makeText(this, "Reintentando envíos pendientes...", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnOwnerSaveChannel).setOnClickListener {
            Prefs.setChannel(this, etOwnerChannel.text.toString())
            Prefs.setSecurityPin(this, etOwnerPin.text.toString())
            loadFieldsFromPrefs()
            Toast.makeText(this, "Código guardado: ${Prefs.getChannel(this)}", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnOwnerSharePair).setOnClickListener { sharePairingInfo() }
        findViewById<Button>(R.id.btnOwnerBattery).setOnClickListener { openAppSettings() }
        findViewById<Button>(R.id.btnOwnerToCashier).setOnClickListener {
            Prefs.setMode(this, "cashier")
            applyModeUi()
            refreshCashierUi()
            refreshHistoryList()
        }

        overlayPayment.setOnClickListener { overlayPayment.visibility = View.GONE }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction(CashierVoiceService.ACTION_PAYMENT_RECEIVED)
            addAction(CashierVoiceService.ACTION_STATUS_CHANGED)
            addAction(OwnerSender.ACTION_OWNER_LOG_UPDATED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        refreshCashierUi()
        refreshHistoryList()
        refreshOwnerUi()
        if (Prefs.getMode(this) == "owner" && PaymentDatabase.getInstance(this).getPendingOwnerCount() > 0) {
            OwnerSender.flushQueue(this, notifySuccess = false)
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
    }

    private fun loadFieldsFromPrefs() {
        val ch = Prefs.getChannel(this)
        val pin = Prefs.getSecurityPin(this)
        etChannel.setText(ch)
        etSecurityPin.setText(pin)
        etOwnerChannel.setText(ch)
        etOwnerPin.setText(pin)
        etBusinessName.setText(Prefs.getBusinessName(this))
        cbPlayChime.isChecked = Prefs.isPlayChime(this)
        cbFirstNameOnly.isChecked = Prefs.isFirstNameOnly(this)
        cbRepeatTwice.isChecked = Prefs.isRepeatTwice(this)
        cbOwnerConfirmNotif.isChecked = Prefs.isOwnerConfirmNotif(this)
        etSpeechTemplate.setText(Prefs.getSpeechTemplate(this))
        when {
            Prefs.getSpeechRate(this) < 0.92f -> rbRateSlow.isChecked = true
            Prefs.getSpeechRate(this) > 1.08f -> rbRateFast.isChecked = true
            else -> rbRateNormal.isChecked = true
        }
        updateQrPreview()
    }

    private fun applyModeUi() {
        val isOwner = Prefs.getMode(this) == "owner"
        if (isOwner) {
            tabLive.visibility = View.GONE
            tabHistory.visibility = View.GONE
            tabQr.visibility = View.GONE
            tabSettings.visibility = View.GONE
            bottomNav.visibility = View.GONE
            panelOwner.visibility = View.VISIBLE
            tvHeaderSubtitle.text = "Modo Dueño · Detector automático"
        } else {
            panelOwner.visibility = View.GONE
            bottomNav.visibility = View.VISIBLE
            tvHeaderSubtitle.text = getString(R.string.brand_slogan)
            showCashierTab(bottomNav.selectedItemId)
        }
        refreshStatusIndicators()
    }

    private fun showCashierTab(itemId: Int) {
        tabLive.visibility = if (itemId == R.id.nav_live) View.VISIBLE else View.GONE
        tabHistory.visibility = if (itemId == R.id.nav_history) View.VISIBLE else View.GONE
        tabQr.visibility = if (itemId == R.id.nav_qr) View.VISIBLE else View.GONE
        tabSettings.visibility = if (itemId == R.id.nav_settings) View.VISIBLE else View.GONE
        if (itemId == R.id.nav_history) refreshHistoryList()
    }

    private fun refreshStatusIndicators() {
        if (Prefs.getMode(this) == "owner") {
            val enabled = isNotifListenerEnabled()
            tvHeaderBadge.text = if (enabled) "Activo" else "Pendiente"
            vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(
                this, if (enabled) R.color.checalo_cyan else R.color.checalo_amber
            )
            return
        }
        val state = CashierVoiceService.connectionState
        when (state) {
            CashierVoiceService.STATE_ONLINE -> {
                tvHeaderBadge.text = "En línea"
                vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(this, R.color.checalo_cyan)
                tvCashierLiveStatus.text = "ACTIVO · Escuchando pagos en vivo (incluso con pantalla apagada)"
                tvCashierLiveStatus.setTextColor(ContextCompat.getColor(this, R.color.status_success))
            }
            CashierVoiceService.STATE_CONNECTING -> {
                tvHeaderBadge.text = "Conectando"
                vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(this, R.color.checalo_amber)
                tvCashierLiveStatus.text = "Conectando al canal en vivo..."
                tvCashierLiveStatus.setTextColor(ContextCompat.getColor(this, R.color.checalo_amber_dark))
            }
            CashierVoiceService.STATE_RECONNECTING -> {
                tvHeaderBadge.text = "Reconectando"
                vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(this, R.color.checalo_amber)
                tvCashierLiveStatus.text = "Sin red momentánea · Reintentando conexión..."
                tvCashierLiveStatus.setTextColor(ContextCompat.getColor(this, R.color.checalo_amber_dark))
            }
            else -> {
                tvHeaderBadge.text = "Apagado"
                vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(this, R.color.checalo_amber)
                tvCashierLiveStatus.text = "Alarma apagada · Toca Activar alarma para escuchar"
                tvCashierLiveStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            }
        }
    }

    private fun refreshCashierUi() {
        val db = PaymentDatabase.getInstance(this)
        val ch = Prefs.getChannel(this)
        val pinTxt = if (Prefs.getSecurityPin(this).isNotEmpty()) " · PIN activo" else ""
        tvLiveChannelInfo.text = "Canal: $ch$pinTxt"

        val last = db.getLastActivePayment()
        if (last != null) {
            tvLastSender.text = last.senderName
            tvLastAmount.text = Formatters.formatMoney(last.amountCents)
            tvLastCode.text = if (!last.securityCode.isNullOrBlank()) last.securityCode else "---"
            tvLastDateTime.text = Formatters.formatDateTime(last.timestampMs)
        } else {
            tvLastSender.text = "Esperando pagos..."
            tvLastAmount.text = "S/ 0.00"
            tvLastCode.text = "---"
            tvLastDateTime.text = "--/--/---- · --:--"
        }

        val shift = db.getSummarySince(Prefs.getShiftStartMs(this))
        val today = db.getSummarySince(Formatters.startOfTodayMs())
        tvShiftTotal.text = Formatters.formatMoney(shift.totalCents)
        tvShiftCount.text = if (shift.count == 1) "1 Yape" else "${shift.count} Yapes"
        tvTodayTotalInfo.text = "Total acumulado hoy: ${Formatters.formatMoney(today.totalCents)} (${today.count} pagos)"

        refreshStatusIndicators()
    }

    private fun setFilter(filter: DateFilter) {
        currentFilter = filter
        val chips = listOf(
            chipFilterAll to DateFilter.ALL,
            chipFilterToday to DateFilter.TODAY,
            chipFilterYesterday to DateFilter.YESTERDAY,
            chipFilterMonth to DateFilter.THIS_MONTH
        )
        for ((tv, f) in chips) {
            if (f == filter) {
                tv.setBackgroundResource(R.drawable.bg_chip_selected)
                tv.setTextColor(ContextCompat.getColor(this, R.color.white))
            } else {
                tv.setBackgroundResource(R.drawable.bg_chip_unselected)
                tv.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            }
        }
        refreshHistoryList()
    }

    private fun refreshHistoryList() {
        val list = PaymentDatabase.getInstance(this).getPayments(currentFilter, etSearchHistory.text.toString())
        historyAdapter.submitList(list)

        var validCount = 0
        var validCents = 0L
        for (r in list) {
            if (!r.voided) {
                validCount++
                validCents += r.amountCents
            }
        }
        tvHistorySummaryTotal.text = "Total: ${Formatters.formatMoney(validCents)}"
        tvHistorySummaryCount.text = if (validCount == 1) "1 Yape válido en este filtro" else "$validCount Yapes válidos en este filtro"
        tvHistoryEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        rvHistory.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun showPaymentActionDialog(rec: YapeRecord) {
        val toggleLabel = if (rec.voided) "Restaurar pago" else "Anular pago"
        val options = arrayOf("Repetir por voz", toggleLabel, "Compartir comprobante", "Eliminar registro")
        AlertDialog.Builder(this)
            .setTitle("${rec.senderName} · ${Formatters.formatMoney(rec.amountCents)}")
            .setItems(options) { _, which ->
                val db = PaymentDatabase.getInstance(this)
                when (which) {
                    0 -> {
                        val svc = Intent(this, CashierVoiceService::class.java).apply {
                            action = CashierVoiceService.ACTION_REPEAT_PAYMENT
                            putExtra(CashierVoiceService.EXTRA_PAYMENT_ID, rec.id)
                        }
                        ContextCompat.startForegroundService(this, svc)
                    }
                    1 -> {
                        db.setVoided(rec.id, !rec.voided)
                        refreshCashierUi()
                        refreshHistoryList()
                    }
                    2 -> {
                        val codePart = if (!rec.securityCode.isNullOrBlank()) "\nCódigo seg.: ${rec.securityCode}" else ""
                        val msg = "Chécalo · Pago confirmado (${Prefs.getBusinessName(this)})\nCliente: ${rec.senderName}\nMonto: ${Formatters.formatMoney(rec.amountCents)}\nFecha: ${Formatters.formatDateTime(rec.timestampMs)}$codePart"
                        shareText(msg, "Compartir comprobante")
                    }
                    3 -> {
                        AlertDialog.Builder(this)
                            .setTitle("Eliminar registro")
                            .setMessage("¿Eliminar este Yape del historial permanentemente?")
                            .setPositiveButton("Eliminar") { _, _ ->
                                db.deletePayment(rec.id)
                                refreshCashierUi()
                                refreshHistoryList()
                            }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                }
            }
            .show()
    }

    private fun showPaymentOverlay(rec: YapeRecord) {
        val codeTxt = if (!rec.securityCode.isNullOrBlank()) "Cód. ${rec.securityCode} · " else ""
        tvOverlayAmount.text = Formatters.formatMoney(rec.amountCents)
        tvOverlaySender.text = rec.senderName
        tvOverlayMeta.text = "$codeTxt${Formatters.formatDateTime(rec.timestampMs)}"
        overlayPayment.alpha = 0f
        overlayPayment.visibility = View.VISIBLE
        overlayPayment.animate().alpha(1f).setDuration(220).start()
        uiHandler.removeCallbacksAndMessages(null)
        uiHandler.postDelayed({ overlayPayment.visibility = View.GONE }, 4500L)
    }

    private fun refreshOwnerUi() {
        val enabled = isNotifListenerEnabled()
        tvOwnerPermStatus.text = if (enabled) {
            "Permiso ACTIVO · Leyendo notificaciones reales de Yape"
        } else {
            "Permiso PENDIENTE · Toca el botón de abajo y activa Chécalo"
        }
        val pending = PaymentDatabase.getInstance(this).getPendingOwnerCount()
        tvOwnerPendingStatus.text = "Pendientes sin internet: $pending"
        val log = Prefs.getOwnerLog(this)
        tvOwnerLog.text = log.ifBlank { "Todavía no hay envíos registrados." }
        refreshStatusIndicators()
    }

    private fun updateQrPreview() {
        val uriStr = Prefs.getQrUri(this)
        if (!uriStr.isNullOrBlank()) {
            try {
                ivQrPreview.setImageURI(Uri.parse(uriStr))
                ivQrPreview.visibility = View.VISIBLE
                tvQrPlaceholder.visibility = View.GONE
            } catch (_: Exception) {
                ivQrPreview.visibility = View.GONE
                tvQrPlaceholder.visibility = View.VISIBLE
            }
        } else {
            ivQrPreview.visibility = View.GONE
            tvQrPlaceholder.visibility = View.VISIBLE
        }
    }

    private fun isNotifListenerEnabled(): Boolean {
        return Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
    }

    private fun shareShiftClosing() {
        val db = PaymentDatabase.getInstance(this)
        val startMs = Prefs.getShiftStartMs(this)
        val list = db.getPayments(DateFilter.ALL, "").filter { !it.voided && it.timestampMs >= startMs }
        val total = list.sumOf { it.amountCents }
        val sb = StringBuilder()
        sb.append("Chécalo · Cierre de caja · ${Prefs.getBusinessName(this)}\n")
        sb.append("Fecha: ${Formatters.formatDateTime(System.currentTimeMillis())}\n")
        sb.append("Total turno: ${Formatters.formatMoney(total)} (${list.size} Yapes)\n")
        sb.append("----------------------------\n")
        for (r in list.take(50)) {
            val code = if (!r.securityCode.isNullOrBlank()) " [${r.securityCode}]" else ""
            sb.append("• ${Formatters.formatTime(r.timestampMs)} - ${r.senderName}: ${Formatters.formatMoney(r.amountCents)}$code\n")
        }
        shareText(sb.toString().trim(), "Compartir cierre de turno")
    }

    private fun shareHistoryWhatsApp() {
        val list = PaymentDatabase.getInstance(this).getPayments(currentFilter, etSearchHistory.text.toString())
        val label = when (currentFilter) {
            DateFilter.ALL -> "Todos los Yapes"
            DateFilter.TODAY -> "Hoy"
            DateFilter.YESTERDAY -> "Ayer"
            DateFilter.THIS_MONTH -> "Este mes"
        }
        val valid = list.filter { !it.voided }
        val total = valid.sumOf { it.amountCents }
        val sb = StringBuilder()
        sb.append("Chécalo · Historial · ${Prefs.getBusinessName(this)}\n")
        sb.append("Filtro: $label | Total válido: ${Formatters.formatMoney(total)} (${valid.size} pagos)\n")
        sb.append("----------------------------\n")
        for (r in list.take(80)) {
            val status = if (r.voided) " (ANULADO)" else ""
            val code = if (!r.securityCode.isNullOrBlank()) " [${r.securityCode}]" else ""
            sb.append("• ${Formatters.formatDateTime(r.timestampMs)} | ${r.senderName} | ${Formatters.formatMoney(r.amountCents)}$code$status\n")
        }
        shareText(sb.toString().trim(), "Compartir historial")
    }

    private fun shareHistoryCsv() {
        val list = PaymentDatabase.getInstance(this).getPayments(currentFilter, etSearchHistory.text.toString())
        val sb = StringBuilder("Fecha,Hora,Remitente,Monto_Soles,Codigo_Seguridad,Estado\n")
        for (r in list) {
            val safeName = r.senderName.replace(",", " ")
            val monto = String.format(Locale.US, "%.2f", r.amountCents / 100.0)
            val estado = if (r.voided) "ANULADO" else if (r.isTest) "PRUEBA" else "VALIDO"
            sb.append("${Formatters.formatDate(r.timestampMs)},${Formatters.formatTime(r.timestampMs)},$safeName,$monto,${r.securityCode.orEmpty()},$estado\n")
        }
        shareText(sb.toString().trim(), "Exportar CSV")
    }

    private fun sharePairingInfo() {
        val ch = Prefs.getChannel(this)
        val pin = Prefs.getSecurityPin(this)
        val encodedPin = Uri.encode(pin)
        val link = "checalo://pair?ch=$ch" + if (pin.isNotEmpty()) "&pin=$encodedPin" else ""
        val msg = "Configuración Chécalo:\nCobra tranquilo, nosotros te avisamos.\nCódigo: $ch" +
            (if (pin.isNotEmpty()) "\nPIN secreto: $pin" else "") +
            "\nEnlace rápido (ábrelo en el celular cajero con Chécalo instalado):\n$link"
        shareText(msg, "Compartir vinculación")
    }

    private fun shareText(text: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        startActivity(intent)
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
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
