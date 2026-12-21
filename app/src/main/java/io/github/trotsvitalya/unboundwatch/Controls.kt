package io.github.trotsvitalya.unboundwatch

import android.content.*
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.*
import kotlin.math.*

@Composable
fun Confirm(text: String, action: () -> Unit, cancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = cancel,
        text = { Text(text) },
        confirmButton = {
            TextButton({
                cancel()
                action()
            }) {
                Text(tr(R.string.done))
            }
        },
        dismissButton = { TextButton(cancel) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
fun TimeButton(time: LocalTime, change: (LocalTime) -> Unit) {
    val context = LocalContext.current
    OutlinedButton({
        android.app
            .TimePickerDialog(
                context,
                { _, h, m -> change(LocalTime.of(h, m)) },
                time.hour,
                time.minute,
                true,
            )
            .show()
    }) {
        Text(time.toString())
    }
}

@Composable
private fun YesNo(w: WatchModel, label: Int, packet: (Int) -> ByteArray) {
    Text(tr(label))
    Choices(listOf(tr(R.string.on_label), tr(R.string.off_label))) { w.send(packet(1 - it)) }
}

@Composable
internal fun Controls(w: WatchModel, home: () -> Unit, openStudio: (X20FaceTemplate?) -> Unit) {
    val s = w.state
    w.revision
    val enabled = w.trusted()
    var confirm by remember(s.selected) { mutableStateOf(false) }
    var rememberGrant by remember(s.selected) { mutableStateOf(true) }
    if (confirm && s.commands)
        Confirm(tr(R.string.experimental), { w.authorize(rememberGrant) }) { confirm = false }
    Tile {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val color = primary
            val base = muted
            Canvas(Modifier.size(146.dp)) {
                val r = size.width / 2
                drawRoundRect(
                    base.copy(alpha = .22f),
                    Offset(r * .53f, 0f),
                    Size(r * .94f, 2 * r),
                    CornerRadius(16f),
                )
                drawCircle(Color(0xFF080D14), r * .81f)
                drawCircle(base.copy(alpha = .58f), r * .81f, style = Stroke(3.dp.toPx()))
                drawArc(
                    color,
                    132f,
                    (s.percent ?: 0) * 2.76f,
                    false,
                    Offset(.31f * r, .31f * r),
                    Size(1.38f * r, 1.38f * r),
                    style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            Text(
                s.percent?.let { "$it%" } ?: "X20",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
            )
        }
        Title(s.selected?.name ?: w.saved?.name ?: "Blackview X20")
        Hint(tr(if (s.percent != null) R.string.connected else R.string.offline))
        if (s.percent == null) Action(R.string.home, click = home)
        else if (s.commands && !enabled) {
            if (!s.busy && !w.link.known) Hint(tr(R.string.transfer_blocked))
            else if (!s.busy && !s.authorized) {
                Toggle(tr(R.string.remember_controls), rememberGrant) {
                    rememberGrant = it
                    if (!it && w.remembered()) w.rememberControls(false)
                }
                Action(R.string.allow_controls) { confirm = true }
            }
            Hint(tr(R.string.read_only))
        } else if (!s.commands) Hint(tr(R.string.not_ready))
        if (enabled) {
            Toggle(tr(R.string.remember_controls), w.remembered(), w::rememberControls)
            BackgroundSwitch(w)
            Action(R.string.find) { w.send(Protocol.command(97)) }
            Hint(tr(R.string.experimental))
        }
    }
    Fold(tr(R.string.about)) {
        Hint("${w.link.profileLabel} · MTU ${s.mtu} · ${w.link.capacity} B")
        s.info.forEach { (id, value) -> Hint("$id   $value") }
        if (s.info.isEmpty()) Hint(tr(R.string.empty_data))
        if (enabled) {
            Line(tr(R.string.features)) { w.send(Protocol.command(37, 255)) }
            val names =
                listOf(
                    R.string.more,
                    R.string.time,
                    R.string.steps,
                    R.string.sleep,
                    R.string.pulse,
                    R.string.training,
                    R.string.more,
                    R.string.oxygen,
                    R.string.weather,
                    R.string.alerts,
                    R.string.music,
                    R.string.camera,
                )
            s.features?.forEach { id ->
                Hint("#$id   " + (if (id in names.indices && id != 6) tr(names[id]) else "—"))
            }
            if (!s.subscribed) Hint("FEE3 · —")
        }
        FirmwareCheck(w)
    }
    Fold(tr(R.string.faces)) { WatchFaces(w, home, openStudio) }
    Fold(tr(R.string.watch_calls)) {
        val context = LocalContext.current
        Hint(tr(R.string.watch_calls_pair))
        Line(tr(R.string.watch_calls_settings)) {
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
    }
    if (enabled) {
        Fold(tr(R.string.screen)) {
            Text(tr(R.string.brightness))
            Choices((1..5).map(Int::toString)) { w.send(Protocol.command(127, it + 1)) }
            Text(tr(R.string.screen_time))
            Choices(listOf("5 s", "10 s", "15 s", "20 s")) {
                w.send(Protocol.command(125, (it + 1) * 5))
            }
            YesNo(w, R.string.wrist) { Protocol.command(24, it) }
            YesNo(w, R.string.aod) { Protocol.command(187, 12, 1, it) }
            YesNo(w, R.string.save_power) { Protocol.command(148, it) }
            Text(tr(R.string.vibration))
            Choices(listOf("1", "2", "3")) { w.send(Protocol.command(184, 0, it + 1)) }
        }
        Fold(tr(R.string.time)) {
            Action(R.string.time) { w.send(*Protocol.clock().toTypedArray()) }

            Choices(listOf("12 h", "24 h")) { w.send(Protocol.command(23, it)) }
            Text(tr(R.string.language))
            Choices(languages.values.toList()) {
                w.send(Protocol.command(27, listOf(0, 10, 6, 4, 5, 14)[it]))
            }
        }
        Fold(tr(R.string.alarms)) {
            var slot by remember { mutableIntStateOf(0) }
            var alarm by remember { mutableStateOf(LocalTime.of(7, 0)) }
            var on by remember { mutableStateOf(true) }
            var overwrite by remember { mutableStateOf(false) }
            Choices(listOf("№ 1", "№ 2", "№ 3"), slot) { slot = it }
            Toggle(tr(R.string.daily), on) { on = it }
            TimeButton(alarm) { alarm = it }
            Action(R.string.send) { overwrite = true }
            if (overwrite)
                Confirm(tr(R.string.overwrite), { w.send(Protocol.alarm(slot, on, alarm)) }) {
                    overwrite = false
                }
        }
        Fold(tr(R.string.quiet)) {
            var start by remember { mutableStateOf(LocalTime.of(22, 0)) }
            var end by remember { mutableStateOf(LocalTime.of(7, 0)) }
            Row {
                TimeButton(start) { start = it }
                TimeButton(end) { end = it }
            }
            Action(R.string.send) {
                w.send(Protocol.command(113, start.hour, start.minute, end.hour, end.minute))
            }
            Line(tr(R.string.off_label)) { w.send(Protocol.command(113, 0, 0, 0, 0)) }
        }
        Fold(tr(R.string.water) + " · " + tr(R.string.move)) {
            YesNo(w, R.string.move) { Protocol.command(29, it) }
            Hint("08:00 – 15:00 · 60 " + tr(R.string.minutes))
            YesNo(w, R.string.water) { Protocol.command(119, 1, it, 8, 0, 8, 60, 0) }
        }
        Fold(tr(R.string.pills)) {
            var time by remember { mutableStateOf(LocalTime.of(9, 0)) }
            var overwrite by remember { mutableStateOf(false) }
            Hint("№ 1 · " + tr(R.string.daily))
            TimeButton(time) { time = it }
            Action(R.string.send) { overwrite = true }
            if (overwrite)
                Confirm(
                    tr(R.string.overwrite),
                    {
                        val data = ByteArray(58)
                        "Reminder".toByteArray().copyInto(data, 2)
                        data[33] = 127
                        data[34] = time.hour.toByte()
                        data[35] = time.minute.toByte()
                        data[36] = 1
                        w.send(Protocol.frame(154, data))
                    },
                ) {
                    overwrite = false
                }
        }
        Fold(tr(R.string.calendar)) { CalendarEvents(w) }
        Fold(tr(R.string.camera)) { CameraControl(w) }
    }
    Fold(tr(R.string.weather)) { Weather(w) }
    Fold(tr(R.string.services, s.services.size)) {
        SelectionContainer {
            Text(s.services.joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
    }
    if (enabled)
        Line(tr(R.string.disable_controls)) {
            w.rememberControls(false)
            w.disconnect()
        }
    if (s.selected != null) Line(tr(R.string.disconnect)) { w.disconnect() }
    if (w.saved != null) Line(tr(R.string.forget)) { w.disconnect(true) }
}

@Composable
fun Alerts(w: WatchModel) {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(RequestPermission()) {}
    Tile {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
        )
            Line(tr(R.string.alerts)) {
                request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        Pref(w, "alertLow", R.string.low_battery)
        Choices(listOf("10%", "15%", "20%", "25%"), (w.prefs.getInt("low", 20) - 10) / 5) {
            w.prefs.edit().putInt("low", 10 + it * 5).apply()
            w.revision++
        }
        Pref(w, "alertLost", R.string.alert_lost)
        Pref(w, "goalAlert", R.string.goal_met)
    }
    Tile {
        if (!w.trusted()) Hint(tr(R.string.sync_hint))
        val ready = w.trusted() && w.link.canRelay
        Hint(tr(R.string.session_guard))
        if (ready && w.state.messageLimit == null) {
            Line(tr(R.string.query_limit), !w.state.busy) { w.send(Protocol.command(187, 11)) }
        } else if (ready) {
            Hint("${w.state.messageLimit} B")
            Toggle(tr(R.string.relay), w.state.forwarding, w::setForwarding)
        } else if (w.trusted()) Hint(tr(R.string.transfer_blocked))
        if (w.remembered() && (w.state.forwarding || w.enabled("resumeRelay"))) {
            Toggle(tr(R.string.resume_relay), w.enabled("resumeRelay")) { w.set("resumeRelay", it) }
        }
        Hint(tr(R.string.access_warning))
        Hint(tr(R.string.only_selected))
        Line(tr(R.string.access)) {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        Pref(w, "alertsDedup", R.string.alert_dedup, true)
        Pref(w, "alertsQuiet", R.string.alert_quiet)
        if (w.enabled("alertsQuiet")) {
            val from = w.prefs.quietTime("quietFrom", LocalTime.of(22, 0))
            val to = w.prefs.quietTime("quietTo", LocalTime.of(7, 0))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    Hint(tr(R.string.quiet_from))
                    TimeButton(from) {
                        w.prefs.edit().putString("quietFrom", it.toString()).apply()
                        w.revision++
                    }
                }
                Column {
                    Hint(tr(R.string.quiet_to))
                    TimeButton(to) {
                        w.prefs.edit().putString("quietTo", it.toString()).apply()
                        w.revision++
                    }
                }
            }
            if (from == to) Hint(tr(R.string.quiet_all_day))
        }
        var words by remember { mutableStateOf(w.prefs.getString("filter", "").orEmpty()) }
        OutlinedTextField(
            words,
            {
                words = it
                w.prefs.edit().putString("filter", it).apply()
            },
            label = { Text(tr(R.string.filter)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Action(R.string.test, ready && w.state.messageLimit != null && !w.state.busy, w::testText)
    }
    Fold(tr(R.string.apps)) {
        val apps = remember {
            val pm = context.packageManager
            pm.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                    0,
                )
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filterNot { it.first == context.packageName }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
        }
        var filter by remember { mutableStateOf("") }
        OutlinedTextField(filter, { filter = it }, label = { Text(tr(R.string.search_apps)) })
        w.revision
        val modes = listOf(tr(R.string.off_label), tr(R.string.alert_name), tr(R.string.alert_text))
        apps
            .filter { it.second.contains(filter, true) || it.first.contains(filter, true) }
            .forEach { (pkg, label) ->
                Text(label, fontWeight = FontWeight.SemiBold)
                Choices(modes, w.prefs.alertMode(pkg).ordinal) {
                    w.prefs.edit().putString("alertMode.$pkg", AlertMode.entries[it].id).apply()
                    w.revision++
                }
            }
    }
    Tile {
        Pref(w, "phone", R.string.phone)
        Pref(w, "music", R.string.music)
        Pref(w, "title", R.string.title)
    }
}
