package net.mx1d.killcam.replay

import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.entity.TeleportFlag
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import net.mx1d.killcam.recording.Equipment
import net.mx1d.killcam.recording.Frame
import net.mx1d.killcam.recording.LEAD
import net.mx1d.killcam.recording.Track
import org.bukkit.Color
import org.bukkit.EntityEffect
import org.bukkit.Sound
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Display
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Mannequin
import org.bukkit.entity.TextDisplay
import org.bukkit.inventory.EquipmentSlot
import org.joml.Vector3f
import kotlin.math.ceil

// slightly bigger than the blocks around them, that makes them easier to follow
private const val SIZE = 1.15f

// how long somebody who isn't the victim stays on the ground
private const val BODY_TICKS = 25

// a small copy of somebody who was in the fight
class Figure(private val stage: Stage, private val track: Track) {
    private val isVictim = track.uuid == stage.death.victim && track.diedAt == stage.death.tick
    private val color: TextColor = when {
        isVictim -> NamedTextColor.WHITE
        track.uuid == stage.death.killer -> NamedTextColor.RED
        else -> NamedTextColor.GRAY
    }

    // with a new nick they don't stand around before their old self is gone
    private val lead = if (stage.death.tracks.any { it.uuid == track.uuid && it.firstTick < track.firstTick }) 0 else LEAD

    private var entity: LivingEntity? = null
    private var label: TextDisplay? = null
    private var lying = false

    // couldn't be spawned, there is no point in trying again every tick
    private var missing = false
    private var equipment: Equipment? = null
    private var using: EquipmentSlot? = null

    fun update(position: Double) {
        val diedAt = track.diedAt
        val dead = diedAt != null && position >= diedAt
        val gone = position < track.firstTick - lead || position > track.lastTick + (if (diedAt == null) 1 else if (isVictim) 1000 else BODY_TICKS)
        val frame = track.at(position.toInt().coerceIn(track.firstTick, track.lastTick))

        if (missing || gone || frame == null || !stage.isInside(frame)) return remove()
        // somebody who got up again after a rewind is a new entity, the client can't undo a death
        if (lying && !dead) remove()

        val next = track.at(position.toInt() + 1)?.takeIf { frame.isCloseTo(it) } ?: frame
        // other plugins can remove mobs, the label has to go too
        if (entity?.isValid == false) remove()
        val entity = entity ?: spawn(frame)
        if (entity == null) {
            missing = true
            return
        }
        move(entity, frame, next, (position - position.toInt()).toFloat())
        dress(entity, frame, dead)
        if (dead && !lying) {
            lying = true
            entity.playEffect(EntityEffect.DEATH)
        }
    }

    // something that happened in a tick that was just passed
    fun show(tick: Int) {
        val frame = track.at(tick) ?: return
        val entity = entity ?: return
        frame.swing?.let { entity.swingHand(it) }
        if (frame.damage > 0) {
            entity.playHurtAnimation(0f)
            val at = stage.place(frame)
            stage.sound(at, if (tick == track.diedAt) Sound.ENTITY_PLAYER_DEATH else Sound.ENTITY_PLAYER_HURT, 0.5f, 1.4f)
            if (!frame.invisible) stage.popups.show(at.add(0.0, entity.height + 0.12, 0.0), frame.damage)
        }
    }

    fun remove() {
        entity?.let { stage.remove(it) }
        label?.let { stage.remove(it) }
        entity = null
        label = null
        equipment = null
        using = null
        lying = false
    }

    private fun move(entity: LivingEntity, frame: Frame, next: Frame, part: Float) {
        val location = stage.place(
            frame.x + (next.x - frame.x) * part, frame.y + (next.y - frame.y) * part, frame.z + (next.z - frame.z) * part
        )
        // the short way around, yaw jumps from 180 to -180
        val turn = ((next.yaw - frame.yaw) % 360 + 540) % 360 - 180
        location.yaw = frame.yaw + turn * part + stage.modelYaw
        location.pitch = frame.pitch + (next.pitch - frame.pitch) * part
        entity.teleport(location, TeleportFlag.EntityState.RETAIN_PASSENGERS)
    }

    private fun dress(entity: LivingEntity, frame: Frame, dead: Boolean) {
        if (frame.equipment !== equipment) {
            equipment = frame.equipment
            frame.equipment?.items?.forEach { (slot, item) ->
                // without it nothing happens when a figure is done eating
                entity.equipment?.setItem(slot, item.clone().apply { unsetData(DataComponentTypes.FOOD) }, true)
            }
        }
        if (entity is Mannequin && entity.pose != frame.pose && frame.pose in Mannequin.validPoses()) entity.setPose(frame.pose, true)
        if (entity.isVisualFire != frame.burning) entity.isVisualFire = frame.burning
        if (entity.isInvisible != frame.invisible) entity.isInvisible = frame.invisible

        if (frame.using != using) {
            using = frame.using
            entity.clearActiveItem()
            frame.using?.let { entity.startUsingItem(it) }
        }
        // always at the start, a figure must not finish its food or do anything else with its item
        if (using != null && entity.hasActiveItem()) entity.activeItemRemainingTime = entity.activeItem.getMaxItemUseDuration(entity)

        val health = if (dead) 0 else ceil(frame.health).toInt().coerceAtLeast(1)
        val text = when {
            // armour and items stay visible like in the game, the name doesn't
            frame.invisible -> Component.empty()
            else -> Component.text(track.name, color).append(Component.text("  $health❤", NamedTextColor.RED))
        }
        if (text != label?.text()) label?.text(text)
    }

    private fun spawn(frame: Frame): LivingEntity? {
        val location = stage.place(frame)
        val figure = if (track.mob == null) {
            stage.world.createEntity(location, Mannequin::class.java).also {
                track.profile?.let(it::setProfile)
                it.isImmovable = true
                it.description = null
            }
        } else {
            track.mob.create(location) ?: return null
        }
        figure.apply {
            setAI(false)
            setGravity(false)
            setNoPhysics(true)
            isSilent = true
            isInvisible = frame.invisible
            isInvulnerable = true
            isCollidable = false
            canPickupItems = false
            removeWhenFarAway = false
            getAttribute(Attribute.SCALE)?.baseValue = (stage.scale * SIZE).toDouble().coerceAtLeast(0.0625)
        }
        if (!stage.add(figure, location)) return null

        val label = stage.spawnDisplay(TextDisplay::class.java, 0f) {
            it.billboard = Display.Billboard.CENTER
            // two people in a fight stand close, on the same height their names would cover each other
            it.transformation = transform(Vector3f(0f, if (isVictim) 0.05f else 0.17f, 0f), Vector3f(0.45f))
            it.backgroundColor = Color.fromARGB(90, 0, 0, 0)
        }
        figure.addPassenger(label)
        this.label = label
        entity = figure
        return figure
    }

    // pearls and commands move somebody at once
    private fun Frame.isCloseTo(other: Frame) =
        (x - other.x) * (x - other.x) + (y - other.y) * (y - other.y) + (z - other.z) * (z - other.z) < 25
}
