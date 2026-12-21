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
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import kotlinx.coroutines.*

internal const val x20SampleFirmware = "MOY-J602-2.0.0"

internal fun catalogueFirmware(raw: String): String {
    val clean = raw.trim().uppercase(Locale.ROOT).replace('–', '-').replace('‑', '-')
    // Some reports and manually entered versions use a letter O in J602.
    return if (clean.startsWith("MOY-J6O2-")) "MOY-J602-" + clean.substring(9) else clean
}

internal fun catalogueTemplates(firmware: String, reported: List<Int>): List<Int> =
    reported
        .filter { it in 1..255 }
        .distinct()
        .ifEmpty {
            if (catalogueFirmware(firmware).matches(Regex("MOY-J602-[0-9]+(\\.[0-9]+)+")))
                listOf(88)
            else emptyList()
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
internal fun WatchFaces(w: WatchModel, home: () -> Unit, openStudio: (X20FaceTemplate?) -> Unit) {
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

    Action(R.string.photo_builder) { openStudio(null) }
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
    Fold(tr(R.string.catalogue)) { Catalogue(w, home, openStudio) }
    Fold(tr(R.string.face_local)) { LocalFaceFiles(w, home, openStudio) }
}

@Composable
private fun LocalFaceFiles(
    w: WatchModel,
    home: () -> Unit,
    openStudio: (X20FaceTemplate?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var images by remember { mutableStateOf(emptyList<ImageBitmap>()) }
    var selected by remember { mutableIntStateOf(0) }
    var header by remember { mutableStateOf<FaceHeader?>(null) }
    var file by remember { mutableStateOf<X20FacePackage?>(null) }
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
                val (parsedHeader, parsedFile) =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                context.contentResolver.openInputStream(uri)?.use(::inspectFace)
                            }
                            .getOrNull() ?: (null to null)
                    }
                header = parsedHeader
                file = parsedFile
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
        if (info != null && file == null) Hint(tr(R.string.face_install_format))
    }
    Line(tr(R.string.face_inspect), !loading && w.facePhase == null) {
        packageFile.launch(arrayOf("*/*"))
    }
    file?.let { candidate ->
        key(candidate) {
            FaceTemplateAction(
                candidate,
                tr(R.string.face_template_local),
                !loading && w.facePhase == null,
                openStudio,
            )
        }
        InstallFaceAction(w, candidate, home, !loading)
    }
    if (loading) LinearProgressIndicator()
}

@Composable
internal fun FaceTemplateAction(
    candidate: X20FacePackage,
    name: String,
    enabled: Boolean,
    openStudio: (X20FaceTemplate) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var decoding by remember { mutableStateOf(false) }
    var unsupported by remember { mutableStateOf(false) }
    Line(tr(R.string.face_template_open), enabled && !decoding && !unsupported) {
        decoding = true
        scope.launch {
            try {
                val pixels = withContext(Dispatchers.Default) { candidate.backdropPixels() }
                if (pixels == null) unsupported = true
                else openStudio(X20FaceTemplate(name, pixels))
            } finally {
                decoding = false
            }
        }
    }
    if (decoding) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (unsupported) Hint(tr(R.string.face_template_unsupported))
}

internal fun readFaceBytes(input: InputStream): ByteArray {
    val sink = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (sink.size() <= X20FacePackage.MAX_SIZE) {
        val size =
            input.read(buffer, 0, minOf(buffer.size, X20FacePackage.MAX_SIZE + 1 - sink.size()))
        if (size <= 0) break
        sink.write(buffer, 0, size)
    }
    return sink.toByteArray()
}

private fun inspectFace(input: InputStream): Pair<FaceHeader?, X20FacePackage?> {
    val data = readFaceBytes(input)
    return FaceHeader.read(data) to X20FacePackage.read(data)
}

