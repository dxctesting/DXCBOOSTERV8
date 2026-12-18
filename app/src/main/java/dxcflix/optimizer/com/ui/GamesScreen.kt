package dxcflix.optimizer.com.ui

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.core.AppInfo
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.gaming.GameSort
import dxcflix.optimizer.com.gaming.PreGameHealthReport
import dxcflix.optimizer.com.gaming.SmartGameEntry
import dxcflix.optimizer.com.service.FloatingOverlayService
import dxcflix.optimizer.com.service.GameGuardService
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class GamesSubView { LIBRARY, HUD_BUILDER, SENSITIVITY_STUDIO, FLOATING_FOCUS_HUB, SESSION_HISTORY }

@Composable
fun GamesPage(core: CoreEngine) {
    var subView by rememberSaveable { mutableStateOf(GamesSubView.LIBRARY) }
    var editingPkg by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddGame by rememberSaveable { mutableStateOf(false) }
    var healthCheckPkg by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun launchGameNow(game: SmartGameEntry) {
        val intent = context.packageManager.getLaunchIntentForPackage(game.pkg)
        if (intent == null) {
            Toast.makeText(context, "${game.name} is not installed on this device.", Toast.LENGTH_SHORT).show()
            return
        }
        // Start session tracking, apply Gaming Focus if enabled & permitted, start Floating Overlay ONLY if enabled for this game
        val session = core.sessionDetector.startTrackedSession(game.pkg)
        if (session.floatingActive) {
            FloatingOverlayService.startForGame(context, game.pkg)
        }
        if (game.floating.enabled || game.focus.dndEnabled || core.store.config.value.autoSession) {
            GameGuardService.start(context)
        }
        if (core.shizuku.state.value == ShizukuState.CONNECTED) {
            work.launch {
                core.performanceEngine.setPerformanceMode(game.performanceMode)
                core.performanceEngine.startSession(game.pkg)
            }
        }
        context.openIntent(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = subView,
            transitionSpec = {
                val entering = targetState != GamesSubView.LIBRARY
                val dir = if (entering) 1 else -1
                (slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 430f),
                    initialOffsetX = { full -> dir * (full / 5) }
                ) + fadeIn(tween(200, easing = FastOutSlowInEasing)) + scaleIn(
                    initialScale = 0.975f,
                    animationSpec = tween(210, easing = FastOutSlowInEasing)
                )).togetherWith(
                    slideOutHorizontally(
                        animationSpec = tween(160, easing = FastOutSlowInEasing),
                        targetOffsetX = { full -> -dir * (full / 6) }
                    ) + fadeOut(tween(130))
                )
            },
            label = "gamesSubView"
        ) { view ->
            when (view) {
                GamesSubView.LIBRARY -> GamingLibraryContent(
                    core = core,
                    onOpenHud = { subView = GamesSubView.HUD_BUILDER },
                    onOpenSensitivity = { subView = GamesSubView.SENSITIVITY_STUDIO },
                    onOpenFloatingHub = { subView = GamesSubView.FLOATING_FOCUS_HUB },
                    onOpenSessionHistory = { subView = GamesSubView.SESSION_HISTORY },
                    onAddGame = { showAddGame = true },
                    onEditGame = { editingPkg = it.pkg },
                    onLaunchGame = { game ->
                        if (core.gameLibrary.preGameCheckEnabled.value) {
                            healthCheckPkg = game.pkg
                        } else {
                            launchGameNow(game)
                        }
                    }
                )
                GamesSubView.HUD_BUILDER -> HudBuilderScreen(
                    core = core,
                    onBack = { subView = GamesSubView.LIBRARY }
                )
                GamesSubView.SENSITIVITY_STUDIO -> SensitivityStudioScreen(
                    core = core,
                    onBack = { subView = GamesSubView.LIBRARY }
                )
                GamesSubView.FLOATING_FOCUS_HUB -> FloatingAndFocusHubScreen(
                    core = core,
                    onOpenGameProfile = { pkg ->
                        subView = GamesSubView.LIBRARY
                        editingPkg = pkg
                    },
                    onBack = { subView = GamesSubView.LIBRARY }
                )
                GamesSubView.SESSION_HISTORY -> SessionHistory2Screen(
                    core = core,
                    onBack = { subView = GamesSubView.LIBRARY }
                )
            }
        }

        editingPkg?.let { pkg ->
            core.gameLibrary.find(pkg)?.let { game ->
                GameProfileSheet(
                    core = core,
                    game = game,
                    onDismiss = { editingPkg = null },
                    onLaunch = {
                        editingPkg = null
                        launchGameNow(it)
                    }
                )
            } ?: run { editingPkg = null }
        }

        if (showAddGame) {
            AddGamePickerModal(
                core = core,
                onDismiss = { showAddGame = false }
            )
        }

        healthCheckPkg?.let { pkg ->
            val target = core.gameLibrary.find(pkg)
            if (target != null) {
                PreGameHealthModal(
                    core = core,
                    game = target,
                    onQuickClean = {
                        scope.launch { core.performanceEngine.cleanNow() }
                    },
                    onLaunch = {
                        healthCheckPkg = null
                        launchGameNow(target)
                    },
                    onDismiss = { healthCheckPkg = null }
                )
            } else {
                healthCheckPkg = null
            }
        }
    }
}

