package com.siambillah.callerid

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CallerScreeningService : CallScreeningService() {

    companion object {
        // সার্ভিস আনবাইন্ড হলেও চলমান শর্ট নেটওয়ার্ক লুকআপ যেন ক্যানসেল না হয়
        private val lookupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun onScreenCall(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val rawNumber = callDetails.handle?.schemeSpecificPart?.trim().orEmpty()
        if (rawNumber.isEmpty()) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val appCtx = applicationContext

        // মেইন থ্রেড ব্লক না করে ব্যাকগ্রাউন্ড থ্রেডে ক্যাশ ও কন্টাক্ট চেক
        lookupScope.launch {
            var responded = false
            try {
                val isSaved = AppConfig.getSkipSavedContacts(appCtx) &&
                    DeviceContactsHelper.isSavedInDeviceContacts(appCtx, rawNumber)
                if (isSaved) {
                    respondToCall(callDetails, CallResponse.Builder().build())
                    responded = true
                    return@launch
                }

                // ১. লোকাল অফলাইন ক্যাশে তাৎক্ষণিক চেক (স্প্যাম ব্লক/সাইলেন্ট সিদ্ধান্তের জন্য)
                val local = ContactStore.lookupLocal(appCtx, rawNumber)
                val spamAction = AppConfig.getSpamAction(appCtx)

                if (local != null && AppConfig.isSpamTag(local.tag) && spamAction != AppConfig.SPAM_ACTION_OFF) {
                    val responseBuilder = CallResponse.Builder()
                    val statusLabel = when (spamAction) {
                        AppConfig.SPAM_ACTION_BLOCK -> {
                            responseBuilder
                                .setDisallowCall(true)
                                .setRejectCall(true)
                                .setSkipCallLog(false)
                                .setSkipNotification(false)
                            "BLOCKED"
                        }
                        AppConfig.SPAM_ACTION_SILENCE -> {
                            responseBuilder.setSilenceCall(true)
                            "SILENCED"
                        }
                        else -> ""
                    }
                    respondToCall(callDetails, responseBuilder.build())
                    responded = true

                    LookupHistoryStore.add(
                        appCtx,
                        LookupHistoryItem(
                            phone = rawNumber,
                            name = local.name,
                            note = local.note,
                            tag = local.tag,
                            timestamp = System.currentTimeMillis(),
                            status = statusLabel
                        )
                    )
                    val badgeTag = if (statusLabel.isNotEmpty()) "${local.tag} • $statusLabel" else local.tag
                    PopupOverlayManager.show(appCtx, rawNumber, local.name, local.note, badgeTag)
                    return@launch
                }

                // স্বাভাবিক কলের ক্ষেত্রে সাথে সাথে কল অনুমতি দেওয়া
                respondToCall(callDetails, CallResponse.Builder().build())
                responded = true

                // ২. লোকাল অফলাইন ক্যাশে পাওয়া গেলে তাৎক্ষণিক পপ-আপ + হিস্ট্রি সেভ
                if (local != null) {
                    LookupHistoryStore.add(
                        appCtx,
                        LookupHistoryItem(
                            phone = rawNumber,
                            name = local.name,
                            note = local.note,
                            tag = local.tag,
                            timestamp = System.currentTimeMillis(),
                            status = "FOUND"
                        )
                    )
                    PopupOverlayManager.show(appCtx, rawNumber, local.name, local.note, local.tag)
                    return@launch
                }

                // ৩. লোকাল ক্যাশে না থাকলে অনলাইনে Google Sheet চেক করা
                val online = ContactStore.lookupOnline(appCtx, rawNumber)
                if (online != null) {
                    LookupHistoryStore.add(
                        appCtx,
                        LookupHistoryItem(
                            phone = rawNumber,
                            name = online.name,
                            note = online.note,
                            tag = online.tag,
                            timestamp = System.currentTimeMillis(),
                            status = "FOUND"
                        )
                    )
                    PopupOverlayManager.show(appCtx, rawNumber, online.name, online.note, online.tag)
                } else {
                    LookupHistoryStore.add(
                        appCtx,
                        LookupHistoryItem(
                            phone = rawNumber,
                            name = "Unknown Number",
                            note = "",
                            tag = "",
                            timestamp = System.currentTimeMillis(),
                            status = "UNKNOWN"
                        )
                    )
                    if (!AppConfig.getHideUnknownPopup(appCtx)) {
                        PopupOverlayManager.show(appCtx, rawNumber, "Unknown Number", "", "")
                    }
                }
            } finally {
                if (!responded) {
                    try {
                        respondToCall(callDetails, CallResponse.Builder().build())
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }
}
