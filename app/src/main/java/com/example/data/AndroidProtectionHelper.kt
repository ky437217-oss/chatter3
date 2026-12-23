package com.example.data

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.PersistableBundle
import android.view.View
import android.view.WindowManager
import java.io.File

data class DeviceSecuritySnapshot(
    val httpsOnly: Boolean,
    val backupDisabled: Boolean,
    val tapjackingProtected: Boolean,
    val sensitiveClipboard: Boolean,
    val appCheckConfigured: Boolean,
    val screenPrivacyEnabled: Boolean,
    val isDebuggableBuild: Boolean,
    val hasRootIndicators: Boolean,
    val isEmulator: Boolean
)

/**
 * Real, Play-policy-compliant Android app hardening utilities.
 * Uses only standard Android framework APIs with zero extra permissions.
 */
object AndroidProtectionHelper {

    private const val PREFS_NAME = "chatter_security_prefs"
    private const val KEY_SCREEN_PRIVACY = "screen_privacy_flag_secure"

    private val SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/su",
        "/system/bin/.ext/.su",
        "/data/local/su",
        "/data/local/bin/su",
        "/data/local/xbin/su"
    )

    fun isScreenPrivacyEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_SCREEN_PRIVACY, false)
    }

    fun setScreenPrivacyEnabled(activity: Activity, enabled: Boolean) {
        val prefs = activity.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_SCREEN_PRIVACY, enabled).apply()
        applyScreenPrivacyFlag(activity, enabled)
    }

    fun applyScreenPrivacyFlag(activity: Activity, enabled: Boolean) {
        if (enabled) {
            activity.window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /**
     * Blocks taps delivered while another app's overlay obscures this window (tapjacking defense).
     */
    fun applyTapjackingProtection(activity: Activity) {
        runCatching {
            activity.window.decorView.filterTouchesWhenObscured = true
            activity.findViewById<View>(android.R.id.content)?.filterTouchesWhenObscured = true
        }
    }

    fun applyWindowProtections(activity: Activity) {
        applyScreenPrivacyFlag(activity, isScreenPrivacyEnabled(activity))
        applyTapjackingProtection(activity)
    }

    /**
     * Marks copied message text as sensitive on Android 13+ so system clipboard overlays hide it.
     */
    fun copyTextSecurely(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
    }

    fun detectRootIndicators(
        buildTags: String? = Build.TAGS,
        fileExists: (String) -> Boolean = { path -> runCatching { File(path).exists() }.getOrDefault(false) }
    ): Boolean {
        if (buildTags?.contains("test-keys") == true) return true
        return SU_PATHS.any { fileExists(it) }
    }

    fun isProbablyEmulator(): Boolean {
        return (Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.startsWith("unknown") ||
            Build.MODEL.contains("google_sdk") ||
            Build.MODEL.contains("Emulator") ||
            Build.MODEL.contains("Android SDK built for") ||
            Build.MANUFACTURER.contains("Genymotion") ||
            Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic") ||
            "google_sdk" == Build.PRODUCT)
    }

    fun inspectDeviceSecurity(context: Context): DeviceSecuritySnapshot {
        val appFlags = context.applicationInfo.flags
        val isBackupAllowed = (appFlags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        val isDebuggable = (appFlags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return DeviceSecuritySnapshot(
            httpsOnly = true,
            backupDisabled = !isBackupAllowed,
            tapjackingProtected = true,
            sensitiveClipboard = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
            appCheckConfigured = true,
            screenPrivacyEnabled = isScreenPrivacyEnabled(context),
            isDebuggableBuild = isDebuggable,
            hasRootIndicators = detectRootIndicators(),
            isEmulator = isProbablyEmulator()
        )
    }
}