@Composable
private fun GamingLibraryContent(
    core: CoreEngine,
    onOpenHud: () -> Unit,
    onOpenSensitivity: () -> Unit,
    onOpenFloatingHub: () -> Unit,
    onOpenSessionHistory: () -> Unit,
    onAddGame: () -> Unit,
    onEditGame: (SmartGameEntry) -> Unit,
    onLaunchGame: (SmartGameEntry) -> Unit
) {
    val games by core.gameLibrary.games.collectAsStateWithLifecycle()
    val preCheck by core.gameLibrary.preGameCheckEnabled.collectAsStateWithLifecycle()
    val activeSession by core.sessionDetector.activeSession.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(GameSort.PRIORITY) }

    val displayed = remember(games, query, sort) { core.gameLibrary.filterAndSort(query, sort) }
    val recent = remember(games) { games.filter { it.lastPlayedAtMs > 0L }.sortedByDescending { it.lastPlayedAtMs }.take(6) }
    val favorites = remember(games) { games.filter { it.isFavorite } }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header & Add Your Game
        GlassCard(modifier = Modifier.staggeredReveal(0), tint = NeonYellow, blurEnabled = false) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "GAMING LIBRARY 2.0",
                        color = NeonYellow,
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${games.size} game(s) · Free Fire & Free Fire MAX prioritized",
                        color = Dim,
                        fontSize = 11.sp
                    )
                }
                IconButton(
                    onClick = { core.gameLibrary.refreshLibrary() },
                    modifier = Modifier.testTag("refresh_games_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Rescan installed games", tint = NeonCyan)
                }
            }
            activeSession?.let { sess ->
                Spacer(Modifier.height(6.dp))
                AccentBadge("Active Session: ${sess.name}", Neon)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = "Add Your Game",
                    modifier = Modifier.weight(1f).testTag("add_your_game_button"),
                    tint = NeonYellow,
                    icon = Icons.Default.Add,
                    onClick = onAddGame
                )
                GlassButton(
                    text = if (preCheck) "Health Check: ON" else "Health Check: OFF",
                    modifier = Modifier.weight(1f).testTag("toggle_pre_check_button"),
                    tint = if (preCheck) NeonCyan else Dim,
                    onClick = { core.gameLibrary.setPreGameCheckEnabled(!preCheck) }
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Launching applies your Smart Profile & Focus settings. DXCBOOSTER never claims automatic FPS increases.",
                color = Dim,
                fontSize = 10.sp
            )
        }

        // Phase 2 Studios & Controls Deck (2x2)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioShortcutCard(
                title = "HUD Builder",
                subtitle = "${core.hudLayouts.layouts.collectAsStateWithLifecycle().value.size} layouts",
                icon = Icons.Default.DashboardCustomize,
                tint = NeonCyan,
                modifier = Modifier.weight(1f).testTag("open_hud_builder"),
                onClick = onOpenHud
            )
            StudioShortcutCard(
                title = "Floating & Focus",
                subtitle = "MINI / COMPACT / FULL",
                icon = Icons.Default.Layers,
                tint = NeonPurple,
                modifier = Modifier.weight(1f).testTag("open_floating_hub"),
                onClick = onOpenFloatingHub
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioShortcutCard(
                title = "Sensitivity Studio",
                subtitle = "5 scopes + JSON I/O",
                icon = Icons.Default.Tune,
                tint = NeonOrange,
                modifier = Modifier.weight(1f).testTag("open_sensitivity_studio"),
                onClick = onOpenSensitivity
            )
            StudioShortcutCard(
                title = "Gaming Focus",
                subtitle = if (core.gamingFocus.active.collectAsStateWithLifecycle().value) "DND Active" else "Optional DND",
                icon = Icons.Default.DoNotDisturbOn,
                tint = NeonPink,
                modifier = Modifier.weight(1f).testTag("open_focus_hub"),
                onClick = onOpenFloatingHub
            )
        }
        GlassButton(
            text = "Gaming Session History 2.0 (${core.gameLibrary.allSessionRecords().size})",
            modifier = Modifier.fillMaxWidth().testTag("open_session_history_btn"),
            tint = NeonCyan,
            icon = Icons.Default.History,
            onClick = onOpenSessionHistory
        )

        // Recently Played rail
        if (recent.isNotEmpty()) {
            GlassCard(tint = NeonCyan, blurEnabled = false) {
                Text("RECENTLY PLAYED", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    recent.forEach { g ->
                        QuickGamePill(game = g, onLaunch = { onLaunchGame(g) }, onSettings = { onEditGame(g) })
                    }
                }
            }
        }

        // Favorites rail
        if (favorites.isNotEmpty()) {
            GlassCard(tint = NeonOrange, blurEnabled = false) {
                Text("FAVORITES", color = NeonOrange, fontFamily = SpaceGroteskFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    favorites.forEach { g ->
                        QuickGamePill(game = g, onLaunch = { onLaunchGame(g) }, onSettings = { onEditGame(g) })
                    }
                }
            }
        }

        // Search & Sort Controls
        GlassCard(tint = NeonYellow, blurEnabled = false) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().testTag("games_search_input"),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeonYellow) },
                placeholder = { Text("Search games or package name…", color = Dim, fontSize = 12.sp) }
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GameSort.entries.forEach { s ->
                    val selected = s == sort
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) NeonYellow.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .border(1.dp, if (selected) NeonYellow else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                            .clickable { sort = s }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(s.label, color = if (selected) NeonYellow else Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Game Cards List
        if (displayed.isEmpty()) {
            GlassCard(modifier = Modifier.staggeredReveal(1), tint = NeonYellow, blurEnabled = false) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.SportsEsports, contentDescription = null, tint = NeonYellow, modifier = Modifier.size(30.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (query.isNotBlank()) "No games matched '$query'" else "Build Your Gaming Deck",
                            color = Color.White,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            "Add any installed Android game to unlock per-game Smart Profiles, Floating Drawer, Gaming Focus & Session History 2.0.",
                            color = Dim,
                            fontSize = 11.5.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("Add Your Game", Modifier.weight(1f), NeonYellow, icon = Icons.Default.Add, onClick = onAddGame)
                    if (query.isNotBlank()) {
                        GlassButton("Clear Search", Modifier.weight(0.8f), NeonCyan) { query = "" }
                    }
                }
            }
        } else {
            displayed.forEach { game ->
                GameLibraryCard(
                    game = game,
                    onToggleFav = { core.gameLibrary.toggleFavorite(game.pkg) },
                    onSettings = { onEditGame(game) },
                    onLaunch = { onLaunchGame(game) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StudioShortcutCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val animMult = LocalThemeStudio.current.animationIntensity.speedMultiplier
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animMult > 0f) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f),
        label = "studioCardPress"
    )
    Column(
        modifier
            .heightIn(min = 82.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .liquidGlass(18.dp, tint = tint, blurEnabled = false)
            .clickable(
                interactionSource = source,
                indication = ripple(color = tint.copy(alpha = 0.42f)),
                onClick = onClick
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(6.dp))
        Text(title, color = Color.White, fontFamily = SpaceGroteskFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = tint.copy(alpha = 0.88f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickGamePill(
    game: SmartGameEntry,
    onLaunch: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        Modifier
            .width(186.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .clickable(onClick = onSettings)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GameIconView(game.pkg, sizeDp = 36)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(game.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (game.lastSessionDurationMs > 0L) "Last ${formatDurationShort(game.lastSessionDurationMs)}" else game.performanceMode.name,
                color = Dim,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
        IconButton(onClick = onLaunch) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Launch ${game.name}", tint = Neon)
        }
    }
}

@Composable
private fun GameLibraryCard(
    game: SmartGameEntry,
    onToggleFav: () -> Unit,
    onSettings: () -> Unit,
    onLaunch: () -> Unit
) {
    val accent = if (game.isPriorityTitle) NeonYellow else NeonCyan
    GlassCard(tint = accent, blurEnabled = false) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GameIconView(game.pkg, sizeDp = 46)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        game.name,
                        color = Color.White,
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (game.isPriorityTitle) AccentBadge("PRIORITY", NeonYellow)
                }
                Text(game.pkg, color = Dim, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(
                onClick = onToggleFav,
                modifier = Modifier.testTag("fav_${game.pkg}")
            ) {
                Icon(
                    if (game.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Favorite ${game.name}",
                    tint = if (game.isFavorite) NeonYellow else Dim
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AccentBadge("Mode: ${game.performanceMode.name}", Neon)
            AccentBadge(
                if (game.floating.enabled) "Float: ${game.floating.mode.label}" else "Float: OFF",
                if (game.floating.enabled) NeonPurple else Dim
            )
            if (game.focus.dndEnabled) AccentBadge("Focus DND", NeonPink)
            AccentBadge("Touch: ${game.touchPreset.name}", NeonOrange)
            if (game.lastSessionDurationMs > 0L) {
                AccentBadge("Last: ${formatDurationShort(game.lastSessionDurationMs)}", NeonCyan)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(
                text = if (game.installed) "Launch" else "Not Installed",
                modifier = Modifier.weight(1f).testTag("launch_${game.pkg}"),
                tint = Neon,
                enabled = game.installed,
                icon = Icons.Default.PlayArrow,
                onClick = onLaunch
            )
            GlassButton(
                text = "Smart Profile",
                modifier = Modifier.weight(1f).testTag("profile_${game.pkg}"),
                tint = accent,
                icon = Icons.Default.Settings,
                onClick = onSettings
            )
        }
    }
}

@Composable
internal fun GameIconView(pkg: String, sizeDp: Int) {
    val context = LocalContext.current
    val drawable: Drawable? = remember(pkg) {
        runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
    }
    if (drawable != null) {
        val bmp = remember(drawable) { drawable.toBitmap(96, 96).asImageBitmap() }
        Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = Modifier.size(sizeDp.dp).clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, NeonYellow.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.SportsEsports, contentDescription = null, tint = NeonYellow, modifier = Modifier.size((sizeDp / 2).dp))
        }
    }
}

@Composable
private fun AddGamePickerModal(core: CoreEngine, onDismiss: () -> Unit) {
    var tab by remember { mutableStateOf(0) } // 0 = Installed Picker, 1 = Custom Entry
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var customName by remember { mutableStateOf("") }
    var customPkg by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val existingPkgs = core.gameLibrary.games.collectAsStateWithLifecycle().value.map { it.pkg }.toSet()

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { core.packages.launchable() }
    }

    GlassModal(tint = NeonYellow, onClose = onDismiss) {
        Text("Add Your Game", color = NeonYellow, fontFamily = SpaceGroteskFamily, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Segments(
            options = listOf(0 to "Installed Apps", 1 to "Custom Game"),
            selected = tab,
            enabled = true,
            accent = NeonYellow,
            onSelect = { tab = it; errorMsg = null }
        )
        Spacer(Modifier.height(10.dp))

        if (tab == 0) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().testTag("picker_search_input"),
                singleLine = true,
                placeholder = { Text("Filter installed apps…", color = Dim, fontSize = 12.sp) }
            )
            Spacer(Modifier.height(8.dp))
            val list = apps
            if (list == null) {
                Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = NeonYellow)
                }
            } else {
                val filtered = list.filter {
                    query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)
                }
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.pkg }) { app ->
                        val added = app.pkg in existingPkgs
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (added) Neon.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f))
                                .clickable {
                                    core.gameLibrary.addInstalledGame(app.pkg, app.label)
                                    onDismiss()
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GameIconView(app.pkg, sizeDp = 34)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.pkg, color = Dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(if (added) "Added" else "+ Add", color = if (added) Neon else NeonYellow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it; errorMsg = null },
                modifier = Modifier.fillMaxWidth().testTag("custom_game_name"),
                singleLine = true,
                label = { Text("Game Name", fontSize = 12.sp) },
                placeholder = { Text("e.g. Free Fire MAX", color = Dim, fontSize = 12.sp) }
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = customPkg,
                onValueChange = { customPkg = it; errorMsg = null },
                modifier = Modifier.fillMaxWidth().testTag("custom_game_pkg"),
                singleLine = true,
                label = { Text("Android Package ID", fontSize = 12.sp) },
                placeholder = { Text("e.g. com.dts.freefiremax", color = Dim, fontSize = 12.sp) }
            )
            errorMsg?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = Danger, fontSize = 11.sp)
            }
            Spacer(Modifier.height(10.dp))
            GlassButton(
                text = "Save Custom Game",
                modifier = Modifier.fillMaxWidth().testTag("save_custom_game_button"),
                tint = Neon,
                icon = Icons.Default.Add
            ) {
                core.gameLibrary.addCustomGame(customName, customPkg)
                    .onSuccess { onDismiss() }
                    .onFailure { errorMsg = it.message }
            }
        }

        Spacer(Modifier.height(10.dp))
        GlassButton("Close", Modifier.fillMaxWidth(), Danger, icon = Icons.Default.Close, onClick = onDismiss)
    }
}

