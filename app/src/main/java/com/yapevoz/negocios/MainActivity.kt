package com.yapevoz.negocios

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.DecelerateInterpolator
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
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.card.MaterialCardView
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvHeaderSubtitle: TextView
    private lateinit var tvHeaderBadge: TextView
    private lateinit var vHeaderPulse: View
    private lateinit var vHeaderDot: View
    private lateinit var bottomNav: BottomNavigationView

    private lateinit var tabLive: ScrollView
    private lateinit var tabHistory: LinearLayout
    private lateinit var tabQr: ScrollView
    private lateinit var tabSettings: ScrollView
    private lateinit var panelOwner: ScrollView

    // Live tab
    private lateinit var tvCashierLiveStatus: TextView
    private lateinit var tvLiveChannelInfo: TextView
    private lateinit var layoutVoiceWave: LinearLayout
    private lateinit var liveVoiceWave: VoiceWaveView
    private lateinit var tvLastWalletBadge: TextView
    private lateinit var tvLastDateTime: TextView
    private lateinit var tvLastSender: TextView
    private lateinit var tvLastAmount: TextView
    private lateinit var tvLastCode: TextView
    private lateinit var tvShiftTotal: TextView
    private lateinit var tvShiftCount: TextView
    private lateinit var tvShiftBreakdown: TextView
    private lateinit var tvTodayTotalInfo: TextView

    // History tab
    private lateinit var chipFilterAll: TextView
    private lateinit var chipFilterToday: TextView
    private lateinit var chipFilterYesterday: TextView
    private lateinit var chipFilterMonth: TextView
    private lateinit var chipWalletAll: TextView
    private lateinit var chipWalletYape: TextView
    private lateinit var chipWalletPlin: TextView
    private lateinit var btnToggleChart: TextView
    private lateinit var cardWeeklyChart: MaterialCardView
    private lateinit var weeklyChartView: WeeklyChartView
    private lateinit var tvChartStats: TextView
    private lateinit var etSearchHistory: EditText
    private lateinit var tvHistorySummaryTotal: TextView
    private lateinit var tvHistorySummaryCount: TextView
    private lateinit var tvHistoryEmpty: TextView
    private lateinit var rvHistory: RecyclerView
    private lateinit var historyAdapter: PaymentAdapter
    private var currentFilter: DateFilter = DateFilter.ALL
    private var currentWalletFilter: WalletFilter = WalletFilter.ALL
    private var pendingHighlightId: Long = -1L

    // QR tab
    private lateinit var etBusinessName: EditText
    private lateinit var ivQrPreview: ImageView
    private lateinit var tvQrPlaceholder: TextView

    // Settings tab
    private lateinit var rgThemeMode: RadioGroup
    private lateinit var rbThemeSystem: RadioButton
    private lateinit var rbThemeLight: RadioButton
    private lateinit var rbThemeDark: RadioButton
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
    private lateinit var ivSettingsBrandLogo: ImageView
    private var ignoreThemeChange = false

    // Owner panel
    private lateinit var tvOwnerPermStatus: TextView
    private lateinit var cbOwnerDetectPlin: CheckBox
    private lateinit var cbOwnerConfirmNotif: CheckBox
    private lateinit var tvOwnerPendingStatus: TextView
    private lateinit var etOwnerChannel: EditText
    private lateinit var etOwnerPin: EditText
    private lateinit var tvOwnerLog: TextView

    // Overlay
    private lateinit var overlayPayment: LinearLayout
    private lateinit var animatedCheckView: ChecaloAnimatedCheckView
    private lateinit var tvOverlayTitle: TextView
    private lateinit var tvOverlayAmount: TextView
    private lateinit var tvOverlaySender: TextView
    private lateinit var tvOverlayMeta: TextView
    private lateinit var overlayVoiceWave: VoiceWaveView

    private val uiHandler = Handler(Looper.getMainLooper())
    private var pulseAnimator: AnimatorSet? = null
    private var dotBlinkAnimator: ObjectAnimator? = null
    private var shiftCounterAnimator: ValueAnimator? = null
    private var lastDisplayedShiftCents: Long = -1L
    private var currentVisibleTabId: Int = R.id.nav_live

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
                    pendingHighlightId = rowId
                    refreshCashierUi(animateNewPayment = true)
                    refreshHistoryList(animateChart = false)
                    uiHandler.postDelayed({
                        pendingHighlightId = -1L
                        historyAdapter.clearHighlight()
                    }, 2400L)
                    if (Prefs.getMode(this@MainActivity) == "cashier" && rowId > 0L) {
                        PaymentDatabase.getInstance(this@MainActivity).getPaymentById(rowId)?.let {
                            showPaymentOverlay(it)
                        }
                    }
                }
                CashierVoiceService.ACTION_STATUS_CHANGED -> refreshStatusIndicators()
                CashierVoiceService.ACTION_SPEECH_STATE -> {
                    val speaking = intent.getBooleanExtra(CashierVoiceService.EXTRA_IS_SPEAKING, false)
                    updateSpeakingWaves(speaking)
                }
                OwnerSender.ACTION_OWNER_LOG_UPDATED -> refreshOwnerUi()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Prefs.applySavedTheme(this)
        setTheme(R.style.Theme_Checalo)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        requestNotificationPermissionIfNeeded()
        bindViews()
        setupListeners()
        handleDeepLink(intent)

        loadFieldsFromPrefs()
        applyDarkLightLogo()
        applyChartVisibility(animate = false)
        applyModeUi()
        refreshCashierUi(animateNewPayment = false)
        refreshHistoryList(animateChart = true)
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
                refreshCashierUi(animateNewPayment = false)
                Toast.makeText(this, "Vinculado al canal: ${Prefs.getChannel(this)}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun bindViews() {
        tvHeaderSubtitle = findViewById(R.id.tvHeaderSubtitle)
        tvHeaderBadge = findViewById(R.id.tvHeaderBadge)
        vHeaderPulse = findViewById(R.id.vHeaderPulse)
        vHeaderDot = findViewById(R.id.vHeaderDot)
        bottomNav = findViewById(R.id.bottomNav)

        tabLive = findViewById(R.id.tabLive)
        tabHistory = findViewById(R.id.tabHistory)
        tabQr = findViewById(R.id.tabQr)
        tabSettings = findViewById(R.id.tabSettings)
        panelOwner = findViewById(R.id.panelOwner)

        tvCashierLiveStatus = findViewById(R.id.tvCashierLiveStatus)
        tvLiveChannelInfo = findViewById(R.id.tvLiveChannelInfo)
        layoutVoiceWave = findViewById(R.id.layoutVoiceWave)
        liveVoiceWave = findViewById(R.id.liveVoiceWave)
        tvLastWalletBadge = findViewById(R.id.tvLastWalletBadge)
        tvLastDateTime = findViewById(R.id.tvLastDateTime)
        tvLastSender = findViewById(R.id.tvLastSender)
        tvLastAmount = findViewById(R.id.tvLastAmount)
        tvLastCode = findViewById(R.id.tvLastCode)
        tvShiftTotal = findViewById(R.id.tvShiftTotal)
        tvShiftCount = findViewById(R.id.tvShiftCount)
        tvShiftBreakdown = findViewById(R.id.tvShiftBreakdown)
        tvTodayTotalInfo = findViewById(R.id.tvTodayTotalInfo)

        chipFilterAll = findViewById(R.id.chipFilterAll)
        chipFilterToday = findViewById(R.id.chipFilterToday)
        chipFilterYesterday = findViewById(R.id.chipFilterYesterday)
        chipFilterMonth = findViewById(R.id.chipFilterMonth)
        chipWalletAll = findViewById(R.id.chipWalletAll)
        chipWalletYape = findViewById(R.id.chipWalletYape)
        chipWalletPlin = findViewById(R.id.chipWalletPlin)
        btnToggleChart = findViewById(R.id.btnToggleChart)
        cardWeeklyChart = findViewById(R.id.cardWeeklyChart)
        weeklyChartView = findViewById(R.id.weeklyChartView)
        tvChartStats = findViewById(R.id.tvChartStats)
        etSearchHistory = findViewById(R.id.etSearchHistory)
        tvHistorySummaryTotal = findViewById(R.id.tvHistorySummaryTotal)
        tvHistorySummaryCount = findViewById(R.id.tvHistorySummaryCount)
        tvHistoryEmpty = findViewById(R.id.tvHistoryEmpty)
        rvHistory = findViewById(R.id.rvHistory)

        historyAdapter = PaymentAdapter(
            onClick = { rec -> showPaymentActionDialog(rec) },
            onToggleDelivered = { rec ->
                PaymentDatabase.getInstance(this).setDelivered(rec.id, !rec.delivered)
                refreshHistoryList(animateChart = false)
            }
        )
        rvHistory.layoutManager = LinearLayoutManager(this)
        rvHistory.adapter = historyAdapter

        etBusinessName = findViewById(R.id.etBusinessName)
        ivQrPreview = findViewById(R.id.ivQrPreview)
        tvQrPlaceholder = findViewById(R.id.tvQrPlaceholder)

        rgThemeMode = findViewById(R.id.rgThemeMode)
        rbThemeSystem = findViewById(R.id.rbThemeSystem)
        rbThemeLight = findViewById(R.id.rbThemeLight)
        rbThemeDark = findViewById(R.id.rbThemeDark)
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
        ivSettingsBrandLogo = findViewById(R.id.ivSettingsBrandLogo)

        tvOwnerPermStatus = findViewById(R.id.tvOwnerPermStatus)
        cbOwnerDetectPlin = findViewById(R.id.cbOwnerDetectPlin)
        cbOwnerConfirmNotif = findViewById(R.id.cbOwnerConfirmNotif)
        tvOwnerPendingStatus = findViewById(R.id.tvOwnerPendingStatus)
        etOwnerChannel = findViewById(R.id.etOwnerChannel)
        etOwnerPin = findViewById(R.id.etOwnerPin)
        tvOwnerLog = findViewById(R.id.tvOwnerLog)

        overlayPayment = findViewById(R.id.overlayPayment)
        animatedCheckView = findViewById(R.id.animatedCheckView)
        tvOverlayTitle = findViewById(R.id.tvOverlayTitle)
        tvOverlayAmount = findViewById(R.id.tvOverlayAmount)
        tvOverlaySender = findViewById(R.id.tvOverlaySender)
        tvOverlayMeta = findViewById(R.id.tvOverlayMeta)
        overlayVoiceWave = findViewById(R.id.overlayVoiceWave)
    }

    private fun setupListeners() {
        bottomNav.setOnItemSelectedListener { item ->
            if (Prefs.getMode(this) == "cashier") {
                bottomNav.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                showCashierTab(item.itemId, animate = true)
            }
            true
        }

        findViewById<Button>(R.id.btnStartCashier).setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val svcIntent = Intent(this, CashierVoiceService::class.java)
            ContextCompat.startForegroundService(this, svcIntent)
            Toast.makeText(this, "Alarma de voz activada", Toast.LENGTH_SHORT).show()
            refreshStatusIndicators()
        }

        findViewById<Button>(R.id.btnStopCashier).setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            Prefs.setCashierAutoStart(this, false)
            stopService(Intent(this, CashierVoiceService::class.java))
            refreshStatusIndicators()
        }

        findViewById<Button>(R.id.btnTestVoiceLive).setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val svc = Intent(this, CashierVoiceService::class.java).apply {
                action = CashierVoiceService.ACTION_TEST_ANNOUNCE
            }
            ContextCompat.startForegroundService(this, svc)
        }

        findViewById<Button>(R.id.btnRepeatLast).setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val last = PaymentDatabase.getInstance(this).getLastActivePayment()
            if (last == null) {
                Toast.makeText(this, "Aún no hay ningún pago para repetir", Toast.LENGTH_SHORT).show()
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
                .setMessage("Se reiniciará solo el contador del turno actual a S/ 0.00. Todos los pagos seguirán guardados con su fecha y monto en la pestaña Historial.")
                .setPositiveButton("Reiniciar turno") { _, _ ->
                    Prefs.resetShiftNow(this)
                    lastDisplayedShiftCents = 0L
                    refreshCashierUi(animateNewPayment = false)
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        // Date filters
        chipFilterAll.setOnClickListener { setDateFilter(DateFilter.ALL) }
        chipFilterToday.setOnClickListener { setDateFilter(DateFilter.TODAY) }
        chipFilterYesterday.setOnClickListener { setDateFilter(DateFilter.YESTERDAY) }
        chipFilterMonth.setOnClickListener { setDateFilter(DateFilter.THIS_MONTH) }

        // Wallet filters
        chipWalletAll.setOnClickListener { setWalletFilter(WalletFilter.ALL) }
        chipWalletYape.setOnClickListener { setWalletFilter(WalletFilter.YAPE) }
        chipWalletPlin.setOnClickListener { setWalletFilter(WalletFilter.PLIN) }

        btnToggleChart.setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            Prefs.setChartExpanded(this, !Prefs.isChartExpanded(this))
            applyChartVisibility(animate = true)
        }

        etSearchHistory.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshHistoryList(animateChart = false)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        findViewById<Button>(R.id.btnShareHistory).setOnClickListener { shareHistoryWhatsApp() }
        findViewById<Button>(R.id.btnExportCsv).setOnClickListener { shareHistoryCsvFile() }

        // QR tab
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

        // Settings tab
        findViewById<Button>(R.id.btnSwitchOwner).setOnClickListener {
            Prefs.setMode(this, "owner")
            applyModeUi()
            refreshOwnerUi()
        }
        findViewById<Button>(R.id.btnSwitchCashier).setOnClickListener {
            Prefs.setMode(this, "cashier")
            applyModeUi()
            refreshCashierUi(animateNewPayment = false)
        }

        rgThemeMode.setOnCheckedChangeListener { _, checkedId ->
            if (ignoreThemeChange) return@setOnCheckedChangeListener
            val mode = when (checkedId) {
                R.id.rbThemeLight -> "light"
                R.id.rbThemeDark -> "dark"
                else -> "system"
            }
            if (mode != Prefs.getThemeMode(this)) {
                Prefs.setThemeMode(this, mode)
                Prefs.applySavedTheme(this)
            }
        }

        findViewById<Button>(R.id.btnSaveChannel).setOnClickListener {
            Prefs.setChannel(this, etChannel.text.toString())
            Prefs.setSecurityPin(this, etSecurityPin.text.toString())
            loadFieldsFromPrefs()
            refreshCashierUi(animateNewPayment = false)
            Toast.makeText(this, "Conexión guardada: ${Prefs.getChannel(this)}", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnSharePairLink).setOnClickListener { sharePairingInfo() }

        findViewById<Button>(R.id.btnPreset1).setOnClickListener {
            etSpeechTemplate.setText("Se confirmó el {app} de {nombre} por {monto}")
        }
        findViewById<Button>(R.id.btnPreset2).setOnClickListener {
            etSpeechTemplate.setText("{app} recibido: {monto} de {nombre}")
        }
        findViewById<Button>(R.id.btnPreset3).setOnClickListener {
            etSpeechTemplate.setText("Chécalo: se confirmó el {app} de {nombre} por {monto}")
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
                .setMessage("Esta acción eliminará permanentemente todos los registros de Yape y Plin guardados en este celular. ¿Deseas continuar?")
                .setPositiveButton("Sí, borrar todo") { _, _ ->
                    PaymentDatabase.getInstance(this).clearAllPayments()
                    lastDisplayedShiftCents = 0L
                    refreshCashierUi(animateNewPayment = false)
                    refreshHistoryList(animateChart = true)
                    Toast.makeText(this, "Historial eliminado", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        // Owner panel
        findViewById<Button>(R.id.btnOpenNotifSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        cbOwnerDetectPlin.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setDetectPlin(this, isChecked)
        }
        cbOwnerConfirmNotif.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setOwnerConfirmNotif(this, isChecked)
        }
        findViewById<Button>(R.id.btnSimulateYape).setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val sample = "Yape! María Pérez te envió un pago por S/ 25.00. El cód. de seguridad es: 482"
            OwnerSender.enqueueAndSend(this, sample, "PRUEBA YAPE · María Pérez · S/ 25.00 (Cód. 482)", source = "YAPE", isTest = true)
            Toast.makeText(this, "Enviando Yape de prueba...", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnSimulatePlin).setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val sample = "¡Recibiste un Plin! Carlos Mendoza te envió un Plin de S/ 18.50"
            OwnerSender.enqueueAndSend(this, sample, "PRUEBA PLIN · Carlos Mendoza · S/ 18.50", source = "PLIN", isTest = true)
            Toast.makeText(this, "Enviando Plin de prueba...", Toast.LENGTH_SHORT).show()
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
            refreshCashierUi(animateNewPayment = false)
            refreshHistoryList(animateChart = true)
        }

        overlayPayment.setOnClickListener {
            overlayPayment.visibility = View.GONE
            overlayVoiceWave.stopWave()
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction(CashierVoiceService.ACTION_PAYMENT_RECEIVED)
            addAction(CashierVoiceService.ACTION_STATUS_CHANGED)
            addAction(CashierVoiceService.ACTION_SPEECH_STATE)
            addAction(OwnerSender.ACTION_OWNER_LOG_UPDATED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        refreshCashierUi(animateNewPayment = false)
        refreshHistoryList(animateChart = false)
        refreshOwnerUi()
        updateSpeakingWaves(CashierVoiceService.isSpeakingNow)
        if (Prefs.getMode(this) == "owner" && PaymentDatabase.getInstance(this).getPendingOwnerCount() > 0) {
            OwnerSender.flushQueue(this, notifySuccess = false)
        }
    }

    override fun onPause() {
        super.onPause()
        stopHeaderAnimations()
        liveVoiceWave.stopWave()
        overlayVoiceWave.stopWave()
        try {
            unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
    }

    private fun applyDarkLightLogo() {
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        ivSettingsBrandLogo.setImageResource(
            if (isNight) R.drawable.logo_checalo_full_dark else R.drawable.logo_checalo_full_light
        )
    }

    private fun applyChartVisibility(animate: Boolean) {
        val expanded = Prefs.isChartExpanded(this)
        cardWeeklyChart.visibility = if (expanded) View.VISIBLE else View.GONE
        btnToggleChart.text = if (expanded) "Gráfico 7d ▴" else "Gráfico 7d ▾"
        if (expanded) refreshWeeklyChart(animate)
    }

    private fun refreshWeeklyChart(animate: Boolean) {
        val db = PaymentDatabase.getInstance(this)
        val buckets = db.getLast7DaysBuckets()
        weeklyChartView.setData(buckets, animate = animate)

        val today = db.getSummarySince(Formatters.startOfTodayMs())
        val avgCents = if (today.count > 0) today.totalCents / today.count else 0L
        val peakHour = db.getPeakHourToday()
        val peakTxt = if (peakHour != null) String.format(Locale.US, "%02d:00", peakHour) else "--h"
        tvChartStats.text = "Prom. hoy: ${Formatters.formatMoney(avgCents)} · Pico: $peakTxt"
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
        cbOwnerDetectPlin.isChecked = Prefs.isDetectPlin(this)
        cbOwnerConfirmNotif.isChecked = Prefs.isOwnerConfirmNotif(this)
        etSpeechTemplate.setText(Prefs.getSpeechTemplate(this))
        when {
            Prefs.getSpeechRate(this) < 0.92f -> rbRateSlow.isChecked = true
            Prefs.getSpeechRate(this) > 1.08f -> rbRateFast.isChecked = true
            else -> rbRateNormal.isChecked = true
        }
        ignoreThemeChange = true
        when (Prefs.getThemeMode(this)) {
            "light" -> rbThemeLight.isChecked = true
            "dark" -> rbThemeDark.isChecked = true
            else -> rbThemeSystem.isChecked = true
        }
        ignoreThemeChange = false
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
            tvHeaderSubtitle.text = "Modo Dueño · Detector Yape & Plin"
        } else {
            panelOwner.visibility = View.GONE
            bottomNav.visibility = View.VISIBLE
            tvHeaderSubtitle.text = getString(R.string.brand_slogan)
            showCashierTab(bottomNav.selectedItemId, animate = false)
        }
        refreshStatusIndicators()
    }

    private fun showCashierTab(itemId: Int, animate: Boolean) {
        currentVisibleTabId = itemId
        val targetView: View = when (itemId) {
            R.id.nav_history -> tabHistory
            R.id.nav_qr -> tabQr
            R.id.nav_settings -> tabSettings
            else -> tabLive
        }
        tabLive.visibility = if (targetView == tabLive) View.VISIBLE else View.GONE
        tabHistory.visibility = if (targetView == tabHistory) View.VISIBLE else View.GONE
        tabQr.visibility = if (targetView == tabQr) View.VISIBLE else View.GONE
        tabSettings.visibility = if (targetView == tabSettings) View.VISIBLE else View.GONE

        if (animate) {
            targetView.alpha = 0f
            targetView.animate().alpha(1f).setDuration(180L).start()
        } else {
            targetView.alpha = 1f
        }

        if (itemId == R.id.nav_history) {
            refreshHistoryList(animateChart = true)
        }
    }

    private fun startRadarPulse() {
        stopHeaderAnimations()
        vHeaderPulse.visibility = View.VISIBLE
        vHeaderPulse.scaleX = 1f
        vHeaderPulse.scaleY = 1f
        vHeaderPulse.alpha = 0.75f

        val sx = ObjectAnimator.ofFloat(vHeaderPulse, "scaleX", 0.7f, 2.2f).apply { repeatCount = ValueAnimator.INFINITE }
        val sy = ObjectAnimator.ofFloat(vHeaderPulse, "scaleY", 0.7f, 2.2f).apply { repeatCount = ValueAnimator.INFINITE }
        val al = ObjectAnimator.ofFloat(vHeaderPulse, "alpha", 0.75f, 0f).apply { repeatCount = ValueAnimator.INFINITE }
        pulseAnimator = AnimatorSet().apply {
            duration = 1400L
            interpolator = DecelerateInterpolator()
            playTogether(sx, sy, al)
            start()
        }
    }

    private fun startAmberBlink() {
        stopHeaderAnimations()
        vHeaderPulse.alpha = 0f
        dotBlinkAnimator = ObjectAnimator.ofFloat(vHeaderDot, "alpha", 1f, 0.25f, 1f).apply {
            duration = 950L
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopHeaderAnimations() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        dotBlinkAnimator?.cancel()
        dotBlinkAnimator = null
        vHeaderPulse.alpha = 0f
        vHeaderDot.alpha = 1f
    }

    private fun updateSpeakingWaves(speaking: Boolean) {
        if (speaking) {
            layoutVoiceWave.visibility = View.VISIBLE
            liveVoiceWave.startWave()
            if (overlayPayment.visibility == View.VISIBLE) {
                overlayVoiceWave.visibility = View.VISIBLE
                overlayVoiceWave.startWave()
            }
        } else {
            layoutVoiceWave.visibility = View.GONE
            liveVoiceWave.stopWave()
            overlayVoiceWave.stopWave()
        }
    }

    private fun refreshStatusIndicators() {
        if (Prefs.getMode(this) == "owner") {
            val enabled = isNotifListenerEnabled()
            tvHeaderBadge.text = if (enabled) "Activo" else "Pendiente"
            vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(
                this, if (enabled) R.color.checalo_cyan else R.color.checalo_amber
            )
            if (enabled) startRadarPulse() else stopHeaderAnimations()
            return
        }
        val state = CashierVoiceService.connectionState
        when (state) {
            CashierVoiceService.STATE_ONLINE -> {
                tvHeaderBadge.text = "En línea"
                vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(this, R.color.checalo_cyan)
                startRadarPulse()
                tvCashierLiveStatus.text = "ACTIVO · Escuchando Yape y Plin en vivo (incluso con pantalla apagada)"
                tvCashierLiveStatus.setTextColor(ContextCompat.getColor(this, R.color.status_success))
            }
            CashierVoiceService.STATE_CONNECTING -> {
                tvHeaderBadge.text = "Conectando"
                vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(this, R.color.checalo_amber)
                startAmberBlink()
                tvCashierLiveStatus.text = "Conectando al canal en vivo..."
                tvCashierLiveStatus.setTextColor(ContextCompat.getColor(this, R.color.checalo_amber_dark))
            }
            CashierVoiceService.STATE_RECONNECTING -> {
                tvHeaderBadge.text = "Reconectando"
                vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(this, R.color.checalo_amber)
                startAmberBlink()
                tvCashierLiveStatus.text = "Sin red momentánea · Reintentando conexión..."
                tvCashierLiveStatus.setTextColor(ContextCompat.getColor(this, R.color.checalo_amber_dark))
            }
            else -> {
                tvHeaderBadge.text = "Apagado"
                vHeaderDot.backgroundTintList = ContextCompat.getColorStateList(this, R.color.checalo_amber)
                stopHeaderAnimations()
                tvCashierLiveStatus.text = "Alarma apagada · Toca Activar alarma para escuchar"
                tvCashierLiveStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            }
        }
    }

    private fun refreshCashierUi(animateNewPayment: Boolean) {
        val db = PaymentDatabase.getInstance(this)
        val ch = Prefs.getChannel(this)
        val pinTxt = if (Prefs.getSecurityPin(this).isNotEmpty()) " · PIN activo" else ""
        tvLiveChannelInfo.text = "Canal: $ch$pinTxt"

        val last = db.getLastActivePayment()
        if (last != null) {
            tvLastWalletBadge.text = if (last.source == "PLIN") "ÚLTIMO PLIN REAL" else "ÚLTIMO YAPE REAL"
            tvLastSender.text = last.senderName
            tvLastAmount.text = Formatters.formatMoney(last.amountCents)
            tvLastCode.text = if (!last.securityCode.isNullOrBlank()) last.securityCode else "---"
            tvLastDateTime.text = Formatters.formatDateTime(last.timestampMs)

            if (animateNewPayment) {
                tvLastAmount.scaleX = 0.86f
                tvLastAmount.scaleY = 0.86f
                tvLastAmount.animate()
                    .scaleX(1.06f)
                    .scaleY(1.06f)
                    .setDuration(180L)
                    .withEndAction {
                        tvLastAmount.animate().scaleX(1f).scaleY(1f).setDuration(160L).start()
                    }
                    .start()
            }
        } else {
            tvLastWalletBadge.text = "ÚLTIMO PAGO REAL"
            tvLastSender.text = "Esperando pagos..."
            tvLastAmount.text = "S/ 0.00"
            tvLastCode.text = "---"
            tvLastDateTime.text = "--/--/---- · --:--"
        }

        val shift = db.getSummarySince(Prefs.getShiftStartMs(this))
        val today = db.getSummarySince(Formatters.startOfTodayMs())

        if (animateNewPayment && lastDisplayedShiftCents >= 0L && lastDisplayedShiftCents != shift.totalCents) {
            animateShiftTotal(lastDisplayedShiftCents, shift.totalCents)
        } else {
            tvShiftTotal.text = Formatters.formatMoney(shift.totalCents)
        }
        lastDisplayedShiftCents = shift.totalCents

        tvShiftCount.text = if (shift.count == 1) "1 pago" else "${shift.count} pagos"
        tvShiftBreakdown.text = "Yape: ${Formatters.formatMoney(shift.yapeCents)} · Plin: ${Formatters.formatMoney(shift.plinCents)}"
        tvTodayTotalInfo.text = "Total acumulado hoy: ${Formatters.formatMoney(today.totalCents)} (${today.count} pagos)"

        refreshStatusIndicators()
    }

    private fun animateShiftTotal(fromCents: Long, toCents: Long) {
        shiftCounterAnimator?.cancel()
        shiftCounterAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 650L
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                val cur = fromCents + ((toCents - fromCents) * f).toLong()
                tvShiftTotal.text = Formatters.formatMoney(cur)
            }
            start()
        }
    }

    private fun setDateFilter(filter: DateFilter) {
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
                tv.setTextColor(ContextCompat.getColor(this, R.color.chip_selected_text))
            } else {
                tv.setBackgroundResource(R.drawable.bg_chip_unselected)
                tv.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            }
        }
        refreshHistoryList(animateChart = false)
    }

    private fun setWalletFilter(filter: WalletFilter) {
        currentWalletFilter = filter
        val chips = listOf(
            chipWalletAll to WalletFilter.ALL,
            chipWalletYape to WalletFilter.YAPE,
            chipWalletPlin to WalletFilter.PLIN
        )
        for ((tv, f) in chips) {
            if (f == filter) {
                tv.setBackgroundResource(R.drawable.bg_chip_selected)
                tv.setTextColor(ContextCompat.getColor(this, R.color.chip_selected_text))
            } else {
                tv.setBackgroundResource(R.drawable.bg_chip_unselected)
                tv.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            }
        }
        refreshHistoryList(animateChart = false)
    }

    private fun refreshHistoryList(animateChart: Boolean) {
        val list = PaymentDatabase.getInstance(this).getPayments(
            currentFilter,
            etSearchHistory.text.toString(),
            currentWalletFilter
        )
        historyAdapter.submitList(list, pendingHighlightId)

        var validCount = 0
        var validCents = 0L
        for (r in list) {
            if (!r.voided) {
                validCount++
                validCents += r.amountCents
            }
        }
        tvHistorySummaryTotal.text = "Total: ${Formatters.formatMoney(validCents)}"
        tvHistorySummaryCount.text = if (validCount == 1) "1 pago válido en este filtro" else "$validCount pagos válidos en este filtro"
        tvHistoryEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        rvHistory.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE

        if (Prefs.isChartExpanded(this)) {
            refreshWeeklyChart(animateChart)
        }
    }

    private fun showPaymentActionDialog(rec: YapeRecord) {
        val deliveredLabel = if (rec.delivered) "Quitar marca de entregado" else "Marcar como entregado"
        val toggleLabel = if (rec.voided) "Restaurar pago" else "Anular pago"
        val options = arrayOf(
            "Repetir por voz",
            deliveredLabel,
            "Agregar o editar nota",
            toggleLabel,
            "Compartir comprobante",
            "Eliminar registro"
        )
        AlertDialog.Builder(this)
            .setTitle("${rec.source} · ${rec.senderName} · ${Formatters.formatMoney(rec.amountCents)}")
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
                        db.setDelivered(rec.id, !rec.delivered)
                        refreshHistoryList(animateChart = false)
                    }
                    2 -> showNoteDialog(rec)
                    3 -> {
                        db.setVoided(rec.id, !rec.voided)
                        refreshCashierUi(animateNewPayment = false)
                        refreshHistoryList(animateChart = false)
                    }
                    4 -> {
                        val codePart = if (!rec.securityCode.isNullOrBlank()) "\nCódigo seg.: ${rec.securityCode}" else ""
                        val notePart = if (rec.note.isNotBlank()) "\nNota: ${rec.note}" else ""
                        val msg = "Chécalo · ${rec.source} confirmado (${Prefs.getBusinessName(this)})\nCliente: ${rec.senderName}\nMonto: ${Formatters.formatMoney(rec.amountCents)}\nFecha: ${Formatters.formatDateTime(rec.timestampMs)}$codePart$notePart"
                        shareText(msg, "Compartir comprobante")
                    }
                    5 -> {
                        AlertDialog.Builder(this)
                            .setTitle("Eliminar registro")
                            .setMessage("¿Eliminar este pago del historial permanentemente?")
                            .setPositiveButton("Eliminar") { _, _ ->
                                db.deletePayment(rec.id)
                                refreshCashierUi(animateNewPayment = false)
                                refreshHistoryList(animateChart = true)
                            }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                }
            }
            .show()
    }

    private fun showNoteDialog(rec: YapeRecord) {
        val input = EditText(this).apply {
            hint = "Ej: 2 menús, mesa 4, delivery..."
            setText(rec.note)
            setPadding(44, 28, 44, 28)
        }
        AlertDialog.Builder(this)
            .setTitle("Nota del pago")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                PaymentDatabase.getInstance(this).updateNote(rec.id, input.text.toString())
                refreshHistoryList(animateChart = false)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showPaymentOverlay(rec: YapeRecord) {
        val walletTitle = if (rec.source == "PLIN") "PLIN CONFIRMADO" else "YAPE CONFIRMADO"
        val codeTxt = if (!rec.securityCode.isNullOrBlank()) "Cód. ${rec.securityCode} · " else ""
        tvOverlayTitle.text = walletTitle
        tvOverlayAmount.text = Formatters.formatMoney(rec.amountCents)
        tvOverlaySender.text = rec.senderName
        tvOverlayMeta.text = "$codeTxt${Formatters.formatDateTime(rec.timestampMs)}"

        overlayPayment.alpha = 0f
        overlayPayment.visibility = View.VISIBLE
        overlayPayment.animate().alpha(1f).setDuration(220L).start()
        animatedCheckView.playAnimation()
        overlayVoiceWave.visibility = View.VISIBLE
        overlayVoiceWave.startWave()

        uiHandler.removeCallbacksAndMessages(null)
        uiHandler.postDelayed({
            overlayPayment.visibility = View.GONE
            overlayVoiceWave.stopWave()
        }, 4800L)
    }

    private fun refreshOwnerUi() {
        val enabled = isNotifListenerEnabled()
        tvOwnerPermStatus.text = if (enabled) {
            "Permiso ACTIVO · Leyendo notificaciones reales de Yape y Plin"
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
        val list = db.getPayments(DateFilter.ALL, "", WalletFilter.ALL).filter { !it.voided && it.timestampMs >= startMs }
        val total = list.sumOf { it.amountCents }
        val yapeTotal = list.filter { it.source != "PLIN" }.sumOf { it.amountCents }
        val plinTotal = list.filter { it.source == "PLIN" }.sumOf { it.amountCents }

        val sb = StringBuilder()
        sb.append("Chécalo · Cierre de caja · ${Prefs.getBusinessName(this)}\n")
        sb.append("Fecha: ${Formatters.formatDateTime(System.currentTimeMillis())}\n")
        sb.append("Total turno: ${Formatters.formatMoney(total)} (${list.size} pagos)\n")
        sb.append("Desglose: Yape ${Formatters.formatMoney(yapeTotal)} | Plin ${Formatters.formatMoney(plinTotal)}\n")
        sb.append("----------------------------\n")
        for (r in list.take(50)) {
            val code = if (!r.securityCode.isNullOrBlank()) " [${r.securityCode}]" else ""
            val deliv = if (r.delivered) " ✓" else ""
            val note = if (r.note.isNotBlank()) " (${r.note})" else ""
            sb.append("• ${Formatters.formatTime(r.timestampMs)} [${r.source}] ${r.senderName}: ${Formatters.formatMoney(r.amountCents)}$code$deliv$note\n")
        }
        shareText(sb.toString().trim(), "Compartir cierre de turno")
    }

    private fun shareHistoryWhatsApp() {
        val list = PaymentDatabase.getInstance(this).getPayments(currentFilter, etSearchHistory.text.toString(), currentWalletFilter)
        val dateLabel = when (currentFilter) {
            DateFilter.ALL -> "Todos"
            DateFilter.TODAY -> "Hoy"
            DateFilter.YESTERDAY -> "Ayer"
            DateFilter.THIS_MONTH -> "Este mes"
        }
        val walletLabel = when (currentWalletFilter) {
            WalletFilter.ALL -> "Yape + Plin"
            WalletFilter.YAPE -> "Solo Yape"
            WalletFilter.PLIN -> "Solo Plin"
        }
        val valid = list.filter { !it.voided }
        val total = valid.sumOf { it.amountCents }
        val sb = StringBuilder()
        sb.append("Chécalo · Historial · ${Prefs.getBusinessName(this)}\n")
        sb.append("Filtro: $dateLabel ($walletLabel) | Total válido: ${Formatters.formatMoney(total)} (${valid.size} pagos)\n")
        sb.append("----------------------------\n")
        for (r in list.take(80)) {
            val status = if (r.voided) " (ANULADO)" else ""
            val code = if (!r.securityCode.isNullOrBlank()) " [${r.securityCode}]" else ""
            val deliv = if (r.delivered) " ✓" else ""
            val note = if (r.note.isNotBlank()) " - ${r.note}" else ""
            sb.append("• ${Formatters.formatDateTime(r.timestampMs)} | ${r.source} | ${r.senderName} | ${Formatters.formatMoney(r.amountCents)}$code$deliv$status$note\n")
        }
        shareText(sb.toString().trim(), "Compartir historial")
    }

    private fun shareHistoryCsvFile() {
        val list = PaymentDatabase.getInstance(this).getPayments(currentFilter, etSearchHistory.text.toString(), currentWalletFilter)
        val sb = StringBuilder("\uFEFFFecha,Hora,Billetera,Remitente,Monto_Soles,Codigo_Seguridad,Entregado,Nota,Estado\n")
        for (r in list) {
            val safeName = r.senderName.replace(",", " ").replace("\"", "'")
            val safeNote = r.note.replace(",", " ").replace("\"", "'")
            val monto = String.format(Locale.US, "%.2f", r.amountCents / 100.0)
            val entregado = if (r.delivered) "SI" else "NO"
            val estado = if (r.voided) "ANULADO" else if (r.isTest) "PRUEBA" else "VALIDO"
            sb.append("${Formatters.formatDate(r.timestampMs)},${Formatters.formatTime(r.timestampMs)},${r.source},\"$safeName\",$monto,${r.securityCode.orEmpty()},$entregado,\"$safeNote\",$estado\n")
        }

        try {
            val dir = File(cacheDir, "exports")
            if (!dir.exists()) dir.mkdirs()
            val fileName = "checalo_historial_${Formatters.formatFileStamp(System.currentTimeMillis())}.csv"
            val file = File(dir, fileName)
            file.writeText(sb.toString(), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Historial Chécalo ($fileName)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Exportar archivo CSV"))
        } catch (_: Exception) {
            shareText(sb.toString().trim(), "Exportar CSV")
        }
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
        stopHeaderAnimations()
        shiftCounterAnimator?.cancel()
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
