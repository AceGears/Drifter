package com.acegears.drifter.core.common

import kotlin.random.Random

/**
 * Where newly added tracks go while shuffle is on. An order lists queue places in the
 * sequence they play. The player puts new tracks anywhere in it, also before the track
 * that is playing, where they would not be heard this time round; these put them where
 * the user asked.
 */
object ShuffleOrders {
    /**
     * The [count] new tracks, at queue places from [firstNew], play straight after the
     * track at [current], in the order they were added. [order] is returned as it is when
     * it does not fit what it is told.
     */
    fun playNext(order: IntArray, current: Int, firstNew: Int, count: Int): IntArray {
        val rest = withoutNew(order, current, firstNew, count) ?: return order
        val at = rest.indexOf(current)
        val result = ArrayList<Int>(order.size)
        result += rest.subList(0, at + 1)
        for (new in firstNew until firstNew + count) result += new
        result += rest.subList(at + 1, rest.size)
        return result.toIntArray()
    }

    /**
     * The [count] new tracks, at queue places from [firstNew], each go to a random place
     * after the track at [current], so all of them are still to come.
     */
    fun queueLater(order: IntArray, current: Int, firstNew: Int, count: Int, random: Random): IntArray {
        val rest = withoutNew(order, current, firstNew, count) ?: return order
        val result = ArrayList(rest)
        val at = result.indexOf(current)
        for (new in firstNew until firstNew + count) {
            result.add(at + 1 + random.nextInt(result.size - at), new)
        }
        return result.toIntArray()
    }

    /** The order without the new places, or null when [order] is not what was described. */
    private fun withoutNew(order: IntArray, current: Int, firstNew: Int, count: Int): List<Int>? {
        if (count <= 0 || firstNew < 0 || firstNew + count > order.size) return null
        if (current !in order.indices || current in firstNew until firstNew + count) return null
        val seen = BooleanArray(order.size)
        for (place in order) {
            if (place !in order.indices || seen[place]) return null
            seen[place] = true
        }
        return order.filter { it !in firstNew until firstNew + count }
    }
}
