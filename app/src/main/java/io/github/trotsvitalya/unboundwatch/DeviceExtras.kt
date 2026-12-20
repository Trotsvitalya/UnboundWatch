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

@Composable
fun Catalogue(w: WatchModel) {
    val scope = rememberCoroutineScope()
    val reported = w.state.info.values.firstOrNull { it.startsWith("MOY-") }
    val versionHint = reported ?: x20SampleFirmware
    var version by remember(versionHint) { mutableStateOf(versionHint) }
    val templates = catalogueTemplates(version, w.state.templates)
    var busy by remember { mutableStateOf(false) }
    var faces by remember { mutableStateOf<List<Pair<Int, ImageBitmap?>>?>(null) }
    Hint(tr(R.string.catalogue_tip))
    if (templates.isNotEmpty()) Hint(tr(R.string.face_templates, templates.joinToString(", ")))
    OutlinedTextField(
        version,
        { version = it.trim().take(40) },
        label = { Text(tr(R.string.version)) },
    )
    Action(
        R.string.catalogue,
        !busy && templates.isNotEmpty() && version.matches(Regex("MOY-[A-Za-z0-9]+-[0-9.]+")),
    ) {
        val url =
            "https://api-cdn.moyoung.com/faces/v3/list?lang=en&tpls=${templates.joinToString(",")}&fv=$version&per_page=6&p=1&tested=yes&tag_id=0&ver=&max_size=1048576"
        scope.launch {
            busy = true
            faces = null
            faces =
                runCatching {
                        withContext(Dispatchers.IO) {
                            val response = JSONObject(web(url))
                            val code = response.optInt("code", -1)
                            check(code == 0 || code == -4)
                            val result = response.optJSONObject("data")?.optJSONArray("faces")
                            if (result == null) emptyList()
                            else
                                List(minOf(6, result.length())) { i ->
                                    val face = result.getJSONObject(i)
                                    face.getInt("id") to
                                        runCatching { thumbnail(face.getString("preview")) }
                                            .getOrNull()
                                }
                        }
                    }
                    .getOrElse {
                        if (it is CancellationException) throw it
                        w.notice = R.string.io_error
                        null
                    }
            busy = false
        }
    }
    if (busy) LinearProgressIndicator()
    if (faces?.isEmpty() == true) Hint(tr(R.string.no_faces))
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        faces?.forEach { (id, image) ->
            Column(Modifier.padding(6.dp)) {
                if (image != null) Image(image, "#$id", Modifier.size(100.dp))
                Hint("#$id")
            }
        }
    }
}
