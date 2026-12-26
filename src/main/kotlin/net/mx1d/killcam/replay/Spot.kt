package net.mx1d.killcam.replay

import org.bukkit.Location
import org.bukkit.Tag
import org.bukkit.entity.Player
import org.bukkit.util.Vector
import kotlin.math.ceil

// where a replay stands, the location looks at whoever watches it
class Spot(val location: Location, val scale: Float) {

    companion object {
        // in front of the player, or wherever around them is the most room
        fun near(player: Player, radius: Int, scale: Float): Spot {
            val turns = listOf(0f, 45f, -45f, 90f, -90f, 135f, -135f, 180f)
            val spots = listOf(scale, scale * 0.6f).flatMap { size -> turns.map { inFrontOf(player, it, radius, size) } }
            return spots.firstOrNull { it.blocked(radius) == 0 } ?: spots.minBy { it.blocked(radius) }
        }

        private fun inFrontOf(player: Player, turn: Float, radius: Int, scale: Float): Spot {
            val location = player.location.apply {
                yaw += turn
                pitch = 0f
            }
            location.add(location.direction.multiply(radius * scale + 1.9)).add(0.0, 0.1, 0.0)
            location.yaw += 180
            return Spot(location, scale)
        }
    }

    // counts the blocks the model would be stuck in
    private fun blocked(radius: Int): Int {
        val reach = ceil(radius * scale).toInt()
        var count = 0
        for (x in -reach..reach) for (y in 0..1) for (z in -reach..reach) {
            val at = location.clone().add(Vector(x, y, z)).add(0.0, 0.2, 0.0)
            // a plate wouldn't come up again under a figure
            if (!at.isChunkLoaded || !at.block.isPassable || Tag.PRESSURE_PLATES.isTagged(at.block.type)) count++
        }
        return count
    }
}
