package io.github.trotsvitalya.unboundwatch

internal enum class FaceInstallBlock {
    DISCONNECTED,
    CONTROLS,
    FIRMWARE,
    LINK,
    PHOTO_PROFILE,
}

// The file is kept unchanged. These checks cover the two scanline tables found in
// the supplied X20 cache. They do not authenticate the publisher of a package.
internal sealed class FaceFile(private val source: ByteArray) {
    val size
        get() = source.size

    val checksum: Int = faceChecksum(source)

    fun block(index: Int, blockSize: Int): ByteArray =
        source.copyOfRange(index * blockSize, minOf(size, (index + 1) * blockSize))
}

internal class X20FacePackage
private constructor(
    private val source: ByteArray,
    val thumbnail: FaceHeader,
    private val backdropOffset: Int,
) : FaceFile(source) {
    fun backdropPixels(): IntArray? {
        val pixels = IntArray(photoFaceSize * photoFaceSize)
        // The previously validated row table gives an exact byte budget for every row.
        for (row in 0 until photoFaceSize) {
            val entry = source.le32(backdropOffset + row * 4)
            var input = backdropOffset + (entry and 0x1fffff)
            val end = input + (entry ushr 21)
            var output = row * photoFaceSize
            val rowEnd = output + photoFaceSize
            while (input < end) {
                val control = source[input++].u()
                val count = control and 0x7f
                val repeated = control >= 0x80
                if (count == 0 || count > rowEnd - output) return null
                if ((if (repeated) 3 else count * 3) > end - input) return null
                if (repeated) {
                    pixels.fill(source.dialPixel(input), output, output + count)
                    input += 3
                    output += count
                } else {
                    repeat(count) {
                        pixels[output++] = source.dialPixel(input)
                        input += 3
                    }
                }
            }
            if (output != rowEnd) return null
        }
        return pixels
    }

    companion object {
        const val MAX_SIZE = 1_048_576

        fun read(data: ByteArray): X20FacePackage? {
            val header = FaceHeader.read(data) ?: return null
            if (data.size !in 2048..MAX_SIZE || header != FaceHeader(280, 280)) return null
            val preview = data.le32(4)
            if (preview !in 12..data.size - 1120 || preview % 4 != 0) return null
            val previewEnd = scanlineEnd(data, preview, 280, data.size) ?: return null
            if (data.size - previewEnd !in 0..3) return null
            val descriptor =
                (22..minOf(preview - 4, 4096)).firstOrNull { at ->
                    data.le16(at) == photoFaceSize &&
                        data.le16(at + 2) == photoFaceSize &&
                        data[at - 10].u() == 1 &&
                        data.le32(at - 8) == 0 &&
                        data.le32(at - 4).let { offset ->
                            offset >= at + 4 &&
                                scanlineEnd(data, offset, photoFaceSize, preview) != null
                        }
                } ?: return null
            return X20FacePackage(data.copyOf(), header, data.le32(descriptor - 4))
        }

        private fun scanlineEnd(data: ByteArray, offset: Int, rows: Int, limit: Int): Int? {
            if (offset < 0 || offset > limit - 4 * rows) return null
            var next = rows * 4
            for (row in 0 until rows) {
                val entry = data.le32(offset + row * 4)
                val bytes = entry ushr 21
                if ((entry and 0x1fffff) != next || bytes == 0 || offset + next + bytes > limit)
                    return null
                next += bytes
            }
            return offset + next
        }
    }
}

// A scanline pixel is alpha followed by a big-endian RGB565 word.
private fun ByteArray.dialPixel(at: Int): Int {
    val color = (this[at + 1].u() shl 8) or this[at + 2].u()
    val red = color ushr 11
    val green = (color ushr 5) and 63
    val blue = color and 31
    return (this[at].u() shl 24) or
        (((red shl 3) or (red ushr 2)) shl 16) or
        (((green shl 2) or (green ushr 4)) shl 8) or
        ((blue shl 3) or (blue ushr 2))
}

private fun ByteArray.le16(at: Int): Int = this[at].u() or (this[at + 1].u() shl 8)

private fun ByteArray.le32(at: Int): Int = le16(at) or (le16(at + 2) shl 16)

