package io.github.trotsvitalya.unboundwatch

import android.content.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.text.DateFormat
import java.time.*
import java.util.Date
import java.util.Locale
import kotlin.math.*

val primary: Color
    @Composable get() = MaterialTheme.colorScheme.primary
val coral = Color(0xFFFF827B)
val lilac = Color(0xFFABA4FF)

@Composable
fun Tile(modifier: Modifier = Modifier, body: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            content = body,
        )
    }
}

@Composable fun Title(text: String) = Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)

@Composable fun Hint(text: String) = Text(text, color = muted, fontSize = 14.sp, lineHeight = 19.sp)

@Composable
fun Action(label: Int, enabled: Boolean = true, click: () -> Unit) {
    Button(
        onClick = click,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
    ) {
        Text(
            tr(label),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun Line(text: String, enabled: Boolean = true, click: () -> Unit) {
    TextButton(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(text, Modifier.weight(1f), fontSize = 16.sp)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

@Composable
fun Fold(label: String, open: Boolean = false, body: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(open) }
    Tile {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                label,
                tint = primary,
            )
        }
        if (expanded) body()
    }
}

@Composable
fun Toggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 10.dp))
        Switch(checked, change)
    }
}

@Composable
fun Pref(w: WatchModel, key: String, label: Int, default: Boolean = false) =
    Toggle(tr(label), w.enabled(key, default)) { w.set(key, it) }

@Composable
fun Choices(items: List<String>, selected: Int = -1, change: (Int) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEachIndexed { index, name ->
            FilterChip(selected == index, { change(index) }, { Text(name) })
        }
    }
}

fun duration(minutes: Int?) = minutes?.let { "%d:%02d".format(it / 60, it % 60) } ?: "—"

fun timestamp(at: Long) =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(at))

fun List<Point>.latest(key: String) = lastOrNull { it.kind == key }

@Composable
fun Home(w: WatchModel, search: () -> Unit, navigate: (Int) -> Unit, settings: () -> Unit) {
    val s = w.state
    val d = s.selected
    if (d == null || s.percent == null) {
        Tile {
            Title(d?.name ?: w.saved?.name ?: "Blackview X20")
            Hint(tr(s.message))
            if (d != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Line(tr(R.string.disconnect)) { w.disconnect() }
            } else if (s.message == R.string.scanning) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Action(R.string.stop, click = w::stopSearch)
            } else {
                if (w.saved != null) Action(R.string.reconnect, click = w::reconnectSaved)
                Action(R.string.scan, click = search)
                if (
                    s.message in
                        listOf(R.string.bluetooth_off, R.string.location, R.string.permission)
                )
                    Line(tr(R.string.settings), click = settings)
            }
            if (w.saved != null) ConnectionDetails(w, navigate)
        }
        if (s.nearby.isNotEmpty()) Title(tr(R.string.nearby))
        s.nearby.forEach { device ->
            Tile(Modifier.clickable { w.connect(device) }) {
                Title(device.name ?: tr(R.string.unknown))
                Hint(device.address + "   ·   " + device.signal + " dBm")
            }
        }
        if (s.nearby.isEmpty() && w.history.isNotEmpty()) {
            Tile {
                Title(tr(R.string.history))
                val last = w.history.latest("steps")
                if (last != null)
                    Hint(timestamp(last.at) + " · " + tr(R.string.steps_result, last.value))
                Line(tr(R.string.health)) { navigate(1) }
            }
        }
        return
    }
    Surface(Modifier.fillMaxWidth().clickable { navigate(2) }, shape = RoundedCornerShape(20.dp)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("●  ", color = primary)
            Text(
                (d.name ?: "X20") + " · " + tr(R.string.connected),
                Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("${s.percent}%", fontWeight = FontWeight.Bold)
        }
    }
    Tile { ConnectionDetails(w, navigate) }
    if (w.enabled("above")) Mini(w, navigate)
    val goal = w.prefs.getInt("goal", 10000)
    val value = s.steps
    val color = primary
    val base = muted
    val ratio by
        androidx.compose.animation.core.animateFloatAsState(
            ((value ?: 0).toFloat() / goal).coerceIn(0f, 1f),
            label = "activity",
        )
    Box(Modifier.fillMaxWidth().height(238.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(262.dp).offset(y = 10.dp)) {
            val r = size.minDimension / 2
            val c = center
            for (i in 0..52) rotate(225f + i * 270f / 52, c) {
                val tick = if (i % 4 == 0) 9.dp.toPx() else 4.dp.toPx()
                drawLine(
                    base.copy(alpha = if (i % 4 == 0) .85f else .34f),
                    c - Offset(0f, r),
                    c - Offset(0f, r - tick),
                    2.dp.toPx(),
                    StrokeCap.Round,
                )
            }
            val inner = r - 24.dp.toPx()
            fun arc(tint: Color, angle: Float) =
                drawArc(
                    tint,
                    135f,
                    angle,
                    false,
                    c - Offset(inner, inner),
                    Size(inner * 2, inner * 2),
                    style = Stroke(16.dp.toPx(), cap = StrokeCap.Round),
                )
            arc(base.copy(alpha = .2f), 270f)
            if (ratio > 0) arc(color, ratio * 270f)
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 20.dp),
        ) {
            Text(tr(R.string.steps), color = color, fontWeight = FontWeight.Medium)
            Text(
                value?.let { "%,d".format(it) } ?: "—",
                fontSize = 43.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Hint("/ " + "%,d".format(goal))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        Title(
            (s.activity?.let { "%.2f".format(it.metres / 1000.0) } ?: "—") + " " + tr(R.string.km)
        )
        Title((s.activity?.kcal ?: "—").toString() + " " + tr(R.string.kcal))
    }
    if (!w.enabled("above")) Mini(w, navigate)
    Action(R.string.sync, !s.busy, w::refresh)
    s.readAt?.let { Hint(tr(R.string.updated, DateFormat.getTimeInstance().format(Date(it)))) }
    if (!w.trusted()) Line(tr(R.string.sync_hint)) { navigate(2) }
    if (w.enabled("showWeather")) Weather(w)
}

