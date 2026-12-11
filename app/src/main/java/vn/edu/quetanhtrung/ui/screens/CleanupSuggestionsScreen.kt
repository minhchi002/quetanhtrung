package vn.edu.quetanhtrung.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CropOriginal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import vn.edu.quetanhtrung.formatFileSize
import vn.edu.quetanhtrung.R
import vn.edu.quetanhtrung.ui.components.AppCard
import vn.edu.quetanhtrung.ui.components.IconTile
import vn.edu.quetanhtrung.ui.components.NavigationRow
import vn.edu.quetanhtrung.ui.components.ScreenScaffold
import vn.edu.quetanhtrung.ui.components.TextLink
import vn.edu.quetanhtrung.ui.theme.AppTheme

@Composable
fun CleanupSuggestionsScreen(
    count: Int,
    bytes: Long,
    sampleUri: Uri?,
    onBack: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val colors = AppTheme.colors
    val size = LocalContext.current.formatFileSize(bytes)

    ScreenScaffold(title = stringResource(R.string.cleanup_suggestions), onBack = onBack) {
        Row(
            modifier = Modifier.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row {
                    Text(
                        text = size,
                        modifier = Modifier.alignByBaseline(),
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-1).sp,
                        color = colors.accent
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.reclaimable_suffix),
                        modifier = Modifier.alignByBaseline(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (count > 0) {
                        stringResource(R.string.duplicates_ready_to_delete, count)
                    } else {
                        stringResource(R.string.no_duplicates_found)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
            Spacer(Modifier.width(12.dp))
            IconTile(Icons.Default.Collections, size = 58.dp)
        }

        Row(
            modifier = Modifier.padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.cleanup_categories),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            TextLink(text = stringResource(R.string.scan_history), onClick = onOpenHistory)
        }

        AppCard(contentPadding = PaddingValues(0.dp)) {
            NavigationRow(
                title = stringResource(R.string.duplicate_photos),
                subtitle = stringResource(R.string.file_count_size, count, size),
                onClick = onOpenResults,
                leading = { SampleThumbnail(sampleUri) },
                subtitleStyle = MaterialTheme.typography.bodyMedium,
                contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 12.dp, bottom = 20.dp)
            )
        }
    }
}

@Composable
private fun SampleThumbnail(uri: Uri?) {
    val colors = AppTheme.colors
    Box(
        modifier = Modifier
            .size(62.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.subtleFill),
        contentAlignment = Alignment.Center
    ) {
        if (uri != null) {
            AsyncImage(
                model = uri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                imageVector = Icons.Default.CropOriginal,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}
