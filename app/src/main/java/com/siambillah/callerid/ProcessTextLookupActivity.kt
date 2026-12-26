package com.siambillah.callerid

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProcessTextLookupActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val phoneRegex = Regex("""(\+?\d[\d\s\-().]{6,18}\d)""")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val selectedText = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
        val extracted = phoneRegex.find(selectedText)?.value?.trim() ?: selectedText
        val digits = extracted.replace(Regex("[^0-9]"), "")

        if (digits.length < 6) {
            Toast.makeText(this, "সিলেক্ট করা টেক্সটে বৈধ ফোন নাম্বার পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val loadingDialog = AlertDialog.Builder(this)
            .setTitle("Caller Lookup")
            .setMessage("খোঁজা হচ্ছে: $extracted ...")
            .setCancelable(false)
            .show()

        uiScope.launch {
            val local = withContext(Dispatchers.IO) { ContactStore.lookupLocal(this@ProcessTextLookupActivity, extracted) }
            val resultPair = if (local != null) {
                local to "অফলাইন ক্যাশ"
            } else {
                val online = withContext(Dispatchers.IO) {
                    ContactStore.lookupOnline(this@ProcessTextLookupActivity, extracted)
                }
                online to "Google Sheet"
            }

            if (!isFinishing && !isDestroyed) {
                loadingDialog.dismiss()
                showResultDialog(extracted, resultPair.first, resultPair.second)
            }
        }
    }

    private fun showResultDialog(phone: String, info: ContactInfo?, source: String) {
        val title = info?.name?.ifBlank { "Unknown Number" } ?: "নাম্বারটি পাওয়া যায়নি"
        val message = if (info != null) {
            buildString {
                append("নাম্বার: ${info.phone}")
                if (info.tag.isNotBlank()) append("\nট্যাগ: ${info.tag}")
                if (info.note.isNotBlank()) append("\nনোট: ${info.note}")
                append("\nউৎস: $source")
            }
        } else {
            "নাম্বার: $phone\nডেটাবেসে কোনো তথ্য পাওয়া যায়নি।"
        }

        val builder = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("WhatsApp") { _, _ ->
                openWhatsApp(phone)
                finish()
            }
            .setNeutralButton("কল / কপি") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Phone Number", phone))
                Toast.makeText(this, "নাম্বার কপি হয়েছে", Toast.LENGTH_SHORT).show()
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}")))
                finish()
            }
            .setNegativeButton(if (info == null) "অ্যাপে সেভ করুন" else "বন্ধ করুন") { _, _ ->
                if (info == null) {
                    val saveIntent = Intent(this, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_PREFILL_PHONE, phone)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    startActivity(saveIntent)
                }
                finish()
            }
            .setOnCancelListener { finish() }

        builder.show()
    }

    private fun openWhatsApp(phone: String) {
        val digits = phone.replace(Regex("[^0-9]"), "")
        val waNumber = when {
            digits.length == 11 && digits.startsWith("01") -> "88$digits"
            digits.length == 10 && digits.startsWith("1") -> "880$digits"
            else -> digits
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waNumber")))
        } catch (_: Exception) {
            Toast.makeText(this, "WhatsApp ওপেন করা যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }
}
