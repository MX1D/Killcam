package net.mx1d.killcam.recording

import org.bukkit.inventory.ItemStack
import java.util.UUID

// long enough for every arrow that can still hit something nearby
private const val MAX_POINTS = 100

class Point(val x: Double, val y: Double, val z: Double, val seenBy: Set<UUID>, val isPublic: Boolean)

// the path of a projectile, one point per tick. it is seen on its own, an arrow can come from somebody who isn't
class Shot(val item: ItemStack, val world: UUID, val firstTick: Int, start: Point) {
    val points = mutableListOf(start)
    var isOver = false
        private set

    // stuck in a block, it stays there
    var landed = false
        private set

    val lastTick get() = firstTick + points.size - 1

    fun add(point: Point) {
        points += point
        if (points.size == MAX_POINTS) isOver = true
    }

    fun land(point: Point, inBlock: Boolean) {
        points += point
        isOver = true
        landed = inBlock
    }

    // recording goes on while a finished replay is put together
    fun copy(from: Int = 0, to: Int = points.size - 1) = Shot(item, world, firstTick + from, points[from]).also {
        it.points += points.subList(from + 1, to + 1)
        it.landed = landed && to == points.size - 1
    }

    // without the start and the end nobody could see
    fun onlySeen(isSeen: (Int, Point) -> Boolean): Shot? {
        val seen = points.indices.filter { isSeen(firstTick + it, points[it]) }
        return if (seen.isEmpty()) null else copy(seen.first(), seen.last())
    }
}
