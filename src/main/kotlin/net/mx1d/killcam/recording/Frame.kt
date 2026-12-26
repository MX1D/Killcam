package net.mx1d.killcam.recording

import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Pose
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import java.util.UUID

private val SLOTS = listOf(
    EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
)

class Equipment(val items: Map<EquipmentSlot, ItemStack>) {

    companion object {
        // the same object is shared by every frame until something changes
        fun of(entity: LivingEntity, previous: Equipment?): Equipment? {
            val equipment = entity.equipment ?: return null
            if (previous != null && SLOTS.all { equipment.getItem(it) == previous.items[it] }) return previous
            return Equipment(SLOTS.associateWith { equipment.getItem(it).clone() })
        }
    }
}

// what somebody looked like at the end of a tick, and what happened to them during it
class Frame(
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float,
    val pitch: Float,
    val pose: Pose,
    val health: Float,
    val burning: Boolean,
    val invisible: Boolean,
    val using: EquipmentSlot?,
    val equipment: Equipment?,
    val swing: EquipmentSlot?,
    val damage: Float,
    // the others in the fight who could see them, somebody vanished must not show up in a replay
    val seenBy: Set<UUID>,
    // staff can see players who are vanished for everybody else
    val isPublic: Boolean
)
