package net.mx1d.killcam.recording

import org.bukkit.Location
import org.bukkit.entity.AbstractCubeMob
import org.bukkit.entity.Ageable
import org.bukkit.entity.Creeper
import org.bukkit.entity.LivingEntity

// only what a mob looks like. a full copy would also bring a lit fuse, riders or a leash along
class Mob(mob: LivingEntity) {
    private val type = mob.type.entityClass
    private val baby = (mob as? Ageable)?.isAdult == false
    private val size = (mob as? AbstractCubeMob)?.size
    private val powered = (mob as? Creeper)?.isPowered == true

    fun create(location: Location): LivingEntity? {
        val copy = try {
            type?.let { location.world.createEntity(location, it) } as? LivingEntity
        } catch (_: IllegalArgumentException) {
            // monsters don't exist in a peaceful world
            null
        }
        if (copy is Ageable) if (baby) copy.setBaby() else copy.setAdult()
        if (copy is AbstractCubeMob && size != null) copy.size = size
        if (copy is Creeper) copy.isPowered = powered
        return copy
    }
}
