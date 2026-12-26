# Keep Android components declared in AndroidManifest.xml
-keep class com.siambillah.callerid.MainActivity { *; }
-keep class com.siambillah.callerid.ProcessTextLookupActivity { *; }
-keep class com.siambillah.callerid.CallerScreeningService { *; }
-keep class com.siambillah.callerid.MessagingCallNotificationService { *; }

# Keep Kotlin coroutines metadata
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
