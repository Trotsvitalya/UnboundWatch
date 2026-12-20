package io.github.trotsvitalya.unboundwatch

import android.graphics.Bitmap
import android.graphics.Canvas as BitmapCanvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val photoColors =
    listOf(0xffffffff, 0xff111111, 0xffffcf69, 0xff77e5bf, 0xff78b8ff, 0xffff8c9f)

@Composable
internal fun PhotoFaceBuilder(w: WatchModel, home: () -> Unit) {
    val context = LocalContext.current
    var uri by rememberSaveable { mutableStateOf<String?>(null) }
    var preset by rememberSaveable { mutableStateOf(PhotoFacePreset.AURORA) }
    var timeAtBottom by rememberSaveable { mutableStateOf(false) }
    var above by rememberSaveable { mutableStateOf(PhotoFaceField.DATE) }
    var below by rememberSaveable { mutableStateOf(PhotoFaceField.STEPS) }
    var color by rememberSaveable { mutableIntStateOf(photoColors.first().toInt()) }
    var accent by rememberSaveable { mutableIntStateOf(photoColors[2].toInt()) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var horizontal by rememberSaveable { mutableFloatStateOf(0f) }
    var vertical by rememberSaveable { mutableFloatStateOf(0f) }
    var turns by rememberSaveable { mutableIntStateOf(0) }
    var dim by rememberSaveable { mutableFloatStateOf(0f) }
    var ring by rememberSaveable { mutableStateOf(false) }
    var frame by rememberSaveable { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(false) }
    fun resetCrop() {
        zoom = 1f
        horizontal = 0f
        vertical = 0f
        turns = 0
    }

    val picker =
        rememberLauncherForActivityResult(OpenDocument()) { picked ->
            if (picked != null) {
                uri = picked.toString()
                frame = 0
                playing = true
                resetCrop()
            }
        }

    Fold(tr(R.string.photo_builder)) {
        val editing = w.facePhase == null
        Line(tr(R.string.photo_face_choose), editing) { picker.launch(arrayOf("image/*")) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PhotoFacePreset.entries.forEach { choice ->
                FilterChip(
                    selected = uri == null && preset == choice,
                    onClick = {
                        preset = choice
                        uri = null
                        playing = false
                        frame = 0
                        resetCrop()
                    },
                    label = { Text(choice.label()) },
                    enabled = editing,
                )
            }
        }

        val currentUri = uri
        var backdrop by remember(currentUri, preset) { mutableStateOf<FaceBackdrop?>(null) }
        var error by remember(currentUri, preset) { mutableIntStateOf(0) }
        LaunchedEffect(currentUri, preset) {
            try {
                backdrop =
                    withContext(Dispatchers.IO) {
                        if (currentUri == null) presetFace(preset)
                        else readFaceBackdrop(context.contentResolver, Uri.parse(currentUri))
                    }
                if (backdrop == null) error = R.string.photo_face_image_error
            } catch (e: CancellationException) {
                throw e
            } catch (_: GifSizeException) {
                error = R.string.photo_gif_too_large
            } catch (_: Exception) {
                error = R.string.photo_face_image_error
            }
        }
        val picture = backdrop
        if (picture == null) {
            if (error == 0) LinearProgressIndicator() else Hint(tr(error))
            return@Fold
        }

        var visibleFrame by remember(picture) { mutableIntStateOf(frame) }
        val moving = playing && editing && picture.duration > 0
        LaunchedEffect(picture, moving, frame) {
            visibleFrame = frame
            if (moving) {
                val start = withFrameNanos { it }
                while (true) {
                    withFrameNanos { now ->
                        visibleFrame =
                            ((frame + (now - start) / 1_000_000L) % picture.duration).toInt()
                    }
                }
            }
        }
        val crop = FaceCrop(zoom, horizontal, vertical, turns)
        val design = FaceDesign(crop, dim, ring, accent)
        val layout = PhotoFaceLayout(timeAtBottom, above, below, color)
        PhotoFacePreview(picture, design, layout, { visibleFrame }, editing) { dx, dy, size ->
            val moved = crop.move(dx, dy, picture.width, picture.height, size)
            horizontal = moved.horizontal
            vertical = moved.vertical
        }

        if (picture.duration > 0) {
            Hint(tr(R.string.photo_gif_hint))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (playing) frame = visibleFrame
                        playing = !playing
                    },
                    enabled = editing,
                ) {
                    Text(tr(if (playing) R.string.photo_gif_pause else R.string.photo_gif_play))
                }
                if (moving) {
                    TextButton(
                        onClick = {
                            frame = visibleFrame
                            playing = false
                        }
                    ) {
                        Text(tr(R.string.photo_gif_use_frame))
                    }
                }
            }
            if (!moving) {
                Slider(
                    value = frame.toFloat().coerceIn(0f, picture.duration.toFloat() - 1f),
                    onValueChange = { frame = it.toInt() },
                    valueRange = 0f..(picture.duration - 1).coerceAtLeast(1).toFloat(),
                    enabled = editing,
                    modifier =
                        Modifier.semantics {
                            contentDescription = context.getString(R.string.photo_gif_frame)
                        },
                )
            }
        }

        Fold(tr(R.string.photo_composition)) {
            Hint(tr(R.string.photo_drag))
            Text(tr(R.string.photo_zoom, (zoom * 100).toInt()))
            Slider(
                value = zoom,
                onValueChange = {
                    zoom = it
                    val position = crop.copy(zoom = it).placement(picture.width, picture.height, 1f)
                    horizontal = position.x
                    vertical = position.y
                },
                valueRange = 1f..3f,
                enabled = editing,
                modifier =
                    Modifier.semantics {
                        contentDescription =
                            context.getString(R.string.photo_zoom, (zoom * 100).toInt())
                    },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        turns = (turns + 1) % 4
                        horizontal = 0f
                        vertical = 0f
                    },
                    enabled = editing,
                ) {
                    Text(tr(R.string.photo_rotate))
                }
                TextButton(onClick = ::resetCrop, enabled = editing) {
                    Text(tr(R.string.photo_reset_crop))
                }
            }
            Text(tr(R.string.photo_dim, (dim * 100).toInt()))
            Slider(
                value = dim,
                onValueChange = { dim = it },
                valueRange = 0f..0.8f,
                enabled = editing,
                modifier =
                    Modifier.semantics {
                        contentDescription =
                            context.getString(R.string.photo_dim, (dim * 100).toInt())
                    },
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr(R.string.photo_ring), Modifier.weight(1f))
                Switch(ring, onCheckedChange = { ring = it }, enabled = editing)
            }
            if (ring)
                FaceColorControl(tr(R.string.photo_ring_color), accent, editing) { accent = it }
        }

        Text(tr(R.string.photo_face_position))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.photo_face_top, R.string.photo_face_bottom).forEachIndexed {
                index,
                label ->
                val bottom = index == 1
                FilterChip(
                    selected = timeAtBottom == bottom,
                    onClick = { timeAtBottom = bottom },
                    label = { Text(tr(label)) },
                    enabled = editing,
                )
            }
        }
        FaceColorControl(tr(R.string.photo_face_color), color, editing) { color = it }
        PhotoFieldControl(tr(R.string.photo_face_above), above, editing) { above = it }
        PhotoFieldControl(tr(R.string.photo_face_below), below, editing) { below = it }

        var prepared by
            remember(picture, design, layout, frame) { mutableStateOf<X20PhotoPackage?>(null) }
        LaunchedEffect(picture, design, layout, frame) {
            delay(180)
            prepared =
                withContext(Dispatchers.Default) { picture.facePackage(design, layout, frame) }
        }
        prepared?.let { InstallFaceAction(w, it, home, enabled = !moving) }
            ?: LinearProgressIndicator()
    }
}

