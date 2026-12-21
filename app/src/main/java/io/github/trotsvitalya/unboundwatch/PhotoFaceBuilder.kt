package io.github.trotsvitalya.unboundwatch

import android.graphics.Bitmap
import android.graphics.Canvas as BitmapCanvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
internal fun PhotoFaceBuilder(
    w: WatchModel,
    modifier: Modifier,
    templateStudio: Boolean,
    home: () -> Unit,
) {
    val context = LocalContext.current
    val template = w.faceTemplate.takeIf { templateStudio }
    var usingTemplate by rememberSaveable { mutableStateOf(templateStudio) }
    var uri by rememberSaveable { mutableStateOf<String?>(null) }
    var preset by rememberSaveable { mutableStateOf(PhotoFacePreset.ALPINE) }
    var timeAtBottom by rememberSaveable { mutableStateOf(true) }
    var above by rememberSaveable { mutableStateOf(PhotoFaceField.NONE) }
    var below by rememberSaveable {
        mutableStateOf(if (templateStudio) PhotoFaceField.NONE else PhotoFaceField.DATE)
    }
    var color by rememberSaveable { mutableIntStateOf(photoColors.first().toInt()) }
    var accent by rememberSaveable { mutableIntStateOf(0xff77e7c3.toInt()) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var horizontal by rememberSaveable { mutableFloatStateOf(0f) }
    var vertical by rememberSaveable { mutableFloatStateOf(0f) }
    var turns by rememberSaveable { mutableIntStateOf(0) }
    var dim by rememberSaveable { mutableFloatStateOf(0f) }
    var ring by rememberSaveable { mutableStateOf(!templateStudio) }
    var frame by rememberSaveable { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(false) }
    var pane by rememberSaveable { mutableIntStateOf(0) }
    fun resetCrop() {
        zoom = 1f
        horizontal = 0f
        vertical = 0f
        turns = 0
    }

    val picker =
        rememberLauncherForActivityResult(OpenDocument()) { picked ->
            if (picked != null) {
                usingTemplate = false
                uri = picked.toString()
                pane = 0
                frame = 0
                playing = true
                resetCrop()
            }
        }

    Column(modifier) {
        val editing = w.facePhase == null
        val pick = { picker.launch(arrayOf("image/*")) }
        val selectPreset: (PhotoFacePreset) -> Unit = {
            usingTemplate = false
            preset = it
            uri = null
            playing = false
            frame = 0
            resetCrop()
        }
        val currentUri = uri
        val sourcePreset = if (usingTemplate || currentUri != null) null else preset
        var backdrop by
            remember(currentUri, sourcePreset, usingTemplate) {
                mutableStateOf<FaceBackdrop?>(null)
            }
        var error by remember(currentUri, sourcePreset, usingTemplate) { mutableIntStateOf(0) }
        LaunchedEffect(currentUri, sourcePreset, usingTemplate) {
            try {
                backdrop =
                    withContext(Dispatchers.IO) {
                        when {
                            usingTemplate -> template?.backdrop()
                            currentUri != null ->
                                readFaceBackdrop(context.contentResolver, Uri.parse(currentUri))
                            else -> presetFace(preset, context.resources)
                        }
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
            if (error == 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
                Hint(tr(error))
                StudioBackdrops(sourcePreset, editing, pick, selectPreset)
            }
            return@Column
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
        Column(
            Modifier.weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PhotoFacePreview(picture, design, layout, { visibleFrame }, editing) { dx, dy, size ->
                val moved = crop.move(dx, dy, picture.width, picture.height, size)
                horizontal = moved.horizontal
                vertical = moved.vertical
            }

            StudioTabs(pane) { next ->
                if (next != 0 && moving) {
                    frame = visibleFrame
                    playing = false
                }
                pane = next
            }
            Tile {
                when (pane) {
                    0 -> {
                        if (usingTemplate && template != null) {
                            Text(template.name, style = MaterialTheme.typography.titleSmall)
                            Hint(tr(R.string.face_template_note))
                        } else if (template != null) {
                            Line(tr(R.string.face_template_restore), editing) {
                                usingTemplate = true
                                uri = null
                                playing = false
                                frame = 0
                                resetCrop()
                            }
                        }
                        StudioBackdrops(sourcePreset, editing, pick, selectPreset)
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
                                    Text(
                                        tr(
                                            if (playing) R.string.photo_gif_pause
                                            else R.string.photo_gif_play
                                        )
                                    )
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
                                    value =
                                        frame
                                            .toFloat()
                                            .coerceIn(0f, picture.duration.toFloat() - 1f),
                                    onValueChange = { frame = it.toInt() },
                                    valueRange =
                                        0f..(picture.duration - 1).coerceAtLeast(1).toFloat(),
                                    enabled = editing,
                                    modifier =
                                        Modifier.semantics {
                                            contentDescription =
                                                context.getString(R.string.photo_gif_frame)
                                        },
                                )
                            }
                        }
                    }
                    1 -> {
                        Hint(tr(R.string.photo_drag))
                        Text(tr(R.string.photo_zoom, (zoom * 100).toInt()))
                        Slider(
                            value = zoom,
                            onValueChange = {
                                zoom = it
                                val position =
                                    crop
                                        .copy(zoom = it)
                                        .placement(picture.width, picture.height, 1f)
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
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(tr(R.string.photo_ring), Modifier.weight(1f))
                            Switch(ring, onCheckedChange = { ring = it }, enabled = editing)
                        }
                        if (ring)
                            FaceColorControl(tr(R.string.photo_ring_color), accent, editing) {
                                accent = it
                            }
                    }

                    else -> {
                        Text(tr(R.string.photo_face_position))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(R.string.photo_face_top, R.string.photo_face_bottom)
                                .forEachIndexed { index, label ->
                                    val bottom = index == 1
                                    FilterChip(
                                        selected = timeAtBottom == bottom,
                                        onClick = { timeAtBottom = bottom },
                                        label = { Text(tr(label)) },
                                        enabled = editing,
                                    )
                                }
                        }
                        FaceColorControl(tr(R.string.photo_face_color), color, editing) {
                            color = it
                        }
                        PhotoFieldControl(tr(R.string.photo_face_above), above, editing) {
                            above = it
                        }
                        PhotoFieldControl(tr(R.string.photo_face_below), below, editing) {
                            below = it
                        }
                    }
                }
            }
        }

        var prepared by
            remember(picture, design, layout, frame) { mutableStateOf<X20PhotoPackage?>(null) }
        LaunchedEffect(picture, design, layout, frame) {
            delay(180)
            prepared =
                withContext(Dispatchers.Default) { picture.facePackage(design, layout, frame) }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            prepared?.let { InstallFaceAction(w, it, home, enabled = !moving, compact = true) }
                ?: Action(R.string.studio_install, enabled = false) {}
        }
    }
}

@Composable
private fun StudioTabs(selected: Int, choose: (Int) -> Unit) {
    val labels =
        listOf(R.string.studio_background, R.string.photo_composition, R.string.studio_text)
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceVariant)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                Modifier.weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (active) colors.primary else Color.Transparent)
                    .selectable(active, role = Role.Tab) { choose(index) }
                    .padding(horizontal = 4.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tr(label),
                    color = if (active) colors.onPrimary else colors.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StudioBackdrops(
    selected: PhotoFacePreset?,
    editing: Boolean,
    choosePhoto: () -> Unit,
    choosePreset: (PhotoFacePreset) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val add = tr(R.string.photo_face_choose)
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier.size(52.dp)
                .clip(shape)
                .background(colors.surfaceVariant)
                .selectable(
                    selected == null,
                    enabled = editing,
                    role = Role.RadioButton,
                    onClick = choosePhoto,
                )
                .semantics { contentDescription = add }
                .border(
                    1.dp,
                    if (selected == null) colors.primary else colors.outlineVariant,
                    shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Add, null)
        }
        PhotoFacePreset.entries.forEach { preset ->
            val label = preset.label()
            val active = preset == selected
            Box(
                Modifier.size(52.dp)
                    .clip(shape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(preset.glow), Color(preset.base), Color(preset.accent))
                        )
                    )
                    .selectable(active, enabled = editing, role = Role.RadioButton) {
                        choosePreset(preset)
                    }
                    .semantics { contentDescription = label }
                    .border(
                        if (active) 2.dp else 1.dp,
                        if (active) colors.primary else colors.outlineVariant,
                        shape,
                    )
            ) {
                if (preset == PhotoFacePreset.ALPINE) {
                    Image(
                        painterResource(R.drawable.dial_alpine),
                        null,
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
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
            PhotoFacePreset.ALPINE -> R.string.studio_alpine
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
        Box(Modifier.size(262.dp).clip(CircleShape)) {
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
