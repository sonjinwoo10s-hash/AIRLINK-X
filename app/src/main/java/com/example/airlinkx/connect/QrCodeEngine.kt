package com.example.airlinkx.connect

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.example.airlinkx.core.domain.PairingSession
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class AirLinkQrPayload(
    val version: Int = 1,
    val sessionId: String,
    val deviceName: String,
    val hostIp: String,
    val port: Int,
    val token: String,
    val expiresAtMs: Long,
    val mode: String = "LAN"
)

object QrCodeEngine {

    private val json = Json { ignoreUnknownKeys = true }
    private const val QR_DARK_COLOR: Int = 0xFF060D1B.toInt()
    private const val QR_LIGHT_COLOR: Int = 0xFFFFFFFF.toInt()

    private val qrReaderLocal = object : ThreadLocal<QRCodeReader>() {
        override fun initialValue(): QRCodeReader = QRCodeReader()
    }

    private val yuvBufferLocal = ThreadLocal<ByteArray>()

    fun encodePayload(session: PairingSession, mode: String = "LAN"): String {
        val payload = AirLinkQrPayload(
            sessionId = session.sessionId,
            deviceName = session.deviceName,
            hostIp = session.hostIp,
            port = session.port,
            token = session.token,
            expiresAtMs = session.expiresAtMs,
            mode = mode
        )
        return json.encodeToString(payload)
    }

    fun decodePayload(rawText: String): Result<AirLinkQrPayload> = runCatching {
        val payload = json.decodeFromString<AirLinkQrPayload>(rawText.trim())
        require(payload.hostIp.isNotBlank() && payload.port in 1..65535 && payload.token.isNotBlank()) {
            "Malformed AirLink X pairing QR payload"
        }
        payload
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val writer = QRCodeWriter()
        val matrix = writer.encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val rowOffset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[rowOffset + x] = if (matrix[x, y]) QR_DARK_COLOR else QR_LIGHT_COLOR
            }
        }
        // RGB_565 uses 50% less RAM than ARGB_8888 for opaque QR codes and avoids per-pixel JNI calls
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        return bitmap
    }

    fun decodeFromImageProxy(image: ImageProxy): String? {
        return runCatching {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val needed = buffer.remaining()
            var data = yuvBufferLocal.get()
            if (data == null || data.size < needed) {
                data = ByteArray(needed)
                yuvBufferLocal.set(data)
            }
            buffer.get(data, 0, needed)
            val source = PlanarYUVLuminanceSource(
                data,
                plane.rowStride,
                image.height,
                0,
                0,
                image.width,
                image.height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val reader = qrReaderLocal.get()!!
            try {
                reader.decode(bitmap).text
            } finally {
                reader.reset()
            }
        }.getOrNull()
    }
}
