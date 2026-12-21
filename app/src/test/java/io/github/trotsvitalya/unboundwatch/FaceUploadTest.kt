package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class FaceUploadTest {
    @Test
    fun usesBigEndianChecksumOnlyForObservedDeviceRevision() {
        val device = listOf("MOY-J6O2-2.0.0", " JLQFNIPC1.0 ")
        val order = faceChecksumOrder(device[0], device, "MOYOUNG-V2")
        assertEquals(FaceChecksumOrder.BIG_ENDIAN, order)
        assertEquals(0xbf42, order.readTerminal(bytes(255, 255, 0xbf, 0x42)))
        assertEquals(0x144e, order.readTerminal(bytes(255, 255, 0x14, 0x4e)))
        assertEquals(
            FaceChecksumOrder.LITTLE_ENDIAN,
            faceChecksumOrder(device[0], listOf("JLQFNIPC2.0"), "MOYOUNG-V2"),
        )
        assertEquals(
            FaceChecksumOrder.LITTLE_ENDIAN,
            faceChecksumOrder(device[0], device, "MOYOUNG-V3"),
        )
        assertEquals(
            FaceChecksumOrder.LITTLE_ENDIAN,
            faceChecksumOrder("MOY-OTHER-2.0.0", device, "MOYOUNG-V2"),
        )
    }

    @Test
    fun bigEndianProfileStillRequiresExactChecksumAndSeparateInstallConfirmation() {
        val data = fixture()
        val (upload, file) = ready(data, 10_240, FaceChecksumOrder.BIG_ENDIAN)
        upload.receive(0x74, bytes(0, 0))
        val check = upload.receive(0x74, bytes(255, 255, file.checksum ushr 8, file.checksum))
        assertArrayEquals(
            Protocol.command(0x74, 0, 0, 0, 0),
            (check as FaceUpload.Step.Command).frame,
        )
        assertEquals(FaceUpload.Phase.INSTALL, upload.phase)
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.INSTALLED),
            upload.receive(0xb4, bytes(2, 0)),
        )

        val (bad, _) = ready(data, 10_240, FaceChecksumOrder.BIG_ENDIAN)
        bad.receive(0x74, bytes(0, 0))
        val different = file.checksum xor 1
        val rejection = bad.receive(0x74, bytes(255, 255, different ushr 8, different))
        assertEquals(FaceUpload.Result.CHECKSUM_MISMATCH, (rejection as FaceUpload.Step.End).result)
    }

    @Test
    fun vendorChecksumMatchesAnIndependentCrc16Vector() {
        assertEquals(0xb798, faceChecksum("123456789".encodeToByteArray()))
    }

    @Test
    fun catalogueFaceRegistersAfterChecksumAndRequiresBothReadbacks() {
        val (upload, file) = jieliCatalogueUpload()
        val terminal = bytes(255, 255, file.checksum ushr 8, file.checksum)
        assertNull(upload.afterControlWrite(0x74))
        val acknowledgement = upload.receive(0x74, terminal) as FaceUpload.Step.Command
        assertArrayEquals(Protocol.command(0x74, 0, 0, 0, 0), acknowledgement.frame)
        assertEquals(1000L, acknowledgement.followUpMs)
        assertNull(upload.receive(0xb4, bytes(2, 0)))

        assertArrayEquals(
            Protocol.command(0xb4, 0x11, 0x73, 2, 0, 0),
            (upload.afterControlWrite(0x74) as FaceUpload.Step.Command).frame,
        )
        assertArrayEquals(
            Protocol.command(0x19, 8),
            (upload.afterControlWrite(0xb4) as FaceUpload.Step.Command).frame,
        )
        assertArrayEquals(
            Protocol.command(0x29),
            (upload.afterControlWrite(0x19) as FaceUpload.Step.Command).frame,
        )
        assertArrayEquals(
            Protocol.command(0xb4, 0x10),
            (upload.afterControlWrite(0x29) as FaceUpload.Step.Command).frame,
        )
        assertNull(upload.receive(0x29, bytes(6)))
        assertNull(upload.receive(0xb4, jieliSupport(627)))
        assertEquals(FaceUpload.Result.UNCONFIRMED, upload.timedOut())
        val end = upload.receive(0x29, bytes(8)) as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.INSTALLED, end.result)
    }

    @Test
    fun catalogueCommandsStayBlockedOnInvalidCrcOrDeviceRejection() {
        val (corrupt, file) = jieliCatalogueUpload()
        val wrong = file.checksum xor 1
        val result =
            corrupt.receive(0x74, bytes(255, 255, wrong ushr 8, wrong)) as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.CHECKSUM_MISMATCH, result.result)
        assertNull(corrupt.afterControlWrite(0x74))

        val (rejected, _) = jieliCatalogueUpload()
        rejected.receive(0x74, bytes(255, 255, file.checksum ushr 8, file.checksum))
        val end = rejected.receive(0xb4, bytes(2, 1)) as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.DEVICE_REJECTED, end.result)
        assertNull(rejected.afterControlWrite(0x74))
    }

    private fun jieliSupport(activeId: Int) = bytes(0x10) + activeId.le() + bytes(0, 0, 16, 0, 88)

    private fun jieliCatalogueUpload(): Pair<FaceUpload, X20FacePackage> {
        val file = X20FacePackage.read(fixture())!!
        val upload = FaceUpload(file, FaceChecksumOrder.BIG_ENDIAN, catalogueFaceId = 627)
        upload.receive(0xba, bytes(1, 0, 40))
        upload.receive(0x84, bytes())
        upload.receive(0xb4, jieliSupport(0))
        upload.receive(0x74, bytes(0, 0))
        return upload to file
    }

    @Test
    fun acceptsBlockRequestsWithTrailingMetadataAndReportsInstallRejection() {
        val data = fixture()
        val (upload, file) = ready(data, 10_240)
        val block = upload.receive(0x74, bytes(0, 0, 7, 0)) as FaceUpload.Step.Block
        assertEquals(0, block.index)
        assertArrayEquals(data, block.data)
        assertTrue(
            upload.receive(0x74, bytes(255, 255, file.checksum, file.checksum ushr 8))
                is FaceUpload.Step.Command
        )
        val end = upload.receive(0xb4, bytes(2, 1)) as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.DEVICE_REJECTED, end.result)
        assertEquals("status 1", end.detail)
        assertNull(end.stop)
    }

    @Test
    fun emptyLegacyReplyUsesJieliSupportQueryBeforeAnnouncingFile() {
        val data = fixture()
        val upload = FaceUpload(X20FacePackage.read(data)!!)
        upload.receive(0xba, bytes(1, 0, 40))
        var response: FaceUpload.Step? = null
        FrameReader().feed(bytes(254, 234, 32, 5, 132)) { code, payload ->
            response = upload.receive(code, payload)
        }
        assertArrayEquals(Protocol.command(0xb4, 0x10), (response as FaceUpload.Step.Command).frame)
        assertFalse(upload.started)
        assertNull(upload.receive(0xb4, bytes(0x12, 88)))
        val supported = bytes(0x10, 0x73, 2, 0, 0, 0, 0, 16, 0, 88)
        assertEquals(JieliFaceSupport(1_048_576, listOf(88)), JieliFaceSupport.read(supported))
        assertArrayEquals(
            Protocol.command(0x74, 0, 0, data.size ushr 8, data.size),
            (upload.receive(0xb4, supported) as FaceUpload.Step.Command).frame,
        )
        assertArrayEquals(data, (upload.receive(0x74, bytes(0, 0)) as FaceUpload.Step.Block).data)
    }

    @Test
    fun jieliReplyMustConfirmTheTemplateAndFitTheFile() {
        val data = fixture()
        fun waiting(): FaceUpload =
            FaceUpload(X20FacePackage.read(data)!!).apply {
                receive(0xba, bytes(1, 0, 40))
                receive(0x84, bytes())
            }
        val otherTemplate = waiting()
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.INCOMPATIBLE),
            otherTemplate.receive(0xb4, bytes(0x10, 0, 0, 0, 0, 0, 0, 16, 0, 24)),
        )
        assertFalse(otherTemplate.started)
        val small = waiting()
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.TOO_LARGE),
            small.receive(0xb4, bytes(0x10, 0, 0, 0, 0, 0, 8, 0, 0, 88)),
        )
        assertFalse(small.started)
        assertNull(JieliFaceSupport.read(bytes(0x10, 88)))
    }

    @Test
    fun x20BlockSizeReplyToBoardQueryStillRequiresLiveTemplate() {
        val data = fixture()
        val file = X20FacePackage.read(data)!!
        val upload = FaceUpload(file)
        // The user’s log showed a 10,240-byte block-size reply to the first BA command.
        val observedReply = bytes(254, 234, 32, 8, 186, 1, 0, 40)
        var response: FaceUpload.Step? = null
        FrameReader().feed(observedReply) { code, payload ->
            response = upload.receive(code, payload)
        }
        assertArrayEquals(Protocol.command(0x84), (response as FaceUpload.Step.Command).frame)
        assertFalse(upload.started)
        val announced = upload.receive(0x84, template) as FaceUpload.Step.Command
        assertArrayEquals(
            Protocol.command(0x74, 0, 0, data.size ushr 8, data.size),
            announced.frame,
        )
        assertArrayEquals(data, (upload.receive(0x74, bytes(0, 0)) as FaceUpload.Step.Block).data)
    }

    @Test
    fun blockSizeFirstDoesNotRelaxTemplateOrPermitInvalidSize() {
        val file = X20FacePackage.read(fixture())!!
        val wrongTemplate = FaceUpload(file)
        wrongTemplate.receive(0xba, bytes(1, 0, 40))
        assertEquals(FaceUpload.Result.PREFLIGHT_TIMEOUT, wrongTemplate.timedOut())
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.INCOMPATIBLE),
            wrongTemplate.receive(0x84, bytes(255, 255, 24)),
        )
        assertFalse(wrongTemplate.started)
        val invalidSize = FaceUpload(file)
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.INCOMPATIBLE),
            invalidSize.receive(0xba, bytes(1, 0, 0)),
        )
    }

    private val board = bytes(0, 'J'.code, '6'.code, 'O'.code, 6, 1, 0)
    private val template = bytes(255, 255, 88)

    private fun fixture(backgroundRow: ByteArray = bytes(0)): ByteArray {
        val background = 36
        val preview = (background + 466 * (4 + backgroundRow.size) + 3) and -4
        val data = ByteArray(preview + 1400)
        fun put(at: Int, number: Int, length: Int = 4) {
            for (i in 0 until length) data[at + i] = (number ushr (8 * i)).toByte()
        }
        put(0, 0xffff0023.toInt())
        put(4, preview)
        put(8, 280, 2)
        put(10, 280, 2)
        data[12] = 1
        put(18, background)
        put(22, 466, 2)
        put(24, 466, 2)
        for ((start, rows, row) in
            listOf(Triple(background, 466, backgroundRow), Triple(preview, 280, bytes(0)))) {
            for (i in 0 until rows) {
                val offset = rows * 4 + i * row.size
                put(start + i * 4, (row.size shl 21) or offset)
                row.copyInto(data, start + offset)
            }
        }
        return data
    }

    private fun ready(
        data: ByteArray,
        blockSize: Int,
        order: FaceChecksumOrder = FaceChecksumOrder.LITTLE_ENDIAN,
    ): Pair<FaceUpload, X20FacePackage> {
        val file = X20FacePackage.read(data)!!
        val upload = FaceUpload(file, order)
        assertArrayEquals(Protocol.command(0xba, 0), upload.start().frame)
        assertArrayEquals(
            Protocol.command(0x84),
            (upload.receive(0xba, board) as FaceUpload.Step.Command).frame,
        )
        assertArrayEquals(
            Protocol.command(0xba, 1),
            (upload.receive(0x84, template) as FaceUpload.Step.Command).frame,
        )
        val start =
            upload.receive(0xba, bytes(1, blockSize, blockSize ushr 8)) as FaceUpload.Step.Command
        assertArrayEquals(Protocol.command(0x74, 0, 0, data.size ushr 8, data.size), start.frame)
        return upload to file
    }

    @Test
    fun rejectsBadTablesAndNonX20Canvas() {
        val valid = fixture()
        assertNotNull(X20FacePackage.read(valid))
        assertNull(X20FacePackage.read(valid.copyOf(200)))
        assertNull(X20FacePackage.read(valid.copyOf().apply { this[22] = 240.toByte() }))
        assertNull(X20FacePackage.read(valid.copyOf().apply { this[2368 + 4] = 0 }))
        assertNull(X20FacePackage.read(valid.copyOf().apply { this[4] = 0 }))
        assertNull(X20FacePackage.read(valid.copyOf(X20FacePackage.MAX_SIZE + 1)))
    }

    @Test
    fun decodesRepeatedAndLiteralBackgroundPixelsWithAlpha() {
        val redRun = bytes(0xff, 0xff, 0xf8, 0x00)
        val row =
            redRun +
                redRun +
                redRun +
                bytes(0xd3, 0x00, 0x00, 0x00) +
                bytes(2, 0x9f, 0x07, 0xe0, 0xff, 0x00, 0x1f)
        val decoded = requireNotNull(X20FacePackage.read(fixture(row))?.backdropPixels())
        assertEquals(466 * 466, decoded.size)
        assertEquals(0xffff0000.toInt(), decoded[380])
        assertEquals(0, decoded[381])
        assertEquals(0x9f00ff00.toInt(), decoded[464])
        assertEquals(0xff0000ff.toInt(), decoded.last())
        // A transport-acceptable row can still be unsupported for template decoding.
        assertNull(X20FacePackage.read(fixture(row.copyOf(row.size - 1)))!!.backdropPixels())
        assertNull(X20FacePackage.read(fixture(row + bytes(0xff, 0xff, 0, 0)))!!.backdropPixels())
    }

    @Test
    fun doesNotStartWithoutTheSupportedBoardAndTemplate() {
        val file = X20FacePackage.read(fixture())!!
        val wrongBoard = FaceUpload(file)
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.INCOMPATIBLE),
            wrongBoard.receive(0xba, board.copyOf().apply { this[4] = 3 }),
        )
        assertFalse(wrongBoard.started)
        val wrongTemplate = FaceUpload(file)
        wrongTemplate.receive(0xba, board)
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.INCOMPATIBLE),
            wrongTemplate.receive(0x84, bytes(255, 255, 24)),
        )
        assertFalse(wrongTemplate.started)
        val noBlockSize = FaceUpload(file)
        noBlockSize.receive(0xba, board)
        noBlockSize.receive(0x84, template)
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.INCOMPATIBLE),
            noBlockSize.receive(0xba, bytes(1, 0, 0)),
        )
    }

    @Test
    fun sendsRequestedBytesAndWaitsForInstallAcknowledgement() {
        val data = fixture()
        val blockSize = 512
        val (upload, file) = ready(data, blockSize)
        val received = java.io.ByteArrayOutputStream()
        var i = 0
        while (i * blockSize < data.size) {
            val block = upload.receive(0x74, bytes(i ushr 8, i)) as FaceUpload.Step.Block
            received.write(block.data)
            i++
        }
        assertArrayEquals(data, received.toByteArray())
        assertEquals(100, upload.percent)
        val done =
            upload.receive(0x74, bytes(255, 255, file.checksum, file.checksum ushr 8))
                as FaceUpload.Step.Command
        assertArrayEquals(Protocol.command(0x74, 0, 0, 0, 0), done.frame)
        assertEquals(FaceUpload.Result.UNCONFIRMED, upload.interrupted())
        assertNull(upload.receive(0x29, bytes(1)))
        assertEquals(
            FaceUpload.Step.End(FaceUpload.Result.INSTALLED),
            upload.receive(0xb4, bytes(2, 0)),
        )
    }

    @Test
    fun abortsOnMissingBlocksOrMismatchedChecksum() {
        val data = fixture()
        val (early, expected) = ready(data, 4096)
        var stop =
            early.receive(0x74, bytes(255, 255, expected.checksum, expected.checksum ushr 8))
                as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.INCOMPLETE, stop.result)
        assertTrue(stop.detail!!.contains("0/${data.size}"))
        assertArrayEquals(Protocol.command(0x74, 255, 255, 255, 255), stop.stop)
        val (bad, _) = ready(data, 4096)
        bad.receive(0x74, bytes(0, 0))
        val wrong = expected.checksum xor 1
        stop = bad.receive(0x74, bytes(255, 255, wrong, wrong ushr 8)) as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.CHECKSUM_MISMATCH, stop.result)
        assertTrue(stop.detail!!.contains(wrong.toString(16)))
        assertArrayEquals(Protocol.command(0x74, 255, 255, 255, 255), stop.stop)
    }

    @Test
    fun limitsRetriesAndRejectsLateBlockSizeChanges() {
        val data = fixture()
        val (upload, _) = ready(data, 512)
        val first = upload.receive(0x74, bytes(0, 0)) as FaceUpload.Step.Block
        val percent = upload.percent
        repeat(2) {
            assertArrayEquals(
                first.data,
                (upload.receive(0x74, bytes(0, 0)) as FaceUpload.Step.Block).data,
            )
            assertEquals(percent, upload.percent)
        }
        assertEquals(
            FaceUpload.Result.FAILED,
            (upload.receive(0x74, bytes(0, 0)) as FaceUpload.Step.End).result,
        )
        val (changed, _) = ready(data, 512)
        changed.receive(0x74, bytes(0, 0))
        assertEquals(
            FaceUpload.Result.FAILED,
            (changed.receive(0xba, bytes(1, 0, 4)) as FaceUpload.Step.End).result,
        )
    }
}
