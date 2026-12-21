package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class WatchFacesTest {
    @Test
    fun normalizesX20CatalogueAliasWithoutChangingOtherModels() {
        assertEquals(x20SampleFirmware, catalogueFirmware(" moy-j6o2-2.0.0 "))
        assertEquals(listOf(88), catalogueTemplates("MOY-J6O2-2.0.0", emptyList()))
        assertTrue(
            faceCatalogueUrl("MOY-J6O2-2.0.0", listOf(88), null)!!.contains("fv=$x20SampleFirmware")
        )
        assertEquals("MOY-OTHER-2.0.0", catalogueFirmware("MOY-OTHER-2.0.0"))
    }

    @Test
    fun detailRequestsUseSelectedFaceAndCatalogueVersions() {
        val url = faceDetailUrl(627, "MOY-J6O2-2.0.0", true, 4 to 7)!!
        assertTrue(
            url.endsWith(
                "id=627&lang=en&fv=$x20SampleFirmware&max_size=1048576&api_ver=4&func_ver=7"
            )
        )
        assertTrue(url.contains("/faces/new/face-detail?"))
        assertTrue(
            faceDetailUrl(627, x20SampleFirmware, false, null)!!.contains("/faces/v3/face-detail?")
        )
        assertNull(faceDetailUrl(0, x20SampleFirmware, true, null))
        assertNull(faceDetailUrl(627, "MOY-J602-2.0.0&id=8", true, null))
    }

    @Test
    fun assetDownloadsKeepVendorQueryAndRejectForeignUrls() {
        val url = "https://qn-hscdn2.moyoung.com/green.bin?token=a%2Bb%3D"
        assertEquals(url, faceAssetUrl(url)!!.toExternalForm())
        assertNull(faceAssetUrl("http://qn-hscdn2.moyoung.com/green.bin"))
        assertNull(faceAssetUrl("https://moyoung.com.example.org/green.bin"))
        assertNull(faceAssetUrl("https://other.example@qn-hscdn2.moyoung.com/green.bin"))
        assertNull(faceAssetUrl("https://qn-hscdn2.moyoung.com:8080/green.bin"))
    }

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
        val next = faceCategoryPageUrl(url, 7, 2)
        assertTrue(next.contains("/faces/new/face-list?"))
        assertTrue(next.contains("per_page=100&p=2&"))
        assertTrue(next.endsWith("api_ver=4&func_ver=7&tag_id=7"))
    }

    @Test
    fun catalogueSearchDeduplicatesAcrossCategoriesAndMatchesNamesOrIds() {
        val green = CatalogueFace(627, "Gréen Time", "")
        val alpine = CatalogueFace(39, "Alpine", "")
        val session =
            CatalogueSession(
                x20SampleFirmware,
                listOf(88),
                true,
                null,
                listOf(
                    FaceCategory(1, "New", listOf(green)),
                    FaceCategory(7, "Classic", listOf(green, alpine)),
                ),
            )
        assertEquals(listOf(green, alpine), session.matching(null, ""))
        assertEquals(listOf(green), session.matching(null, "GREEN time"))
        assertEquals(listOf(green), session.matching(null, "#627"))
        assertEquals(listOf(alpine), session.matching(null, "39"))
        assertTrue(session.matching(1, "alpine").isEmpty())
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
