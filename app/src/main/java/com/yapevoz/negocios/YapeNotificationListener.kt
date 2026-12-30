package com.yapevoz.negocios

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class YapeNotificationListener : NotificationListenerService() {

    private val yapePackages = setOf(
        "com.bcp.innovacxion.yapeapp"
    )

    private val plinPackages = setOf(
        "pe.com.interbank.mobilebanking",
        "com.bbva.nxt_peru",
        "pe.com.scotiabank.blpm.android.client",
        "com.banbif.bancamovil",
        "pe.com.cajaarequipa.movil",
        "pe.com.bbva.plin",
        "pe.com.agora.app"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (Prefs.getMode(this) != "owner") return

        val pkg = sbn.packageName ?: return
        val isYapePkg = pkg in yapePackages
        val isPlinPkg = Prefs.isDetectPlin(this) && pkg in plinPackages
        if (!isYapePkg && !isPlinPkg) return

        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.map { it.toString() }
            .orEmpty()

        val candidates = mutableListOf<String>()
        val combined = listOf(title, bigText.ifBlank { text })
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (combined.isNotBlank()) candidates.add(combined)
        candidates.addAll(lines)

        val sourceHint = if (isPlinPkg) "PLIN" else "YAPE"

        for (candidate in candidates) {
            val parsed = YapeParser.parse(candidate, sourceHint) ?: continue
            val dedupKey = YapeParser.buildDedupKey(parsed)
            if (Prefs.isOwnerDuplicate(this, dedupKey)) return

            val codeTxt = if (!parsed.securityCode.isNullOrBlank()) " (Cód. ${parsed.securityCode})" else ""
            val summary = "${parsed.source} · ${parsed.senderName} · ${Formatters.formatMoney(parsed.amountCents)}$codeTxt"
            OwnerSender.enqueueAndSend(this, parsed.rawText, summary, source = parsed.source, isTest = false)
            return
        }
    }
}
