package eth.arisaka.writer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

class CompressedImage(val bytes: ByteArray, val contentType: String)

/** Size arithmetic for [ImageCompressor], kept free of Android types so it can be unit tested. */
object ImageSizing {
    /** Longest edge of an uploaded image; enough for a full-width blog image on a high-density screen. */
    const val MAX_EDGE = 2048
    const val WEBP_QUALITY = 80

    /** The largest GIF uploaded unchanged; re-encoding would lose the animation. */
    const val MAX_GIF_BYTES = 10 * 1024 * 1024

    fun fit(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Pair<Int, Int> {
        val longest = max(width, height)
        if (longest <= maxEdge || longest <= 0) return width to height
        val scale = maxEdge.toDouble() / longest
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }

    /** The power-of-two subsampling that still decodes at least [maxEdge] pixels on the longest edge. */
    fun sampleSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Int {
        var sample = 1
        while (max(width, height) / (sample * 2) >= maxEdge) sample *= 2
        return sample
    }
}

/**
 * Shrinks a picked image to [ImageSizing.MAX_EDGE] and re-encodes it as WebP. Re-encoding also drops EXIF
 * metadata such as the GPS position, after the orientation it records has been applied.
 */
class ImageCompressor(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    fun compress(uri: Uri): CompressedImage {
        if (resolver.getType(uri) == "image/gif") return CompressedImage(readGif(uri), "image/gif")
        val bitmap = decode(uri)
        try {
            val out = ByteArrayOutputStream()
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            if (!bitmap.compress(format, ImageSizing.WEBP_QUALITY, out)) throw IOException("Could not encode the image")
            return CompressedImage(out.toByteArray(), "image/webp")
        } finally {
            bitmap.recycle()
        }
    }

    private fun readGif(uri: Uri): ByteArray {
        val input = resolver.openInputStream(uri) ?: throw IOException("Could not open the image")
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > ImageSizing.MAX_GIF_BYTES) throw IOException("GIF 超过 10 MB")
            }
            out.toByteArray()
        }
    }

    private fun decode(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder applies the EXIF orientation itself and decodes straight to the target size.
            val source = ImageDecoder.createSource(resolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val (width, height) = ImageSizing.fit(info.size.width, info.size.height)
                decoder.setTargetSize(width, height)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported image")
        val options = BitmapFactory.Options().apply { inSampleSize = ImageSizing.sampleSize(bounds.outWidth, bounds.outHeight) }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Unsupported image")
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val swapped = orientation in setOf(
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_TRANSVERSE,
        )
        val width = ImageSizing.fit(
            if (swapped) decoded.height else decoded.width,
            if (swapped) decoded.width else decoded.height,
        ).first
        val matrix = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
            val scale = width.toFloat() / (if (swapped) decoded.height else decoded.width)
            postScale(scale, scale)
        }
        val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (result !== decoded) decoded.recycle()
        return result
    }
}
