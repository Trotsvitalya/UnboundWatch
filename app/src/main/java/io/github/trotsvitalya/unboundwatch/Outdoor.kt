package io.github.trotsvitalya.unboundwatch

import android.Manifest.permission
import android.content.*
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.*
import android.net.Uri
import android.os.SystemClock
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.time.*
import kotlin.math.*
import kotlinx.coroutines.*

@Composable
fun GpsWalk(w: WatchModel) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val manager = context.getSystemService(LocationManager::class.java)
    var recording by remember { mutableStateOf(false) }
    val route = remember { mutableStateListOf<WalkPoint>() }
    var previous by remember { mutableStateOf<Location?>(null) }
    var distance by remember { mutableFloatStateOf(0f) }
    var started by remember { mutableLongStateOf(0L) }
    var startElapsed by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }

    fun begin() {
        route.clear()
        previous = null
        distance = 0f
        started = System.currentTimeMillis()
        startElapsed = SystemClock.elapsedRealtime()
        elapsed = 0L
        recording = true
    }

    fun finish() {
        if (!recording) return
        recording = false
        elapsed = SystemClock.elapsedRealtime() - startElapsed
        val metres = distance.roundToInt()
        if (route.size < 2 || metres <= 0 || elapsed <= 0) {
            w.notice = R.string.walk_too_short
            return
        }
        val points = route.toList()
        val summary = WalkSummary(System.currentTimeMillis(), started, elapsed, metres)
        w.changeWalks { saveWalk(summary, points) }
    }

    val permissionRequest =
        rememberLauncherForActivityResult(RequestMultiplePermissions()) {
            if (it[permission.ACCESS_FINE_LOCATION] == true) begin()
            else w.notice = R.string.gps_prompt
        }
    LaunchedEffect(recording) {
        while (recording) {
            elapsed = SystemClock.elapsedRealtime() - startElapsed
            delay(1000)
        }
    }
    DisposableEffect(recording, owner) {
        if (!recording) return@DisposableEffect onDispose {}
        val lifecycle = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) finish()
        }
        val listener =
            object : LocationListener {
                override fun onLocationChanged(p: Location) {
                    if (!recording || !p.hasAccuracy() || p.accuracy > 35) return
                    val prev = previous
                    if (prev != null) {
                        if (p.time <= prev.time) return
                        val delta = prev.distanceTo(p)
                        if (delta < 3 || delta > max(50f, (p.time - prev.time) * .012f)) return
                        distance += delta
                    }
                    route.add(WalkPoint(p.latitude, p.longitude, p.time))
                    previous = p
                    if (route.size >= 20_000) finish()
                }

                @Deprecated("Compatibility with Android 8")
                override fun onStatusChanged(
                    provider: String?,
                    status: Int,
                    extras: android.os.Bundle?,
                ) = Unit

                override fun onProviderEnabled(provider: String) = Unit

                override fun onProviderDisabled(provider: String) {
                    if (recording) finish()
                    w.notice = R.string.gps_prompt
                }
            }
        owner.lifecycle.addObserver(lifecycle)
        if (
            context.checkSelfPermission(permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                    check(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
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
        } else {
            w.notice = R.string.gps_prompt
            recording = false
        }
        onDispose {
            owner.lifecycle.removeObserver(lifecycle)
            manager.removeUpdates(listener)
            finish()
        }
    }
    Tile {
        Title(tr(R.string.route))
        Hint(tr(R.string.gps_hint))
        if (recording || route.isNotEmpty()) {
            Title("%.2f %s".format(distance / 1000f, tr(R.string.km)))
            val pace = walkPace(elapsed, distance.roundToInt())?.let(::elapsedLabel) ?: "—"
            Hint(tr(R.string.walk_stats, elapsedLabel(elapsed / 1000), pace))
        }
        RoutePreview(route)
        if (recording) Action(R.string.finish, click = ::finish)
        else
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
