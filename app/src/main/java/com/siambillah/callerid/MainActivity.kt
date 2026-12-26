package com.siambillah.callerid

import android.Manifest
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PREFILL_PHONE = "extra_prefill_phone"
    }

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val tags = listOf("Personal", "Office", "Supplier", "Client", "Delivery", "Spam", "Block")
    private val spamActionLabels = listOf(
        "শুধু পপ-আপ দেখাবে (অফ)",
        "অটো সাইলেন্ট (রিং হবে না)",
        "অটো ব্লক / রিজেক্ট"
    )
    private val spamActionValues = listOf(
        AppConfig.SPAM_ACTION_OFF,
        AppConfig.SPAM_ACTION_SILENCE,
        AppConfig.SPAM_ACTION_BLOCK
    )

    private lateinit var mainScrollView: ScrollView
    private lateinit var cardSaveForm: MaterialCardView
    private lateinit var tvSyncSummary: TextView
    private lateinit var tvPermStatus: TextView
    private lateinit var tvSearchResult: TextView
    private lateinit var tvHistoryCount: TextView
    private lateinit var tvHistoryEmpty: TextView
    private lateinit var historyContainer: LinearLayout
    private lateinit var etSearchPhone: EditText
    private lateinit var etSavePhone: EditText
    private lateinit var etSaveName: EditText
    private lateinit var etSaveNote: EditText
    private lateinit var btnSaveContact: Button
    private lateinit var spinnerTag: Spinner
    private lateinit var spinnerSpamAction: Spinner
    private lateinit var etScriptUrl: EditText
    private lateinit var etApiKey: EditText

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshDashboard()
        Toast.makeText(this, "Caller ID স্ট্যাটাস আপডেট হয়েছে", Toast.LENGTH_SHORT).show()
    }

    private val contactsPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshDashboard()
        val msg = if (granted) "Contacts পারমিশন চালু হয়েছে" else "Contacts পারমিশন দেওয়া হয়নি"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        mainScrollView = findViewById(R.id.mainScrollView)
        cardSaveForm = findViewById(R.id.cardSaveForm)
        tvSyncSummary = findViewById(R.id.tvSyncSummary)
        tvPermStatus = findViewById(R.id.tvPermStatus)
        tvSearchResult = findViewById(R.id.tvSearchResult)
        tvHistoryCount = findViewById(R.id.tvHistoryCount)
        tvHistoryEmpty = findViewById(R.id.tvHistoryEmpty)
        historyContainer = findViewById(R.id.historyContainer)
        etSearchPhone = findViewById(R.id.etSearchPhone)
        etSavePhone = findViewById(R.id.etSavePhone)
        etSaveName = findViewById(R.id.etSaveName)
        etSaveNote = findViewById(R.id.etSaveNote)
        btnSaveContact = findViewById(R.id.btnSaveContact)
        spinnerTag = findViewById(R.id.spinnerTag)
        spinnerSpamAction = findViewById(R.id.spinnerSpamAction)
        etScriptUrl = findViewById(R.id.etScriptUrl)
        etApiKey = findViewById(R.id.etApiKey)

        spinnerTag.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            tags
        )

        spinnerSpamAction.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            spamActionLabels
        )
        val savedSpamIdx = spamActionValues.indexOf(AppConfig.getSpamAction(this)).coerceAtLeast(0)
        spinnerSpamAction.setSelection(savedSpamIdx)
        spinnerSpamAction.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                AppConfig.setSpamAction(this@MainActivity, spamActionValues[position])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // আগে সেভ করা API সেটিংস লোড করা
        etScriptUrl.setText(AppConfig.getScriptUrl(this))
        etApiKey.setText(AppConfig.getApiKey(this))

        val switchSkip = findViewById<SwitchMaterial>(R.id.switchSkipContacts)
        switchSkip.isChecked = AppConfig.getSkipSavedContacts(this)
        switchSkip.setOnCheckedChangeListener { _, isChecked ->
            AppConfig.setSkipSavedContacts(this, isChecked)
        }

        val switchHideUnknown = findViewById<SwitchMaterial>(R.id.switchHideUnknown)
        switchHideUnknown.isChecked = AppConfig.getHideUnknownPopup(this)
        switchHideUnknown.setOnCheckedChangeListener { _, isChecked ->
            AppConfig.setHideUnknownPopup(this, isChecked)
        }

        val switchMessagingCallerId = findViewById<SwitchMaterial>(R.id.switchMessagingCallerId)
        switchMessagingCallerId.isChecked = AppConfig.getMessagingCallerIdEnabled(this)
        switchMessagingCallerId.setOnCheckedChangeListener { _, isChecked ->
            AppConfig.setMessagingCallerIdEnabled(this, isChecked)
        }

        val switchReadOnlyMode = findViewById<SwitchMaterial>(R.id.switchReadOnlyMode)
        switchReadOnlyMode.isChecked = AppConfig.isReadOnlyMode(this)
        switchReadOnlyMode.setOnCheckedChangeListener { _, isChecked ->
            AppConfig.setReadOnlyMode(this, isChecked)
            refreshDashboard()
        }

        // হিস্ট্রি ক্লিয়ার বাটন
        findViewById<Button>(R.id.btnClearHistory).setOnClickListener {
            LookupHistoryStore.clear(this)
            refreshHistory()
            Toast.makeText(this, "লুকআপ হিস্ট্রি মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
        }

        // পারমিশন বাটনসমূহ
        findViewById<Button>(R.id.btnRole).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = getSystemService(RoleManager::class.java)
                val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                roleLauncher.launch(intent)
            } else {
                Toast.makeText(this, "Android 10 বা তার ওপরের ভার্সন প্রয়োজন", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Overlay পারমিশন আগেই দেওয়া আছে", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnContactsPerm).setOnClickListener {
            contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
        }

        findViewById<Button>(R.id.btnNotifAccess).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "Notification Access সেটিংস ওপেন করা যায়নি", Toast.LENGTH_SHORT).show()
            }
        }

        // Test Popup বাটন
        findViewById<Button>(R.id.btnTestPopup).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "আগে Overlay পারমিশন দিন", Toast.LENGTH_SHORT).show()
            } else {
                PopupOverlayManager.show(
                    this,
                    number = "+8801711000000",
                    name = "Test Caller",
                    note = "ড্র্যাগ করে ওপর-নিচে সরাতে পারবেন",
                    tag = "Office"
                )
            }
        }

        // ম্যানুয়াল সার্চ
        findViewById<Button>(R.id.btnSearch).setOnClickListener {
            val phone = etSearchPhone.text.toString().trim()
            if (phone.isEmpty()) {
                Toast.makeText(this, "একটি নাম্বার লিখুন", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            tvSearchResult.visibility = View.VISIBLE
            tvSearchResult.text = "খোঁজা হচ্ছে..."

            uiScope.launch {
                val local = withContext(Dispatchers.IO) { ContactStore.lookupLocal(this@MainActivity, phone) }
                if (local != null) {
                    showSearchHit(local, source = "অফলাইন ক্যাশ")
                    return@launch
                }
                val online = withContext(Dispatchers.IO) { ContactStore.lookupOnline(this@MainActivity, phone) }
                if (online != null) {
                    showSearchHit(online, source = "Google Sheet")
                    refreshDashboard()
                } else {
                    tvSearchResult.text = "❌ এই নাম্বারটি ডেটাবেসে পাওয়া যায়নি। নিচের ফর্ম থেকে সেভ করতে পারেন।"
                    etSavePhone.setText(phone)
                }
            }
        }

        // নতুন নাম্বার সেভ / আপডেট
        btnSaveContact.setOnClickListener {
            if (AppConfig.isReadOnlyMode(this)) {
                Toast.makeText(this, "Read-Only টিম মোড চালু আছে", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val phone = etSavePhone.text.toString().trim()
            val name = etSaveName.text.toString().trim()
            val note = etSaveNote.text.toString().trim()
            val tag = spinnerTag.selectedItem?.toString().orEmpty()

            if (phone.isEmpty() || name.isEmpty()) {
                Toast.makeText(this, "ফোন নাম্বার এবং নাম দুটোই লিখুন", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnSaveContact.isEnabled = false
            btnSaveContact.text = "সেভ হচ্ছে..."
            uiScope.launch {
                val res = withContext(Dispatchers.IO) {
                    ContactStore.saveOnline(this@MainActivity, phone, name, note, tag)
                }
                updateSaveButtonState()
                res.onSuccess { action ->
                    val label = if (action == "updated") "আপডেট হয়েছে" else "সেভ হয়েছে"
                    Toast.makeText(this@MainActivity, "✅ সফলভাবে $label!", Toast.LENGTH_SHORT).show()
                    etSavePhone.text.clear()
                    etSaveName.text.clear()
                    etSaveNote.text.clear()
                    refreshDashboard()
                }.onFailure { err ->
                    Toast.makeText(this@MainActivity, "ত্রুটি: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        // Sync Now বাটন
        val btnSyncNow = findViewById<Button>(R.id.btnSyncNow)
        btnSyncNow.setOnClickListener {
            btnSyncNow.isEnabled = false
            btnSyncNow.text = "সিঙ্ক হচ্ছে..."
            uiScope.launch {
                val res = withContext(Dispatchers.IO) { ContactStore.syncAll(this@MainActivity) }
                btnSyncNow.isEnabled = true
                btnSyncNow.text = "Sync Now"
                res.onSuccess { count ->
                    Toast.makeText(this@MainActivity, "✅ $count টি কন্টাক্ট সিঙ্ক হয়েছে", Toast.LENGTH_SHORT).show()
                    refreshDashboard()
                }.onFailure { err ->
                    Toast.makeText(this@MainActivity, "সিঙ্ক ব্যর্থ: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        // API সেটিংস সেভ
        findViewById<Button>(R.id.btnSaveSettings).setOnClickListener {
            val url = etScriptUrl.text.toString().trim()
            val key = etApiKey.text.toString().trim()
            if (!url.startsWith("https://") || key.isEmpty()) {
                Toast.makeText(this, "সঠিক HTTPS Script URL এবং API Key দিন", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            AppConfig.saveApiSettings(this, url, key)
            Toast.makeText(this, "✅ API সেটিংস সেভ হয়েছে। এখন Sync Now চাপুন।", Toast.LENGTH_SHORT).show()
            refreshDashboard()
        }

        handlePrefillIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            handlePrefillIntent(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDashboard()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun handlePrefillIntent(intent: Intent) {
        val prefill = intent.getStringExtra(EXTRA_PREFILL_PHONE)?.trim().orEmpty()
        if (prefill.isNotEmpty()) {
            etSavePhone.setText(prefill)
            mainScrollView.post {
                mainScrollView.smoothScrollTo(0, cardSaveForm.top)
            }
        }
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    private fun hasNotificationListenerAccess(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        return enabled.contains(packageName)
    }

    private fun updateSaveButtonState() {
        val readOnly = AppConfig.isReadOnlyMode(this)
        btnSaveContact.isEnabled = !readOnly
        btnSaveContact.text = if (readOnly) {
            "Read-Only টিম মোড (সেভ বন্ধ)"
        } else {
            "Google Sheet-এ সেভ করুন"
        }
    }

    private fun showSearchHit(info: ContactInfo, source: String) {
        val tagPart = if (info.tag.isNotBlank()) " [${info.tag}]" else ""
        val notePart = if (info.note.isNotBlank()) "\nনোট: ${info.note}" else ""
        tvSearchResult.text = "✅ ${info.name}$tagPart$notePart\nনাম্বার: ${info.phone}\n(উৎস: $source)"
    }

    private fun refreshDashboard() {
        val lastSync = AppConfig.getLastSyncTime(this)
        val syncText = if (lastSync > 0L) {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(lastSync))
        } else {
            "এখনো হয়নি"
        }
        val modeLabel = if (AppConfig.isReadOnlyMode(this)) "Read-Only" else "Read/Write"

        val hasRole = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        } else false
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasContacts = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        val hasNotifAccess = hasNotificationListenerAccess()
        val hasApi = AppConfig.isConfigured(this)

        fun icon(ok: Boolean) = if (ok) "🟢" else "🔴"
        tvPermStatus.text = buildString {
            append("${icon(hasRole)} Default Caller ID\n")
            append("${icon(hasOverlay)} Overlay (পপ-আপ)\n")
            append("${icon(hasContacts)} Contacts (সেভ নাম্বার স্কিপ)\n")
            append("${icon(hasNotifAccess)} Notification Access (WhatsApp/Telegram/IMO)\n")
            append("${icon(hasApi)} API কনফিগারেশন ($modeLabel)")
        }

        updateSaveButtonState()

        uiScope.launch {
            val (count, items) = withContext(Dispatchers.IO) {
                val cachedCount = ContactStore.getCachedCount(this@MainActivity)
                val historyItems = LookupHistoryStore.getAll(this@MainActivity)
                cachedCount to historyItems
            }
            if (isFinishing || isDestroyed) return@launch
            tvSyncSummary.text = "অফলাইন ক্যাশ: $count টি নাম্বার | শেষ সিঙ্ক: $syncText | মোড: $modeLabel"
            renderHistory(items)
        }
    }

    private fun refreshHistory() {
        uiScope.launch {
            val items = withContext(Dispatchers.IO) {
                LookupHistoryStore.getAll(this@MainActivity)
            }
            if (isFinishing || isDestroyed) return@launch
            renderHistory(items)
        }
    }

    private fun renderHistory(items: List<LookupHistoryItem>) {
        tvHistoryCount.text = "${items.size}/50"
        historyContainer.removeAllViews()

        if (items.isEmpty()) {
            tvHistoryEmpty.visibility = View.VISIBLE
            return
        }
        tvHistoryEmpty.visibility = View.GONE

        val timeFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        for (item in items) {
            val rowBg = GradientDrawable().apply {
                setColor(Color.parseColor("#0D64748B"))
                cornerRadius = 10.dp().toFloat()
                setStroke(1.dp(), Color.parseColor("#3364748B"))
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rowBg
                setPadding(12.dp(), 10.dp(), 12.dp(), 10.dp())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 8.dp()
                }
            }

            val topLine = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvName = TextView(this).apply {
                text = item.name.ifBlank { "Unknown Number" }
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            topLine.addView(tvName)

            val badgeText = buildString {
                if (item.tag.isNotBlank()) append(item.tag.uppercase())
                if (item.status in listOf("BLOCKED", "SILENCED", "WHATSAPP", "TELEGRAM", "IMO")) {
                    if (isNotEmpty() && !item.tag.equals(item.status, ignoreCase = true)) append(" • ")
                    if (!item.tag.equals(item.status, ignoreCase = true)) append(item.status)
                }
            }
            if (badgeText.isNotEmpty()) {
                val badgeColor = when {
                    item.status == "BLOCKED" || AppConfig.isSpamTag(item.tag) -> Color.parseColor("#DC2626")
                    item.status == "SILENCED" -> Color.parseColor("#D97706")
                    item.status == "WHATSAPP" -> Color.parseColor("#15803D")
                    item.status == "TELEGRAM" -> Color.parseColor("#0284C7")
                    item.status == "IMO" -> Color.parseColor("#2563EB")
                    else -> Color.parseColor("#0D9488")
                }
                val badgeBg = GradientDrawable().apply {
                    setColor(badgeColor)
                    cornerRadius = 8.dp().toFloat()
                }
                val tvBadge = TextView(this).apply {
                    text = badgeText
                    setTextColor(Color.WHITE)
                    textSize = 10f
                    setTypeface(null, Typeface.BOLD)
                    background = badgeBg
                    setPadding(8.dp(), 2.dp(), 8.dp(), 2.dp())
                }
                topLine.addView(tvBadge)
            }
            row.addView(topLine)

            val timeStr = if (item.timestamp > 0L) timeFmt.format(Date(item.timestamp)) else ""
            val tvMeta = TextView(this).apply {
                text = "${item.phone}  •  $timeStr"
                textSize = 12f
                setPadding(0, 3.dp(), 0, 2.dp())
            }
            row.addView(tvMeta)

            if (item.note.isNotBlank()) {
                val tvNote = TextView(this).apply {
                    text = item.note
                    textSize = 12f
                    setPadding(0, 0, 0, 4.dp())
                }
                row.addView(tvNote)
            }

            val actionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 6.dp(), 0, 0)
            }

            actionRow.addView(makeActionChip("Call", "#0F766E") {
                openDialer(item.phone)
            })
            actionRow.addView(makeActionChip("WhatsApp", "#15803D") {
                openWhatsApp(item.phone)
            })
            actionRow.addView(makeActionChip("Copy", "#334155") {
                copyToClipboard(item.phone)
            })
            actionRow.addView(makeActionChip("Edit", "#2563EB", isLast = true) {
                populateEditForm(item)
            })

            row.addView(actionRow)
            historyContainer.addView(row)
        }
    }

    private fun makeActionChip(
        label: String,
        colorHex: String,
        isLast: Boolean = false,
        onClick: () -> Unit
    ): TextView {
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = 8.dp().toFloat()
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = bg
            setPadding(4.dp(), 6.dp(), 4.dp(), 6.dp())
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                if (!isLast) marginEnd = 6.dp()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun openDialer(phone: String) {
        try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}"))
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "ডায়ালার ওপেন করা যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openWhatsApp(phone: String) {
        val digits = phone.replace(Regex("[^0-9]"), "")
        val waNumber = when {
            digits.length == 11 && digits.startsWith("01") -> "88$digits"
            digits.length == 10 && digits.startsWith("1") -> "880$digits"
            else -> digits
        }
        if (waNumber.isEmpty()) {
            Toast.makeText(this, "সঠিক নাম্বার পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waNumber"))
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "WhatsApp ওপেন করা যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyToClipboard(phone: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Phone Number", phone))
        Toast.makeText(this, "নাম্বার কপি হয়েছে: $phone", Toast.LENGTH_SHORT).show()
    }

    private fun populateEditForm(item: LookupHistoryItem) {
        etSavePhone.setText(item.phone)
        val editableName = if (item.name.equals("Unknown Number", ignoreCase = true)) "" else item.name
        etSaveName.setText(editableName)
        etSaveNote.setText(item.note)
        val tagIdx = tags.indexOfFirst { it.equals(item.tag, ignoreCase = true) }
        if (tagIdx >= 0) {
            spinnerTag.setSelection(tagIdx)
        }
        mainScrollView.post {
            mainScrollView.smoothScrollTo(0, cardSaveForm.top)
        }
        Toast.makeText(this, "এডিট করার জন্য ফর্ম পূরণ করা হয়েছে", Toast.LENGTH_SHORT).show()
    }
}
