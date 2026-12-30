package com.yapevoz.negocios

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import java.util.UUID

object Prefs {
    private const val PREF_NAME = "yapevoz_prefs"
    private const val KEY_CHANNEL = "channel"
    private const val KEY_PIN = "security_pin"
    private const val KEY_MODE = "mode"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_DETECT_PLIN = "detect_plin"
    private const val KEY_CHART_EXPANDED = "chart_expanded"
    private const val KEY_REPEAT = "repeat_twice"
    private const val KEY_PLAY_CHIME = "play_chime"
    private const val KEY_FIRST_NAME_ONLY = "first_name_only"
    private const val KEY_SPEECH_RATE = "speech_rate"
    private const val KEY_SPEECH_TEMPLATE = "speech_template"
    private const val KEY_BUSINESS_NAME = "business_name"
    private const val KEY_QR_URI = "qr_uri"
    private const val KEY_CASHIER_AUTO_START = "cashier_auto_start"
    private const val KEY_OWNER_CONFIRM_NOTIF = "owner_confirm_notif"
    private const val KEY_SHIFT_START_MS = "shift_start_ms"
    private const val KEY_OWNER_LAST_LOG = "owner_last_log"
    private const val KEY_LAST_OWNER_KEY = "last_owner_key"
    private const val KEY_LAST_OWNER_TS = "last_owner_ts"

    const val DEFAULT_TEMPLATE = "Se confirmó el {app} de {nombre} por {monto}"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getChannel(ctx: Context): String {
        var ch = sp(ctx).getString(KEY_CHANNEL, null)
        if (ch.isNullOrBlank()) {
            ch = "checalo-" + UUID.randomUUID().toString().substring(0, 8)
            sp(ctx).edit().putString(KEY_CHANNEL, ch).apply()
        }
        return ch
    }

    fun setChannel(ctx: Context, channel: String) {
        val clean = channel.trim().lowercase().replace(Regex("[^a-z0-9-_]"), "")
        if (clean.isNotEmpty()) {
            sp(ctx).edit().putString(KEY_CHANNEL, clean).apply()
        }
    }

    fun getSecurityPin(ctx: Context): String = sp(ctx).getString(KEY_PIN, "") ?: ""
    fun setSecurityPin(ctx: Context, pin: String) {
        sp(ctx).edit().putString(KEY_PIN, pin.trim()).apply()
    }

    fun getMode(ctx: Context): String = sp(ctx).getString(KEY_MODE, "cashier") ?: "cashier"
    fun setMode(ctx: Context, mode: String) {
        sp(ctx).edit().putString(KEY_MODE, mode).apply()
    }

    fun getThemeMode(ctx: Context): String = sp(ctx).getString(KEY_THEME_MODE, "system") ?: "system"
    fun setThemeMode(ctx: Context, mode: String) {
        sp(ctx).edit().putString(KEY_THEME_MODE, mode).apply()
    }

    fun applySavedTheme(ctx: Context) {
        val nightMode = when (getThemeMode(ctx)) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }

    fun isDetectPlin(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_DETECT_PLIN, true)
    fun setDetectPlin(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_DETECT_PLIN, v).apply() }

    fun isChartExpanded(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_CHART_EXPANDED, true)
    fun setChartExpanded(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_CHART_EXPANDED, v).apply() }

    fun isRepeatTwice(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_REPEAT, false)
    fun setRepeatTwice(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_REPEAT, v).apply() }

    fun isPlayChime(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_PLAY_CHIME, true)
    fun setPlayChime(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_PLAY_CHIME, v).apply() }

    fun isFirstNameOnly(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_FIRST_NAME_ONLY, false)
    fun setFirstNameOnly(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_FIRST_NAME_ONLY, v).apply() }

    fun getSpeechRate(ctx: Context): Float = sp(ctx).getFloat(KEY_SPEECH_RATE, 1.0f)
    fun setSpeechRate(ctx: Context, v: Float) { sp(ctx).edit().putFloat(KEY_SPEECH_RATE, v).apply() }

    fun getSpeechTemplate(ctx: Context): String =
        sp(ctx).getString(KEY_SPEECH_TEMPLATE, DEFAULT_TEMPLATE)?.ifBlank { DEFAULT_TEMPLATE } ?: DEFAULT_TEMPLATE

    fun setSpeechTemplate(ctx: Context, template: String) {
        val t = template.trim().ifBlank { DEFAULT_TEMPLATE }
        sp(ctx).edit().putString(KEY_SPEECH_TEMPLATE, t).apply()
    }

    fun getBusinessName(ctx: Context): String = sp(ctx).getString(KEY_BUSINESS_NAME, "Mi Negocio") ?: "Mi Negocio"
    fun setBusinessName(ctx: Context, name: String) {
        sp(ctx).edit().putString(KEY_BUSINESS_NAME, name.trim().ifBlank { "Mi Negocio" }).apply()
    }

    fun getQrUri(ctx: Context): String? = sp(ctx).getString(KEY_QR_URI, null)
    fun setQrUri(ctx: Context, uri: String) { sp(ctx).edit().putString(KEY_QR_URI, uri).apply() }

    fun isCashierAutoStart(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_CASHIER_AUTO_START, false)
    fun setCashierAutoStart(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_CASHIER_AUTO_START, v).apply() }

    fun isOwnerConfirmNotif(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_OWNER_CONFIRM_NOTIF, true)
    fun setOwnerConfirmNotif(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_OWNER_CONFIRM_NOTIF, v).apply() }

    fun getShiftStartMs(ctx: Context): Long {
        val saved = sp(ctx).getLong(KEY_SHIFT_START_MS, 0L)
        return if (saved > 0L) saved else Formatters.startOfTodayMs()
    }

    fun resetShiftNow(ctx: Context) {
        sp(ctx).edit().putLong(KEY_SHIFT_START_MS, System.currentTimeMillis()).apply()
    }

    fun appendOwnerLog(ctx: Context, line: String) {
        val prev = sp(ctx).getString(KEY_OWNER_LAST_LOG, "") ?: ""
        val lines = mutableListOf(line)
        prev.split("\n").filter { it.isNotBlank() }.take(7).forEach { lines.add(it) }
        sp(ctx).edit().putString(KEY_OWNER_LAST_LOG, lines.joinToString("\n")).apply()
    }

    fun getOwnerLog(ctx: Context): String =
        sp(ctx).getString(KEY_OWNER_LAST_LOG, "") ?: ""

    fun isOwnerDuplicate(ctx: Context, key: String, windowMs: Long = 25_000L): Boolean {
        val now = System.currentTimeMillis()
        val lastKey = sp(ctx).getString(KEY_LAST_OWNER_KEY, null)
        val lastTs = sp(ctx).getLong(KEY_LAST_OWNER_TS, 0L)
        if (lastKey == key && (now - lastTs) < windowMs) {
            return true
        }
        sp(ctx).edit().putString(KEY_LAST_OWNER_KEY, key).putLong(KEY_LAST_OWNER_TS, now).apply()
        return false
    }
}
