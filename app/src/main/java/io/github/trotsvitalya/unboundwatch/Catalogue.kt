package io.github.trotsvitalya.unboundwatch

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.unit.dp
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import org.json.JSONObject

private const val catalogueBase = "https://api-cdn.moyoung.com/faces"

private fun validCatalogueFirmware(raw: String): String? =
    catalogueFirmware(raw).takeIf { it.matches(Regex("MOY-[A-Z0-9]+-[0-9]+(\\.[0-9]+)*")) }

/** Keep signed query parameters intact and accept downloads only from the vendor. */
internal fun faceAssetUrl(link: String): URL? {
    val url = runCatching { URL(link).also { it.toURI() } }.getOrNull() ?: return null
    val host = url.host.lowercase(Locale.ROOT)
    val vendor =
        host == "moyoung.com" ||
            host.endsWith(".moyoung.com") ||
            host == "crrepa.com" ||
            host.endsWith(".crrepa.com")
    return url.takeIf {
        it.protocol == "https" &&
            vendor &&
            it.userInfo == null &&
            it.ref == null &&
            it.port in listOf(-1, 443) &&
            it.path.isNotBlank()
    }
}

internal fun faceDetailUrl(
    id: Int,
    version: String,
    newer: Boolean,
    versions: Pair<Int, Int>?,
): String? {
    if (id <= 0) return null
    val normalized = validCatalogueFirmware(version) ?: return null
    val q = "id=$id&lang=en&fv=$normalized&max_size=1048576"
    if (!newer) return "$catalogueBase/v3/face-detail?$q&ver="
    val (api, feature) = versions ?: (0 to 0)
    if (api !in 0..255 || feature !in 0..255) return null
    return "$catalogueBase/new/face-detail?$q&api_ver=$api&func_ver=$feature"
}

private fun thumbnail(link: String): ImageBitmap? {
    val url = faceAssetUrl(link) ?: return null
    val c = url.openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects = false
        c.connectTimeout = 6000
        c.readTimeout = 6000
        if (c.responseCode != 200 || c.contentLength !in 1..1572864) return null
        val data =
            c.inputStream.use { stream ->
                val result = ByteArray(c.contentLength)
                java.io.DataInputStream(stream).readFully(result)
                result
            }
        val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, opt)
        if (opt.outWidth !in 1..1024 || opt.outHeight !in 1..1024) return null
        return BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap()
    } finally {
        c.disconnect()
    }
}

private data class CatalogueFace(val id: Int, val name: String, val preview: String)

private data class FaceCategory(val name: String, val faces: List<CatalogueFace>)

internal fun x20Catalogue(version: String, templates: List<Int>): Boolean =
    catalogueFirmware(version).startsWith("MOY-J602-") && 88 in templates

internal fun faceCatalogueUrl(
    version: String,
    templates: List<Int>,
    versions: Pair<Int, Int>?,
): String? {
    val normalized = validCatalogueFirmware(version) ?: return null
    if (templates.isEmpty() || templates.any { it !in 1..255 }) return null
    val selected = templates.distinct().joinToString(",")
    val query = "lang=en&tpls=$selected&fv=$normalized&per_page=6&p=1&max_size=1048576"
    if (x20Catalogue(version, templates)) {
        // The vendor catalogue also serves part of the list over a 0/0 capability query.
        val (api, feature) = versions ?: (0 to 0)
        if (api !in 0..255 || feature !in 0..255) return null
        return "$catalogueBase/new/tag-face-list?$query&api_ver=$api&func_ver=$feature"
    }
    return "$catalogueBase/v3/list?$query&tested=yes&tag_id=0&ver="
}

private fun readCatalogue(url: String, newer: Boolean): List<FaceCategory> {
    val response = JSONObject(web(url))
    val code = response.optInt("code", -1)
    if (code == -4) return emptyList()
    check(code == 0)
    fun parse(items: org.json.JSONArray?): List<CatalogueFace> = buildList {
        if (items == null) return@buildList
        for (i in 0 until minOf(6, items.length())) {
            val face = items.optJSONObject(i) ?: continue
            val id = face.optInt("id")
            if (id > 0)
                add(CatalogueFace(id, face.optString("name").take(80), face.optString("preview")))
        }
    }
    return if (newer) {
        val tags = response.optJSONArray("data") ?: return emptyList()
        buildList {
            for (i in 0 until minOf(12, tags.length())) {
                val category = tags.optJSONObject(i) ?: continue
                val faces = parse(category.optJSONArray("faces"))
                if (faces.isNotEmpty())
                    add(FaceCategory(category.optString("tag_name").take(48), faces))
            }
        }
    } else {
        val faces = parse(response.optJSONObject("data")?.optJSONArray("faces"))
        if (faces.isEmpty()) emptyList() else listOf(FaceCategory("", faces))
    }
}

private data class CatalogueSession(
    val version: String,
    val newer: Boolean,
    val versions: Pair<Int, Int>?,
    val categories: List<FaceCategory>,
)

