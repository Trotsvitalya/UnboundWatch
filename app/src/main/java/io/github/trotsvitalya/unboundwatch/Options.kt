package io.github.trotsvitalya.unboundwatch

import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.health.connect.*
import android.health.connect.datatypes.Device as HealthDevice
import android.health.connect.datatypes.Metadata
import android.health.connect.datatypes.StepsRecord
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.OutcomeReceiver
import android.widget.TextView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.annotation.RequiresApi
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.*
import kotlin.math.*

@Composable
fun BackgroundSwitch(w: WatchModel) {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(RequestPermission()) {}
    Toggle(tr(R.string.background), w.service || w.starting) { on ->
        if (on && w.saved == null) w.notice = R.string.not_ready
        else {
            w.background(on)
            if (
                on &&
                    Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
            )
                request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    Hint(tr(R.string.background_hint))
}

@Composable
fun Options(w: WatchModel) {
    val context = LocalContext.current
    w.revision
    val p = w.prefs
    Tile {
        Pref(w, "auto", R.string.auto, true)
        BackgroundSwitch(w)
        Pref(w, "showWeather", R.string.weather)
    }
    Fold(tr(R.string.theme), true) {
        Choices(listOf(tr(R.string.dark), tr(R.string.light), "AMOLED"), p.getInt("theme", 0)) {
            p.edit().putInt("theme", it).apply()
            w.revision++
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            accents.forEachIndexed { index, color ->
                Box(
                    Modifier.size(44.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(color)
                        .clickable {
                            p.edit().putInt("accent", index).apply()
                            w.revision++
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (index == p.getInt("accent", 0))
                        Icon(Icons.Default.Check, null, tint = Color.Black)
                }
            }
        }
        Pref(w, "above", R.string.arrange)
    }
    Fold(tr(R.string.target)) {
        var goal by rememberSaveable {
            mutableStateOf(p.getInt("goal", DEFAULT_STEP_GOAL).toString())
        }
        var calories by rememberSaveable {
            mutableStateOf(p.getInt("calorieGoal", DEFAULT_CALORIE_GOAL).toString())
        }
        val digits = KeyboardOptions(keyboardType = KeyboardType.Number)
        OutlinedTextField(
            goal,
            { goal = it.filter(Char::isDigit).take(5) },
            label = { Text(tr(R.string.steps)) },
            keyboardOptions = digits,
            singleLine = true,
        )
        OutlinedTextField(
            calories,
            { calories = it.filter(Char::isDigit).take(5) },
            label = { Text(tr(R.string.kcal)) },
            keyboardOptions = digits,
            singleLine = true,
        )
        Hint(tr(R.string.goal_hint))
        val value = goal.toIntOrNull() ?: 0
        val calorieGoal = calories.toIntOrNull() ?: 0
        Action(R.string.goal_edit, value >= 100 && calorieGoal > 0) {
            p.edit().putInt("goal", value).putInt("calorieGoal", calorieGoal).apply()
            w.revision++
            w.notice = R.string.done
        }
        Line(tr(R.string.send), value >= 100 && w.trusted()) { w.send(Protocol.goal(value)) }
    }
    Fold(tr(R.string.local)) { Backups(w) }
    if (Build.VERSION.SDK_INT >= 34) Fold("Health Connect") { ShareSteps(w) }
    Fold("Home Assistant · Tasker") {
        Hint(tr(R.string.steps_share))
        Pref(w, "tasker", R.string.auto_tasker)
        var url by remember { mutableStateOf("") }
        OutlinedTextField(
            url,
            { url = it },
            label = { Text("HTTPS · Home Assistant webhook") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
        )
        val s = w.state
        Action(
            R.string.send_phone,
            url.startsWith("https://") && s.steps != null && s.percent != null,
        ) {
            val endpoint = url.trim()
            val body =
                org.json.JSONObject().put("steps", s.steps).put("battery", s.percent).toString()
            w.network {
                require(Uri.parse(endpoint).path?.startsWith("/api/webhook/") == true)
                web(endpoint, body)
            }
        }
    }
    Fold(tr(R.string.log)) {
        Hint(tr(R.string.diag_note))
        val export =
            rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
                val text = w.diagnostics()
                if (uri != null) w.file(context, uri) { text }
            }
        Action(R.string.diagnostic) { export.launch("UnboundWatch-BLE.txt") }
        SelectionContainer {
            Text(
                w.log.takeLast(40).reversed().joinToString("\n"),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
            )
        }
    }
    Hint("UnboundWatch · 0.3.17-dev")
}

fun WatchModel.file(context: Context, uri: Uri, data: () -> String) {
    db.executor.execute {
        val ok =
            runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                        .bufferedWriter()
                        .use { it.write(data()) }
                }
                .isSuccess
        context.mainHandler().post { notice = if (ok) R.string.done else R.string.io_error }
    }
}

fun Context.mainHandler() = android.os.Handler(mainLooper)

@Composable
fun Backups(w: WatchModel) {
    val context = LocalContext.current
    val csv =
        rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
            if (uri != null) w.file(context, uri) { w.db.backup(true) }
        }
    val backup =
        rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
            if (uri != null) w.file(context, uri) { w.db.backup(false) }
        }
    val restore =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                w.db.executor.execute {
                    val ok =
                        runCatching {
                                val text =
                                    requireNotNull(context.contentResolver.openInputStream(uri))
                                        .bufferedReader()
                                        .use { reader ->
                                            val buf = CharArray(8192)
                                            buildString {
                                                while (true) {
                                                    val n = reader.read(buf)
                                                    if (n < 0) break
                                                    require(length + n <= 32_000_000)
                                                    append(buf, 0, n)
                                                }
                                            }
                                        }
                                w.db.restore(text)
                            }
                            .isSuccess
                    context.mainHandler().post {
                        w.reload()
                        w.notice = if (ok) R.string.done else R.string.io_error
                    }
                }
        }
    Hint(tr(R.string.export))
    Line("CSV") { csv.launch("UnboundWatch.csv") }
    Line("JSON") { backup.launch("UnboundWatch.json") }
    Line(tr(R.string.restore)) { restore.launch(arrayOf("application/json", "text/plain")) }
    var clear by remember { mutableStateOf(false) }
    Line(tr(R.string.clear)) { clear = true }
    if (clear)
        Confirm(
            tr(R.string.clear_warning),
            {
                w.disconnect()
                w.changeWalks {
                    clearHistory()
                    w.prefs
                        .edit()
                        .remove("steps")
                        .remove("percent")
                        .remove("day")
                        .remove("updated")
                        .remove("reached")
                        .apply()
                    context.mainHandler().post {
                        WatchWidget.update(context)
                        w.notice = R.string.done
                    }
                }
            },
        ) {
            clear = false
        }
}

class PrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            TextView(this).apply {
                setPadding(48, 100, 48, 48)
                textSize = 19f
                text = getString(R.string.health_privacy)
            }
        )
    }
}

@RequiresApi(34)
@Composable
private fun ShareSteps(w: WatchModel) {
    val c = LocalContext.current
    val permission = "android.permission.health.WRITE_STEPS"
    val p = w.history.latest("steps")
    fun insert() {
        if (p == null || p.day != LocalDate.now() || p.value > 1000000) return
        runCatching {
                val manager = requireNotNull(c.getSystemService(HealthConnectManager::class.java))
                val device =
                    HealthDevice.Builder()
                        .setManufacturer("Blackview")
                        .setModel("X20")
                        .setType(HealthDevice.DEVICE_TYPE_WATCH)
                        .build()
                val meta =
                    Metadata.Builder()
                        .setDevice(device)
                        .setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED)
                        .setClientRecordId("unboundwatch-steps-" + p.day)
                        .setClientRecordVersion(p.at)
                        .build()
                val start = p.day.atStartOfDay(ZoneId.systemDefault()).toInstant()
                val record =
                    StepsRecord.Builder(meta, start, Instant.ofEpochMilli(p.at), p.value.toLong())
                        .build()
                manager.insertRecords(
                    listOf(record),
                    c.mainExecutor,
                    object : OutcomeReceiver<InsertRecordsResponse, HealthConnectException> {
                        override fun onResult(result: InsertRecordsResponse) {
                            w.notice = R.string.done
                        }

                        override fun onError(error: HealthConnectException) {
                            w.notice = R.string.io_error
                        }
                    },
                )
            }
            .onFailure { w.notice = R.string.io_error }
    }
    val request =
        rememberLauncherForActivityResult(RequestPermission()) {
            if (it) insert() else w.notice = R.string.io_error
        }
    Hint(tr(R.string.health_privacy))
    if (p != null && p.day == LocalDate.now()) Hint(tr(R.string.steps_result, p.value))
    Action(R.string.write_steps, p?.day == LocalDate.now()) {
        if (c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) insert()
        else request.launch(permission)
    }
}
