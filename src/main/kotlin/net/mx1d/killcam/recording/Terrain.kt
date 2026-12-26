package net.mx1d.killcam.recording

import org.bukkit.Material
import org.bukkit.Tag
import org.bukkit.block.data.Bisected
import org.bukkit.block.data.BlockData
import org.bukkit.block.data.Openable
import org.bukkit.block.data.type.Slab
import java.util.UUID
import kotlin.math.floor

// full blocks that count as see-through in the game
private val OPAQUE = setOf(Material.LAVA, Material.POWDER_SNOW, Material.END_GATEWAY)

class BlockChange(val tick: Int, val world: UUID, val x: Int, val y: Int, val z: Int, val before: BlockData, val after: BlockData)

// a round piece of the world, from the ground below the fight up to just above it
class Area(val x: Int, val z: Int, val minY: Int, val maxY: Int, val radius: Int) {
    val height = maxY - minY + 1

    fun contains(x: Int, y: Int, z: Int) = y in minY..maxY && isInside(x - this.x, z - this.z)

    // the half block makes a rounder edge
    fun isInside(dx: Int, dz: Int) = dx * dx + dz * dz <= (radius + 0.5) * (radius + 0.5)
}

// a box of the model, the position is counted from the middle of the area's lowest layer
class Piece(
    val block: BlockData,
    val x: Float, val y: Float, val z: Float,
    val width: Int, val height: Int, val depth: Int,
    val from: Int = Int.MIN_VALUE,
    val to: Int = Int.MAX_VALUE
)

// where the victim stood at the end of a tick
class Step(val tick: Int, val x: Double, val y: Double, val z: Double)

