package net.mx1d.killcam.listeners

import net.mx1d.killcam.Killcam
import org.bukkit.ExplosionResult
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.block.data.Waterlogged
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.block.BlockMultiPlaceEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.player.PlayerBucketEmptyEvent
import org.bukkit.event.player.PlayerBucketFillEvent

// blocks that change during a fight, so the model can show the terrain as it was at every moment
class BlockListener(private val plugin: Killcam) : Listener {
    private val recorder get() = plugin.recorder
    private val air = Material.AIR.createBlockData()

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlace(event: BlockPlaceEvent) {
        if (!recorder.isNear(event.block.location)) return
        // beds and doors are two blocks
        val replaced = (event as? BlockMultiPlaceEvent)?.replacedBlockStates ?: listOf(event.blockReplacedState)
        replaced.forEach { recorder.change(it.block, it.blockData, it.block.blockData) }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onBreak(event: BlockBreakEvent) = removed(listOf(event.block))

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onEntityExplode(event: EntityExplodeEvent) = exploded(event.location, event.blockList(), event.explosionResult)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onBlockExplode(event: BlockExplodeEvent) = exploded(event.block.location.toCenterLocation(), event.blockList(), event.explosionResult)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onEntityChange(event: EntityChangeBlockEvent) {
        if (recorder.isNear(event.block.location)) recorder.change(event.block, event.block.blockData, event.blockData)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onBucketEmpty(event: PlayerBucketEmptyEvent) {
        val fluid = when (event.bucket) {
            Material.LAVA_BUCKET -> Material.LAVA
            Material.POWDER_SNOW_BUCKET -> Material.POWDER_SNOW
            else -> Material.WATER
        }
        if (recorder.isNear(event.block.location)) recorder.change(event.block, event.block.blockData, waterlogged(event.block, true) ?: fluid.createBlockData())
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onBucketFill(event: PlayerBucketFillEvent) {
        if (recorder.isNear(event.block.location)) recorder.change(event.block, event.block.blockData, waterlogged(event.block, false) ?: air)
    }

    // a slab stays when only its water is taken
    private fun waterlogged(block: Block, isWaterlogged: Boolean) = (block.blockData as? Waterlogged)?.also { it.isWaterlogged = isWaterlogged }

    private fun exploded(location: Location, blocks: List<Block>, result: ExplosionResult) {
        // wind charges list blocks too, but only push doors and buttons
        if (!recorder.isNear(location) || result == ExplosionResult.TRIGGER_BLOCK) return
        recorder.blast(location)
        if (result == ExplosionResult.KEEP) return
        removed(blocks)
    }

    private fun removed(blocks: List<Block>) {
        val first = blocks.firstOrNull() ?: return
        if (recorder.isNear(first.location)) blocks.forEach { recorder.change(it, it.blockData, air) }
    }
}