internal data class JieliFaceSupport(val maxBytes: Long, val templates: List<Int>) {
    companion object {
        fun read(data: ByteArray): JieliFaceSupport? {
            if (data.size < 10 || data[0].u() != 0x10) return null
            return JieliFaceSupport(
                data.le32(5).toLong() and 0xffffffffL,
                data.drop(9).map { it.u() }.distinct(),
            )
        }
    }
}

private fun downloadedFaceId(data: ByteArray): Int? =
    JieliFaceSupport.read(data)?.let { data.le32(1) }

// CRC-16 used by the vendor for accidental transfer errors.
internal fun faceChecksum(data: ByteArray): Int {
    var crc = 0xfeea
    for (byte in data) {
        crc = ((crc shl 8) or (crc ushr 8)) and 0xffff
        crc = crc xor byte.u()
        crc = crc xor ((crc and 0xff) ushr 4)
        crc = crc xor ((crc and 0xff) shl 12)
        crc = crc xor ((crc and 0xff) shl 5)
        crc = crc and 0xffff
    }
    return crc
}

internal enum class FaceChecksumOrder {
    LITTLE_ENDIAN,
    BIG_ENDIAN;

    fun readTerminal(data: ByteArray): Int =
        if (this == BIG_ENDIAN) (data[2].u() shl 8) or data[3].u() else data.le16(2)
}

internal fun faceChecksumOrder(
    firmware: String?,
    deviceVersions: Collection<String>,
    bluetoothProfile: String,
): FaceChecksumOrder {
    val observedX20 =
        firmware?.let(::catalogueFirmware) == x20SampleFirmware &&
            bluetoothProfile == "MOYOUNG-V2" &&
            deviceVersions.any { it.trim().equals("JLQFNIPC1.0", ignoreCase = true) }
    return if (observedX20) FaceChecksumOrder.BIG_ENDIAN else FaceChecksumOrder.LITTLE_ENDIAN
}

