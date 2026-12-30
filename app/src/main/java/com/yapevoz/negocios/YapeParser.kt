package com.yapevoz.negocios

import android.content.Context

data class YapePayment(
    val source: String, // "YAPE" o "PLIN"
    val senderName: String,
    val amountCents: Long,
    val securityCode: String?,
    val rawText: String
)

object YapeParser {
    // Soporta notificaciones reales de Yape y Plin (Interbank, BBVA, Scotiabank, BanBif, etc.)
    fun parse(text: String, sourceHint: String? = null): YapePayment? {
        val normalized = text.replace("\n", " ").replace(Regex("""\s+"""), " ").trim()
        val lower = normalized.lowercase()

        // Evita falsos positivos de envíos salientes
        if (lower.contains("enviaste") || lower.contains("yapeaste") || lower.contains("plineaste") || lower.contains("realizaste un pago")) {
            return null
        }

        val detectedPlin = sourceHint.equals("PLIN", ignoreCase = true) ||
            lower.contains("plin") ||
            lower.contains("plineó") ||
            lower.contains("plineo")

        val isPayment = lower.contains("te envió un pago") ||
            lower.contains("te envio un pago") ||
            lower.contains("te envió un plin") ||
            lower.contains("te envio un plin") ||
            lower.contains("te envió") && lower.contains("s/") ||
            lower.contains("te envio") && lower.contains("s/") ||
            lower.contains("te yapeó") ||
            lower.contains("te yapeo") ||
            lower.contains("te plineó") ||
            lower.contains("te plineo") ||
            lower.contains("te pagó") ||
            lower.contains("te pago") ||
            (lower.contains("recibiste") && lower.contains("s/")) ||
            (lower.contains("te enviaron") && lower.contains("s/"))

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

        val source = if (detectedPlin) "PLIN" else "YAPE"

        return YapePayment(
            source = source,
            senderName = sender,
            amountCents = amountCents,
            securityCode = code,
            rawText = normalized
        )
    }

    private fun extractSender(normalized: String): String {
        val patterns = listOf(
            Regex("""(?:confirmaci[oó]n\s+de\s+pago\s*)?(?:¡?recibiste\s+un\s+plin!?\s*)?(?:yape!\s*)?(?:plin!?\s*)?(.+?)\s+(?:te\s+envi[oó]\s+(?:un\s+pago|un\s+plin|s/)|te\s+yape[oó]|te\s+pline[oó]|te\s+pag[oó])""", RegexOption.IGNORE_CASE),
            Regex("""recibiste\s+(?:un\s+yape\s+|un\s+plin\s+|un\s+pago\s+)?de\s+(.+?)\s+(?:por\s+s/|de\s+s/|s/)""", RegexOption.IGNORE_CASE),
            Regex("""recibiste\s+s/\s*[0-9.,]+\s+de\s+(.+?)(?:\s+por\s+plin|\s+v[ií]a\s+plin|\s+en\s+tu|\.|!|$)""", RegexOption.IGNORE_CASE),
            Regex("""te\s+enviaron\s+s/\s*[0-9.,]+\s+(?:por\s+plin\s+)?de\s+(.+?)(?:\.|!|$)""", RegexOption.IGNORE_CASE)
        )

        var raw: String? = null
        for (p in patterns) {
            val found = p.find(normalized)?.groupValues?.get(1)
            if (!found.isNullOrBlank()) {
                raw = found
                break
            }
        }
        if (raw == null) return "un cliente"

        val cleaned = raw
            .replace(Regex("""^[¡!:\s-]+"""), "")
            .replace(Regex("""^(?:yape!?\s*|plin!?\s*|interbank\s*:?\s*|bbva\s*:?\s*|scotiabank\s*:?\s*|¡?recibiste\s+un\s+plin!?\s*)""", RegexOption.IGNORE_CASE), "")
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
        return "${payment.source}|$normSender|${payment.amountCents}|$code"
    }

    fun buildSpeechPhrase(
        ctx: Context,
        senderName: String,
        amountCents: Long,
        securityCode: String?,
        source: String = "YAPE"
    ): String {
        val walletWord = if (source.equals("PLIN", ignoreCase = true)) "Plin" else "Yape"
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

        if (template.contains("{app}")) {
            template = template.replace("{app}", walletWord)
        } else if (walletWord == "Plin") {
            // Si el usuario dejó una frase antigua con "Yape", adaptarla automáticamente al llegar un Plin
            template = template.replace(Regex("""\bYape\b""", RegexOption.IGNORE_CASE), "Plin")
                .replace(Regex("""\byape[oó]\b""", RegexOption.IGNORE_CASE), "plineó")
        }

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
