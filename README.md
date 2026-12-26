# Caller Lookup App (v3.0)

A lightweight, privacy-first Android Caller ID application built with Kotlin, `CallScreeningService`, and `NotificationListenerService`, backed by Google Sheets + Google Apps Script.

## Features
- **Offline-First Instant Lookup:** Syncs your Google Sheet locally for instant caller identification even without internet.
- **Secure In-App Config:** No hardcoded Script URL or API Key in source code.
- **Manual Search & Save/Update:** Search numbers or save new contacts with tags directly to Google Sheets from the app.
- **Draggable Smart Popup:** Color-coded floating overlay card with close button and saved screen position.
- **Smart Filters:** Option to skip device-saved contacts and hide unknown caller popups.
- **Spam Auto-Block / Silence:** Automatically reject or silence incoming calls tagged `SPAM` or `BLOCK` in your Google Sheet.
- **Recent Lookup History & Quick Actions:** Keeps the last 50 screened calls with one-tap **Call**, **WhatsApp**, **Copy**, and **Edit** buttons.
- **WhatsApp, Telegram & IMO Caller ID:** Detects incoming messaging calls via `NotificationListenerService` and shows the floating caller card.
- **Select-to-Lookup (`PROCESS_TEXT`):** Select any phone number in any app and tap **Caller Lookup** from the text menu.
- **Private Team Directory (Dual API Keys):** Supports Read-Only mode in the app alongside dual Read-Only / Read-Write API keys in `docs/apps_script_v3.gs`.