internal class FaceUpload(
    private val file: FaceFile,
    private val checksumOrder: FaceChecksumOrder = FaceChecksumOrder.LITTLE_ENDIAN,
    catalogueFaceId: Int? = null,
) {
    enum class Phase {
        PHOTO_LAYOUT,
        DEVICE,
        TEMPLATE,
        JIELI_TEMPLATE,
        BLOCK_SIZE,
        PHOTO_PREPARE,
        RECEIVE,
        INSTALL,
        REGISTER,
        ACTIVATE,
        VERIFY,
        END,
    }

    enum class Result {
        INCOMPATIBLE,
        TOO_LARGE,
        PREFLIGHT_TIMEOUT,
        INCOMPLETE,
        CHECKSUM_MISMATCH,
        DEVICE_REJECTED,
        FAILED,
        CANCELLED,
        INSTALLED,
        UNCONFIRMED,
    }

    sealed interface Step {
        data class Command(
            val frame: ByteArray,
            val detail: String? = null,
            val followUpMs: Long? = null,
        ) : Step

        data class Block(val index: Int, val repeat: Int, val data: ByteArray) : Step

        data class End(
            val result: Result,
            val stop: ByteArray? = null,
            val detail: String? = null,
            val restoreLayout: ByteArray? = null,
        ) : Step
    }

    private val photo = file as? X20PhotoPackage
    private val transferCode = if (photo != null) 0x6e else 0x74
    private val targetSlot = if (photo != null) 1 else 8
    private var originalPhotoSettings: ByteArray? = null
    private var photoLayoutTouched = false
    var phase = if (photo != null) Phase.PHOTO_LAYOUT else Phase.DEVICE
        private set

    var started = false
        private set

    private var blockSize = 0
    private var served = IntArray(0)
    private var servedBytes = 0
    // The J6O configuration has seven built-in faces and one catalogue slot.
    private val catalogueId =
        catalogueFaceId?.takeIf { it > 0 && checksumOrder == FaceChecksumOrder.BIG_ENDIAN }
    private var confirmedJieli = false
    private var matchedSlot = false
    private var matchedId = false
    val percent
        get() = (servedBytes * 100 / file.size).coerceAtMost(100)

    val totalBytes
        get() = file.size

    val canCancel
        get() = phase < Phase.INSTALL

    fun start() =
        Step.Command(if (photo != null) Protocol.command(0x39) else Protocol.command(0xba, 0))

    fun receive(code: Int, data: ByteArray): Step? {
        return when (phase) {
            Phase.PHOTO_LAYOUT -> {
                if (code != 0x39) return null
                val info = PhotoLayoutReply.read(data)
                if (info?.rawRgb565 != true) return end(Result.INCOMPATIBLE, "photo layout format")
                originalPhotoSettings = info.settings
                phase = Phase.BLOCK_SIZE
                Step.Command(Protocol.command(0xba, 1))
            }
            Phase.DEVICE -> {
                if (code != 0xba) return null
                when (data.firstOrNull()?.u()) {
                    0 -> if (!jieliX20(data)) return end(Result.INCOMPATIBLE)
                    // This X20 reports its negotiated block size instead of a board record.
                    // The caller already checked the reported firmware and the writable channel.
                    // A fresh device template match is still required before announcing the file.
                    1 -> if (!setBlockSize(data.blockLength())) return end(Result.INCOMPATIBLE)
                    else -> return null
                }
                phase = Phase.TEMPLATE
                Step.Command(Protocol.command(0x84))
            }
            Phase.TEMPLATE -> {
                if (code != 0x84) return null
                if (data.size <= 2) {
                    // This watch returns no legacy template list. The stock JieLi route
                    // reports its template IDs and storage limit through B4 10.
                    phase = Phase.JIELI_TEMPLATE
                    return Step.Command(Protocol.command(0xb4, 0x10))
                }
                if (88 !in data.drop(2).map { it.u() }) return end(Result.INCOMPATIBLE)
                afterTemplate()
            }
            Phase.JIELI_TEMPLATE -> {
                if (code != 0xb4 || data.firstOrNull()?.u() != 0x10) return null
                val info = JieliFaceSupport.read(data) ?: return end(Result.INCOMPATIBLE)
                if (88 !in info.templates) return end(Result.INCOMPATIBLE)
                if (info.maxBytes > 0 && file.size.toLong() > info.maxBytes)
                    return end(Result.TOO_LARGE)
                confirmedJieli = true
                afterTemplate()
            }
            Phase.BLOCK_SIZE -> {
                if (code != 0xba || data.firstOrNull()?.u() != 1) return null
                if (!setBlockSize(data.blockLength())) return end(Result.INCOMPATIBLE)
                if (photo != null) {
                    phase = Phase.PHOTO_PREPARE
                    photoLayoutTouched = true
                    Step.Command(Protocol.frame(0x38, photo.settings), followUpMs = 350)
                } else announceFile()
            }
            Phase.PHOTO_PREPARE -> null
            Phase.RECEIVE -> {
                if (code == 0xba && data.size == 3 && data[0].u() == 1) {
                    val size = data.le16(1)
                    if (size != blockSize && (servedBytes > 0 || !setBlockSize(size)))
                        return end(Result.FAILED, "block size changed from $blockSize to $size")
                    return null
                }
                if (code != transferCode) return null
                if (data.size !in 2..4)
                    return end(Result.FAILED, "unexpected reply length ${data.size}")
                val block = (data[0].u() shl 8) or data[1].u()
                if (block == 0xffff) {
                    if (data.size != 4)
                        return end(Result.FAILED, "checksum reply length ${data.size}")
                    val actual = checksumOrder.readTerminal(data)
                    val detail =
                        "bytes $servedBytes/${file.size}, checksum watch=${actual.toString(16)}, app=${file.checksum.toString(16)}, order=${checksumOrder.name}"
                    if (servedBytes != file.size) return end(Result.INCOMPLETE, detail)
                    if (actual != file.checksum) return end(Result.CHECKSUM_MISMATCH, detail)
                    phase = Phase.INSTALL
                    Step.Command(
                        Protocol.command(transferCode, 0, 0, 0, 0),
                        detail,
                        followUpMs =
                            if (photo != null || (confirmedJieli && catalogueId != null)) 1000
                            else null,
                    )
                } else {
                    // The companion decodes only the first two bytes of a block request.
                    if (block !in served.indices)
                        return end(Result.FAILED, "invalid block $block of ${served.size}")
                    if (served[block] >= 3) return end(Result.FAILED, "repeated block $block")
                    val chunk = file.block(block, blockSize)
                    val repeat = served[block]++
                    if (repeat == 0) servedBytes += chunk.size
                    Step.Block(block, repeat, chunk)
                }
            }
            Phase.INSTALL,
            Phase.REGISTER,
            Phase.ACTIVATE,
            Phase.VERIFY -> receiveInstallation(code, data)
            Phase.END -> null
        }
    }

    fun end(result: Result, detail: String? = null): Step.End {
        val stop =
            if (started && phase == Phase.RECEIVE)
                Protocol.command(transferCode, 255, 255, 255, 255)
            else null
        val restore =
            originalPhotoSettings
                ?.takeIf { photoLayoutTouched && phase < Phase.INSTALL }
                ?.let { Protocol.frame(0x38, it) }
        phase = Phase.END
        return Step.End(result, stop, detail, restore)
    }

    fun interrupted() =
        if (phase in Phase.INSTALL..Phase.VERIFY) Result.UNCONFIRMED else Result.FAILED

    fun timedOut() = if (!started) Result.PREFLIGHT_TIMEOUT else interrupted()

    fun afterControlWrite(code: Int): Step? =
        when {
            phase == Phase.PHOTO_PREPARE && code == 0x38 -> announceFile()
            phase == Phase.INSTALL && code == transferCode && photo != null -> activate()
            phase == Phase.INSTALL && code == 0x74 && confirmedJieli && catalogueId != null -> {
                phase = Phase.REGISTER
                Step.Command(Protocol.frame(0xb4, bytes(0x11) + catalogueId.le()), followUpMs = 350)
            }
            phase == Phase.REGISTER && code == 0xb4 -> {
                activate()
            }
            phase == Phase.ACTIVATE && code == 0x19 -> {
                phase = Phase.VERIFY
                Step.Command(Protocol.command(0x29), followUpMs = 350)
            }
            phase == Phase.VERIFY && code == 0x29 ->
                Step.Command(
                    if (photo != null) Protocol.command(0x39) else Protocol.command(0xb4, 0x10)
                )
            else -> null
        }

    private fun activate(): Step {
        phase = Phase.ACTIVATE
        return Step.Command(Protocol.command(0x19, targetSlot), followUpMs = 700)
    }

    private fun receiveInstallation(code: Int, data: ByteArray): Step? {
        if (photo == null && code == 0xb4 && data.size >= 2 && data[0].u() == 2) {
            val status = data[1].u()
            if (status != 0) return end(Result.DEVICE_REJECTED, "status $status")
            if (catalogueId == null || !confirmedJieli) return end(Result.INSTALLED)
        }
        if (phase != Phase.VERIFY) return null
        if (code == 0x29) matchedSlot = activeFace(data) == targetSlot
        if (photo != null && code == 0x39) {
            val reply = PhotoLayoutReply.read(data)
            matchedId = reply?.rawRgb565 == true && reply.settings.contentEquals(photo.settings)
        } else if (photo == null && code == 0xb4 && data.firstOrNull()?.u() == 0x10) {
            matchedId = downloadedFaceId(data) == catalogueId
        }
        return if (matchedSlot && matchedId) {
            end(
                Result.INSTALLED,
                if (photo != null) "active photo slot $targetSlot · layout verified"
                else "active slot $targetSlot · catalogue face $catalogueId",
            )
        } else null
    }

    private fun ByteArray.blockLength() = if (size == 3) le16(1) else 0

    private fun afterTemplate(): Step.Command {
        if (blockSize > 0) return announceFile()
        phase = Phase.BLOCK_SIZE
        return Step.Command(Protocol.command(0xba, 1))
    }

    private fun announceFile(): Step.Command {
        phase = Phase.RECEIVE
        started = true
        return Step.Command(
            Protocol.command(
                transferCode,
                file.size ushr 24,
                file.size ushr 16,
                file.size ushr 8,
                file.size,
            )
        )
    }

    private fun setBlockSize(size: Int): Boolean {
        if (size !in 1..65535) return false
        val blocks = (file.size + size - 1) / size
        if (blocks !in 1..65535) return false
        blockSize = size
        served = IntArray(blocks)
        return true
    }

    private fun jieliX20(data: ByteArray): Boolean {
        if (data.size < 7 || data[4].u() != 6) return false
        val variant = data.copyOfRange(1, 4).toString(Charsets.US_ASCII)
        return variant in setOf("J6O", "JL6", "JH7", "J4B", "VTI", "74J")
    }
}
