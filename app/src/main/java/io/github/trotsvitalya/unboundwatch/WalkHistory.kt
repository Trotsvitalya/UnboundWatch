package io.github.trotsvitalya.unboundwatch

import android.content.ContentValues
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.unit.dp
import java.time.Instant
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONArray

internal data class WalkPoint(val lat: Double, val lon: Double, val at: Long)

internal data class WalkSummary(
    val ended: Long,
    val started: Long,
    val elapsedMs: Long,
    val metres: Int,
)

internal fun walkPace(elapsedMs: Long, metres: Int): Long? =
    if (metres > 0) (elapsedMs / metres).takeIf { it > 0 } else null

internal fun elapsedLabel(seconds: Long): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)

internal fun Journal.saveWalk(summary: WalkSummary, route: List<WalkPoint>) {
    require(route.size >= 2 && summary.metres > 0 && summary.elapsedMs > 0)
    val db = writableDatabase
    val serialized = JSONArray()
    route.forEach { serialized.put(JSONArray().put(it.lat).put(it.lon).put(it.at)) }
    val values =
        ContentValues().apply {
            put("ended", summary.ended)
            put("started", summary.started)
            put("elapsed", summary.elapsedMs)
            put("metres", summary.metres)
            put("route", serialized.toString())
        }
    db.beginTransaction()
    try {
        db.insertOrThrow("walks", null, values)
        db.execSQL(
            "INSERT OR REPLACE INTO readings VALUES('gps',?,?)",
            arrayOf(summary.ended, summary.metres),
        )
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
}

internal fun Journal.recentWalks(limit: Int): List<WalkSummary> =
    readableDatabase
        .rawQuery(
            "SELECT ended,started,elapsed,metres FROM walks ORDER BY ended DESC LIMIT ?",
            arrayOf(limit.toString()),
        )
        .use { rows ->
            buildList {
                while (rows.moveToNext()) add(
                    WalkSummary(rows.getLong(0), rows.getLong(1), rows.getLong(2), rows.getInt(3))
                )
            }
        }

internal fun Journal.walkRoute(id: Long): List<WalkPoint> =
    readableDatabase.rawQuery("SELECT route FROM walks WHERE ended=?", arrayOf(id.toString())).use {
        if (!it.moveToFirst()) return emptyList()
        val rows = JSONArray(it.getString(0))
        List(rows.length()) { i ->
            val p = rows.getJSONArray(i)
            WalkPoint(p.getDouble(0), p.getDouble(1), p.getLong(2))
        }
    }

internal fun Journal.deleteWalk(id: Long) {
    val db = writableDatabase
    val args = arrayOf(id.toString())
    db.beginTransaction()
    try {
        if (db.delete("walks", "ended=?", args) > 0)
            db.delete("readings", "kind='gps' AND at=?", args)
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
}

internal fun routeGpx(route: List<WalkPoint>): String = buildString {
    append(
        """<gpx version="1.1" creator="UnboundWatch" xmlns="http://www.topografix.com/GPX/1/1"><trk><trkseg>"""
    )
    route.forEach {
        append(
            """<trkpt lat="${it.lat}" lon="${it.lon}"><time>${Instant.ofEpochMilli(it.at)}</time></trkpt>"""
        )
    }
    append("</trkseg></trk></gpx>")
}

@Composable
internal fun RoutePreview(route: List<WalkPoint>) {
    if (route.size < 2) return
    val color = primary
    Canvas(Modifier.fillMaxWidth().height(150.dp).padding(6.dp)) {
        val west = route.minOf { it.lon }
        val north = route.maxOf { it.lat }
        val longitudeScale = cos(north * Math.PI / 180).coerceAtLeast(.0001)
        val width = (route.maxOf { it.lon } - west) * longitudeScale
        val height = north - route.minOf { it.lat }
        val scale = min(size.width / max(1e-8, width), size.height / max(1e-8, height))
        val centre =
            Offset(
                (size.width - width * scale).toFloat() / 2,
                (size.height - height * scale).toFloat() / 2,
            )
        fun point(p: WalkPoint) =
            centre +
                Offset(
                    ((p.lon - west) * scale * longitudeScale).toFloat(),
                    ((north - p.lat) * scale).toFloat(),
                )
        for (i in 1 until route.size) drawLine(color, point(route[i - 1]), point(route[i]), 4f)
    }
}

@Composable
internal fun WalkHistory(w: WatchModel) {
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<WalkSummary>?>(null) }
    var limit by remember { mutableIntStateOf(20) }
    var selected by remember { mutableStateOf<Long?>(null) }
    var route by remember { mutableStateOf(emptyList<WalkPoint>()) }
    var confirm by remember { mutableStateOf<Long?>(null) }
    val export =
        rememberLauncherForActivityResult(CreateDocument("application/gpx+xml")) { uri: Uri? ->
            if (uri != null && route.size >= 2) {
                val points = route
                w.file(context, uri) { routeGpx(points) }
            }
        }
    LaunchedEffect(w.walkRevision, limit) {
        try {
            rows = withContext(Dispatchers.IO) { w.db.recentWalks(limit + 1) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            w.notice = R.string.io_error
        }
    }
    LaunchedEffect(selected, w.walkRevision) {
        route = emptyList()
        val id = selected ?: return@LaunchedEffect
        try {
            route = withContext(Dispatchers.IO) { w.db.walkRoute(id) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            w.notice = R.string.io_error
        }
    }
    Fold(tr(R.string.walk_history)) {
        val list = rows
        if (list != null && list.isEmpty()) Hint(tr(R.string.empty_data))
        list.orEmpty().take(limit).forEach { walk ->
            Line(
                timestamp(walk.started) +
                    " · " +
                    "%.2f %s".format(walk.metres / 1000.0, tr(R.string.km))
            ) {
                selected = if (selected == walk.ended) null else walk.ended
                route = emptyList()
            }
            if (selected == walk.ended) {
                val duration = elapsedLabel(walk.elapsedMs / 1000)
                val pace = walkPace(walk.elapsedMs, walk.metres)?.let(::elapsedLabel) ?: "—"
                Hint(tr(R.string.walk_stats, duration, pace))
                RoutePreview(route)
                Line(tr(R.string.share_gps), route.size >= 2) {
                    export.launch("UnboundWatch-${walk.ended}.gpx")
                }
                Line(tr(R.string.walk_delete)) { confirm = walk.ended }
            }
        }
        if (list != null && list.size > limit) Line(tr(R.string.older_walks)) { limit += 20 }
    }
    confirm?.let { id ->
        Confirm(
            tr(R.string.walk_delete_confirm),
            {
                selected = null
                w.changeWalks { deleteWalk(id) }
            },
        ) {
            confirm = null
        }
    }
}
