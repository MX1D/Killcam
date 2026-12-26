package net.mx1d.killcam.recording

import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.PotionContents
import io.papermc.paper.datacomponent.item.ResolvableProfile
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.mx1d.killcam.Killcam
import org.bukkit.ChunkSnapshot
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.data.BlockData
import org.bukkit.entity.AbstractArrow
import org.bukkit.entity.Arrow
import org.bukkit.entity.Boss
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.entity.Projectile
import org.bukkit.entity.Shulker
import org.bukkit.entity.ThrowableProjectile
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private const val MAX_CHANGES = 4096
private const val MAX_SLOPE = 2
private const val MAX_HEIGHT = 12
private const val ROOF = 2
private const val FINAL_BLOW = 10
private const val MAX_SHOTS = 16
private const val MAX_BLASTS = 64

// everybody stands still this long before their first frame, or a kill with one hit would start with the body
const val LEAD = 20

// keeps the last seconds of everybody who is in a fight
class Recorder(private val plugin: Killcam) {

    private class Recording(val entity: LivingEntity, val name: String, val track: Track, var until: Int) {
        // some plugins write the health of a mob into its name
        val isRenamed get() = entity is Player && entity.name != name
        var swing: EquipmentSlot? = null
        var damage = 0f
    }

    private val settings get() = plugin.settings
    private val now get() = plugin.server.currentTick
    private val window get() = settings.ticksBefore + settings.ticksAfter + 1

    private val recordings = mutableMapOf<UUID, Recording>()
    private val flying = mutableMapOf<Projectile, Shot>()

    // still part of the last seconds, but over
    private val finished = mutableListOf<Track>()
    private val shots = mutableListOf<Shot>()
    private val blasts = mutableListOf<Blast>()
    private val changes = ArrayDeque<BlockChange>()

    // died, but the seconds after it are still being recorded
    private class Waiting(val uuid: UUID, val world: UUID, var lastTick: Int)

    private val waiting = mutableListOf<Waiting>()

    val isIdle get() = recordings.isEmpty() && finished.isEmpty()
    val frameCount get() = recordings.values.sumOf { it.track.size } + finished.sumOf { it.size }

    fun isRecording(entity: LivingEntity) = entity.uniqueId in recordings

    fun isNear(location: Location) = recordings.values.any {
        it.entity.world == location.world && it.entity.location.distanceSquared(location) < 32 * 32
    }

    // starts a recording or keeps it going
    fun track(entity: LivingEntity) {
        // copies of bosses come with their boss bars, and shulkers only sit on whole blocks
        if (entity.world.name in settings.disabledWorlds || entity is Boss || entity is Shulker) return
        val until = now + settings.combatTicks
        recordings[entity.uniqueId]?.let {
            it.until = until
            if (!it.isRenamed) return
            // somebody with a new nick is somebody else
            finished += it.track
        }
        val player = entity as? Player
        val track = Track(
            entity.uniqueId, plainName(entity), entity.world.uid,
            player?.let { ResolvableProfile.resolvableProfile(it.playerProfile) },
            if (player == null) Mob(entity) else null
        )
        // right away, a creeper is gone before the tick ends
        val recording = Recording(entity, entity.name, track, until)
        recordings[entity.uniqueId] = recording
        // the others need to know who sees them, their frame of this tick may be older
        val viewers = viewers()
        val ordinary = ordinary()
        (if (player != null) recordings.values else listOf(recording)).forEach { sample(it, now, viewers, ordinary) }
    }

    fun swing(player: Player, hand: EquipmentSlot) {
        recordings[player.uniqueId]?.swing = hand
    }

    fun damage(entity: LivingEntity, amount: Double) {
        recordings[entity.uniqueId]?.let { it.damage += amount.toFloat() }
    }

    fun launch(projectile: Projectile) {
        val item = when (projectile) {
            is AbstractArrow -> plainArrow(projectile)
            is ThrowableProjectile -> projectile.item.clone()
            else -> return
        }
        flying[projectile] = Shot(item, projectile.world.uid, now, point(projectile, projectile.location, viewers(), ordinary()))
    }

    // a flying arrow doesn't show its name or enchantments either
    private fun plainArrow(arrow: AbstractArrow) = ItemStack(arrow.itemStack.type).apply {
        (arrow as? Arrow)?.color?.let { setData(DataComponentTypes.POTION_CONTENTS, PotionContents.potionContents().customColor(it)) }
    }

    fun land(projectile: Projectile, location: Location, inBlock: Boolean) {
        flying[projectile]?.land(point(projectile, location, viewers(), ordinary()), inBlock)
    }

    fun blast(location: Location) {
        blasts += Blast(now, location.world.uid, location.x, location.y, location.z)
    }

