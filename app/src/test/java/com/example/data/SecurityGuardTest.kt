package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityGuardTest {

    @Test
    fun slidingWindowLimiter_blocksAfterBurstAndAllowsAfterWindowExpires() {
        var now = 1_000L
        val limiter = SecurityGuard.SlidingWindowLimiter(clockMs = { now })

        repeat(SecurityGuard.Action.POST_STATUS.maxRequests) {
            assertEquals(
                SecurityGuard.RateLimitResult.Allowed,
                limiter.tryAcquire(SecurityGuard.Action.POST_STATUS)
            )
            now += 1_000L
        }

        val blocked = limiter.tryAcquire(SecurityGuard.Action.POST_STATUS)
        assertTrue(blocked is SecurityGuard.RateLimitResult.Limited)

        // Advance past the 60s window
        now += SecurityGuard.Action.POST_STATUS.windowMs + 1_000L
        assertEquals(
            SecurityGuard.RateLimitResult.Allowed,
            limiter.tryAcquire(SecurityGuard.Action.POST_STATUS)
        )
    }

    @Test
    fun sanitizeUri_permitsOnlySafeSchemes() {
        assertEquals(
            "https://example.com/photo.jpg",
            SecurityGuard.sanitizeUri("https://example.com/photo.jpg")
        )
        assertEquals(
            "content://media/picker/0/123",
            SecurityGuard.sanitizeUri("content://media/picker/0/123")
        )
        assertEquals(
            "android.resource://com.aistudio.chatter.kqvrmx/drawable/img",
            SecurityGuard.sanitizeUri("android.resource://com.aistudio.chatter.kqvrmx/drawable/img")
        )
        assertNull(SecurityGuard.sanitizeUri("http://insecure.example.com/a.jpg"))
        assertNull(SecurityGuard.sanitizeUri("javascript:alert(1)"))
        assertNull(SecurityGuard.sanitizeUri("data:text/html,<script>alert(1)</script>"))
        assertNull(SecurityGuard.sanitizeUri("file:///data/data/com.example/secret"))
        assertNull(SecurityGuard.sanitizeUri("   "))
    }

    @Test
    fun sanitizeText_stripsControlAndBidiCharactersAndCapsLength() {
        val raw = "  Hello\u0000\u202E World\nNext\tLine  "
        assertEquals("Hello World\nNext\tLine", SecurityGuard.sanitizeText(raw, 100))
        assertEquals("Hello", SecurityGuard.sanitizeText("HelloWorld", 5))
    }
}
