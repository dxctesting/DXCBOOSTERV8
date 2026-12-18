package dxcflix.optimizer.com.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dxcflix.optimizer.com.core.Booster
import dxcflix.optimizer.com.core.Launch
import dxcflix.optimizer.com.core.NoticeKind
import dxcflix.optimizer.com.core.Status
import kotlinx.coroutines.delay

/** Small pill under a control that reports what just happened; fades out by itself. */
@Composable
fun StatusPill(booster: Booster, key: String) {
    val notices by booster.notices.collectAsStateWithLifecycle()
    val notice = notices[key]
    Box(Modifier.animateContentSize()) {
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
                color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(color.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

/** Modal glass layer. It lives in the same window, so the backdrop blur keeps working. */
@Composable
private fun Modal(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            // Swallows every touch so nothing behind can be pressed or scrolled.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(tint = Neon, content = content)
    }
}

@Composable
fun LaunchPopup(booster: Booster, launch: Launch) {
    val entries by booster.log.entries.collectAsStateWithLifecycle()
    val shown = entries.filter { it.id > launch.logFrom }
    val list = rememberLazyListState()
    val progress by animateFloatAsState(launch.progress, label = "launch")
    LaunchedEffect(shown.lastOrNull()?.id) {
        if (shown.isNotEmpty()) list.scrollToItem(shown.lastIndex)
    }

    Modal(onClose = { booster.cancelLaunch(userAction = true) }) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            AppIcon(launch.pkg, 76.dp)
            Text(
                launch.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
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
                    color = color, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 2
                )
            }
        }
        GlassButton("✕ Close", Modifier.fillMaxWidth().padding(top = 12.dp), Danger) {
            booster.cancelLaunch(userAction = true)
        }
    }
}

@Composable
fun ReportPopup(booster: Booster, onClose: () -> Unit) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("Only failed commands are included.") }
    fun status() = booster.shizuku.state.value.label

    Modal(onClose) {
        Text("Report Log", color = Neon, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text(message, color = Dim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("✉ Email to DXCFLIX STUDIO", Modifier.fillMaxWidth(), Neon) {
                if (!booster.log.email(context, status())) message = "No app available. Use Copy or Save."
            }
            GlassButton("Share (WhatsApp etc.)", Modifier.fillMaxWidth()) {
                if (!booster.log.share(context, status())) message = "Share menu could not open."
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton("Copy log", Modifier.weight(1f)) {
                    message = if (booster.log.copy(status())) "✓ Copied" else "Copy failed"
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    GlassButton("Save to Downloads", Modifier.weight(1f)) {
                        message = if (booster.log.saveToDownloads(status())) "✓ Saved in Downloads" else "Save failed"
                    }
                }
            }
            GlassButton("✕ Close", Modifier.fillMaxWidth(), Danger, onClick = onClose)
        }
    }
}
