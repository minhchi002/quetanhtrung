package vn.edu.quetanhtrung.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vn.edu.quetanhtrung.formatFileSize
import vn.edu.quetanhtrung.R
import vn.edu.quetanhtrung.ui.components.AppButton
import vn.edu.quetanhtrung.ui.components.AppCard
import vn.edu.quetanhtrung.ui.components.FloatingBottomBar
import vn.edu.quetanhtrung.ui.components.IconTile
import vn.edu.quetanhtrung.ui.components.NavigationRow
import vn.edu.quetanhtrung.ui.components.Pill
import vn.edu.quetanhtrung.ui.components.ScreenScaffold
import vn.edu.quetanhtrung.ui.components.SegmentedControl
import vn.edu.quetanhtrung.ui.components.StorageGauge
import vn.edu.quetanhtrung.ui.components.ThemeSwitch
import vn.edu.quetanhtrung.ui.components.isLandscape
import vn.edu.quetanhtrung.ui.components.isWideLayout
import vn.edu.quetanhtrung.ui.theme.AppTheme

private val PERIODIC_SCAN_INTERVALS = listOf(7, 30, 45)

@Composable
fun DashboardScreen(
    totalStorage: Long,
    usedStorage: Long,
    cleanupCount: Int,
    cleanupBytes: Long,
    periodicScanEnabled: Boolean,
    periodicScanDays: Int,
    onToggleTheme: () -> Unit,
    onStartScan: () -> Unit,
    onPeriodicScanChange: (enabled: Boolean, days: Int) -> Unit,
    onOpenCleanupSuggestions: () -> Unit,
    onOpenScanHistory: () -> Unit
) {
    val colors = AppTheme.colors

    ScreenScaffold(
        title = stringResource(R.string.dashboard_title),
        actions = {
            ThemeSwitch(
                isDark = colors.isDark,
                onToggle = onToggleTheme,
                modifier = Modifier.padding(end = 12.dp)
            )
        },
        bottomBar = {
            FloatingBottomBar {
                AppButton(
                    text = stringResource(R.string.start_scan),
                    onClick = onStartScan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isLandscape()) 48.dp else 54.dp),
                    shape = RoundedCornerShape(18.dp)
                )
                Text(
                    text = stringResource(R.string.developed_by),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textMuted
                )
            }
        },
        maxWidth = 1000.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (isWideLayout()) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    StorageCard(totalStorage, usedStorage)
                    CleanupCard(cleanupCount, cleanupBytes, onOpenCleanupSuggestions, onOpenScanHistory)
                }
                Column(Modifier.weight(1f)) {
                    PeriodicScanCard(periodicScanEnabled, periodicScanDays, onPeriodicScanChange)
                }
            }
        } else {
            StorageCard(totalStorage, usedStorage)
            CleanupCard(cleanupCount, cleanupBytes, onOpenCleanupSuggestions, onOpenScanHistory)
            PeriodicScanCard(periodicScanEnabled, periodicScanDays, onPeriodicScanChange)
        }
    }
}

@Composable
private fun StorageCard(totalBytes: Long, usedBytes: Long) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val percent = if (totalBytes > 0) (usedBytes * 100 / totalBytes).toInt() else 0

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StorageGauge(percentage = percent, modifier = Modifier.size(92.dp))
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.storage_used),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
                Text(
                    text = context.formatFileSize(usedBytes),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black
                )
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.outline)
                Row {
                    Text(
                        text = stringResource(
                            R.string.storage_free,
                            context.formatFileSize((totalBytes - usedBytes).coerceAtLeast(0))
                        ),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "/ " + context.formatFileSize(totalBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun CleanupCard(
    count: Int,
    bytes: Long,
    onOpenSuggestions: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val colors = AppTheme.colors
    val context = LocalContext.current

    AppCard(contentPadding = PaddingValues(0.dp)) {
        NavigationRow(
            title = stringResource(R.string.cleanup_suggestions),
            subtitle = if (count > 0) {
                stringResource(R.string.duplicates_to_clean, count)
            } else {
                stringResource(R.string.nothing_to_clean)
            },
            onClick = onOpenSuggestions,
            leading = { IconTile(Icons.Default.Collections) },
            contentPadding = PaddingValues(20.dp),
            badge = if (count > 0) {
                { Pill(context.formatFileSize(bytes)) }
            } else {
                null
            }
        )
        HorizontalDivider(color = colors.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpenHistory)
                .heightIn(min = 52.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.scan_history),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(text = stringResource(R.string.view_now), style = MaterialTheme.typography.labelLarge, color = colors.accent)
        }
    }
}

@Composable
private fun PeriodicScanCard(
    enabled: Boolean,
    days: Int,
    onChange: (enabled: Boolean, days: Int) -> Unit
) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val autoScanLabel = stringResource(R.string.auto_scan_periodic)

    AppCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTile(Icons.Default.CalendarMonth)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.auto_scan_periodic),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.auto_scan_charging),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = enabled,
                onCheckedChange = { onChange(it, days) },
                modifier = Modifier.semantics { contentDescription = autoScanLabel },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = colors.accentStrong,
                    checkedBorderColor = colors.accentStrong
                )
            )
        }
        Spacer(Modifier.height(16.dp))
        SegmentedControl(
            items = PERIODIC_SCAN_INTERVALS,
            selected = days,
            onSelect = { onChange(enabled, it) },
            label = { context.getString(R.string.days_count, it) },
            modifier = Modifier.height(44.dp),
            enabled = enabled
        )
    }
}
