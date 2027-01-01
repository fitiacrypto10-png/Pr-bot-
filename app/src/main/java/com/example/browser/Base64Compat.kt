package com.example.browser

/**
 * Pure-Kotlin standard Base64 decoder compatible with Android API 24+ (where java.util.Base64
 * is unavailable without desugaring) and plain JVM unit tests (where android.util.Base64 is stubbed).
 */
internal object Base64Compat {
    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in 'A'..'Z') this[i.code] = i - 'A'
        for (i in 'a'..'z') this[i.code] = i - 'a' + 26
        for (i in '0'..'9') this[i.code] = i - '0' + 52
        this['+'.code] = 62
        this['/'.code] = 63
    }

    fun decode(input: String): ByteArray {
        val cleaned = buildString(input.length) {
            for (ch in input) {
                if (ch != '\n' && ch != '\r' && ch != ' ' && ch != '\t') {
                    append(ch)
                }
            }
        }
        if (cleaned.isEmpty()) return ByteArray(0)
        val out = ByteArray((cleaned.length * 3) / 4)
        var outLen = 0
        var buffer = 0
        var bitsCollected = 0

        for (ch in cleaned) {
            if (ch == '=') break
            val code = ch.code
            val value = if (code < 128) DECODE_TABLE[code] else -1
            if (value < 0) {
                throw IllegalArgumentException("Invalid Base64 character: $ch")
            }
            buffer = (buffer shl 6) or value
            bitsCollected += 6
            if (bitsCollected >= 8) {
                bitsCollected -= 8
                out[outLen++] = ((buffer ushr bitsCollected) and 0xFF).toByte()
            }
        }
        return if (outLen == out.size) out else out.copyOf(outLen)
    }
}
