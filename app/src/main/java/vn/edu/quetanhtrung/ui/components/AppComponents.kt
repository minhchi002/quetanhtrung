package vn.edu.quetanhtrung.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import vn.edu.quetanhtrung.R
import vn.edu.quetanhtrung.ui.theme.AppColors
import vn.edu.quetanhtrung.ui.theme.AppTheme
import vn.edu.quetanhtrung.ui.theme.DestructiveGradient
import vn.edu.quetanhtrung.ui.theme.PrimaryGradient
import kotlinx.coroutines.launch

val CardShape = RoundedCornerShape(24.dp)

@Composable
fun isLandscape(): Boolean =
    LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

/** Landscape phones and tablets get the two-column layouts. */
@Composable
fun isWideLayout(): Boolean {
    val widthDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return isLandscape() || widthDp >= 600.dp
}

/** Screen background. Also sets the default text and icon color for everything inside it. */
@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    val colors = AppTheme.colors
    val top = colors.canvasTop
    val middle = colors.canvasMiddle
    val bottom = colors.canvasBottom

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val gradient = Brush.verticalGradient(listOf(top, middle, bottom))
                onDrawBehind { drawRect(gradient) }
            }
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = AppTheme.colors
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            titleContentColor = colors.textPrimary,
            navigationIconContentColor = colors.textPrimary,
            actionIconContentColor = colors.textPrimary
        )
    )
}

/** Card-style bar pinned above the navigation bar. */
@Composable
fun FloatingBottomBar(content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = if (isLandscape()) 6.dp else 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .cardSurface(AppTheme.colors, RoundedCornerShape(26.dp))
                .padding(if (isLandscape()) 10.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

fun Modifier.cardSurface(colors: AppColors, shape: Shape = CardShape): Modifier = this
    .clip(shape)
    .background(colors.card)
    .border(1.dp, colors.cardBorder, shape)

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardShape,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .cardSurface(AppTheme.colors, shape)
            .padding(contentPadding),
        content = content
    )
}

/** Rounded square with a tinted icon, shown at the start of list rows. */
@Composable
fun IconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = AppTheme.colors.accent
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, color: Color = AppTheme.colors.accent) {
    Text(
        text = text,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        color = color,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1
    )
}

enum class ButtonKind { Primary, Destructive, Secondary }

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(16.dp)
) {
    val colors = AppTheme.colors
    val filled = enabled && kind != ButtonKind.Secondary
    val background = when {
        !filled -> SolidColor(colors.subtleFill)
        kind == ButtonKind.Destructive -> DestructiveGradient
        else -> PrimaryGradient
    }
    val contentColor = when {
        !enabled -> colors.textMuted
        filled -> Color.White
        else -> colors.textPrimary
    }

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(
                if (enabled) {
                    Modifier.bounceClick(scaleDown = 0.97f, onClick = onClick)
                } else {
                    Modifier.semantics {
                        role = Role.Button
                        disabled()
                    }
                }
            )
            .clip(shape)
            .background(background)
            .border(1.dp, if (filled) Color.White.copy(alpha = 0.16f) else colors.outline, shape)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Dialog with a title, a message and the caller's buttons. */
@Composable
fun AppDialog(
    title: String,
    message: String,
    onDismissRequest: () -> Unit,
    buttons: @Composable ColumnScope.() -> Unit
) {
    val colors = AppTheme.colors
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(colors.dialog)
                .border(1.dp, colors.outline, shape)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            buttons()
        }
    }
}

/** Click handler that shrinks the element slightly while it is pressed. */
fun Modifier.bounceClick(
    scaleDown: Float = 0.95f,
    onClick: () -> Unit
): Modifier = this then BounceClickElement(scaleDown = scaleDown, onClick = onClick)

private data class BounceClickElement(
    val scaleDown: Float,
    val onClick: () -> Unit
) : ModifierNodeElement<BounceClickNode>() {
    override fun create() = BounceClickNode(scaleDown, onClick)

    override fun update(node: BounceClickNode) {
        node.scaleDown = scaleDown
        node.onClick = onClick
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "bounceClick"
        properties["scaleDown"] = scaleDown
    }
}

