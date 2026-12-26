package net.mx1d.killcam.recording

import io.papermc.paper.datacomponent.item.ResolvableProfile
import java.util.UUID

// one frame per tick without gaps, the oldest ones are dropped
class Track(val uuid: UUID, val name: String, val world: UUID, val profile: ResolvableProfile?, val mob: Mob?) {
    // empty where a copy leaves something out
    private val frames = ArrayDeque<Frame?>()
    var diedAt: Int? = null
    var firstTick = 0
        private set

    val lastTick get() = firstTick + frames.size - 1
    val last get() = frames.lastOrNull()
    val size get() = frames.size

    fun add(tick: Int, frame: Frame, limit: Int) {
        if (frames.isEmpty()) firstTick = tick
        // hits are handled between two ticks, so a tick can get a newer frame
        if (tick == lastTick) frames.removeLast()
        frames.addLast(frame)
        while (frames.size > limit) {
            frames.removeFirst()
            firstTick++
        }
    }

    fun frames(): List<Frame> = frames.filterNotNull()

    fun at(tick: Int): Frame? = frames.getOrNull(tick - firstTick)

    // a copy of these ticks with only what may be shown
    fun cut(from: Int, to: Int, isVisible: (Int, Frame) -> Boolean): Track {
        val copy = Track(uuid, name, world, profile, mob)
        copy.firstTick = maxOf(from, firstTick)
        for (tick in copy.firstTick..minOf(to, lastTick)) copy.frames.addLast(at(tick)?.takeIf { isVisible(tick, it) })
        copy.diedAt = diedAt?.takeIf { it <= to }
        return copy
    }

    fun seenBy(viewer: UUID, from: Int, to: Int) = cut(from, to) { _, frame -> uuid == viewer || viewer in frame.seenBy }
}