    fun change(block: Block, before: BlockData, after: BlockData) {
        changes += BlockChange(now, block.world.uid, block.x, block.y, block.z, before, after)
        if (changes.size > MAX_CHANGES) changes.removeFirst()
    }

    // called at the end of every tick
    fun tick() {
        if (isIdle && flying.isEmpty()) return
        val tick = now

        val viewers = viewers()
        val ordinary = ordinary()
        flying.entries.removeIf { (projectile, shot) ->
            if (!shot.isOver && projectile.isValid) shot.add(point(projectile, projectile.location, viewers, ordinary))
            val over = shot.isOver || !projectile.isValid
            if (over) shots += shot
            over
        }

        waiting.filter { plugin.server.getPlayer(it.uuid)?.world?.uid == it.world }.forEach { it.lastTick = tick }

        // a new nick starts over
        recordings.values.filter { it.isRenamed }.forEach { track(it.entity) }
        recordings.values.removeIf {
            val over = tick > it.until || !it.entity.isValid || it.entity.world.uid != it.track.world
            if (over) finished += it.track else sample(it, tick, viewers, ordinary)
            over
        }

        val oldest = tick - window
        finished.removeIf { it.lastTick < oldest }
        shots.removeIf { it.lastTick < oldest }
        blasts.removeIf { it.tick < oldest }
        while (changes.isNotEmpty() && changes.first().tick < oldest) changes.removeFirst()
    }

    private fun sample(recording: Recording, tick: Int, viewers: List<Player>, ordinary: List<Player>, isDead: Boolean = false) {
        val entity = recording.entity
        val location = entity.location
        val last = recording.track.last
        val seenBy = seenBy(entity, viewers)
        val same = last?.takeIf { recording.track.lastTick == tick }
        recording.track.add(tick, Frame(
            location.x, location.y, location.z, location.yaw, location.pitch,
            entity.pose, entity.health.toFloat(), entity.fireTicks > 0, entity.isInvisible,
            if (entity.hasActiveItem()) entity.activeItemHand else null,
            Equipment.of(entity, last?.equipment),
            recording.swing ?: same?.swing, recording.damage + (same?.damage ?: 0f),
            if (seenBy == last?.seenBy) last.seenBy else seenBy,
            // arenas make somebody a spectator or hide them in the death event, that's not vanished
            if (isDead && last != null) last.isPublic else isPublic(entity, ordinary)
        ), window)
        recording.swing = null
        recording.damage = 0f
    }

    private fun point(projectile: Projectile, at: Location, viewers: List<Player>, ordinary: List<Player>) =
        Point(at.x, at.y, at.z, seenBy(projectile, viewers), isPublic(projectile, ordinary))

    private fun seenBy(entity: Entity, viewers: List<Player>): Set<UUID> = viewers.filter { it != entity && it.sees(entity) }.mapTo(mutableSetOf()) { it.uniqueId }

    // everybody who can get a replay of this moment. a respawn or a rejoin makes a new player object
    private fun viewers() = (recordings.values.filter { it.entity is Player }.map { it.track.uuid } + waiting.map { it.uuid }).mapNotNull { plugin.server.getPlayer(it) }

    // vanish plugins let staff see each other, so staff doesn't count
    private fun ordinary() = plugin.server.onlinePlayers.filter { !it.hasPermission("killcam.others") }

    // whether most of the others in the world could see them. not all, or one player who hides everybody else would empty the tables
    private fun isPublic(entity: Entity, ordinary: List<Player>): Boolean {
        // most vanish plugins set this
        if ((entity as? Player)?.gameMode == GameMode.SPECTATOR || entity.getMetadata("vanished").any { it.asBoolean() }) return false
        val others = ordinary.filter { it != entity && it.world == entity.world }
        // with nobody around to tell, staff could be vanished
        if (others.isEmpty()) return entity !is Player || entity in ordinary
        return others.count { it.canSee(entity) } * 2 > others.size
    }

    // a mob or another player that died during the fight
    fun end(entity: LivingEntity) {
        val recording = recordings.remove(entity.uniqueId) ?: return
        sample(recording, now, viewers(), ordinary(), true)
        recording.track.diedAt = now
        finished += recording.track
    }

