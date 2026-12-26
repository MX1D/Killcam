package net.mx1d.killcam.replay

import org.bukkit.entity.Display
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f

fun transform(position: Vector3f, scale: Vector3f, rotation: Quaternionf = Quaternionf()) =
    Transformation(position, rotation, scale, Quaternionf())

// the client fills in the frames until the display looks like this
fun Display.moveTo(transformation: Transformation, ticks: Int) {
    if (this.transformation == transformation) return
    interpolationDelay = 0
    interpolationDuration = ticks
    this.transformation = transformation
}

// a thin line from one point to another, blocks are one wide and start at their corner
fun line(from: Vector3f, to: Vector3f, width: Float): Transformation {
    val way = Vector3f(to).sub(from)
    val rotation = if (way.lengthSquared() < 1e-6f) Quaternionf() else Quaternionf().rotationTo(Vector3f(0f, 0f, 1f), way)
    val corner = Vector3f(-width / 2, -width / 2, 0f).rotate(rotation)
    return transform(Vector3f(from).add(corner), Vector3f(width, width, way.length()), rotation)
}
