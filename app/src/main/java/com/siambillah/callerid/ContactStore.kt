package com.siambillah.callerid

import android.content.Context
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class ContactInfo(
    val phone: String,
    val name: String,
    val note: String = "",
    val tag: String = ""
)

object ContactStore {
    private const val CACHE_PREFS = "caller_lookup_cache"
    private const val KEY_CONTACTS_JSON = "contacts_json"

    @Volatile
    private var memoryCache: ConcurrentHashMap<String, ContactInfo>? = null

    fun normalizePhone(raw: String): String {
        val digits = raw.replace(Regex("[^0-9]"), "")
        return if (digits.length > 10) digits.takeLast(10) else digits
    }

    private fun ensureCacheLoaded(context: Context): ConcurrentHashMap<String, ContactInfo> {
        memoryCache?.let { return it }
        synchronized(this) {
            memoryCache?.let { return it }
            val map = ConcurrentHashMap<String, ContactInfo>()
            val raw = context.applicationContext
                .getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_CONTACTS_JSON, null)
            if (!raw.isNullOrBlank()) {
                try {
                    val root = JSONObject(raw)
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val obj = root.optJSONObject(key) ?: continue
                        map[key] = ContactInfo(
                            phone = obj.optString("phone", key),
                            name = obj.optString("name", ""),
                            note = obj.optString("note", ""),
                            tag = obj.optString("tag", "")
                        )
                    }
                } catch (_: Exception) {}
            }
            memoryCache = map
            return map
        }
    }

    @Synchronized
    private fun persistCache(context: Context, map: Map<String, ContactInfo>) {
        val root = JSONObject()
        for ((norm, info) in map) {
            val obj = JSONObject().apply {
                put("phone", info.phone)
                put("name", info.name)
                put("note", info.note)
                put("tag", info.tag)
            }
            root.put(norm, obj)
        }
        context.applicationContext
            .getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONTACTS_JSON, root.toString())
            .apply()
    }

    fun lookupLocal(context: Context, rawPhone: String): ContactInfo? {
        val norm = normalizePhone(rawPhone)
        if (norm.isEmpty()) return null
        return ensureCacheLoaded(context)[norm]
    }

    fun getCachedCount(context: Context): Int = ensureCacheLoaded(context).size

    @Synchronized
    fun saveToLocal(context: Context, info: ContactInfo) {
        val norm = normalizePhone(info.phone)
        if (norm.isEmpty()) return
        val map = ensureCacheLoaded(context)
        map[norm] = info
        persistCache(context, map)
    }

    @Synchronized
    fun removeFromLocal(context: Context, rawPhone: String) {
        val norm = normalizePhone(rawPhone)
        if (norm.isEmpty()) return
        val map = ensureCacheLoaded(context)
        if (map.remove(norm) != null) {
            persistCache(context, map)
        }
    }

    fun syncAll(context: Context): Result<Int> {
        if (!AppConfig.isConfigured(context)) {
            return Result.failure(IllegalStateException("আগে Settings-এ Script URL ও API Key সেট করুন"))
        }
        return try {
            val url = "${AppConfig.getScriptUrl(context)}?key=${enc(AppConfig.getApiKey(context))}&action=sync"
            val body = httpGet(url, timeoutMs = 15000)
            val json = JSONObject(body)
            if (json.optString("status") != "ok") {
                return Result.failure(IllegalStateException(json.optString("error", "Sync failed")))
            }
            val arr = json.optJSONArray("contacts")
            val newMap = ConcurrentHashMap<String, ContactInfo>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val phone = obj.optString("phone", "").trim()
                    val name = obj.optString("name", "").trim()
                    val norm = normalizePhone(phone)
                    if (norm.isNotEmpty() && name.isNotEmpty()) {
                        newMap[norm] = ContactInfo(
                            phone = phone,
                            name = name,
                            note = obj.optString("note", "").trim(),
                            tag = obj.optString("tag", "").trim()
                        )
                    }
                }
            }
            synchronized(this) {
                memoryCache = newMap
                persistCache(context, newMap)
            }
            AppConfig.setLastSyncTime(context, System.currentTimeMillis())
            Result.success(newMap.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun lookupOnline(context: Context, rawPhone: String): ContactInfo? {
        if (!AppConfig.isConfigured(context)) return null
        return try {
            val url = "${AppConfig.getScriptUrl(context)}?key=${enc(AppConfig.getApiKey(context))}&phone=${enc(rawPhone)}"
            val body = httpGet(url, timeoutMs = 10000)
            val json = JSONObject(body)
            val found = json.optBoolean("found", false)
            val name = json.optString("name", "").trim()
            if (!found && (name.isEmpty() || name.equals("Unknown Number", ignoreCase = true))) {
                return null
            }
            val info = ContactInfo(
                phone = json.optString("phone", rawPhone).ifBlank { rawPhone },
                name = name,
                note = json.optString("note", "").trim(),
                tag = json.optString("tag", "").trim()
            )
            saveToLocal(context, info)
            info
        } catch (_: Exception) {
            null
        }
    }

    fun saveOnline(
        context: Context,
        phone: String,
        name: String,
        note: String,
        tag: String
    ): Result<String> {
        if (AppConfig.isReadOnlyMode(context)) {
            return Result.failure(
                IllegalStateException("Read-Only টিম মোড চালু আছে। সেভ/আপডেট করতে Read/Write কী ব্যবহার করুন।")
            )
        }
        if (!AppConfig.isConfigured(context)) {
            return Result.failure(IllegalStateException("আগে Settings-এ Script URL ও API Key সেট করুন"))
        }
        return try {
            val payload = JSONObject().apply {
                put("key", AppConfig.getApiKey(context))
                put("phone", phone.trim())
                put("name", name.trim())
                put("note", note.trim())
                put("tag", tag.trim())
            }.toString()

            val responseText = httpPostFollowRedirect(AppConfig.getScriptUrl(context), payload)
            val json = JSONObject(responseText)
            if (json.optString("status") == "ok") {
                saveToLocal(context, ContactInfo(phone.trim(), name.trim(), note.trim(), tag.trim()))
                Result.success(json.optString("action", "saved"))
            } else {
                Result.failure(IllegalStateException(json.optString("error", "সেভ করা যায়নি")))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteOnline(context: Context, phone: String): Result<String> {
        if (AppConfig.isReadOnlyMode(context)) {
            return Result.failure(
                IllegalStateException("Read-Only টিম মোড চালু আছে। ডিলিট করতে Read/Write কী ব্যবহার করুন।")
            )
        }
        if (!AppConfig.isConfigured(context)) {
            return Result.failure(IllegalStateException("আগে Settings-এ Script URL ও API Key সেট করুন"))
        }
        return try {
            val payload = JSONObject().apply {
                put("key", AppConfig.getApiKey(context))
                put("action", "delete")
                put("phone", phone.trim())
            }.toString()

            val responseText = httpPostFollowRedirect(AppConfig.getScriptUrl(context), payload)
            val json = JSONObject(responseText)
            if (json.optString("status") == "ok") {
                removeFromLocal(context, phone)
                Result.success(json.optString("action", "deleted"))
            } else {
                Result.failure(IllegalStateException(json.optString("error", "ডিলিট করা যায়নি")))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun httpGet(urlStr: String, timeoutMs: Int): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299 && body.isBlank()) {
                throw IllegalStateException("HTTP Error $code")
            }
            body
        } finally {
            conn.disconnect()
        }
    }

    // Google Apps Script POST রিকোয়েস্টের পর 302 রিডাইরেক্ট দেয়; এটি GET দিয়ে নিরাপদে ফলো করে
    private fun httpPostFollowRedirect(urlStr: String, jsonBody: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody) }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                if (!location.isNullOrBlank()) {
                    return httpGet(location, timeoutMs = 12000)
                }
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299 && body.isBlank()) {
                throw IllegalStateException("HTTP Error $code")
            }
            return body
        } finally {
            conn.disconnect()
        }
    }
}
