package com.yapevoz.negocios

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Formatters {
    private val dateTimeFmt = SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale.getDefault())
    private val dateOnlyFmt = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
    private val timeOnlyFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val fileStampFmt = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)

    fun formatMoney(amountCents: Long): String {
        val sign = if (amountCents < 0) "-" else ""
        val abs = kotlin.math.abs(amountCents)
        val soles = abs / 100
        val cents = abs % 100
        return String.format(Locale.US, "%sS/ %d.%02d", sign, soles, cents)
    }

    fun formatMoneyCompact(amountCents: Long): String {
        val soles = amountCents / 100.0
        return when {
            soles >= 1000.0 -> String.format(Locale.US, "%.1fk", soles / 1000.0)
            amountCents % 100L == 0L -> "${amountCents / 100L}"
            else -> String.format(Locale.US, "%.0f", soles)
        }
    }

    fun formatMoneySpoken(amountCents: Long): String {
        val soles = amountCents / 100
        val cents = amountCents % 100
        val solesText = if (soles == 1L) "1 sol" else "$soles soles"
        return if (cents > 0L) {
            val cText = if (cents == 1L) "1 céntimo" else "$cents céntimos"
            "$solesText con $cText"
        } else {
            solesText
        }
    }

    fun formatDateTime(tsMs: Long): String = dateTimeFmt.format(Date(tsMs))
    fun formatDate(tsMs: Long): String = dateOnlyFmt.format(Date(tsMs))
    fun formatTime(tsMs: Long): String = timeOnlyFmt.format(Date(tsMs))
    fun formatFileStamp(tsMs: Long): String = fileStampFmt.format(Date(tsMs))

    fun shortDayLabel(dayOfWeek: Int): String = when (dayOfWeek) {
        Calendar.MONDAY -> "L"
        Calendar.TUESDAY -> "M"
        Calendar.WEDNESDAY -> "X"
        Calendar.THURSDAY -> "J"
        Calendar.FRIDAY -> "V"
        Calendar.SATURDAY -> "S"
        else -> "D"
    }

    fun startOfTodayMs(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun startOfYesterdayMs(): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = startOfTodayMs()
        cal.add(Calendar.DAY_OF_YEAR, -1)
        return cal.timeInMillis
    }

    fun startOfDaysAgoMs(daysAgo: Int): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = startOfTodayMs()
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
        return cal.timeInMillis
    }

    fun startOfMonthMs(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format(Locale.US, "%02x", b))
        }
        return sb.toString()
    }

    fun buildSignature(channel: String, tsMs: Long, text: String, pin: String): String {
        return sha256Hex("$channel|$tsMs|$text|$pin").take(24)
    }
}
