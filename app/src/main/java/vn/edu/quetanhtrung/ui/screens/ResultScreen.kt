package vn.edu.quetanhtrung.ui.screens

import android.os.Build
import android.os.SystemClock
import android.util.SparseIntArray
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import vn.edu.quetanhtrung.data.DuplicateGroup
import vn.edu.quetanhtrung.data.PhotoItem
import vn.edu.quetanhtrung.data.reclaimableBytes
import vn.edu.quetanhtrung.formatFileSize
import vn.edu.quetanhtrung.R
import vn.edu.quetanhtrung.ui.DeletionMethod
import vn.edu.quetanhtrung.ui.components.AppBackground
import vn.edu.quetanhtrung.ui.components.AppButton
import vn.edu.quetanhtrung.ui.components.AppCard
import vn.edu.quetanhtrung.ui.components.AppDialog
import vn.edu.quetanhtrung.ui.components.AppTopBar
import vn.edu.quetanhtrung.ui.components.ButtonKind
import vn.edu.quetanhtrung.ui.components.FloatingBottomBar
import vn.edu.quetanhtrung.ui.components.ImagePreviewDialog
import vn.edu.quetanhtrung.ui.components.Pill
import vn.edu.quetanhtrung.ui.components.SegmentedControl
import vn.edu.quetanhtrung.ui.components.cardSurface
import vn.edu.quetanhtrung.ui.components.isLandscape
import vn.edu.quetanhtrung.ui.theme.AppTheme
import vn.edu.quetanhtrung.ui.theme.Crimson
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

// Item order in the result list.
private const val BANNER_INDEX = 0
private const val HEADER_INDEX = 1
private const val FIRST_GROUP_INDEX = 2

private val GroupCardShape = RoundedCornerShape(22.dp)
private val PhotoTileShape = RoundedCornerShape(18.dp)
private val ThumbnailShape = RoundedCornerShape(12.dp)

private enum class SelectionMode(@StringRes val labelRes: Int) {
    DUPLICATES(R.string.duplicate_copy),
    ALL(R.string.select_all),
    NONE(R.string.deselect_all)
}

/** [mode] is null when the selection matches none of the presets. */
private class SelectionSummary(val ids: List<Long>, val bytes: Long, val mode: SelectionMode?)

private fun summarize(groups: List<DuplicateGroup>): SelectionSummary {
    val ids = ArrayList<Long>()
    var bytes = 0L
    var photoCount = 0
    var onlyDuplicates = true
    for (group in groups) {
        group.photos.forEachIndexed { index, photo ->
            photoCount++
            if (photo.isSelectedForDeletion) {
                ids += photo.id
                bytes += photo.size
            }
            // The first photo of a group is the one to keep.
            if (photo.isSelectedForDeletion != index > 0) onlyDuplicates = false
        }
    }
    val mode = when {
        ids.isEmpty() -> SelectionMode.NONE
        ids.size == photoCount -> SelectionMode.ALL
        onlyDuplicates -> SelectionMode.DUPLICATES
        else -> null
    }
    return SelectionSummary(ids, bytes, mode)
}

