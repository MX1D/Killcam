package net.mx1d.killcam.replay

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Color
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.block.data.BlockData
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.Interaction
import org.bukkit.entity.TextDisplay
import org.joml.Quaternionf
import org.joml.Vector3f

private const val BUTTON = 0.36f
private const val BAR_WIDTH = 2.2f
private const val BAR_HEIGHT = 0.035f

// the buttons and the timeline in front of the model
class Controls(private val stage: Stage, private val playback: Playback) {
    private class Button(val display: TextDisplay, val hitbox: Interaction, val press: () -> Unit, val text: () -> Component)

    // in front of the ring, seen from the watcher
    private val front = stage.radius + 0.24f
    private val tilt = Quaternionf().rotationX(Math.toRadians(-30.0).toFloat())
    private val yaw = stage.location.yaw

    private val buttons = listOf<Pair<() -> Component, () -> Unit>>(
        { icon("⏪", playback.rewinding) } to playback::rewind,
        { icon(if (playback.playing && !playback.finished && !playback.rewinding) "⏸" else "▶", false) } to playback::toggle,
        { icon("¼x", playback.slow) } to { playback.slow = !playback.slow },
        { Component.text("✖", NamedTextColor.RED) } to stage::close
    ).let { list ->
        list.mapIndexed { i, (text, press) -> button((i - (list.size - 1) / 2f) * (BUTTON + 0.06f), text, press) }
    }

    private val fill = bar(Material.RED_CONCRETE.createBlockData(), 0f, 0f, 0.004f)

    init {
        bar(Material.BLACK_CONCRETE.createBlockData(), 0f, 1f, 0f)
        // the hits on the victim, so it's clear where to look
        val death = stage.death
        val victim = death.tracks.first()
        for (tick in victim.firstTick..death.tick) {
            if ((victim.at(tick)?.damage ?: 0f) <= 0) continue
            val at = (tick - death.firstTick).toFloat() / (death.lastTick - death.firstTick).coerceAtLeast(1)
            bar((if (tick == death.tick) Material.GOLD_BLOCK else Material.WHITE_CONCRETE).createBlockData(), at - 0.005f, at + 0.005f, 0.008f)
        }
        update()
    }

    fun update() {
        fill.moveTo(barShape(0f, playback.progress, 0.004f), 1)
        buttons.forEach {
            val text = it.text()
            if (it.display.text() != text) it.display.text(text)
        }
    }

    fun press(hitbox: Entity) {
        val button = buttons.find { it.hitbox == hitbox } ?: return
        stage.sound(hitbox.location, Sound.UI_BUTTON_CLICK, 0.4f, 1.4f)
        button.press()
        update()
    }

    private fun icon(text: String, active: Boolean) = Component.text(text, if (active) NamedTextColor.GOLD else NamedTextColor.WHITE)

    private fun button(x: Float, text: () -> Component, press: () -> Unit): Button {
        val display = stage.spawnDisplay(TextDisplay::class.java, yaw) {
            it.text(text())
            it.backgroundColor = Color.fromARGB(160, 20, 20, 24)
            it.transformation = transform(Vector3f(x, 0.17f, front), Vector3f(1f), tilt)
        }
        val hitbox = stage.spawnEntity(Interaction::class.java, stage.inFront(x, 0.12f, front)) {
            it.interactionWidth = BUTTON
            it.interactionHeight = BUTTON
            it.isResponsive = true
        }
        return Button(display, hitbox, press, text)
    }

    private fun bar(block: BlockData, from: Float, to: Float, lift: Float) = stage.spawnDisplay(BlockDisplay::class.java, yaw) {
        it.block = block
        it.brightness = Display.Brightness(15, 15)
        it.transformation = barShape(from, to, lift)
    }

    private fun barShape(from: Float, to: Float, lift: Float) = transform(
        Vector3f((from - 0.5f) * BAR_WIDTH, 0.06f - lift, front),
        Vector3f((to - from) * BAR_WIDTH, BAR_HEIGHT + lift * 2, 0.03f + lift)
    )
}
