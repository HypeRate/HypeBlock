# HypeBlock

**Your real heart rate in Minecraft, powered by [HypeRate](https://www.hyperate.io/).**

Website: [minecraft.hyperate.io](https://minecraft.hyperate.io/)

Install the mod, type `/hr <your HypeRate ID>` once, and your heart rate appears in the top left
corner, beating in time. Place a HypeBlock and it turns your heart rate, or your group's, into a
redstone signal: lamps that blink with your pulse, doors that only open when you are calm, traps that
go off when the group gets too excited.

## The HypeBlock

Crafting: iron ingots in the four corners, redstone on the four sides, a redstone comparator in the
middle. It is also in the Redstone Blocks tab in creative mode.

Right-click it to open the settings:

| Setting | Options |
| --- | --- |
| Heart rate | Owner only (whoever placed it) or the participants |
| Group value | Average or highest heart rate of the participants |
| Output | Threshold (15 when the rule is met), signal strength (1-15 across a BPM range), heartbeat (a short pulse at the current BPM) |
| Threshold | Above or below a BPM value |
| Delay | The threshold must hold this many seconds before the signal turns on |

Players join or leave a HypeBlock themselves with the button in the screen; nobody can sign up
someone else. The owner (and server operators) can change the settings and remove participants.

The texture shows the state: grey heart = a needed heart rate is missing (output off), dark red =
ready, orange = threshold met, delay running, bright red = signal on. Look at the block to see the
state and the current BPM under the crosshair.

If a participant's heart rate goes missing (sensor off, player left), the block turns off its output
and starts over once every value is back. The heartbeat output is calculated from the BPM; it does
not reproduce the individual measured beats.

## Requirements

- Minecraft Java 26.3 with [Fabric Loader](https://fabricmc.net/) and Fabric API
  (the CurseForge app installs both).
- [HypeRate](https://www.hyperate.io/) on your smartwatch, phone or chest strap, and your HypeRate ID.
- Multiplayer: the server needs the mod too. Players without a sensor only need the mod.

## Commands

| Command | What it does |
| --- | --- |
| `/hr <ID>` | Connect with your HypeRate ID (saved for next time) |
| `/hr` | Show the connection status |
| `/hr off` | Disconnect and forget the ID |
| `/hr fake <bpm>` / `/hr fake off` | Test value without a sensor |
| `/hr share on` / `off` | Share your heart rate with the server (default: on) |
| `/hr hud on` / `off` / `top_left` / `top_right` / `bottom_left` / `bottom_right` | Heart rate display |
| `/hypeblock list` | Server: who currently shares a heart rate |

Settings live in `config/hypeblock.json`. The server only keeps shared values in memory while you
are online.

## Building

Java 25 is required.

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@25
./gradlew build
```

The jar lands in `build/libs/`. Builds need a HypeRate API key to connect: put it into
`hyperate-api-key.txt` in the repository root (git-ignored) or into the environment variable
`HYPERATE_API_KEY`. Without a key the build still works but cannot connect to HypeRate.

`./gradlew runClient` starts a dev client, `./gradlew runClientGameTest` runs the automated in-game test.

## License

MIT, see [LICENSE](LICENSE). Minecraft is a game by Mojang Studios; HypeBlock is a fan-made mod and not affiliated with or endorsed by Mojang or Microsoft.
