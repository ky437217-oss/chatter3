package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneUtilsTest {

    @Test
    fun normalizePhoneDigits_acceptsValidFormattedNumbersAndRejectsShortOrEmpty() {
        assertEquals("919876543210", PhoneUtils.normalizePhoneDigits("+91 98765-43210"))
        assertEquals("15551234567", PhoneUtils.normalizePhoneDigits("+1 (555) 123-4567"))
        assertNull(PhoneUtils.normalizePhoneDigits("12345"))
        assertNull(PhoneUtils.normalizePhoneDigits("   "))
        assertNull(PhoneUtils.normalizePhoneDigits("abc-def"))
    }

    @Test
    fun toDialUriString_buildsSafeTelUri() {
        assertEquals("tel:+919876543210", PhoneUtils.toDialUriString("+91 98765 43210"))
        assertNull(PhoneUtils.toDialUriString("123"))
        assertNull(PhoneUtils.toDialUriString("javascript:alert(1)"))
    }
}
