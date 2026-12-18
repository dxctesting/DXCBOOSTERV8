package dxcflix.optimizer.com.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.CoreEngine
import dxcflix.optimizer.com.core.GameProfile
import dxcflix.optimizer.com.core.Launch
import dxcflix.optimizer.com.core.NoticeKind
import dxcflix.optimizer.com.core.PerformanceMode
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.shell.ShizukuState
import kotlinx.coroutines.delay

/** Small pill under a control that reports what just happened; fades out smoothly. */
@Composable
fun StatusPill(booster: Booster, key: String) {
    val notices by booster.notices.collectAsStateWithLifecycle()
    val notice = notices[key]
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)),
        exit = fadeOut(tween(220)) + shrinkVertically(tween(220))
    ) {
        if (notice != null) {
            LaunchedEffect(notice.id) {
                delay(4500)
                booster.dismiss(key, notice.id)
            }
            val color = when (notice.kind) {
                NoticeKind.OK -> Neon
                NoticeKind.WARN -> Amber
                NoticeKind.ERR -> Danger
            }
            Text(
                notice.text,
                color = color,
                fontFamily = PlusJakartaFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(color.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

/** Modal glass layer living in the same window with fluid spring entrance so backdrop blur keeps working. */
@Composable
fun GlassModal(
    tint: Color = Neon,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(onBack = onClose)
    val scale = remember { Animatable(0.90f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, tween(180))
    }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow))
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.80f * alpha.value))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 14.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier.scale(scale.value).alpha(alpha.value),
            tint = tint,
            content = content
        )
    }
}

@Composable
fun LaunchPopup(booster: Booster, launch: Launch) {
    val s = LocalStrings.current
    val entries by booster.log.entries.collectAsStateWithLifecycle()
    val shown = entries.filter { it.id > launch.logFrom }
    val list = rememberLazyListState()
    val progress by animateFloatAsState(launch.progress, label = "launch")
    LaunchedEffect(shown.lastOrNull()?.id) {
        if (shown.isNotEmpty()) list.scrollToItem(shown.lastIndex)
    }

    GlassModal(tint = Neon, onClose = { booster.cancelLaunch(userAction = true) }) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            AppIcon(launch.pkg, 76.dp)
            Text(
                launch.label,
                color = Color.White,
                fontFamily = SpaceGroteskFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(launch.step, color = Neon, fontSize = 13.sp)
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            color = Neon,
            trackColor = Color.White.copy(alpha = 0.14f)
        )
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(10.dp),
            state = list
        ) {
            items(shown, key = { it.id }) { e ->
                val color = when (e.status) {
                    Status.OK -> Neon
                    Status.WARN -> Amber
                    Status.ERR -> Danger
                }
                Text(
                    "${e.tag} ${e.status}  ${e.message.lineSequence().first()}",
                    color = color,
                    fontSize = 10.sp,
                    fontFamily = JetBrainsMonoFamily,
                    maxLines = 2
                )
            }
        }
        GlassButton(
            text = s.close,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("launch_close_button"),
            tint = Danger,
            icon = Icons.Default.Close
        ) {
            booster.cancelLaunch(userAction = true)
        }
    }
}

@Composable
fun ReportPopup(booster: Booster, onClose: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var message by remember { mutableStateOf("Only failed commands are included in diagnostic reports.") }
    fun status() = booster.shizuku.state.value.label

    GlassModal(tint = NeonPink, onClose = onClose) {
        Text(s.reportLog, color = NeonPink, fontFamily = SpaceGroteskFamily, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text(message, color = Dim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Email to DXCFLIX STUDIO", Modifier.fillMaxWidth(), Neon, icon = Icons.Default.Email) {
                if (!booster.log.email(context, status())) message = "No mail app available. Use Copy or Save."
            }
            GlassButton("Share (WhatsApp / Files)", Modifier.fillMaxWidth(), NeonCyan, icon = Icons.Default.Share) {
                if (!booster.log.share(context, status())) message = "Share sheet could not open."
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(s.copy, Modifier.weight(1f), icon = Icons.Default.ContentCopy) {
                    message = if (booster.log.copy(status())) "Copied to clipboard" else "Copy failed"
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    GlassButton("Save Downloads", Modifier.weight(1f), icon = Icons.Default.Download) {
                        message = if (booster.log.saveToDownloads(status())) "Saved in Downloads" else "Save failed"
                    }
                }
            }
            GlassButton(s.close, Modifier.fillMaxWidth(), Danger, icon = Icons.Default.Close, onClick = onClose)
        }
    }
}

