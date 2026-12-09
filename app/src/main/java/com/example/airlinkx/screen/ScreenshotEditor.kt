package com.example.airlinkx.screen

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import androidx.core.content.FileProvider
import java.io.File

data class AnnotationStroke(
    val normalizedPoints: List<Pair<Float, Float>>,
    val colorArgb: Int = 0xFF22D3EE.toInt(),
    val strokeWidth: Float = 8f
)

object ScreenshotEditor {

    private val previewCache: LruCache<String, Bitmap> by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L)
            .toInt()
            .coerceIn(4 * 1024, 16 * 1024)
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    fun decodeSampledPreview(file: File, maxDimensionPx: Int = 1080): Bitmap? {
        if (!file.exists()) return null
        val cacheKey = "${file.absolutePath}:${file.lastModified()}:$maxDimensionPx"
        previewCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while ((bounds.outWidth / sampleSize) > maxDimensionPx ||
            (bounds.outHeight / sampleSize) > maxDimensionPx
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        if (bmp != null) {
            previewCache.put(cacheKey, bmp)
        }
        return bmp
    }

    fun invalidatePreviewCache() {
        previewCache.evictAll()
    }

    fun rotate90(file: File): Result<File> = runCatching {
        val src = BitmapFactory.decodeFile(file.absolutePath) ?: error("Unable to decode image")
        val matrix = Matrix().apply { postRotate(90f) }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        src.recycle()
        file.outputStream().buffered(32768).use { rotated.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rotated.recycle()
        invalidatePreviewCache()
        file
    }

    fun cropCenterFraction(file: File, leftFrac: Float, topFrac: Float, rightFrac: Float, bottomFrac: Float): Result<File> = runCatching {
        val src = BitmapFactory.decodeFile(file.absolutePath) ?: error("Unable to decode image")
        val x = (src.width * leftFrac.coerceIn(0f, 0.8f)).toInt()
        val y = (src.height * topFrac.coerceIn(0f, 0.8f)).toInt()
        val w = (src.width * (rightFrac - leftFrac).coerceIn(0.15f, 1f)).toInt().coerceAtMost(src.width - x)
        val h = (src.height * (bottomFrac - topFrac).coerceIn(0.15f, 1f)).toInt().coerceAtMost(src.height - y)
        val cropped = Bitmap.createBitmap(src, x, y, w.coerceAtLeast(1), h.coerceAtLeast(1))
        src.recycle()
        file.outputStream().buffered(32768).use { cropped.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cropped.recycle()
        invalidatePreviewCache()
        file
    }

    fun applyAnnotations(file: File, strokes: List<AnnotationStroke>): Result<File> = runCatching {
        if (strokes.isEmpty()) return@runCatching file
        val opts = BitmapFactory.Options().apply { inMutable = true }
        val src = BitmapFactory.decodeFile(file.absolutePath, opts) ?: error("Unable to decode image")
        val mutable = if (src.isMutable) {
            src
        } else {
            src.copy(Bitmap.Config.ARGB_8888, true).also { src.recycle() }
        }
        val canvas = Canvas(mutable)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val path = Path()
        for (stroke in strokes) {
            val pts = stroke.normalizedPoints
            if (pts.size >= 2) {
                paint.color = stroke.colorArgb
                paint.strokeWidth = stroke.strokeWidth
                path.reset()
                path.moveTo(pts[0].first * mutable.width, pts[0].second * mutable.height)
                for (i in 1 until pts.size) {
                    path.lineTo(pts[i].first * mutable.width, pts[i].second * mutable.height)
                }
                canvas.drawPath(path, paint)
            }
        }
        file.outputStream().buffered(32768).use { mutable.compress(Bitmap.CompressFormat.PNG, 100, it) }
        mutable.recycle()
        invalidatePreviewCache()
        file
    }

    fun saveToGallery(context: Context, file: File): Result<String> = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AirLinkX")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore insert returned null")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().buffered(32768).use { input -> input.copyTo(out) }
        } ?: error("Failed to open MediaStore output stream")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        uri.toString()
    }

    fun createShareIntent(context: Context, file: File, mimeType: String = "image/png"): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
