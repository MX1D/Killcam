package net.mx1d.killcam.managers

import net.mx1d.killcam.Killcam
import net.mx1d.killcam.replay.Stage
import org.bukkit.Location
import org.bukkit.block.Block
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.util.Vector
import java.io.File
import java.io.IOException

private const val WATCH_RANGE = 32.0
private const val REMOVE_RANGE = 8.0

// blocks that keep showing the latest death, for an arena spawn. they only run while somebody is close
class TableManager(private val plugin: Killcam) {
    private class Table(val world: String, val x: Int, val y: Int, val z: Int, val yaw: Float) {
        var stage: Stage? = null

        fun distance(location: Location) = location.toVector().distance(Vector(x + 0.5, y + 1.0, z + 0.5))

        fun isAt(block: Block) = block.world.name == world && block.x == x && block.y == y && block.z == z
    }

    private val file = File(plugin.dataFolder, "tables.yml")
    private val tables = mutableListOf<Table>()

    fun load() {
        val saved = YamlConfiguration.loadConfiguration(file)
        saved.getMapList("tables").mapTo(tables) {
            fun number(key: String) = it[key] as? Number ?: 0
            Table(it["world"].toString(), number("x").toInt(), number("y").toInt(), number("z").toInt(), number("yaw").toFloat())
        }
    }

    fun add(block: Block, yaw: Float) {
        tables.find { it.isAt(block) }?.let { remove(it) }
        tables += Table(block.world.name, block.x, block.y, block.z, yaw)
        save()
    }

    // the closest one, its block may be broken by now
    fun removeNear(location: Location): Boolean {
        val table = tables.filter { it.world == location.world.name && it.distance(location) <= REMOVE_RANGE }.minByOrNull { it.distance(location) } ?: return false
        remove(table)
        save()
        return true
    }

    private fun remove(table: Table) {
        table.stage?.close()
        tables -= table
    }

    // called once a second
    fun tick() = tables.forEach { table ->
        val stage = table.stage?.takeIf { !it.closed }
        val death = plugin.deaths.latest
        val location = locationOf(table)
        val watched = location != null && location.isChunkLoaded && location.getNearbyPlayers(WATCH_RANGE).isNotEmpty()

        if (stage != null) {
            // the next tick starts the new one
            if (!watched || stage.death !== death) stage.close()
        } else {
            table.stage = if (watched && death != null) plugin.replays.place(death, location, plugin.settings.tableScale, null) else null
        }
    }

    private fun locationOf(table: Table): Location? {
        val world = plugin.server.getWorld(table.world) ?: return null
        return Location(world, table.x + 0.5, table.y + 1.0, table.z + 0.5, table.yaw, 0f)
    }

    private fun save() {
        val saved = YamlConfiguration()
        saved.set("tables", tables.map { mapOf("world" to it.world, "x" to it.x, "y" to it.y, "z" to it.z, "yaw" to it.yaw) })
        try {
            saved.save(file)
        } catch (e: IOException) {
            plugin.logger.severe("Could not save tables.yml: ${e.message}")
        }
    }
}
