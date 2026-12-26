package net.mx1d.killcam.managers

import net.mx1d.killcam.Killcam
import net.mx1d.killcam.recording.Death
import org.bukkit.entity.Player
import java.util.UUID

// the last deaths of every player, newest first. they are gone after a restart
class DeathManager(private val plugin: Killcam) {
    private val deaths = mutableListOf<Death>()

    // died, but hasn't seen it yet
    private val unseen = mutableSetOf<UUID>()

    // what the tables show
    val latest get() = deaths.firstNotNullOfOrNull { it.forEveryone }

    fun of(player: UUID) = deaths.filter { it.victim == player }

    fun find(name: String) = deaths.filter { it.victimName.equals(name, ignoreCase = true) }

    fun names() = deaths.map { it.victimName }.distinct()

    fun add(death: Death) {
        deaths.add(0, death)
        of(death.victim).drop(plugin.settings.deathsPerPlayer).forEach { deaths.remove(it) }
        while (deaths.size > plugin.settings.deathsTotal) deaths.removeLast()

        val player = plugin.server.getPlayer(death.victim) ?: return
        unseen += death.victim
        // with instant respawn the player is back before the replay is ready
        showUnseen(player)
    }

    fun showUnseen(player: Player) {
        if (player.isDead || !unseen.remove(player.uniqueId)) return
        if (!plugin.settings.onRespawn || !player.hasPermission("killcam.watch")) return
        val death = of(player.uniqueId).firstOrNull() ?: return
        if (plugin.replays.watch(player, death)) plugin.messages.send(player, "hint")
    }

    fun forget(player: Player) {
        unseen -= player.uniqueId
    }
}
