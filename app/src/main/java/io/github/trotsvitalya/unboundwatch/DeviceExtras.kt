package io.github.trotsvitalya.unboundwatch

import android.content.*
import android.content.pm.PackageManager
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
import java.time.*
import kotlin.math.*
import kotlinx.coroutines.*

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