@Composable
internal fun InstallFaceAction(
    w: WatchModel,
    candidate: FaceFile,
    home: () -> Unit,
    enabled: Boolean = true,
    catalogueFaceId: Int? = null,
    compact: Boolean = false,
) {
    var confirmInstall by remember(candidate) { mutableStateOf(false) }
    var confirmControls by remember { mutableStateOf(false) }
    val block = w.faceInstallBlock(candidate)
    if (!compact) Hint(tr(R.string.face_install_size, candidate.size))
    if (w.facePhase == null) {
        when (block) {
            FaceInstallBlock.DISCONNECTED -> {
                Hint(tr(R.string.face_install_connect))
                if (w.saved != null)
                    Line(tr(R.string.reconnect), !w.state.busy) { w.reconnectSaved() }
                else Line(tr(R.string.home), click = home)
            }
            FaceInstallBlock.CONTROLS -> {
                Hint(tr(R.string.face_install_controls))
                if (w.state.commands && w.link.known && !w.state.authorized) {
                    Line(tr(R.string.allow_controls), !w.state.busy) { confirmControls = true }
                }
            }
            FaceInstallBlock.FIRMWARE ->
                Hint(tr(R.string.face_install_firmware, w.reportedWatchFirmware() ?: "—"))
            FaceInstallBlock.LINK -> Hint(tr(R.string.face_install_link))
            FaceInstallBlock.PHOTO_PROFILE -> Hint(tr(R.string.photo_face_profile))
            null -> Unit
        }
        Action(
            if (compact) R.string.studio_install
            else if (candidate is X20PhotoPackage) R.string.photo_face_install
            else R.string.face_install,
            enabled && block == null && !w.state.busy,
        ) {
            confirmInstall = true
        }
    }
    FaceTransferStatus(w, candidate is X20PhotoPackage)
    if (confirmControls)
        Confirm(tr(R.string.experimental), { w.authorize(remember = true) }) {
            confirmControls = false
        }
    if (confirmInstall)
        Confirm(
            tr(
                if (candidate is X20PhotoPackage) R.string.photo_face_confirm
                else R.string.face_install_confirm
            ),
            { w.installFace(candidate, catalogueFaceId) },
        ) {
            confirmInstall = false
        }
}

@Composable
private fun FaceTransferStatus(w: WatchModel, photo: Boolean) {
    when (w.facePhase) {
        FaceUpload.Phase.PHOTO_LAYOUT,
        FaceUpload.Phase.PHOTO_PREPARE,
        FaceUpload.Phase.DEVICE,
        FaceUpload.Phase.TEMPLATE,
        FaceUpload.Phase.JIELI_TEMPLATE,
        FaceUpload.Phase.BLOCK_SIZE -> Hint(tr(R.string.face_install_check))
        FaceUpload.Phase.RECEIVE -> Hint(tr(R.string.face_install_progress, w.facePercent))
        FaceUpload.Phase.INSTALL,
        FaceUpload.Phase.REGISTER,
        FaceUpload.Phase.ACTIVATE,
        FaceUpload.Phase.VERIFY,
        FaceUpload.Phase.END -> Hint(tr(R.string.face_install_wait))
        null -> Unit
    }
    if (w.facePhase != null) {
        LinearProgressIndicator()
        if ((w.facePhase ?: FaceUpload.Phase.END) < FaceUpload.Phase.INSTALL) {
            Line(tr(R.string.cancel), click = w::cancelFaceUpload)
        }
    }
    val result =
        when (w.faceResult) {
            FaceUpload.Result.INCOMPATIBLE ->
                if (photo) R.string.photo_face_incompatible else R.string.face_install_incompatible
            FaceUpload.Result.TOO_LARGE -> R.string.face_install_too_large
            FaceUpload.Result.PREFLIGHT_TIMEOUT -> R.string.face_install_preflight_timeout
            FaceUpload.Result.INCOMPLETE -> R.string.face_install_incomplete
            FaceUpload.Result.CHECKSUM_MISMATCH -> R.string.face_install_checksum
            FaceUpload.Result.DEVICE_REJECTED -> R.string.face_install_rejected
            FaceUpload.Result.FAILED -> R.string.face_install_failed
            FaceUpload.Result.CANCELLED -> R.string.face_install_cancelled
            FaceUpload.Result.INSTALLED ->
                if (photo) R.string.photo_face_done else R.string.face_install_done
            FaceUpload.Result.UNCONFIRMED -> R.string.face_install_unconfirmed
            null -> null
        }
    result?.let { Hint(tr(it)) }
}
