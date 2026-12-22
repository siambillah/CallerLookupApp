package com.siambillah.callerid

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val tags = listOf("Personal", "Office", "Supplier", "Client", "Delivery", "Spam")

    private lateinit var tvSyncSummary: TextView
    private lateinit var tvPermStatus: TextView
    private lateinit var tvSearchResult: TextView
    private lateinit var etSearchPhone: EditText
    private lateinit var etSavePhone: EditText
    private lateinit var etSaveName: EditText
    private lateinit var etSaveNote: EditText
    private lateinit var spinnerTag: Spinner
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

        tvSyncSummary = findViewById(R.id.tvSyncSummary)
        tvPermStatus = findViewById(R.id.tvPermStatus)
        tvSearchResult = findViewById(R.id.tvSearchResult)
        etSearchPhone = findViewById(R.id.etSearchPhone)
        etSavePhone = findViewById(R.id.etSavePhone)
        etSaveName = findViewById(R.id.etSaveName)
        etSaveNote = findViewById(R.id.etSaveNote)
        spinnerTag = findViewById(R.id.spinnerTag)
        etScriptUrl = findViewById(R.id.etScriptUrl)
        etApiKey = findViewById(R.id.etApiKey)

        spinnerTag.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            tags
        )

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
        val btnSaveContact = findViewById<Button>(R.id.btnSaveContact)
        btnSaveContact.setOnClickListener {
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
                btnSaveContact.isEnabled = true
                btnSaveContact.text = "Google Sheet-এ সেভ করুন"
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
    }

    override fun onResume() {
        super.onResume()
        refreshDashboard()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun showSearchHit(info: ContactInfo, source: String) {
        val tagPart = if (info.tag.isNotBlank()) " [${info.tag}]" else ""
        val notePart = if (info.note.isNotBlank()) "\nনোট: ${info.note}" else ""
        tvSearchResult.text = "✅ ${info.name}$tagPart$notePart\nনাম্বার: ${info.phone}\n(উৎস: $source)"
    }

    private fun refreshDashboard() {
        val count = ContactStore.getCachedCount(this)
        val lastSync = AppConfig.getLastSyncTime(this)
        val syncText = if (lastSync > 0L) {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(lastSync))
        } else {
            "এখনো হয়নি"
        }
        tvSyncSummary.text = "অফলাইন ক্যাশ: $count টি নাম্বার | শেষ সিঙ্ক: $syncText"

        val hasRole = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        } else false
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasContacts = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        val hasApi = AppConfig.isConfigured(this)

        fun icon(ok: Boolean) = if (ok) "🟢" else "🔴"
        tvPermStatus.text = buildString {
            append("${icon(hasRole)} Default Caller ID\n")
            append("${icon(hasOverlay)} Overlay (পপ-আপ)\n")
            append("${icon(hasContacts)} Contacts (সেভ নাম্বার স্কিপ)\n")
            append("${icon(hasApi)} API কনফিগারেশন")
        }
    }
}