package io.github.trotsvitalya.unboundwatch

import android.Manifest.permission.CAMERA
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun destination(context: Context): ImageCapture.OutputFileOptions {
    val name = "X20_${System.currentTimeMillis()}.jpg"
    if (Build.VERSION.SDK_INT < 29) {
        val folder = checkNotNull(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES))
        return ImageCapture.OutputFileOptions.Builder(File(folder, name)).build()
    }
    val values =
        ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/UnboundWatch")
        }
    return ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values,
        )
        .build()
}

@Composable
fun CameraControl(w: WatchModel) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val permission =
        rememberLauncherForActivityResult(RequestPermission()) { allowed ->
            if (allowed && w.trusted()) open = true else w.notice = R.string.camera_error
        }
    Hint(tr(R.string.camera_hint))
    Action(R.string.watch_label, !w.state.busy) {
        if (context.checkSelfPermission(CAMERA) == PackageManager.PERMISSION_GRANTED) open = true
        else permission.launch(CAMERA)
    }
    if (open) RemoteCamera(w) { open = false }
}

@Composable
private fun RemoteCamera(w: WatchModel, close: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        }
    }
    val preview = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            keepScreenOn = true
        }
    }
    var ready by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(0) }
    var front by remember { mutableStateOf(false) }
    val delays = listOf(0, 3, 10)
    var timer by remember {
        mutableIntStateOf(w.prefs.getInt("cameraTimer", 0).takeIf { it in delays } ?: 0)
    }
    var remaining by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val executor = ContextCompat.getMainExecutor(context)

    fun capture() {
        if (
            !ready ||
                capturing ||
                !entered ||
                !w.trusted() ||
                !w.visible ||
                !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        )
            return
        capturing = true
        runCatching {
                controller.takePicture(
                    destination(context),
                    executor,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                            count++
                            capturing = false
                            w.trace("Photo saved")
                        }

                        override fun onError(error: ImageCaptureException) {
                            capturing = false
                            w.notice = R.string.camera_error
                            close()
                        }
                    },
                )
            }
            .onFailure {
                capturing = false
                w.notice = R.string.camera_error
                close()
            }
    }

    fun shutter() {
        if (!ready || !entered || capturing || remaining > 0) return
        if (timer == 0) {
            capture()
        } else {
            remaining = timer
            scope.launch {
                while (remaining > 0) {
                    delay(1_000)
                    remaining--
                }
                capture()
            }
        }
    }

    DisposableEffect(owner, controller) {
        var disposed = false
        val lifecycle = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                ready = false
                close()
            }
        }
        owner.lifecycle.addObserver(lifecycle)
        val stream =
            Observer<PreviewView.StreamState> { state ->
                ready = state == PreviewView.StreamState.STREAMING
                if (ready && !entered && !disposed && w.trusted()) {
                    entered = w.send(cameraMode(true), silent = true)
                    if (!entered) {
                        w.notice = R.string.not_ready
                        close()
                    }
                }
            }
        preview.previewStreamState.observe(owner, stream)
        w.camera = { shutter() }
        w.exitCamera = {
            entered = false
            close()
        }
        runCatching {
                preview.controller = controller
                controller.bindToLifecycle(owner)
                controller.initializationFuture.addListener(
                    {
                        if (
                            !disposed &&
                                runCatching { controller.initializationFuture.get() }.isFailure
                        ) {
                            w.notice = R.string.camera_error
                            close()
                        }
                    },
                    executor,
                )
            }
            .onFailure {
                w.notice = R.string.camera_error
                close()
            }
        onDispose {
            disposed = true
            owner.lifecycle.removeObserver(lifecycle)
            preview.previewStreamState.removeObserver(stream)
            w.camera = null
            w.exitCamera = null
            preview.controller = null
            controller.unbind()
            if (entered && w.trusted()) w.send(cameraMode(false), silent = true)
        }
    }
    LaunchedEffect(ready) {
        if (!ready) {
            kotlinx.coroutines.delay(12000)
            if (!ready) {
                w.notice = R.string.camera_error
                close()
            }
        }
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.camera), Modifier.weight(1f), color = Color.White)
                TextButton(onClick = close) { Text(tr(R.string.finish), color = Color.White) }
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
                if (!ready || capturing) CircularProgressIndicator(color = Color.White)
                if (remaining > 0) {
                    Surface(color = Color.Black.copy(alpha = 0.65f)) {
                        Text(
                            remaining.toString(),
                            Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.displayLarge,
                        )
                    }
                }
            }
            if (!capturing && remaining == 0) {
                Choices(
                    delays.map {
                        if (it == 0) tr(R.string.timer_off) else tr(R.string.seconds_short, it)
                    },
                    delays.indexOf(timer),
                ) {
                    timer = delays[it]
                    w.prefs.edit().putInt("cameraTimer", timer).apply()
                }
            }
            if (count > 0)
                Text(
                    tr(
                        if (Build.VERSION.SDK_INT >= 29) R.string.photo_saved
                        else R.string.photo_private,
                        count,
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    enabled = ready && !capturing && remaining == 0,
                    onClick = {
                        val lens =
                            if (front) CameraSelector.DEFAULT_BACK_CAMERA
                            else CameraSelector.DEFAULT_FRONT_CAMERA
                        runCatching {
                                if (controller.hasCamera(lens)) {
                                    controller.cameraSelector = lens
                                    front = !front
                                } else error("No lens")
                            }
                            .onFailure {
                                w.notice = R.string.camera_error
                                close()
                            }
                    },
                ) {
                    Text(tr(R.string.swap_camera), color = Color.White)
                }
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = { shutter() },
                    enabled = ready && entered && !capturing && remaining == 0,
                ) {
                    Text(tr(R.string.shutter))
                }
            }
        }
    }
}
