package net.mx1d.killcam.listeners

import com.destroystokyo.paper.event.server.ServerTickEndEvent
import io.papermc.paper.event.player.PlayerArmSwingEvent
import net.mx1d.killcam.Killcam
import net.mx1d.killcam.recording.sees
import org.bukkit.damage.DamageType
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Mob
import org.bukkit.entity.Player
import org.bukkit.entity.Projectile
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityDeathEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.entity.ProjectileHitEvent
import org.bukkit.event.entity.ProjectileLaunchEvent

private const val AIM_DISTANCE = 64.0

class CombatListener(private val plugin: Killcam) : Listener {
    private val recorder get() = plugin.recorder

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onDamage(event: EntityDamageEvent) {
        val victim = event.entity as? LivingEntity ?: return
        // the causing entity is the shooter for arrows and the owner for tnt
        val attacker = event.damageSource.causingEntity as? LivingEntity
        if (attacker != null && attacker != victim && isFight(victim, attacker)) {
            recorder.track(victim)
            recorder.track(attacker)
        }
        recorder.damage(victim, event.finalDamage)
    }

    // hitting a mob is no fight until it hits back, or a mob grinder would be recorded all day
    private fun isFight(victim: LivingEntity, attacker: LivingEntity): Boolean = when {
        victim is Player && attacker is Player -> true
        !plugin.settings.mobs -> false
        victim is Player -> true
        else -> attacker is Player && recorder.isRecording(victim)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onLaunch(event: ProjectileLaunchEvent) {
        val shooter = event.entity.shooter as? LivingEntity ?: return
        if (shooter is Player) {
            // a single arrow can be the whole fight, so it already counts when it's fired at somebody
            shooter.world.players.filter { it != shooter && shooter.sees(it) && isAimedAt(event.entity, it) }.forEach {
                recorder.track(shooter)
                recorder.track(it)
            }
        } else {
            val target = (shooter as? Mob)?.target as? Player
            if (target != null && isFight(target, shooter)) {
                recorder.track(shooter)
                recorder.track(target)
            }
        }
        if (recorder.isRecording(shooter)) recorder.launch(event.entity)
    }

    private fun isAimedAt(projectile: Projectile, target: Player): Boolean {
        val way = target.location.subtract(projectile.location).toVector()
        // arrows are aimed above somebody who is far away
        return way.lengthSquared() in 1.0..AIM_DISTANCE * AIM_DISTANCE &&
            !projectile.velocity.isZero && way.setY(0).angle(projectile.velocity.setY(0)) < 0.2
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onProjectileHit(event: ProjectileHitEvent) {
        val location = event.entity.location
        event.hitEntity?.let {
            // along its way up to the target, not to the target itself: that could be somebody nobody sees
            val way = event.entity.velocity
            if (!way.isZero) location.add(way.normalize().multiply(it.boundingBox.center.subtract(location.toVector()).dot(way).coerceAtLeast(0.0)))
        }
        recorder.land(event.entity, location, event.hitBlock != null)
    }

    @EventHandler(ignoreCancelled = true)
    fun onSwing(event: PlayerArmSwingEvent) {
        recorder.swing(event.player, event.hand)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlayerDeath(event: PlayerDeathEvent) {
        val player = event.player
        val killer = (event.damageSource.causingEntity as? LivingEntity ?: player.killer)?.takeIf { it != player }
        val fellOut = event.damageSource.damageType == DamageType.OUT_OF_WORLD
        // not the one who lit the tnt or pushed them down
        val direct = event.damageSource.directEntity
        recorder.die(player, killer, direct == killer || direct is Projectile, fellOut) { plugin.deaths.add(it) }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onDeath(event: EntityDeathEvent) {
        if (event.entity !is Player) recorder.end(event.entity)
    }

    @EventHandler
    fun onTickEnd(event: ServerTickEndEvent) {
        recorder.tick()
    }
}