// A Modifier.Node instead of Modifier.composed, so it stays cheap inside long lazy lists.
private class BounceClickNode(
    var scaleDown: Float,
    var onClick: () -> Unit
) : DelegatingNode(), LayoutModifierNode, SemanticsModifierNode {
    override val shouldAutoInvalidate: Boolean get() = false

    private val scale = Animatable(1f)
    private val springSpec = spring<Float>(dampingRatio = 0.60f, stiffness = 450f)

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                detectTapGestures(
                    onPress = {
                        coroutineScope.launch { scale.animateTo(scaleDown, springSpec) }
                        try {
                            tryAwaitRelease()
                        } finally {
                            if (isAttached) coroutineScope.launch { scale.animateTo(1f, springSpec) }
                        }
                    },
                    onTap = { onClick() }
                )
            }
        )
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale.value
                scaleY = scale.value
            }
        }
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        role = Role.Button
        onClick {
            this@BounceClickNode.onClick()
            true
        }
    }

    override fun onReset() {
        if (isAttached) coroutineScope.launch { scale.snapTo(1f) }
    }
}

@Composable
fun ThemeSwitch(isDark: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AppTheme.colors
    val offset by animateDpAsState(
        targetValue = if (isDark) 46.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "themeThumb"
    )

    Box(
        modifier = modifier
            .size(width = 88.dp, height = 40.dp)
            .cardSurface(colors, RoundedCornerShape(20.dp))
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .offset { IntOffset(offset.roundToPx(), 0) }
                .size(width = 36.dp, height = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0))
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ThemeOption(Icons.Default.LightMode, stringResource(R.string.theme_light), selected = !isDark, onClick = { if (isDark) onToggle() })
            ThemeOption(Icons.Default.DarkMode, stringResource(R.string.theme_dark), selected = isDark, onClick = { if (!isDark) onToggle() })
        }
    }
}

@Composable
private fun ThemeOption(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 36.dp, height = 32.dp)
            .selectable(
                selected = selected,
                interactionSource = null,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (selected) Color(0xFFF59E0B) else AppTheme.colors.textMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Segmented buttons with a sliding indicator. No indicator is drawn when [selected] is null. */
@Composable
fun <T> SegmentedControl(
    items: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = AppTheme.colors
    val selectedIndex = items.indexOf(selected)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.subtleFill)
            .border(1.dp, colors.outline, RoundedCornerShape(18.dp))
            .padding(4.dp)
    ) {
        val itemWidth = maxWidth / items.size.coerceAtLeast(1)
        val indicatorOffset by animateDpAsState(
            targetValue = itemWidth * selectedIndex.coerceAtLeast(0),
            animationSpec = spring(dampingRatio = 0.76f, stiffness = 450f),
            label = "segmentIndicator"
        )

        if (selectedIndex >= 0) {
            Box(
                Modifier
                    .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (colors.isDark) Color.White.copy(alpha = 0.16f) else Color.White)
                    .border(
                        1.dp,
                        if (colors.isDark) Color.White.copy(alpha = 0.30f) else Color.Black.copy(alpha = 0.10f),
                        RoundedCornerShape(14.dp)
                    )
            )
        }

        Row(
            Modifier
                .fillMaxSize()
                .selectableGroup()
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = isSelected,
                            interactionSource = null,
                            indication = null,
                            enabled = enabled,
                            role = Role.Tab,
                            onClick = { onSelect(item) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label(item),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) colors.textPrimary else colors.textMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** 270° arc showing how full the storage is. */
@Composable
fun StorageGauge(percentage: Int, modifier: Modifier = Modifier, strokeWidth: Dp = 9.dp) {
    val colors = AppTheme.colors
    val progress by animateFloatAsState(
        targetValue = (percentage / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "storageGauge"
    )

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val diameter = size.minDimension - stroke
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            drawArc(
                color = colors.subtleFill,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
            if (progress > 0f) {
                drawArc(
                    color = colors.accentStrong,
                    startAngle = 135f,
                    sweepAngle = 270f * progress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$percentage%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
            Text(stringResource(R.string.label_used), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        }
    }
}

/** Accent-colored text button with a 48 dp touch target. */
@Composable
fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.accent)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 4.dp, top = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = AppTheme.colors.textSecondary
    )
}
