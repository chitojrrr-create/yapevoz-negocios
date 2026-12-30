package com.yapevoz.negocios

import android.content.Context

data class YapePayment(
    val senderName: String,
    val amountCents: Long,
    val securityCode: String?,
    val rawText: String
)

object YapeParser {
    // Soporta notificaciones reales de Yape:
    // "Yape! María Pérez te envió un pago por S/ 25.00. El cód. de seguridad es: 482"
    // "Juan Carlos te yapeó S/ 12.50"
    // "Recibiste un yape de Ana Torres por S/ 1,250.50"
    fun parse(text: String): YapePayment? {
        val normalized = text.replace("\n", " ").replace(Regex("""\s+"""), " ").trim()
        val lower = normalized.lowercase()

        val isPayment = lower.contains("te envió un pago") ||
            lower.contains("te envio un pago") ||
            lower.contains("te yapeó") ||
            lower.contains("te yapeo") ||
            lower.contains("te pagó") ||
            lower.contains("te pago") ||
            (lower.contains("recibiste") && lower.contains("s/"))

        if (!isPayment) return null

        val amountRegex = Regex("""S/\s*([0-9][0-9.,]*)""", RegexOption.IGNORE_CASE)
        val amountMatch = amountRegex.find(normalized) ?: return null
        val amountCents = parseAmountCents(amountMatch.groupValues[1]) ?: return null
        if (amountCents <= 0L) return null

        val sender = extractSender(normalized)

        val codeRegex = Regex(
            """(?:c[oó]d(?:\.|igo)?\s+de\s+seguridad\s*(?:es)?\s*:?\s*)(\d{3})""",
            RegexOption.IGNORE_CASE
        )
        val code = codeRegex.find(normalized)?.groupValues?.get(1)

        return YapePayment(
            senderName = sender,
            amountCents = amountCents,
            securityCode = code,
            rawText = normalized
        )
    }

    private fun extractSender(normalized: String): String {
        val pattern1 = Regex(
            """(?:confirmaci[oó]n\s+de\s+pago\s*)?(?:yape!\s*)?(.+?)\s+(?:te\s+envi[oó]\s+un\s+pago|te\s+yape[oó]|te\s+pag[oó])""",
            RegexOption.IGNORE_CASE
        )
        val pattern2 = Regex(
            """recibiste\s+(?:un\s+yape\s+|un\s+pago\s+)?de\s+(.+?)\s+por\s+s/""",
            RegexOption.IGNORE_CASE
        )
        val raw = pattern1.find(normalized)?.groupValues?.get(1)
            ?: pattern2.find(normalized)?.groupValues?.get(1)
            ?: return "un cliente"

        val cleaned = raw
            .replace(Regex("""^[¡!:\s-]+"""), "")
            .replace(Regex("""^(?:yape!?\s*)""", RegexOption.IGNORE_CASE), "")
            .trim()
        return cleaned.ifEmpty { "un cliente" }
    }

    private fun parseAmountCents(raw: String): Long? {
        val clean = raw.trim().trimEnd('.', ',')
        if (clean.isEmpty()) return null
        val normalized = when {
            clean.contains(',') && clean.contains('.') -> {
                if (clean.lastIndexOf(',') > clean.lastIndexOf('.')) {
                    clean.replace(".", "").replace(",", ".")
                } else {
                    clean.replace(",", "")
                }
            }
            clean.contains(',') -> {
                val parts = clean.split(',')
                if (parts.last().length <= 2) clean.replace(",", ".") else clean.replace(",", "")
            }
            else -> clean
        }
        val parts = normalized.split('.')
        return try {
            if (parts.size == 1) {
                parts[0].toLong() * 100L
            } else {
                val soles = parts[0].ifEmpty { "0" }.toLong()
                val decStr = (parts[1] + "00").substring(0, 2)
                val cents = decStr.toLong()
                soles * 100L + cents
            }
        } catch (_: Exception) {
            null
        }
    }

    fun buildDedupKey(payment: YapePayment): String {
        val normSender = payment.senderName.lowercase().trim()
        val code = payment.securityCode.orEmpty()
        return "$normSender|${payment.amountCents}|$code"
    }

    fun buildSpeechPhrase(
        ctx: Context,
        senderName: String,
        amountCents: Long,
        securityCode: String?
    ): String {
        val displayName = if (Prefs.isFirstNameOnly(ctx)) {
            senderName.trim().split(Regex("""\s+""")).firstOrNull().orEmpty().ifEmpty { senderName }
        } else {
            senderName
        }
        val spokenMoney = Formatters.formatMoneySpoken(amountCents)
        val spokenCode = if (!securityCode.isNullOrBlank()) {
            securityCode.toCharArray().joinToString(" ")
        } else ""

        var template = Prefs.getSpeechTemplate(ctx)
        val hasCodePlaceholder = template.contains("{codigo}")

        template = template
            .replace("{nombre}", displayName)
            .replace("{monto}", spokenMoney)
            .replace("{codigo}", spokenCode)
            .trim()

        if (!hasCodePlaceholder && spokenCode.isNotEmpty()) {
            template = "$template. Código $spokenCode"
        }
        return template
    }
}
