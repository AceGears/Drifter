package com.acegears.drifter.core.common

/** A row of a list as it lies on screen: its place in the list, where its top is, how high it is. */
data class RowSpan(val index: Int, val top: Int, val height: Int)

/**
 * Moving a row of a list by lifting and dragging it: where it lands, where the line that
 * shows that place is drawn, and how the list scrolls under a row held near its edge.
 * The rows are those on screen, in their order, as the list lays them out; nothing is
 * assumed about the ones out of sight.
 */
object DragOrder {
    /**
     * The place in the list a row lifted from [from] takes when its middle is at [middle]:
     * that of the row it is over; past the rows on screen, the first or last of them.
     */
    fun landing(from: Int, middle: Float, rows: List<RowSpan>): Int {
        if (rows.isEmpty()) return from
        if (middle < rows.first().top) return rows.first().index
        for (row in rows) {
            if (middle < row.top + row.height) return row.index
        }
        return rows.last().index
    }

    /**
     * Where the line is drawn for a row going from [from] to [to]: under the row it lands
     * by when going down, over it when going up. None when it stays or that row is out of sight.
     */
    fun marker(from: Int, to: Int, rows: List<RowSpan>): Int? {
        if (from == to) return null
        val by = rows.firstOrNull { it.index == to } ?: return null
        return if (to > from) by.top + by.height else by.top
    }

    /**
     * How far the list scrolls in one frame while the lifted row, from [top] to [bottom],
     * is within [edge] of the view's top (a negative step) or bottom: [most] at the edge
     * itself and beyond, less the farther in. Nothing in a view too short for two edges.
     */
    fun scrollStep(top: Float, bottom: Float, viewTop: Int, viewBottom: Int, edge: Float, most: Float): Float {
        if (edge <= 0f || viewBottom - viewTop < 2 * edge) return 0f
        val above = (viewTop + edge - top) / edge
        if (above > 0f) return -most * above.coerceAtMost(1f)
        val below = (bottom - (viewBottom - edge)) / edge
        if (below > 0f) return most * below.coerceAtMost(1f)
        return 0f
    }
}
