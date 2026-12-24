package com.example.data

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator

data class DeviceSecuritySnapshot(
    val httpsOnly: Boolean,
    val backupDisabled: Boolean,
    val tapjackingProtected: Boolean,
    val sensitiveClipboard: Boolean,
    val appCheckConfigured: Boolean,
    val screenPrivacyEnabled: Boolean,
    val appLockEnabled: Boolean,
    val deviceLockConfigured: Boolean,
    val keystoreAvailable: Boolean,
    val signingCertSha256Short: String?,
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
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEYSTORE_ALIAS = "chatter_integrity_aes_key"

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

    fun isAppLockEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_APP_LOCK, false)
    }

    fun setAppLockEnabled(context: Context, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_APP_LOCK, enabled).apply()
    }

    fun isDeviceLockConfigured(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isDeviceSecure
    }

    @Suppress("DEPRECATION")
    fun createUnlockIntent(context: Context, title: String, description: String): Intent? {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
        if (!km.isDeviceSecure) return null
        return km.createConfirmDeviceCredentialIntent(title, description)
    }

    fun applyScreenPrivacyFlag(activity: Activity, enabled: Boolean) {
        if (enabled) {
            activity.window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /**
     * Blocks taps delivered while another app's overlay obscures this window (tapjacking defense).
     */
    fun applyTapjackingProtection(activity: Activity) {
        runCatching {
            activity.window.decorView.filterTouchesWhenObscured = true
            activity.findViewById<android.view.View>(android.R.id.content)?.filterTouchesWhenObscured = true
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
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        val clip = android.content.ClipData.newPlainText(label, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
    }

    fun isAndroidKeystoreHealthy(): Boolean {
        return runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!ks.containsAlias(KEYSTORE_ALIAS)) {
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                val spec = KeyGenParameterSpec.Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                generator.init(spec)
                generator.generateKey()
            }
            ks.containsAlias(KEYSTORE_ALIAS)
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun getSigningCertSha256Short(context: Context): String? {
        return runCatching {
            val pm = context.packageManager
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signers = info.signingInfo?.apkContentsSigners ?: return@runCatching null
                signers.firstOrNull()?.toByteArray()
            } else {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return@runCatching null
            val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
            digest.take(6).joinToString(":") { "%02X".format(it) }
        }.getOrNull()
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
            appLockEnabled = isAppLockEnabled(context),
            deviceLockConfigured = isDeviceLockConfigured(context),
            keystoreAvailable = isAndroidKeystoreHealthy(),
            signingCertSha256Short = getSigningCertSha256Short(context),
            isDebuggableBuild = isDebuggable,
            hasRootIndicators = detectRootIndicators(),
            isEmulator = isProbablyEmulator()
        )
    }
}
