# HypeBlock – context for Claude

Minecraft Java mod (Fabric, Minecraft 26.3, Java 25) that brings real heart rates from HypeRate into the
game: a beating heart tile in the HUD and the placeable HypeBlock that turns heart rates into redstone
(concept: HypeBlock_Konzept.pdf). Sister project of SusRate (Among Us) and HypeRaid (WoW).
The user speaks German; answer in German.

## Build and test

- Java 25 is required: `export JAVA_HOME=/opt/homebrew/opt/openjdk@25` (Homebrew, keg-only).
- Build: `./gradlew build` → `build/libs/hypeblock-<version>.jar`.
- Dev client: `./gradlew runClient` (run dir `run/`, config `run/config/hypeblock.json`).
- Automated in-game test: `./gradlew runClientGameTest` (source set `src/gametest`). Creates a world,
  types `/hr fake 95` etc. in chat, waits until the integrated server has the value, saves screenshots
  to `build/run/clientGameTest/screenshots/`.
- Minecraft 26.x is unobfuscated: Mojang names, no mappings. GUI drawing goes through
  `GuiGraphicsExtractor` (HUD elements implement `extractRenderState`). Key codes are no longer GLFW:
  use `InputConstants.KEY_*` (Enter is `KEY_RETURN`).
- Sample world + screenshots: `HYPEBLOCK_SAMPLE_WORLD=1 ./gradlew runClientGameTest` runs
  `SampleWorldBuilder` (and skips the normal test). Builds a flat creative world by code, takes the
  showcase screenshots in spectator mode at 1600x900 (fake BPM without the "(test)" label), then removes
  the test player from all blocks and copies the save to `build/run/sample-world/HypeBlock Showcase/`.
  README pictures are `docs/screenshots/*.jpg` (converted with `sips`, quality 82).
- 26.3 API notes: screens live on `Minecraft.gui` (`gui.screen()`, `gui.setScreen()`); no block codecs;
  gamerules are `GameRules.ADVANCE_TIME` etc. with `rules.set(rule, value, server)`.
- Check API names with `javap` against the jars in `.gradle/loom-cache/minecraftMaven/` and the
  Fabric API module jars in `~/.gradle/caches/modules-2/files-2.1/net.fabricmc.fabric-api/`.

## Trailer (`tools/trailer/`)

- `HYPEBLOCK_TRAILER=1 ./gradlew runClientGameTest` runs `TrailerRecorder`: camera flights through the
  sample world at 30 fps (1920x1080), one shot per mp4 in `build/run/trailer/shots/`
  (`HYPEBLOCK_TRAILER_SHOTS=bridge,...` redoes single shots). The server is frozen and stepped one tick
  per recorded tick (`/tick freeze` + `/tick step 1`) and the BPM is refreshed server-side every tick,
  otherwise countdowns run ~4x too fast and `HeartRates` (wall-clock ageing) goes OFFLINE.
  PNG frames are piped straight into ffmpeg (little free disk space on this Mac).
- Python (numpy, pillow, scipy; a venv is enough): `render.py --lang en|de` (edit, Minecraft-style
  transitions, tooltips/toasts in the game font from the client jar), `voiceover.py --lang en|de`
  (ElevenLabs, voice Laura `5Aahq892EEb6MdNwMM3p` via `ELEVEN_VOICE_ID`, `ELEVEN_MODEL=eleven_v4`,
  free tier: mp3_44100_128 only), `mix.py --lang en|de` (synthesised score, SFX, VO, ducking, mux) →
  `build/trailer/HypeBlock-Trailer[-de].mp4`. VO lines and cue times: `script.py`; event times in
  the footage (door/bridge open): constants at the top of `render.py`.
- ElevenLabs key: `elevenlabs-api-key.txt` in the repo root (git-ignored, starts with `sk_`).
- Promo pieces: `promo.py short --lang en|de` (YouTube Short 1080x1920 from the vertical shots,
  `HYPEBLOCK_TRAILER_VERTICAL=1` → `shots-vertical/`, voice `voiceover.py --script short`, burned-in
  captions; the portrait window caps the GUI scale, so the HUD tile is magnified in the edit),
  `promo.py teaser` (X, 13 s, no voice), `promo.py gif` (push GIF 640x320), `thumbnail.py` (YouTube/site).

## HypeRate API key (secret)

- Never commit it. Locally: `hyperate-api-key.txt` in the repo root (git-ignored); CI: secret
  `HYPERATE_API_KEY` (set on GitHub since 2026-12-01). The `generateApiKey` Gradle task writes it to `hypeblock/hyperate.key` in the
  client resources of the jar.
- Before every commit check: `git grep -q --cached -F "$(cat hyperate-api-key.txt)"` must find nothing.

## How it works

- `client/HypeRateClient`: `wss://app.hyperate.io/ws/<deviceId>?token=<key>`, joins `hr:<deviceId>`,
  reads `hr_update` (`payload.hr`), pings every 15 s, reconnects with backoff, 401 = key rejected.
  Same protocol as SusRate. Values stay valid 60 s (HypeRate may only send on change).
- `client/HeartSource`: `/hr fake <bpm>` wins over the live value.
- `client/HypeBlockClient`: once a second sends `HeartRatePayload(bpm)` (0 = none) to the server if the
  server has the mod (`ClientPlayNetworking.canSend`) and sharing is on.
