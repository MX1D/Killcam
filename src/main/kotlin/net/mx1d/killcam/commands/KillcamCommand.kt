package net.mx1d.killcam.commands

import com.mojang.brigadier.Command
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.ArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.tree.LiteralCommandNode
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import net.mx1d.killcam.Killcam
import net.mx1d.killcam.recording.Death
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.entity.Player

private const val REACH = 10

class KillcamCommand(private val plugin: Killcam) {
    private val messages get() = plugin.messages

    fun build(): LiteralCommandNode<CommandSourceStack> = Commands.literal("killcam")
        .requires { it.sender.hasPermission("killcam.watch") }
        .runs { watch(it, 1) }
        .then(
            Commands.literal("watch")
                .runs { watch(it, 1) }
                .then(number().runs { player -> watch(player, IntegerArgumentType.getInteger(this, "number")) })
        )
        .then(Commands.literal("list").runs { list(it) })
        .then(Commands.literal("stop").runs { messages.send(it, if (plugin.replays.stopAll(it)) "stopped" else "nothing_to_stop") })
        .then(
            literal("show", "killcam.show")
                .runs { show(it, plugin.deaths.of(it.uniqueId), 1) }
                .then(
                    number()
                        .runs { show(it, plugin.deaths.of(it.uniqueId), IntegerArgumentType.getInteger(this, "number")) }
                        .then(
                            Commands.argument("player", StringArgumentType.word())
                                .requires { it.sender.hasPermission("killcam.others") }
                                .suggests { _, builder ->
                                    plugin.deaths.names().filter { it.startsWith(builder.remaining, ignoreCase = true) }.forEach { builder.suggest(it) }
                                    builder.buildFuture()
                                }
                                .runs {
                                    val deaths = plugin.deaths.find(StringArgumentType.getString(this, "player"))
                                    show(it, deaths, IntegerArgumentType.getInteger(this, "number"))
                                }
                        )
                )
        )
        .then(
            literal("table", "killcam.table")
                .then(Commands.literal("add").runs { player ->
                    val block = targetBlock(player) ?: return@runs
                    plugin.tables.add(block, facing(player))
                    messages.send(player, "table_added")
                })
                .then(Commands.literal("remove").runs { player ->
                    messages.send(player, if (plugin.tables.removeNear(player.location)) "table_removed" else "no_table")
                })
        )
        .then(
            literal("reload", "killcam.reload").executes {
                plugin.reload()
                messages.send(it.source.sender, "reloaded")
                Command.SINGLE_SUCCESS
            }
        )
        .build()

    private fun watch(player: Player, number: Int) {
        val death = pick(player, plugin.deaths.of(player.uniqueId), number) ?: return
        if (!plugin.replays.watch(player, death)) messages.send(player, "too_many")
    }

    private fun show(player: Player, deaths: List<Death>, number: Int) {
        val death = (pick(player, deaths, number) ?: return).forEveryone ?: return messages.send(player, "vanished")
        val block = targetBlock(player) ?: return
        val location = block.getRelative(BlockFace.UP).location.add(0.5, 0.0, 0.5).apply { yaw = facing(player) }
        val stage = plugin.replays.place(death, location, plugin.settings.tableScale, player.uniqueId)
        messages.send(player, if (stage == null) "too_many" else "placed")
    }

    private fun list(player: Player) {
        val deaths = plugin.deaths.of(player.uniqueId)
        if (deaths.isEmpty()) return messages.send(player, "no_deaths")

        messages.send(player, "list_header")
        deaths.forEachIndexed { i, death ->
            val seconds = (System.currentTimeMillis() - death.time) / 1000
            messages.send(
                player, "list_entry",
                "number" to "${i + 1}",
                "killer" to (death.killerName ?: "-"),
                "ago" to if (seconds < 60) "${seconds}s" else if (seconds < 3600) "${seconds / 60}m" else "${seconds / 3600}h"
            )
        }
    }

    private fun pick(player: Player, deaths: List<Death>, number: Int): Death? {
        val death = deaths.getOrNull(number - 1)
        if (death == null) messages.send(player, if (deaths.isEmpty()) "no_deaths" else "no_such_death")
        return death
    }

    private fun targetBlock(player: Player): Block? {
        val block = player.getTargetBlockExact(REACH)
        if (block == null) messages.send(player, "no_block")
        return block
    }

    // the model looks at the player who places it, in steps so it lines up with the blocks around it
    private fun facing(player: Player) = Math.round(player.yaw / 45) * 45f + 180

    private fun number() = Commands.argument("number", IntegerArgumentType.integer(1))

    private fun literal(name: String, permission: String) = Commands.literal(name).requires { it.sender.hasPermission(permission) }

    private fun <T : ArgumentBuilder<CommandSourceStack, T>> T.runs(run: CommandContext<CommandSourceStack>.(Player) -> Unit): T = executes {
        val player = it.source.executor as? Player
        if (player == null) messages.send(it.source.sender, "players_only") else it.run(player)
        Command.SINGLE_SUCCESS
    }
}
