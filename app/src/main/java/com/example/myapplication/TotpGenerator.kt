package com.example.myapplication

import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

object TotpGenerator {
    private const val ALGORITHM = "HmacSHA1"

    fun generateTotp(secret: String, interval: Long = 30, digits: Int = 6): String {
        val key = decodeBase32(secret.uppercase())
        val counter = System.currentTimeMillis() / 1000 / interval
        val data = ByteBuffer.allocate(8).putLong(counter).array()

        val mac = Mac.getInstance(ALGORITHM)
        mac.init(SecretKeySpec(key, ALGORITHM))
        val hash = mac.doFinal(data)

        val offset = hash[hash.size - 1].toInt() and 0xf
        val binary = ((hash[offset].toInt() and 0x7f shl 24)
                or (hash[offset + 1].toInt() and 0xff shl 16)
                or (hash[offset + 2].toInt() and 0xff shl 8)
                or (hash[offset + 3].toInt() and 0xff))

        val otp = binary % 10.0.pow(digits.toDouble()).toInt()
        return otp.toString().padStart(digits, '0')
    }

    private fun decodeBase32(base32: String): ByteArray {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val cleanBase32 = base32.replace(" ", "").replace("-", "")
        var bits = 0
        var value = 0
        val out = mutableListOf<Byte>()

        for (char in cleanBase32) {
            val index = alphabet.indexOf(char)
            if (index == -1) continue
            value = (value shl 5) or index
            bits += 5
            if (bits >= 8) {
                out.add(((value shr (bits - 8)) and 0xff).toByte())
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}
