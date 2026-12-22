package com.siambillah.callerid

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.core.content.ContextCompat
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
        // কল স্বাভাবিক থাকতে দেওয়া
        respondToCall(callDetails, CallResponse.Builder().build())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            return
        }

        val rawNumber = callDetails.handle?.schemeSpecificPart?.trim().orEmpty()
        if (rawNumber.isEmpty()) return

        val appCtx = applicationContext
        lookupScope.launch {
            // ১. ফোনের কন্টাক্ট লিস্টে সেভ থাকলে (এবং অপশন অন থাকলে) পপ-আপ স্কিপ করবে
            if (AppConfig.getSkipSavedContacts(appCtx) && isSavedInDeviceContacts(appCtx, rawNumber)) {
                return@launch
            }

            // ২. প্রথমে লোকাল অফলাইন ক্যাশে খোঁজা (০.১ সেকেন্ডে রেজাল্ট)
            val local = ContactStore.lookupLocal(appCtx, rawNumber)
            if (local != null) {
                PopupOverlayManager.show(appCtx, rawNumber, local.name, local.note, local.tag)
                return@launch
            }

            // ৩. লোকাল ক্যাশে না থাকলে অনলাইনে Google Sheet চেক করা
            val online = ContactStore.lookupOnline(appCtx, rawNumber)
            if (online != null) {
                PopupOverlayManager.show(appCtx, rawNumber, online.name, online.note, online.tag)
            } else if (!AppConfig.getHideUnknownPopup(appCtx)) {
                PopupOverlayManager.show(appCtx, rawNumber, "Unknown Number", "", "")
            }
        }
    }

    private fun isSavedInDeviceContacts(context: Context, phoneNumber: String): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false

        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null
            )?.use { cursor -> cursor.moveToFirst() } ?: false
        } catch (_: Exception) {
            false
        }
    }
}