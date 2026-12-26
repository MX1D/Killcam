package net.mx1d.killcam.replay

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.entity.Display
import org.bukkit.entity.TextDisplay
import org.joml.Vector3f
import java.util.Locale

private const val LIFETIME = 24
private const val MAX_POPUPS = 12

// the damage of a hit, floating up from whoever took it
class Popups(private val stage: Stage) {
    private val ages = linkedMapOf<TextDisplay, Int>()

    fun show(location: Location, damage: Float) {
        if (ages.size >= MAX_POPUPS) return
        val display = stage.spawnDisplay(TextDisplay::class.java, 0f, location) {
            it.billboard = Display.Billboard.CENTER
            it.backgroundColor = Color.fromARGB(0)
            it.isShadowed = true
            it.text(Component.text("-" + String.format(Locale.ROOT, "%.1f", damage), NamedTextColor.GOLD))
            it.transformation = transform(Vector3f(), Vector3f())
        }
        ages[display] = 0
    }

    fun tick() = ages.entries.removeIf { entry ->
        val (display, age) = entry
        when (age) {
            1 -> display.moveTo(transform(Vector3f(0f, 0.08f, 0f), Vector3f(0.7f)), 3)
            5 -> display.moveTo(transform(Vector3f(0f, 0.2f, 0f), Vector3f(0.6f)), 12)
            17 -> display.moveTo(transform(Vector3f(0f, 0.26f, 0f), Vector3f()), 5)
            LIFETIME -> stage.remove(display)
        }
        entry.setValue(age + 1)
        age >= LIFETIME
    }
}
