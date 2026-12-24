package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAndAiTest {

    @Test
    fun notificationPreferences_haveSensibleDefaults() {
        val prefs = NotificationPreferences()
        assertTrue(prefs.messagesEnabled)
        assertTrue(prefs.callsEnabled)
        assertTrue(prefs.aiEnabled)
        assertTrue(prefs.statusEnabled)
        assertFalse(prefs.hidePreviews)
    }

    @Test
    fun notificationIds_stayDistinctByType() {
        val convId = ChatterNotificationManager.notificationIdForConversation("room_1")
        val callId = ChatterNotificationManager.notificationIdForCall("room_1")
        assertNotEquals(convId, callId)
        assertTrue(convId >= 10_000)
        assertTrue(callId >= 50_000)
    }

    @Test
    fun formatAiError_explainsAppCheck403Clearly() {
        val msg = ChatterAiService.formatAiError(
            IllegalStateException("HTTP 403 App Check token rejected"),
            "fallback"
        )
        assertTrue(msg.contains("App Check"))
        assertTrue(msg.contains("403"))
    }

    @Test
    fun formatAiError_explainsQuotaLimit() {
        val msg = ChatterAiService.formatAiError(
            IllegalStateException("429 quota exceeded"),
            "fallback"
        )
        assertTrue(msg.contains("Retry"))
    }

    @Test
    fun formatAiError_usesFallbackWhenBlank() {
        val msg = ChatterAiService.formatAiError(IllegalStateException(""), "fallback msg")
        assertEquals("fallback msg", msg)
    }

    @Test
    fun resolveAppCheckProviderMode_handlesAllBuildAndLaunchCases() {
        // AI Studio preview cold launch with injected debug token always uses debug provider
        assertEquals(
            AppCheckProviderMode.DEBUG_INJECTED,
            resolveAppCheckProviderMode(
                isDebugBuild = true,
                hasIntentDebugToken = true,
                hasSavedInjectedDebugToken = false,
                hasValidRecaptchaSiteKey = true
            )
        )
        // AI Studio relaunch keeps saved injected debug token
        assertEquals(
            AppCheckProviderMode.DEBUG_SAVED,
            resolveAppCheckProviderMode(
                isDebugBuild = true,
                hasIntentDebugToken = false,
                hasSavedInjectedDebugToken = true,
                hasValidRecaptchaSiteKey = true
            )
        )
        // Real phone installing debug APK (no injected token) uses reCAPTCHA Enterprise
        assertEquals(
            AppCheckProviderMode.RECAPTCHA,
            resolveAppCheckProviderMode(
                isDebugBuild = true,
                hasIntentDebugToken = false,
                hasSavedInjectedDebugToken = false,
                hasValidRecaptchaSiteKey = true
            )
        )
        // Debug build without token or valid key falls back to Debug provider
        assertEquals(
            AppCheckProviderMode.DEBUG_FALLBACK,
            resolveAppCheckProviderMode(
                isDebugBuild = true,
                hasIntentDebugToken = false,
                hasSavedInjectedDebugToken = false,
                hasValidRecaptchaSiteKey = false
            )
        )
        // Release build always uses reCAPTCHA Enterprise
        assertEquals(
            AppCheckProviderMode.RECAPTCHA,
            resolveAppCheckProviderMode(
                isDebugBuild = false,
                hasIntentDebugToken = true,
                hasSavedInjectedDebugToken = true,
                hasValidRecaptchaSiteKey = true
            )
        )
    }
}
