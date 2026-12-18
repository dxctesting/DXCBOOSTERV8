package dxcflix.optimizer.com.ui

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.R
import dxcflix.optimizer.com.core.AppInfo
import dxcflix.optimizer.com.core.AppLanguage
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.Config
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Stats
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.Tier
import dxcflix.optimizer.com.core.readStats
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

internal enum class Page(val icon: ImageVector, val accent: Color, val secondary: Color, val tertiary: Color) {
    BOOST(Icons.Default.Bolt, Neon, NeonCyan, ElectricBlue),
    GAMES(Icons.Default.SportsEsports, NeonYellow, NeonOrange, NeonCyan),
    SHELL(Icons.Default.Terminal, NeonCyan, ElectricBlue, NeonPurple),
    MODULES(Icons.Default.Extension, NeonPurple, NeonMagenta, NeonPink),
    TOOLS(Icons.Default.Build, NeonOrange, NeonYellow, NeonCyan),
    LOGS(Icons.AutoMirrored.Filled.ReceiptLong, NeonPink, NeonCyan, NeonPurple)
}

internal enum class Picker { NONE, LAUNCH, WHITELIST, GAMES, PROFILE_GAME }

/** Shell work must finish even if the screen is closed halfway, so it is not tied to the UI. */
internal val work = CoroutineScope(
    SupervisorJob() + Dispatchers.Default +
        CoroutineExceptionHandler { _, e -> Log.e("DXC", "Task failed", e) }
)

