package net.mx1d.killcam.replay

import net.mx1d.killcam.recording.Shot
import org.bukkit.Material
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.ItemDisplay
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI

// how many ticks a piece of the line stays visible
private const val FADE = 16
private const val WIDTH = 0.018f

// a projectile and the line it draws behind itself
class Trail(private val stage: Stage, private val shot: Shot) {
    private class Segment(val display: BlockDisplay, val shape: Transformation)

    // only the part inside the model
    private val path = shot.points.mapIndexed { i, point -> shot.firstTick + i to point }
        .filter { (_, point) -> stage.isInside(point.x, point.y, point.z) }
        .map { (tick, point) -> tick to stage.local(point.x, point.y, point.z) }

    // arrows and tridents are drawn from corner to corner on their icon
    private val pointed = shot.item.type.let { it == Material.TRIDENT || it.name.endsWith("ARROW") }
    private var head: ItemDisplay? = null
    private val segments = mutableMapOf<Int, Segment>()

    // displays are only spawned once the replay gets to them
    fun update(position: Double) {
        val start = path.firstOrNull()?.first ?: return
        val end = path.last().first
        // arrows stay where they landed
        val visible = position >= start && (position <= end + 1 || pointed && shot.landed)
        if (visible) fly(position) else head?.moveTo(hidden(place(position)), 1)

        // a piece only exists until it has faded, so a long fight doesn't fill up with them
        for (i in 0 until path.size - 1) {
            val age = position - path[i].first
            if (position < path[i + 1].first || age >= FADE) segments.remove(i)?.let { stage.remove(it.display) }
            else fade(segments.getOrPut(i) { spawn(path[i].second, path[i + 1].second) }, 1 - age.toFloat() / FADE)
        }
    }

    private fun spawn(from: Vector3f, to: Vector3f): Segment {
        val shape = line(from, to, WIDTH)
        return Segment(stage.spawnDisplay(BlockDisplay::class.java, stage.modelYaw) {
            it.block = Material.SEA_LANTERN.createBlockData()
            it.brightness = Display.Brightness(15, 15)
            it.transformation = shape
        }, shape)
    }

    private fun fade(segment: Segment, width: Float) {
        val shape = segment.shape
        segment.display.moveTo(transform(shape.translation, Vector3f(WIDTH * width, WIDTH * width, shape.scale.z), shape.leftRotation), 2)
    }

    private fun fly(position: Double) {
        val at = place(position)
        val i = path.indexOfLast { it.first <= position }.coerceIn(0, maxOf(0, path.size - 2))
        val way = if (path.size > 1) Vector3f(path[i + 1].second).sub(path[i].second) else Vector3f(0f, 0f, 1f)
        val shape = transform(at, Vector3f(stage.scale * if (pointed) 1f else 0.6f), if (pointed) along(way) else Quaternionf())

        val display = head ?: stage.spawnDisplay(ItemDisplay::class.java, stage.modelYaw) {
            it.setItemStack(shot.item)
            it.transformation = shape
            if (!pointed) it.billboard = Display.Billboard.CENTER
        }.also { head = it }
        display.moveTo(shape, 1)
    }

    private fun place(position: Double): Vector3f {
        val i = path.indexOfLast { it.first <= position }.coerceAtLeast(0)
        val next = path.getOrNull(i + 1) ?: return Vector3f(path[i].second)
        return Vector3f(path[i].second).lerp(next.second, (position - path[i].first).toFloat().coerceIn(0f, 1f))
    }

    private fun hidden(at: Vector3f) = transform(at, Vector3f())

    private fun along(way: Vector3f): Quaternionf {
        if (way.lengthSquared() < 1e-6f) return Quaternionf()
        return Quaternionf().rotationTo(Vector3f(1f, 0f, 0f), way).rotateZ((-PI / 4).toFloat())
    }
}