@Composable
fun ResultScreen(
    duplicateGroups: List<DuplicateGroup>,
    deletionMethod: DeletionMethod,
    isDeleting: Boolean,
    onSetDeletionMethod: (DeletionMethod) -> Unit,
    onTogglePhoto: (Long) -> Unit,
    onToggleGroup: (groupId: String, select: Boolean) -> Unit,
    onSelectDuplicates: () -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onDelete: (ids: List<Long>, toTrash: Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val trashSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    val summary = remember(duplicateGroups) { summarize(duplicateGroups) }
    val reclaimableBytes = remember(duplicateGroups) { duplicateGroups.reclaimableBytes }
    val collapsedGroups = rememberSaveable { mutableStateSetOf<String>() }
    // Bumped when groups are expanded or collapsed, so the scrollbar measures them again.
    var layoutEpoch by remember { mutableIntStateOf(0) }
    var previewId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDelete by rememberSaveable { mutableStateOf<List<Long>?>(null) }

    val requestDelete: (List<Long>) -> Unit = { ids ->
        when {
            deletionMethod == DeletionMethod.TRASH && trashSupported -> onDelete(ids, true)
            deletionMethod == DeletionMethod.PERMANENT -> onDelete(ids, false)
            else -> pendingDelete = ids
        }
    }

    AppBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                AppTopBar(title = stringResource(R.string.analysis_result), onBack = onBack) {
                    if (duplicateGroups.isNotEmpty()) {
                        ResultMenu(
                            deletionMethod = deletionMethod,
                            trashSupported = trashSupported,
                            onSetDeletionMethod = onSetDeletionMethod,
                            onExpandAll = {
                                collapsedGroups.clear()
                                layoutEpoch++
                            },
                            onCollapseAll = {
                                collapsedGroups.addAll(duplicateGroups.map { it.groupId })
                                layoutEpoch++
                            }
                        )
                    }
                }
            },
            bottomBar = {
                if (duplicateGroups.isNotEmpty()) {
                    DeleteBar(
                        count = summary.ids.size,
                        bytes = summary.bytes,
                        isDeleting = isDeleting,
                        onDelete = { requestDelete(summary.ids) }
                    )
                }
            }
        ) { padding ->
            if (duplicateGroups.isEmpty()) {
                EmptyResult(onBack = onBack, modifier = Modifier.padding(padding))
            } else {
                val listState = rememberLazyListState()
                val thumbnailSize = if (isLandscape()) 108.dp else 96.dp

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .widthIn(max = 1000.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item(key = "summary", contentType = "summary") {
                            SummaryBanner(
                                groupCount = duplicateGroups.size,
                                bytes = reclaimableBytes,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        stickyHeader(key = "selection", contentType = "selection") {
                            SelectionHeader(
                                mode = summary.mode,
                                onSelect = { mode ->
                                    when (mode) {
                                        SelectionMode.DUPLICATES -> onSelectDuplicates()
                                        SelectionMode.ALL -> onSelectAll()
                                        SelectionMode.NONE -> onDeselectAll()
                                    }
                                }
                            )
                        }
                        itemsIndexed(
                            items = duplicateGroups,
                            key = { _, group -> group.groupId },
                            contentType = { _, _ -> "group" }
                        ) { index, group ->
                            val expanded = group.groupId !in collapsedGroups
                            GroupCard(
                                number = index + 1,
                                group = group,
                                expanded = expanded,
                                thumbnailSize = thumbnailSize,
                                onToggleExpanded = {
                                    if (expanded) collapsedGroups += group.groupId else collapsedGroups -= group.groupId
                                    layoutEpoch++
                                },
                                onToggleGroup = { select -> onToggleGroup(group.groupId, select) },
                                onTogglePhoto = onTogglePhoto,
                                onPreview = { previewId = it },
                                onDeleteGroup = {
                                    val ids = group.photos.filter { it.isSelectedForDeletion }.map { it.id }
                                    if (ids.isEmpty()) {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.select_groups_before_delete),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        requestDelete(ids)
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }

                    FastScrollbar(
                        listState = listState,
                        groupCount = duplicateGroups.size,
                        layoutEpoch = layoutEpoch,
                        isGroupExpanded = { index ->
                            duplicateGroups.getOrNull(index)?.let { it.groupId !in collapsedGroups } ?: true
                        },
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
            }
        }

        val previewPhoto = remember(previewId, duplicateGroups) {
            previewId?.let { id -> duplicateGroups.firstNotNullOfOrNull { group -> group.photos.find { it.id == id } } }
        }
        if (previewPhoto != null) {
            ImagePreviewDialog(
                uri = previewPhoto.uri,
                fileName = previewPhoto.fileName,
                fileSize = context.formatFileSize(previewPhoto.size),
                dateModifiedSeconds = previewPhoto.dateModified,
                isSelectedForDeletion = previewPhoto.isSelectedForDeletion,
                onToggleSelection = { onTogglePhoto(previewPhoto.id) },
                onDismiss = { previewId = null }
            )
        }

        pendingDelete?.let { ids ->
            DeleteDialog(
                count = ids.size,
                trashSupported = trashSupported,
                onTrash = {
                    pendingDelete = null
                    onDelete(ids, true)
                },
                onDeletePermanently = {
                    pendingDelete = null
                    onDelete(ids, false)
                },
                onDismiss = { pendingDelete = null }
            )
        }
    }
}

@Composable
private fun ResultMenu(
    deletionMethod: DeletionMethod,
    trashSupported: Boolean,
    onSetDeletionMethod: (DeletionMethod) -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit
) {
    val colors = AppTheme.colors
    var expanded by rememberSaveable { mutableStateOf(false) }
    val methods = buildList {
        add(DeletionMethod.ASK to stringResource(R.string.ask_before_delete))
        if (trashSupported) add(DeletionMethod.TRASH to stringResource(R.string.always_trash))
        add(DeletionMethod.PERMANENT to stringResource(R.string.always_delete_permanently))
    }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.options))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(20.dp),
            containerColor = colors.dialog,
            border = BorderStroke(1.dp, colors.outline)
        ) {
            Text(
                text = stringResource(R.string.when_cleaning),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted
            )
            methods.forEach { (method, label) ->
                val isSelected = method == deletionMethod
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) colors.accent else colors.textPrimary
                        )
                    },
                    onClick = {
                        expanded = false
                        onSetDeletionMethod(method)
                    },
                    modifier = Modifier.semantics { selected = isSelected },
                    trailingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null, tint = colors.accent) }
                    } else {
                        null
                    }
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outline)
            DropdownMenuItem(
                text = { Text(stringResource(R.string.expand_all_groups)) },
                onClick = {
                    expanded = false
                    onExpandAll()
                },
                leadingIcon = { Icon(Icons.Default.UnfoldMore, contentDescription = null) }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.collapse_all_groups)) },
                onClick = {
                    expanded = false
                    onCollapseAll()
                },
                leadingIcon = { Icon(Icons.Default.UnfoldLess, contentDescription = null) }
            )
        }
    }
}

