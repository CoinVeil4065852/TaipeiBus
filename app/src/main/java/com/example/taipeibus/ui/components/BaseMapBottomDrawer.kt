package com.example.taipeibus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
 * Reusable, non-blocking bottom drawer container for map selection sheets without a close button.
 * Drawers can be dragged up/down via the pull bar or header row across three detents
 * ([MapBottomDrawerDetent.COLLAPSED], [MapBottomDrawerDetent.FOUR_STOPS], [MapBottomDrawerDetent.EXPANDED])
 * and pulled down past [MapBottomDrawerDetent.COLLAPSED] to dismiss.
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
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val windowHeightPx = LocalWindowInfo.current.containerSize.height.toFloat().coerceAtLeast(1f)
    val windowHeightDp = with(density) { windowHeightPx.toDp() }

    val collapsedHeightPx = 0f
    val maxAvailableSectionDp =
        (windowHeightDp * 0.88f - headerFixedReserveHeight).coerceAtLeast(96.dp)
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

    // Keep dragSectionHeightPx synced when not actively dragging
    LaunchedEffect(currentDetent, fourStopsHeightPx, expandedHeightPx) {
        if (!isDragging) {
            dragSectionHeightPx = detentToHeightPx(currentDetent)
        }
    }

    // Automatically step from COLLAPSED to FOUR_STOPS when autoExpandTriggerKey becomes non-null (e.g. stop clicked)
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

    // Downward-only translation offset (in pixels, >= 0f) for pull-down-to-dismiss.
    // Updated synchronously during pointer movement to avoid per-event coroutine allocations.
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

            // If currently pulled down below COLLAPSED into the dismiss translation region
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

            // Adjust expandable section height within [0, expandedHeightPx]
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

    // Defer handleWidth & handleColor reads to Layout / Draw phases to prevent per-frame recomposition.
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

    // Only invalidate Composition on crossing the 1.dp visibility boundary;
    // intermediate height changes during 120Hz drag/spring execute purely in Layout phase.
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

    Card(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        modifier = modifier
            .fillMaxWidth()
            .offset { IntOffset(x = 0, y = dragOffsetYPx.coerceAtLeast(0f).roundToInt()) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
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

                // Standardized Header Row (Close button removed as drawers close via gesture)
                Row(
                    verticalAlignment = Alignment.Top,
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
                        content = trailingActions,
                    )
                }
            }

            content()

            if (expandable && expandableSection != null && isSectionVisible) {
                expandableSection(sectionHeightModifier, currentDetent)
            }
        }
    }
}
