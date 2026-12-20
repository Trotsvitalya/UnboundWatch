package io.github.trotsvitalya.unboundwatch

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val mint = Color(0xFF76E5C5)
private val ink = Color(0xFF0C1118)
private val panel = Color(0xFF19222E)
private val muted = Color(0xFFB2C1D2)
private val languages = linkedMapOf(
    "en" to "English", "uk" to "Українська", "es" to "Español",
    "de" to "Deutsch", "fr" to "Français"
)

class MainActivity : ComponentActivity() {
    private val watch by viewModels<WatchModel>()

    override fun attachBaseContext(base: Context) {
        val tag = base.getSharedPreferences("ui", MODE_PRIVATE).getString("locale", "").orEmpty()
        if (Build.VERSION.SDK_INT < 33 && tag.isNotEmpty()) {
            val config = Configuration(base.resources.configuration)
            config.setLocale(Locale.forLanguageTag(tag))
            super.attachBaseContext(base.createConfigurationContext(config))
        } else {
            super.attachBaseContext(base)
        }
    }

    private fun setLanguage(tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            getSharedPreferences("ui", MODE_PRIVATE).edit().putString("locale", tag).apply()
            recreate()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val request = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { watch.search() }
            val locale = resources.configuration.locales[0]
            val language = locale.language.takeIf { it in languages } ?: "en"
            MaterialTheme(colorScheme = darkColorScheme(
                background = ink, surface = panel, primary = mint, onPrimary = ink,
                onBackground = Color.White, onSurface = Color.White
            )) {
                Dashboard(watch, language, ::setLanguage, { request.launch(scanPermissions) }) {
                    val intent = when (watch.state.message) {
                        R.string.bluetooth_off -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                        R.string.location -> if (checkSelfPermission(scanPermissions.first()) == PackageManager.PERMISSION_GRANTED) {
                            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                        } else null
                        else -> null
                    }
                    startActivity(intent ?: Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")))
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && (watch.state.selected != null || watch.state.message == R.string.scanning)) {
            watch.reset()
        }
    }
}

@Composable
private fun Dashboard(
    watch: WatchModel, language: String, onLanguage: (String) -> Unit,
    search: () -> Unit, settings: () -> Unit
) {
    val state = watch.state
    val scanning = state.message == R.string.scanning
    val busy = scanning || state.readingSteps || (state.selected != null && state.percent == null)
    Surface(Modifier.fillMaxSize(), color = ink) {
        LazyColumn(
            Modifier.fillMaxSize().safeDrawingPadding(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("UnboundWatch", Modifier.weight(1f), fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    LanguagePicker(language, onLanguage)
                }
            }
            item {
                Surface(shape = RoundedCornerShape(28.dp), color = panel) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.selected?.name ?: if (state.selected == null) "Blackview X20"
                            else stringResource(R.string.unknown), fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BatteryDial(state.percent)
                        val message = if (state.readAt != null) {
                            val time = DateFormat.getTimeInstance(DateFormat.MEDIUM, Locale.forLanguageTag(language))
                            stringResource(R.string.updated, time.format(Date(state.readAt)))
                        } else stringResource(state.message)
                        Text(message, color = muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        if (state.steps != null) {
                            Text(stringResource(R.string.steps_result, state.steps),
                                Modifier.padding(top = 12.dp), color = mint, fontSize = 20.sp)
                        }
                        if (state.stepError) Text(stringResource(R.string.steps_error), color = muted)
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
                    }
                }
            }
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (state.selected == null) {
                        Button(if (scanning) watch::stopSearch else search, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(if (scanning) R.string.stop else R.string.scan))
                        }
                    } else {
                        if (state.percent != null) {
                            Button(watch::refresh, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy) {
                                Text(stringResource(R.string.refresh))
                            }
                            if (state.supportsSteps) {
                                OutlinedButton(watch::readSteps, Modifier.padding(top = 8.dp).fillMaxWidth(), enabled = !busy) {
                                    Text(stringResource(R.string.steps_read))
                                }
                            }
                        }
                        TextButton(watch::reset) { Text(stringResource(R.string.disconnect)) }
                    }
                    if (state.message in listOf(R.string.bluetooth_off, R.string.location, R.string.permission)) {
                        TextButton(settings) { Text(stringResource(R.string.settings)) }
                    }
                }
            }
            if (state.nearby.isNotEmpty()) {
                item { Text(stringResource(R.string.nearby), Modifier.fillMaxWidth(), color = muted) }
                items(state.nearby, key = { it.address }) { device ->
                    Surface(onClick = { watch.connect(device) }, shape = RoundedCornerShape(16.dp), color = panel) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(device.name ?: stringResource(R.string.unknown), fontWeight = FontWeight.Bold)
                                Text(device.address, color = muted, fontSize = 12.sp)
                            }
                            Text("${device.signal} dBm", color = mint, fontSize = 13.sp)
                        }
                    }
                }
            }
            if (state.services.isNotEmpty()) {
                item {
                    var expanded by remember { mutableStateOf(false) }
                    TextButton({ expanded = !expanded }) {
                        Text(stringResource(R.string.services, state.services.size) + if (expanded) "   −" else "   +")
                    }
                    if (expanded) SelectionContainer {
                        Text(state.services.joinToString("\n"), fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp, color = muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguagePicker(language: String, onLanguage: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(language.uppercase(Locale.ROOT) + " ▾")
        }
        DropdownMenu(open, { open = false }) {
            Text(stringResource(R.string.language), Modifier.padding(16.dp), color = muted)
            val choices = mapOf("" to stringResource(R.string.system_language)) + languages
            choices.forEach { (tag, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onLanguage(tag) })
            }
        }
    }
}

@Composable
private fun BatteryDial(percent: Int?) {
    Box(Modifier.padding(vertical = 14.dp).size(186.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            repeat(60) { index ->
                rotate(index * 6f) {
                    drawLine(if (index % 5 == 0) muted else Color(0xFF445267),
                        Offset(center.x, 0f), Offset(center.x, if (index % 5 == 0) 7.dp.toPx() else 3.dp.toPx()),
                        1.5.dp.toPx(), StrokeCap.Round)
                }
            }
            val inset = 17.dp.toPx()
            val diameter = size.width - 2 * inset
            fun arc(color: Color, sweep: Float) = drawArc(
                color, -90f, sweep, false, Offset(inset, inset),
                androidx.compose.ui.geometry.Size(diameter, diameter), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round)
            )
            arc(Color(0xFF323F4F), 360f)
            if (percent != null && percent > 0) arc(mint, 3.6f * percent)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(percent?.let { "$it%" } ?: "—", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = mint)
            Text(stringResource(R.string.battery), fontSize = 14.sp, color = muted)
        }
    }
}
