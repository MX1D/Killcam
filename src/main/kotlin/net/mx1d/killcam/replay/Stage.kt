package net.mx1d.killcam.replay

import net.kyori.adventure.text.Component
import net.mx1d.killcam.Killcam
import net.mx1d.killcam.recording.Death
import net.mx1d.killcam.recording.Frame
import net.mx1d.killcam.recording.Piece
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.block.data.type.Light
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.Interaction
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.entity.TextDisplay
import org.joml.Vector3f
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.floor

private const val AUDIENCE_RANGE = 32.0

// one running replay with all its entities. private when there is a viewer, everybody can see it otherwise
class Stage(
    private val plugin: Killcam,
    val death: Death,
    spot: Spot,
    val viewer: Player?,
    val owner: UUID?,
    repeat: Boolean
) {
    val settings = plugin.settings
    val location: Location = spot.location
    val world get() = location.world
    val scale = spot.scale
    val radius = (death.area.radius + 0.5f) * scale
    val modelYaw = turnToFront()
    val popups = Popups(this)

    var closed = false
        private set
    private var closing = -1
    private var idle = 0
    private var age = 0

    private val entities = linkedSetOf<Entity>()
    private val lit = mutableSetOf<Player>()
    private val playback = Playback(death.firstTick, death.tick, death.lastTick, settings.slowFinalBlow, repeat)
    private val model = Model(this)
    private val figures = death.tracks.map { Figure(this, it) }
    private val trails = death.shots.map { Trail(this, it) }
    private val marker = Marker(this)
    private val controls = Controls(this, playback)

    val entityCount get() = entities.size

    init {
        spawnDisplay(TextDisplay::class.java, 0f, location.clone().add(0.0, maxOf(1.5, death.area.height * scale + 0.7), 0.0)) {
            it.billboard = Display.Billboard.VERTICAL
            it.backgroundColor = Color.fromARGB(0)
            it.isShadowed = true
            it.text(title())
        }
    }

    fun tick() {
        if (closing >= 0) {
            if (closing-- == 0) remove()
            return
        }
        if (age++ % 20 == 0) light()

        model.build(playback.position)
        if (!model.ready) return

        val passed = playback.advance()
        val position = playback.position
        model.update(position)
        figures.forEach { it.update(position) }
        passed.forEach { tick -> figures.forEach { it.show(tick) } }
        trails.forEach { it.update(position) }
        death.blasts.filter { it.tick in passed }.forEach { explode(it.x, it.y, it.z) }
        marker.update(position)
        popups.tick()
        controls.update()

        idle = if (playback.finished || !playback.playing) idle + 1 else 0
        if (viewer != null && idle >= settings.closeAfter) close()
    }

    fun press(hitbox: Entity) = controls.press(hitbox)

    // everything shrinks before it goes away
    fun close() {
        if (closing >= 0) return
        closing = 6
        figures.forEach { it.remove() }
        entities.filterIsInstance<Display>().forEach {
            it.moveTo(transform(it.transformation.translation, Vector3f(), it.transformation.leftRotation), 5)
        }
    }

    fun remove() {
        closed = true
        entities.forEach {
            plugin.replays.stages.remove(it.uniqueId)
            it.remove()
        }
        entities.clear()
        darken(lit.toSet())
    }

    fun remove(entity: Entity) {
        plugin.replays.stages.remove(entity.uniqueId)
        entities.remove(entity)
        entity.remove()
    }

    fun <T : Display> spawnDisplay(type: Class<T>, yaw: Float, at: Location = location, configure: (T) -> Unit): T =
        spawnEntity(type, at.clone().apply { this.yaw = yaw }) {
            it.brightness = Display.Brightness(15, 15)
            it.viewRange = 0.6f
            configure(it)
        }

    fun <T : Entity> spawnEntity(type: Class<T>, at: Location, configure: (T) -> Unit): T {
        val entity = world.createEntity(at, type)
        configure(entity)
        add(entity, at)
        return entity
    }

    // never saved with the chunk, so nothing is left even when the server crashes
    fun add(entity: Entity, at: Location): Boolean {
        entity.isPersistent = false
        entity.isVisibleByDefault = viewer == null
        entities += entity
        plugin.replays.stages[entity.uniqueId] = this
        if (!entity.spawnAt(at)) {
            remove(entity)
            return false
        }
        viewer?.showEntity(plugin, entity)
        return true
    }

    // a point of the recorded world inside the model, before the model is turned
    fun local(x: Double, y: Double, z: Double): Vector3f = Vector3f(
        (x - death.area.x - 0.5).toFloat(), (y - death.area.minY).toFloat(), (z - death.area.z - 0.5).toFloat()
    ).mul(scale).add(0f, Model.FLOOR, 0f)

    fun world(local: Vector3f): Location = turned(local, modelYaw)

    fun inFront(x: Float, y: Float, z: Float): Location = turned(Vector3f(x, y, z), location.yaw)

    fun place(x: Double, y: Double, z: Double) = world(local(x, y, z))

    fun place(frame: Frame) = place(frame.x, frame.y, frame.z)

    fun isInside(x: Double, y: Double, z: Double): Boolean {
        val area = death.area
        return y > area.minY && y < area.maxY + 4 && area.isInside(floor(x).toInt() - area.x, floor(z).toInt() - area.z)
    }

    fun isInside(frame: Frame) = isInside(frame.x, frame.y, frame.z)

    fun sound(at: Location, sound: Sound, volume: Float, pitch: Float) = audience().forEach { it.playSound(at, sound, volume, pitch) }

    // chunks are only unloaded one by one, a replay can stand on several
    fun touches(chunkX: Int, chunkZ: Int): Boolean {
        val reach = radius + 1
        return chunkX in (floor(location.x - reach).toInt() shr 4)..(floor(location.x + reach).toInt() shr 4) &&
            chunkZ in (floor(location.z - reach).toInt() shr 4)..(floor(location.z + reach).toInt() shr 4)
    }

    private fun audience(): Collection<Player> = if (viewer != null) listOf(viewer) else location.getNearbyPlayers(AUDIENCE_RANGE)

    private fun turned(local: Vector3f, yaw: Float): Location {
        val turned = Vector3f(local).rotateY(Math.toRadians(-yaw.toDouble()).toFloat())
        return location.clone().add(turned.x.toDouble(), turned.y.toDouble(), turned.z.toDouble()).apply { this.yaw = 0f }
    }

    private fun title(): Component =
        if (death.killerName == null) plugin.messages.get("title_alone", "victim" to death.victimName)
        else plugin.messages.get("title", "victim" to death.victimName, "killer" to death.killerName)

    // the size of the particle depends on its speed
    private fun explode(x: Double, y: Double, z: Double) {
        if (!isInside(x, y, z)) return
        val at = place(x, y, z)
        audience().forEach { it.spawnParticle(Particle.EXPLOSION, at, 0, 1.5, 0.0, 0.0, 1.0) }
        sound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.3f, 1.6f)
    }

    // displays have their own brightness, figures don't. a light only the audience knows about keeps them visible at night
    private fun light() {
        val block = lamp()
        if (!block.type.isAir) return
        val light = (Material.LIGHT.createBlockData() as Light).apply { level = maximumLevel }
        val audience = audience().toSet()
        darken(lit - audience)
        audience.filter { lit.add(it) }.forEach { it.sendBlockChange(block.location, light) }
    }

    private fun darken(players: Set<Player>) {
        val block = lamp()
        players.filter { it.isOnline && it.world == world }.forEach { it.sendBlockChange(block.location, block.blockData) }
        lit -= players
    }

    private fun lamp() = location.clone().add(0.0, 1.0, 0.0).block

    // both players next to each other instead of behind each other, from the side with the lower terrain
    private fun turnToFront(): Float {
        val victim = death.tracks.first().at(death.tick) ?: return location.yaw
        val killer = death.tracks.find { it.uuid == death.killer }?.let { it.at(death.tick) ?: it.frames().lastOrNull() } ?: return location.yaw
        val fight = Math.toDegrees(atan2(victim.x - killer.x, killer.z - victim.z)).toFloat()
        val side = location.yaw - 90 - fight
        return listOf(side, side + 180).minBy { heightInFront(it) }
    }

    private fun heightInFront(modelYaw: Float) =
        death.pieces.filter { towardsFront(Vector3f(it.x, 0f, it.z), modelYaw) > death.area.radius / 3f }.sumOf { (it.y + it.height).toDouble() }

    // how far a point is from the middle, seen by whoever stands in front
    private fun towardsFront(point: Vector3f, modelYaw: Float) = point.rotateY(Math.toRadians((location.yaw - modelYaw).toDouble()).toFloat()).z

    fun isInFront(piece: Piece): Boolean {
        val victim = death.tracks.first().at(death.tick) ?: return false
        return towardsFront(local(victim.x, 0.0, victim.z), modelYaw) < towardsFront(Vector3f(piece.x, 0f, piece.z).mul(scale), modelYaw)
    }
}