@Composable
private fun PreGameHealthModal(
    core: CoreEngine,
    game: SmartGameEntry,
    onQuickClean: () -> Unit,
    onLaunch: () -> Unit,
    onDismiss: () -> Unit
) {
    var report by remember { mutableStateOf<PreGameHealthReport?>(null) }
    LaunchedEffect(game.pkg) {
        report = core.gameLibrary.runPreGameHealthCheck(game)
    }
    GlassModal(tint = NeonCyan, onClose = onDismiss) {
        Text("Pre-Game Health Check", color = NeonCyan, fontFamily = SpaceGroteskFamily, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(game.name, color = NeonYellow, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        val r = report
        if (r == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Checking real device RAM, thermal, battery & network…", color = Dim, fontSize = 12.sp)
            }
        } else {
            HealthLine("Free RAM", String.format(Locale.US, "%.1f GB (%d%%)", r.freeRamGb, r.freeRamPercent), Neon)
            HealthLine("Battery", "${if (r.batteryPercent >= 0) "${r.batteryPercent}%" else "N/A"} · ${r.batteryTempC}°C (${r.thermalStatus})", NeonOrange)
            HealthLine("Network", "${r.networkStatus} · Latency: ${r.measuredLatencyMs?.let { "${it} ms" } ?: "N/A"}", NeonCyan)
            HealthLine("Shizuku", if (r.shizukuReady) "Connected (UID 2000)" else "Offline (Profile tweaks skipped)", if (r.shizukuReady) Neon else Amber)
            if (r.warnings.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Amber.copy(alpha = 0.12f))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    r.warnings.forEach { w -> Text("• $w", color = Amber, fontSize = 11.sp) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Note: Launching applies your profile & focus settings; actual FPS depends on your device hardware and game engine.",
            color = Dim,
            fontSize = 10.sp
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Clean RAM", Modifier.weight(1f), NeonCyan, onClick = onQuickClean)
            GlassButton("Launch Game", Modifier.weight(1f).testTag("health_launch_now"), Neon, icon = Icons.Default.PlayArrow, onClick = onLaunch)
        }
        Spacer(Modifier.height(6.dp))
        GlassButton("Cancel", Modifier.fillMaxWidth(), Danger, onClick = onDismiss)
    }
}

@Composable
private fun HealthLine(label: String, value: String, accent: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Dim, fontSize = 12.sp)
        Text(value, color = accent, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

internal fun formatDurationShort(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return if (min >= 60L) "${min / 60}h ${min % 60}m" else if (min > 0L) "${min}m ${sec}s" else "${sec}s"
}
