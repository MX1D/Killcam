# Killcam

A Paper plugin that replays your death. After you respawn, the last seconds of the fight play again on a small model of the place, right in front of you.

![A replay in front of the player](docs/replay.png)

## Features

- Shows the terrain, the players with their skins, armour and items, and the mobs that fought with them.
- Pause, rewind and slow motion with buttons on the model.
- The final blow plays in slow motion.
- Damage of every hit, a line behind every arrow and a skull where you died.
- Blocks that were placed, broken or blown up change in the replay too.
- In caves and buildings the model is cut open, so you can see inside.
- Tables that keep playing the latest death on the server, for an arena spawn for example.
- No mod or resource pack needed.

![The buttons on the model](docs/controls.png)

## Requirements

- Paper 26.3 (built against build 278)
- Java 25

## Install

Put `Killcam-1.0.0.jar` in the `plugins` folder and restart the server.

## Commands

| Command | |
| --- | --- |
| `/killcam` | Plays your last death again |
| `/killcam list` | Your last deaths, click one to watch it |
| `/killcam watch <number>` | Plays one of them, 1 is the latest |
| `/killcam stop` | Closes your replays |
| `/killcam show [number]` | Places a replay of your death on the block you look at, everybody can watch it |
| `/killcam show <number> <player>` | The same with the death of another player |
| `/killcam table add` | The block you look at keeps playing the latest death |
| `/killcam table remove` | Removes the closest table |
| `/killcam reload` | Reads the config again |

| Permission | Default | |
| --- | --- | --- |
| `killcam.watch` | everyone | Watch your own deaths |
| `killcam.show` | operators | Place your own deaths for everybody |
| `killcam.others` | operators | Place deaths of other players and use the buttons of every placed replay |
| `killcam.table` | operators | Add and remove tables |
| `killcam.reload` | operators | Reload the config |

Give `killcam.others` to all staff who can see vanished players. The plugin uses it to know who counts as staff.

![A table with the latest death](docs/table.png)

## Config

`plugins/Killcam/config.yml`

| Key | Default | |
| --- | --- | --- |
| `recording.seconds` | 10 | How much of the fight is kept |
| `recording.combat_seconds` | 12 | How long a player is recorded after their last hit |
| `recording.mobs` | true | Also record fights against mobs |
| `recording.disabled_worlds` | none | Nothing is recorded there |
| `recording.deaths_per_player` | 3 | |
| `model.radius` | 9 | Blocks around the fight, 4 to 16 |
| `model.scale` | 0.25 | Size of a block, `table_scale` is the same for tables |
| `model.max_figures` | 8 | Players and mobs in one replay |
| `replay.on_respawn` | true | Turn it off to only use `/killcam` |
| `replay.slow_final_blow` | true | |
| `replay.max_running` | 20 | Replays at the same time, with tables |

All messages are in there too, in MiniMessage format.

## Good to know

- The replays are gone after a restart. Tables stay and show the next death.
- Only deaths in a fight have a replay. Falling or drowning alone has none.
- The ender dragon, the wither and shulkers aren't recorded.
- A replay only shows players you could see during the fight. A plugin that hides players only through packets can't be recognized, so they can show up in a replay.

## Building

Needs Java 25, which Gradle downloads if it is missing.

```
./gradlew build   # jar in build/libs, runs the tests
```

## License

MIT
