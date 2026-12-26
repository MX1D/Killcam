package net.mx1d.killcam

import net.mx1d.killcam.replay.Playback
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackTest {

    private fun Playback.advance(times: Int) = (1..times).flatMap { advance() }

    @Test
    fun `every recorded tick is passed once`() {
        val playback = Playback(100, 150, 180, slowFinalBlow = true, repeat = false)
        assertEquals((100..180).toList(), playback.advance(200))
        assertTrue(playback.finished)
        assertEquals(1f, playback.progress)
    }

    @Test
    fun `the final blow is slower`() {
        val normal = Playback(0, 50, 80, slowFinalBlow = false, repeat = false)
        val slow = Playback(0, 50, 80, slowFinalBlow = true, repeat = false)
        normal.advance(61)
        slow.advance(61)
        assertEquals(60.0, normal.position)
        assertTrue(slow.position < 60)
    }

    @Test
    fun `slow motion takes four times as long`() {
        val playback = Playback(0, 90, 100, slowFinalBlow = false, repeat = false)
        playback.slow = true
        assertEquals((0..10).toList(), playback.advance(41))
    }

    @Test
    fun `rewinding goes back to the start and plays again without events in between`() {
        val playback = Playback(0, 90, 100, slowFinalBlow = false, repeat = false)
        playback.advance(31)
        playback.rewind()
        assertTrue(playback.advance(20).isEmpty())
        assertEquals(0.0, playback.position)
        assertFalse(playback.rewinding)
        assertEquals(listOf(1), playback.advance(1))
    }

    @Test
    fun `pausing stops and a finished replay starts over`() {
        val playback = Playback(0, 90, 100, slowFinalBlow = false, repeat = false)
        playback.advance(11)
        playback.toggle()
        playback.advance(10)
        assertEquals(10.0, playback.position)
        playback.toggle()
        playback.advance(200)
        playback.toggle()
        assertEquals(0.0, playback.position)
        assertTrue(playback.playing)
    }

    @Test
    fun `a placed replay repeats on its own`() {
        val playback = Playback(0, 5, 10, slowFinalBlow = false, repeat = true)
        playback.advance(11)
        assertTrue(playback.advance(39).isEmpty())
        assertEquals(listOf(0), playback.advance(1))
        assertEquals(listOf(1), playback.advance(1))
    }
}