@Composable
fun Root(core: CoreEngine, onRequestNotifications: () -> Unit) {
    val booster = core.performanceEngine
    val config by core.store.config.collectAsStateWithLifecycle()
    val themeCfg by core.themeStudio.config.collectAsStateWithLifecycle()
    val state by core.shizuku.state.collectAsStateWithLifecycle()
    val busy by booster.busy.collectAsStateWithLifecycle()
    val launching by booster.launching.collectAsStateWithLifecycle()

    var page by rememberSaveable { mutableStateOf(Page.BOOST) }
    var picker by remember { mutableStateOf(Picker.NONE) }
    var showReport by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var showHelpAbout by rememberSaveable { mutableStateOf(false) }
    var showDeviceModal by rememberSaveable { mutableStateOf(false) }
    var editingProfilePkg by rememberSaveable { mutableStateOf<String?>(null) }

    val backdrop = rememberGraphicsLayer()
    val uiStrings = remember(config.language) { stringsFor(config.language) }

    CompositionLocalProvider(
        LocalBackdrop provides backdrop,
        LocalStrings provides uiStrings,
        LocalThemeStudio provides themeCfg
    ) {
        Box(Modifier.fillMaxSize().background(AmoledBlack)) {
            Backdrop(
                layer = backdrop,
                primaryAccent = page.accent,
                secondaryAccent = page.secondary,
                tertiaryAccent = page.tertiary
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp)
            ) {
                TopBar(
                    core = core,
                    state = state,
                    language = config.language,
                    onToggleLanguage = {
                        val next = if (config.language == AppLanguage.EN) AppLanguage.SI else AppLanguage.EN
                        core.store.update { it.copy(language = next) }
                    },
                    onOpenGuide = { showGuide = true },
                    onOpenHelpAbout = { showHelpAbout = true }
                )
                AnimatedVisibility(
                    visible = busy != null,
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(tween(150)),
                    exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
                ) {
                    Text(
                        busy?.let { "● $it…" } ?: "",
                        color = page.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                    )
                }
                Box(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = {
                            val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                            (slideInHorizontally(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                                initialOffsetX = { full -> dir * (full / 6) }
                            ) + fadeIn(tween(210, easing = FastOutSlowInEasing)) + scaleIn(
                                initialScale = 0.975f,
                                animationSpec = tween(220, easing = FastOutSlowInEasing)
                            )).togetherWith(
                                slideOutHorizontally(
                                    animationSpec = tween(170, easing = FastOutSlowInEasing),
                                    targetOffsetX = { full -> -dir * (full / 8) }
                                ) + fadeOut(tween(140))
                            )
                        },
                        label = "tabTransition"
                    ) { activePage ->
                        when (activePage) {
                            Page.BOOST -> BoostPage(
                                core = core,
                                c = config,
                                busy = busy,
                                onOpenDeviceModal = { showDeviceModal = true },
                                onEditProfile = { editingProfilePkg = it },
                                report = { showReport = true },
                                pick = { picker = it }
                            )
                            Page.GAMES -> GamesPage(core = core)
                            Page.SHELL -> ShellPage(
                                core = core,
                                onModuleInstalled = { page = Page.MODULES }
                            )
                            Page.MODULES -> ModulesPage(core = core)
                            Page.TOOLS -> ToolsPage(
                                core = core,
                                c = config,
                                idle = busy == null,
                                busy = busy,
                                onRequestNotifications = onRequestNotifications,
                                onOpenGuide = { showGuide = true },
                                onOpenHelpAbout = { showHelpAbout = true },
                                pick = { picker = it }
                            )
                            Page.LOGS -> LogsPage(
                                booster = booster,
                                onReport = { showReport = true }
                            )
                        }
                    }
                }
                BottomGlassNav(page = page, onSelect = { page = it })
            }

            launching?.let { LaunchPopup(booster, it) }
            if (showReport) ReportPopup(booster) { showReport = false }
            if (showGuide) ShizukuGuideModal(core) { showGuide = false }
            if (showHelpAbout) HiddenHelpAndAboutModal(
                core = core,
                onOpenShizukuGuide = { showGuide = true },
                onDismiss = { showHelpAbout = false }
            )
            if (showDeviceModal) DeviceCapabilityModal(core) { showDeviceModal = false }
        }

        editingProfilePkg?.let { pkg ->
            GameProfileEditorDialog(
                pkg = pkg,
                label = booster.packages.label(pkg),
                existing = config.gameProfiles[pkg],
                onSave = { profile ->
                    core.store.upsertGameProfile(profile)
                    editingProfilePkg = null
                    if (config.perf) work.launch { booster.setPerf(true) }
                },
                onDelete = if (config.gameProfiles.containsKey(pkg)) ({
                    core.store.removeGameProfile(pkg)
                    editingProfilePkg = null
                    if (config.perf) work.launch { booster.setPerf(true) }
                }) else null,
                onDismiss = { editingProfilePkg = null }
            )
        }

        when (picker) {
            Picker.LAUNCH -> AppPicker(booster, "Add App", emptySet(), onDismiss = { picker = Picker.NONE }) { pkg ->
                picker = Picker.NONE
                booster.store.update { it.copy(customApp = pkg) }
                booster.startLaunch(pkg)
            }
            Picker.WHITELIST -> AppPicker(booster, "Protected Apps", config.whitelist + config.added, onDismiss = { picker = Picker.NONE }) { pkg ->
                booster.store.update {
                    if (pkg in it.whitelist || pkg in it.added) {
                        it.copy(
                            whitelist = it.whitelist - pkg,
                            added = it.added - pkg,
                            customApp = if (it.customApp == pkg) "" else it.customApp
                        )
                    } else it.copy(whitelist = it.whitelist + pkg)
                }
                work.launch { booster.protectionChanged(pkg) }
            }
            Picker.GAMES -> AppPicker(booster, "Target Games", config.games, onDismiss = { picker = Picker.NONE }) { pkg ->
                booster.store.update { it.copy(games = it.games.toggle(pkg)) }
                work.launch { booster.protectionChanged(pkg) }
            }
            Picker.PROFILE_GAME -> AppPicker(booster, "Select Game for Profile", config.gameProfiles.keys, onDismiss = { picker = Picker.NONE }) { pkg ->
                picker = Picker.NONE
                editingProfilePkg = pkg
            }
            Picker.NONE -> Unit
        }
    }
}