@Composable
private fun FaceColorControl(label: String, color: Int, enabled: Boolean, change: (Int) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    Text(label)
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        photoColors.forEach { raw ->
            val argb = raw.toInt()
            val selected = argb == color
            val outline = if (selected) primary else MaterialTheme.colorScheme.outlineVariant
            Box(
                Modifier.size(40.dp)
                    .clip(CircleShape)
                    .selectable(selected, enabled = enabled, role = Role.RadioButton) {
                        change(argb)
                    }
                    .semantics { contentDescription = "#%06X".format(argb and 0xffffff) }
                    .border(if (selected) 2.dp else 1.dp, outline, CircleShape)
                    .padding(5.dp)
                    .background(Color(argb), CircleShape)
            )
        }
    }
    Line(tr(R.string.photo_custom_color, "#%06X".format(color and 0xffffff)), enabled) {
        custom = true
    }
    if (custom) {
        var input by remember { mutableStateOf("#%06X".format(color and 0xffffff)) }
        val parsed = parseFaceColor(input)
        AlertDialog(
            onDismissRequest = { custom = false },
            title = { Text(label) },
            text = {
                OutlinedTextField(
                    input,
                    onValueChange = { input = it },
                    label = { Text("#RRGGBB") },
                    singleLine = true,
                    isError = parsed == null,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        parsed?.let(change)
                        custom = false
                    },
                    enabled = enabled && parsed != null,
                ) {
                    Text(tr(R.string.done))
                }
            },
        )
    }
}

