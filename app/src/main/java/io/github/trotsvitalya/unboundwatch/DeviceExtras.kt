package io.github.trotsvitalya.unboundwatch

import android.content.*
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.provider.CalendarContract.Instances
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.net.URL
import java.time.*
import javax.net.ssl.HttpsURLConnection
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import org.json.JSONObject

data class Event(val name: String, val start: Long, val end: Long, val allDay: Boolean) {
    fun packet(): ByteArray {
        val text = name.utf8(100)
        val a = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault())
        val b = Instant.ofEpochMilli(end).atZone(ZoneId.systemDefault())
        val times = if (allDay) bytes(0, 0, 23, 59) else bytes(a.hour, a.minute, b.hour, b.minute)
        return Protocol.frame(
            185,
            bytes(8, 0, 0, text.size) + text + times + (start / 1000).toInt().le(),
        )
    }
}

@Composable
fun CalendarEvents(w: WatchModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Event>?>(null) }
    var selected by remember { mutableStateOf<Event?>(null) }
    val permission = android.Manifest.permission.READ_CALENDAR
    fun load() {
        scope.launch {
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED)
                return@launch
            list =
                runCatching {
                        withContext(Dispatchers.IO) {
                            val now = System.currentTimeMillis()
                            val columns =
                                arrayOf(
                                    Instances.TITLE,
                                    Instances.BEGIN,
                                    Instances.END,
                                    Instances.ALL_DAY,
                                )
                            Instances.query(
                                    context.contentResolver,
                                    columns,
                                    now,
                                    now + 7 * 86400000L,
                                )
                                .use { cursor ->
                                    buildList {
                                        while (size < 30 && cursor != null && cursor.moveToNext()) {
                                            val name = cursor.getString(0) ?: continue
                                            add(
                                                Event(
                                                    name,
                                                    cursor.getLong(1),
                                                    cursor.getLong(2),
                                                    cursor.getInt(3) == 1,
                                                )
                                            )
                                        }
                                    }
                                }
                        }
                    }
                    .getOrElse {
                        w.notice = R.string.io_error
                        emptyList()
                    }
        }
    }
    val request = rememberLauncherForActivityResult(RequestPermission()) { if (it) load() }
    Hint(tr(R.string.calendar_tip))
    Line(tr(R.string.read_calendar)) {
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) load()
        else request.launch(permission)
    }
    if (list?.isEmpty() == true) Hint(tr(R.string.empty_data))
    list?.forEach { e -> Line(timestamp(e.start) + " · " + e.name) { selected = e } }
    selected?.let { event ->
        Confirm(tr(R.string.overwrite) + "\n" + event.name, { w.send(event.packet()) }) {
            selected = null
        }
    }
}

private fun thumbnail(link: String): ImageBitmap? {
    val url = URL(link)
    if (
        url.protocol != "https" ||
            !(url.host.endsWith(".moyoung.com") || url.host.endsWith(".crrepa.com"))
    )
        return null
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
    version.startsWith("MOY-J602-") && 88 in templates

internal fun faceCatalogueUrl(
    version: String,
    templates: List<Int>,
    versions: Pair<Int, Int>?,
): String? {
    if (!version.matches(Regex("MOY-[A-Za-z0-9]+-[0-9.]+"))) return null
    if (templates.isEmpty() || templates.any { it !in 1..255 }) return null
    val selected = templates.distinct().joinToString(",")
    val query = "lang=en&tpls=$selected&fv=$version&per_page=6&p=1&max_size=1048576"
    val base = "https://api-cdn.moyoung.com/faces"
    if (x20Catalogue(version, templates)) {
        // The vendor catalogue also serves part of the list over a 0/0 capability query.
        val (api, feature) = versions ?: (0 to 0)
        if (api !in 0..255 || feature !in 0..255) return null
        return "$base/new/tag-face-list?$query&api_ver=$api&func_ver=$feature"
    }
    return "$base/v3/list?$query&tested=yes&tag_id=0&ver="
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

@Composable
fun Catalogue(w: WatchModel) {
    val scope = rememberCoroutineScope()
    val reported = w.state.info.values.firstOrNull { it.startsWith("MOY-") }
    val versionHint = reported ?: x20SampleFirmware
    var version by remember(versionHint) { mutableStateOf(versionHint) }
    val templates = catalogueTemplates(version, w.state.templates)
    var busy by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf<List<FaceCategory>?>(null) }
    var categoryIndex by remember { mutableIntStateOf(0) }

    Hint(tr(R.string.catalogue_tip))
    if (templates.isNotEmpty()) Hint(tr(R.string.face_templates, templates.joinToString(", ")))
    OutlinedTextField(
        version,
        {
            version = it.trim().take(40)
            categories = null
        },
        enabled = !busy,
        label = { Text(tr(R.string.version)) },
    )
    Action(R.string.catalogue, !busy && faceCatalogueUrl(version, templates, null) != null) {
        val chosenVersion = version
        val chosenTemplates = templates
        val newer = x20Catalogue(chosenVersion, chosenTemplates)
        scope.launch {
            busy = true
            categories = null
            categoryIndex = 0
            try {
                val caps =
                    if (newer && w.readFaceCatalogueVersions()) {
                        withTimeoutOrNull(1_500) {
                            snapshotFlow { w.state.faceCatalogueVersions }.filterNotNull().first()
                        }
                    } else w.state.faceCatalogueVersions
                val url = checkNotNull(faceCatalogueUrl(chosenVersion, chosenTemplates, caps))
                categories = withContext(Dispatchers.IO) { readCatalogue(url, newer) }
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
    val options = categories
    if (options?.isEmpty() == true) Hint(tr(R.string.no_faces))
    if (options != null && options.size > 1) {
        Choices(options.map { it.name }, categoryIndex) { categoryIndex = it }
    }
    val faces = options?.getOrNull(categoryIndex)?.faces.orEmpty()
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
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        faces.forEach { face ->
            val label = face.name.ifBlank { "#${face.id}" }
            Column(Modifier.width(116.dp).padding(6.dp)) {
                previews[face.id]?.let { Image(it, label, Modifier.size(100.dp)) }
                Hint(label)
            }
        }
    }
}
