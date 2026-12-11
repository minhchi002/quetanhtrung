package vn.edu.quetanhtrung.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vn.edu.quetanhtrung.data.db.ScanHistoryEntity
import vn.edu.quetanhtrung.formatFileSize
import vn.edu.quetanhtrung.R
import vn.edu.quetanhtrung.ui.components.AppCard
import vn.edu.quetanhtrung.ui.components.Chevron
import vn.edu.quetanhtrung.ui.components.IconTile
import vn.edu.quetanhtrung.ui.components.NavigationRow
import vn.edu.quetanhtrung.ui.components.Pill
import vn.edu.quetanhtrung.ui.components.ScreenScaffold
import vn.edu.quetanhtrung.ui.components.SectionTitle
import vn.edu.quetanhtrung.ui.theme.AppTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScanHistoryScreen(
    history: List<ScanHistoryEntity>,
    onBack: () -> Unit,
    onOpenLatest: () -> Unit
) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy - HH:mm", Locale.getDefault()) }
    val latest = history.firstOrNull()
    val previous = history.drop(1)

    ScreenScaffold(title = stringResource(R.string.scan_history), onBack = onBack) {
        SectionTitle(stringResource(R.string.last_scan))
        AppCard(contentPadding = PaddingValues(0.dp)) {
            if (latest == null) {
                Row(
                    modifier = Modifier.padding(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.no_scan_history_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            } else {
                NavigationRow(
                    title = dateFormat.format(Date(latest.timestamp)),
                    subtitle = stringResource(R.string.duplicates_found_count, latest.totalDuplicates),
                    onClick = onOpenLatest,
                    leading = { IconTile(Icons.Default.History) },
                    titleStyle = MaterialTheme.typography.titleSmall,
                    contentPadding = PaddingValues(start = 20.dp, top = 18.dp, end = 12.dp, bottom = 18.dp),
                    trailing = {
                        Pill(context.formatFileSize(latest.spaceToFreeBytes))
                        Spacer(Modifier.width(4.dp))
                        Chevron()
                    }
                )
            }
        }

        if (previous.isNotEmpty()) {
            SectionTitle(stringResource(R.string.previous_scans))
            AppCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                previous.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = colors.outline)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = dateFormat.format(Date(item.timestamp)),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.duplicates_found_count, item.totalDuplicates),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                        Text(
                            text = context.formatFileSize(item.spaceToFreeBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.latest_scan_only_note),
            modifier = Modifier.padding(horizontal = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted
        )
    }
}
