package com.example.data

import java.util.ArrayDeque

/**
 * Client-side defense-in-depth guards for rate limiting, safe URI handling,
 * and input sanitization. Server-side enforcement stays in Firestore Rules,
 * Firebase App Check, and Google Cloud edge protections.
 */
object SecurityGuard {

    enum class Action(
        val label: String,
        val maxRequests: Int,
        val windowMs: Long
    ) {
        SEND_MESSAGE("sending messages", maxRequests = 12, windowMs = 10_000L),
        POST_STATUS("posting statuses", maxRequests = 3, windowMs = 60_000L),
        CREATE_GROUP("creating groups", maxRequests = 3, windowMs = 60_000L),
        AI_REQUEST("AI requests", maxRequests = 8, windowMs = 60_000L),
        PROFILE_UPDATE("profile updates", maxRequests = 5, windowMs = 30_000L),
        ADD_CONTACT("adding contacts", maxRequests = 10, windowMs = 60_000L),
        START_CALL("starting calls", maxRequests = 6, windowMs = 30_000L)
    }

    sealed class RateLimitResult {
        data object Allowed : RateLimitResult()
        data class Limited(val retryAfterSeconds: Int, val message: String) : RateLimitResult()
    }

    class SlidingWindowLimiter(
        private val clockMs: () -> Long = { System.currentTimeMillis() }
    ) {
        private val buckets = mutableMapOf<Action, ArrayDeque<Long>>()

        @Synchronized
        fun tryAcquire(action: Action): RateLimitResult {
            val now = clockMs()
            val windowStart = now - action.windowMs
            val queue = buckets.getOrPut(action) { ArrayDeque() }
            while (queue.isNotEmpty() && queue.first <= windowStart) {
                queue.removeFirst()
            }
            if (queue.size >= action.maxRequests) {
                val oldest = queue.first
                val waitMs = (oldest + action.windowMs - now).coerceAtLeast(1_000L)
                val waitSec = ((waitMs + 999L) / 1_000L).toInt()
                return RateLimitResult.Limited(
                    retryAfterSeconds = waitSec,
                    message = "Too many ${action.label}. Please wait ${waitSec}s and try again."
                )
            }
            queue.addLast(now)
            return RateLimitResult.Allowed
        }

        @Synchronized
        fun reset() {
            buckets.clear()
        }
    }

    val defaultLimiter = SlidingWindowLimiter()

    fun checkRateLimit(action: Action): RateLimitResult = defaultLimiter.tryAcquire(action)

    /**
     * Strips dangerous ASCII control characters (except newline and tab)
     * and normalizes length without mutating normal Unicode or emoji text.
     */
    fun sanitizeText(raw: String, maxLength: Int): String {
        if (maxLength <= 0 || raw.isEmpty()) return ""
        val builder = StringBuilder(minOf(raw.length, maxLength))
        for (ch in raw) {
            val isAllowedControl = ch == '\n' || ch == '\t'
            val isDisallowedControl = (ch.code in 0x00..0x1F && !isAllowedControl) || ch.code == 0x7F
            val isBidiOverride = ch.code in 0x202A..0x202E || ch.code in 0x2066..0x2069
            if (!isDisallowedControl && !isBidiOverride) {
                builder.append(ch)
                if (builder.length >= maxLength) break
            }
        }
        return builder.toString().trim()
    }

    /**
     * Permits only HTTPS, Android Content Provider, and bundled resource URIs.
     * Rejects cleartext HTTP, javascript:, data:, file://, and malformed schemes.
     */
    fun sanitizeUri(raw: String?, maxLength: Int = 500): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.length > maxLength) return null
        val lower = trimmed.lowercase()
        val allowed = lower.startsWith("https://") ||
            lower.startsWith("content://") ||
            lower.startsWith("android.resource://")
        return if (allowed) trimmed else null
    }
}
