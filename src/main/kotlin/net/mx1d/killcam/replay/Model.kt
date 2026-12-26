package net.mx1d.killcam.replay

import net.mx1d.killcam.recording.Piece
import net.mx1d.killcam.recording.isFluid
import org.bukkit.Material
import org.bukkit.block.data.Bisected
import org.bukkit.block.data.BlockData
import org.bukkit.entity.BlockDisplay
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.tan

private const val SEGMENTS = 32
private const val FLOOR_PIECES = 8

// spreads the entities over a few ticks, the terrain grows from the middle while they arrive
private const val PER_TICK = 60

// a hair bigger than needed, otherwise light shines through the gaps
private const val OVERLAP = 1.004f

// the terrain and the ring it stands on
class Model(private val stage: Stage) {
    private class Part(val block: BlockData, val shape: Transformation, val yaw: Float, val piece: Piece? = null)

    private val waiting = ArrayDeque<Part>()
    private val growing = mutableListOf<Pair<BlockDisplay, Transformation>>()
    private val moving = mutableListOf<Triple<BlockDisplay, Piece, Transformation>>()

    val ready get() = waiting.isEmpty() && growing.isEmpty()

    init {
        waiting += ring()
        stage.death.pieces.filterNot { isInTheWay(it) }.mapTo(waiting) { Part(look(it.block), shape(it), stage.modelYaw, it) }
    }

    fun build(position: Double) {
        growing.forEach { (display, shape) -> display.moveTo(shape, 8) }
        growing.clear()

        repeat(minOf(PER_TICK, waiting.size)) {
            val part = waiting.removeFirst()
            val display = stage.spawnDisplay(BlockDisplay::class.java, part.yaw) {
                it.block = part.block
                it.transformation = flat(part.shape)
            }
            if (part.piece == null || part.piece.isAt(position)) growing += display to part.shape
            if (part.piece != null && (part.piece.from != Int.MIN_VALUE || part.piece.to != Int.MAX_VALUE)) {
                moving += Triple(display, part.piece, part.shape)
            }
        }
    }

    // blocks that were placed or broken during the fight
    fun update(position: Double) = moving.forEach { (display, piece, shape) ->
        display.moveTo(if (piece.isAt(position)) shape else flat(shape), 3)
    }

    private fun Piece.isAt(position: Double) = position >= from && position < to

    // tall grass in front of the fight hides it
    private fun isInTheWay(piece: Piece) = piece.block is Bisected && !piece.block.material.isCollidable && stage.isInFront(piece)

    // no size at all, in the middle of where the block will be
    private fun flat(shape: Transformation) =
        transform(Vector3f(shape.scale).mul(0.5f).rotate(shape.leftRotation).add(shape.translation), Vector3f(), shape.leftRotation)

    private fun shape(piece: Piece): Transformation {
        val height = if (piece.block.isFluid()) 0.88f else piece.height.toFloat()
        return transform(
            Vector3f(piece.x, piece.y, piece.z).mul(stage.scale).add(0f, FLOOR, 0f),
            Vector3f(piece.width.toFloat(), height, piece.depth.toFloat()).mul(stage.scale * OVERLAP)
        )
    }

    // a display can't show fluids
    private fun look(block: BlockData) = when (block.material) {
        Material.WATER -> Material.BLUE_STAINED_GLASS.createBlockData()
        Material.LAVA -> Material.SHROOMLIGHT.createBlockData()
        else -> block
    }

    private fun ring(): List<Part> {
        val settings = stage.settings
        val inside = stage.radius + 0.02f
        val yaw = stage.location.yaw

        fun wall(block: BlockData, start: Float, thickness: Float, bottom: Float, height: Float) = (0 until SEGMENTS).map {
            val turn = Quaternionf().rotationY((it * 2 * PI / SEGMENTS).toFloat())
            val length = 2 * (start + thickness) * tan(PI / SEGMENTS).toFloat()
            Part(block, transform(Vector3f(-length / 2, bottom, start).rotate(turn), Vector3f(length, height, thickness), turn), yaw)
        }

        // stretched blocks turned around the middle make a disc, each a bit lower so they don't flicker
        val floor = (0 until FLOOR_PIECES).map {
            val turn = Quaternionf().rotationY((it * PI / FLOOR_PIECES).toFloat())
            val depth = 2 * inside * tan(PI / FLOOR_PIECES / 2).toFloat()
            Part(settings.base, transform(Vector3f(-inside, 0f, -depth / 2).rotate(turn), Vector3f(2 * inside, FLOOR - it * 0.002f, depth), turn), yaw)
        }
        return floor + wall(settings.base, inside, 0.14f, 0f, RIM) + wall(settings.trim, inside + 0.03f, 0.08f, RIM, 0.02f)
    }

    companion object {
        const val FLOOR = 0.04f
        const val RIM = 0.26f
    }
}
