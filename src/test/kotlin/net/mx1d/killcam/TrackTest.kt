package net.mx1d.killcam

import net.mx1d.killcam.recording.Frame
import net.mx1d.killcam.recording.Point
import net.mx1d.killcam.recording.Shot
import net.mx1d.killcam.recording.Track
import org.bukkit.Material
import org.bukkit.entity.Pose
import org.bukkit.inventory.ItemStack
import org.mockbukkit.mockbukkit.MockBukkit
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackTest {
    private val viewer = UUID.randomUUID()

    @BeforeTest
    fun setUp() {
        MockBukkit.mock()
    }

    @AfterTest
    fun tearDown() = MockBukkit.unmock()

    private fun frame(seenBy: Set<UUID> = emptySet()) =
        Frame(0.0, 0.0, 0.0, 0f, 0f, Pose.STANDING, 20f, false, false, null, null, null, 0f, seenBy, true)

    private fun track(frames: Int, seenBy: (Int) -> Set<UUID> = { emptySet() }) =
        Track(UUID.randomUUID(), "Killer", UUID.randomUUID(), null, null).apply {
            for (tick in 100 until 100 + frames) add(tick, frame(seenBy(tick)), 50)
        }

    @Test
    fun `only the last frames are kept`() {
        val track = track(80)
        assertEquals(130..179, track.firstTick..track.lastTick)
        assertNull(track.at(129))
    }

    @Test
    fun `a tick can get a newer frame`() {
        val track = track(10)
        val newer = frame()
        track.add(109, newer, 50)
        assertEquals(10, track.size)
        assertEquals(newer, track.at(109))
    }

    @Test
    fun `somebody who vanishes is gone from that moment on`() {
        val cut = track(20) { if (it < 110) setOf(viewer) else emptySet() }.seenBy(viewer, 105, 200)
        assertNotNull(cut.at(109))
        assertNull(cut.at(110))
        assertEquals(5, cut.frames().size)
        assertEquals(105..119, cut.firstTick..cut.lastTick)
    }

    @Test
    fun `somebody hidden from the viewer isn't shown at all`() {
        val track = track(20) { setOf(UUID.randomUUID()) }
        assertEquals(0, track.seenBy(viewer, 100, 119).frames().size)
        assertEquals(20, track.seenBy(track.uuid, 100, 119).frames().size)
    }

    private fun point(x: Int) = Point(x.toDouble(), 0.0, 0.0, emptySet(), true)

    @Test
    fun `an arrow is only shown from where it could be seen`() {
        val shot = Shot(ItemStack(Material.ARROW), UUID.randomUUID(), 40, point(0))
        for (x in 1..4) shot.add(point(x))
        shot.land(point(5), true)

        val seen = assertNotNull(shot.onlySeen { _, point -> point.x in 2.0..3.0 })
        assertEquals(42..43, seen.firstTick..seen.lastTick)
        assertFalse(seen.landed)
        assertTrue(assertNotNull(shot.onlySeen { tick, _ -> tick >= 42 }).landed)
        assertNull(shot.onlySeen { _, _ -> false })
    }
}