- `HeartRates` (server): in-memory map UUID → BPM, value older than 5 s = none, dropped on disconnect,
  packets faster than 250 ms ignored. `/hypeblock list` shows who shares.
- Client commands: `/hr <ID>`, `/hr`, `/hr off`, `/hr fake <bpm>|off`, `/hr share on|off`,
  `/hr hud on|off|top_left|top_right|bottom_left|bottom_right`. Config: `config/hypeblock.json`.
- Texts: `assets/hypeblock/lang/en_us.json` and `de_de.json`, keep both in sync.

### The HypeBlock (`block/`)

- `HypeBlockBlock`: blockstate `status` (offline/idle/counting/active → texture) and `power` (0-15).
  Weak signal on all sides like a redstone block, same value for comparators. Light 7 while active.
  Right click opens the screen on the client via the `HypeBlock.openScreen` hook (common code must not
  touch client classes). Placer becomes owner (`setPlacedBy`).
- `HypeBlockEntity` runs the rule every server tick: required players = owner (source OWNER) or all
  participants; any value missing → OFFLINE, rule reset, power 0. Group value = rounded average or max.
  THRESHOLD: above (>) / below (<) threshold for `delay` seconds → 15, COUNTING while waiting, instant
  reset when the condition breaks. STRENGTH: 1 at `strengthMin` up to 15 at `strengthMax` (0 = no value).
  HEARTBEAT: 2-tick pulse at the group BPM (phase accumulator, not real beats).
- Saved: owner, owner name, participants (UUID + name), settings, revision. Live values (group BPM,
  countdown, per-participant BPM) only go out in the update packet (`getUpdateTag`), synced at most every
  5 ticks and right after every change. `revision` tells an open screen to rebuild.
- `HypeBlockSettings`: immutable record, `clamped()` is applied to everything a client sends.
- Network (`ServerNetworking`): `UpdateSettingsPayload` (owner, ownerless block, or operator level 2),
  `ParticipationPayload` JOIN/LEAVE (anyone, for themselves) and REMOVE (owner/operator, or yourself).
  Players must be within 8 blocks. Nobody can add another player. Max 16 participants.
- Client: `HypeBlockScreen` (settings left, participants with live BPM right; BPM steps 5, Shift 1),
  `LookAtHud` (status line under the crosshair), `StatusText` shared by both.
- Textures are drawn by `tools/make_textures.py` (no dependencies); rerun after changing colours.
- Recipe: iron ingots in the corners, redstone on the sides, comparator in the middle.

## Current state (2026-12-01, v0.1.0 in development)

- Verified by the client game test (`runClientGameTest`): HUD tile, `/hr fake` via chat, client → server
  sync; HypeBlock owner mode IDLE → COUNTING → ACTIVE/15 after the delay, lamp on top lights up, back to
  IDLE under the threshold; output switched by a real click in the screen; signal strength 110 BPM in
  60-160 = 8; heartbeat 120 BPM ≈ 4 pulses in 2 s; participants mode OFFLINE with nobody, ACTIVE after
  joining; OFFLINE when the sensor is gone. Screenshots of HUD, look-at line and all screen modes.
- Verified by hand: API key accepted by HypeRate (101; wrong key 401), dev client connects at start.
- Not yet verified: live `hr_update` values with a real sensor; dedicated server with several players
  (permissions for non-owners, average over real players); German texts in the screen (long labels).
- Sample world done (5 stations, see README). `/hypeblock bpm <player>` and `/hypeblock value <pos>`
  return the BPM as command result for command blocks and data packs.
- Published: repo https://github.com/HypeRate/HypeBlock (public), website https://minecraft.hyperate.io/
  (live, deployed from `site/`), GitHub pre-release v0.1.0 "HypeBlock 0.1.0 Beta" (jar with key + sample
  world ZIP), CurseForge https://www.curseforge.com/minecraft/mc-mods/hypeblock-real-heart-rate-redstone
  (project "HypeBlock – Real Heart Rate Redstone" by HypeRate, file 0.1.0 for Fabric 26.3).
- Landing page `site/` (static, like SusRate): hero with a CSS 3D HypeBlock cube, interactive demo
  (settings screen + tiny world running the same rule as `HypeBlockEntity` at 20 ticks/s with a
  simulated pulse), screenshots, build ideas, expert section, how it works, install, sample world, FAQ.
  Expert mode toggle (top right, saved in localStorage) shows wiring notes on ideas, redstone levels in
  the demo and more command examples. EN in the page, DE in `T.de`. iubenda + Umami like SusRate
  (tracked URL minecraft.hyperate.io). GEO files: robots.txt, sitemap.xml, llms.txt, .well-known/ai.txt,
  ai/*.json; the FAQ is repeated in JSON-LD, llms.txt and ai/faq.json. Download buttons point at
  `releases` (`releases/latest` skips pre-releases); CurseForge buttons in hero, install step, CTA, footer. Preview: `.claude/launch.json` → `site` on port 8766.
- Next: test with a real sensor and on a dedicated server with several players, check the German
  labels in the settings screen; on every release update the jar name/version on the site, README and CurseForge.