    // the terrain is copied right away, the rest waits until the seconds after the death are recorded too
    fun die(player: Player, killer: LivingEntity?, wasHit: Boolean, fellOut: Boolean, done: (Death) -> Unit) {
        if (!isRecording(player)) return
        end(player)
        val victim = finished.last()
        val killer = killer?.takeIf { player.sees(it) }
        val isKillerPublic = killer != null && isPublic(killer, ordinary())
        val died = now
        // what came before the victim was recorded belongs to another fight
        val from = maxOf(died - settings.ticksBefore, victim.firstTick)

        val focus = if (fellOut) victim.beforeTheFall(from) else victim.last ?: return
        val (fight, walls) = areaAround(focus, victim, killer?.uniqueId?.takeIf { wasHit && isKillerPublic }, from, player.world)
        val chunks = snapshot(player.world, fight)
        val space = withGround(fight, chunks, player.world.minHeight)
        val roof = roofAbove(focus, chunks)
        val inside = if (roof == null) space else space.cutAt(roof - 1)
        // walls up to the ceiling would hide the fight from whoever stands next to the model
        val area = if (roof == null) space else inside.cutAt(walls)
        val environment = player.world.environment
        val time = System.currentTimeMillis()
        val killerName = killer?.let { plainName(it) }

        val waiting = Waiting(victim.uuid, victim.world, died).also { this.waiting += it }
        plugin.server.scheduler.runTaskLater(plugin, Runnable {
            this.waiting -= waiting
            val to = died + settings.ticksAfter
            // an arena can move them to another world right away
            val left = waiting.lastTick
            val tracks = (recordings.values.map { it.track } + finished + victim).distinct()
                .filter { it.world == victim.world && it.lastTick >= from && it.firstTick <= to }
                .map { it.seenBy(victim.uuid, from, to) }
                .sortedBy { if (it.diedAt == died && it.uuid == victim.uuid) 0 else if (it.uuid == killer?.uniqueId) 1 else 2 }
            val paths = (shots + flying.values).filter { it.world == victim.world && it.lastTick >= from && it.firstTick <= to }.map { it.copy() }
            val booms = blasts.filter { it.world == victim.world && it.tick in from..left }
            val moved = changes.filter { it.world == victim.world && it.tick in from..left }
            val limit = settings.maxBlocks

            plugin.server.scheduler.runTaskAsynchronously(plugin, Runnable {
                val steps = (from..died).mapNotNull { tick -> victim.at(tick)?.let { Step(tick, it.x, it.y, it.z) } }
                val air = Material.AIR.createBlockData()
                val terrain = Terrain(
                    inside, moved,
                    skyAt = { x, z -> chunks.at(x, z)?.let { it.getHighestBlockYAt(x and 15, z and 15) + 1 } ?: Int.MAX_VALUE },
                    fill = { surface, y -> filler(environment, surface, y).createBlockData() },
                    blockAt = { x, y, z -> chunks.at(x, z)?.getBlockData(x and 15, y, z and 15) ?: air },
                    cutAt = area.maxY
                )
                val pieces = terrain.build(limit, steps)
                // what goes on behind a wall or in a cave below is nobody's business. a hit always has somebody who gave it
                val seen = tracks.map { track ->
                    track.cut(from, to) { tick, frame -> track.uuid == victim.uuid || terrain.isSeen(tick, frame) || wasHit && track.uuid == killer?.uniqueId && tick in died - FINAL_BLOW..died }
                }.filter { it.uuid == victim.uuid || it.frames().isNotEmpty() }.take(settings.maxFigures)

                val death = Death(
                    victim.uuid, victim.name, killer?.uniqueId, killerName, time,
                    died, minOf(from, died - LEAD), to, area, seen,
                    paths.mapNotNull { path -> path.onlySeen { tick, point -> victim.uuid in point.seenBy && terrain.isSeen(tick, point.x, point.y, point.z) } }.takeLast(MAX_SHOTS),
                    booms.filter { terrain.isSeen(it.tick, it.x, it.y, it.z) || terrain.isSeen(it.tick, it.x, it.y + 1, it.z) }.takeLast(MAX_BLASTS),
                    pieces, isKillerPublic
                )
                if (plugin.isEnabled) plugin.server.scheduler.runTask(plugin, Runnable { done(death) })
            })
        }, settings.ticksAfter.toLong())
    }

    // falling out of the world is shown at the edge, not at the bottom of the void
    private fun Track.beforeTheFall(from: Int): Frame {
        val frames = cut(from, lastTick) { _, _ -> true }.frames()
        val top = frames.maxOf { it.y }
        return frames.last { it.y > top - 3 }
    }

