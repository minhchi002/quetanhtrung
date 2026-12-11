package vn.edu.quetanhtrung.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.InsertPhoto
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.edu.quetanhtrung.formatFileSize
import vn.edu.quetanhtrung.R
import vn.edu.quetanhtrung.ui.components.AppBackground
import vn.edu.quetanhtrung.ui.components.AppButton
import vn.edu.quetanhtrung.ui.components.AppCard
import vn.edu.quetanhtrung.ui.components.AppDialog
import vn.edu.quetanhtrung.ui.components.AppTopBar
import vn.edu.quetanhtrung.ui.components.ButtonKind
import vn.edu.quetanhtrung.ui.components.FloatingBottomBar
import vn.edu.quetanhtrung.ui.components.IconTile
import vn.edu.quetanhtrung.ui.components.isLandscape
import vn.edu.quetanhtrung.ui.theme.AppTheme

private enum class ScanStage { PREPARING, PAUSED, CHECKING, GROUPING }

@Composable
fun ScanningScreen(
    current: Int,
    total: Int,
    fileName: String,
    fileSize: Long,
    isPaused: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    var showStopDialog by rememberSaveable { mutableStateOf(false) }
    // Opening the dialog pauses the scan; closing it resumes only if the dialog did the pausing.
    var pausedByDialog by rememberSaveable { mutableStateOf(false) }

    val openStopDialog = {
        if (!isPaused) {
            pausedByDialog = true
            onPause()
        }
        showStopDialog = true
    }
    val closeStopDialog = {
        showStopDialog = false
        if (pausedByDialog) {
            pausedByDialog = false
            onResume()
        }
    }

    BackHandler(onBack = openStopDialog)

    val stage = when {
        isPaused -> ScanStage.PAUSED
        total == 0 -> ScanStage.PREPARING
        current >= total -> ScanStage.GROUPING
        else -> ScanStage.CHECKING
    }
    val colors = AppTheme.colors
    val stageColor = if (isPaused) colors.warning else colors.accentStrong
    val compact = isLandscape()

    AppBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                AppTopBar(title = stringResource(R.string.scanning_title)) {
                    StatusChip(
                        text = if (isPaused) stringResource(R.string.state_paused) else stringResource(R.string.state_scanning),
                        color = if (isPaused) colors.warning else colors.accent,
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }
            },
            bottomBar = {
                FloatingBottomBar {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppButton(
                            text = if (isPaused) stringResource(R.string.resume_scan) else stringResource(R.string.pause_scan),
                            onClick = if (isPaused) onResume else onPause,
                            modifier = Modifier.weight(1f),
                            kind = if (isPaused) ButtonKind.Primary else ButtonKind.Secondary,
                            icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause
                        )
                        AppButton(
                            text = stringResource(R.string.action_stop),
                            onClick = openStopDialog,
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.Destructive,
                            icon = Icons.Default.Stop
                        )
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 16.dp),
                contentAlignment = Alignment.Center
            ) {
                AppCard(
                    modifier = Modifier.widthIn(max = 680.dp),
                    contentPadding = PaddingValues(if (compact) 16.dp else 24.dp)
                ) {
                    if (compact) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            ProgressDial(current, total, stageColor, size = 132.dp)
                            CurrentFile(stage, fileName, fileSize, stageColor, Modifier.weight(1f))
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ProgressDial(current, total, stageColor, size = 184.dp)
                            Spacer(Modifier.height(28.dp))
                            CurrentFile(stage, fileName, fileSize, stageColor, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        if (showStopDialog) {
            AppDialog(
                title = stringResource(R.string.stop_scan_title),
                message = stringResource(R.string.stop_scan_message),
                onDismissRequest = closeStopDialog
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppButton(
                        text = if (pausedByDialog) stringResource(R.string.resume_scan) else stringResource(R.string.action_cancel),
                        onClick = closeStopDialog,
                        modifier = Modifier.weight(1f),
                        kind = ButtonKind.Secondary
                    )
                    AppButton(
                        text = stringResource(R.string.action_stop),
                        onClick = {
                            showStopDialog = false
                            pausedByDialog = false
                            onCancel()
                        },
                        modifier = Modifier.weight(1f),
                        kind = ButtonKind.Destructive
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressDial(current: Int, total: Int, color: Color, size: Dp) {
    val colors = AppTheme.colors
    val large = size > 150.dp

    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (total == 0) {
            CircularProgressIndicator(
                modifier = Modifier.fillMaxSize(),
                color = color,
                strokeWidth = 10.dp,
                trackColor = colors.subtleFill,
                strokeCap = StrokeCap.Round
            )
        } else {
            val progress by animateFloatAsState(
                targetValue = (current.toFloat() / total).coerceIn(0f, 1f),
                animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
                label = "scanProgress"
            )
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxSize(),
                color = color,
                strokeWidth = 10.dp,
                trackColor = colors.subtleFill,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${current * 100 / total}%",
                    fontSize = if (large) 40.sp else 28.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = if (large) (-1).sp else 0.sp
                )
                Text(
                    text = if (large) {
                        stringResource(R.string.scan_progress, current, total)
                    } else {
                        stringResource(R.string.scan_progress_compact, current, total)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun CurrentFile(
    stage: ScanStage,
    fileName: String,
    fileSize: Long,
    color: Color,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val (label, detail) = when (stage) {
        ScanStage.PREPARING -> stringResource(R.string.state_preparing) to stringResource(R.string.state_preparing_detail)
        ScanStage.PAUSED -> stringResource(R.string.state_paused_upper) to fileName
        ScanStage.GROUPING -> stringResource(R.string.state_grouping) to stringResource(R.string.state_grouping_detail)
        ScanStage.CHECKING -> stringResource(R.string.state_checking) to fileName.ifEmpty { stringResource(R.string.state_checking_detail) }
    }

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconTile(Icons.Default.InsertPhoto, size = 52.dp, tint = color)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.4.sp,
                color = color,
                maxLines = 1
            )
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (fileSize > 0 && (stage == ScanStage.CHECKING || stage == ScanStage.PAUSED)) {
                Text(
                    text = stringResource(R.string.photo_size, context.formatFileSize(fileSize)),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(text = text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}
