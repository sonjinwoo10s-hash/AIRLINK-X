package com.example.airlinkx

import com.example.airlinkx.connect.QrCodeEngine
import com.example.airlinkx.core.security.SecurityManager
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayInputStream

class SecurityAndTransferUnitTest {

    @Test
    fun `pairing session expires and rate limits after 5 invalid attempts`() {
        var session = SecurityManager.generatePairingSession("192.168.1.25", 9443, "MatePad", nowMs = 1000L, ttlMs = 5000L)

        // Valid pin works before expiry
        val (ok, _) = SecurityManager.validatePairingAttempt(session, session.pinCode, nowMs = 2000L)
        assertThat(ok).isEqualTo(SecurityManager.PairingValidationResult.Valid)

        // Expired after TTL
        val (exp, _) = SecurityManager.validatePairingAttempt(session, session.pinCode, nowMs = 7000L)
        assertThat(exp).isEqualTo(SecurityManager.PairingValidationResult.Expired)

        // 5 failed attempts lock session
        repeat(5) {
            val (res, updated) = SecurityManager.validatePairingAttempt(session, "000000", nowMs = 2000L)
            assertThat(res).isInstanceOf(SecurityManager.PairingValidationResult.InvalidCredential::class.java)
            session = updated
        }
        val (locked, _) = SecurityManager.validatePairingAttempt(session, session.pinCode, nowMs = 2000L)
        assertThat(locked).isEqualTo(SecurityManager.PairingValidationResult.RateLimited)
    }

    @Test
    fun `aes gcm session encryption roundtrip and sha256 verification`() {
        val key = SecurityManager.deriveSessionAesKey("ephemeral-secret-token")
        val payload = "AirLink X chunk payload 12345".toByteArray()
        val encrypted = SecurityManager.encryptAesGcm(payload, key)
        val decrypted = SecurityManager.decryptAesGcm(encrypted, key)

        assertThat(decrypted).isEqualTo(payload)
        assertThat(SecurityManager.sha256(payload)).isEqualTo(SecurityManager.sha256(ByteArrayInputStream(payload)))

        // Empty EOF sentinel frame roundtrip
        val eofEnc = SecurityManager.encryptAesGcm(ByteArray(0), key)
        val eofDec = SecurityManager.decryptAesGcm(eofEnc, key)
        assertThat(eofDec).isEmpty()
    }

    @Test
    fun `chunked file protocol writes and reads encrypted multi-chunk frames and EOF sentinel`() {
        val key = SecurityManager.deriveSessionAesKey("frame-test-token")
        val chunk1 = ByteArray(1024) { (it % 127).toByte() }
        val chunk2 = ByteArray(512) { ((it + 31) % 127).toByte() }

        val baos = java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(baos).use { out ->
            com.example.airlinkx.transfer.ChunkedFileProtocol.writeEncryptedFrame(out, chunk1, key)
            com.example.airlinkx.transfer.ChunkedFileProtocol.writeEncryptedFrame(out, chunk2, key)
            com.example.airlinkx.transfer.ChunkedFileProtocol.writeEncryptedFrame(out, ByteArray(0), key)
        }

        java.io.DataInputStream(ByteArrayInputStream(baos.toByteArray())).use { input ->
            assertThat(com.example.airlinkx.transfer.ChunkedFileProtocol.readEncryptedFrame(input, key)).isEqualTo(chunk1)
            assertThat(com.example.airlinkx.transfer.ChunkedFileProtocol.readEncryptedFrame(input, key)).isEqualTo(chunk2)
            assertThat(com.example.airlinkx.transfer.ChunkedFileProtocol.readEncryptedFrame(input, key)).isEmpty()
        }
    }

    @Test
    fun `filename sanitization neutralizes path traversal`() {
        val clean = SecurityManager.sanitizeFileName("../../etc/passwd")
        assertThat(clean).doesNotContain("..")
        assertThat(clean).doesNotContain("/")
        assertThat(clean).isEqualTo("passwd")
    }

    @Test
    fun `qr payload encodes and decodes cleanly`() {
        val session = SecurityManager.generatePairingSession("192.168.1.99", 5544, "Huawei MatePad 11.5")
        val encoded = QrCodeEngine.encodePayload(session)
        val decoded = QrCodeEngine.decodePayload(encoded).getOrThrow()

        assertThat(decoded.hostIp).isEqualTo("192.168.1.99")
        assertThat(decoded.port).isEqualTo(5544)
        assertThat(decoded.token).isEqualTo(session.token)
    }
}
