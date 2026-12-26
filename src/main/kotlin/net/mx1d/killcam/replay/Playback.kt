package net.mx1d.killcam.replay

private const val SLOW = 0.25
private const val FINAL_BLOW = 0.35
private const val REWIND = -1.5

// how long a repeating replay rests at the end
private const val REST = 40

// where a replay is and how fast it moves, one call to advance per server tick
class Playback(private val first: Int, private val death: Int, private val last: Int, private val slowFinalBlow: Boolean, private val repeat: Boolean) {
    var position = first.toDouble()
        private set
    var playing = true
        private set
    var rewinding = false
        private set
    var slow = false
    private var rested = 0
    private var started = false

    val finished get() = position >= last
    val progress get() = if (last == first) 1f else ((position - first) / (last - first)).toFloat()

    private val speed: Double
        get() = when {
            !playing -> 0.0
            rewinding -> REWIND
            slow -> SLOW
            slowFinalBlow && position > death - 8 && position < death + 6 -> FINAL_BLOW
            else -> 1.0
        }

    // returns the recorded ticks that were passed, those have events that need to be shown
    fun advance(): IntRange {
        if (finished && playing && !rewinding) {
            if (!repeat || ++rested < REST) return IntRange.EMPTY
            restart()
        }
        if (!started) {
            started = true
            return first..first
        }
        val before = position
        position = (position + speed).coerceIn(first.toDouble(), last.toDouble())
        // at the start there is nothing left to rewind, so it plays again
        if (rewinding && position <= first) rewinding = false
        return if (position > before) before.toInt() + 1..position.toInt() else IntRange.EMPTY
    }

    fun toggle() {
        when {
            rewinding -> rewinding = false
            finished -> restart()
            else -> playing = !playing
        }
    }

    private fun restart() {
        position = first.toDouble()
        rested = 0
        started = false
    }

    fun rewind() {
        rewinding = !rewinding
        playing = true
    }
}
