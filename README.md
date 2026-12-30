# BLOCKGUESSR — 6b6t GeoGuessr

> ## ⚠️ DISCLAIMER ⚠️
> The **entirety** of this codebase was made by deepseek v4.1 flash as you can probably tell.
> I made this to experiment with the capabilities of AI, and i didn't see a better way to do it then to have it create an idea i've had for a long time.

A GeoGuessr-style guessing game for **Minecraft: Java Edition** (Fabric), built around the 6b6t spawn world.

You are dropped into a relocated slice of the 6b6t spawn map with no coordinates, no player marker and only **100 blocks** of walking room. Explore the terrain, open the in-game world map, and place your pin where you think you are. Five rounds, 90 seconds each, up to **25,000 points** — then see every guess and real spot drawn on the final map.

![Main menu](docs/screenshots/menu.png)

| Gameplay HUD | Guess map |
|---|---|
| ![Gameplay HUD](docs/screenshots/gameplay.png) | ![Guess map](docs/screenshots/guess_map.png) |

![Final results](docs/screenshots/final_results.png)

## Features

- **100 unique locations** cut from the real 6b6t spawn 10k world snapshot (20,480 × 20,480 blocks). Each game randomly picks 5 distinct spots and avoids repeating the previous game's five when possible.
- **Real 1.21.11 world slices** — every round is a self-contained 961-chunk world with a full 1024 × 1024 rendered map (north up, 20 blocks per pixel).
- **Playable exploration** — adventure mode, 100-block radius from the drop point, server-side position clamping, mobs removed, no fall/weather damage, food locked.
- **Polished custom UI** — animated round results, count-up scoring, dashed guess-to-spot connectors, final-results breakdown, HUD with timer and walk budget, minimap preview, animated loading screen and an optional BLOCKGUESSR main menu.
- **Flexible game flow** — replay from the final screen gets a fresh set of locations; abandoning a round and returning to the menu cleans up properly and lets you start again.
- **Multi-version Fabric support** — one codebase via Stonecutter, with jars for Minecraft 1.21.11 through 26.4.1.
- **No Fabric API required** — only Fabric Loader and Mixin. No world saves are left behind: temporary worlds live in `geoguessr-temp/` and are deleted automatically.

## Requirements

| Minecraft | Java | Fabric Loader |
|---|---|---|
| 1.21.11 | 21 | 0.20.1+ |
| 26.1 – 26.4.1 | 25 | 0.20.1+ |

Client-side only. No Fabric API dependency.

## Installation

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for your Minecraft version.
2. Download the matching `geoguessr-<version>+<minecraft>.jar` from the repository's **Releases** page (or build it from source).
3. Drop the jar into your `.minecraft/mods/` folder and launch the game.

The jar bundles the location pack and map, so no extra downloads are needed.

> The custom BLOCKGUESSR main menu is opt-in and off by default. On the vanilla title screen, click the **`BLOCKGUESSR: OFF`** button in the top-right corner to enable it.

## How to play

1. Click **PLAY**. A game is 5 rounds; every round loads a relocated 961-chunk slice of the world.
2. Look around and explore — you can walk at most 100 blocks from where you spawned. The HUD shows the round, timer, score and remaining walk budget.
3. Press **M** to open the guess map, or use the minimap preview in the bottom-right corner.
   - **Scroll** — zoom toward the cursor
   - **Drag** — pan the map
   - **Click** — place your pin
   - **Space / Enter** — confirm your guess
   - **M / Esc** — close the map without confirming (you can reopen it)
4. When the timer reaches zero, a pin you already placed is submitted automatically; if you have not placed a pin, the round scores 0.
5. After each round, the result screen shows your guess, the real spot, distance and points. After round 5, the final screen maps all five guesses and real spots, with a per-round breakdown.
6. Use **PLAY AGAIN** to start a new game with new locations.

Your best total is saved in `config/geoguessr-best.txt`. The custom menu preference is saved in `config/geoguessr-menu.txt`.

## Scoring

Each round is worth up to **5,000 points**:

```text
score = round(5000 * exp(-distance / S))
S     = 3000 * mapWidth / 10000
```

For the 20,480-block-wide 6b6t map, `S = 6144` blocks:

