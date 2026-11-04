package com.example.taipeibus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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
 * Gesture pulling is restricted strictly to the top pull bar so embedded lists (like route stops)
 * can be scrolled freely at any expansion height. Upward translation is clamped to 0 so the drawer
 * never detaches from the bottom screen edge.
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
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        },
        label = "drawerHeightFraction",
    )

    // Downward-only translation offset (in pixels, >= 0f) for pull-down-to-dismiss.
    // Never goes negative so the bottom of the drawer never separates from the bottom screen edge.
    val dragOffsetY = remember { Animatable(0f) }
    // Track accumulated upward pull distance on compact drawers without moving the card off the bottom edge
    var upwardPullAccumulatorPx by remember { mutableFloatStateOf(0f) }

    val dismissThresholdPx = with(density) { 80.dp.toPx() }
    val pullUpTriggerPx = with(density) { 44.dp.toPx() }
    val flingVelocityThreshold = with(density) { 400.dp.toPx() }

    fun applyPullBarDragDelta(deltaY: Float) {
        if (deltaY == 0f) return
        isDragging = true

        if (expandable) {
            val currentOffset = dragOffsetY.value
            val minFrac = MapBottomDrawerDetent.PEEK.heightFraction
            val maxFrac = MapBottomDrawerDetent.EXPANDED.heightFraction

            // If currently pulled down below PEEK into the dismiss translation region
            if (currentOffset > 0f) {
                val nextOffset = currentOffset + deltaY
                if (nextOffset >= 0f) {
                    scope.launch { dragOffsetY.snapTo(nextOffset) }
                } else {
                    // Crossed back above 0 offset -> resume expanding heightFraction
                    val leftoverUpPx = -nextOffset
                    scope.launch { dragOffsetY.snapTo(0f) }
                    val newFrac = (minFrac + leftoverUpPx / windowContainerHeightPx)
                        .coerceIn(minFrac, maxFrac)
                    dragHeightFraction = newFrac
                }
                return
            }

            // Adjust height fraction strictly within [PEEK, EXPANDED]
            val deltaFraction = -deltaY / windowContainerHeightPx
            val unclamped = dragHeightFraction + deltaFraction

            if (unclamped < minFrac) {
                dragHeightFraction = minFrac
                val leftoverDownPx = (minFrac - unclamped) * windowContainerHeightPx
                scope.launch { dragOffsetY.snapTo(leftoverDownPx.coerceAtLeast(0f)) }
            } else {
                // Clamp strictly at maxFrac so it cannot be pulled over the limit
                dragHeightFraction = unclamped.coerceIn(minFrac, maxFrac)
            }
        } else {
            // Compact drawer: only allow positive (downward) translation so no gap ever appears at the bottom.
            val currentOffset = dragOffsetY.value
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
                        scope.launch { dragOffsetY.snapTo(-remainingUp) }
                        return
                    }
                }
                val nextOffset = (currentOffset + deltaY).coerceAtLeast(0f)
                scope.launch { dragOffsetY.snapTo(nextOffset) }
            }
        }
    }

    fun settlePullBarDrag(velocityY: Float) {
        isDragging = false
        val accumulatedUpPx = upwardPullAccumulatorPx
        upwardPullAccumulatorPx = 0f

        scope.launch {
            if (expandable) {
                val offsetNow = dragOffsetY.value
                val dismissByOffset = offsetNow > dismissThresholdPx
                val dismissByFling =
                    (offsetNow > 8f || dragHeightFraction <= MapBottomDrawerDetent.PEEK.heightFraction + 0.02f) &&
                            velocityY > flingVelocityThreshold * 1.25f

                if (dismissByOffset || dismissByFling) {
                    // Delegate the closing slide-out animation to parent AnimatedVisibility / AnimatedContent
                    // so there are no competing animations.
                    currentOnDismiss()
                    return@launch
                }

                if (offsetNow > 0f) {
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
                        if (velocityY < -flingVelocityThreshold * 2.2f) {
                            MapBottomDrawerDetent.EXPANDED
                        } else {
                            detents[(currentIndex + 1).coerceAtMost(detents.lastIndex)]
                        }
                    }

                    velocityY > flingVelocityThreshold -> {
                        detents[(currentIndex - 1).coerceAtLeast(0)]
                    }

                    else -> {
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
                        offsetNow <= 0f &&
                        (accumulatedUpPx >= pullUpTriggerPx || velocityY < -flingVelocityThreshold)

                if (triggerExpand) {
                    expandAction.invoke()
                    return@launch
                }

                val dismissByOffset = offsetNow > dismissThresholdPx
                val dismissByFling = velocityY > flingVelocityThreshold

                if (dismissByOffset || dismissByFling) {
                    // Let parent AnimatedVisibility / AnimatedContent perform the unified slide-out
                    currentOnDismiss()
                } else if (offsetNow > 0f) {
                    dragOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    )
                }
            }
        }
    }

    val pullBarDraggableState = rememberDraggableState { deltaY ->
        applyPullBarDragDelta(deltaY)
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
        val minFrac = MapBottomDrawerDetent.PEEK.heightFraction
        val maxFrac = MapBottomDrawerDetent.EXPANDED.heightFraction
        Modifier.fillMaxHeight(animatedHeightFraction.coerceIn(minFrac, maxFrac))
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
            .offset { IntOffset(x = 0, y = dragOffsetY.value.coerceAtLeast(0f).roundToInt()) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expandable) Modifier.fillMaxHeight() else Modifier)
                .navigationBarsPadding(),
        ) {
            // Pull Bar Gesture Area (Drag is strictly limited to this pull bar)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        state = pullBarDraggableState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity -> settlePullBarDrag(velocity) },
                    )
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
                    .padding(top = 10.dp, bottom = 8.dp),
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

            content()
        }
    }
}
