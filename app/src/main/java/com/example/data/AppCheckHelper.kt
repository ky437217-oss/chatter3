package com.example.data

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val META_PREFS_NAME = "chatter_appcheck_meta"
private const val META_DEBUG_TOKEN_INJECTED = "debug_token_injected"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val RECAPTCHA_PENDING_PLACEHOLDER = "recaptcha-site-key-pending-publish"

enum class AppCheckProviderMode {
    DEBUG_INJECTED,
    DEBUG_SAVED,
    DEBUG_FALLBACK,
    RECAPTCHA
}

object AppCheckState {
    @Volatile
    var activeProviderName: String = "Uninitialized"
        internal set

    @Volatile
    var lastInitError: String? = null
        internal set
}

internal fun resolveAppCheckProviderMode(
    isDebugBuild: Boolean,
    hasIntentDebugToken: Boolean,
    hasSavedInjectedDebugToken: Boolean,
    hasValidRecaptchaSiteKey: Boolean
): AppCheckProviderMode {
    if (!isDebugBuild) return AppCheckProviderMode.RECAPTCHA
    return when {
        hasIntentDebugToken -> AppCheckProviderMode.DEBUG_INJECTED
        hasSavedInjectedDebugToken -> AppCheckProviderMode.DEBUG_SAVED
        hasValidRecaptchaSiteKey -> AppCheckProviderMode.RECAPTCHA
        else -> AppCheckProviderMode.DEBUG_FALLBACK
    }
}

fun hasInjectedDebugToken(intent: Intent?): Boolean =
    !intent?.getStringExtra(DEBUG_TOKEN_EXTRA).isNullOrBlank()

private fun resolveValidRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    val siteKey = context.getString(resId).trim()
    return siteKey.takeIf { it.isNotEmpty() && it != RECAPTCHA_PENDING_PLACEHOLDER }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val siteKey = resolveValidRecaptchaSiteKey(context)
        val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.takeIf { it.isNotBlank() }
        val metaPrefs = context.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugPrefs = if (BuildConfig.DEBUG) {
            context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
        } else null
        val hasSavedInjectedToken = if (BuildConfig.DEBUG && debugPrefs != null) {
            val metaMarkedInjected = metaPrefs.getBoolean(META_DEBUG_TOKEN_INJECTED, false)
            val hasPersistedDebugSecret = !debugPrefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()
            if (metaMarkedInjected && !hasPersistedDebugSecret && debugToken == null) {
                metaPrefs.edit().putBoolean(META_DEBUG_TOKEN_INJECTED, false).commit()
                Log.w(TAG, "Cleared stale debug_token_injected flag because debug secret store was empty.")
            }
            metaMarkedInjected && hasPersistedDebugSecret
        } else {
            false
        }

        val mode = resolveAppCheckProviderMode(
            isDebugBuild = BuildConfig.DEBUG,
            hasIntentDebugToken = debugToken != null,
            hasSavedInjectedDebugToken = hasSavedInjectedToken,
            hasValidRecaptchaSiteKey = siteKey != null
        )

        when (mode) {
            AppCheckProviderMode.DEBUG_INJECTED -> {
                // Synchronous commit() is required so the secret is stored before
                // DebugAppCheckProviderFactory reads it.
                debugPrefs?.edit()
                    ?.putString(DEBUG_SECRET_KEY, debugToken)
                    ?.commit()
                metaPrefs.edit()
                    .putBoolean(META_DEBUG_TOKEN_INJECTED, true)
                    .commit()
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckState.activeProviderName = "Debug Provider (injected token)"
                AppCheckState.lastInitError = null
                Log.d(TAG, "App Check debug secret configured; DebugAppCheckProviderFactory installed.")
            }

            AppCheckProviderMode.DEBUG_SAVED -> {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckState.activeProviderName = "Debug Provider (saved token)"
                AppCheckState.lastInitError = null
                Log.d(TAG, "Reusing saved injected debug token; DebugAppCheckProviderFactory installed.")
            }

            AppCheckProviderMode.RECAPTCHA -> {
                if (siteKey != null) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    AppCheckState.activeProviderName = "reCAPTCHA Enterprise"
                    AppCheckState.lastInitError = null
                    Log.d(
                        TAG,
                        "RecaptchaAppCheckProviderFactory installed (debug=${BuildConfig.DEBUG}, pkg=${context.packageName})."
                    )
                } else {
                    val msg = "recaptcha_site_key missing, blank, or pending placeholder."
                    AppCheckState.activeProviderName = "Unavailable"
                    AppCheckState.lastInitError = msg
                    Log.e(TAG, msg)
                }
            }

            AppCheckProviderMode.DEBUG_FALLBACK -> {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckState.activeProviderName = "Debug Provider (device token)"
                AppCheckState.lastInitError = "No injected debug token found in launch intent."
                Log.w(TAG, "No debug token found in Intent extra; installed DebugAppCheckProviderFactory.")
            }
        }
    } catch (e: Exception) {
        AppCheckState.lastInitError = e.localizedMessage ?: e.javaClass.simpleName
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
