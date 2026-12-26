package net.mx1d.killcam.recording

import java.util.UUID

class Blast(val tick: Int, val world: UUID, val x: Double, val y: Double, val z: Double)

// everything a replay needs, nothing in here points back into the world
class Death(
    val victim: UUID,
    val victimName: String,
    val killer: UUID?,
    val killerName: String?,
    val time: Long,
    val tick: Int,
    val firstTick: Int,
    val lastTick: Int,
    val area: Area,
    val tracks: List<Track>,
    val shots: List<Shot>,
    val blasts: List<Blast>,
    val pieces: List<Piece>,
    private val isKillerPublic: Boolean
) {
    // for tables and placed replays, without anybody who was vanished. nothing at all if that was the victim
    val forEveryone: Death? by lazy {
        val open = tracks.map { track -> track.cut(firstTick, lastTick) { _, frame -> frame.isPublic } }
        if (open.first().frames().size < tracks.first().frames().size) return@lazy null
        Death(
            victim, victimName, killer.takeIf { isKillerPublic }, killerName.takeIf { isKillerPublic }, time, tick, firstTick, lastTick, area,
            open.filter { it.frames().isNotEmpty() }, shots.mapNotNull { shot -> shot.onlySeen { _, point -> point.isPublic } }, blasts, pieces, isKillerPublic
        )
    }
}
