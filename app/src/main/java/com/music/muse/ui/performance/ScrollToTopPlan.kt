package com.music.muse.ui.performance

/** Pure decision for the bounded, eased scroll-to-top animation. */
internal sealed interface ScrollToTopPlan {
    data object AlreadyAtTop : ScrollToTopPlan
    data object NoVisibleItems : ScrollToTopPlan
    data class Far(val targetIndex: Int) : ScrollToTopPlan
    data class Near(val estimatedDistancePx: Float) : ScrollToTopPlan
}

/**
 * Selects the same near/far strategy used by the home and library LazyLists.
 * Layout-dependent settling after a far jump remains with the caller.
 */
internal fun scrollToTopPlan(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    visibleItemSizes: List<Int>,
    farListThreshold: Int,
): ScrollToTopPlan {
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) {
        return ScrollToTopPlan.AlreadyAtTop
    }
    if (visibleItemSizes.isEmpty()) return ScrollToTopPlan.NoVisibleItems

    val averageItemHeight = visibleItemSizes.sum().toFloat() / visibleItemSizes.size
    val estimatedDistance = averageItemHeight * firstVisibleItemIndex + firstVisibleItemScrollOffset
    return if (firstVisibleItemIndex > farListThreshold) {
        ScrollToTopPlan.Far(
            targetIndex = firstVisibleItemIndex - farListThreshold.coerceAtMost(firstVisibleItemIndex),
        )
    } else {
        ScrollToTopPlan.Near(estimatedDistancePx = estimatedDistance)
    }
}
