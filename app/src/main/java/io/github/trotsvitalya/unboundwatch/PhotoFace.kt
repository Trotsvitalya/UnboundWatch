package io.github.trotsvitalya.unboundwatch

import java.security.MessageDigest

internal const val photoFaceSize = 466
internal const val photoThumbSize = 280

internal enum class PhotoFaceField {
    NONE,
    DATE,
    SLEEP,
    PULSE,
    STEPS,
}

internal data class PhotoFaceLayout(
    val timeAtBottom: Boolean,
    val above: PhotoFaceField,
    val below: PhotoFaceField,
    val color: Int,
) {
    fun encode(imageId: ByteArray): ByteArray {
        require(imageId.size == 32)
        val text = photoRgb565(color)
        return bytes(if (timeAtBottom) 1 else 0, above.ordinal, below.ordinal, text ushr 8, text) +
            imageId
    }
}

internal fun photoRgb565(color: Int): Int {
    val packed =
        ((color ushr 8) and 0xf800) or ((color ushr 5) and 0x07e0) or ((color ushr 3) and 0x1f)
    return if (packed == 0x0821) 0x0822 else packed
}

internal data class PhotoLayoutReply(val settings: ByteArray, val rawRgb565: Boolean) {
    companion object {
        const val SETTINGS_SIZE = 37

        fun read(data: ByteArray): PhotoLayoutReply? {
            if (data.size != 46) return null
            fun dimension(offset: Int) = (data[offset].u() shl 8) or data[offset + 1].u()
            val settings = data.copyOf(SETTINGS_SIZE)
            if (
                settings[0].u() > 1 ||
                    settings[1].u() > 4 ||
                    settings[2].u() > 4 ||
                    settings.drop(5).any { it.u() > 15 }
            )
                return null
            return PhotoLayoutReply(
                settings,
                dimension(37) == photoFaceSize &&
                    dimension(41) == photoFaceSize &&
                    dimension(39) == photoThumbSize &&
                    dimension(43) == photoThumbSize &&
                    data[45].u() == 0xff,
            )
        }
    }
}

internal class X20PhotoPackage private constructor(data: ByteArray, val settings: ByteArray) :
    FaceFile(data) {
    companion object {
        fun create(
            background: IntArray,
            thumb: IntArray,
            layout: PhotoFaceLayout,
        ): X20PhotoPackage {
            require(background.size == photoFaceSize * photoFaceSize)
            require(thumb.size == photoThumbSize * photoThumbSize)
            val image = ByteArray((background.size + thumb.size) * 2)
            var at = 0
            for (pixels in listOf(background, thumb)) {
                for (pixel in pixels) {
                    val rgb = photoRgb565(pixel)
                    image[at++] = (rgb ushr 8).toByte()
                    image[at++] = rgb.toByte()
                }
            }
            // The legacy layout uses one nibble per byte for its image cache identifier.
            val id = MessageDigest.getInstance("MD5").digest(image)
            return X20PhotoPackage(
                image,
                layout.encode(
                    ByteArray(32) { i ->
                        val value = id[i / 2].u()
                        (if (i % 2 == 0) value ushr 4 else value and 15).toByte()
                    }
                ),
            )
        }
    }
}
