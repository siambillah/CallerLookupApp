cat << 'EOF' > README.md
# Caller Lookup App

A lightweight, self-hosted Android Caller ID application built with Kotlin and `CallScreeningService`. It identifies incoming unknown numbers in real time using a custom **Google Sheets + Google Apps Script** backend and displays caller details in a floating overlay popup.

## Features
- **Real-Time Call Detection:** Uses Android's native `CallScreeningService` to capture incoming calls without blocking them.
- **Floating Caller Popup:** Displays caller name, note/designation, and number over the lock/call screen (tap to dismiss or auto-dismisses after 8 seconds).
- **Smart Number Matching:** Backend normalizes phone numbers to the last 10 digits, seamlessly matching `+880`, `017`, or `17` formats.
- **Zero-Cost Backend:** Powered by Google Sheets for easy contact management and Google Apps Script for built-in HTTPS API hosting.
- **Automated Cloud Builds:** Compiles debug APKs automatically on every push using GitHub Actions (no Android Studio required).

## Project Structure
```text
CallerLookupApp/
├── .github/workflows/build-apk.yml   # GitHub Actions APK build pipeline
├── app/
│   ├── build.gradle                  # App dependencies & SDK config
│   └── src/main/
│       ├── AndroidManifest.xml       # Permissions & CallScreeningService registration
│       ├── java/com/siambillah/callerid/
│       │   ├── MainActivity.kt       # Role & overlay permission setup UI
│       │   └── CallerScreeningService.kt # Incoming call lookup & popup logic
│       └── res/layout/
│           └── activity_main.xml     # Main screen layout
├── build.gradle
├── gradle.properties
└── settings.gradle