@Composable
private fun ConnectionDetails(w: WatchModel, navigate: (Int) -> Unit) {
    val state = w.state
    val lastRead =
        state.readAt ?: w.prefs.getLong("updated", 0).takeIf { w.saved != null && it > 0 }
    val now by
        produceState(LocalTime.now()) {
            while (true) {
                kotlinx.coroutines.delay(15_000)
                value = LocalTime.now()
            }
        }
    val muted = w.prefs.alertsMuted(now)
    val relay =
        when {
            !w.notificationAccess -> R.string.relay_access_needed
            !state.forwarding -> R.string.off_label
            muted -> R.string.alert_quiet
            else -> R.string.relay_active
        }
    lastRead?.let { Hint(tr(R.string.last_sync, timestamp(it))) }
    Hint(
        tr(R.string.background) +
            " · " +
            tr(if (w.service) R.string.relay_active else R.string.off_label)
    )
    if (state.percent != null) {
        Line(tr(R.string.relay_status, tr(relay))) { navigate(3) }
    }
}

@Composable
fun Mini(w: WatchModel, navigate: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("pulse" to R.string.pulse, "sleep" to R.string.sleep).forEach { (key, label) ->
            val isPulse = key == "pulse"
            val points = w.history.filter { it.kind == key && it.day == LocalDate.now() }
            val color = if (isPulse) coral else lilac
            Tile(Modifier.weight(1f).clickable { navigate(1) }) {
                Text(tr(label), fontWeight = FontWeight.Medium)
                Text(
                    if (isPulse) points.lastOrNull()?.value?.toString() ?: "—"
                    else duration(points.lastOrNull()?.value),
                    fontWeight = FontWeight.Bold,
                    fontSize = 25.sp,
                )
                Chart(points.takeLast(30).map { it.value }, color, 42, false)
            }
        }
    }
}

@Composable
internal fun Chart(
    values: List<Int?>,
    color: Color,
    height: Int = 105,
    bars: Boolean = true,
    selectedIndex: Int? = null,
    selectedLabel: ChartLabel? = null,
    select: ((Int) -> Unit)? = null,
) {
    val onSelect by rememberUpdatedState(select)
    val tap =
        if (select == null) Modifier
        else
            Modifier.pointerInput(values) {
                detectTapGestures { point ->
                    val index = (point.x * values.size / size.width).toInt()
                    if (values.getOrNull(index) != null) onSelect?.invoke(index)
                }
            }
    val real = values.filterNotNull()
    val top = max(1, real.maxOrNull() ?: 1)
    val bottom = if (bars) 0 else ((real.minOrNull() ?: 0) - 5).coerceAtLeast(0)
    val valueSpan = max(1, top - bottom)
    val selection = MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth().height(height.dp).then(tap)) {
        Canvas(Modifier.matchParentSize()) {
            repeat(3) {
                val y = size.height * it / 2
                drawLine(color.copy(alpha = .15f), Offset(0f, y), Offset(size.width, y))
            }
            if (real.isEmpty()) return@Canvas
            val dx = size.width / values.size
            if (selectedIndex != null) {
                val x = (selectedIndex + .5f) * dx
                drawLine(selection.copy(alpha = .55f), Offset(x, 0f), Offset(x, size.height))
            }
            var prev: Offset? = null
            values.forEachIndexed { i, v ->
                if (v == null) {
                    prev = null
                    return@forEachIndexed
                }
                val h = (size.height - 6.dp.toPx()).coerceAtLeast(0f) * (v - bottom) / valueSpan
                val p = Offset((i + .5f) * dx, size.height - h - 2.dp.toPx())
                if (bars) {
                    val b = min(dx * .72f, 30.dp.toPx())
                    drawRoundRect(
                        if (i == selectedIndex) selection
                        else if (i == values.lastIndex) color else color.copy(alpha = .62f),
                        Offset(p.x - b / 2, p.y),
                        Size(b, h + 1),
                        CornerRadius(4.dp.toPx()),
                    )
                } else {
                    prev?.let { drawLine(color, it, p, 2.dp.toPx()) }
                    if (i == selectedIndex) drawCircle(selection, 5.dp.toPx(), p)
                    drawCircle(color, 2.4.dp.toPx(), p)
                    prev = p
                }
            }
        }
        if (selectedIndex != null && selectedLabel != null) {
            val value = values[selectedIndex] ?: return@Box
            val valueFraction = (value - bottom).toFloat() / valueSpan
            val y = 1f - (valueFraction * (height - 6) + 2) / height
            ChartTooltip(selectedLabel, (selectedIndex + .5f) / values.size, y)
        }
    }
}

