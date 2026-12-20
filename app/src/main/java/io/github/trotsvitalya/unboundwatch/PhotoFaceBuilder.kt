package io.github.trotsvitalya.unboundwatch

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas as BitmapCanvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.asImageBitmap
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
    var timeAtBottom by rememberSaveable { mutableStateOf(false) }
    var above by rememberSaveable { mutableStateOf(PhotoFaceField.DATE) }
    var below by rememberSaveable { mutableStateOf(PhotoFaceField.STEPS) }
    var color by rememberSaveable { mutableIntStateOf(photoColors.first().toInt()) }
    val picker =
        rememberLauncherForActivityResult(OpenDocument()) { picked ->
            if (picked != null) uri = picked.toString()
        }

    Fold(tr(R.string.photo_builder)) {
        val editing = w.facePhase == null
        Line(tr(R.string.photo_face_choose), editing) { picker.launch(arrayOf("image/*")) }
        val currentUri = uri ?: return@Fold
        var image by remember(currentUri) { mutableStateOf<Bitmap?>(null) }
        var invalid by remember(currentUri) { mutableStateOf(false) }
        LaunchedEffect(currentUri) {
            try {
                image =
                    withContext(Dispatchers.IO) {
                        cropWatchPhoto(context.contentResolver, Uri.parse(currentUri))
                    }
                invalid = image == null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                invalid = true
            }
        }
        val bitmap = image
        if (bitmap == null) {
            if (invalid) Hint(tr(R.string.photo_face_image_error)) else LinearProgressIndicator()
            return@Fold
        }
        val layout = PhotoFaceLayout(timeAtBottom, above, below, color)
        PhotoFacePreview(bitmap, layout)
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
        Text(tr(R.string.photo_face_color))
        Row(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            photoColors.forEach { colorValue ->
                val argb = colorValue.toInt()
                val selected = argb == color
                val ring = if (selected) primary else MaterialTheme.colorScheme.outlineVariant
                Box(
                    Modifier.size(40.dp)
                        .clip(CircleShape)
                        .selectable(selected, enabled = editing, role = Role.RadioButton) {
                            color = argb
                        }
                        .semantics { contentDescription = "#%06X".format(argb and 0xffffff) }
                        .border(if (selected) 2.dp else 1.dp, ring, CircleShape)
                        .padding(5.dp)
                        .background(Color(argb), CircleShape)
                )
            }
        }
        PhotoFieldControl(tr(R.string.photo_face_above), above, editing) { above = it }
        PhotoFieldControl(tr(R.string.photo_face_below), below, editing) { below = it }

        var prepared by remember(bitmap, layout) { mutableStateOf<X20PhotoPackage?>(null) }
        LaunchedEffect(bitmap, layout) {
            prepared =
                withContext(Dispatchers.Default) {
                    val thumb =
                        Bitmap.createScaledBitmap(bitmap, photoThumbSize, photoThumbSize, true)
                    X20PhotoPackage.create(bitmap.pixels(), thumb.pixels(), layout)
                }
        }
        prepared?.let { InstallFaceAction(w, it, home) } ?: LinearProgressIndicator()
    }
}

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
private fun PhotoFacePreview(photo: Bitmap, layout: PhotoFaceLayout) {
    val image = remember(photo) { photo.asImageBitmap() }
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay((60L - now.second) * 1000)
        }
    }
    val textColor = Color(layout.color)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(230.dp).clip(CircleShape)) {
            Image(image, tr(R.string.photo_face_preview), Modifier.fillMaxSize())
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
                    now.format(DateTimeFormatter.ofPattern("HH:mm")),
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

private fun cropWatchPhoto(resolver: ContentResolver, uri: Uri): Bitmap? {
    val source =
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _
                ->
                val width = info.size.width
                val height = info.size.height
                check(width in 1..16000 && height in 1..16000)
                val sample = (maxOf(width, height) + 2047) / 2048
                decoder.setTargetSampleSize(sample)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val options =
                BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                    inSampleSize = 1
                }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            if (options.outWidth !in 1..16000 || options.outHeight !in 1..16000) return null
            options.inJustDecodeBounds = false
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2048) {
                options.inSampleSize *= 2
            }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return null
        }
    val cropped = Bitmap.createBitmap(photoFaceSize, photoFaceSize, Bitmap.Config.ARGB_8888)
    val size = photoFaceSize.toFloat()
    val scale = size / minOf(source.width, source.height)
    val x = (size - source.width * scale) / 2
    val y = (size - source.height * scale) / 2
    val shader =
        BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(
                Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(x, y)
                }
            )
        }
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
    BitmapCanvas(cropped).apply {
        drawColor(android.graphics.Color.BLACK)
        drawCircle(size / 2, size / 2, size / 2, paint)
    }
    return cropped
}

private fun Bitmap.pixels() =
    IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
