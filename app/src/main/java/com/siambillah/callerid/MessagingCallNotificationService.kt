package com.siambillah.callerid

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MessagingCallNotificationService : NotificationListenerService() {

    companion object {
        private val lookupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val phoneRegex = Regex("""(\+?\d[\d\s\-().]{7,18}\d)""")
        private const val DEBOUNCE_MS = 15_000L

        private val supportedApps = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp",
            "org.telegram.messenger" to "Telegram",
            "org.telegram.messenger.web" to "Telegram",
            "org.thunderdog.challegram" to "Telegram",
            "com.imo.android.imoim" to "IMO",
            "com.imo.android.imoimhd" to "IMO",
            "com.imo.android.imoimbeta" to "IMO"
        )

        private val callKeywords = listOf(
            "incoming",
            "voice call",
            "video call",
            "calling",
            "ringing",
            "ইনকামিং",
            "কল আসছে",
            "ভয়েস কল",
            "ভিডিও কল"
        )

        @Volatile
        private var lastNormNumber: String = ""

        @Volatile
        private var lastShownAt: Long = 0L
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val appLabel = supportedApps[sbn.packageName] ?: return
        val appCtx = applicationContext

        if (!AppConfig.getMessagingCallerIdEnabled(appCtx)) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()

        val combined = listOf(title, text, bigText, subText).joinToString(" ")
        val lowerCombined = combined.lowercase()

        val isCallNotification = notification.category == Notification.CATEGORY_CALL ||
            callKeywords.any { lowerCombined.contains(it) }
        if (!isCallNotification) return

        val rawNumber = extractPhoneNumber(title, text, bigText, subText) ?: return
        val norm = ContactStore.normalizePhone(rawNumber)
        if (norm.length < 8) return

        val now = System.currentTimeMillis()
        if (norm == lastNormNumber && (now - lastShownAt) < DEBOUNCE_MS) {
            return
        }
        lastNormNumber = norm
        lastShownAt = now

        lookupScope.launch {
            if (AppConfig.getSkipSavedContacts(appCtx) &&
                DeviceContactsHelper.isSavedInDeviceContacts(appCtx, rawNumber)
            ) {
                return@launch
            }

            val found = ContactStore.lookupLocal(appCtx, rawNumber)
                ?: ContactStore.lookupOnline(appCtx, rawNumber)

            if (found != null) {
                val badge = if (found.tag.isNotBlank()) "${found.tag} • $appLabel" else appLabel
                LookupHistoryStore.add(
                    appCtx,
                    LookupHistoryItem(
                        phone = rawNumber,
                        name = found.name,
                        note = found.note,
                        tag = found.tag,
                        timestamp = System.currentTimeMillis(),
                        status = appLabel.uppercase()
                    )
                )
                PopupOverlayManager.show(appCtx, rawNumber, found.name, found.note, badge)
            } else if (!AppConfig.getHideUnknownPopup(appCtx)) {
                LookupHistoryStore.add(
                    appCtx,
                    LookupHistoryItem(
                        phone = rawNumber,
                        name = "Unknown ($appLabel)",
                        note = "",
                        tag = appLabel,
                        timestamp = System.currentTimeMillis(),
                        status = appLabel.uppercase()
                    )
                )
                PopupOverlayManager.show(appCtx, rawNumber, "Unknown Number", "$appLabel Call", appLabel)
            }
        }
    }

    private fun extractPhoneNumber(vararg candidates: String): String? {
        for (text in candidates) {
            if (text.isBlank()) continue
            val match = phoneRegex.find(text)
            if (match != null) {
                val value = match.value.trim()
                val digits = value.replace(Regex("[^0-9]"), "")
                if (digits.length >= 8) {
                    return value
                }
            }
        }
        return null
    }
}