private fun loadCataloguePackage(url: String): X20FacePackage? {
    val response = JSONObject(web(url))
    check(response.optInt("code", -1) == 0)
    val asset = response.optJSONObject("data")?.optString("file").orEmpty()
    val destination = checkNotNull(faceAssetUrl(asset))
    val request = destination.openConnection() as HttpsURLConnection
    try {
        request.instanceFollowRedirects = false
        request.connectTimeout = 10_000
        request.readTimeout = 15_000
        check(request.responseCode == 200)
        if (request.contentLengthLong > X20FacePackage.MAX_SIZE) return null
        val data = request.inputStream.use(::readFaceBytes)
        return X20FacePackage.read(data)
    } finally {
        request.disconnect()
    }
}

@Composable
internal fun Catalogue(w: WatchModel, home: () -> Unit) {
    val scope = rememberCoroutineScope()
    val versionHint = w.reportedWatchFirmware() ?: x20SampleFirmware
    var version by remember(versionHint) { mutableStateOf(catalogueFirmware(versionHint)) }
    val templates = catalogueTemplates(version, w.state.templates)
    var busy by remember { mutableStateOf(false) }
    var catalogue by remember { mutableStateOf<CatalogueSession?>(null) }
    var categoryIndex by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<CatalogueFace?>(null) }

    fun clearSelection() {
        catalogue = null
        categoryIndex = 0
        selected = null
    }

    Hint(tr(R.string.catalogue_tip))
    if (templates.isNotEmpty()) Hint(tr(R.string.face_templates, templates.joinToString(", ")))
    OutlinedTextField(
        version,
        {
            version = it.take(40)
            clearSelection()
        },
        enabled = !busy,
        label = { Text(tr(R.string.version)) },
    )
    val canLoad = faceCatalogueUrl(version, templates, null) != null
    if (!canLoad) {
        Hint(tr(R.string.face_catalogue_input))
        Line(tr(R.string.face_catalogue_x20), !busy) {
            version = x20SampleFirmware
            clearSelection()
        }
    }
    Action(R.string.catalogue, !busy && canLoad) {
        val chosenVersion = catalogueFirmware(version)
        val chosenTemplates = templates
        val newer = x20Catalogue(chosenVersion, chosenTemplates)
        scope.launch {
            busy = true
            clearSelection()
            try {
                val caps =
                    if (newer && w.readFaceCatalogueVersions()) {
                        withTimeoutOrNull(1_500) {
                            snapshotFlow { w.state.faceCatalogueVersions }.filterNotNull().first()
                        }
                    } else w.state.faceCatalogueVersions
                val url = checkNotNull(faceCatalogueUrl(chosenVersion, chosenTemplates, caps))
                catalogue =
                    withContext(Dispatchers.IO) {
                        CatalogueSession(chosenVersion, newer, caps, readCatalogue(url, newer))
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                w.notice = R.string.io_error
            } finally {
                busy = false
            }
        }
    }
    if (busy) LinearProgressIndicator()
    val session = catalogue ?: return
    val options = session.categories
    if (options.isEmpty()) Hint(tr(R.string.no_faces))
    if (options.size > 1) {
        Choices(options.map { it.name }, categoryIndex) {
            categoryIndex = it
            selected = null
        }
    }
    val faces = options.getOrNull(categoryIndex)?.faces.orEmpty()
    val previews by
        produceState(emptyMap<Int, ImageBitmap?>(), faces) {
            value = emptyMap()
            if (faces.isNotEmpty())
                value = coroutineScope {
                    faces
                        .map { face ->
                            async(Dispatchers.IO) {
                                face.id to runCatching { thumbnail(face.preview) }.getOrNull()
                            }
                        }
                        .awaitAll()
                        .toMap()
                }
        }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        faces.forEach { face ->
            val label = face.name.ifBlank { "#${face.id}" }
            val color =
                if (selected?.id == face.id) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            Card(
                onClick = { selected = face },
                modifier = Modifier.width(116.dp),
                colors = CardDefaults.cardColors(containerColor = color),
            ) {
                Column(Modifier.padding(8.dp)) {
                    previews[face.id]?.let { Image(it, label, Modifier.size(100.dp)) }
                    Text(label)
                }
            }
        }
    }
    selected?.let { face ->
        key(session.version, session.versions, face.id) {
            CatalogueSelection(w, home, session, face)
        }
    }
}

@Composable
private fun CatalogueSelection(
    w: WatchModel,
    home: () -> Unit,
    session: CatalogueSession,
    face: CatalogueFace,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf<X20FacePackage?>(null) }
    var error by remember { mutableIntStateOf(0) }
    Title(face.name.ifBlank { "#${face.id}" })
    if (ready == null) {
        Action(R.string.face_catalogue_download, !loading && w.facePhase == null) {
            scope.launch {
                loading = true
                error = 0
                try {
                    val url =
                        checkNotNull(
                            faceDetailUrl(face.id, session.version, session.newer, session.versions)
                        )
                    ready = withContext(Dispatchers.IO) { loadCataloguePackage(url) }
                    if (ready == null) error = R.string.face_install_format
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = R.string.face_catalogue_download_error
                } finally {
                    loading = false
                }
            }
        }
    }
    if (loading) LinearProgressIndicator()
    if (error != 0) Hint(tr(error))
    ready?.let { InstallFaceAction(w, it, home, catalogueFaceId = face.id) }
}
