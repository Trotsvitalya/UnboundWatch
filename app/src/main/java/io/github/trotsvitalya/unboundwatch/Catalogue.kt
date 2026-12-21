package io.github.trotsvitalya.unboundwatch

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.net.URL
import java.text.Normalizer
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

private const val catalogueBase = "https://api-cdn.moyoung.com/faces"
private const val cataloguePageSize = 100
private const val cataloguePageLimit = 25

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
        opt.inJustDecodeBounds = false
        opt.inSampleSize = 1
        while (maxOf(opt.outWidth, opt.outHeight) / opt.inSampleSize > 256) opt.inSampleSize *= 2
        return BitmapFactory.decodeByteArray(data, 0, data.size, opt)?.asImageBitmap()
    } finally {
        c.disconnect()
    }
}

internal data class CatalogueFace(val id: Int, val name: String, val preview: String) {
    val label: String
        get() = name.ifBlank { "#$id" }

    val searchableName: String = searchText(name)
}

internal data class FaceCategory(val id: Int, val name: String, val faces: List<CatalogueFace>)

private val accentMarks = Regex("\\p{M}+")
private val querySpaces = Regex("\\s+")

private fun searchText(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(accentMarks, "")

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
    val query = "lang=en&tpls=$selected&fv=$normalized&max_size=1048576"
    if (x20Catalogue(version, templates)) {
        // The vendor catalogue also serves part of the list over a 0/0 capability query.
        val (api, feature) = versions ?: (0 to 0)
        if (api !in 0..255 || feature !in 0..255) return null
        return "$catalogueBase/new/tag-face-list?$query&per_page=$cataloguePageSize&p=1&api_ver=$api&func_ver=$feature"
    }
    return "$catalogueBase/v3/list?$query&per_page=6&p=1&tested=yes&tag_id=0&ver="
}

internal fun faceCategoryPageUrl(indexUrl: String, category: Int, page: Int): String {
    require(category > 0 && page in 1..cataloguePageLimit)
    return indexUrl
        .replace("/new/tag-face-list?", "/new/face-list?")
        .replace("&p=1&", "&p=$page&") + "&tag_id=$category"
}

private fun parseFaces(items: JSONArray?): List<CatalogueFace> = buildList {
    if (items == null) return@buildList
    for (i in 0 until items.length()) {
        val face = items.optJSONObject(i) ?: continue
        val id = face.optInt("id")
        if (id > 0)
            add(CatalogueFace(id, face.optString("name").take(80), face.optString("preview")))
    }
}

private suspend fun readCatalogue(url: String, newer: Boolean): List<FaceCategory> {
    val response = JSONObject(web(url))
    val code = response.optInt("code", -1)
    if (code == -4) return emptyList()
    check(code == 0)
    if (!newer) {
        val faces = parseFaces(response.optJSONObject("data")?.optJSONArray("faces"))
        return if (faces.isEmpty()) emptyList() else listOf(FaceCategory(0, "", faces))
    }

    val tags = response.getJSONArray("data")
    val requests = Semaphore(4)
    return coroutineScope {
        (0 until minOf(32, tags.length()))
            .mapNotNull { tags.optJSONObject(it) }
            .filter { it.optInt("id") > 0 }
            .distinctBy { it.optInt("id") }
            .map { tag ->
                async {
                    requests.withPermit {
                        val category = tag.getInt("id")
                        val faces = readCategory(url, category)
                        FaceCategory(category, tag.optString("tag_name").take(48), faces)
                    }
                }
            }
            .awaitAll()
            .filter { it.faces.isNotEmpty() }
    }
}

private suspend fun readCategory(indexUrl: String, category: Int): List<CatalogueFace> {
    val faces = LinkedHashMap<Int, CatalogueFace>()
    var fetched = 0
    for (page in 1..cataloguePageLimit) {
        currentCoroutineContext().ensureActive()
        val response = JSONObject(web(faceCategoryPageUrl(indexUrl, category, page)))
        if (response.optInt("code", -1) == -4) return faces.values.toList()
        check(response.optInt("code", -1) == 0)
        val items = response.getJSONArray("data")
        val total = response.getInt("total")
        fetched += items.length()
        val previous = faces.size
        parseFaces(items).forEach { faces.putIfAbsent(it.id, it) }
        if (fetched >= total || items.length() == 0) return faces.values.toList()
        check(faces.size > previous)
    }
    error("Catalogue category exceeded the page limit")
}

