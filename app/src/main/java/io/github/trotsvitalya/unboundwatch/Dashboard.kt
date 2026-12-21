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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.text.DateFormat
import java.text.NumberFormat
import java.time.*
import java.util.Date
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
        shape = RoundedCornerShape(17.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f)),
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
fun Home(
    w: WatchModel,
    search: () -> Unit,
    navigate: (Int) -> Unit,
    openSleep: () -> Unit,
    settings: () -> Unit,
) {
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
                Line(tr(R.string.sleep), click = openSleep)
            }
        }
        return
    }
    val today = LocalDate.now()
    val points =
        remember(w.history, today) { w.history.filter { it.kind == "steps" && it.day == today } }
    val steps = s.steps ?: points.lastOrNull()?.value
    val sleep = w.history.lastOrNull { it.kind == "sleep" && it.day == today }?.value
    val goal = w.prefs.getInt("goal", DEFAULT_STEP_GOAL).coerceAtLeast(1)
    val color = primary
    Tile(Modifier.clickable { navigate(2) }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(color.copy(alpha = .14f)),
                contentAlignment = Alignment.Center,
            ) {
                WatchGlyph(color)
            }
            Column(Modifier.weight(1f)) {
                Title(d.name ?: "X20")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        Modifier.size(7.dp)
                            .background(color, androidx.compose.foundation.shape.CircleShape)
                    )
                    Hint(tr(R.string.connected))
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr(R.string.watch), tint = muted)
        }
    }
    Tile {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BatteryGlyph(color)
            Column(Modifier.weight(1f)) {
                Text(
                    "${s.percent}%",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Hint(tr(R.string.battery))
            }
            Button(onClick = w::refresh, enabled = !s.busy, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr(R.string.refresh), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LinearProgressIndicator(
            progress = { s.percent.coerceIn(0, 100) / 100f },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        s.readAt?.let { Hint(tr(R.string.updated, DateFormat.getTimeInstance().format(Date(it)))) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HomeMetric(
            Modifier.weight(1f),
            tr(R.string.steps),
            steps?.let { "%,d".format(it) } ?: "—",
            color,
            false,
        ) {
            navigate(1)
        }
        HomeMetric(Modifier.weight(1f), tr(R.string.sleep), duration(sleep), lilac, true, openSleep)
    }
    if (w.enabled("above")) HomePulse(w) { navigate(1) }
    Tile {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Title(tr(R.string.steps_today)) }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                tr(R.string.health),
                Modifier.clickable { navigate(1) },
                tint = muted,
            )
        }
        if (points.isEmpty()) Hint(tr(R.string.empty_data))
        else {
            val buckets = remember(points, today) { buckets(points, 1, today) }
            var selected by rememberSaveable { mutableIntStateOf(-1) }
            val shown = buckets.getOrNull(selected)
            Chart(
                buckets.map { it?.value },
                color,
                selectedIndex = selected.takeIf { shown != null },
                selectedLabel = shown?.let { ChartLabel("%,d".format(it.value), timestamp(it.at)) },
            ) {
                selected = if (selected == it) -1 else it
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach {
                    Text(it, color = muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Hint(tr(R.string.target) + " · " + "%,d".format(goal))
        LinearProgressIndicator(
            progress = { ((steps ?: 0).toFloat() / goal).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        s.activity?.let {
            Hint(
                "%.2f %s  ·  %d %s"
                    .format(it.metres / 1000.0, tr(R.string.km), it.kcal, tr(R.string.kcal))
            )
        }
    }
    if (!w.enabled("above")) HomePulse(w) { navigate(1) }
    Fold(tr(R.string.home_connection)) { ConnectionDetails(w, navigate) }
    if (!w.trusted()) Line(tr(R.string.sync_hint)) { navigate(2) }
    if (w.enabled("showWeather")) Weather(w)
}

@Composable
private fun BatteryGlyph(color: Color) {
    Canvas(Modifier.size(29.dp, 23.dp)) {
        val body = size.width * .86f
        drawRoundRect(
            color,
            size = Size(body, size.height),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
        drawRoundRect(
            color,
            Offset(body, size.height * .28f),
            Size(size.width - body, size.height * .44f),
            CornerRadius(1.dp.toPx()),
        )
        val bolt =
            Path().apply {
                moveTo(body * .53f, size.height * .13f)
                lineTo(body * .30f, size.height * .56f)
                lineTo(body * .48f, size.height * .56f)
                lineTo(body * .43f, size.height * .87f)
                lineTo(body * .69f, size.height * .42f)
                lineTo(body * .51f, size.height * .42f)
                close()
            }
        drawPath(bolt, Color(0xFF12131A))
    }
}

@Composable
private fun HomeMetric(
    modifier: Modifier,
    label: String,
    value: String,
    color: Color,
    sleep: Boolean,
    click: () -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    Tile(modifier.clickable(onClick = click)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Canvas(Modifier.size(21.dp)) {
                if (sleep) {
                    drawCircle(color, size.minDimension * .41f)
                    drawCircle(
                        surface,
                        size.minDimension * .35f,
                        Offset(size.width * .68f, size.height * .31f),
                    )
                } else {
                    val stroke = 2.dp.toPx()
                    drawCircle(
                        color,
                        size.width * .095f,
                        Offset(size.width * .61f, size.height * .13f),
                    )
                    val hip = Offset(size.width * .46f, size.height * .54f)
                    val shoulder = Offset(size.width * .54f, size.height * .34f)
                    drawLine(color, shoulder, hip, stroke, StrokeCap.Round)
                    drawLine(
                        color,
                        hip,
                        Offset(size.width * .76f, size.height * .88f),
                        stroke,
                        StrokeCap.Round,
                    )
                    drawLine(
                        color,
                        hip,
                        Offset(size.width * .23f, size.height * .9f),
                        stroke,
                        StrokeCap.Round,
                    )
                    drawLine(
                        color,
                        shoulder,
                        Offset(size.width * .75f, size.height * .55f),
                        stroke,
                        StrokeCap.Round,
                    )
                    drawLine(
                        color,
                        shoulder,
                        Offset(size.width * .28f, size.height * .46f),
                        stroke,
                        StrokeCap.Round,
                    )
                }
            }
            Text(
                value,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                Modifier.weight(1f),
                color = muted,
                style = MaterialTheme.typography.bodyMedium,
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                Modifier.size(17.dp),
                tint = muted,
            )
        }
    }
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
private fun HomePulse(w: WatchModel, openHealth: () -> Unit) {
    val now = LocalDate.now()
    val points =
        remember(w.history, now) { w.history.filter { it.kind == "pulse" && it.day == now } }
    if (points.isEmpty()) return
    Tile(Modifier.clickable(onClick = openHealth)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.Favorite, null, tint = coral)
            Text(tr(R.string.pulse), Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text(tr(R.string.pulse_bpm, points.last().value), fontWeight = FontWeight.Bold)
        }
        Chart(points.takeLast(30).map { it.value }, coral, 38, false)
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
    scale: HealthChartScale? = null,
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
    val inset = if (scale == null) 4.dp else 8.dp
    fun fraction(value: Int) =
        scale?.fraction(value.toDouble()) ?: (value - bottom).toFloat() / valueSpan
    Box(Modifier.fillMaxWidth().height(height.dp).then(tap)) {
        Canvas(Modifier.matchParentSize()) {
            val topY = inset.toPx()
            val bottomY = size.height - topY
            fun y(fraction: Float) = bottomY - (bottomY - topY) * fraction
            repeat(3) {
                val tickY = y(it / 2f)
                drawLine(color.copy(alpha = .18f), Offset(0f, tickY), Offset(size.width, tickY))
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
                val p = Offset((i + .5f) * dx, y(fraction(v)))
                if (bars) {
                    val b = min(dx * .72f, 30.dp.toPx())
                    drawRoundRect(
                        if (i == selectedIndex) selection
                        else if (i == values.lastIndex) color else color.copy(alpha = .62f),
                        Offset(p.x - b / 2, p.y),
                        Size(b, (bottomY - p.y).coerceAtLeast(1.dp.toPx())),
                        CornerRadius(4.dp.toPx()),
                    )
                    if (scale != null && v > scale.top)
                        drawLine(
                            color,
                            Offset(p.x - b / 2, topY),
                            Offset(p.x + b / 2, topY),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                } else {
                    prev?.let { drawLine(color, it, p, 2.dp.toPx()) }
                    if (i == selectedIndex) drawCircle(selection, 5.dp.toPx(), p)
                    drawCircle(color, 2.4.dp.toPx(), p)
                    prev = p
                }
            }
            if (scale != null && scale.average <= scale.top) {
                val averageY = y(scale.fraction(scale.average))
                drawLine(
                    color,
                    Offset(0f, averageY),
                    Offset(size.width, averageY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
                )
            }
        }
        if (selectedIndex != null && selectedLabel != null) {
            val value = values[selectedIndex] ?: return@Box
            val y = (height - inset.value - (height - 2 * inset.value) * fraction(value)) / height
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
fun Health(w: WatchModel, openSleep: () -> Unit) {
    w.revision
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
        Fold(tr(R.string.sync)) {
            Hint(tr(R.string.reading_hint))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ w.send(Protocol.command(109, 0)) }) { Text(tr(R.string.pulse)) }
                Button({ w.send(Protocol.command(107, 0)) }) { Text("SpO₂") }
            }
            Line(tr(R.string.stop_measure)) {
                w.send(Protocol.command(109, 255), Protocol.command(107, 255))
            }
            Line(tr(R.string.pulse) + " · " + tr(R.string.day)) { w.heartHistory() }
            SleepSyncActions(w)
            Line(tr(R.string.training)) {
                w.send(Protocol.command(178, 6), Protocol.command(178, 0))
            }
        }
        VitalSchedule(w, TimedVital.PULSE)
        VitalSchedule(w, TimedVital.OXYGEN)
    } else Hint(tr(R.string.sync_hint))
    val labels =
        linkedMapOf(
            "sleep" to R.string.sleep,
            "steps" to R.string.steps,
            "pulse" to R.string.pulse,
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
                Modifier.fillMaxWidth().clickable(enabled = p != null || key == "sleep") {
                    if (key == "sleep") openSleep() else details = key
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.weight(1f)) { Title(tr(label)) }
                Title(text)
                if (p != null || key == "sleep")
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
                val goal =
                    when (key) {
                        "steps" -> w.prefs.getInt("goal", DEFAULT_STEP_GOAL)
                        "kcal" -> w.prefs.getInt("calorieGoal", DEFAULT_CALORIE_GOAL)
                        else -> null
                    }
                var selectedAt by rememberSaveable(key, days) { mutableStateOf<Long?>(null) }
                val selection =
                    chart.indexOfFirst { it != null && it.at == selectedAt }.takeIf { it >= 0 }
                val marker =
                    selection?.let { index ->
                        chart[index]?.let {
                            ChartLabel(healthValue(key, it.value), timestamp(it.at))
                        }
                    }
                HealthChart(
                    kind = key,
                    values = chart.map { it?.value },
                    color = color,
                    goal = goal,
                    days = days,
                    today = now,
                    selectedIndex = selection,
                    selectedLabel = marker,
                ) { index ->
                    selectedAt = chart[index]?.at?.takeUnless { it == selectedAt }
                }
                if (key == "battery")
                    estimateHours(w.history)?.let { Hint(tr(R.string.remaining) + " ≈ " + it) }
            }
            if (key == "sleep" && p == null) Hint(tr(R.string.sleep_no_timeline))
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
private fun HealthChart(
    kind: String,
    values: List<Int?>,
    color: Color,
    goal: Int?,
    days: Int,
    today: LocalDate,
    selectedIndex: Int?,
    selectedLabel: ChartLabel?,
    select: (Int) -> Unit,
) {
    val bars = kind !in listOf("pulse", "battery", "oxygen")
    val scale = remember(values, bars, goal) { healthChartScale(values, bars, goal) } ?: return
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getNumberInstance(locale) }
    val chartHeight = 105
    val labelStyle = MaterialTheme.typography.labelSmall
    val ticks = listOf(scale.top, scale.midpoint, scale.bottom).distinct()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.height(chartHeight.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            ticks.forEach { value ->
                val label =
                    when (kind) {
                        "sleep",
                        "nap" -> duration(value)
                        "m" -> numbers.format(value / 1000.0)
                        "oxygen",
                        "battery" -> "$value%"
                        else -> numbers.format(value)
                    }
                Text(label, color = muted, style = labelStyle)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Chart(
                values,
                color,
                height = chartHeight,
                bars = bars,
                selectedIndex = selectedIndex,
                selectedLabel = selectedLabel,
                scale = scale,
                select = select,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (days == 7) {
                    repeat(7) { index ->
                        val weekday =
                            today
                                .minusDays(6L - index)
                                .dayOfWeek
                                .getDisplayName(java.time.format.TextStyle.SHORT, locale)
                        Text(
                            weekday,
                            Modifier.weight(1f),
                            color = muted,
                            style = labelStyle,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    val labels =
                        if (days == 1) listOf("00:00", "12:00", "24:00")
                        else listOf(today.minusDays(days - 1L).toString(), today.toString())
                    labels.forEach { Text(it, color = muted, style = labelStyle) }
                }
            }
        }
    }
    val maximum = healthValue(kind, scale.peak)
    val average = healthValue(kind, scale.average.roundToInt())
    Text(
        tr(R.string.chart_peak, maximum) + "  ·  " + tr(R.string.chart_average, average),
        color = muted,
        style = MaterialTheme.typography.labelMedium,
    )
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
