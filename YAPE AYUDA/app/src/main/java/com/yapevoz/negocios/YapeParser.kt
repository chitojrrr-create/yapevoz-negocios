package com.yapevoz.negocios

data class YapePayment(
    val senderName: String,
    val amount: Double,
    val securityCode: String?,
    val rawText: String
)

object YapeParser {
    // Ejemplos reales de notificación de Yape:
    // "Yape! María Pérez te envió un pago por S/ 25.00. El cód. de seguridad es: 482"
    // "Juan Carlos te yapeó S/ 12.50"
    fun parse(text: String): YapePayment? {
        val normalized = text.replace("\n", " ").trim()
        val lower = normalized.lowercase()

        val isPayment = lower.contains("te envió un pago") ||
            lower.contains("te envio un pago") ||
            lower.contains("te yapeó") ||
            lower.contains("te yapeo") ||
            (lower.contains("recibiste") && lower.contains("s/"))

        if (!isPayment) return null

        val amountRegex = Regex("""S/\s*([0-9]+(?:[.,][0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
        val amountMatch = amountRegex.find(normalized) ?: return null
        val amountStr = amountMatch.groupValues[1].replace(",", ".")
        val amount = amountStr.toDoubleOrNull() ?: return null

        val nameRegex = Regex(
            """(?:Yape!\s*)?(.+?)\s+(?:te\s+envi[oó]\s+un\s+pago|te\s+yape[oó])""",
            RegexOption.IGNORE_CASE
        )
        val sender = nameRegex.find(normalized)?.groupValues?.get(1)?.trim()
            ?.removePrefix("¡")
            ?.removePrefix("!")
            ?.trim()
            ?.ifEmpty { "un cliente" } ?: "un cliente"

        val codeRegex = Regex(
            """(?:c[oó]d(?:\.|igo)?\s+de\s+seguridad\s*(?:es)?\s*:?\s*)(\d{3})""",
            RegexOption.IGNORE_CASE
        )
        val code = codeRegex.find(normalized)?.groupValues?.get(1)

        return YapePayment(
            senderName = sender,
            amount = amount,
            securityCode = code,
            rawText = normalized
        )
    }

    fun buildSpeechPhrase(payment: YapePayment): String {
        val soles = payment.amount.toInt()
        val centimos = Math.round((payment.amount - soles) * 100).toInt()
        val montoHablado = if (centimos > 0) {
            "$soles soles con $centimos céntimos"
        } else {
            if (soles == 1) "1 sol" else "$soles soles"
        }
        val codePart = if (!payment.securityCode.isNullOrBlank()) {
            ". Código ${payment.securityCode.toCharArray().joinToString(" ")}"
        } else ""
        return "Se confirmó el Yape de ${payment.senderName} por $montoHablado$codePart"
    }
}
