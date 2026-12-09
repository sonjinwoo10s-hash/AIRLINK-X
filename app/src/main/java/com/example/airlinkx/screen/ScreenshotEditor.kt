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
import androidx.core.content.FileProvider
import java.io.File

data class AnnotationStroke(
    val normalizedPoints: List<Pair<Float, Float>>,
    val colorArgb: Int = 0xFF22D3EE.toInt(),
    val strokeWidth: Float = 8f
)

object ScreenshotEditor {

    fun rotate90(file: File): Result<File> = runCatching {
        val src = BitmapFactory.decodeFile(file.absolutePath) ?: error("Unable to decode image")
        val matrix = Matrix().apply { postRotate(90f) }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        src.recycle()
        file.outputStream().buffered().use { rotated.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rotated.recycle()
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
        file.outputStream().buffered().use { cropped.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cropped.recycle()
        file
    }

    fun applyAnnotations(file: File, strokes: List<AnnotationStroke>): Result<File> = runCatching {
        if (strokes.isEmpty()) return@runCatching file
        val src = BitmapFactory.decodeFile(file.absolutePath) ?: error("Unable to decode image")
        val mutable = src.copy(Bitmap.Config.ARGB_8888, true)
        src.recycle()
        val canvas = Canvas(mutable)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        strokes.forEach { stroke ->
            if (stroke.normalizedPoints.size >= 2) {
                paint.color = stroke.colorArgb
                paint.strokeWidth = stroke.strokeWidth
                val path = Path()
                val first = stroke.normalizedPoints.first()
                path.moveTo(first.first * mutable.width, first.second * mutable.height)
                stroke.normalizedPoints.drop(1).forEach { pt ->
                    path.lineTo(pt.first * mutable.width, pt.second * mutable.height)
                }
                canvas.drawPath(path, paint)
            }
        }
        file.outputStream().buffered().use { mutable.compress(Bitmap.CompressFormat.PNG, 100, it) }
        mutable.recycle()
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
            file.inputStream().use { input -> input.copyTo(out) }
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
