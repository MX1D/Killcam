package net.mx1d.killcam.utils

import org.bukkit.Material
import org.bukkit.block.data.BlockData
import org.bukkit.configuration.file.FileConfiguration
import java.util.logging.Logger

class Settings(private val config: FileConfiguration, private val logger: Logger) {
    val ticksBefore = seconds("recording.seconds", 2.0..30.0)
    val ticksAfter = seconds("recording.seconds_after_death", 0.0..5.0)
    val combatTicks = seconds("recording.combat_seconds", 1.0..60.0)
    val mobs = config.getBoolean("recording.mobs")
    val disabledWorlds = config.getStringList("recording.disabled_worlds").toSet()
    val deathsPerPlayer = number("recording.deaths_per_player", 1.0..20.0).toInt()
    val deathsTotal = number("recording.deaths_total", 1.0..1000.0).toInt()

    val radius = number("model.radius", 4.0..16.0).toInt()
    val scale = number("model.scale", 0.0625..0.5).toFloat()
    val tableScale = number("model.table_scale", 0.0625..0.5).toFloat()
    val maxBlocks = number("model.max_blocks", 50.0..2000.0).toInt()
    val maxFigures = number("model.max_figures", 1.0..30.0).toInt()
    val base = block("model.base", Material.POLISHED_BLACKSTONE)
    val trim = block("model.trim", Material.GOLD_BLOCK)

    val onRespawn = config.getBoolean("replay.on_respawn")
    val slowFinalBlow = config.getBoolean("replay.slow_final_blow")
    val closeAfter = seconds("replay.close_after", 1.0..600.0)
    val leaveDistance = number("replay.leave_distance", 4.0..64.0)
    val maxRunning = number("replay.max_running", 1.0..200.0).toInt()

    private fun seconds(key: String, range: ClosedFloatingPointRange<Double>) = (number(key, range) * 20).toInt()

    private fun number(key: String, range: ClosedFloatingPointRange<Double>): Double {
        val value = config.getDouble(key)
        if (value !in range) logger.warning("$key has to be between ${range.start} and ${range.endInclusive}, not $value")
        return value.coerceIn(range)
    }

    private fun block(key: String, default: Material): BlockData {
        val name = config.getString(key) ?: ""
        val material = Material.matchMaterial(name)?.takeIf { it.isBlock && !it.isAir }
        if (material == null) logger.warning("$key: '$name' is not a block, using $default")
        return (material ?: default).createBlockData()
    }
}
