/*
 * Copyright (c) PR SRY — Hikary FPS. All rights reserved.
 * Proprietary application protected by creator copyright.
 * Contact: https://www.facebook.com/profile.php?id=61597578556501
 */
package com.example.browser

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Verifies administrator access to the Scripts console without embedding any plaintext password.
 * Uses PBKDF2-HMAC-SHA256 (10,000 iterations, random 128-bit salt) with constant-time comparison.
 */
object AdminSecurity {
    private const val SALT_B64 = "KIuamdZImJdcMIq/DSq5sg=="
    private const val EXPECTED_HASH_B64 = "qGYR0u24wUrGC+39maGtCIUmXQwOELXoGXaqLNSmp3M="
    private const val ITERATIONS = 10_000
    private const val KEY_BITS = 256
    const val MAX_ATTEMPTS_BEFORE_LOCK = 5
    const val LOCKOUT_DURATION_MS = 15_000L

    fun verifyPassword(candidate: String): Boolean {
        if (candidate.isEmpty()) return false
        return try {
            val salt = Base64.getDecoder().decode(SALT_B64)
            val expected = Base64.getDecoder().decode(EXPECTED_HASH_B64)
            val spec = PBEKeySpec(candidate.toCharArray(), salt, ITERATIONS, KEY_BITS)
            val derived = try {
                val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                factory.generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
            MessageDigest.isEqual(derived, expected)
        } catch (_: Exception) {
            false
        }
    }
}