@Composable
private fun SummaryBanner(groupCount: Int, bytes: Long, modifier: Modifier = Modifier) {
    val compact = isLandscape()
    AppCard(modifier = modifier, contentPadding = PaddingValues(if (compact) 14.dp else 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.duplicate_size),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.textSecondary
                )
                Text(
                    text = LocalContext.current.formatFileSize(bytes),
                    fontSize = if (compact) 22.sp else 28.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Pill(stringResource(R.string.group_count, groupCount))
        }
    }
}

@Composable
private fun SelectionHeader(mode: SelectionMode?, onSelect: (SelectionMode) -> Unit) {
    val compact = isLandscape()
    val context = LocalContext.current
    // Opaque so the cards scrolling underneath stay hidden while the header is pinned.
    Box(
        Modifier
            .fillMaxWidth()
            .background(AppTheme.colors.header)
            .padding(start = 16.dp, end = 16.dp, top = if (compact) 2.dp else 4.dp, bottom = if (compact) 4.dp else 10.dp)
    ) {
        SegmentedControl(
            items = SelectionMode.entries,
            selected = mode,
            onSelect = onSelect,
            label = { context.getString(it.labelRes) },
            modifier = Modifier.height(48.dp)
        )
    }
}

@Composable
private fun GroupCard(
    number: Int,
    group: DuplicateGroup,
    expanded: Boolean,
    thumbnailSize: Dp,
    onToggleExpanded: () -> Unit,
    onToggleGroup: (select: Boolean) -> Unit,
    onTogglePhoto: (Long) -> Unit,
    onPreview: (Long) -> Unit,
    onDeleteGroup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val hasSelection = group.photos.any { it.isSelectedForDeletion }

    Column(
        modifier
            .fillMaxWidth()
            .cardSurface(colors, GroupCardShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GroupCheckbox(
                checked = hasSelection,
                description = stringResource(R.string.select_group_number, number),
                onCheckedChange = onToggleGroup
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(interactionSource = null, indication = null, onClick = onToggleExpanded),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.group_number, number),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.group_photo_count, group.photos.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 1
                )
            }
            DeleteGroupChip(active = hasSelection, onClick = onDeleteGroup)
            IconButton(onClick = onToggleExpanded) {
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) stringResource(R.string.collapse_group) else stringResource(R.string.expand_group)
                )
            }
        }
        if (expanded) {
            PhotoStrip(group.photos, thumbnailSize, onTogglePhoto, onPreview)
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun GroupCheckbox(checked: Boolean, description: String, onCheckedChange: (Boolean) -> Unit) {
    val colors = AppTheme.colors
    val shape = RoundedCornerShape(6.dp)
    // Drawn by hand: the Material checkbox runs an animation per item, which shows while scrolling.
    Box(
        modifier = Modifier
            .size(48.dp)
            .toggleable(
                value = checked,
                interactionSource = null,
                indication = ripple(bounded = false, radius = 20.dp),
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(shape)
                .background(if (checked) colors.textPrimary else Color.Transparent)
                .border(1.75.dp, if (checked) colors.textPrimary else colors.textMuted, shape),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = if (colors.isDark) Color.Black else Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun DeleteGroupChip(active: Boolean, onClick: () -> Unit) {
    val colors = AppTheme.colors
    val color = if (active) colors.destructive else colors.textMuted
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = if (active) 0.14f else 0.08f))
            .border(1.dp, if (active) color.copy(alpha = 0.4f) else Color.Transparent, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(Icons.Default.Delete, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        Text(text = stringResource(R.string.delete_group), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun PhotoStrip(
    photos: List<PhotoItem>,
    thumbnailSize: Dp,
    onTogglePhoto: (Long) -> Unit,
    onPreview: (Long) -> Unit
) {
    val spacing = Arrangement.spacedBy(10.dp)
    // Most groups hold a few photos; a plain Row is cheaper than a LazyRow for those.
    if (photos.size <= 6) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            horizontalArrangement = spacing
        ) {
            photos.forEachIndexed { index, photo ->
                PhotoTile(photo, isBest = index == 0, thumbnailSize, { onTogglePhoto(photo.id) }, { onPreview(photo.id) })
            }
        }
    } else {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = spacing
        ) {
            itemsIndexed(photos, key = { _, photo -> photo.id }, contentType = { _, _ -> "photo" }) { index, photo ->
                PhotoTile(photo, isBest = index == 0, thumbnailSize, { onTogglePhoto(photo.id) }, { onPreview(photo.id) })
            }
        }
    }
}

@Composable
private fun PhotoTile(
    photo: PhotoItem,
    isBest: Boolean,
    thumbnailSize: Dp,
    onToggle: () -> Unit,
    onPreview: () -> Unit
) {
    val colors = AppTheme.colors
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { thumbnailSize.roundToPx() }
    val request = remember(photo.uri, sizePx) {
        ImageRequest.Builder(context)
            .data(photo.uri)
            .size(sizePx)
            .precision(Precision.INEXACT)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }
    val selected = photo.isSelectedForDeletion
    val highlight = when {
        selected -> colors.destructive
        isBest -> colors.accent
        else -> null
    }

    Column(
        modifier = Modifier
            .width(thumbnailSize + 16.dp)
            .clip(PhotoTileShape)
            .background(highlight?.copy(alpha = 0.08f) ?: colors.subtleFill)
            .border(
                width = if (highlight != null) 1.5.dp else 1.dp,
                color = highlight?.copy(alpha = 0.7f) ?: colors.outline,
                shape = PhotoTileShape
            )
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .size(thumbnailSize)
                .clip(ThumbnailShape)
                .background(colors.subtleFill)
        ) {
            AsyncImage(
                model = request,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            SelectionDot(
                selected = selected,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
            )
            Text(
                text = context.formatFileSize(photo.size),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onPreview),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                        .border(0.75.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ZoomIn,
                        contentDescription = stringResource(R.string.view_large_photo),
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
        Text(
            text = if (isBest) stringResource(R.string.best_copy) else stringResource(R.string.duplicate_copy),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = highlight ?: colors.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun SelectionDot(selected: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(22.dp)
            .background(if (selected) Crimson else Color.Black.copy(alpha = 0.4f), CircleShape)
            .border(1.5.dp, Color.White.copy(alpha = if (selected) 1f else 0.85f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun DeleteBar(count: Int, bytes: Long, isDeleting: Boolean, onDelete: () -> Unit) {
    val size = LocalContext.current.formatFileSize(bytes)
    val label = when {
        isDeleting -> stringResource(R.string.deleting_photos, count)
        count > 0 -> stringResource(R.string.cleanup_selected)
        else -> stringResource(R.string.no_photo_selected)
    }
    val enabled = count > 0 && !isDeleting

    FloatingBottomBar {
        if (isLandscape()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.selected_count_size, count, size),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                AppButton(
                    text = label,
                    onClick = onDelete,
                    kind = ButtonKind.Destructive,
                    icon = Icons.Default.Delete,
                    enabled = enabled
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.selected_count, count),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(text = size, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
            }
            AppButton(
                text = label,
                onClick = onDelete,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                kind = ButtonKind.Destructive,
                icon = Icons.Default.Delete,
                enabled = enabled,
                shape = RoundedCornerShape(18.dp)
            )
        }
    }
}

@Composable
private fun DeleteDialog(
    count: Int,
    trashSupported: Boolean,
    onTrash: () -> Unit,
    onDeletePermanently: () -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        title = stringResource(R.string.cleanup_selected),
        message = if (trashSupported) {
            stringResource(R.string.selected_count_choose_method, count)
        } else {
            stringResource(R.string.selected_count_permanent, count)
        },
        onDismissRequest = onDismiss
    ) {
        if (trashSupported) {
            AppButton(
                text = stringResource(R.string.move_to_trash),
                onClick = onTrash,
                modifier = Modifier.fillMaxWidth()
            )
        }
        AppButton(
            text = stringResource(R.string.delete_permanently),
            onClick = onDeletePermanently,
            modifier = Modifier.fillMaxWidth(),
            kind = ButtonKind.Destructive
        )
        AppButton(text = stringResource(R.string.action_cancel), onClick = onDismiss, modifier = Modifier.fillMaxWidth(), kind = ButtonKind.Secondary)
    }
}

@Composable
private fun EmptyResult(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(colors.accentContainer)
                    .border(1.5.dp, colors.accentStrong.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = colors.accentStrong,
                    modifier = Modifier.size(46.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.no_duplicates),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.library_no_duplicates_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(32.dp))
            AppButton(
                text = stringResource(R.string.back_to_home),
                onClick = onBack,
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(18.dp)
            )
        }
    }
}

private val ThumbHeight = 56.dp
private val TrackWidth = 28.dp
private val ExclusionBandHeight = 160.dp

/** Scroll offset passed when jumping to the last item; the list stops at its end. */
private const val END_OFFSET = 100_000

/**
 * Heights of the result list items: measured once an item has been on screen, estimated before
 * that. Used to place the scrollbar thumb, so it is approximate until every item has been seen.
 */
private class ListHeights(
    private val bannerEstimate: Int,
    private val headerEstimate: Int,
    private val expandedEstimate: Int,
    private val collapsedEstimate: Int
) {
    private val measured = SparseIntArray()
    private var epoch = -1
    private var itemCount = -1
    private var viewportHeight = -1

    /** `tops[i]` is the distance from the start of the content to item `i`. */
    var tops = IntArray(1)
        private set
    var maxScroll = 1
        private set

    fun update(info: LazyListLayoutInfo, epoch: Int, isGroupExpanded: (groupIndex: Int) -> Boolean) {
        val count = info.totalItemsCount
        val viewport = info.viewportSize.height
        val reset = epoch != this.epoch || count != itemCount
        var changed = reset || viewport != viewportHeight
        if (reset) measured.clear()
        for (item in info.visibleItemsInfo) {
            if (measured.get(item.index, -1) != item.size) {
                measured.put(item.index, item.size)
                changed = true
            }
        }
        if (!changed) return
        this.epoch = epoch
        itemCount = count
        viewportHeight = viewport

        // Estimate unseen groups from the groups measured so far.
        var expandedSum = 0L
        var expandedCount = 0
        var collapsedSum = 0L
        var collapsedCount = 0
        for (k in 0 until measured.size()) {
            val index = measured.keyAt(k)
            if (index < FIRST_GROUP_INDEX) continue
            if (isGroupExpanded(index - FIRST_GROUP_INDEX)) {
                expandedSum += measured.valueAt(k)
                expandedCount++
            } else {
                collapsedSum += measured.valueAt(k)
                collapsedCount++
            }
        }
        val expanded = if (expandedCount > 0) (expandedSum / expandedCount).toInt() else expandedEstimate
        val collapsed = if (collapsedCount > 0) (collapsedSum / collapsedCount).toInt() else collapsedEstimate

        if (tops.size != count + 1) tops = IntArray(count + 1)
        val spacing = info.mainAxisItemSpacing
        for (i in 0 until count) {
            val known = measured.get(i, -1)
            val height = when {
                known >= 0 -> known
                i == BANNER_INDEX -> bannerEstimate
                i == HEADER_INDEX -> headerEstimate
                isGroupExpanded(i - FIRST_GROUP_INDEX) -> expanded
                else -> collapsed
            }
            tops[i + 1] = tops[i] + height + spacing
        }
        val contentHeight = info.beforeContentPadding + tops[count] - spacing + info.afterContentPadding
        maxScroll = (contentHeight - viewport).coerceAtLeast(1)
    }

    fun progress(firstIndex: Int, firstOffset: Int): Float {
        if (itemCount <= 0) return 0f
        val scrolled = tops[firstIndex.coerceIn(0, itemCount - 1)] + firstOffset
        return (scrolled.toFloat() / maxScroll).coerceIn(0f, 1f)
    }
}

/** Largest index in `0..lastIndex` whose top is at or above [position]. */
private fun itemAt(tops: IntArray, position: Int, lastIndex: Int): Int {
    var low = 0
    var high = lastIndex
    while (low < high) {
        val mid = (low + high + 1) ushr 1
        if (tops[mid] <= position) low = mid else high = mid - 1
    }
    return low
}

/**
 * Thumb on the right edge of the result list. Dragging it jumps through the list and shows which
 * group is on screen.
 */
@Composable
private fun FastScrollbar(
    listState: LazyListState,
    groupCount: Int,
    layoutEpoch: Int,
    isGroupExpanded: (groupIndex: Int) -> Boolean,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val currentIsGroupExpanded by rememberUpdatedState(isGroupExpanded)

    val heights = remember(density) {
        with(density) {
            ListHeights(
                bannerEstimate = 96.dp.roundToPx(),
                headerEstimate = 62.dp.roundToPx(),
                expandedEstimate = 214.dp.roundToPx(),
                collapsedEstimate = 56.dp.roundToPx()
            )
        }
    }
    val thumbHeightPx = with(density) { ThumbHeight.toPx() }
    val bandHeightPx = with(density) { ExclusionBandHeight.toPx() }
    // How far a group may slide under the pinned header before the next group counts as current.
    val headerSlackPx = with(density) { 16.dp.roundToPx() }

    var dragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var trackHeightPx by remember { mutableIntStateOf(0) }

    val canScroll by remember(listState) {
        derivedStateOf { listState.canScrollBackward || listState.canScrollForward }
    }
    if (!canScroll && !dragging) return

    val scrollProgress = remember(listState, heights, layoutEpoch) {
        derivedStateOf {
            when {
                !listState.canScrollBackward -> 0f
                !listState.canScrollForward -> 1f
                else -> {
                    heights.update(listState.layoutInfo, layoutEpoch) { currentIsGroupExpanded(it) }
                    heights.progress(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                }
            }
        }
    }
    val currentGroup = remember(listState, groupCount, headerSlackPx) {
        derivedStateOf {
            when {
                !listState.canScrollForward -> groupCount
                !listState.canScrollBackward -> 1
                else -> {
                    val visible = listState.layoutInfo.visibleItemsInfo
                    val headerBottom = visible.firstOrNull { it.index == HEADER_INDEX }?.let { it.offset + it.size } ?: 0
                    val item = visible.firstOrNull { it.index >= FIRST_GROUP_INDEX && it.offset + headerSlackPx >= headerBottom }
                        ?: visible.firstOrNull { it.index >= FIRST_GROUP_INDEX }
                    ((item?.index ?: FIRST_GROUP_INDEX) - FIRST_GROUP_INDEX + 1).coerceIn(1, groupCount)
                }
            }
        }
    }

    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        var lastTick = 0L
        snapshotFlow { currentGroup.value }.drop(1).collect {
            val now = SystemClock.uptimeMillis()
            if (now - lastTick >= 40) {
                lastTick = now
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    val thumbAlpha = animateFloatAsState(
        targetValue = when {
            dragging -> 0.96f
            listState.isScrollInProgress -> 0.82f
            else -> 0.45f
        },
        label = "thumbAlpha"
    )
    val thumbWidth = animateDpAsState(if (dragging) 8.dp else 4.5.dp, label = "thumbWidth")
    val thumbColor = colors.textPrimary
    val shownProgress = { if (dragging) dragProgress else scrollProgress.value }
    val thumbCenter = { shownProgress() * (trackHeightPx - thumbHeightPx) + thumbHeightPx / 2 }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.TopEnd
    ) {
        if (dragging) {
            Text(
                text = stringResource(R.string.group_progress, currentGroup.value, groupCount),
                modifier = Modifier
                    .padding(end = TrackWidth + 8.dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) {
                            placeable.place(0, (thumbCenter() - placeable.height / 2f).roundToInt())
                        }
                    }
                    .background(colors.dialog, RoundedCornerShape(14.dp))
                    .border(1.dp, colors.outline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        Box(
            Modifier
                .fillMaxHeight()
                .width(TrackWidth)
                .onSizeChanged { trackHeightPx = it.height }
                .pointerInput(listState, heights, layoutEpoch, thumbHeightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val usableTrack = trackHeightPx - thumbHeightPx
                        if (usableTrack <= 0f) return@awaitEachGesture
                        down.consume()

                        heights.update(listState.layoutInfo, layoutEpoch) { currentIsGroupExpanded(it) }
                        // Fixed for the whole drag, so heights measured on the way do not move the target.
                        val tops = heights.tops.copyOf()
                        val maxScroll = heights.maxScroll
                        val lastIndex = tops.size - 2
                        if (lastIndex < 0) return@awaitEachGesture

                        val scrollTo = { y: Float ->
                            val progress = ((y - thumbHeightPx / 2) / usableTrack).coerceIn(0f, 1f)
                            dragProgress = progress
                            when {
                                progress >= 0.995f -> listState.requestScrollToItem(lastIndex, END_OFFSET)
                                progress <= 0.005f -> listState.requestScrollToItem(0)
                                else -> {
                                    val target = (progress * maxScroll).toInt()
                                    val index = itemAt(tops, target, lastIndex)
                                    listState.requestScrollToItem(index, target - tops[index])
                                }
                            }
                        }

                        dragging = true
                        try {
                            scrollTo(down.position.y)
                            drag(down.id) { change ->
                                change.consume()
                                scrollTo(change.position.y)
                            }
                        } finally {
                            dragging = false
                        }
                    }
                }
        ) {
            // Keeps the system Back swipe from starting next to the thumb. The band moves in eighths of
            // the track so the system is not told about a new area on every scrolled frame.
            Box(
                Modifier
                    .offset {
                        val stepped = (shownProgress() * 8).roundToInt() / 8f
                        val center = stepped * (trackHeightPx - thumbHeightPx) + thumbHeightPx / 2
                        val top = (center - bandHeightPx / 2).coerceIn(0f, (trackHeightPx - bandHeightPx).coerceAtLeast(0f))
                        IntOffset(0, top.roundToInt())
                    }
                    .fillMaxWidth()
                    .height(ExclusionBandHeight)
                    .systemGestureExclusion()
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, (thumbCenter() - thumbHeightPx / 2).roundToInt()) }
                    .padding(end = 4.dp)
                    .size(width = 10.dp, height = ThumbHeight)
                    .drawBehind {
                        val width = thumbWidth.value.toPx()
                        drawRoundRect(
                            color = thumbColor.copy(alpha = thumbAlpha.value),
                            topLeft = Offset(size.width - width, 0f),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(width / 2)
                        )
                    }
            )
        }
    }
}