// turns the blocks of an area into as few boxes as needed, without what nobody can see
class Terrain(
    private val area: Area,
    changes: List<BlockChange>,
    // the first height without anything above it
    private val skyAt: (Int, Int) -> Int,
    private val fill: (Material?, Int) -> BlockData,
    private val blockAt: (Int, Int, Int) -> BlockData,
    // what is above this still counts for who could see what, but isn't shown
    cutAt: Int = area.maxY
) {
    private val size = area.radius * 2 + 1
    private val blocks = arrayOfNulls<BlockData>(size * size * area.height)
    private val sky = IntArray(size * size)
    private val top = cutAt - area.minY
    private val changed = changes.filter { area.contains(it.x, it.y, it.z) }
        .groupBy { index(it.x - area.x, it.y - area.minY, it.z - area.z) }

    // the time between two changes, and which blocks could be seen then. a wall that is gone later still hid what was behind it
    private inner class Phase(val start: Int) {
        val reached = BooleanArray(blocks.size)
        var isUnderSky = false

        fun blockAt(index: Int): BlockData? {
            val changes = changed[index] ?: return blocks[index]
            return (changes.lastOrNull { it.tick <= start }?.after ?: changes.first().before).takeIf { !it.material.isAir }
        }

        fun isOpen(index: Int) = reached[index] && blockAt(index)?.isOccluding != true
    }

    private val phases = (listOf(Int.MIN_VALUE) + changed.values.flatten().map { it.tick }).distinct().sorted().map { Phase(it) }

    fun build(limit: Int, steps: List<Step>): List<Piece> {
        read()
        phases.forEachIndexed { i, phase ->
            val end = phases.getOrNull(i + 1)?.start ?: Int.MAX_VALUE
            // whoever is dead stays where they are
            val own = steps.filter { it.tick >= phase.start && it.tick < end }.ifEmpty { steps.filter { it.tick < phase.start }.takeLast(1) }
            flood(phase, own)
        }

        val moving = changed.filterKeys { isShown(it) && isReached(it) }.flatMap { (index, changes) -> piecesOf(index, changes) }
        val visible = blocks.indices.filterTo(mutableSetOf()) { it !in changed && isShown(it) && isVisible(it) }
        visible += closeCuts()

        var pieces = moving + merge(visible, 1)
        if (pieces.size > limit) {
            visible.removeIf { isPlant(blocks[it]) }
            for (step in 1..4) {
                pieces = moving + merge(visible, step)
                if (pieces.size <= limit) break
            }
        }
        return pieces.sortedBy { it.x * it.x + it.z * it.z }.take(limit)
    }

    private fun read() = forEachCell { index, dx, y, dz ->
        if (y == 0) sky[index] = skyAt(area.x + dx, area.z + dz)
        // blocks that changed are never merged or used to hide others
        if (index !in changed) blocks[index] = blockAt(area.x + dx, area.minY + y, area.z + dz).takeIf { !it.material.isAir }
    }

    // marks everything around the open space the victim was in. the surface only belongs to it when the sky does
    private fun flood(phase: Phase, steps: List<Step>) {
        val queue = ArrayDeque<Int>()
        fun visit(dx: Int, y: Int, dz: Int) {
            if (!area.isInside(dx, dz)) return
            if (area.minY + y >= sky[index(dx, 0, dz)]) phase.isUnderSky = true
            if (y !in 0 until area.height) return
            val index = index(dx, y, dz)
            if (phase.reached[index]) return
            phase.reached[index] = true
            val block = phase.blockAt(index)
            if (block?.isOccluding != true && isSeeThrough(block)) queue.addLast(index)
        }

        for (step in steps) for (y in listOf(step.y + 0.1, step.y + 1.1)) {
            visit(floor(step.x).toInt() - area.x, floor(y).toInt() - area.minY, floor(step.z).toInt() - area.z)
        }
        while (queue.isNotEmpty()) neighbours(queue.removeFirst(), ::visit)
        if (!phase.isUnderSky) return
        forEachCell { _, dx, y, dz -> if (area.minY + y >= sky[index(dx, 0, dz)]) visit(dx, y, dz) }
        while (queue.isNotEmpty()) neighbours(queue.removeFirst(), ::visit)
    }

    private fun isVisible(index: Int): Boolean {
        val block = blocks[index] ?: return false
        val y = index / (size * size)
        val dx = index % size - area.radius
        val dz = index / size % size - area.radius
        if (block.isFluid()) return isReached(index) && (isEdge(dx, dz) || y == top || blocks[index + size * size]?.isFluid() != true)
        return isReached(index)
    }

    private fun isShown(index: Int) = index / (size * size) <= top

    private fun isReached(index: Int) = phases.any { it.reached[index] }

    // light passes a closed door in the game, but nobody can look through it
    private fun isSeeThrough(block: BlockData?): Boolean {
        val material = block?.material ?: return true
        if (material in OPAQUE || Tag.SHULKER_BOXES.isTagged(material)) return false
        if (block is Openable && block.isOpen) return true
        return !material.isCollidable || (block !is Openable && block !is Bisected && block !is Slab)
    }

    // somebody whose feet are in a block still looks out of it
    fun isSeen(tick: Int, frame: Frame) = isSeen(tick, frame.x, frame.y + 0.1, frame.z) || isSeen(tick, frame.x, frame.y + 1.1, frame.z)

    fun isSeen(tick: Int, x: Double, y: Double, z: Double): Boolean {
        val dx = floor(x).toInt() - area.x
        val dz = floor(z).toInt() - area.z
        val dy = floor(y).toInt() - area.minY
        if (dy < 0 || !area.isInside(dx, dz)) return false
        val phase = phases.last { it.start <= tick }
        // above the model only the open sky counts, there could be another floor
        return if (dy < area.height) phase.isOpen(index(dx, dy, dz)) else phase.isUnderSky && floor(y).toInt() >= sky[index(dx, 0, dz)]
    }

    // the side and the top of the model cut through the ground. ores, caves and rooms in there stay a secret
    private fun closeCuts(): Set<Int> {
        val cuts = mutableSetOf<Int>()
        forEachCell { index, dx, y, dz ->
            if (isShown(index) && isCut(dx, y, dz) && !isReached(index)) {
                blocks[index] = filler(index)
                cuts += index
            }
        }
        return cuts
    }

    // the ring hides the side of the lowest layer
    private fun isCut(dx: Int, y: Int, dz: Int) = y == top || (isEdge(dx, dz) && y > 0)

    // the ground below grass or sand looks like it
    private fun filler(index: Int): BlockData {
        val layer = size * size
        val surface = (1..3).map { index + it * layer }.firstOrNull { it < blocks.size && isReached(it) && blocks[it]?.isOccluding == true }
        return fill(surface?.let { blocks[it]?.material }, area.minY + index / layer)
    }

    private fun merge(visible: Set<Int>, step: Int): List<Piece> {
        val left = visible.toMutableSet()
        val pieces = mutableListOf<Piece>()

        forEachCell { index, dx, y, dz ->
            if (index !in left) return@forEachCell
            val block = blocks[index] ?: return@forEachCell
            val fluid = block.isFluid()
            val wide = if (fluid) 4 else if (block.isOccluding) step else 1
            val high = if (fluid) 1 else wide

            fun fits(x: Int, y: Int, z: Int) = y < area.height && area.isInside(x, z) && index(x, y, z).let { it in left && blocks[it] == block }

            var width = 1
            while (width < wide && fits(dx + width, y, dz)) width++
            var depth = 1
            while (depth < wide && (0 until width).all { fits(dx + it, y, dz + depth) }) depth++
            var height = 1
            while (height < high && (0 until width).all { x -> (0 until depth).all { z -> fits(dx + x, y + height, dz + z) } }) height++

            for (x in 0 until width) for (z in 0 until depth) for (h in 0 until height) left -= index(dx + x, y + h, dz + z)
            pieces += piece(block, dx, y, dz, width, height, depth)
        }
        return pieces
    }

    // the same spot can be a different block a few times in one fight. what was there before anybody could see it stays a secret
    private fun piecesOf(index: Int, changes: List<BlockChange>): List<Piece> {
        val states = listOf(Int.MIN_VALUE to changes.first().before) + changes.map { it.tick to it.after }
        return states.mapIndexedNotNull { i, (from, block) ->
            val to = states.getOrNull(i + 1)?.first ?: Int.MAX_VALUE
            if (block.material.isAir || from == to) return@mapIndexedNotNull null
            val dx = index % size - area.radius
            val y = index / (size * size)
            val dz = index / size % size - area.radius
            val look = when {
                phases.any { it.start in from until to && it.reached[index] } -> block
                isCut(dx, y, dz) -> filler(index)
                else -> return@mapIndexedNotNull null
            }
            piece(look, dx, y, dz, 1, 1, 1, from, to)
        }
    }

    private fun piece(block: BlockData, dx: Int, y: Int, dz: Int, width: Int, height: Int, depth: Int, from: Int = Int.MIN_VALUE, to: Int = Int.MAX_VALUE) =
        Piece(block, dx - 0.5f, y.toFloat(), dz - 0.5f, width, height, depth, from, to)

    private fun index(dx: Int, y: Int, dz: Int) = (y * size + dz + area.radius) * size + dx + area.radius

    private fun isEdge(dx: Int, dz: Int) =
        !area.isInside(dx + 1, dz) || !area.isInside(dx - 1, dz) || !area.isInside(dx, dz + 1) || !area.isInside(dx, dz - 1)

    private inline fun forEachCell(action: (index: Int, dx: Int, y: Int, dz: Int) -> Unit) {
        for (y in 0 until area.height) for (dz in -area.radius..area.radius) for (dx in -area.radius..area.radius) {
            if (area.isInside(dx, dz)) action(index(dx, y, dz), dx, y, dz)
        }
    }

    private inline fun neighbours(index: Int, action: (dx: Int, y: Int, dz: Int) -> Unit) {
        val y = index / (size * size)
        val dz = index / size % size - area.radius
        val dx = index % size - area.radius
        action(dx + 1, y, dz)
        action(dx - 1, y, dz)
        action(dx, y + 1, dz)
        action(dx, y - 1, dz)
        action(dx, y, dz + 1)
        action(dx, y, dz - 1)
    }

    private fun isPlant(block: BlockData?) = block != null && !block.isFluid() && !block.material.isCollidable
}

fun BlockData.isFluid() = material == Material.WATER || material == Material.LAVA
