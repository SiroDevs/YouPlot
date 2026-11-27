package com.you.plot.feature.tracker.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.you.plot.core.domain.entity.BeaconPhotoUpload
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Decodes, scales, and re-encodes selected photos so source EXIF is discarded.
object BeaconPhotoProcessor {
    suspend fun process(context: Context, uri: Uri): BeaconPhotoUpload = withContext(Dispatchers.IO) {
        val takenAt = readTakenAt(context, uri)
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeModern(context, uri)
        } else {
            decodeLegacy(context, uri)
        }
        val oriented = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            applyExifOrientation(context, uri, decoded)
        } else decoded
        encodeBounded(oriented, takenAt)
    }

    private fun decodeModern(context: Context, uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val scale = minOf(1f, MAX_EDGE.toFloat() / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    private fun decodeLegacy(context: Context, uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Photo could not be opened." }
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_EDGE) sampleSize *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }) {
            "Photo could not be decoded."
        }
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: return bitmap
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun encodeBounded(source: Bitmap, takenAt: String?): BeaconPhotoUpload {
        var bitmap = source
        var encoded = compress(bitmap, INITIAL_QUALITY)
        var quality = INITIAL_QUALITY
        while (encoded.size > MAX_BYTES && quality > MIN_QUALITY) {
            quality -= QUALITY_STEP
            encoded = compress(bitmap, quality)
        }
        while (encoded.size > MAX_BYTES && maxOf(bitmap.width, bitmap.height) > MIN_EDGE) {
            bitmap = Bitmap.createScaledBitmap(bitmap, (bitmap.width * SCALE_FACTOR).toInt(),
                (bitmap.height * SCALE_FACTOR).toInt(), true)
            encoded = compress(bitmap, MIN_QUALITY)
        }
        require(encoded.size <= MAX_BYTES) { "Photo is too large to upload." }
        return BeaconPhotoUpload(encoded, bitmap.width, bitmap.height, takenAt)
    }

    private fun readTakenAt(context: Context, uri: Uri): String? = runCatching {
        val rawDate = context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
        } ?: return null
        LocalDateTime.parse(rawDate, EXIF_DATE_FORMAT).atZone(ZoneId.systemDefault()).toInstant().toString()
    }.getOrNull()

    private fun compress(bitmap: Bitmap, quality: Int): ByteArray = ByteArrayOutputStream().use { output ->
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) { "Photo could not be encoded." }
        output.toByteArray()
    }
}

private const val MAX_EDGE = 2048
private const val MIN_EDGE = 512
private const val MAX_BYTES = 8_000_000
private const val INITIAL_QUALITY = 85
private const val MIN_QUALITY = 50
private const val QUALITY_STEP = 10
private const val SCALE_FACTOR = 0.8f
private val EXIF_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")
