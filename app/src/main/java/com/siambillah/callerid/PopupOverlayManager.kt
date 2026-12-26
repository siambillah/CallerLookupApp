package com.siambillah.callerid

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

object PopupOverlayManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentView: View? = null
    private var dismissRunnable: Runnable? = null

    private fun Int.dp(ctx: Context): Int = (this * ctx.resources.displayMetrics.density).toInt()

    private fun accentColorForTag(tag: String): Int {
        val lower = tag.lowercase()
        return when {
            lower.contains("spam") || lower.contains("block") || lower.contains("fraud") ->
                Color.parseColor("#DC2626")
            lower.contains("office") || lower.contains("work") || lower.contains("supplier") || lower.contains("client") ->
                Color.parseColor("#2563EB")
            lower.contains("delivery") || lower.contains("courier") ->
                Color.parseColor("#D97706")
            else -> Color.parseColor("#0D9488")
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(
        context: Context,
        number: String,
        name: String,
        note: String = "",
        tag: String = ""
    ) {
        val appCtx = context.applicationContext
        mainHandler.post {
            if (!Settings.canDrawOverlays(appCtx)) return@post
            dismissInternal(appCtx)

            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val accent = accentColorForTag(tag)

            val cardBg = GradientDrawable().apply {
                setColor(Color.parseColor("#F20F172A"))
                cornerRadius = 18.dp(appCtx).toFloat()
                setStroke(2.dp(appCtx), accent)
            }

            val card = LinearLayout(appCtx).apply {
                orientation = LinearLayout.VERTICAL
                background = cardBg
                elevation = 14.dp(appCtx).toFloat()
                setPadding(16.dp(appCtx), 12.dp(appCtx), 16.dp(appCtx), 14.dp(appCtx))
            }

            // হেডার রো: ট্যাগ ব্যাজ + ক্লোজ (✕) বাটন
            val headerRow = LinearLayout(appCtx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val badgeBg = GradientDrawable().apply {
                setColor(accent)
                cornerRadius = 10.dp(appCtx).toFloat()
            }
            val badgeView = TextView(appCtx).apply {
                text = if (tag.isNotBlank()) tag.uppercase() else "CALLER LOOKUP"
                setTextColor(Color.WHITE)
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                background = badgeBg
                setPadding(10.dp(appCtx), 3.dp(appCtx), 10.dp(appCtx), 3.dp(appCtx))
            }

            val spacer = View(appCtx).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            }

            val closeBtn = TextView(appCtx).apply {
                text = "✕"
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 18f
                setTypeface(null, Typeface.BOLD)
                setPadding(14.dp(appCtx), 6.dp(appCtx), 8.dp(appCtx), 6.dp(appCtx))
                setOnClickListener { dismissInternal(appCtx) }
            }

            headerRow.addView(badgeView)
            headerRow.addView(spacer)
            headerRow.addView(closeBtn)
            card.addView(headerRow)

            // কলারের নাম
            val nameView = TextView(appCtx).apply {
                text = name
                setTextColor(Color.WHITE)
                textSize = 19f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 8.dp(appCtx), 0, 2.dp(appCtx))
            }
            card.addView(nameView)

            // নোট (যদি থাকে)
            if (note.isNotBlank()) {
                val noteView = TextView(appCtx).apply {
                    text = note
                    setTextColor(Color.parseColor("#E2E8F0"))
                    textSize = 14f
                    setPadding(0, 0, 0, 4.dp(appCtx))
                }
                card.addView(noteView)
            }

            // নাম্বার
            val numView = TextView(appCtx).apply {
                text = "📞 $number"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 13f
            }
            card.addView(numView)

            val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON

            val cardWidth = (appCtx.resources.displayMetrics.widthPixels * 0.90).toInt()
            val params = WindowManager.LayoutParams(
                cardWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                layoutFlag,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = AppConfig.getPopupY(appCtx)
            }

            // ড্র্যাগ করে ওপর-নিচে সরানোর সাপোর্ট (স্ক্রিনের বাইরে যাওয়া রোধসহ)
            val maxY = (appCtx.resources.displayMetrics.heightPixels - 120.dp(appCtx)).coerceAtLeast(20)
            val touchSlop = 6.dp(appCtx)
            var initialY = 0
            var initialTouchY = 0f
            var moved = false
            card.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialY = params.y
                        initialTouchY = event.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val deltaY = (event.rawY - initialTouchY).toInt()
                        if (kotlin.math.abs(deltaY) >= touchSlop) {
                            moved = true
                            params.y = (initialY + deltaY).coerceIn(20, maxY)
                            try {
                                wm.updateViewLayout(card, params)
                            } catch (_: Exception) {}
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (moved) {
                            AppConfig.setPopupY(appCtx, params.y)
                        }
                        true
                    }
                    else -> false
                }
            }

            try {
                wm.addView(card, params)
                currentView = card
                val runnable = Runnable { dismissInternal(appCtx) }
                dismissRunnable = runnable
                mainHandler.postDelayed(runnable, 10000L)
            } catch (_: Exception) {}
        }
    }

    private fun dismissInternal(context: Context) {
        dismissRunnable?.let { mainHandler.removeCallbacks(it) }
        dismissRunnable = null
        currentView?.let { view ->
            try {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                if (view.isAttachedToWindow) {
                    wm.removeView(view)
                }
            } catch (_: Exception) {}
        }
        currentView = null
    }
}