@Composable
private fun BottomGlassNav(page: Page, onSelect: (Page) -> Unit) {
    val s = LocalStrings.current
    fun label(p: Page) = when (p) {
        Page.BOOST -> s.tabBoost
        Page.GAMES -> s.tabGames
        Page.SHELL -> s.tabShell
        Page.MODULES -> s.tabModules
        Page.TOOLS -> s.tabTools
        Page.LOGS -> s.tabLogs
    }
    val entries = Page.entries
    val activeAccent by animateColorAsState(page.accent, tween(320), label = "navAccent")
    BoxWithConstraints(
        Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth()
            .height(62.dp)
            .liquidGlass(28.dp, tint = activeAccent)
            .padding(5.dp)
    ) {
        val tabWidth = maxWidth / entries.size
        val pillOffset by animateDpAsState(
            targetValue = tabWidth * page.ordinal,
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "navPillOffset"
        )
        // iOS 27 AMOLED smoked-glass sliding pill with vivid neon luminescence
        Box(
            Modifier
                .offset(x = pillOffset)
                .width(tabWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            activeAccent.copy(alpha = 0.24f),
                            activeAccent.copy(alpha = 0.08f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            activeAccent.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.25f),
                            activeAccent.copy(alpha = 0.35f)
                        )
                    ),
                    shape = RoundedCornerShape(22.dp)
                )
        )
        Row(Modifier.fillMaxSize()) {
            entries.forEach { p ->
                val selected = p == page
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.15f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "iconScale_${p.name}"
                )
                val itemColor by animateColorAsState(
                    targetValue = if (selected) p.accent else Color.White.copy(alpha = 0.78f),
                    animationSpec = tween(220),
                    label = "itemColor_${p.name}"
                )
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onSelect(p) }
                        .padding(vertical = 4.dp)
                        .testTag("nav_tab_${p.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = p.icon,
                        contentDescription = label(p),
                        tint = itemColor,
                        modifier = Modifier.size(19.dp).scale(iconScale)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label(p),
                        color = itemColor,
                        fontFamily = PlusJakartaFamily,
                        fontSize = 9.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun Set<String>.toggle(item: String) = if (item in this) this - item else this + item

internal fun Context.openIntent(intent: Intent) {
    runCatching { startActivity(intent) }
        .onFailure { Toast.makeText(this, "No app can open this", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun TopBar(
    core: CoreEngine,
    state: ShizukuState,
    language: AppLanguage,
    onToggleLanguage: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenHelpAbout: () -> Unit
) {
    val color = when (state) {
        ShizukuState.CONNECTED -> Neon
        ShizukuState.NEEDS_PERMISSION -> Amber
        else -> Danger
    }
    val pulse by rememberInfiniteTransition(label = "shizukuPulse").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dotAlpha"
    )
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.55f),
                            NeonCyan.copy(alpha = 0.65f),
                            NeonPurple.copy(alpha = 0.55f)
                        )
                    ),
                    RoundedCornerShape(12.dp)
                )
        ) {
            Image(
                painter = painterResource(R.drawable.dxc_logo),
                contentDescription = "DXCFLIX STUDIO",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.width(9.dp))
        Column {
            Row {
                Text("DXC", color = Neon, fontFamily = SpaceGroteskFamily, fontSize = 17.sp, fontWeight = FontWeight.Black)
                Text("BOOSTER", color = Color.White, fontFamily = SpaceGroteskFamily, fontSize = 17.sp, fontWeight = FontWeight.Black)
            }
            Text("DXCFLIX STUDIO", color = NeonCyan, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        }
        Spacer(Modifier.weight(1f))

        // Language toggle (EN / සිං)
        Box(
            Modifier
                .heightIn(min = 40.dp)
                .liquidGlass(14.dp, NeonCyan, blurEnabled = false)
                .clickable(onClick = onToggleLanguage)
                .padding(horizontal = 9.dp, vertical = 6.dp)
                .testTag("language_toggle_button"),
            contentAlignment = Alignment.Center
        ) {
            Text(language.shortLabel, color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }

        // Discreet Help, Color Alert Legend & About modal trigger
        IconButton(onClick = onOpenHelpAbout, modifier = Modifier.testTag("help_legend_button")) {
            Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Help & Color Alert Legend", tint = NeonCyan, modifier = Modifier.size(20.dp))
        }

        Row(
            Modifier
                .heightIn(min = 40.dp)
                .liquidGlass(18.dp, color, blurEnabled = false)
                .clickable {
                    core.shizuku.requestPermission()
                    core.logger.log(Tag.SHIZUKU, Status.OK, "Status: ${core.shizuku.state.value.label}")
                    if (state != ShizukuState.CONNECTED && state != ShizukuState.NEEDS_PERMISSION) {
                        onOpenGuide()
                    }
                }
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("shizuku_status_pill"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .alpha(if (state == ShizukuState.CONNECTED) pulse else 1f)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                when (state) {
                    ShizukuState.CONNECTED -> "Shizuku"
                    ShizukuState.NEEDS_PERMISSION -> "Grant"
                    ShizukuState.OFFLINE -> "Offline"
                    ShizukuState.NOT_INSTALLED -> "Setup"
                },
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SpecStrip(onTapDetails: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val stats by produceState(Stats()) {
        while (true) {
            value = withContext(Dispatchers.IO) { readStats(context) }
            delay(2000)
        }
    }
    GlassCard(
        modifier = Modifier.staggeredReveal(0).clickable(onClick = onTapDetails).testTag("spec_strip_card"),
        tint = NeonCyan,
        blurEnabled = false
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Metric("RAM FREE", String.format(Locale.US, "%.1f GB", stats.freeGb), "${stats.freePercent}% of ${String.format(Locale.US, "%.0f", stats.totalGb)} GB", Neon)
            Metric("CPU", if (stats.cpuGhz > 0) String.format(Locale.US, "%.2f GHz", stats.cpuGhz) else "-", "${stats.cores} cores", NeonCyan)
            Metric("BATTERY", "${stats.tempC}°C", stats.thermal, if (stats.tempC >= 41f) Danger else NeonOrange)
        }
        Spacer(Modifier.height(6.dp))
        Text(s.tapForDeviceDetails, color = Dim, fontSize = 10.sp)
    }
}

@Composable
private fun Metric(title: String, value: String, note: String, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Dim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = accent, fontFamily = SpaceGroteskFamily, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(note, color = Dim, fontSize = 10.sp)
    }
}

@Composable
private fun BoostPage(
    core: CoreEngine,
    c: Config,
    busy: String?,
    onOpenDeviceModal: () -> Unit,
    onEditProfile: (String) -> Unit,
    report: () -> Unit,
    pick: (Picker) -> Unit
) {
    val idle = busy == null
    val s = LocalStrings.current
    val booster = core.performanceEngine
    val context = LocalContext.current
    val safeMode by core.safeBackupShare.safeMode.collectAsStateWithLifecycle()
    val supportedRates = remember { booster.supportedRefreshRates() }

    var showPerformanceWarning by rememberSaveable { mutableStateOf(false) }
    var pendingDeepStopAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var applyingPreset by remember { mutableStateOf<PerformanceMode?>(null) }
    var presetReport by rememberSaveable { mutableStateOf("") }

    fun applyOneTapPreset(mode: PerformanceMode) {
        if (safeMode.safeModeActive) {
            presetReport = "Blocked: Safe Mode is active. Disable Safe Mode first."
            return
        }
        applyingPreset = mode
        work.launch {
            val shizukuOk = core.shizuku.state.value == ShizukuState.CONNECTED
            val applied = mutableListOf<String>()
            val skipped = mutableListOf<String>()
            booster.setPerformanceMode(mode)
            applied += "${mode.name} preset saved"
            if (shizukuOk) {
                booster.setPerf(true)
                applied += "Performance engine ON"
                if (mode != PerformanceMode.BALANCED) {
                    booster.setTouch(true, if (mode == PerformanceMode.PERFORMANCE) Tier.ULTRA else Tier.HIGH)
                    applied += "Touch preset applied"
                }
            } else {
                skipped += "System shell tweaks (Shizuku offline)"
            }
            if (core.permissions.hasDndPolicyAccess()) {
                if (mode == PerformanceMode.PERFORMANCE) {
                    core.gamingFocus.enableDnd(null, "One-Tap ${mode.name}", strictAlarmsOnly = false)
                    applied += "Gaming Focus DND ON"
                }
            } else if (mode == PerformanceMode.PERFORMANCE) {
                skipped += "Gaming Focus DND (grant DND access)"
            }
            core.automation.emitAlert(
                dxcflix.optimizer.com.phase4.FloatingAlertType.PROFILE_BOOST_ACTIVE,
                "One-Tap ${mode.name} Gaming Preset applied"
            )
            presetReport = "Applied: ${applied.joinToString()}." +
                if (skipped.isNotEmpty()) " Skipped: ${skipped.joinToString()}." else ""
            applyingPreset = null
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SpecStrip(onTapDetails = onOpenDeviceModal)

        // Phase 4 Section C: One-Tap Gaming Presets (uses existing 3 PerformanceMode profiles — zero duplicates)
        GlassCard(modifier = Modifier.staggeredReveal(1), tint = Neon, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("ONE-TAP GAMING PRESETS", color = Neon, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                AccentBadge(c.performanceMode.name, Neon)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = "Balanced",
                    modifier = Modifier.weight(1f).testTag("preset_balanced_btn"),
                    tint = if (c.performanceMode == PerformanceMode.BALANCED) NeonCyan else Color.White,
                    enabled = idle && applyingPreset == null,
                    loading = applyingPreset == PerformanceMode.BALANCED
                ) { applyOneTapPreset(PerformanceMode.BALANCED) }
                GlassButton(
                    text = "High",
                    modifier = Modifier.weight(1f).testTag("preset_high_btn"),
                    tint = if (c.performanceMode == PerformanceMode.HIGH) Neon else Color.White,
                    enabled = idle && applyingPreset == null,
                    loading = applyingPreset == PerformanceMode.HIGH
                ) { applyOneTapPreset(PerformanceMode.HIGH) }
                GlassButton(
                    text = "Perform",
                    modifier = Modifier.weight(1f).testTag("preset_performance_btn"),
                    tint = if (c.performanceMode == PerformanceMode.PERFORMANCE) NeonOrange else Color.White,
                    enabled = idle && applyingPreset == null,
                    loading = applyingPreset == PerformanceMode.PERFORMANCE
                ) { applyOneTapPreset(PerformanceMode.PERFORMANCE) }
            }
            if (presetReport.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(presetReport, color = NeonCyan, fontSize = 11.sp)
            }
        }

        GlassButton(
            text = s.boostAll,
            modifier = Modifier.fillMaxWidth().testTag("boost_all_button"),
            tint = Neon,
            enabled = idle,
            icon = Icons.Default.Bolt,
            loading = busy?.contains("Boost", ignoreCase = true) == true
        ) {
            if (c.deepClean) {
                pendingDeepStopAction = { work.launch { booster.boostAll() } }
            } else {
                work.launch { booster.boostAll() }
            }
        }

        // Performance Profile + Refresh Rate + Per-Game Profiles
        GlassCard(tint = if (c.perf) Neon else NeonCyan) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(s.perfProfileTitle, color = Neon, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                AccentBadge(if (c.perf) c.performanceMode.name else "STANDBY", if (c.perf) Neon else NeonCyan)
            }
            Spacer(Modifier.height(4.dp))
            Text(s.perfProfileDesc, color = Dim, fontSize = 12.sp)
            Text(booster.performanceStatusSummary(), color = NeonCyan, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))

            Segments(
                listOf(
                    PerformanceMode.BALANCED to "Balanced",
                    PerformanceMode.HIGH to "High",
                    PerformanceMode.PERFORMANCE to "Performance"
                ),
                c.performanceMode,
                idle,
                Neon
            ) { mode ->
                if (mode == PerformanceMode.PERFORMANCE) showPerformanceWarning = true
                else work.launch { booster.setPerformanceMode(mode) }
            }

            if (supportedRates.size > 1) {
                Spacer(Modifier.height(10.dp))
                Text(s.refreshTarget, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val rateOptions = listOf(0f to "Auto Max") + supportedRates.takeLast(3).map { it to "${it.roundToInt()}Hz" }
                Segments(rateOptions, c.targetRefreshHz, idle, NeonCyan) { hz ->
                    booster.store.update { it.copy(targetRefreshHz = hz) }
                    if (c.perf) work.launch { booster.setPerf(true) }
                }
            }

            Spacer(Modifier.height(10.dp))
            ToggleHeader(s.perfEngineTitle, s.perfEngineSub, c.perf, idle, Neon) { on ->
                work.launch { booster.setPerf(on) }
            }
            StatusPill(booster, "perf")

            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(s.gameProfilesTitle, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                GlassButton(s.addGameProfile, tint = NeonPurple, icon = Icons.Default.Tune) {
                    pick(Picker.PROFILE_GAME)
                }
            }
            if (c.gameProfiles.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                c.gameProfiles.values.forEach { gp ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.5f))
                            .clickable { onEditProfile(gp.pkg) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(gp.pkg, 28.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(booster.packages.label(gp.pkg), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${gp.mode.name} · ${gp.renderScale}% · ${if (gp.fpsCap > 0) "${gp.fpsCap} FPS" else "Uncapped"}",
                                color = Dim,
                                fontSize = 10.sp
                            )
                        }
                        AccentBadge(if (gp.enabled) "ON" else "OFF", if (gp.enabled) Neon else Dim)
                    }
                }
            }
        }

        // Touch Speed
        GlassCard(tint = if (c.touch) NeonCyan else Color.White) {
            ToggleHeader(s.touchTitle, s.touchSub, c.touch, idle, NeonCyan) { on ->
                work.launch { booster.setTouch(on) }
            }
            StatusPill(booster, "touch")
            AnimatedVisibility(c.touch) {
                Segments(
                    Tier.entries.map { it to it.name.lowercase().replaceFirstChar(Char::uppercase) },
                    c.tier,
                    idle,
                    NeonCyan
                ) { tier ->
                    work.launch { booster.setTouch(true, tier) }
                }
            }
        }

        // RAM Optimizer (Deep Force Stop preserved with explicit warning & confirmation)
        GlassCard(tint = if (c.ram) NeonOrange else Color.White) {
            ToggleHeader(s.ramTitle, s.ramSub, c.ram, idle, NeonOrange) { on ->
                if (on && c.deepClean) {
                    pendingDeepStopAction = { work.launch { booster.setRam(true) } }
                } else {
                    work.launch { booster.setRam(on) }
                }
            }
            StatusPill(booster, "ram")
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("${s.whitelist} (${(c.whitelist + c.added).size})", Modifier.weight(1f), NeonCyan, icon = Icons.Default.Security) {
                    pick(Picker.WHITELIST)
                }
                GlassButton(
                    text = s.cleanNow,
                    modifier = Modifier.weight(1f),
                    tint = NeonOrange,
                    enabled = idle,
                    icon = Icons.Default.CleaningServices,
                    loading = busy?.contains("Clean", ignoreCase = true) == true
                ) {
                    if (c.deepClean) {
                        pendingDeepStopAction = { work.launch { booster.cleanNow() } }
                    } else {
                        work.launch { booster.cleanNow() }
                    }
                }
            }
            Segments(listOf(true to s.deepForceStop, false to s.gentleKill), c.deepClean, idle, NeonOrange) { deep ->
                booster.store.update { it.copy(deepClean = deep) }
            }
            Segments(listOf(false to s.myAppsOnly, true to s.plusPreinstalled), c.includeSystem, idle, NeonYellow) { all ->
                booster.store.update { it.copy(includeSystem = all) }
            }
            StatusPill(booster, "clean")
        }

        // Network Ping Stabilizer
        GlassCard(tint = if (c.net) ElectricBlue else Color.White) {
            ToggleHeader(s.netTitle, s.netSub, c.net, idle, ElectricBlue) { on ->
                work.launch { booster.setNet(on) }
            }
            StatusPill(booster, "net")
        }

        // Gaming Focus Tweaks
        GlassCard(tint = if (c.pro) NeonPurple else Color.White) {
            ToggleHeader(s.focusTitle, s.focusSub, c.pro, idle, NeonPurple) { on ->
                work.launch { booster.setPro(on) }
            }
            StatusPill(booster, "pro")
        }

        // Quick Launch Dock
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.SportsEsports, contentDescription = null, tint = Neon, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(s.quickLaunch, color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Dock("com.dts.freefireth", "Free Fire", Modifier.weight(1f)) { booster.startLaunch("com.dts.freefireth") }
            Dock("com.dts.freefiremax", "FF MAX", Modifier.weight(1f)) { booster.startLaunch("com.dts.freefiremax") }
            Dock(c.customApp, if (c.customApp.isBlank()) "Add App" else booster.packages.label(c.customApp), Modifier.weight(1f)) {
                if (c.customApp.isBlank()) pick(Picker.LAUNCH) else booster.startLaunch(c.customApp)
            }
        }
        if (c.customApp.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton("Change App", Modifier.weight(1f)) { pick(Picker.LAUNCH) }
                GlassButton("Remove App", Modifier.weight(1f), Danger, idle) {
                    val pkg = c.customApp
                    work.launch { booster.removeCustomApp(pkg) }
                }
            }
        }

        StatusPill(booster, "launch")
        GlassButton(
            text = s.resetDefault,
            modifier = Modifier.fillMaxWidth().testTag("reset_default_button"),
            tint = Danger,
            enabled = idle,
            icon = Icons.Default.Refresh,
            loading = busy?.contains("Reset", ignoreCase = true) == true
        ) { work.launch { booster.resetAll() } }
        StatusPill(booster, "reset")

        // DXCFLIX STUDIO Brand & Links Card (preserves original logo artwork)
        GlassCard(tint = NeonPink, blurEnabled = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.dxc_channel_logo),
                    contentDescription = "DXCFLIX STUDIO Channel Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("DXCFLIX STUDIO", color = Color.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("All features free & unlocked · v1.5.0 Final", color = Dim, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("YouTube", Modifier.weight(1f), NeonPink, icon = Icons.Default.PlayArrow) {
                    context.openIntent(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/@dxcflixstudio")))
                }
                GlassButton("Website", Modifier.weight(1f), NeonCyan, icon = Icons.Default.Language) {
                    context.openIntent(Intent(Intent.ACTION_VIEW, Uri.parse("https://dxcflixstudio.blogspot.com")))
                }
                GlassButton(s.reportLog, Modifier.weight(1f), Amber, icon = Icons.Default.Report) {
                    report()
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (showPerformanceWarning) {
        AlertDialog(
            onDismissRequest = { showPerformanceWarning = false },
            containerColor = Color(0xF50B0E13),
            title = { Text("Performance Mode Warning", color = Amber, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Maximum supported optimization may increase device temperature and battery usage. Use an external phone cooler during extended gaming sessions and switch back to Balanced or High if the phone becomes warm. Android thermal protection remains active.",
                    color = Color.White,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPerformanceWarning = false
                    work.launch { booster.setPerformanceMode(PerformanceMode.PERFORMANCE) }
                }) { Text("Continue", color = Neon) }
            },
            dismissButton = { TextButton(onClick = { showPerformanceWarning = false }) { Text("Cancel", color = Dim) } }
        )
    }

    pendingDeepStopAction?.let { action ->
        DeepForceStopConfirmDialog(
            protectedCount = booster.protectedCount(),
            onConfirm = {
                pendingDeepStopAction = null
                action()
            },
            onDismiss = { pendingDeepStopAction = null }
        )
    }
}

