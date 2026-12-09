package com.example.airlinkx.transfer

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.airlinkx.core.security.SecurityManager
import kotlinx.serialization.Serializable
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import javax.crypto.SecretKey

@Serializable
data class TransferHandshake(
    val transferId: String,
    val token: String,
    val senderName: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String
)

@Serializable
data class TransferHandshakeAck(
    val accepted: Boolean,
    val resumeOffset: Long = 0L,
    val reason: String = ""
)

@Serializable
data class TransferVerifyResult(
    val verified: Boolean,
    val receiverSha256: String,
    val message: String
)

data class StagedLocalFile(
    val id: String,
    val uri: Uri?,
    val file: File?,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

object ChunkedFileProtocol {
    const val CHUNK_SIZE_BYTES = 256 * 1024 // 256 KB streaming chunks
    const val MAX_FRAME_BYTES = 2 * 1024 * 1024
    const val MAGIC_HEADER = 0x414C5831 // "ALX1"

    fun hasEnoughStorage(context: Context, requiredBytes: Long): Boolean {
        val stat = StatFs(context.filesDir.absolutePath)
        val buffer = 8L * 1024L * 1024L
        return stat.availableBytes > (requiredBytes + buffer)
    }

    fun stagingFileFor(context: Context, transferId: String): File {
        val dir = File(context.cacheDir, "transfer_staging").apply { mkdirs() }
        return File(dir, "${SecurityManager.sanitizeFileName(transferId)}.part")
    }

    fun receivedDir(context: Context): File = File(context.filesDir, "received").apply { mkdirs() }

    fun resolveUniqueDestination(context: Context, rawFileName: String, sha256: String): Pair<File, Boolean> {
        val dir = receivedDir(context)
        val clean = SecurityManager.sanitizeFileName(rawFileName)
        val candidate = File(dir, clean)
        if (candidate.exists()) {
            val existingHash = runCatching { SecurityManager.sha256(candidate) }.getOrNull()
            if (existingHash != null && existingHash.equals(sha256, ignoreCase = true)) {
                return candidate to true // Duplicate verified file
            }
            val dot = clean.lastIndexOf('.')
            val base = if (dot > 0) clean.substring(0, dot) else clean
            val ext = if (dot > 0) clean.substring(dot) else ""
            for (idx in 1..10_000) {
                val alt = File(dir, "${base}_($idx)$ext")
                if (!alt.exists()) return alt to false
            }
            return File(dir, "${base}_${System.currentTimeMillis()}$ext") to false
        }
        return candidate to false
    }

    fun inspectUri(context: Context, uri: Uri): StagedLocalFile {
        var name = "shared_file_${System.currentTimeMillis()}"
        var size = 0L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        return StagedLocalFile(
            id = "uri_${uri.hashCode()}_${System.currentTimeMillis()}",
            uri = uri,
            file = null,
            fileName = SecurityManager.sanitizeFileName(name),
            mimeType = mime,
            sizeBytes = size
        )
    }

    fun computeSha256ForLocal(context: Context, staged: StagedLocalFile): String {
        staged.file?.let { return SecurityManager.sha256(it) }
        val uri = staged.uri ?: error("No file or uri provided")
        return context.contentResolver.openInputStream(uri)?.buffered()?.use {
            SecurityManager.sha256(it)
        } ?: error("Cannot open input stream for $uri")
    }

    fun writeEncryptedFrame(
        out: DataOutputStream,
        payload: ByteArray,
        key: SecretKey,
        flush: Boolean = true
    ) {
        writeEncryptedFrame(out, payload, payload.size, key, flush)
    }

    fun writeEncryptedFrame(
        out: DataOutputStream,
        payload: ByteArray,
        length: Int,
        key: SecretKey,
        flush: Boolean = true
    ) {
        val encrypted = SecurityManager.encryptAesGcm(payload, length, key)
        require(encrypted.size <= MAX_FRAME_BYTES) { "Frame exceeds safety limit" }
        out.writeInt(MAGIC_HEADER)
        out.writeInt(encrypted.size)
        out.write(encrypted)
        if (flush) out.flush()
    }

    fun readEncryptedFrame(input: DataInputStream, key: SecretKey): ByteArray {
        val magic = input.readInt()
        require(magic == MAGIC_HEADER) { "Invalid AirLink X frame header" }
        val len = input.readInt()
        require(len in 17..MAX_FRAME_BYTES) { "Invalid frame length: $len" }
        val buf = ByteArray(len)
        input.readFully(buf)
        return SecurityManager.decryptAesGcm(buf, key)
    }

    /**
     * Sequential buffered reader that opens the backing [File] or SAF [Uri] once and reads
     * chunks sequentially into a caller-supplied buffer (O(N) instead of re-opening and skipping
     * from offset 0 on every chunk).
     */
    class SequentialChunkReader(
        context: Context,
        staged: StagedLocalFile,
        startOffset: Long
    ) : Closeable {
        private val raf: RandomAccessFile?
        private val stream: InputStream?

        init {
            if (staged.file != null) {
                raf = RandomAccessFile(staged.file, "r").apply {
                    if (startOffset > 0L) seek(startOffset)
                }
                stream = null
            } else {
                raf = null
                val raw = staged.uri?.let { context.contentResolver.openInputStream(it) }
                stream = raw?.let { BufferedInputStream(it, 65536) }
                if (stream != null && startOffset > 0L) {
                    var skipped = 0L
                    while (skipped < startOffset) {
                        val s = stream.skip(startOffset - skipped)
                        if (s <= 0L) {
                            if (stream.read() == -1) break
                            skipped++
                        } else {
                            skipped += s
                        }
                    }
                }
            }
        }

        fun readNext(buffer: ByteArray): Int {
            raf?.let { f ->
                var total = 0
                while (total < buffer.size) {
                    val r = f.read(buffer, total, buffer.size - total)
                    if (r <= 0) break
                    total += r
                }
                return total
            }
            val s = stream ?: return 0
            var total = 0
            while (total < buffer.size) {
                val r = s.read(buffer, total, buffer.size - total)
                if (r <= 0) break
                total += r
            }
            return total
        }

        override fun close() {
            runCatching { raf?.close() }
            runCatching { stream?.close() }
        }
    }

    /**
     * Random-access helper kept for single-chunk lookups; prefer [SequentialChunkReader] for streaming.
     */
    fun readChunkAt(
        context: Context,
        staged: StagedLocalFile,
        offset: Long,
        maxBytes: Int = CHUNK_SIZE_BYTES
    ): ByteArray {
        staged.file?.let { f ->
            RandomAccessFile(f, "r").use { raf ->
                raf.seek(offset)
                val remaining = (raf.length() - offset).coerceAtMost(maxBytes.toLong()).toInt()
                if (remaining <= 0) return ByteArray(0)
                val buf = ByteArray(remaining)
                raf.readFully(buf)
                return buf
            }
        }
        val uri = staged.uri ?: return ByteArray(0)
        context.contentResolver.openInputStream(uri)?.use { stream ->
            var skipped = 0L
            while (skipped < offset) {
                val s = stream.skip(offset - skipped)
                if (s <= 0) {
                    if (stream.read() == -1) return ByteArray(0)
                    skipped++
                } else {
                    skipped += s
                }
            }
            val buf = ByteArray(maxBytes)
            var totalRead = 0
            while (totalRead < maxBytes) {
                val r = stream.read(buf, totalRead, maxBytes - totalRead)
                if (r <= 0) break
                totalRead += r
            }
            return if (totalRead == buf.size) buf else buf.copyOf(totalRead)
        }
        return ByteArray(0)
    }
}