internal fun buckets(points: List<Point>, days: Int, today: LocalDate): List<Point?> {
    if (days == 1) {
        val hourly =
            points.groupBy { Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).hour }
        return List(24) { hourly[it]?.lastOrNull() }
    }
    val daily = points.groupBy { it.day }.mapValues { it.value.last() }
    if (days < 365) return List(days) { daily[today.minusDays((days - 1 - it).toLong())] }
    val monthly = daily.entries.groupBy { YearMonth.from(it.key) }
    return List(12) { monthly[YearMonth.from(today).minusMonths(11L - it)]?.lastOrNull()?.value }
}

@Composable
fun Health(w: WatchModel) {
    var range by rememberSaveable { mutableIntStateOf(1) }
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    Choices(
        listOf(tr(R.string.day), tr(R.string.week), tr(R.string.month), tr(R.string.year)),
        range,
    ) {
        range = it
    }
    val days = listOf(1, 7, 30, 365)[range]
    val now = LocalDate.now()
    Hint(tr(R.string.history_chart))
    val data =
        remember(w.history, days, now) {
            w.history.filter { it.day in now.minusDays(days - 1L)..now }.groupBy { it.kind }
        }
    if (w.trusted()) {
        Fold(tr(R.string.sync), true) {
            Hint(tr(R.string.reading_hint))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ w.send(Protocol.command(109, 0)) }) { Text(tr(R.string.pulse)) }
                Button({ w.send(Protocol.command(107, 0)) }) { Text("SpO₂") }
            }
            Line(tr(R.string.stop_measure)) {
                w.send(Protocol.command(109, 255), Protocol.command(107, 255))
            }
            Line(tr(R.string.pulse) + " · " + tr(R.string.day)) { w.heartHistory() }
            Line(tr(R.string.sleep) + " · " + tr(R.string.nap)) {
                w.send(Protocol.command(50), Protocol.command(188, 1, 0))
            }
            Line(tr(R.string.sleep_sync_past), !w.importingSleep && !w.state.busy) {
                w.importPastSleep()
            }
            if (w.importingSleep) Hint(tr(R.string.sleep_syncing))
            else
                w.importedSleepCount?.let {
                    Hint(
                        if (it == 0) tr(R.string.sleep_no_past) else tr(R.string.sleep_imported, it)
                    )
                }
            Line(tr(R.string.training)) {
                w.send(Protocol.command(178, 6), Protocol.command(178, 0))
            }
        }
        VitalSchedule(w, TimedVital.PULSE)
        VitalSchedule(w, TimedVital.OXYGEN)
    } else Hint(tr(R.string.sync_hint))
    val labels =
        linkedMapOf(
            "steps" to R.string.steps,
            "pulse" to R.string.pulse,
            "sleep" to R.string.sleep,
            "oxygen" to R.string.oxygen,
            "nap" to R.string.nap,
            "m" to R.string.distance,
            "kcal" to R.string.kcal,
            "battery" to R.string.battery,
        )
    labels.forEach { (key, label) ->
        val pts = data[key].orEmpty()
        val p = pts.lastOrNull()
        val text = healthValue(key, p?.value)
        Tile {
            Row(
                Modifier.fillMaxWidth().clickable(enabled = p != null) { details = key },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.weight(1f)) { Title(tr(label)) }
                Title(text)
                if (p != null)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr(R.string.health_readings))
            }
            if (p == null && key != "sleep") Hint(tr(R.string.empty_data))
            if (p != null && (key != "sleep" || days > 1)) {
                Hint(timestamp(p.at))
                val color =
                    when (key) {
                        "pulse" -> coral
                        "sleep",
                        "nap" -> lilac
                        else -> primary
                    }
                val chart = remember(pts, days, now) { buckets(pts, days, now) }
                var selectedAt by rememberSaveable(key, days) { mutableStateOf<Long?>(null) }
                val selection =
                    chart.indexOfFirst { it != null && it.at == selectedAt }.takeIf { it >= 0 }
                val marker =
                    selection?.let { index ->
                        chart[index]?.let {
                            ChartLabel(healthValue(key, it.value), timestamp(it.at))
                        }
                    }
                Chart(
                    chart.map { it?.value },
                    color,
                    bars = key !in listOf("pulse", "battery", "oxygen"),
                    selectedIndex = selection,
                    selectedLabel = marker,
                ) { index ->
                    selectedAt = chart[index]?.at?.takeUnless { it == selectedAt }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (days == 1) {
                        Hint("00:00")
                        Hint("12:00")
                        Hint("24:00")
                    } else if (days == 7)
                        repeat(7) {
                            Hint(
                                now.minusDays(6L - it)
                                    .dayOfWeek
                                    .getDisplayName(
                                        java.time.format.TextStyle.SHORT,
                                        Locale.getDefault(),
                                    )
                            )
                        }
                    else {
                        Hint(now.minusDays(days - 1L).toString())
                        Hint(now.toString())
                    }
                }
                if (key == "battery")
                    estimateHours(w.history)?.let { Hint(tr(R.string.remaining) + " ≈ " + it) }
            }
            if (key == "sleep") SleepStages(w, p, data)
        }
    }
    details?.let { key ->
        val records = data[key].orEmpty()
        val label = labels[key]
        if (label != null) {
            AlertDialog(
                onDismissRequest = { details = null },
                title = { Text(tr(label)) },
                text = {
                    if (records.isEmpty()) Hint(tr(R.string.empty_data))
                    else
                        LazyColumn(Modifier.heightIn(max = 350.dp)) {
                            items(records.asReversed()) { reading ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                                    Box(Modifier.weight(1f)) { Hint(timestamp(reading.at)) }
                                    Text(healthValue(key, reading.value))
                                }
                            }
                        }
                },
                confirmButton = {
                    TextButton(onClick = { details = null }) { Text(tr(R.string.done)) }
                },
            )
        }
    }
    Fold(tr(R.string.training)) {
        if (data["training"].isNullOrEmpty() && data["gps"].isNullOrEmpty())
            Hint(tr(R.string.empty_data))
        data["training"]?.takeLast(30)?.reversed()?.forEach {
            Hint(timestamp(it.at) + " · #" + it.value)
        }
        data["gps"]?.takeLast(30)?.reversed()?.forEach {
            Hint(timestamp(it.at) + " · GPS %.2f ".format(it.value / 1000.0) + tr(R.string.km))
        }
    }
    GpsWalk(w)
    WalkHistory(w)
}

