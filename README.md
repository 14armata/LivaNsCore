# LivaNsCore

A Minecraft **1.21.11** server engine built on [Leaf](https://github.com/Winds-Studio/Leaf) (a Paper fork), made for large
**Towny** and **PvP** servers. Every Bukkit, Spigot and Paper plugin keeps working: LivaNsCore only adds performance,
admin tools and protection on top.

> Status: early. Tested on every change in CI with a real server and 8 popular plugins (Towny, EssentialsX, LuckPerms,
> WorldEdit, CoreProtect, ViaVersion, PlaceholderAPI, Chunky). Not yet battle-tested on a large live server.
> The console and in-game texts are currently Turkish; English is planned as the default language.

## Features

**PvP**
- **Instant knockback sync**: fixes [MC-297196](https://bugs.mojang.com/browse/MC-297196), where the attacker sees the
  victim's knockback 1-3 ticks late.
- **PvP profile**: chunk sending, player data saving and mob pathfinding run off the main thread.
- **War mode**: when 6+ players fight near each other, the engine temporarily lowers simulation distance and natural
  mob spawning so the tick budget goes to the fight, then restores everything 60 seconds after it ends.

**Performance**
- **Auto-pilot**: if the server stays slow for 30 seconds, it lowers simulation distance, natural spawning and view
  distance step by step, and restores them after 60 seconds of calm. Runtime only, config files are never touched.
- **Live plugin cost meter** (`/lvn pluginler`): main-thread time per plugin (event listeners and scheduled tasks),
  always on, about two `System.nanoTime()` calls per call.
- **Lag finder** (`/lvn lag`, `/lvn harita`): the most crowded chunks, with click-to-teleport and particle outlines.

**Operations**
- **Seamless restart** (`/lvn restart`, experimental): players are held on the same port by a tiny waiting server while the engine
  restarts, then transferred back automatically. No disconnect screen.
- **Discord notifications** with only a webhook URL (no bot, no plugin): start/stop, lag, bot attacks, big fights,
  freezes and crashes, backups, weekly report.
- **Automatic world backups** without freezing the server (`/lvn yedek`).
- **Freeze and crash reports**: if the server stops ticking for 15 seconds, the engine names the plugin and line the
  main thread is stuck in.
- **Lag diagnosis** for a player (`/lvn neden <player>`): connection, server or crowded surroundings.
- **Bot shield**: if many never-seen accounts join within 10 seconds, new accounts are refused for a while; players
  who joined before are never affected.
- **X-ray shield**: Paper's built-in anti-xray is enabled in every world.
- Colored console with a startup info box; Windows `cmd` supported.

All features can be turned off in `config/leaf-global.yml` under `misc.livans` and `gameplay-mechanisms.livans-pvp`.

## Commands

`/livans` (alias `/lvn`, permission `livans.komut`, default: OP): `durum`, `lag`, `harita`, `pluginler`, `otopilot`,
`kalkan`, `savas`, `restart`, `yedek`, `discord`, `neden`, `rapor`, `oyuncu`, `jarguard`.

## Install

1. Download `livanscore-1.21.11.jar` from the latest successful
   [Actions run](../../actions/workflows/motor.yml) (artifact `livanscore-1.21.11`).
2. Replace your server jar with it. Java 21 or newer.
3. Optional on Windows: use the included `baslat.bat` (UTF-8 console, auto restart). Edit `JAR=` and `RAM=`.

## Build

The engine is built in GitHub Actions (`.github/workflows/motor.yml`):

```bash
motor/build.sh   # clones Leaf at the pinned commit (motor/upstream.env), applies motor/patches and
                 # motor/kaynak-yamalari, builds the paperclip jar and embeds the LivaNsCore agent
```

- `motor/patches/`: patches on top of the Leaf repository (`git am`).
- `motor/kaynak-yamalari/`: small patches on the applied Minecraft/Paper sources.
- `motor/livans-ajan/`: the startup agent (console, log translation, seamless-restart waiting server). JDK only.
- Tests: `motor/livans-ajan/test/run-tests.sh`, `motor/test/smoke.sh`, `motor/test/uyumluluk.sh`.

## LivaNs-JarGuard (optional, closed source)

LivaNs-JarGuard is a separate, closed-source plugin scanner that checks every plugin jar for backdoors before the
server loads it. It is not part of this repository. If `livans/LivaNs-JarGuard.jar` exists, LivaNsCore loads it at
startup; otherwise the engine runs without it.

## License

[GPLv3](LICENSE), like Paper and Leaf, which LivaNsCore is based on.
