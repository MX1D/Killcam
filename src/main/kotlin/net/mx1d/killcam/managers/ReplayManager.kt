package net.mx1d.killcam.managers

import net.mx1d.killcam.Killcam
import net.mx1d.killcam.recording.Death
import net.mx1d.killcam.replay.Spot
import net.mx1d.killcam.replay.Stage
import org.bukkit.Chunk
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import java.util.UUID
import java.util.logging.Level

class ReplayManager(private val plugin: Killcam) {
    private val running = mutableListOf<Stage>()

    // which replay an entity belongs to
    val stages = mutableMapOf<UUID, Stage>()

    fun of(entity: Entity): Stage? = stages[entity.uniqueId]

    // only this player sees it, and it starts over when they already have one
    fun watch(player: Player, death: Death): Boolean {
        stopWatching(player)
        return start(death, Spot.near(player, death.area.radius, plugin.settings.scale), player, player.uniqueId, false) != null
    }

    fun place(death: Death, location: Location, scale: Float, owner: UUID?): Stage? = start(death, Spot(location, scale), null, owner, true)

    private fun start(death: Death, spot: Spot, viewer: Player?, owner: UUID?, repeat: Boolean): Stage? {
        if (running.size >= plugin.settings.maxRunning) return null
        return Stage(plugin, death, spot, viewer, owner, repeat).also { running += it }
    }

    fun tick() {
        if (running.isEmpty()) return
        running.toList().forEach { stage ->
            val viewer = stage.viewer
            if (viewer != null && !isClose(viewer, stage)) stage.close()
            try {
                stage.tick()
            } catch (e: RuntimeException) {
                // one broken replay must not stop the others
                plugin.logger.log(Level.WARNING, "The replay of ${stage.death.victimName} failed and was removed", e)
                stage.remove()
            }
        }
        running.removeIf { it.closed }
    }

    // never closer than the spot where the player got it
    private fun isClose(viewer: Player, stage: Stage) = viewer.world == stage.world &&
        viewer.location.distance(stage.location) <= maxOf(plugin.settings.leaveDistance, stage.radius + 4.0)

    fun stopWatching(player: Player) = stop { it.viewer == player }

    // the private replay of a player and the ones they placed
    fun stopAll(player: Player): Boolean {
        val own = running.filter { it.owner == player.uniqueId }
        own.forEach { it.close() }
        return own.isNotEmpty()
    }

    fun chunkUnloaded(chunk: Chunk) = stop { it.world == chunk.world && it.touches(chunk.x, chunk.z) }

    fun worldUnloaded(world: World) = stop { it.world == world }

    fun shutdown() = stop { true }

    private fun stop(which: (Stage) -> Boolean) = running.filter(which).forEach {
        it.remove()
        running -= it
    }
}
