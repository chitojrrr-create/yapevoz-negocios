package com.yapevoz.negocios

import android.content.Context
import java.util.UUID

object Prefs {
    private const val PREF_NAME = "yapevoz_prefs"
    private const val KEY_CHANNEL = "channel"
    private const val KEY_MODE = "mode"
    private const val KEY_REPEAT = "repeat_twice"
    private const val KEY_TOTAL = "daily_total"
    private const val KEY_COUNT = "daily_count"
    private const val KEY_LAST = "last_yape"
    private const val KEY_QR_URI = "qr_uri"

    fun getChannel(ctx: Context): String {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        var ch = sp.getString(KEY_CHANNEL, null)
        if (ch.isNullOrBlank()) {
            ch = "yapevoz-" + UUID.randomUUID().toString().substring(0, 8)
            sp.edit().putString(KEY_CHANNEL, ch).apply()
        }
        return ch
    }

    fun setChannel(ctx: Context, channel: String) {
        val clean = channel.trim().lowercase().replace(Regex("[^a-z0-9-_]"), "")
        if (clean.isNotEmpty()) {
            ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_CHANNEL, clean).apply()
        }
    }

    fun getMode(ctx: Context): String =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODE, "cashier") ?: "cashier"

    fun setMode(ctx: Context, mode: String) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, mode).apply()
    }

    fun isRepeatTwice(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_REPEAT, false)

    fun setRepeatTwice(ctx: Context, repeat: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_REPEAT, repeat).apply()
    }

    fun recordPayment(ctx: Context, summary: String, amount: Double) {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val total = sp.getFloat(KEY_TOTAL, 0f).toDouble() + amount
        val count = sp.getInt(KEY_COUNT, 0) + 1
        sp.edit()
            .putFloat(KEY_TOTAL, total.toFloat())
            .putInt(KEY_COUNT, count)
            .putString(KEY_LAST, summary)
            .apply()
    }

    fun getDailyTotal(ctx: Context): Double =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_TOTAL, 0f).toDouble()

    fun getDailyCount(ctx: Context): Int =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_COUNT, 0)

    fun getLastYape(ctx: Context): String =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST, "Esperando pagos...") ?: "Esperando pagos..."

    fun getQrUri(ctx: Context): String? =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QR_URI, null)

    fun setQrUri(ctx: Context, uri: String) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_QR_URI, uri).apply()
    }
}
