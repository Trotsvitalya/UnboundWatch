package io.github.trotsvitalya.unboundwatch

import android.Manifest.permission
import android.content.*
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.*
import android.net.Uri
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

@Composable
fun GpsWalk(w: WatchModel) {
    val context = LocalContext.current
    val manager = context.getSystemService(LocationManager::class.java)
    var recording by remember { mutableStateOf(false) }
    val route = remember { mutableStateListOf<Location>() }
    var distance by remember { mutableFloatStateOf(0f) }
    fun begin() {
        route.clear()
        distance = 0f
        recording = true
    }
    val permissionRequest =
        rememberLauncherForActivityResult(RequestMultiplePermissions()) {
            if (it[permission.ACCESS_FINE_LOCATION] == true) begin()
            else w.notice = R.string.gps_prompt
        }
    val export =
        rememberLauncherForActivityResult(CreateDocument("application/gpx+xml")) { uri ->
            if (uri != null) {
                val points = route.toList()
                w.file(context, uri) {
                    buildString {
                        append(
                            """<gpx version="1.1" creator="UnboundWatch" xmlns="http://www.topografix.com/GPX/1/1"><trk><trkseg>"""
                        )
                        points.forEach {
                            append(
                                """<trkpt lat="${it.latitude}" lon="${it.longitude}"><time>${Instant.ofEpochMilli(it.time)}</time></trkpt>"""
                            )
                        }
                        append("</trkseg></trk></gpx>")
                    }
                }
            }
        }
    DisposableEffect(recording) {
        val listener =
            object : LocationListener {
                override fun onLocationChanged(p: Location) {
                    if (!recording || !p.hasAccuracy() || p.accuracy > 35) return
                    val prev = route.lastOrNull()
                    if (prev != null) {
                        if (p.time <= prev.time) return
                        val delta = prev.distanceTo(p)
                        if (delta < 3 || delta > max(50f, (p.time - prev.time) * .012f)) return
                        distance += delta
                    }
                    route.add(p)
                }

                @Deprecated("Compatibility with Android 8")
                override fun onStatusChanged(
                    provider: String?,
                    status: Int,
                    extras: android.os.Bundle?,
                ) {}

                override fun onProviderEnabled(provider: String) {}

                override fun onProviderDisabled(provider: String) {
                    w.notice = R.string.gps_prompt
                }
            }
        if (
            recording &&
                context.checkSelfPermission(permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                    check(manager.isProviderEnabled(LocationManager.GPS_PROVIDER))
                    manager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        3000L,
                        3f,
                        listener,
                    )
                }
                .onFailure {
                    w.notice = R.string.gps_prompt
                    recording = false
                }
        }
        onDispose { manager.removeUpdates(listener) }
    }
    Tile {
        Title(tr(R.string.route))
        Hint(tr(R.string.gps_hint))
        if (recording || route.isNotEmpty())
            Title("%.2f ".format(distance / 1000f) + tr(R.string.km) + " · " + route.size)
        if (route.size >= 2) {
            val color = primary
            Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                val x = route.minOf { it.longitude }
                val y = route.maxOf { it.latitude }
                val sx = cos(y * Math.PI / 180)
                val scale =
                    min(
                        size.width / max(1e-8, (route.maxOf { it.longitude } - x) * sx),
                        size.height / max(1e-8, y - route.minOf { it.latitude }),
                    )
                fun point(p: Location) =
                    Offset(
                        ((p.longitude - x) * scale * sx).toFloat(),
                        ((y - p.latitude) * scale).toFloat(),
                    )
                route.zipWithNext().forEach { (a, b) -> drawLine(color, point(a), point(b), 4f) }
            }
        }
        if (!recording) {
            Action(R.string.start) {
                if (
                    context.checkSelfPermission(permission.ACCESS_FINE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED
                )
                    begin()
                else
                    permissionRequest.launch(
                        arrayOf(permission.ACCESS_FINE_LOCATION, permission.ACCESS_COARSE_LOCATION)
                    )
            }
            if (route.size >= 2) Line(tr(R.string.share_gps)) { export.launch("UnboundWatch.gpx") }
        } else
            Action(R.string.finish) {
                recording = false
                if (distance > 0)
                    w.reload(
                        listOf(Point("gps", System.currentTimeMillis(), distance.roundToInt()))
                    )
            }
    }
}

@Composable
fun CameraControl(w: WatchModel) {
    val c = LocalContext.current
    var armed by remember { mutableStateOf(false) }
    Hint(tr(R.string.camera_hint))
    DisposableEffect(armed) {
        if (armed)
            w.camera = {
                armed = false
                runCatching {
                        c.startActivity(
                            Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                        )
                    }
                    .onFailure { w.notice = R.string.io_error }
            }
        onDispose { w.camera = null }
    }
    Action(if (armed) R.string.cancel else R.string.watch_label) {
        armed = !armed
        w.send(if (armed) Protocol.command(102) else Protocol.command(83, 14))
    }
}

@Composable
fun PhotoPreview() {
    val c = LocalContext.current
    var photo by remember { mutableStateOf<ImageBitmap?>(null) }
    val scope = rememberCoroutineScope()
    val pick =
        rememberLauncherForActivityResult(GetContent()) { uri: Uri? ->
            if (uri != null)
                scope.launch {
                    photo =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                    val opts =
                                        BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                    c.contentResolver.openInputStream(uri).use {
                                        BitmapFactory.decodeStream(it, null, opts)
                                    }
                                    opts.inJustDecodeBounds = false
                                    while (
                                        max(opts.outWidth, opts.outHeight) /
                                            opts.inSampleSize.coerceAtLeast(1) > 1024
                                    ) opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
                                    c.contentResolver
                                        .openInputStream(uri)
                                        .use { BitmapFactory.decodeStream(it, null, opts) }
                                        ?.asImageBitmap()
                                }
                                .getOrNull()
                        }
                }
        }
    Line(tr(R.string.photo)) { pick.launch("image/*") }
    photo?.let {
        Box(
            Modifier.size(190.dp).clip(androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                it,
                null,
                Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
            Text(
                LocalTime.now().withSecond(0).withNano(0).toString(),
                Modifier.background(Color.Black.copy(.45f)).padding(4.dp),
                fontSize = 30.sp,
                color = Color.White,
            )
        }
    }
    Hint(tr(R.string.photo_hint))
}
