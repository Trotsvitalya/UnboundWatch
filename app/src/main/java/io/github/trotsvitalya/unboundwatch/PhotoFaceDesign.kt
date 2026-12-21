package io.github.trotsvitalya.unboundwatch

import android.content.ContentResolver
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal enum class PhotoFacePreset(val base: Int, val glow: Int, val accent: Int) {
    ALPINE(0xff101b33.toInt(), 0xff627fa8.toInt(), 0xff77e7c3.toInt()),
    AURORA(0xff141833.toInt(), 0xff6941bf.toInt(), 0xff3ce2b5.toInt()),
    ECLIPSE(0xff19151a.toInt(), 0xffce503e.toInt(), 0xffffce7b.toInt()),
    DEEP_BLUE(0xff091d35.toInt(), 0xff2361a6.toInt(), 0xff75dcf5.toInt()),
}

internal data class FaceCrop(
    val zoom: Float = 1f,
    val horizontal: Float = 0f,
    val vertical: Float = 0f,
    val turns: Int = 0,
) {
    fun placement(width: Int, height: Int, size: Float): CropPlacement {
        val rotated = turns % 2 != 0
        val across = if (rotated) height else width
        val down = if (rotated) width else height
        val scale = size / minOf(across, down) * zoom
        val xLimit = ((across * scale - size) / 2f).coerceAtLeast(0f)
        val yLimit = ((down * scale - size) / 2f).coerceAtLeast(0f)
        return CropPlacement(
            scale,
            (horizontal * size).coerceIn(-xLimit, xLimit),
            (vertical * size).coerceIn(-yLimit, yLimit),
        )
    }

    fun move(dx: Float, dy: Float, width: Int, height: Int, size: Float): FaceCrop {
        val moved = copy(horizontal = horizontal + dx / size, vertical = vertical + dy / size)
        val placement = moved.placement(width, height, size)
        return moved.copy(horizontal = placement.x / size, vertical = placement.y / size)
    }
}

internal data class CropPlacement(val scale: Float, val x: Float, val y: Float)

internal data class FaceDesign(
    val crop: FaceCrop,
    val dim: Float,
    val ring: Boolean,
    val accent: Int,
)

internal class X20FaceTemplate(val name: String, private val pixels: IntArray) {
    fun backdrop(): FaceBackdrop =
        FaceBackdrop.Still(
            Bitmap.createBitmap(pixels, photoFaceSize, photoFaceSize, Bitmap.Config.ARGB_8888)
        )
}

internal fun parseFaceColor(input: String): Int? =
    input
        .trim()
        .removePrefix("#")
        .takeIf { it.length == 6 && it.all { c -> c in '0'..'9' || c.lowercaseChar() in 'a'..'f' } }
        ?.toIntOrNull(16)
        ?.or(0xff000000.toInt())

internal sealed interface FaceBackdrop {
    val width: Int
    val height: Int
    val duration: Int
        get() = 0

    fun draw(canvas: Canvas, frame: Int, paint: Paint)

    class Still(private val bitmap: Bitmap) : FaceBackdrop {
        override val width = bitmap.width
        override val height = bitmap.height

        override fun draw(canvas: Canvas, frame: Int, paint: Paint) {
            canvas.drawBitmap(bitmap, 0f, 0f, paint)
        }
    }

    @Suppress("DEPRECATION")
    class Gif(private val movie: android.graphics.Movie) : FaceBackdrop {
        override val width = movie.width()
        override val height = movie.height()
        override val duration = movie.duration()

        override fun draw(canvas: Canvas, frame: Int, paint: Paint) {
            synchronized(movie) {
                movie.setTime(frame.coerceIn(0, (duration - 1).coerceAtLeast(0)))
                movie.draw(canvas, 0f, 0f, paint)
            }
        }
    }
}

