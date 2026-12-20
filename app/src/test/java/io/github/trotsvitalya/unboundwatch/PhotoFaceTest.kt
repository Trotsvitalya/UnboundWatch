package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class PhotoFaceTest {
    private val layout =
        PhotoFaceLayout(true, PhotoFaceField.DATE, PhotoFaceField.STEPS, 0xffff0000.toInt())

    private fun photo() =
        X20PhotoPackage.create(
            IntArray(photoFaceSize * photoFaceSize) { 0xffff0000.toInt() },
            IntArray(photoThumbSize * photoThumbSize) { 0xff0000ff.toInt() },
            layout,
        )

    private fun reply(settings: ByteArray, compression: Int = 255) =
        settings + bytes(1, 210, 1, 24, 1, 210, 1, 24, compression)

    private val oldSettings = bytes(0, 0, 0, 255, 255) + ByteArray(32)

    @Test
    fun encodesOriginalRgb565AndLayout() {
        val face = photo()
        assertEquals(591112, face.size)
        val image = face.block(0, face.size)
        assertArrayEquals(bytes(0xf8, 0), image.copyOfRange(0, 2))
        assertArrayEquals(bytes(0, 0x1f), image.copyOfRange(image.size - 2, image.size))
        assertArrayEquals(bytes(1, 1, 4, 0xf8, 0), face.settings.copyOfRange(0, 5))
        assertTrue(face.settings.drop(5).all { it.u() <= 15 })
        assertEquals(0x0822, photoRgb565(0xff080408.toInt()))
        assertFalse(PhotoLayoutReply.read(reply(oldSettings, 5))!!.rawRgb565)
        assertNull(PhotoLayoutReply.read(oldSettings))
    }

    @Test
    fun photoTransferUsesPhotoCommandsAndVerifiesSlotAndLayout() {
        val face = photo()
        val upload = FaceUpload(face, FaceChecksumOrder.BIG_ENDIAN)
        fun frame(step: FaceUpload.Step?) = (step as FaceUpload.Step.Command).frame
        assertArrayEquals(Protocol.command(0x39), upload.start().frame)
        assertArrayEquals(
            Protocol.command(0xba, 1),
            frame(upload.receive(0x39, reply(oldSettings))),
        )
        assertArrayEquals(
            Protocol.frame(0x38, face.settings),
            frame(upload.receive(0xba, bytes(1, 0, 40))),
        )
        assertArrayEquals(Protocol.command(0x6e, 0, 9, 5, 8), frame(upload.afterControlWrite(0x38)))
        for (index in 0 until 58) {
            assertArrayEquals(
                face.block(index, 10240),
                (upload.receive(0x6e, bytes(0, index)) as FaceUpload.Step.Block).data,
            )
        }
        assertEquals(100, upload.percent)
        assertArrayEquals(
            Protocol.command(0x6e, 0, 0, 0, 0),
            frame(upload.receive(0x6e, bytes(255, 255, face.checksum ushr 8, face.checksum))),
        )
        assertArrayEquals(Protocol.command(0x19, 1), frame(upload.afterControlWrite(0x6e)))
        assertArrayEquals(Protocol.command(0x29), frame(upload.afterControlWrite(0x19)))
        assertArrayEquals(Protocol.command(0x39), frame(upload.afterControlWrite(0x29)))
        assertNull(upload.receive(0x39, reply(oldSettings)))
        assertNull(upload.receive(0x29, bytes(1)))
        assertEquals(FaceUpload.Result.UNCONFIRMED, upload.timedOut())
        val result = upload.receive(0x39, reply(face.settings)) as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.INSTALLED, result.result)
    }

    @Test
    fun unsupportedLayoutsStopBeforeWritesAndAbortRestoresOriginalSettings() {
        val face = photo()
        val wrong = FaceUpload(face)
        val blocked = wrong.receive(0x39, reply(oldSettings, 5)) as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.INCOMPATIBLE, blocked.result)
        assertFalse(wrong.started)
        assertNull(blocked.stop)
        assertNull(blocked.restoreLayout)

        val upload = FaceUpload(face)
        upload.receive(0x39, reply(oldSettings))
        upload.receive(0xba, bytes(1, 0, 40))
        upload.afterControlWrite(0x38)
        val wrongCrc = upload.receive(0x6e, bytes(255, 255, 0, 0)) as FaceUpload.Step.End
        assertEquals(FaceUpload.Result.INCOMPLETE, wrongCrc.result)
        assertArrayEquals(Protocol.command(0x6e, 255, 255, 255, 255), wrongCrc.stop)
        assertArrayEquals(Protocol.frame(0x38, oldSettings), wrongCrc.restoreLayout)
    }
}
