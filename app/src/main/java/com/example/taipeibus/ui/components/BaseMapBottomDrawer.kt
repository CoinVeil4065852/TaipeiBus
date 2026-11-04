package com.example.taipeibus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.taipeibus.R
import com.example.taipeibus.ui.AppIcons
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Expansion stops for expandable map bottom drawers (such as route stops list).
 */
enum class MapBottomDrawerDetent(val heightFraction: Float) {
    PEEK(0.36f),
    HALF(0.58f),
    EXPANDED(0.88f),
}

/**
 * Reusable, non-blocking bottom drawer container for map selection sheets without a map-blocking scrim.
 * Supports smooth gesture pulling (drag to expand/collapse or pull down to dismiss), nested scroll
 * coordination with inner scrollable lists (e.g., BusLineDrawer's LazyColumn), and spring-animated
 * height and offset transitions.
 */
@Composable
fun BaseMapBottomDrawer(
    onDismiss: () -> Unit,
    leadingBadge: @Composable () -> Unit,
    titleContent: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    expandable: Boolean = false,
    initialDetent: MapBottomDrawerDetent = MapBottomDrawerDetent.HALF,
    onPullUpToExpand: (() -> Unit)? = null,
    trailingActions: @Composable RowScope.() -> Unit = {},
    elevation: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val windowContainerHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()
        .coerceAtLeast(1f)

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnPullUpToExpand by rememberUpdatedState(onPullUpToExpand)

    // For expandable sheets, track the active detent and animated height fraction.
    var currentDetent by rememberSaveable(expandable, initialDetent) {
        mutableStateOf(initialDetent)
    }
    var isDragging by remember { mutableStateOf(false) }
    var dragHeightFraction by remember(initialDetent) {
        mutableFloatStateOf(initialDetent.heightFraction)
    }

    val animatedHeightFraction by animateFloatAsState(
        targetValue = if (isDragging) dragHeightFraction else currentDetent.heightFraction,
        animationSpec = if (isDragging) {
            tween(durationMillis = 0)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        },
        label = "drawerHeightFraction",
    )

    // Vertical translation offset (in pixels) for pull-down-to-dismiss or rubber-band resistance
    val dragOffsetY = remember { Animatable(0f) }
    var measuredSheetHeightPx by remember { mutableFloatStateOf(0f) }

    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val pullUpTriggerPx = with(density) { 56.dp.toPx() }
    val flingVelocityThreshold = with(density) { 420.dp.toPx() }

    fun applyVerticalDragDelta(deltaY: Float): Float {
        if (deltaY == 0f) return 0f
        isDragging = true

        if (expandable) {
            val currentOffset = dragOffsetY.value
            // If already pulling down below PEEK into dismiss region
            if (currentOffset > 0f || (dragHeightFraction <= MapBottomDrawerDetent.PEEK.heightFraction && deltaY > 0f)) {
                val nextOffset = (currentOffset + deltaY).coerceAtLeast(0f)
                scope.launch { dragOffsetY.snapTo(nextOffset) }
                return deltaY
            }

            // Adjust height fraction between PEEK and EXPANDED
            val deltaFraction = -deltaY / windowContainerHeightPx
            val unclamped = dragHeightFraction + deltaFraction
            val minFrac = MapBottomDrawerDetent.PEEK.heightFraction
            val maxFrac = MapBottomDrawerDetent.EXPANDED.heightFraction

            if (unclamped < minFrac) {
                dragHeightFraction = minFrac
                val leftoverDownPx = (minFrac - unclamped) * windowContainerHeightPx
                scope.launch { dragOffsetY.snapTo(leftoverDownPx) }
            } else if (unclamped > maxFrac) {
                // Subtle rubber-band above EXPANDED
                val over = unclamped - maxFrac
                dragHeightFraction = (maxFrac + over * 0.2f).coerceAtMost(0.94f)
            } else {
                dragHeightFraction = unclamped
            }
            return deltaY
        } else {
            // Compact drawer: allow pulling down to dismiss, and pulling up with rubber-band
            // (which triggers onPullUpToExpand if provided, e.g. opening route stops from bus card)
            val currentOffset = dragOffsetY.value
            val nextOffset = if (currentOffset + deltaY < 0f) {
                val multiplier = if (currentOnPullUpToExpand != null) 0.45f else 0.18f
                (currentOffset + deltaY * multiplier).coerceAtLeast(-pullUpTriggerPx * 1.35f)
            } else {
                currentOffset + deltaY
            }
            scope.launch { dragOffsetY.snapTo(nextOffset) }
            return deltaY
        }
    }

    fun settleDrag(velocityY: Float) {
        isDragging = false
        scope.launch {
            if (expandable) {
                val offsetNow = dragOffsetY.value
                val dismissByOffset = offsetNow > dismissThresholdPx
                val dismissByFling = offsetNow > 16f && velocityY > flingVelocityThreshold * 1.3f

                if (dismissByOffset || dismissByFling) {
                    val exitTarget = if (measuredSheetHeightPx > 0f) measuredSheetHeightPx else 800f
                    dragOffsetY.animateTo(
                        targetValue = exitTarget,
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    )
                    dragOffsetY.snapTo(0f)
                    dragHeightFraction = initialDetent.heightFraction
                    currentDetent = initialDetent
                    currentOnDismiss()
                    return@launch
                }

                if (offsetNow != 0f) {
                    launch {
                        dragOffsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                }

                val detents = MapBottomDrawerDetent.entries
                val currentIndex = detents.indexOf(currentDetent).coerceAtLeast(0)
                val targetDetent = when {
                    velocityY < -flingVelocityThreshold -> {
                        // Fling up -> step up to next higher detent (or EXPANDED on strong fling)
                        if (velocityY < -flingVelocityThreshold * 2.4f) {
                            MapBottomDrawerDetent.EXPANDED
                        } else {
                            detents[(currentIndex + 1).coerceAtMost(detents.lastIndex)]
                        }
                    }

                    velocityY > flingVelocityThreshold -> {
                        // Fling down -> step down to next lower detent
                        detents[(currentIndex - 1).coerceAtLeast(0)]
                    }

                    else -> {
                        // Snap to nearest detent by height fraction
                        detents.minByOrNull { abs(it.heightFraction - dragHeightFraction) }
                            ?: MapBottomDrawerDetent.HALF
                    }
                }
                currentDetent = targetDetent
                dragHeightFraction = targetDetent.heightFraction
            } else {
                val offsetNow = dragOffsetY.value
                val expandAction = currentOnPullUpToExpand
                val triggerExpand = expandAction != null &&
                        (offsetNow < -pullUpTriggerPx * 0.55f || velocityY < -flingVelocityThreshold)

                if (triggerExpand) {
                    dragOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    )
                    expandAction.invoke()
                    return@launch
                }

                val dismissByOffset = offsetNow > dismissThresholdPx
                val dismissByFling = offsetNow > 16f && velocityY > flingVelocityThreshold

                if (dismissByOffset || dismissByFling) {
                    val exitTarget = if (measuredSheetHeightPx > 0f) measuredSheetHeightPx else 600f
                    dragOffsetY.animateTo(
                        targetValue = exitTarget,
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    )
                    dragOffsetY.snapTo(0f)
                    currentOnDismiss()
                } else {
                    dragOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    )
                }
            }
        }
    }

    val draggableState = rememberDraggableState { deltaY ->
        applyVerticalDragDelta(deltaY)
    }

    // Coordinate vertical scrolling inside child LazyColumn with sheet expansion/collapse
    val nestedScrollConnection = remember(expandable) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val dy = available.y
                if (expandable) {
                    // If user is pulling down while already in dismiss offset, or pulling up before EXPANDED
                    if (dragOffsetY.value > 0f) {
                        val consumed = applyVerticalDragDelta(dy)
                        return Offset(0f, consumed)
                    }
                    if (dy < 0f && dragHeightFraction < MapBottomDrawerDetent.EXPANDED.heightFraction - 0.005f) {
                        val consumed = applyVerticalDragDelta(dy)
                        return Offset(0f, consumed)
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val unconsumedY = available.y
                // When inner LazyColumn hits the top and user keeps dragging down, collapse/dismiss sheet
                if (unconsumedY > 0f) {
                    val used = applyVerticalDragDelta(unconsumedY)
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (isDragging || dragOffsetY.value > 0f) {
                    settleDrag(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (isDragging || dragOffsetY.value != 0f) {
                    settleDrag(available.y)
                }
                return Velocity.Zero
            }
        }
    }

    val handleWidth by animateDpAsState(
        targetValue = if (isDragging) 48.dp else 36.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "handleWidth",
    )
    val handleColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        },
        label = "handleColor",
    )

    val heightModifier = if (expandable) {
        Modifier.fillMaxHeight(animatedHeightFraction.coerceIn(0.25f, 0.94f))
    } else {
        Modifier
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
            .then(heightModifier)
            .onSizeChanged { measuredSheetHeightPx = it.height.toFloat() }
            .offset { IntOffset(x = 0, y = dragOffsetY.value.roundToInt()) }
            .nestedScroll(nestedScrollConnection),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expandable) Modifier.fillMaxHeight() else Modifier)
                .navigationBarsPadding(),
        ) {
            // Drag Handle & Header Gesture Region
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        state = draggableState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity -> settleDrag(velocity) },
                    ),
            ) {
                // Drag Handle (also tappable to cycle expansion when expandable)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (expandable) {
                                val next = when (currentDetent) {
                                    MapBottomDrawerDetent.PEEK -> MapBottomDrawerDetent.HALF
                                    MapBottomDrawerDetent.HALF -> MapBottomDrawerDetent.EXPANDED
                                    MapBottomDrawerDetent.EXPANDED -> MapBottomDrawerDetent.HALF
                                }
                                currentDetent = next
                                dragHeightFraction = next.heightFraction
                            } else {
                                currentOnPullUpToExpand?.invoke()
                            }
                        }
                        .padding(top = 10.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = handleWidth, height = 4.5.dp)
                            .background(
                                color = handleColor,
                                shape = RoundedCornerShape(2.5.dp),
                            ),
                    )
                }

                // Standardized Header Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    leadingBadge()

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        content = titleContent,
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        trailingActions()

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            content()
        }
    }
}