internal fun presetFace(preset: PhotoFacePreset, resources: Resources): FaceBackdrop {
    if (preset == PhotoFacePreset.ALPINE) {
        return FaceBackdrop.Still(
            checkNotNull(BitmapFactory.decodeResource(resources, R.drawable.dial_alpine))
        )
    }
    val bitmap = Bitmap.createBitmap(photoFaceSize, photoFaceSize, Bitmap.Config.ARGB_8888)
    val side = photoFaceSize.toFloat()
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    canvas.drawColor(preset.base)
    paint.shader =
        RadialGradient(
            side * .27f,
            side * .24f,
            side * .82f,
            preset.glow,
            preset.base,
            Shader.TileMode.CLAMP,
        )
    canvas.drawRect(0f, 0f, side, side, paint)
    paint.shader =
        RadialGradient(
            side * .84f,
            side * .81f,
            side * .67f,
            (preset.accent and 0xffffff) or 0x66000000,
            0,
            Shader.TileMode.CLAMP,
        )
    canvas.drawRect(0f, 0f, side, side, paint)
    paint.shader = null
    paint.color = preset.accent
    paint.alpha = 72
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1f
    for (i in 0..5) {
        val inset = side * (.05f + .025f * i)
        canvas.drawArc(inset, inset, side - inset, side - inset, 18f + i * 6f, 130f, false, paint)
        canvas.drawArc(inset, inset, side - inset, side - inset, 198f + i * 6f, 130f, false, paint)
    }
    return FaceBackdrop.Still(bitmap)
}

internal fun FaceBackdrop.drawDial(canvas: Canvas, size: Float, design: FaceDesign, frame: Int) {
    val centered = size / 2f
    val clip = Path().apply { addCircle(centered, centered, centered, Path.Direction.CW) }
    val layer = canvas.save()
    canvas.clipPath(clip)
    canvas.drawColor(android.graphics.Color.BLACK)
    val placement = design.crop.placement(width, height, size)
    val image = canvas.save()
    canvas.translate(centered + placement.x, centered + placement.y)
    canvas.rotate(90f * design.crop.turns)
    canvas.scale(placement.scale, placement.scale)
    canvas.translate(-width / 2f, -height / 2f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    draw(canvas, frame, paint)
    canvas.restoreToCount(image)
    if (design.dim > 0) canvas.drawColor((design.dim * 255).toInt() shl 24)
    if (design.ring) {
        paint.color = design.accent
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * .022f
        canvas.drawCircle(centered, centered, size * .47f, paint)
    }
    canvas.restoreToCount(layer)
}

internal fun FaceBackdrop.facePackage(
    design: FaceDesign,
    layout: PhotoFaceLayout,
    frame: Int,
): X20PhotoPackage {
    val photo = Bitmap.createBitmap(photoFaceSize, photoFaceSize, Bitmap.Config.ARGB_8888)
    drawDial(Canvas(photo), photoFaceSize.toFloat(), design, frame)
    val thumb = Bitmap.createScaledBitmap(photo, photoThumbSize, photoThumbSize, true)
    fun pixels(image: Bitmap) =
        IntArray(image.width * image.height).also {
            image.getPixels(it, 0, image.width, 0, 0, image.width, image.height)
        }
    return X20PhotoPackage.create(pixels(photo), pixels(thumb), layout)
}

private const val gifLimit = 8 * 1024 * 1024

internal class GifSizeException : Exception()

@Suppress("DEPRECATION")
internal fun readFaceBackdrop(resolver: ContentResolver, uri: Uri): FaceBackdrop? {
    val gif =
        resolver.openInputStream(uri)?.buffered()?.use { input ->
            val header = ByteArray(10)
            var size = 0
            while (size < header.size) {
                val n = input.read(header, size, header.size - size)
                if (n <= 0) break
                size += n
            }
            if (
                size != 10 || String(header, 0, 6, Charsets.US_ASCII) !in listOf("GIF87a", "GIF89a")
            )
                return@use null
            val width = header[6].u() or (header[7].u() shl 8)
            val height = header[8].u() or (header[9].u() shl 8)
            if (width !in 1..1024 || height !in 1..1024) throw GifSizeException()
            val bytes = readGif(input, header)
            android.graphics.Movie.decodeByteArray(bytes, 0, bytes.size)?.takeIf {
                it.width() == width && it.height() == height
            }
        }
    if (gif != null) return FaceBackdrop.Gif(gif)
    val bitmap =
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _
                ->
                val width = info.size.width
                val height = info.size.height
                require(width in 1..16000 && height in 1..16000)
                decoder.setTargetSampleSize((maxOf(width, height) + 2047) / 2048)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val options =
                BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                    inSampleSize = 1
                }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            if (options.outWidth !in 1..16000 || options.outHeight !in 1..16000) return null
            options.inJustDecodeBounds = false
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2048) {
                options.inSampleSize *= 2
            }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return null
        }
    return FaceBackdrop.Still(bitmap)
}

private fun readGif(input: InputStream, header: ByteArray): ByteArray {
    val result = ByteArrayOutputStream()
    result.write(header)
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count <= 0) return result.toByteArray()
        if (result.size() + count > gifLimit) throw GifSizeException()
        result.write(buffer, 0, count)
    }
}
