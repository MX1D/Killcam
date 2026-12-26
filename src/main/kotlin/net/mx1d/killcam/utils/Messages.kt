package net.mx1d.killcam.utils

import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.ParsingException
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.mx1d.killcam.Killcam

class Messages(private val plugin: Killcam) {

    fun get(key: String, vararg placeholders: Pair<String, String>): Component {
        val text = plugin.config.getString("messages.$key") ?: ""
        return try {
            MiniMessage.miniMessage().deserialize(text, *placeholders.map { (name, value) ->
                // the number is also used inside a click command, names must never be read as tags
                if (name == "number") Placeholder.parsed(name, value) else Placeholder.unparsed(name, value)
            }.toTypedArray())
        } catch (e: ParsingException) {
            plugin.logger.warning("messages.$key in config.yml is not valid MiniMessage: ${e.message}")
            Component.text(text)
        }
    }

    fun send(audience: Audience, key: String, vararg placeholders: Pair<String, String>) {
        val message = get(key, *placeholders)
        if (message != Component.empty()) audience.sendMessage(message)
    }
}
