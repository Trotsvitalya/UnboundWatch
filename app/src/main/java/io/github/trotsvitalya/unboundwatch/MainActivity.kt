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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import java.util.Locale

private val mint = Color(0xFF77E7C3)
private val ink = Color(0xFF101118)
private val panel = Color(0xFF1B1C25)

private enum class WatchPage(val tab: Int, val title: Int) {
    SLEEP(1, R.string.sleep),
    STUDIO(2, R.string.studio_title),
}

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
            val accent = w.prefs.getInt("accent", 0).coerceIn(accents.indices)
            val color = accents[accent]
            val colors =
                if (mode == 1)
                    lightColorScheme(
                        primary =
                            listOf(
                                Color(0xFF006C60),
                                Color(0xFF255AAC),
                                Color(0xFF7144A7),
                                Color(0xFF95450B),
                            )[accent],
                        surface = Color(0xFFE7EEF3),
                        background = Color(0xFFF7FAFC),
                    )
                else
                    darkColorScheme(
                        primary = color,
                        onPrimary = ink,
                        surface = if (mode == 2) Color(0xFF101115) else panel,
                        surfaceVariant = if (mode == 2) Color(0xFF1B1D24) else Color(0xFF242630),
                        background = if (mode == 2) Color.Black else ink,
                        onSurface = Color(0xFFF6F5FA),
                        onBackground = Color(0xFFF6F5FA),
                        onSurfaceVariant = Color(0xFFC5C4D0),
                        outline = Color(0xFF777785),
                        outlineVariant = Color(0xFF30313D),
                        secondary = Color(0xFFCEADFF),
                        secondaryContainer = Color(0xFF30263F),
                        onSecondaryContainer = Color(0xFFF0DBFF),
                    )
            SideEffect {
                window.statusBarColor = colors.background.toArgb()
                window.navigationBarColor = colors.background.toArgb()
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = mode == 1
                    isAppearanceLightNavigationBars = mode == 1
                }
            }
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
                var page by rememberSaveable { mutableStateOf<WatchPage?>(null) }
                var returnTab by rememberSaveable { mutableIntStateOf(0) }
                var templateStudio by rememberSaveable { mutableStateOf(false) }
                val screenState = rememberSaveableStateHolder()
                fun navigate(index: Int) {
                    tab = index
                    page = null
                }
                fun open(destination: WatchPage) {
                    returnTab = tab
                    tab = destination.tab
                    page = destination
                }
                fun openStudio(template: X20FaceTemplate?) {
                    w.faceTemplate = template
                    templateStudio = template != null
                    if (templateStudio) screenState.removeState("STUDIO-template")
                    open(WatchPage.STUDIO)
                }
                fun back() {
                    navigate(if (page != null) returnTab else 0)
                }
                val tabs =
                    listOf(
                        R.string.home,
                        R.string.health,
                        R.string.watch,
                        R.string.alerts,
                        R.string.more,
                    )
                androidx.activity.compose.BackHandler(tab != 0 || page != null) { back() }
                Scaffold(
                    containerColor = colors.background,
                    snackbarHost = { SnackbarHost(host) },
                    bottomBar = { WatchNavigation(tabs, tab, ::navigate) },
                ) { padding ->
                    val destination = page
                    val screenKey =
                        if (destination == WatchPage.STUDIO && templateStudio) "STUDIO-template"
                        else destination?.name ?: "tab-$tab"
                    screenState.SaveableStateProvider(screenKey) {
                        val scroll = rememberScrollState()
                        val scrollModifier =
                            if (destination == WatchPage.STUDIO) Modifier
                            else Modifier.verticalScroll(scroll)
                        Column(
                            Modifier.fillMaxSize()
                                .padding(padding)
                                .then(scrollModifier)
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (destination != null) {
                                    IconButton(
                                        onClick = ::back,
                                        modifier = Modifier.offset(x = (-8).dp),
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowBack,
                                            tr(R.string.navigate_back),
                                        )
                                    }
                                }
                                Text(
                                    if (tab == 0) "UnboundWatch"
                                    else tr(destination?.title ?: tabs[tab]),
                                    Modifier.weight(1f),
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (tab == 4) LanguagePicker(language, ::setLanguage)
                                else if (tab == 0)
                                    IconButton(onClick = { navigate(4) }) {
                                        Icon(Icons.Outlined.Settings, tr(R.string.settings))
                                    }
                                else if (destination == null && w.state.percent != null)
                                    IconButton(onClick = w::refresh, enabled = !w.state.busy) {
                                        Icon(Icons.Default.Refresh, tr(R.string.sync))
                                    }
                            }
                            if (w.state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            when (destination) {
                                WatchPage.SLEEP -> SleepScreen(w)
                                WatchPage.STUDIO ->
                                    PhotoFaceBuilder(w, Modifier.weight(1f), templateStudio) {
                                        navigate(0)
                                    }
                                null ->
                                    when (tab) {
                                        0 ->
                                            Home(
                                                w,
                                                { request.launch(scanPermissions) },
                                                ::navigate,
                                                { open(WatchPage.SLEEP) },
                                            ) {
                                                val intent =
                                                    when (w.state.message) {
                                                        R.string.bluetooth_off ->
                                                            Intent(
                                                                Settings.ACTION_BLUETOOTH_SETTINGS
                                                            )
                                                        R.string.location ->
                                                            if (
                                                                checkSelfPermission(
                                                                    scanPermissions.first()
                                                                ) ==
                                                                    PackageManager
                                                                        .PERMISSION_GRANTED
                                                            )
                                                                Intent(
                                                                    Settings
                                                                        .ACTION_LOCATION_SOURCE_SETTINGS
                                                                )
                                                            else null
                                                        else -> null
                                                    }
                                                startActivity(
                                                    intent
                                                        ?: Intent(
                                                            Settings
                                                                .ACTION_APPLICATION_DETAILS_SETTINGS,
                                                            Uri.parse("package:$packageName"),
                                                        )
                                                )
                                            }
                                        1 -> Health(w) { open(WatchPage.SLEEP) }
                                        2 -> Controls(w, { navigate(0) }, ::openStudio)
                                        3 -> Alerts(w)
                                        4 -> Options(w)
                                    }
                            }
                            if (destination != WatchPage.STUDIO) Spacer(Modifier.height(6.dp))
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

@Composable
private fun WatchNavigation(labels: List<Int>, selected: Int, navigate: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.background) {
        Column {
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                labels.forEachIndexed { index, label ->
                    val active = index == selected
                    val tint = if (active) colors.primary else colors.onSurfaceVariant
                    Column(
                        Modifier.weight(1f)
                            .selectable(active, role = Role.Tab) { navigate(index) }
                            .heightIn(min = 60.dp)
                            .padding(horizontal = 3.dp, vertical = 7.dp),
                        verticalArrangement =
                            Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        when (index) {
                            0 -> Icon(Icons.Outlined.Home, null, tint = tint)
                            1 -> Icon(Icons.Outlined.FavoriteBorder, null, tint = tint)
                            2 -> WatchGlyph(tint)
                            3 -> Icon(Icons.Outlined.Notifications, null, tint = tint)
                            else ->
                                Canvas(Modifier.size(24.dp)) {
                                    for (x in listOf(.25f, .5f, .75f)) drawCircle(
                                        tint,
                                        1.7.dp.toPx(),
                                        Offset(size.width * x, center.y),
                                    )
                                }
                        }
                        Text(
                            tr(label),
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Box(
                            Modifier.size(24.dp, 2.dp)
                                .background(
                                    if (active) colors.primary else Color.Transparent,
                                    RoundedCornerShape(1.dp),
                                )
                        )
                    }
                }
            }
        }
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
