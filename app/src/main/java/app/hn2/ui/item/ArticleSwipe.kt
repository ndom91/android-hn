package app.hn2.ui.item

import android.webkit.WebView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** A tab swipe is judged once the finger has moved this far, so a smaller movement never switches. */
private val JudgeDistance = 64.dp
/** Slower than this (dp per second), the drag is scrolling something on the page. */
private const val TAB_SWIPE_SPEED = 400f
/** A drag across this much of the screen switches tabs however slow it is. */
private const val FULL_SWIPE = 0.6f

/** Whether moving [distanceDp] sideways in [millis] is a quick swipe to another tab. */
internal fun isTabSwipe(distanceDp: Float, millis: Long): Boolean =
    distanceDp * 1000 >= TAB_SWIPE_SPEED * millis.coerceAtLeast(1)

/**
 * Lets you swipe from the article to the neighbouring tab.
 *
 * A WebView consumes every touch, so the pager never sees a drag over it. This watches touches
 * before the WebView does, and takes over a quick sideways swipe, or a slow one across most of the
 * screen. Taking over sends the WebView a cancel. Until then the page gets the touches, so a small or
 * slow drag still scrolls a wide code block or table: the WebView can't tell us about those, only
 * whether the page as a whole scrolls sideways (then it keeps the gesture, as it does vertical
 * scrolls and pinch-zoom).
 */
fun Modifier.swipeFromArticle(pagerState: PagerState, articlePage: Int, webView: WebView?): Modifier {
    if (webView == null) return this
    return pointerInput(pagerState, webView) {
        val slop = viewConfiguration.touchSlop
        val judgeDistance = JudgeDistance.toPx()
        val flingVelocity = 400.dp.toPx()
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (pagerState.settledPage != articlePage || pagerState.isScrollInProgress) return@awaitEachGesture

                val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                var totalX = 0f
                var totalY = 0f
                // When the drag turned out to be sideways, and how far along it was.
                var sidewaysAt = 0L
                var sidewaysFrom = 0f
                var judged = false
                var dragging = false
                var switched = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (!dragging && !switched && event.changes.size > 1) return@awaitEachGesture
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val delta = change.positionChange()
                    velocity.addPosition(change.uptimeMillis, change.position)

                    if (!dragging && !switched) {
                        totalX += delta.x
                        totalY += delta.y
                        val sideways = abs(totalX) > abs(totalY) * 1.5f
                        if (sidewaysAt == 0L) {
                            if (abs(totalY) > slop && abs(totalY) >= abs(totalX)) return@awaitEachGesture
                            if (abs(totalX) > slop && sideways) {
                                // Finger moving right means going back a page, and would scroll the page left.
                                val towardPrevious = totalX > 0
                                val pagerCanMove = if (towardPrevious) pagerState.canScrollBackward else pagerState.canScrollForward
                                val pageCanScroll = webView.canScrollHorizontally(if (towardPrevious) -1 else 1)
                                if (!pagerCanMove || pageCanScroll) return@awaitEachGesture
                                sidewaysAt = change.uptimeMillis
                                sidewaysFrom = totalX
                            }
                        }
                        if (sidewaysAt != 0L && !judged && abs(totalX) >= judgeDistance) {
                            judged = true
                            val moved = abs(totalX - sidewaysFrom).toDp().value
                            dragging = sideways && isTabSwipe(moved, change.uptimeMillis - sidewaysAt)
                        }
                        if (judged && !dragging && sideways && abs(totalX) >= size.width * FULL_SWIPE) {
                            switched = true
                            val target = (articlePage - totalX.sign.toInt()).coerceIn(0, pagerState.pageCount - 1)
                            launch { pagerState.animateScrollToPage(target) }
                        }
                    }
                    if (dragging) pagerState.dispatchRawDelta(-delta.x)
                    if (dragging || switched) change.consume()
                }

                if (dragging) {
                    val vx = velocity.calculateVelocity().x
                    val target = when {
                        vx > flingVelocity -> articlePage - 1
                        vx < -flingVelocity -> articlePage + 1
                        else -> (pagerState.currentPage + pagerState.currentPageOffsetFraction).roundToInt()
                    }.coerceIn(0, pagerState.pageCount - 1)
                    launch { pagerState.animateScrollToPage(target) }
                }
            }
        }
    }
}