@Composable
private fun healthValue(kind: String, value: Int?): String =
    when {
        value == null -> "—"
        kind == "sleep" || kind == "nap" -> duration(value)
        kind == "m" -> "%.2f ".format(value / 1000.0) + tr(R.string.km)
        kind == "pulse" -> tr(R.string.pulse_bpm, value)
        kind in listOf("oxygen", "battery") -> "$value%"
        else -> "%,d".format(value)
    }

@Composable
private fun VitalSchedule(w: WatchModel, vital: TimedVital) {
    var menu by remember { mutableStateOf(false) }
    val pulse = vital == TimedVital.PULSE
    Fold(tr(if (pulse) R.string.pulse_schedule else R.string.oxygen_schedule)) {
        Hint(tr(if (pulse) R.string.pulse_schedule_hint else R.string.oxygen_schedule_hint))
        val interval = w.vitalMinutes[vital]
        val enabled = !w.state.busy && w.pendingVitalSettings == null
        Line(tr(R.string.vital_read_settings), enabled) { w.readVitalSchedule(vital) }
        if (w.pendingVitalSettings == vital) Hint(tr(R.string.vital_checking))
        else if (interval != null) {
            Box {
                Line(vitalIntervalLabel(interval), enabled) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    vital.intervals.forEach { minutes ->
                        DropdownMenuItem(
                            text = { Text(vitalIntervalLabel(minutes)) },
                            onClick = {
                                menu = false
                                w.readVitalSchedule(vital, minutes)
                            },
                            enabled = enabled && minutes != interval,
                        )
                    }
                }
            }
        }
        Line(
            tr(if (pulse) R.string.pulse_import else R.string.oxygen_import),
            !w.state.busy && w.importingVital == null,
        ) {
            w.importTimedVital(vital)
        }
        if (w.importingVital == vital) Hint(tr(R.string.vital_importing))
    }
}

@Composable
private fun vitalIntervalLabel(minutes: Int) =
    if (minutes == 0) tr(R.string.vital_off) else tr(R.string.vital_every, minutes)
