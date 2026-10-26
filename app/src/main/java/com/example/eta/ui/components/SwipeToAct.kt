package com.example.eta.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import com.example.eta.ui.theme.EtaTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A row that is acted on by swiping it to the right, and by nothing else.
 *
 * The row follows the finger to the right only and reveals a strip with [label]
 * behind it. Past [swipeCommits] the release calls [onSwiped]; short of it the row
 * springs back. Either way the row ends at rest, so a dismissed confirmation finds
 * it where it was without any reset from the caller. A committed row usually
 * leaves the list on its own, and a cancelled block stays visible struck through.
 *
 * Only a drag to the **right** is claimed, after the drag slop, so vertical
 * scrolling, taps on the content and a drag to the left are left to whatever
 * holds the row — the weekly planning's pages still turn from a card. The same
 * action is offered to accessibility services as a custom action.
 *
 * [danger] colours the strip for destructive actions (delete, cancel); otherwise
 * it uses the accent.
 */
@Composable
fun SwipeRightToAct(
    label: String,
    onSwiped: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnSwiped by rememberUpdatedState(onSwiped)
    val latestEnabled by rememberUpdatedState(enabled)
    var widthPx by remember { mutableFloatStateOf(0f) }
    var offsetPx by remember { mutableFloatStateOf(0f) }
    // The spring back, held so that a new drag can stop it. A state holder rather
    // than a captured value: the pointer lambdas below are not relaunched per frame.
    val settling = remember { mutableStateOf<Job?>(null) }

    fun settle() {
        settling.value?.cancel()
        settling.value = scope.launch {
            animate(initialValue = offsetPx, targetValue = 0f) { value, _ -> offsetPx = value }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .onSizeChanged { widthPx = it.width.toFloat() }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(label) {
                        if (latestEnabled) latestOnSwiped()
                        latestEnabled
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Claimed only once the slop is crossed to the right: an unconsumed
                    // change keeps the detection waiting, so a drag to the left reaches
                    // the pager around the row and ends this gesture when it consumes.
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        if (latestEnabled && over > 0f) {
                            change.consume()
                            settling.value?.cancel()
                            offsetPx = (offsetPx + over).coerceIn(0f, widthPx)
                        }
                    } ?: return@awaitEachGesture
                    val released = horizontalDrag(drag.id) { change ->
                        // Read before consuming: a consumed change reports no movement.
                        offsetPx = (offsetPx + change.positionChange().x).coerceIn(0f, widthPx)
                        change.consume()
                    }
                    val commit = released && latestEnabled && swipeCommits(offsetPx, widthPx)
                    settle()
                    if (commit) latestOnSwiped()
                }
            },
    ) {
        SwipeBackdrop(label = label, danger = danger, revealPx = { offsetPx })
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetPx.roundToInt(), 0) },
        ) {
            content()
        }
    }
}

/** Share of the row's width a release has to reach to count as the action. */
private const val SWIPE_COMMIT_FRACTION = 0.4f

/**
 * Whether a release at [offsetPx] commits the swipe: past 40% of the row's width.
 *
 * A row that has not been measured yet is never committed, since 0 >= 0 would
 * otherwise say yes to any release before the first layout.
 */
internal fun swipeCommits(offsetPx: Float, widthPx: Float): Boolean =
    widthPx > 0f && offsetPx >= widthPx * SWIPE_COMMIT_FRACTION

/**
 * The strip revealed behind the row: as wide as the row has been pulled, and
 * nothing at rest.
 *
 * [revealPx] is read here rather than in the caller, so a drag recomposes this
 * strip and not the row's content. At rest the strip is not composed at all, so
 * its label is not a second text beside the row's own.
 */
@Composable
private fun BoxScope.SwipeBackdrop(label: String, danger: Boolean, revealPx: () -> Float) {
    val reveal = revealPx()
    if (reveal <= 0f) return
    val tone = if (danger) EtaTheme.colors.dangerSoft else EtaTheme.colors.accentSoft
    val ink = if (danger) EtaTheme.colors.danger else EtaTheme.colors.accent
    Box(modifier = Modifier.matchParentSize().clipToBounds(), contentAlignment = Alignment.CenterStart) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(with(LocalDensity.current) { reveal.toDp() })
                .background(tone)
                .padding(start = EtaTheme.spacing.md),
            contentAlignment = Alignment.CenterStart,
        ) {
            EtaText(
                text = label,
                style = EtaTheme.typography.bodyStrong,
                color = ink,
                maxLines = 1,
            )
        }
    }
}
