package at.mtr.sewfar.data.photos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min

class PhotoImportException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * A rotate-and-crop edit (SPEC 3.5): [quarterTurns] clockwise, then keep [left]..[right] × [top]..[bottom], as
 * fractions (0–1) of the turned photo.
 */
data class PhotoEdit(val quarterTurns: Int, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val isNoChange get() = quarterTurns == 0 && left == 0f && top == 0f && right == 1f && bottom == 1f

    /** The crop as fractions of the photo before turning: (left, top, right, bottom). */
    internal fun sourceCrop(): List<Float> {
        var r = listOf(left, top, right, bottom)
        // Undoes one clockwise quarter turn: (l, t, r, b) → (t, 1 − r, b, 1 − l).
        repeat(quarterTurns.mod(4)) { r = listOf(r[1], 1 - r[2], r[3], 1 - r[0]) }
        return r
    }

    /** The same crop after the photo turns once more clockwise ("Rotate" in the editor). */
    fun turned() = PhotoEdit((quarterTurns + 1) % 4, 1 - bottom, left, 1 - top, right)

    companion object {
        val None = PhotoEdit(0, 0f, 0f, 1f, 1f)
    }
}

/**
 * Photo pipeline (SPEC 3.5): decode, apply EXIF orientation, downscale so the long edge is at most [MaxEdge] px
 * ([FineEdge] with the "Fine photos" setting),
 * flatten transparency onto white, re-encode as JPEG ([Quality]). Re-encoding writes no EXIF, so location and all other metadata are dropped.
 */
object ImageProcessor {
    const val MaxEdge = 2048
    const val FineEdge = 4096
    const val Quality = 85

    /** Reads the image via [open] (called up to three times) and writes the processed JPEG to [target]. */
    fun process(open: () -> InputStream, target: File, maxEdge: Int = MaxEdge) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw PhotoImportException("Not a decodable image")

        val orientation = try {
            open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        } catch (_: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val sample = sampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
        val decoded = open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: throw PhotoImportException("Decoding failed")

        val scale = min(1f, maxEdge.toFloat() / max(decoded.width, decoded.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            applyOrientation(orientation)
        }
        val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        // JPEG has no alpha: transparent areas would turn black (e.g. a line drawing on a transparent PNG).
        val opaque = if (!result.hasAlpha()) result else Bitmap.createBitmap(result.width, result.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(result, 0f, 0f, null) }
        }
        try {
            // Through memory: compress() swallows a write error, and a full storage must be told apart (SPEC 4.4).
            val jpeg = ByteArrayOutputStream()
            if (!opaque.compress(Bitmap.CompressFormat.JPEG, Quality, jpeg)) throw PhotoImportException("Encoding failed")
            target.outputStream().use(jpeg::writeTo)
        } finally {
            if (opaque !== result) opaque.recycle()
            if (result !== decoded) result.recycle()
            decoded.recycle()
        }
    }

    /** Turns and crops the stored JPEG [source] by [edit] into [target] (SPEC 3.5); no downscale. */
    fun edit(source: File, target: File, edit: PhotoEdit) {
        val decoded = BitmapFactory.decodeFile(source.path) ?: throw PhotoImportException("Decoding failed")
        val (l, t, r, b) = edit.sourceCrop()
        val x = (l * decoded.width).toInt().coerceIn(0, decoded.width - 1)
        val y = (t * decoded.height).toInt().coerceIn(0, decoded.height - 1)
        val w = ((r * decoded.width).toInt() - x).coerceIn(1, decoded.width - x)
        val h = ((b * decoded.height).toInt() - y).coerceIn(1, decoded.height - y)
        val result = Bitmap.createBitmap(decoded, x, y, w, h, Matrix().apply { postRotate(90f * edit.quarterTurns.mod(4)) }, true)
        try {
            target.outputStream().use { out ->
                if (!result.compress(Bitmap.CompressFormat.JPEG, Quality, out)) throw PhotoImportException("Encoding failed")
            }
        } finally {
            if (result !== decoded) result.recycle()
            decoded.recycle()
        }
    }

    /**
     * Power-of-two subsampling that keeps the decoded long edge at least [maxEdge] (the exact scale follows), but
     * halves again while the decode would exceed [MaxDecodePixels]: a 50 MP photo at [FineEdge] decodes at
     * 4080 px (~50 MB) instead of full size (~200 MB).
     */
    internal fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        while (max(width, height) / (sample * 2) >= maxEdge) sample *= 2
        while (width.toLong() / sample * (height / sample) > MaxDecodePixels) sample *= 2
        return sample
    }

    private const val MaxDecodePixels = 24_000_000L

    private fun Matrix.applyOrientation(orientation: Int) {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
        }
    }
}
