package com.example.core

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Utilidad criptográfica PBKDF2-HMAC-SHA256 para validar contraseñas en modo local/offline
 * sin almacenar contraseñas en texto plano en código ni en SQLite.
 */
object PasswordHasher {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    // Hash PBKDF2-HMAC-SHA256 precalculado del administrador inicial (sin texto plano en el código).
    const val INITIAL_ADMIN_UID = "admin_yandry"
    const val INITIAL_ADMIN_USERNAME = "yandry"
    const val INITIAL_ADMIN_NOMBRE_VISIBLE = "Yandry"
    const val INITIAL_ADMIN_SALT_HEX = "434aff72faaba16742319b3127ad7ccd"
    const val INITIAL_ADMIN_HASH_HEX = "b08dcac260794a8fd80976ba422e398f5dc733c19a56c0e2a1260168f7fa8134"

    private val secureRandom = SecureRandom()

    fun generarHash(password: String): Pair<String, String> {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val hash = derivarClave(password, salt)
        return salt.toHex() to hash.toHex()
    }

    fun verificar(password: String, saltHex: String?, hashHex: String?): Boolean {
        if (saltHex.isNullOrBlank() || hashHex.isNullOrBlank()) return false
        val salt = hexToBytes(saltHex) ?: return false
        val expectedHash = hexToBytes(hashHex) ?: return false
        val actualHash = derivarClave(password, salt)
        return MessageDigest.isEqual(actualHash, expectedHash)
    }

    private fun derivarClave(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return runCatching {
            ByteArray(hex.length / 2) { index ->
                hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }
}