    // only around who is in the replay for sure, the size would tell about somebody hidden
    private fun areaAround(focus: Frame, victim: Track, killer: UUID?, from: Int, world: World): Pair<Area, Int> {
        val radius = settings.radius
        fun near(frame: Frame) = abs(frame.x - focus.x) <= radius && abs(frame.z - focus.z) <= radius && abs(frame.y - focus.y) <= MAX_HEIGHT

        val own = victim.cut(from, now) { _, _ -> true }.frames().filter(::near)
        val other = (recordings.values.map { it.track } + finished).filter { it.uuid == killer && it.world == victim.world }
            .flatMap { it.seenBy(victim.uuid, maxOf(from, now - 60), now).frames() }.filter(::near)
        // the middle of the last three seconds, but never so far away that the death is at the edge
        val fight = own.takeLast(60) + other + focus
        fun middle(focus: Double, values: List<Double>) =
            floor(((values.min() + values.max()) / 2).coerceIn(focus - radius / 2, focus + radius / 2)).toInt()

        val feet = (own + other + focus).map { it.y }
        val area = Area(
            middle(focus.x, fight.map { it.x }),
            middle(focus.z, fight.map { it.z }),
            (floor(feet.min()).toInt() - 1).coerceIn(world.minHeight, world.maxHeight - 2),
            (ceil(feet.max()).toInt() + 2).coerceIn(world.minHeight + 1, world.maxHeight - 1),
            radius
        )
        // the walls end one block above the ground they mostly stood on, but nobody may stand on nothing. a whole height is never a jump
        val stood = feet.filter { it == floor(it) }.ifEmpty { listOf(focus.y) }.map { floor(it).toInt() }.sorted()
        return area to maxOf(stood[stood.size / 2], stood.last() - 1)
    }

    // on a slope the ground goes on below the fight, a few deep holes don't count
    private fun withGround(area: Area, chunks: Map<Pair<Int, Int>, ChunkSnapshot>, bottom: Int): Area {
        val lowest = maxOf(area.minY - MAX_SLOPE, bottom)
        val ground = mutableListOf<Int>()
        for (x in area.x - area.radius..area.x + area.radius) for (z in area.z - area.radius..area.z + area.radius) {
            if (!area.isInside(x - area.x, z - area.z)) continue
            val surface = chunks.at(x, z)?.getHighestBlockYAt(x and 15, z and 15) ?: continue
            if (surface >= lowest) ground += minOf(surface, area.minY)
        }
        val minY = ground.sorted().getOrNull(ground.size / 10) ?: area.minY
        return Area(area.x, area.z, minY, area.maxY, area.radius)
    }

    // a fight in a cave or a house is shown without what is above it
    private fun roofAbove(focus: Frame, chunks: Map<Pair<Int, Int>, ChunkSnapshot>): Int? {
        val x = floor(focus.x).toInt()
        val z = floor(focus.z).toInt()
        val top = chunks.at(x, z)?.getHighestBlockYAt(x and 15, z and 15) ?: return null
        fun isSolid(x: Int, y: Int, z: Int) = chunks.at(x, z)?.getBlockData(x and 15, y, z and 15)?.isOccluding == true

        return (floor(focus.y).toInt() + 2..minOf(floor(focus.y).toInt() + MAX_HEIGHT, top)).firstOrNull { y ->
            isSolid(x, y, z) && (-ROOF..ROOF).sumOf { dx -> (-ROOF..ROOF).count { dz -> isSolid(x + dx, y, z + dz) } } > (ROOF * 2 + 1) * (ROOF * 2 + 1) / 2
        }
    }

    private fun Area.cutAt(y: Int) = Area(x, z, minY, y.coerceIn(minY + 1, maxY), radius)

    // what a cut shows where nobody could look, never the real block
    private fun filler(environment: World.Environment, surface: Material?, y: Int) = when {
        surface == Material.GRASS_BLOCK || surface == Material.DIRT || surface == Material.PODZOL || surface == Material.MYCELIUM -> Material.DIRT
        surface == Material.SAND || surface == Material.RED_SAND -> surface
        environment == World.Environment.NETHER -> Material.NETHERRACK
        environment == World.Environment.THE_END -> Material.END_STONE
        y < 0 -> Material.DEEPSLATE
        else -> Material.STONE
    }

    private fun Map<Pair<Int, Int>, ChunkSnapshot>.at(x: Int, z: Int) = this[(x shr 4) to (z shr 4)]

    // some plugins put colour codes into names
    private fun plainName(entity: LivingEntity) =
        PlainTextComponentSerializer.plainText().serialize(LegacyComponentSerializer.legacySection().deserialize(entity.name))

    private fun snapshot(world: World, area: Area): Map<Pair<Int, Int>, ChunkSnapshot> {
        val chunks = mutableMapOf<Pair<Int, Int>, ChunkSnapshot>()
        for (x in (area.x - area.radius shr 4)..(area.x + area.radius shr 4)) {
            for (z in (area.z - area.radius shr 4)..(area.z + area.radius shr 4)) {
                if (world.isChunkLoaded(x, z)) chunks[x to z] = world.getChunkAt(x, z).getChunkSnapshot(true, false, false)
            }
        }
        return chunks
    }
}

fun Player.sees(entity: Entity) = world == entity.world && canSee(entity) && (entity as? Player)?.gameMode != GameMode.SPECTATOR
