# CurseForge listing

Live: https://www.curseforge.com/minecraft/mc-mods/hypeblock-real-heart-rate-redstone

Texts and settings for https://www.curseforge.com/minecraft (Mods). Create the project on
https://authors.curseforge.com/ → **Create Project** → Minecraft → Mods. Upload the jar from the
GitHub release (built by CI with the API key from the repository secret), not a local build without
`hyperate-api-key.txt`.

## Project settings

| Field | Value |
| --- | --- |
| Name | HypeBlock – Real Heart Rate Redstone |
| Summary (max. ~200 chars) | Your real heart rate in Minecraft: a pulse in your HUD and a HypeBlock that turns heart rates into redstone. Doors that open when you're calm, traps when you panic. Powered by HypeRate. |
| Main category | Redstone |
| Further categories | Utility & QoL (not "Miscellaneous": CurseForge rejects it for mods, "425 is not a valid Game Category For ClassId 6") |
| License | MIT |
| Source | https://github.com/HypeRate/HypeBlock |
| Issues | https://github.com/HypeRate/HypeBlock/issues |
| Website | https://minecraft.hyperate.io/ |
| Logo | `site/assets/logo.png` (400×400, the HypeBlock face) |
| Screenshots | `docs/screenshots/` in this order: `heartbeat`, `strength`, `calm-door`, `bridge-warning`, `bridge-open`, `command-block`, `settings` (captions: see below) |
| Video | the trailer on YouTube, once it is uploaded |

## File upload

| Field | Value |
| --- | --- |
| File | `hypeblock-0.1.0.jar` from https://github.com/HypeRate/HypeBlock/releases/tag/v0.1.0 |
| Display name | `HypeBlock 0.1.0 (Fabric 26.3)` |
| Release type | Beta for 0.x, Release from 1.0 |
| Game version | 26.3 |
| Mod loader | Fabric |
| Java | 25 |
| Environment | Client and Server (both sides need it for the HypeBlock; the HUD works on its own) |
| Related projects | Fabric API: **Required dependency** |
| Additional file | `HypeBlock-Showcase-world.zip` (sample world), as an additional file of the jar |

Changelog for 0.1.0:

```
First beta.
• Heart rate tile in the HUD, live from HypeRate (/hr <your ID>)
• The HypeBlock: threshold, signal strength and heartbeat outputs, owner or group (average/highest), delay
• Join/leave per block, owner and operators manage settings and participants
• /hypeblock bpm <player> and /hypeblock value <pos> for command blocks and data packs
• English and German
```

## Screenshot captions

| File | Caption |
| --- | --- |
| heartbeat | A heart of redstone lamps beating with your real pulse |
| strength | Signal strength: the higher your pulse, the more lamps light up |
| calm-door | The calm door only opens after five seconds below 80 BPM |
| bridge-warning | HypeBridge: over 110 BPM the warning lamp goes on … |
| bridge-open | … and after five seconds over 110 the bridge opens above the lava |
| command-block | For map makers: every player's BPM in the scoreboard |
| settings | Settings: source, group value, output, threshold, delay, participants |

## Description

```
❤️ HypeBlock brings your REAL heart rate into Minecraft.

Your pulse beats in your HUD. Place a HypeBlock and it turns heart rates into redstone:
lamps that blink with your heartbeat, doors that only open when you're calm,
traps that go off when the whole group panics.

━━━━━━━━━━━━━━━━━━━━
✨ FEATURES
━━━━━━━━━━━━━━━━━━━━
❤️ Heart rate HUD: a beating heart with your live BPM in any corner of the screen
🟥 The HypeBlock: right-click it, choose a rule, done. No redstone knowledge needed
🎚️ Three outputs:
   • Threshold: power 15 when the pulse is above or below a value (optional delay in seconds)
   • Signal strength: power 1-15 across a BPM range (e.g. 60-160)
   • Heartbeat: a redstone pulse on every beat
👥 Owner only, or a group: everyone who joins the block counts (average or highest pulse)
🔒 Nobody can sign you up: players join and leave a HypeBlock themselves
🛠️ For map makers: /hypeblock bpm <player> and /hypeblock value <x y z> return the BPM as a command result
🌍 Sample world with five stations to try everything (heartbeat heart, signal bar, calm door, HypeBridge, scoreboard)
🇬🇧 🇩🇪 English and German

━━━━━━━━━━━━━━━━━━━━
🛠️ INSTALL
━━━━━━━━━━━━━━━━━━━━
1. Install with the CurseForge app (Fabric API comes along automatically)
   or put the jar and Fabric API into your mods folder
2. Start HypeRate on your smartwatch, phone or chest strap
3. In Minecraft press T and type: /hr YOUR-HYPERATE-ID
   Your heart rate appears in the top left corner. That's it.
4. Craft a HypeBlock (iron ingots in the corners, redstone on the sides, a comparator in the middle)
   or take it from the Redstone Blocks tab in creative, then right-click it

⚠️ Multiplayer: the server needs HypeBlock too, and every player who wants to share a heart rate.
Same network: open your world to LAN and your friends join under Multiplayer.

❤️ HypeRate: https://www.hyperate.io/
🌐 Website: https://minecraft.hyperate.io/
💻 Source code: https://github.com/HypeRate/HypeBlock

━━━━━━━━━━━━━━━━━━━━
⌨️ COMMANDS
━━━━━━━━━━━━━━━━━━━━
• /hr YOUR-ID: connect (saved for next time)   • /hr: status   • /hr off: disconnect
• /hr fake 120 / /hr fake off: test value without a sensor
• /hr share on|off: share your heart rate with the server (default: on)
• /hr hud on|off|top_left|top_right|bottom_left|bottom_right
• /hypeblock list: who shares a heart rate right now

━━━━━━━━━━━━━━━━━━━━
🧩 COMPATIBILITY
━━━━━━━━━━━━━━━━━━━━
Minecraft Java 26.3, Fabric Loader 0.20.1+, Fabric API, Java 25.
Heart rates are only kept in memory while you're online, nothing is saved to disk.

HypeBlock is a fan-made mod and not affiliated with or endorsed by Mojang Studios or Microsoft.
```

## Upload checklist

1. Raise `version` in `gradle.properties` (first upload: 0.1.0 as is)
2. Tag `v<version>` on `main` and push it; CI builds the jar with the API key from the repository
   secret `HYPERATE_API_KEY` and attaches it to the GitHub release. Upload that jar.
3. Raise the version on the website: `grep -rn 0.1.0 site/` lists every place
4. Test the jar once in a clean CurseForge profile (26.3, Fabric)
5. Upload it with the changelog, game version 26.3, loader Fabric, release type Beta,
   Fabric API as required dependency, the sample world as additional file
6. CurseForge reviews new projects by hand (usually a few days) before the page goes live
