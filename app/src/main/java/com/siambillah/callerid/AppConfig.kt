package com.siambillah.callerid

import android.content.Context

object AppConfig {
    private const val PREFS_NAME = "caller_lookup_prefs"
    private const val KEY_SCRIPT_URL = "script_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_SKIP_SAVED = "skip_saved_contacts"
    private const val KEY_HIDE_UNKNOWN = "hide_unknown_popup"
    private const val KEY_SPAM_ACTION = "spam_action"
    private const val KEY_MESSAGING_CALLER_ID = "messaging_caller_id_enabled"
    private const val KEY_READ_ONLY_MODE = "read_only_mode"
    private const val KEY_POPUP_Y = "popup_y"
    private const val KEY_LAST_SYNC = "last_sync_time"

    const val SPAM_ACTION_OFF = "OFF"
    const val SPAM_ACTION_SILENCE = "SILENCE"
    const val SPAM_ACTION_BLOCK = "BLOCK"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getScriptUrl(context: Context): String =
        prefs(context).getString(KEY_SCRIPT_URL, "")?.trim().orEmpty()

    fun getApiKey(context: Context): String =
        prefs(context).getString(KEY_API_KEY, "")?.trim().orEmpty()

    fun saveApiSettings(context: Context, url: String, key: String) {
        prefs(context).edit()
            .putString(KEY_SCRIPT_URL, url.trim())
            .putString(KEY_API_KEY, key.trim())
            .apply()
    }

    fun isConfigured(context: Context): Boolean =
        getScriptUrl(context).startsWith("https://") && getApiKey(context).isNotBlank()

    fun getSkipSavedContacts(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SKIP_SAVED, true)

    fun setSkipSavedContacts(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SKIP_SAVED, value).apply()
    }

    fun getHideUnknownPopup(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HIDE_UNKNOWN, true)

    fun setHideUnknownPopup(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDE_UNKNOWN, value).apply()
    }

    fun getSpamAction(context: Context): String =
        prefs(context).getString(KEY_SPAM_ACTION, SPAM_ACTION_OFF) ?: SPAM_ACTION_OFF

    fun setSpamAction(context: Context, action: String) {
        prefs(context).edit().putString(KEY_SPAM_ACTION, action).apply()
    }

    fun isSpamTag(tag: String): Boolean {
        val lower = tag.lowercase()
        return lower.contains("spam") || lower.contains("block") || lower.contains("fraud")
    }

    fun getMessagingCallerIdEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MESSAGING_CALLER_ID, true)

    fun setMessagingCallerIdEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_MESSAGING_CALLER_ID, enabled).apply()
    }

    fun isReadOnlyMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_READ_ONLY_MODE, false)

    fun setReadOnlyMode(context: Context, readOnly: Boolean) {
        prefs(context).edit().putBoolean(KEY_READ_ONLY_MODE, readOnly).apply()
    }

    fun getPopupY(context: Context): Int =
        prefs(context).getInt(KEY_POPUP_Y, 160)

    fun setPopupY(context: Context, y: Int) {
        prefs(context).edit().putInt(KEY_POPUP_Y, y).apply()
    }

    fun getLastSyncTime(context: Context): Long =
        prefs(context).getLong(KEY_LAST_SYNC, 0L)

    fun setLastSyncTime(context: Context, timeMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_SYNC, timeMs).apply()
    }
}
