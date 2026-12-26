package net.mx1d.killcam.replay

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Color
import org.bukkit.Material
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.TextDisplay
import org.joml.Vector3f

private const val HEIGHT = 1f
private const val WIDTH = 0.02f

// a skull on a pole where the victim died
class Marker(private val stage: Stage) {
    private val death = stage.death
    private val spot = death.tracks.first().at(death.tick)?.takeIf { stage.isInside(it) }?.let { stage.local(it.x, it.y, it.z) }
    private var pole: BlockDisplay? = null
    private var skull: TextDisplay? = null

    fun update(position: Double) {
        if (spot == null) return
        val shown = position >= death.tick
        if (shown && pole == null) spawn(spot)

        pole?.moveTo(transform(Vector3f(spot).add(-WIDTH / 2, 0f, -WIDTH / 2), if (shown) Vector3f(WIDTH, HEIGHT, WIDTH) else Vector3f()), 6)
        skull?.moveTo(transform(Vector3f(0f, if (shown) HEIGHT else 0f, 0f), if (shown) Vector3f(1.1f) else Vector3f()), 6)
    }

    private fun spawn(spot: Vector3f) {
        pole = stage.spawnDisplay(BlockDisplay::class.java, stage.modelYaw) {
            it.block = Material.REDSTONE_BLOCK.createBlockData()
            it.transformation = transform(spot, Vector3f())
        }
        // turns around its own position, so it can't share the middle of the model with the rest
        skull = stage.spawnDisplay(TextDisplay::class.java, 0f, stage.world(spot)) {
            it.billboard = Display.Billboard.CENTER
            it.backgroundColor = Color.fromARGB(0)
            it.text(Component.text("☠", NamedTextColor.RED))
            it.transformation = transform(Vector3f(), Vector3f())
        }
    }
}
