package net.mx1d.killcam

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.mx1d.killcam.commands.KillcamCommand
import net.mx1d.killcam.listeners.BlockListener
import net.mx1d.killcam.listeners.CombatListener
import net.mx1d.killcam.listeners.ReplayListener
import net.mx1d.killcam.managers.DeathManager
import net.mx1d.killcam.managers.ReplayManager
import net.mx1d.killcam.managers.TableManager
import net.mx1d.killcam.recording.Recorder
import net.mx1d.killcam.utils.Messages
import net.mx1d.killcam.utils.Settings
import org.bukkit.plugin.java.JavaPlugin

// open because MockBukkit loads a subclass in the tests
open class Killcam : JavaPlugin() {
    lateinit var settings: Settings
        private set

    val messages = Messages(this)
    val recorder = Recorder(this)
    val deaths = DeathManager(this)
    val replays = ReplayManager(this)
    val tables = TableManager(this)

    override fun onEnable() {
        saveDefaultConfig()
        settings = Settings(config, logger)
        tables.load()

        listOf(CombatListener(this), BlockListener(this), ReplayListener(this)).forEach { server.pluginManager.registerEvents(it, this) }
        server.scheduler.runTaskTimer(this, Runnable { replays.tick() }, 1, 1)
        server.scheduler.runTaskTimer(this, Runnable { tables.tick() }, 20, 20)

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(KillcamCommand(this).build(), "Watch how you died")
        }
    }

    // running replays keep the settings they started with
    fun reload() {
        reloadConfig()
        settings = Settings(config, logger)
    }

    override fun onDisable() = replays.shutdown()
}
