package io.github.trotsvitalya.unboundwatch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val lanes = listOf(SleepStage.AWAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP)

@Composable
private fun SleepStage.label() =
    when (this) {
        SleepStage.AWAKE -> tr(R.string.sleep_awake)
        SleepStage.REM -> "REM"
        SleepStage.LIGHT -> tr(R.string.light_sleep)
        SleepStage.DEEP -> tr(R.string.deep)
    }

@Composable
private fun SleepStage.color() =
    when (this) {
        SleepStage.AWAKE -> coral
        SleepStage.REM -> lilac
        SleepStage.LIGHT -> primary
        SleepStage.DEEP -> Color(0xFF638BE6)
    }

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

private fun sleepTime(minute: Int) =
    LocalTime.ofSecondOfDay(minute % 1440 * 60L).format(clockFormat)

@Composable
internal fun SleepStages(w: WatchModel, summary: Point?, readings: Map<String, List<Point>>) {
    var nights by remember { mutableStateOf<List<RecordedSleep>?>(null) }
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(w.sleepRevision) {
        try {
            nights = withContext(Dispatchers.IO) { w.db.sleepNights() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            nights = emptyList()
            w.notice = R.string.io_error
        }
    }
    val list = nights ?: return
    if (list.isEmpty()) {
        if (summary != null) {
            listOf("light" to tr(R.string.light_sleep), "deep" to tr(R.string.deep), "rem" to "REM")
                .forEach { (kind, label) ->
                    val minutes = readings[kind]?.lastOrNull { it.at == summary.at }?.value
                    if (minutes != null) Hint("$label · ${duration(minutes)}")
                }
        }
        Hint(tr(R.string.sleep_no_timeline))
        return
    }
    val index = list.indexOfFirst { it.day.toEpochDay() == selectedDay }.coerceAtLeast(0)
    val night = list[index]
    val locale = LocalConfiguration.current.locales[0]
    val date =
        night.day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { selectedDay = list[index + 1].day.toEpochDay() },
            enabled = index < list.lastIndex,
        ) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr(R.string.sleep_older))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr(R.string.sleep_phases), style = MaterialTheme.typography.titleSmall)
            Hint(date)
        }
        IconButton(
            onClick = { selectedDay = if (index == 1) null else list[index - 1].day.toEpochDay() },
            enabled = index > 0,
        ) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr(R.string.sleep_newer))
        }
    }
    val timeline = night.timeline
    var selected by remember(night) { mutableStateOf<SleepInterval?>(null) }
    var selectedStage by remember(night) { mutableStateOf<SleepStage?>(null) }
    Text(tr(R.string.sleep_asleep, duration(timeline.summary.total)))
    SleepTimelineChart(timeline, selected) { interval ->
        selected = interval.takeUnless { it == selected }
        selectedStage = null
    }
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale) }
    lanes.forEach { stage ->
        val minutes = timeline.minutes(stage)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { selectedStage = stage },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(9.dp).background(stage.color(), CircleShape))
            Text(stage.label(), Modifier.weight(1f))
            Hint(
                duration(minutes) +
                    " · " +
                    percent.format(minutes.toDouble() / (timeline.end - timeline.start))
            )
        }
    }
    var expanded by rememberSaveable(night.day.toEpochDay()) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(tr(if (expanded) R.string.sleep_hide_intervals else R.string.sleep_show_intervals))
    }
    if (expanded)
        timeline.intervals.forEach { interval ->
            Line(interval.caption()) {
                selected = interval
                selectedStage = null
            }
        }
    val stage = selectedStage
    if (stage != null) {
        fun dismiss() {
            selectedStage = null
        }
        val intervals = timeline.intervals.filter { it.stage == stage }
        AlertDialog(
            onDismissRequest = ::dismiss,
            title = { Text(stage.label()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (intervals.isEmpty()) Hint(tr(R.string.empty_data))
                    else {
                        Hint(tr(R.string.sleep_stage_total, duration(timeline.minutes(stage))))
                        LazyColumn(
                            Modifier.heightIn(max = 300.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(intervals) { item -> Hint(item.caption()) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = ::dismiss) { Text(tr(R.string.done)) } },
        )
    }
}

@Composable
private fun SleepInterval.caption() =
    tr(R.string.sleep_interval, stage.label(), sleepTime(start), sleepTime(end), duration(minutes))

@Composable
private fun SleepTimelineChart(
    timeline: SleepTimeline,
    selected: SleepInterval?,
    select: (SleepInterval) -> Unit,
) {
    val onSelect by rememberUpdatedState(select)
    val colors = lanes.map { it.color() }
    val divider = MaterialTheme.colorScheme.outlineVariant
    val selection = MaterialTheme.colorScheme.onSurface
    val span = timeline.end - timeline.start
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            lanes.forEach {
                Box(Modifier.height(27.dp), contentAlignment = Alignment.CenterStart) {
                    Text(it.label(), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Box(
                Modifier.fillMaxWidth().height(108.dp).pointerInput(timeline) {
                    detectTapGestures { point ->
                        val minute = timeline.start + (span * point.x / size.width).toInt()
                        timeline.intervals
                            .firstOrNull { minute in it.start until it.end }
                            ?.let(onSelect)
                    }
                }
            ) {
                Canvas(Modifier.matchParentSize()) {
                    val laneHeight = size.height / lanes.size
                    fun x(minute: Int) = (minute - timeline.start) * size.width / span
                    for (tick in 0..4) {
                        val position = size.width * tick / 4
                        drawLine(divider, Offset(position, 0f), Offset(position, size.height))
                    }
                    val midnight = (timeline.start / 1440 + 1) * 1440
                    if (midnight < timeline.end) {
                        val position = x(midnight)
                        drawLine(
                            selection.copy(alpha = 0.45f),
                            Offset(position, 0f),
                            Offset(position, size.height),
                        )
                    }
                    timeline.intervals.forEach { interval ->
                        val lane = lanes.indexOf(interval.stage)
                        val top = lane * laneHeight + laneHeight * 0.24f
                        val left = x(interval.start)
                        drawRect(
                            color = if (selected == interval) selection else colors[lane],
                            topLeft = Offset(left, top),
                            size = Size(x(interval.end) - left, laneHeight * 0.52f),
                        )
                    }
                    selected?.let { interval ->
                        val position = (x(interval.start) + x(interval.end)) / 2f
                        drawLine(
                            selection.copy(alpha = .55f),
                            Offset(position, 0f),
                            Offset(position, size.height),
                        )
                    }
                }
                selected?.let { interval ->
                    val midpoint = (interval.start + interval.end) / 2f
                    val anchor = (midpoint - timeline.start) / span
                    val lane = (lanes.indexOf(interval.stage) + .5f) / lanes.size
                    ChartTooltip(
                        ChartLabel(
                            interval.stage.label() + " · " + duration(interval.minutes),
                            sleepTime(interval.start) + "–" + sleepTime(interval.end),
                        ),
                        anchor,
                        lane,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(timeline.start, timeline.start + span / 2, timeline.end).forEach {
                    Text(sleepTime(it), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