@Composable
private fun PhotoFacePreset.label() =
    tr(
        when (this) {
            PhotoFacePreset.AURORA -> R.string.photo_aurora
            PhotoFacePreset.ECLIPSE -> R.string.photo_eclipse
            PhotoFacePreset.DEEP_BLUE -> R.string.photo_deep_blue
        }
    )

@Composable
private fun PhotoFieldControl(
    label: String,
    field: PhotoFaceField,
    enabled: Boolean,
    change: (PhotoFaceField) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Line("$label · ${field.label()}", enabled) { expanded = true }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            PhotoFaceField.entries.forEach { value ->
                DropdownMenuItem(
                    text = { Text(value.label()) },
                    onClick = {
                        expanded = false
                        change(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun PhotoFaceField.label() =
    tr(
        when (this) {
            PhotoFaceField.NONE -> R.string.photo_face_none
            PhotoFaceField.DATE -> R.string.photo_face_date
            PhotoFaceField.SLEEP -> R.string.sleep
            PhotoFaceField.PULSE -> R.string.pulse
            PhotoFaceField.STEPS -> R.string.steps
        }
    )

@Composable
private fun PhotoFaceField.sample(): String =
    when (this) {
        PhotoFaceField.NONE -> ""
        PhotoFaceField.DATE ->
            LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        PhotoFaceField.SLEEP -> "${label()} · 7:25"
        PhotoFaceField.PULSE -> tr(R.string.pulse_bpm, 68)
        PhotoFaceField.STEPS -> "${label()} · 6,420"
    }

@Composable
private fun PhotoFacePreview(
    backdrop: FaceBackdrop,
    design: FaceDesign,
    layout: PhotoFaceLayout,
    frame: () -> Int,
    editing: Boolean,
    drag: (Float, Float, Float) -> Unit,
) {
    val onDrag by rememberUpdatedState(drag)
    val context = LocalContext.current
    val description = tr(R.string.photo_face_preview)
    val software =
        remember(backdrop) {
            if (backdrop.duration > 0) Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
            else null
        }
    val softwareCanvas = remember(software) { software?.let(::BitmapCanvas) }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay((60L - now.second) * 1000)
        }
    }
    val textColor = Color(layout.color)
    val clock = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(230.dp).clip(CircleShape)) {
            Canvas(
                Modifier.matchParentSize()
                    .semantics { contentDescription = description }
                    .pointerInput(editing) {
                        if (editing)
                            detectDragGestures { event, movement ->
                                event.consume()
                                onDrag(movement.x, movement.y, size.width.toFloat())
                            }
                    }
            ) {
                val side = size.minDimension
                val native = drawContext.canvas.nativeCanvas
                val selectedFrame = frame()
                if (software == null || softwareCanvas == null) {
                    backdrop.drawDial(native, side, design, selectedFrame)
                } else {
                    backdrop.drawDial(
                        softwareCanvas,
                        software.width.toFloat(),
                        design,
                        selectedFrame,
                    )
                    native.drawBitmap(software, null, RectF(0f, 0f, side, side), paint)
                }
            }
            Column(
                Modifier.align(
                        if (layout.timeAtBottom) Alignment.BottomCenter else Alignment.TopCenter
                    )
                    .padding(vertical = 37.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    layout.above.sample(),
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor,
                )
                Text(
                    now.format(DateTimeFormatter.ofPattern(clock)),
                    style = MaterialTheme.typography.headlineLarge,
                    color = textColor,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    layout.below.sample(),
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor,
                )
            }
        }
    }
}