| Distance | Points |
|---:|---:|
| 0 blocks | 5,000 |
| 500 blocks | 4,609 |
| 1,000 blocks | 4,249 |
| 2,000 blocks | 3,611 |
| 5,000 blocks | 2,216 |
| 10,000 blocks | 982 |
| 15,000 blocks | 435 |

Distance is horizontal only. Maximum game score: **25,000**.

## Supported versions

- **Compiled, unit-tested and built with the 100-location pack:** all 8 nodes — `1.21.11`, `26.1`, `26.1.1`, `26.1.2`, `26.2`, `26.3`, `26.4`, `26.4.1`.
- **Runtime-verified with the full automated selftest (100-location pack):** 1.21.11, 26.1.2, 26.2, 26.4.1. Shared code paths cover 26.1/26.1.1 (same as 26.1.2), 26.3 (same HUD path as 26.2) and 26.4 (same as 26.4.1).

The full matrix is `1.21.11`, `26.1`, `26.1.1`, `26.1.2`, `26.2`, `26.3`, `26.4`, `26.4.1` (Fabric Loader 0.20.1, Loom 1.20.2, Gradle 9.9.4, Stonecutter 0.10.2).

## Building from source

You need JDK 21 (for 1.21.11) and JDK 25 (for 26.1+) installed and detected by Gradle.

```bash
# Build and test one version
./gradlew :1.21.11:build

# Build and test every supported version
./gradlew build

# Launch the development client
./gradlew :1.21.11:runClient
```

On Windows use `gradlew.bat`.

Build outputs go to `versions/<minecraft>/build/libs/`.

> **Location pack:** the generated location pack is not committed (it is ~420 MB of world data). To build a ready-to-play jar, generate the pack into `tools/out/pack` before building. The build automatically bundles it; without it, the mod still compiles and launches but shows "LOCATION PACK MISSING — RUN THE CUTTER".

### Regenerating the location pack

The cutter in `tools/` takes a Java 1.21.11 overworld (legacy `level.dat` + `region/` layout, or 26.1+ `dimensions/minecraft/overworld/` layout), renders the map and cuts safe, featureful, relocated 961-chunk locations:

```bash
./gradlew -p tools runCutter --args="--world /path/to/6b6t-spawn-10k-20261212 \
  --x1 -10240 --z1 -10240 --x2 10240 --z2 10240 \
  --count 100 --out out/pack --seed 6666 --name 6b6t-spawn-10k \
  --map-size 1024 --map-supersample 2 --min-spacing 400"
```

This produces `tools/out/pack/` with `manifest.json`, `map.png` and `locations/loc-01..100.zip`. The bundled 100-location pack was cut from a 6b6t spawn 10k snapshot (world bounds `[-10240, 10240)` on both axes).

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for the pack format, cutter internals, architecture, automated selftests and contributor notes.

## Project layout

```text
src/main/java/dev/geoguessr/
  core/       pure NBT/Anvil readers, relocation, world scrubber, scoring, projection, surface sampler
  game/       pack manifest/source, GeoSession client flow, GeoGameServer authoritative round state
  client/     HUD, map texture, custom screens, shared BLOCKGUESSR UI components
  mixin/      client/server hooks per Stonecutter version
src/test/java/dev/geoguessr/core/   unit tests (24 tests)
tools/        separate Gradle build: location cutter, map renderer, spot finder, stand-in world generator
versions/     Stonecutter per-version properties (1.21.11 … 26.4.1)
.github/      CI workflow
```

## Contributing

Issues and pull requests are welcome. Before opening a PR:

```bash
./gradlew :1.21.11:test
./gradlew :1.21.11:build
```

If you touch shared code or version-specific GUI APIs, also build the affected modern nodes (`./gradlew build`). See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for the automated in-game selftest and Stonecutter rules.

## Credits and disclaimer

- Locations and map are derived from the **6b6t spawn 10k** world snapshot ("ARGUS, Dec 2026"). This project is a fan-made community game and is **not affiliated with or endorsed by 6b6t**.
- Not affiliated with **GeoGuessr**, **Mojang Studios**, or **Microsoft**. "Minecraft" is a trademark of Mojang Synergies AB.
- BLOCKGUESSR branding, UI artwork and all code in this repository are original to this project (see [LICENSE](LICENSE)).

## License

[MIT](LICENSE) © 2026 BLOCKGUESSR contributors
