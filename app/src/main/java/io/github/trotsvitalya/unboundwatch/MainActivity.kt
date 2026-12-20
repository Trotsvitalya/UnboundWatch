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
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val mint = Color(0xFF76E5C5)
private val ink = Color(0xFF0C1118)
private val panel = Color(0xFF19222E)

val languages =
    linkedMapOf(
        "en" to "English",
        "uk" to "Українська",
        "es" to "Español",
        "de" to "Deutsch",
        "fr" to "Français",
        "pl" to "Polski",
    )

class MainActivity : ComponentActivity() {
    private val watch
        get() = model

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
            getSystemService(LocaleManager::class.java).applicationLocales =
                LocaleList.forLanguageTags(tag)
        } else {
            getSharedPreferences("ui", MODE_PRIVATE).edit().putString("locale", tag).apply()
            recreate()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val request =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    watch.search()
                }
            val locale = resources.configuration.locales[0]
            val language = locale.language.takeIf { it in languages } ?: "en"
            val w = watch
            w.revision
            val mode = w.prefs.getInt("theme", 0)
            val color = accents[w.prefs.getInt("accent", 0)]
            val colors =
                if (mode == 1)
                    lightColorScheme(
                        primary =
                            listOf(
                                Color(0xFF006C60),
                                Color(0xFF255AAC),
                                Color(0xFF7144A7),
                                Color(0xFF95450B),
                            )[w.prefs.getInt("accent", 0)],
                        surface = Color(0xFFE7EEF3),
                        background = Color(0xFFF7FAFC),
                    )
                else
                    darkColorScheme(
                        primary = color,
                        onPrimary = ink,
                        surface = if (mode == 2) Color(0xFF101214) else panel,
                        background = if (mode == 2) Color.Black else ink,
                        onSurface = Color.White,
                        onBackground = Color.White,
                    )
            MaterialTheme(colorScheme = colors) {
                val host = remember { SnackbarHostState() }
                val msg = w.notice
                val message = if (msg != 0) tr(msg) else ""
                LaunchedEffect(msg) {
                    if (msg != 0) {
                        host.currentSnackbarData?.dismiss()
                        host.showSnackbar(message)
                        w.notice = 0
                    }
                }
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val tabs =
                    listOf(
                        R.string.home,
                        R.string.health,
                        R.string.watch,
                        R.string.alerts,
                        R.string.more,
                    )
                val icons =
                    listOf(
                        Icons.Default.Home,
                        Icons.Default.Favorite,
                        Icons.Default.Phone,
                        Icons.Default.Notifications,
                        Icons.Default.Settings,
                    )
                androidx.activity.compose.BackHandler(tab != 0) { tab = 0 }
                Scaffold(
                    snackbarHost = { SnackbarHost(host) },
                    bottomBar = {
                        NavigationBar(containerColor = colors.background, tonalElevation = 0.dp) {
                            tabs.forEachIndexed { i, id ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { tab = i },
                                    icon = { if (i == 2) WatchGlyph() else Icon(icons[i], null) },
                                    label = {
                                        Text(
                                            tr(id),
                                            maxLines = 1,
                                            fontSize = 10.sp,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    colors =
                                        NavigationBarItemDefaults.colors(
                                            indicatorColor = colors.primary,
                                            selectedIconColor = colors.onPrimary,
                                        ),
                                )
                            }
                        }
                    },
                ) { padding ->
                    key(tab) {
                        val scroll = rememberScrollState()
                        Column(
                            Modifier.fillMaxSize()
                                .padding(padding)
                                .verticalScroll(scroll)
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (tab == 0) WatchGlyph(colors.primary)
                                Text(
                                    if (tab == 0) " UnboundWatch" else tr(tabs[tab]),
                                    Modifier.weight(1f),
                                    fontSize = if (tab == 0) 23.sp else 28.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (tab == 4) LanguagePicker(language, ::setLanguage)
                                else if (w.state.percent != null)
                                    IconButton(onClick = w::refresh, enabled = !w.state.busy) {
                                        Icon(Icons.Default.Refresh, tr(R.string.sync))
                                    }
                            }
                            if (w.state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            when (tab) {
                                0 ->
                                    Home(w, { request.launch(scanPermissions) }, { tab = it }) {
                                        val intent =
                                            when (w.state.message) {
                                                R.string.bluetooth_off ->
                                                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                                R.string.location ->
                                                    if (
                                                        checkSelfPermission(
                                                            scanPermissions.first()
                                                        ) == PackageManager.PERMISSION_GRANTED
                                                    )
                                                        Intent(
                                                            Settings.ACTION_LOCATION_SOURCE_SETTINGS
                                                        )
                                                    else null
                                                else -> null
                                            }
                                        startActivity(
                                            intent
                                                ?: Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:$packageName"),
                                                )
                                        )
                                    }
                                1 -> Health(w)
                                2 -> Controls(w) { tab = 0 }
                                3 -> Alerts(w)
                                4 -> Options(w)
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        watch.resume()
    }

    override fun onStop() {
        if (!isChangingConfigurations) watch.leave()
        super.onStop()
    }
}

val accents = listOf(mint, Color(0xFF95BAFF), Color(0xFFCEADFF), Color(0xFFFFB779))
val muted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f)

@Composable
fun WatchGlyph(color: Color = LocalContentColor.current) {
    Canvas(Modifier.size(24.dp)) {
        drawCircle(color, 7.dp.toPx(), style = Stroke(2.dp.toPx()))
        drawLine(color, Offset(center.x, 0f), Offset(center.x, 5.dp.toPx()), 7.dp.toPx())
        drawLine(
            color,
            Offset(center.x, size.height),
            Offset(center.x, size.height - 5.dp.toPx()),
            7.dp.toPx(),
        )
        drawLine(color, center, center - Offset(0f, 4.dp.toPx()), 2.dp.toPx())
        drawLine(color, center, center + Offset(3.dp.toPx(), 2.dp.toPx()), 2.dp.toPx())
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
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        open = false
                        onLanguage(tag)
                    },
                )
            }
        }
    }
}