internal data class CatalogueSession(
    val version: String,
    val templates: List<Int>,
    val newer: Boolean,
    val versions: Pair<Int, Int>?,
    val categories: List<FaceCategory>,
) {
    private val all = categories.flatMap { it.faces }.distinctBy { it.id }

    fun matching(category: Int?, query: String): List<CatalogueFace> {
        val source =
            if (category == null) all else categories.find { it.id == category }?.faces.orEmpty()
        val terms = searchText(query).trim().split(querySpaces).filter { it.isNotEmpty() }
        return if (terms.isEmpty()) source
        else
            source.filter { face ->
                terms.all { term ->
                    if (term.startsWith("#")) term.drop(1) == face.id.toString()
                    else term == face.id.toString() || term in face.searchableName
                }
            }
    }
}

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
internal fun Catalogue(w: WatchModel, home: () -> Unit, openStudio: (X20FaceTemplate?) -> Unit) {
    val scope = rememberCoroutineScope()
    val versionHint = w.reportedWatchFirmware() ?: x20SampleFirmware
    var version by rememberSaveable(versionHint) { mutableStateOf(catalogueFirmware(versionHint)) }
    val templates = catalogueTemplates(version, w.state.templates)
    var busy by remember { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf<Int?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<CatalogueFace?>(null) }

    fun clearSelection() {
        w.faceCatalogue = null
        category = null
        query = ""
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
                w.faceCatalogue =
                    withContext(Dispatchers.IO) {
                        CatalogueSession(
                            chosenVersion,
                            chosenTemplates,
                            newer,
                            caps,
                            readCatalogue(url, newer),
                        )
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
    if (busy) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Hint(tr(R.string.face_catalogue_loading))
    }
    val session =
        w.faceCatalogue?.takeIf {
            it.version == catalogueFirmware(version) && it.templates == templates
        } ?: return
    val options = session.categories
    if (options.isEmpty()) {
        Hint(tr(R.string.no_faces))
        return
    }
    val selectedCategory = category?.takeIf { id -> options.any { it.id == id } }
    OutlinedTextField(
        query,
        { query = it.take(80) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(tr(R.string.face_catalogue_search)) },
        singleLine = true,
    )
    if (options.size > 1) {
        Choices(
            listOf(tr(R.string.face_catalogue_all)) + options.map { it.name },
            options.indexOfFirst { it.id == selectedCategory } + 1,
        ) {
            category = options.getOrNull(it - 1)?.id
        }
    }
    val faces =
        remember(session, selectedCategory, query) { session.matching(selectedCategory, query) }
    Hint(
        if (faces.isEmpty()) tr(R.string.face_catalogue_empty)
        else tr(R.string.face_catalogue_results, faces.size)
    )
    val grid = rememberLazyGridState()
    LaunchedEffect(query, selectedCategory) { if (faces.isNotEmpty()) grid.scrollToItem(0) }
    val images = remember(session) { LruCache<String, ImageBitmap>(32) }
    val fetches = remember { Semaphore(4) }
    if (faces.isNotEmpty()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(100.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
            state = grid,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(faces, key = { it.id }) { face ->
                val image by
                    produceState(images.get(face.preview), face.preview) {
                        if (value == null && face.preview.isNotBlank()) {
                            value =
                                fetches.withPermit {
                                    images.get(face.preview)
                                        ?: withContext(Dispatchers.IO) {
                                                runCatching { thumbnail(face.preview) }.getOrNull()
                                            }
                                            ?.also { images.put(face.preview, it) }
                                }
                        }
                    }
                Card(onClick = { selected = face }) {
                    Column(Modifier.padding(8.dp)) {
                        Box(
                            Modifier.fillMaxWidth().height(80.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            image?.let { Image(it, null, Modifier.fillMaxSize()) }
                        }
                        Text(face.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    selected?.let { face ->
        key(session.version, session.versions, face.id) {
            AlertDialog(
                onDismissRequest = { selected = null },
                title = { Text(face.label) },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CatalogueSelection(w, home, session, face, openStudio)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { selected = null }) { Text(tr(R.string.done)) }
                },
            )
        }
    }
}

@Composable
private fun CatalogueSelection(
    w: WatchModel,
    home: () -> Unit,
    session: CatalogueSession,
    face: CatalogueFace,
    openStudio: (X20FaceTemplate?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf<X20FacePackage?>(null) }
    var error by remember { mutableIntStateOf(0) }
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
    ready?.let {
        FaceTemplateAction(it, face.label, w.facePhase == null, openStudio)
        InstallFaceAction(w, it, home, catalogueFaceId = face.id)
    }
}
