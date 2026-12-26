package net.mx1d.killcam

import net.mx1d.killcam.recording.Area
import net.mx1d.killcam.recording.Death
import net.mx1d.killcam.recording.Frame
import net.mx1d.killcam.recording.Point
import net.mx1d.killcam.recording.Shot
import net.mx1d.killcam.recording.Track
import org.bukkit.Material
import org.bukkit.entity.Pose
import org.bukkit.inventory.ItemStack
import org.mockbukkit.mockbukkit.MockBukkit
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DeathTest {
    private fun track(name: String, isPublic: (Int) -> Boolean) = Track(UUID.randomUUID(), name, UUID.randomUUID(), null, null).apply {
        for (tick in 0..20) add(tick, Frame(0.0, 0.0, 0.0, 0f, 0f, Pose.STANDING, 20f, false, false, null, null, null, 0f, emptySet(), isPublic(tick)), 50)
    }

    private fun death(victim: Track, killer: Track, isKillerPublic: Boolean, shots: List<Shot> = emptyList()) = Death(
        victim.uuid, victim.name, killer.uuid, killer.name, 0, 15, 0, 20, Area(0, 0, 0, 5, 5),
        listOf(victim, killer), shots, emptyList(), emptyList(), isKillerPublic
    )

    @Test
    fun `everybody sees a normal fight`() {
        val open = assertNotNull(death(track("Victim") { true }, track("Killer") { true }, true).forEveryone)
        assertEquals("Killer", open.killerName)
        assertEquals(2, open.tracks.size)
    }

    @Test
    fun `a killer who was vanished has no name and no figure in public`() {
        val open = assertNotNull(death(track("Victim") { true }, track("Killer") { false }, false).forEveryone)
        assertNull(open.killer)
        assertNull(open.killerName)
        assertEquals(listOf("Victim"), open.tracks.map { it.name })
    }

    @Test
    fun `somebody who vanished in the middle is only shown before that`() {
        val open = assertNotNull(death(track("Victim") { true }, track("Killer") { it < 10 }, false).forEveryone)
        assertEquals(10, open.tracks.last().frames().size)
        assertNull(open.tracks.last().at(10))
    }

    @Test
    fun `an arrow counts on its own, it can be seen without the shooter`() {
        MockBukkit.mock()
        fun shot(isPublic: Boolean) = Shot(ItemStack(Material.ARROW), UUID.randomUUID(), 10, Point(0.0, 0.0, 0.0, emptySet(), isPublic))
        val open = assertNotNull(death(track("Victim") { true }, track("Killer") { false }, false, listOf(shot(true), shot(false))).forEveryone)
        assertEquals(1, open.shots.size)
        MockBukkit.unmock()
    }

    @Test
    fun `the death of somebody who was vanished stays private`() {
        assertNull(death(track("Victim") { it != 5 }, track("Killer") { true }, true).forEveryone)
    }
}
