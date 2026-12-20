package io.github.trotsvitalya.unboundwatch

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.unit.dp
import java.io.DataInputStream
import kotlinx.coroutines.*

internal const val x20SampleFirmware = "MOY-J602-2.0.0"

internal fun catalogueTemplates(firmware: String, reported: List<Int>): List<Int> =
    reported
        .filter { it in 1..255 }
        .distinct()
        .ifEmpty {
            if (firmware.matches(Regex("MOY-J602-[0-9]+(\\.[0-9]+)+"))) listOf(88) else emptyList()
        }

internal fun activeFace(payload: ByteArray): Int? = payload.firstOrNull()?.u()?.takeIf { it != 255 }

internal fun selectFaceCommand(slot: Int, installed: List<Int>?): ByteArray? =
    if (slot in 0..254 && installed?.contains(slot) == true) Protocol.command(25, slot) else null

internal data class FaceHeader(val width: Int, val height: Int) {
    companion object {
        fun read(header: ByteArray): FaceHeader? {
            if (
                header.size < 12 ||
                    header[0].u() !in listOf(0x0d, 0x12, 0x23) ||
                    header[1].u() != 0 ||
                    header[2].u() != 255 ||
                    header[3].u() != 255
            )
                return null
            val width = header[8].u() or (header[9].u() shl 8)
            val height = header[10].u() or (header[11].u() shl 8)
            return if (width in 64..1024 && height in 64..1024) FaceHeader(width, height) else null
        }
    }
}

@Composable
internal fun WatchFaces(w: WatchModel) {
    val state = w.state
    var choice by remember(state.selected) { mutableStateOf<Int?>(null) }
    var requested by remember(state.selected) { mutableIntStateOf(0) }
    var pendingSlot by remember(state.selected) { mutableStateOf<Int?>(null) }
    var result by remember(state.selected) { mutableIntStateOf(0) }

    LaunchedEffect(requested) {
        if (requested == 0) return@LaunchedEffect
        delay(7000)
        if (w.state.faces == null) result = R.string.face_no_slots
    }
    LaunchedEffect(pendingSlot, state.activeFace) {
        val slot = pendingSlot ?: return@LaunchedEffect
        if (state.activeFace != slot) delay(7000)
        result =
            if (w.state.activeFace == slot) R.string.face_confirmed else R.string.face_unconfirmed
        pendingSlot = null
    }
    choice?.let { slot ->
        Confirm(
            tr(R.string.face_select_confirm, slot),
            {
                result = 0
                if (w.selectFace(slot)) pendingSlot = slot
            },
        ) {
            choice = null
        }
    }

    if (w.trusted()) {
        state.activeFace
            ?.takeUnless { state.faces?.contains(it) == true }
            ?.let { Hint(tr(R.string.face_active, it)) }
        Action(
            if (state.faces == null) R.string.face_list else R.string.refresh,
            !state.busy && pendingSlot == null,
        ) {
            result = 0
            if (w.readFaces()) requested++
        }
        val slots = state.faces
        if (slots != null && slots.isEmpty()) Hint(tr(R.string.face_no_slots))
        slots?.forEach { slot ->
            val label = if (state.activeFace == slot) R.string.face_active else R.string.face_slot
            Line(tr(label, slot), slot != state.activeFace && !state.busy && pendingSlot == null) {
                choice = slot
            }
        }
        if (pendingSlot != null) LinearProgressIndicator()
        if (result != 0 && (result != R.string.face_no_slots || slots == null)) Hint(tr(result))
    } else Hint(tr(R.string.sync_hint))
    Fold(tr(R.string.catalogue)) { Catalogue(w) }
    Fold(tr(R.string.face_local)) { LocalFaceFiles() }
    Fold(tr(R.string.photo)) { PhotoPreview() }
}

@Composable
private fun LocalFaceFiles() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var images by remember { mutableStateOf(emptyList<ImageBitmap>()) }
    var selected by remember { mutableIntStateOf(0) }
    var header by remember { mutableStateOf<FaceHeader?>(null) }
    var inspected by remember { mutableStateOf(false) }
    var imported by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val pictures =
        rememberLauncherForActivityResult(OpenMultipleDocuments()) { files ->
            if (files.isEmpty()) return@rememberLauncherForActivityResult
            loading = true
            scope.launch {
                images =
                    withContext(Dispatchers.IO) {
                        files.take(12).mapNotNull { uri ->
                            runCatching {
                                    val options =
                                        BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                    context.contentResolver.openInputStream(uri)?.use {
                                        BitmapFactory.decodeStream(it, null, options)
                                    }
                                    if (
                                        options.outWidth !in 1..8192 ||
                                            options.outHeight !in 1..8192
                                    )
                                        return@runCatching null
                                    options.inJustDecodeBounds = false
                                    while (
                                        maxOf(options.outWidth, options.outHeight) /
                                            options.inSampleSize.coerceAtLeast(1) > 512
                                    ) {
                                        options.inSampleSize =
                                            options.inSampleSize.coerceAtLeast(1) * 2
                                    }
                                    context.contentResolver.openInputStream(uri)?.use {
                                        BitmapFactory.decodeStream(it, null, options)
                                            ?.asImageBitmap()
                                    }
                                }
                                .getOrNull()
                        }
                    }
                selected = 0
                imported = true
                loading = false
            }
        }
    val packageFile =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            loading = true
            scope.launch {
                header =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                val bytes = ByteArray(12)
                                context.contentResolver.openInputStream(uri)?.use {
                                    DataInputStream(it).readFully(bytes)
                                    FaceHeader.read(bytes)
                                }
                            }
                            .getOrNull()
                    }
                inspected = true
                loading = false
            }
        }
    Hint(tr(R.string.face_local_hint))
    Line(tr(R.string.face_import), !loading) { pictures.launch(arrayOf("image/*")) }
    images.getOrNull(selected)?.let { image ->
        Image(image, tr(R.string.face_local), Modifier.fillMaxWidth().height(205.dp))
        if (images.size > 1)
            Choices(images.indices.map { (it + 1).toString() }, selected) { selected = it }
    }
    if (imported && images.isEmpty() && !loading) Hint(tr(R.string.no_faces))
    if (inspected) {
        val info = header
        Hint(
            if (info == null) tr(R.string.face_header_unknown)
            else tr(R.string.face_header_size, info.width, info.height)
        )
    }
    Line(tr(R.string.face_inspect), !loading) { packageFile.launch(arrayOf("*/*")) }
    if (loading) LinearProgressIndicator()
}
