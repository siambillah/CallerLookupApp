package com.siambillah.callerid

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallScreeningService
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class CallerScreeningService : CallScreeningService() {

    private val scriptUrl = "https://script.google.com/macros/s/AKfycbwYvLgL0Hmkap7KJf0k0WMhXNQV6BLioU0_krKV-chLriFJrKQ5IFWwqYMM8NQkmOYC1w/exec"
    private val apiKey = "siam_caller_2026"

    override fun onScreenCall(callDetails: Call.Details) {
        // কল ব্লক না করে স্বাভাবিক থাকতে দেওয়া
        respondToCall(callDetails, CallResponse.Builder().build())

        // শুধু ইনকামিং কলের ক্ষেত্রেই চেক করবে
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            return
        }

        val rawNumber = callDetails.handle?.schemeSpecificPart ?: ""
        if (rawNumber.isNotEmpty()) {
            lookupCallerInfo(rawNumber)
        }
    }

    private fun lookupCallerInfo(phoneNumber: String) {
        CoroutineScope(Dispatchers.IO).launch {
            val displayInfo = try {
                val encodedPhone = URLEncoder.encode(phoneNumber, "UTF-8")
                val fullUrl = "$scriptUrl?key=$apiKey&phone=$encodedPhone"
                val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val response = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(response)
                val name = json.optString("name", "Unknown Number")
                val note = json.optString("note", "")
                if (note.isNotEmpty()) "$name\n($note)" else name
            } catch (e: Exception) {
                "Unknown ($phoneNumber)"
            }

            withContext(Dispatchers.Main) {
                showFloatingPopup(phoneNumber, displayInfo)
            }
        }
    }

    private fun showFloatingPopup(number: String, name: String) {
        if (!Settings.canDrawOverlays(this)) return

        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#E61E293B"))
            cornerRadius = 24f
        }

        val textView = TextView(this).apply {
            text = "📞 $name\n$number"
            background = bg
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(44, 30, 44, 30)
        }

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 150
        }

        val dismissPopup = {
            try {
                if (textView.isAttachedToWindow) {
                    windowManager.removeView(textView)
                }
            } catch (_: Exception) {}
        }

        // পপ-আপে ট্যাপ করলে সাথে সাথে বন্ধ হবে
        textView.setOnClickListener { dismissPopup() }

        try {
            windowManager.addView(textView, params)
            // ৮ সেকেন্ড পর অটোমেটিক বন্ধ হবে
            Handler(Looper.getMainLooper()).postDelayed({ dismissPopup() }, 8000)
        } catch (_: Exception) {}
    }
}
