package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class WatchFacesTest {
    @Test
    fun x20CatalogueUsesTaggedEndpointAndDeviceCapabilityVersions() {
        val url = faceCatalogueUrl(x20SampleFirmware, listOf(88), 4 to 7)!!
        assertTrue(url.contains("/faces/new/tag-face-list?"))
        assertTrue(url.contains("tpls=88"))
        assertTrue(url.contains("api_ver=4&func_ver=7"))
        assertTrue(
            faceCatalogueUrl(x20SampleFirmware, listOf(88), null)!!.endsWith("api_ver=0&func_ver=0")
        )
        assertFalse(url.contains("tag_id="))
    }

    @Test
    fun preservesLegacyCatalogueForOtherModels() {
        val url = faceCatalogueUrl("MOY-OTHER-2.0.0", listOf(40), null)!!
        assertTrue(url.contains("/faces/v3/list?"))
        assertNull(faceCatalogueUrl("MOY-J602-2.0.0&extra=1", listOf(88), null))
        assertNull(faceCatalogueUrl(x20SampleFirmware, emptyList(), null))
    }

    @Test
    fun onlySlotsReportedByTheWatchAreSelectable() {
        val installed = Protocol.faces(bytes(1, 3, 0, 0, 0, 9, 8, 0, 0, 66, 255, 0, 0, 0))
        assertEquals(listOf(0, 8), installed)
        assertArrayEquals(bytes(254, 234, 16, 6, 25, 8), selectFaceCommand(8, installed))
        assertNull(selectFaceCommand(66, installed))
        assertNull(selectFaceCommand(0, null))
        assertNull(selectFaceCommand(255, listOf(255)))
    }

    @Test
    fun activeSlotNeedsADeviceResponse() {
        assertEquals(0, activeFace(bytes(0)))
        assertEquals(8, activeFace(bytes(8)))
        assertNull(activeFace(bytes()))
        assertNull(activeFace(bytes(255)))
    }

    @Test
    fun defaultCatalogueTemplateIsScopedToTheX20FirmwareFamily() {
        assertEquals(listOf(88), catalogueTemplates(x20SampleFirmware, emptyList()))
        assertEquals(emptyList<Int>(), catalogueTemplates("MOY-OTHER-2.0.0", emptyList()))
        assertEquals(listOf(94, 103), catalogueTemplates(x20SampleFirmware, listOf(94, 103, 94, 0)))
    }

    @Test
    fun detectsObservedHeaderDimensionsWithoutInferringCompatibility() {
        val header = bytes(0x23, 0, 255, 255, 0, 0, 0, 0, 0x18, 1, 0x18, 1)
        assertEquals(FaceHeader(280, 280), FaceHeader.read(header))
        assertNull(FaceHeader.read(header.copyOf(10)))
        header[2] = 0
        assertNull(FaceHeader.read(header))
    }
}
