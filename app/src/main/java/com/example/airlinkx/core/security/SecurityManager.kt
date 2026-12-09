package com.example.airlinkx.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.airlinkx.core.domain.PairingSession
import java.io.File
import java.io.InputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Provides cryptographic integrity, Android Keystore local secret wrapping,
 * AES-256-GCM transport frame encryption, pairing token lifecycle, and path sanitization.
 */
object SecurityManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val LOCAL_KEY_ALIAS = "airlinkx_local_master_key"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val PAIRING_TTL_MS = 5 * 60 * 1000L
    private const val MAX_PAIRING_ATTEMPTS = 5
    private const val BASE64_URL_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )

    private val secureRandom = SecureRandom()

    private val aesGcmCipherLocal = object : ThreadLocal<Cipher>() {
        override fun initialValue(): Cipher = Cipher.getInstance("AES/GCM/NoPadding")
    }

    private val sha256DigestLocal = object : ThreadLocal<MessageDigest>() {
        override fun initialValue(): MessageDigest = MessageDigest.getInstance("SHA-256")
    }

    fun generatePairingSession(
        hostIp: String,
        port: Int,
        deviceName: String,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = PAIRING_TTL_MS
    ): PairingSession {
        val pin = (100000 + secureRandom.nextInt(900000)).toString()
        val tokenBytes = ByteArray(32)
        secureRandom.nextBytes(tokenBytes)
        val token = encodeBase64UrlNoPadding(tokenBytes)
        val sessionIdBytes = ByteArray(12)
        secureRandom.nextBytes(sessionIdBytes)
        val sessionId = encodeBase64UrlNoPadding(sessionIdBytes)
        return PairingSession(
            sessionId = sessionId,
            pinCode = pin,
            token = token,
            hostIp = hostIp,
            port = port,
            createdAtMs = nowMs,
            expiresAtMs = nowMs + ttlMs,
            deviceName = deviceName,
            failedAttempts = 0
        )
    }

    sealed class PairingValidationResult {
        data object Valid : PairingValidationResult()
        data object Expired : PairingValidationResult()
        data object RateLimited : PairingValidationResult()
        data class InvalidCredential(val remainingAttempts: Int) : PairingValidationResult()
    }

    fun validatePairingAttempt(
        session: PairingSession,
        providedTokenOrPin: String,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<PairingValidationResult, PairingSession> {
        if (session.failedAttempts >= MAX_PAIRING_ATTEMPTS) {
            return PairingValidationResult.RateLimited to session
        }
        if (session.isExpired(nowMs)) {
            return PairingValidationResult.Expired to session
        }
        val cleanInput = providedTokenOrPin.trim()
        val matches = constantTimeEquals(cleanInput, session.token) ||
            constantTimeEquals(cleanInput, session.pinCode)
        return if (matches) {
            PairingValidationResult.Valid to session
        } else {
            val updated = session.copy(failedAttempts = session.failedAttempts + 1)
            val remaining = (MAX_PAIRING_ATTEMPTS - updated.failedAttempts).coerceAtLeast(0)
            PairingValidationResult.InvalidCredential(remaining) to updated
        }
    }

    fun deriveSessionAesKey(sharedToken: String): SecretKey {
        val digest = sha256DigestLocal.get()!!.apply { reset() }
        val keyBytes = digest.digest("AIRLINK_X_SESSION_V1:$sharedToken".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encryptAesGcm(plaintext: ByteArray, key: SecretKey): ByteArray =
        encryptAesGcm(plaintext, plaintext.size, key)

    fun encryptAesGcm(plaintext: ByteArray, length: Int, key: SecretKey): ByteArray {
        val cipher = aesGcmCipherLocal.get()!!
        val out = ByteArray(GCM_IV_BYTES + length + 16)
        // Generate 12-byte IV directly into the start of the output buffer
        var r = secureRandom.nextLong()
        for (i in 0 until 8) {
            out[i] = (r and 0xFFL).toByte()
            r = r ushr 8
        }
        var r2 = secureRandom.nextInt()
        for (i in 8 until GCM_IV_BYTES) {
            out[i] = (r2 and 0xFF).toByte()
            r2 = r2 ushr 8
        }
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, out, 0, GCM_IV_BYTES))
        val written = cipher.doFinal(plaintext, 0, length, out, GCM_IV_BYTES)
        val total = GCM_IV_BYTES + written
        return if (total == out.size) out else out.copyOf(total)
    }

    fun decryptAesGcm(ivAndCiphertext: ByteArray, key: SecretKey): ByteArray {
        require(ivAndCiphertext.size >= GCM_IV_BYTES + 16) { "Ciphertext frame too short" }
        val cipher = aesGcmCipherLocal.get()!!
        cipher.init(
            Cipher.DECRYPT_MODE,
            key,
            GCMParameterSpec(GCM_TAG_BITS, ivAndCiphertext, 0, GCM_IV_BYTES)
        )
        return cipher.doFinal(
            ivAndCiphertext,
            GCM_IV_BYTES,
            ivAndCiphertext.size - GCM_IV_BYTES
        )
    }

    fun encryptWithAndroidKeystore(plaintext: ByteArray): ByteArray? {
        return runCatching {
            val key = getOrCreateKeystoreSecretKey()
            encryptAesGcm(plaintext, key)
        }.getOrNull()
    }

    fun decryptWithAndroidKeystore(ivAndCiphertext: ByteArray): ByteArray? {
        return runCatching {
            val key = getOrCreateKeystoreSecretKey()
            decryptAesGcm(ivAndCiphertext, key)
        }.getOrNull()
    }

    private fun getOrCreateKeystoreSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(LOCAL_KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            LOCAL_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    fun sha256(bytes: ByteArray): String {
        val digest = sha256DigestLocal.get()!!.apply { reset() }
        return toHexLower(digest.digest(bytes))
    }

    fun sha256(input: InputStream, bufferSize: Int = 65536): String {
        val digest = sha256DigestLocal.get()!!.apply { reset() }
        val buffer = ByteArray(bufferSize)
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            if (read > 0) digest.update(buffer, 0, read)
        }
        return toHexLower(digest.digest())
    }

    fun sha256(file: File): String = file.inputStream().buffered().use { sha256(it) }

    private fun toHexLower(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }

    fun sanitizeFileName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F<>:\"|?*]"), "_")
            .trim()
        return when {
            base.isEmpty() || base == "." || base == ".." -> "airlink_file_${System.currentTimeMillis()}"
            base.length > 180 -> base.take(180)
            else -> base
        }
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        val ba = a.toByteArray(Charsets.UTF_8)
        val bb = b.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(ba, bb)
    }

    fun encodeBase64UrlNoPadding(data: ByteArray): String {
        val out = StringBuilder((data.size * 4 + 2) / 3)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            out.append(BASE64_URL_ALPHABET[b0 ushr 2])
            out.append(BASE64_URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) {
                out.append(BASE64_URL_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            }
            if (hasB2) {
                out.append(BASE64_URL_ALPHABET[b2 and 0x3F])
            }
            i += 3
        }
        return out.toString()
    }
}
