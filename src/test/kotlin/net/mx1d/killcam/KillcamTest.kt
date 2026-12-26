package net.mx1d.killcam

import com.destroystokyo.paper.event.server.ServerTickEndEvent
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.mx1d.killcam.recording.Track
import org.bukkit.Location
import org.bukkit.damage.DamageSource
import org.bukkit.damage.DamageType
import org.bukkit.entity.Player
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KillcamTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: Killcam
    private lateinit var victim: PlayerMock
    private lateinit var killer: PlayerMock

    @BeforeTest
    fun setUp() {
        server = MockBukkit.mock()
        val world = server.addSimpleWorld("world")
        plugin = MockBukkit.load(Killcam::class.java)
        victim = server.addPlayer("Victim")
        killer = server.addPlayer("Killer")
        victim.teleport(Location(world, 0.0, 5.0, 0.0))
        killer.teleport(Location(world, 2.0, 5.0, 0.0))
    }

    @AfterTest
    fun tearDown() = MockBukkit.unmock()

    private fun hit(target: Player, attacker: Player) {
        val source = DamageSource.builder(DamageType.PLAYER_ATTACK).withCausingEntity(attacker).withDirectEntity(attacker).build()
        server.pluginManager.callEvent(EntityDamageByEntityEvent(attacker, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, 4.0))
    }

    private fun ticks(amount: Int) = repeat(amount) {
        server.scheduler.performOneTick()
        server.pluginManager.callEvent(ServerTickEndEvent(server.currentTick, 1.0, 0))
    }

    @Test
    fun `nobody is recorded without a fight`() {
        ticks(50)
        assertTrue(plugin.recorder.isIdle)
    }

    @Test
    fun `a hit records both until the fight is over`() {
        hit(victim, killer)
        ticks(20)
        assertTrue(plugin.recorder.isRecording(victim) && plugin.recorder.isRecording(killer))
        // the moment of the hit and twenty ticks after it
        assertEquals(2 * 21, plugin.recorder.frameCount)

        ticks(plugin.settings.combatTicks + plugin.settings.ticksBefore + plugin.settings.ticksAfter + 5)
        assertFalse(plugin.recorder.isRecording(victim))
        assertTrue(plugin.recorder.isIdle)
    }

    @Test
    fun `a long fight doesn't keep more than the configured seconds`() {
        repeat(30) {
            hit(victim, killer)
            ticks(20)
        }
        assertEquals(2 * (plugin.settings.ticksBefore + plugin.settings.ticksAfter + 1), plugin.recorder.frameCount)
    }

    @Test
    fun `names are never read as tags`() {
        val title = plugin.messages.get("title", "victim" to "<killer>", "killer" to "<victim><red>")
        assertEquals("<killer> was killed by <victim><red>", PlainTextComponentSerializer.plainText().serialize(title))
    }

    // the last frame of somebody in a fight, the recorder keeps its tracks to itself
    private fun isPublic(player: Player): Boolean {
        val recordings = plugin.recorder.javaClass.getDeclaredField("recordings").apply { isAccessible = true }.get(plugin.recorder) as Map<*, *>
        val recording = assertNotNull(recordings[player.uniqueId])
        val track = recording.javaClass.getDeclaredMethod("getTrack").apply { isAccessible = true }.invoke(recording) as Track
        return assertNotNull(track.last).isPublic
    }

    @Test
    fun `one player who hides everybody doesn't count, a vanished one is hidden from all`() {
        val others = List(4) { server.addPlayer("Other$it") }
        others.forEach { it.teleport(killer.location) }
        others.first().hidePlayer(plugin, killer)
        hit(victim, killer)
        assertTrue(isPublic(killer))

        (others + victim).forEach { it.hidePlayer(plugin, killer) }
        ticks(1)
        assertFalse(isPublic(killer))
        assertTrue(isPublic(victim))
    }

    @Test
    fun `players in another world don't count`() {
        val elsewhere = server.addSimpleWorld("lobby")
        List(4) { server.addPlayer("Other$it") }.forEach {
            it.teleport(Location(elsewhere, 0.0, 5.0, 0.0))
            it.hidePlayer(plugin, killer)
        }
        hit(victim, killer)
        assertTrue(isPublic(killer))
    }

    @Test
    fun `staff alone on the server could be vanished`() {
        victim.isOp = true
        killer.isOp = true
        hit(victim, killer)
        assertFalse(isPublic(killer))
    }

    @Test
    fun `disabled worlds are not recorded`() {
        plugin.config.set("recording.disabled_worlds", listOf("world"))
        plugin.saveConfig()
        plugin.reload()
        hit(victim, killer)
        ticks(5)
        assertTrue(plugin.recorder.isIdle)
    }
}