@Composable
internal fun AppIcon(pkg: String, size: Dp) {
    val context = LocalContext.current
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val d: Drawable = context.packageManager.getApplicationIcon(pkg)
                d.toBitmap(128, 128).asImageBitmap()
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) Image(image, contentDescription = null, modifier = Modifier.size(size))
    else Box(Modifier.size(size), contentAlignment = Alignment.Center) { Text("＋", color = Neon, fontSize = 24.sp) }
}

@Composable
private fun Dock(pkg: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .liquidGlass(20.dp, Neon, blurEnabled = false)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIcon(pkg, 42.dp)
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun AppPicker(
    booster: Booster,
    title: String,
    selected: Set<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val apps by produceState(emptyList<AppInfo>()) {
        value = withContext(Dispatchers.IO) { booster.packages.launchable() }
    }
    val shown = apps.filter { it.label.contains(query, true) || it.pkg.contains(query, true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF50B0E13),
        title = { Text(title, color = Neon, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    items(shown, key = { it.pkg }) { app ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onPick(app.pkg) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(app.pkg, 36.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(app.label, color = Color.White, fontSize = 14.sp, maxLines = 1)
                                Text(app.pkg, color = Dim, fontSize = 10.sp, maxLines = 1)
                            }
                            if (app.pkg in selected) Text("✓", color = Neon, fontSize = 20.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = Neon) } }
    )
}
