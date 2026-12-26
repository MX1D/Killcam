package net.mx1d.killcam.listeners

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent
import io.papermc.paper.block.bed.BedEnterProblem
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent
import net.mx1d.killcam.Killcam
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Monster
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockCanBuildEvent
import org.bukkit.event.block.BlockDispenseArmorEvent
import org.bukkit.event.block.EntityBlockFormEvent
import org.bukkit.event.entity.CreatureSpawnEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityCombustEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityDropItemEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.entity.EntityInteractEvent
import org.bukkit.event.entity.EntityPortalEvent
import org.bukkit.event.entity.EntityTargetEvent
import org.bukkit.event.entity.EntityTransformEvent
import org.bukkit.event.entity.ExplosionPrimeEvent
import org.bukkit.event.entity.ProjectileHitEvent
import org.bukkit.event.player.PlayerBedEnterEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.world.ChunkUnloadEvent
import org.bukkit.event.world.GenericGameEvent
import org.bukkit.event.world.WorldUnloadEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.util.BoundingBox

class ReplayListener(private val plugin: Killcam) : Listener {

    @EventHandler
    fun onRespawn(event: PlayerPostRespawnEvent) = plugin.deaths.showUnseen(event.player)

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        plugin.replays.stopWatching(event.player)
        plugin.deaths.forget(event.player)
    }

    @EventHandler
    fun onChunkUnload(event: ChunkUnloadEvent) = plugin.replays.chunkUnloaded(event.chunk)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onWorldUnload(event: WorldUnloadEvent) = plugin.replays.worldUnloaded(event.world)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onInteract(event: PlayerInteractEntityEvent) {
        press(event.player, event.rightClicked, event, event.hand == EquipmentSlot.HAND)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onAttack(event: PrePlayerAttackEntityEvent) = press(event.player, event.attacked, event, true)

    private fun press(player: Player, entity: Entity, event: Cancellable, first: Boolean) {
        val stage = plugin.replays.of(entity) ?: return
        event.isCancelled = true
        if (first && (stage.owner == player.uniqueId || player.hasPermission("killcam.others"))) stage.press(entity)
    }

    // creative players can hurt invulnerable entities too, and some mobs hurt whoever touches them
    @EventHandler(priority = EventPriority.LOWEST)
    fun onDamage(event: EntityDamageEvent) {
        if (isFigure(event.entity) || isFigure(event.damageSource.causingEntity)) event.isCancelled = true
    }

    // even without their AI some mobs change the world around them: they burn, blow up, leave snow, lay eggs or turn into others
    @EventHandler(priority = EventPriority.LOWEST)
    fun onCombust(event: EntityCombustEvent) = stop(event.entity, event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPrime(event: ExplosionPrimeEvent) = stop(event.entity, event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onExplode(event: EntityExplodeEvent) = stop(event.entity, event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onBlockForm(event: EntityBlockFormEvent) = stop(event.entity, event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onBlockChange(event: EntityChangeBlockEvent) = stop(event.entity, event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onDrop(event: EntityDropItemEvent) = stop(event.entity, event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onTransform(event: EntityTransformEvent) = stop(event.entity, event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPortal(event: EntityPortalEvent) = stop(event.entity, event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPressurePlate(event: EntityInteractEvent) = stop(event.entity, event)

    // the armour would be gone together with the figure
    @EventHandler(priority = EventPriority.LOWEST)
    fun onDispenseArmor(event: BlockDispenseArmorEvent) = stop(event.targetEntity, event)

    // sculk sensors
    @EventHandler(priority = EventPriority.LOWEST)
    fun onGameEvent(event: GenericGameEvent) = stop(event.entity, event)

    // a small zombie next to the bed is no reason to stay awake
    @EventHandler(priority = EventPriority.LOWEST)
    fun onBedEnter(event: PlayerBedEnterEvent) {
        if (event.enterAction().problem() != BedEnterProblem.NOT_SAFE) return
        val monsters = event.bed.location.toCenterLocation().getNearbyEntitiesByType(Monster::class.java, 8.5, 5.5)
        if (monsters.isNotEmpty() && monsters.all(::isFigure)) event.setUseBed(Event.Result.ALLOW)
    }

    // figures would keep others from building there, even those who can't see them
    @EventHandler(priority = EventPriority.LOWEST)
    fun onCanBuild(event: BlockCanBuildEvent) {
        if (event.isBuildable || !event.block.canPlace(event.blockData)) return
        val entities = event.block.world.getNearbyEntities(BoundingBox.of(event.block)) { plugin.replays.of(it) == null || it is LivingEntity }
        if (entities.isNotEmpty() && entities.all(::isFigure)) event.isBuildable = true
    }

    // golems and wolves leave the small ones alone
    @EventHandler(priority = EventPriority.LOWEST)
    fun onTarget(event: EntityTargetEvent) = stop(event.target, event)

    private fun stop(entity: Entity?, event: Cancellable) {
        if (isFigure(entity)) event.isCancelled = true
    }

    // arrows fly through the figures
    @EventHandler(priority = EventPriority.LOWEST)
    fun onProjectileHit(event: ProjectileHitEvent) {
        if (isFigure(event.hitEntity)) event.isCancelled = true
    }

    // arena regions often don't allow mobs, the figures are none
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onSpawn(event: CreatureSpawnEvent) {
        if (isFigure(event.entity)) event.isCancelled = false
    }

    private fun isFigure(entity: Entity?) = entity != null && plugin.replays.of(entity) != null
}
