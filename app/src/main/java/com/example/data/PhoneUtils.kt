package com.example.data

object PhoneUtils {
    /**
     * Normalizes a phone number into a canonical digits-only lookup key (7..15 digits).
     * Returns null if input does not look like a valid phone number.
     */
    fun normalizePhoneDigits(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.filter { it.isDigit() }
        if (digits.length < 7 || digits.length > 15) return null
        return digits
    }

    /**
     * Formats a user-entered phone string safely for display and tel: URIs.
     */
    fun formatPhoneForDisplay(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        return cleaned.filter { it.isDigit() || it in setOf('+', '-', ' ', '(', ')') }.take(30).trim()
    }

    fun toDialUriString(raw: String?): String? {
        val cleaned = raw?.filter { it.isDigit() || it == '+' }.orEmpty()
        val digitCount = cleaned.count { it.isDigit() }
        if (digitCount < 7 || digitCount > 15) return null
        return "tel:$cleaned"
    }
}
