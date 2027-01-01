package com.rowshr.siddur.fold

/** Physical coordinates relative to the available content, in dp. */
internal data class Pane(val left: Float, val top: Float, val width: Float, val height: Float)

internal data class FoldBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val vertical: Boolean,
    val halfOpened: Boolean,
    val separates: Boolean,
    val occludes: Boolean,
)

internal sealed interface FoldPanes {
    data object Page : FoldPanes
    data class Book(val left: Pane, val right: Pane) : FoldPanes
    data class Stacked(val top: Pane, val bottom: Pane) : FoldPanes
    data class Single(val pane: Pane) : FoldPanes
}

internal fun resolveFold(width: Float, height: Float, fold: FoldBounds?): FoldPanes {
    if (fold == null) return FoldPanes.Page
    val extent = if (fold.vertical) width else height
    val start = if (fold.vertical) fold.left else fold.top
    val end = if (fold.vertical) fold.right else fold.bottom
    val crossExtent = if (fold.vertical) height else width
    val crossStart = if (fold.vertical) fold.top else fold.left
    val crossEnd = if (fold.vertical) fold.bottom else fold.right
    if (end <= 0f || start >= extent || crossEnd <= 0f || crossStart >= crossExtent) {
        return FoldPanes.Page
    }

    val before = start.coerceIn(0f, extent)
    val after = end.coerceIn(0f, extent)
    if (fold.vertical) {
        val left = Pane(0f, 0f, before, height)
        val right = Pane(after, 0f, width - after, height)
        if (left.width >= 140f && right.width >= 140f) return FoldPanes.Book(left, right)
        if (fold.separates || fold.occludes) {
            return FoldPanes.Single(if (left.width >= right.width) left else right)
        }
    } else {
        val top = Pane(0f, 0f, width, before)
        val bottom = Pane(0f, after, width, height - after)
        if (fold.halfOpened || fold.separates || fold.occludes) {
            if (top.height >= 180f && bottom.height >= 140f) return FoldPanes.Stacked(top, bottom)
            return FoldPanes.Single(if (top.height >= bottom.height) top else bottom)
        }
    }
    return FoldPanes.Page
}
