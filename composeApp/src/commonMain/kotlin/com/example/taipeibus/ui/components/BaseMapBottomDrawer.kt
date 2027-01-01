package com.example.taipeibus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.taipeibus.platform.webOverlayHitTarget
import com.example.taipeibus.ui.AppIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.attribution_dialog_close
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Three-state expansion stops for map bottom drawers:
 * 1. [COLLAPSED]: No bus stops list visible (0.dp expandable height).
 * 2. [FOUR_STOPS]: 4 bus stops visible (~254.dp - 304.dp expandable height).
 * 3. [EXPANDED]: Fully expanded (~88% of screen height).
 */
enum class MapBottomDrawerDetent {
    COLLAPSED,
    FOUR_STOPS,
    EXPANDED,
}

/**
 * Reusable, non-blocking bottom drawer container for map selection sheets.
 * On narrow screens (< 840.dp), preserves the full-width draggable bottom sheet gesture behavior.
 * On wide/desktop screens (>= 840.dp), renders as a constrained bottom-left floating card with
 * explicit close and expand/collapse buttons in addition to drag support.
 */
@Composable
fun BaseMapBottomDrawer(
    onDismiss: () -> Unit,
    leadingBadge: @Composable () -> Unit,
    titleContent: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    expandable: Boolean = false,
    initialDetent: MapBottomDrawerDetent = MapBottomDrawerDetent.FOUR_STOPS,
    fourStopsSectionHeight: Dp = 254.dp,
    headerFixedReserveHeight: Dp = 156.dp,
    autoExpandTriggerKey: Any? = null,
    onPullUpToExpand: (() -> Unit)? = null,
    trailingActions: @Composable RowScope.() -> Unit = {},
    elevation: Dp = 14.dp,
    expandableSection: (@Composable ColumnScope.(sectionModifier: Modifier, currentDetent: MapBottomDrawerDetent) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDesktop = LocalIsDesktopLayout.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val windowHeightPx = LocalWindowInfo.current.containerSize.height.toFloat().coerceAtLeast(1f)
    val windowHeightDp = with(density) { windowHeightPx.toDp() }

    val collapsedHeightPx = 0f
    val maxRatio = if (isDesktop) 0.78f else 0.88f
    val maxAvailableSectionDp =
        (windowHeightDp * maxRatio - headerFixedReserveHeight).coerceAtLeast(96.dp)
    val effectiveFourStopsDp =
        fourStopsSectionHeight.coerceAtMost((maxAvailableSectionDp * 0.65f).coerceAtLeast(72.dp))
    val fourStopsHeightPx = with(density) { effectiveFourStopsDp.toPx() }
    val expandedSectionHeightDp = maxAvailableSectionDp.coerceAtLeast(effectiveFourStopsDp + 32.dp)
    val expandedHeightPx = with(density) { expandedSectionHeightDp.toPx() }
        .coerceAtLeast(fourStopsHeightPx + 1f)

    fun detentToHeightPx(detent: MapBottomDrawerDetent): Float = when (detent) {
        MapBottomDrawerDetent.COLLAPSED -> collapsedHeightPx
        MapBottomDrawerDetent.FOUR_STOPS -> fourStopsHeightPx
        MapBottomDrawerDetent.EXPANDED -> expandedHeightPx
    }

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnPullUpToExpand by rememberUpdatedState(onPullUpToExpand)

    var currentDetent by rememberSaveable(expandable, initialDetent) {
        mutableStateOf(initialDetent)
    }
    var isDragging by remember { mutableStateOf(false) }
    var dragSectionHeightPx by remember(initialDetent, fourStopsHeightPx, expandedHeightPx) {
        mutableFloatStateOf(detentToHeightPx(currentDetent))
    }

    LaunchedEffect(currentDetent, fourStopsHeightPx, expandedHeightPx) {
        if (!isDragging) {
            dragSectionHeightPx = detentToHeightPx(currentDetent)
        }
    }

    LaunchedEffect(autoExpandTriggerKey) {
        if (expandable && autoExpandTriggerKey != null && currentDetent == MapBottomDrawerDetent.COLLAPSED) {
            currentDetent = MapBottomDrawerDetent.FOUR_STOPS
            dragSectionHeightPx = fourStopsHeightPx
        }
    }

    val animatedSectionHeightState = animateFloatAsState(
        targetValue = if (isDragging) dragSectionHeightPx else detentToHeightPx(currentDetent),
        animationSpec = if (isDragging) {
            tween(durationMillis = 0)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        },
        label = "drawerSectionHeightPx",
    )

    var dragOffsetYPx by remember { mutableFloatStateOf(0f) }
    val settleOffsetJobHolder = remember { arrayOfNulls<Job>(1) }
    var upwardPullAccumulatorPx by remember { mutableFloatStateOf(0f) }

    val dismissThresholdPx = with(density) { 72.dp.toPx() }
    val pullUpTriggerPx = with(density) { 44.dp.toPx() }
    val flingVelocityThreshold = with(density) { 380.dp.toPx() }
    val oneDpPx = with(density) { 1.dp.toPx() }

    fun cancelSettleOffsetAnimation() {
        val active = settleOffsetJobHolder[0]
        if (active != null) {
            active.cancel()
            settleOffsetJobHolder[0] = null
        }
    }

    fun startSettleOffsetToZero(initialOffset: Float) {
        cancelSettleOffsetAnimation()
        settleOffsetJobHolder[0] = scope.launch {
            animate(
                initialValue = initialOffset,
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) { value, _ ->
                dragOffsetYPx = value
            }
        }
    }

    fun applyDragDelta(deltaY: Float) {
        if (deltaY == 0f) return
        cancelSettleOffsetAnimation()
        if (!isDragging) {
            isDragging = true
        }

        if (expandable) {
            val currentOffset = dragOffsetYPx

            if (currentOffset > 0f) {
                val nextOffset = currentOffset + deltaY
                if (nextOffset >= 0f) {
                    dragOffsetYPx = nextOffset
                } else {
                    val leftoverUpPx = -nextOffset
                    dragOffsetYPx = 0f
                    dragSectionHeightPx = leftoverUpPx.coerceIn(collapsedHeightPx, expandedHeightPx)
                }
                return
            }

            val unclampedHeight = dragSectionHeightPx - deltaY
            if (unclampedHeight < collapsedHeightPx) {
                dragSectionHeightPx = collapsedHeightPx
                val leftoverDownPx = collapsedHeightPx - unclampedHeight
                dragOffsetYPx = leftoverDownPx.coerceAtLeast(0f)
            } else {
                dragSectionHeightPx = unclampedHeight.coerceIn(collapsedHeightPx, expandedHeightPx)
            }
        } else {
            val currentOffset = dragOffsetYPx
            if (deltaY < 0f && currentOffset <= 0f) {
                upwardPullAccumulatorPx = (upwardPullAccumulatorPx - deltaY)
                    .coerceAtMost(pullUpTriggerPx * 2f)
            } else {
                if (upwardPullAccumulatorPx > 0f && deltaY > 0f) {
                    val remainingUp = upwardPullAccumulatorPx - deltaY
                    if (remainingUp >= 0f) {
                        upwardPullAccumulatorPx = remainingUp
                        return
                    } else {
                        upwardPullAccumulatorPx = 0f
                        dragOffsetYPx = -remainingUp
                        return
                    }
                }
                dragOffsetYPx = (currentOffset + deltaY).coerceAtLeast(0f)
            }
        }
    }

    fun settleDrag(velocityY: Float) {
        isDragging = false
        val accumulatedUpPx = upwardPullAccumulatorPx
        upwardPullAccumulatorPx = 0f

        if (expandable) {
            val offsetNow = dragOffsetYPx
            val dismissByOffset = offsetNow > dismissThresholdPx
            val dismissByFling =
                (offsetNow > 8f || (currentDetent == MapBottomDrawerDetent.COLLAPSED && dragSectionHeightPx <= 12f)) &&
                    velocityY > flingVelocityThreshold * 1.15f

            if (dismissByOffset || dismissByFling) {
                cancelSettleOffsetAnimation()
                currentOnDismiss()
                return
            }

            if (offsetNow > 0f) {
                startSettleOffsetToZero(offsetNow)
            }

            val detents = MapBottomDrawerDetent.entries
            val currentIndex = detents.indexOf(currentDetent).coerceAtLeast(0)
            val targetDetent = when {
                velocityY < -flingVelocityThreshold -> {
                    if (velocityY < -flingVelocityThreshold * 2.4f) {
                        MapBottomDrawerDetent.EXPANDED
                    } else {
                        detents[(currentIndex + 1).coerceAtMost(detents.lastIndex)]
                    }
                }

                velocityY > flingVelocityThreshold -> {
                    detents[(currentIndex - 1).coerceAtLeast(0)]
                }

                else -> {
                    detents.minByOrNull { abs(detentToHeightPx(it) - dragSectionHeightPx) }
                        ?: MapBottomDrawerDetent.FOUR_STOPS
                }
            }
            currentDetent = targetDetent
            dragSectionHeightPx = detentToHeightPx(targetDetent)
        } else {
            val offsetNow = dragOffsetYPx
            val expandAction = currentOnPullUpToExpand
            val triggerExpand = expandAction != null &&
                offsetNow <= 0f &&
                (accumulatedUpPx >= pullUpTriggerPx || velocityY < -flingVelocityThreshold)

            if (triggerExpand) {
                cancelSettleOffsetAnimation()
                expandAction.invoke()
                return
            }

            val dismissByOffset = offsetNow > dismissThresholdPx
            val dismissByFling = velocityY > flingVelocityThreshold

            if (dismissByOffset || dismissByFling) {
                cancelSettleOffsetAnimation()
                currentOnDismiss()
            } else if (offsetNow > 0f) {
                startSettleOffsetToZero(offsetNow)
            }
        }
    }

    val headerDraggableState = rememberDraggableState { deltaY ->
        applyDragDelta(deltaY)
    }

    val handleWidthState = animateDpAsState(
        targetValue = if (isDragging) 48.dp else 36.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "handleWidth",
    )
    val handleColorState = animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        },
        label = "handleColor",
    )

    val isSectionVisible by remember(animatedSectionHeightState, oneDpPx) {
        derivedStateOf { animatedSectionHeightState.value > oneDpPx }
    }
    val sectionHeightModifier = remember(animatedSectionHeightState) {
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val targetHeightPx = animatedSectionHeightState.value
                    .coerceAtLeast(0f)
                    .roundToInt()
                    .coerceIn(constraints.minHeight, constraints.maxHeight)
                val placeable = measurable.measure(
                    constraints.copy(
                        minHeight = targetHeightPx,
                        maxHeight = targetHeightPx,
                    ),
                )
                layout(placeable.width, targetHeightPx) {
                    placeable.placeRelative(0, 0)
                }
            }
            .clipToBounds()
    }

    val containerModifier = if (isDesktop) {
        modifier
            .padding(start = 16.dp, bottom = 16.dp, end = 16.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
    } else {
        modifier.fillMaxWidth()
    }

    Card(
        shape = if (isDesktop) {
            RoundedCornerShape(20.dp)
        } else {
            RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        modifier = containerModifier
            .webOverlayHitTarget("bottom_drawer")
            .offset { IntOffset(x = 0, y = dragOffsetYPx.coerceAtLeast(0f).roundToInt()) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isDesktop) Modifier else Modifier.navigationBarsPadding()),
        ) {
            // Pull Bar + Header Gesture Area
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        state = headerDraggableState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity -> settleDrag(velocity) },
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (expandable) {
                                val next = when (currentDetent) {
                                    MapBottomDrawerDetent.COLLAPSED -> MapBottomDrawerDetent.FOUR_STOPS
                                    MapBottomDrawerDetent.FOUR_STOPS -> MapBottomDrawerDetent.EXPANDED
                                    MapBottomDrawerDetent.EXPANDED -> MapBottomDrawerDetent.COLLAPSED
                                }
                                currentDetent = next
                                dragSectionHeightPx = detentToHeightPx(next)
                            } else {
                                currentOnPullUpToExpand?.invoke()
                            }
                        }
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .layout { measurable, constraints ->
                                val w = handleWidthState.value.roundToPx()
                                    .coerceIn(constraints.minWidth, constraints.maxWidth)
                                val h = 4.5.dp.roundToPx()
                                    .coerceIn(constraints.minHeight, constraints.maxHeight)
                                val placeable = measurable.measure(Constraints.fixed(w, h))
                                layout(w, h) {
                                    placeable.placeRelative(0, 0)
                                }
                            }
                            .drawBehind {
                                val r = 2.5.dp.toPx()
                                drawRoundRect(
                                    color = handleColorState.value,
                                    cornerRadius = CornerRadius(r, r),
                                )
                            },
                    )
                }

                // Header Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    leadingBadge()

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        content = titleContent,
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        trailingActions()

                        if (isDesktop) {
                            if (expandable) {
                                val isExpanded = currentDetent == MapBottomDrawerDetent.EXPANDED
                                FilledIconButton(
                                    onClick = {
                                        val next = if (isExpanded) {
                                            MapBottomDrawerDetent.FOUR_STOPS
                                        } else {
                                            MapBottomDrawerDetent.EXPANDED
                                        }
                                        currentDetent = next
                                        dragSectionHeightPx = detentToHeightPx(next)
                                    },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) {
                                            AppIcons.ExpandMore
                                        } else {
                                            AppIcons.ExpandLess
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }

                            FilledIconButton(
                                onClick = { currentOnDismiss() },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = stringResource(Res.string.attribution_dialog_close),
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }

            content()

            if (expandable && expandableSection != null && isSectionVisible) {
                expandableSection(sectionHeightModifier, currentDetent)
            }
        }
    }
}

/**
 * Compact, uniform pill button used in bottom-sheet action and filter bars so the header row
 * keeps full width for route/stop titles.
 */
@Composable
fun SheetActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    isActive: Boolean = false,
    containerColor: Color = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    },
    contentColor: Color = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    },
    border: BorderStroke? = if (isActive) {
        BorderStroke(1.dp, contentColor.copy(alpha = 0.4f))
    } else {
        null
    },
    trailingClearDescription: String? = null,
    onTrailingClearClick: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        contentColor = contentColor,
        border = border,
        modifier = modifier
            .height(32.dp)
            .then(
                if (!contentDescription.isNullOrBlank()) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onTrailingClearClick != null) Modifier.weight(
                    1f,
                    fill = false
                ) else Modifier,
            )
            if (onTrailingClearClick != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onTrailingClearClick),
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = trailingClearDescription,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}
