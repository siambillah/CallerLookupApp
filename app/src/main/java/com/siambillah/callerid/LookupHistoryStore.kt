package com.siambillah.callerid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class LookupHistoryItem(
    val phone: String,
    val name: String,
    val note: String = "",
    val tag: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = ""
)

object LookupHistoryStore {
    private const val PREFS_NAME = "caller_lookup_history"
    private const val KEY_ITEMS = "history_items"
    private const val MAX_ITEMS = 50

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun add(context: Context, item: LookupHistoryItem) {
        val current = getAll(context).toMutableList()
        current.add(0, item)
        val trimmed = if (current.size > MAX_ITEMS) current.take(MAX_ITEMS) else current
        persist(context, trimmed)
    }

    @Synchronized
    fun getAll(context: Context): List<LookupHistoryItem> {
        val raw = prefs(context).getString(KEY_ITEMS, null) ?: return emptyList()
        val list = mutableListOf<LookupHistoryItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    LookupHistoryItem(
                        phone = obj.optString("phone", ""),
                        name = obj.optString("name", "Unknown Number"),
                        note = obj.optString("note", ""),
                        tag = obj.optString("tag", ""),
                        timestamp = obj.optLong("timestamp", 0L),
                        status = obj.optString("status", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_ITEMS).apply()
    }

    private fun persist(context: Context, items: List<LookupHistoryItem>) {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("phone", item.phone)
                put("name", item.name)
                put("note", item.note)
                put("tag", item.tag)
                put("timestamp", item.timestamp)
                put("status", item.status)
            }
            arr.put(obj)
        }
        prefs(context).edit().putString(KEY_ITEMS, arr.toString()).apply()
    }
}