/** Interactive beginner Shizuku Setup Guide clearly distinguishing Shell UID 2000 from Root UID 0. */
@Composable
fun ShizukuGuideModal(core: CoreEngine, onClose: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val diag by core.shizuku.diagnostics.collectAsStateWithLifecycle()

    val statusColor = when (diag.state) {
        ShizukuState.CONNECTED -> Neon
        ShizukuState.NEEDS_PERMISSION -> Amber
        else -> Danger
    }

    GlassModal(tint = NeonCyan, onClose = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    s.shizukuGuideTitle,
                    color = NeonCyan,
                    fontFamily = SpaceGroteskFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                AccentBadge(diag.state.label, statusColor)
            }
            Text(s.shizukuGuideIntro, color = Color.White, fontSize = 13.sp)

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("LIVE SHIZUKU STATUS", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("Privilege: ${diag.privilegeSummary}", color = Color.White, fontSize = 12.sp)
                Text("Installed: ${if (diag.installed) "Yes" else "No"} · Binder: ${if (diag.binderAlive) "Alive" else "Offline"}", color = Dim, fontSize = 12.sp)
                Text(diag.guidance, color = statusColor, fontSize = 12.sp)
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(s.shizukuStep1, color = Color.White, fontSize = 12.sp)
                Text(s.shizukuStep2, color = Color.White, fontSize = 12.sp)
                Text(s.shizukuStep3, color = Color.White, fontSize = 12.sp)
                Text(s.shizukuStep4, color = Color.White, fontSize = 12.sp)
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Amber.copy(alpha = 0.12f))
                    .padding(12.dp)
            ) {
                Text("SHELL UID 2000 vs ROOT UID 0", color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(s.shizukuRootNote, color = Color.White, fontSize = 12.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = if (diag.state == ShizukuState.NEEDS_PERMISSION) "Grant Permission" else "Refresh Status",
                    modifier = Modifier.weight(1f).testTag("shizuku_guide_grant"),
                    tint = Neon,
                    icon = Icons.Default.Security
                ) {
                    core.shizuku.requestPermission()
                    core.permissions.refresh()
                }
                GlassButton(
                    text = if (diag.installed) "Open Shizuku" else "Get Shizuku",
                    modifier = Modifier.weight(1f).testTag("shizuku_guide_open"),
                    tint = NeonCyan,
                    icon = Icons.AutoMirrored.Filled.OpenInNew
                ) {
                    core.permissions.openShizukuOrDownload(context)
                }
            }
            GlassButton(s.close, Modifier.fillMaxWidth(), Danger, icon = Icons.Default.Close, onClick = onClose)
        }
    }
}

@Composable
fun DeepForceStopConfirmDialog(
    protectedCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF50B0E13),
        icon = { androidx.compose.material3.Icon(Icons.Default.Warning, contentDescription = null, tint = Amber) },
        title = { Text(s.deepStopWarnTitle, color = Amber, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.deepStopWarnBody, color = Color.White, fontSize = 13.sp)
                Text(
                    "Protected & excluded packages: $protectedCount (DXCBOOSTER, Shizuku, target games, launcher, keyboard, VPN, Google/Android core & your whitelist).",
                    color = NeonCyan,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("confirm_deep_stop_button")) {
                Text(s.proceed, color = Neon)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel, color = Dim) }
        }
    )
}

@Composable
fun GameProfileEditorDialog(
    pkg: String,
    label: String,
    existing: GameProfile?,
    onSave: (GameProfile) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableStateOf(existing?.mode ?: PerformanceMode.HIGH) }
    var scale by remember { mutableStateOf(existing?.renderScale ?: 100) }
    var fps by remember { mutableStateOf(existing?.fpsCap ?: 0) }
    var enabled by remember { mutableStateOf(existing?.enabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF50B0E13),
        title = {
            Column {
                Text(label, color = Neon, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.Bold)
                Text(pkg, color = Dim, fontSize = 11.sp, fontFamily = JetBrainsMonoFamily)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ToggleHeader("Profile Enabled", "Override global settings for this game", enabled, true, Neon) { enabled = it }
                Text("Performance Mode", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Segments(
                    listOf(
                        PerformanceMode.BALANCED to "Balanced",
                        PerformanceMode.HIGH to "High",
                        PerformanceMode.PERFORMANCE to "Perf"
                    ),
                    mode,
                    true,
                    NeonCyan
                ) { mode = it }
                Text("Render Scale (Android 13+)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Segments(listOf(100 to "100%", 90 to "90%", 80 to "80%", 70 to "70%"), scale, true, NeonPurple) { scale = it }
                Text("FPS Cap", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Segments(listOf(0 to "Off", 60 to "60", 90 to "90", 120 to "120"), fps, true, NeonOrange) { fps = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(GameProfile(pkg, mode, scale, fps, enabled)) }) {
                Text("Save", color = Neon)
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Remove", color = Danger) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = Dim) }
            }
        }
    )
}
