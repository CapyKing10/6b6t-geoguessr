# Development notes

Technical reference for working on BLOCKGUESSR (6b6t GeoGuessr).

## Environment

- Gradle wrapper: 9.9.4, Stonecutter 0.10.2, Fabric Loom 1.20.2.
- Minecraft matrix: `1.21.11`, `26.1`, `26.1.1`, `26.1.2`, `26.2`, `26.3`, `26.4`, `26.4.1`.
- Fabric Loader: 0.20.1 for every node. No Fabric API dependency.
- Java: 21 for 1.21.11 (obfuscated, Loom remap plugin); 25 for 26.1+ (unobfuscated, Loom non-remap plugin).
- Mappings: Mojang official mappings for 1.21.11; 26.1+ ships unobfuscated with native names.

The Stonecutter active version defaults to `1.21.11` (`stonecutter.gradle`). The canonical source in `src/` is the 1.21.11 branch; newer-version variants use `//? if` blocks and named `//~ if` replacement directives.

## Commands

```bash
./gradlew :1.21.11:build                 # build + unit tests for one node
./gradlew build                          # build + unit tests for all 8 nodes
./gradlew :1.21.11:test                  # unit tests only
./gradlew :1.21.11:runClient             # development client
./gradlew -p tools test                  # core unit tests through the tools build
```

Outputs: `versions/<minecraft>/build/libs/geoguessr-<version>+<minecraft>.jar`.

### Location pack and the build

`build.gradle` copies `tools/out/pack` into every jar at `assets/geoguessr/pack/` when that directory exists. For 26.4+ it also copies `map.png` to `assets/geoguessr/textures/gui/pack_map.png` (newer versions load GUI textures through the resource manager).

`tools/out/` is gitignored. The location pack is generated data and is not part of the repository; run the cutter before building a jar that should be playable. Without a pack the mod compiles and launches but the main menu reports `LOCATION PACK MISSING - RUN THE CUTTER`.

## Location pack format

```text
tools/out/pack/
  manifest.json
  map.png
  locations/
    loc-01.zip
    ...
    loc-100.zip
```

`manifest.json`:

```json
{
  "format": 1,
  "name": "6b6t-spawn-10k",
  "map": {
    "image": "map.png",
    "x1": -10240, "z1": -10240, "x2": 10240, "z2": 10240,
    "widthBlocks": 20480, "depthBlocks": 20480,
    "widthPx": 1024, "heightPx": 1024,
    "scale": 6144.0
  },
  "locations": [
    {
      "id": "loc-01",
      "zip": "locations/loc-01.zip",
      "answer": {"x": 0.5, "y": 64.0, "z": 0.5},
      "spawn": {"x": 0.5, "y": 64.0, "z": 0.5},
      "fakeSpawn": {"x": 0.5, "y": 64.0, "z": 0.5},
      "regionOffset": {"x": 0, "z": 0},
      "layout": "legacy",
      "chunks": 961
    }
  ]
}
```

Each location zip contains `location.json`, `level.dat`, `region/*.mca` and optional `entities/*.mca`. Every location is a 31×31 chunk square (961 chunks = enough for the 100-block walk radius plus 8 view-distance chunks). Whole-region offsets are random multiples of 512 blocks, so all chunk/block/entity coordinates and `level.dat` spawn data are shifted consistently.

The loader writes each extracted location to `<gameDir>/geoguessr-temp/<uuid>/world`, opens it with `WorldOpenFlows` (bypassing experimental/backup prompts via `WorldOpenFlowsInvoker`), and deletes it when the round ends or is abandoned. The delete guard refuses paths outside the temp root or inside `saves/`.

On 26.1+, `DataFixers.getFileFixer()` upgrades the bundled legacy 1.21.11 world and moves its data to the modern `dimensions/minecraft/overworld/` layout before loading.

## Cutter internals (`tools/`)

The cutter targets large worlds without loading them fully into memory:

- `WorldSource` indexes region headers (4 KiB per region) and reads single chunks by random access.
- `SurfaceChunk` samples palette-packed block data without decoding entire chunk sections.
- `MapRenderer` processes region files in parallel with per-worker chunk caches, 2×2 supersampling, landmark priority (thin obsidian/lava/build features survive downsampling), and hillshading. It uses the shared `MapProjection` pixel-to-block rule.
- `SpotFinder` selects locations using stratified random sampling and checks: open-sky non-fluid solid surface, three air blocks of headroom, solid support, not enclosed, all 31×31 required chunks present; rejects flat obsidian/crying-obsidian/netherite/bedrock roofs; requires nearby lava, ≥3 varied artificial materials, coastline, or varied natural terrain; enforces `--min-spacing`. The bundled 100-spot pack used seed `6666`, `--min-spacing 400` (actual closest pair 404.8 blocks).
- `CutterMain` extracts and relocates each location (whole-region shifts), scrubs player/map/sign/command/text data, and writes the zip, map, and manifest.

Typical run on the 20k × 20k 6b6t world takes ~3 minutes (map rendering ~62 s, spot search ~18 s, extraction ~90 s) and peaks well below 2 GB heap.

### Cutter CLI

```text
--world <dir>            overworld root (legacy world dir or modern dimensions/minecraft/overworld)
--x1 --z1 --x2 --z2      map bounds in blocks, x2/z2 exclusive
--out <dir>              output pack directory
--count <n>              number of locations (default 20)
--seed <long>            deterministic seed (default 6666)
--name <string>          manifest name
--map-size <px>          map width in pixels (default 1024)
--map-supersample <1-4>  supersampling factor (default 2)
--min-spacing <blocks>   minimum distance between chosen locations (default 300)
--fake-region-range <n>  maximum region shift for relocation (default 512)
--map-only               render map.png only
```

## Scoring

In `dev.geoguessr.core.Scoring`:

```text
score = round(5000 * exp(-max(0, distance) / S))
S     = REFERENCE_SCALE * mapWidth / 10000   with REFERENCE_SCALE = 3000
```

Clamped to 0..5000. Distance is horizontal (`hypot`). The 20,480-wide 6b6t map gives `S = 6144`. Tests live in `src/test/java/dev/geoguessr/core/ScoringTest.java`.

## Game flow and round state

- `GeoSession` chooses 5 distinct locations from the pack at game start (`roundLocations`), excluding the previous game's five when at least five alternatives exist. Loading, result and final screens always read this selection, not the raw manifest order.
- `GeoGameServer` is created when the integrated server receives the `PendingRound` set by `GeoSession`. It applies game rules on first tick, teleports the player to the relocated drop, waits for the client to report full chunks around the drop (`markClientReady`), then starts the timer.
- Movement is clamped server-side to 100 blocks from the drop. Guesses are scored server-side in `submitGuess(x, z, timeUp)`. A placed pin may be submitted once after time expires (`timeUp = true`).
- Leaving a round through the vanilla pause menu leaves `mc.level == null` on the title/main-menu screen. `GeoSession.onClientTick()` and `startNewGame()` detect that abandoned session, delete its temp world and clear pending/loading state so PLAY works again.
- `FinalResultScreen` and result screens map markers from `GeoSession.roundLocations()`.

## Automated selftest and visual modes

All test modes are opt-in Gradle properties and never active in normal runs.

### Functional selftest

Launch detached (Gradle cancels `runClient` if the launching shell exits foreground):

```powershell
Start-Process cmd.exe '/c .\gradlew.bat --offline -PgeoTest -PgeoTestSeconds=5 :1.21.11:runClient -q > tools\out\selftest.log 2>&1'
```

`-PgeoTest` sets `geoguessr.test.autostart=true`, `clamp=true`, `autoPlay=true`, `roundSeconds=5`. It drives five rounds through the real screens and server: offset pin on map, pin left on map + timeout submit, no guess, exact pin, exact pin + timeout submit. It verifies scores against `Scoring.roundScore` using the manifest width, checks the map texture loaded, returns to the menu and checks temp cleanup.

Expected real-pack output (100 locations, `S = 6144`):

```text
Selected round locations: loc-..., loc-..., loc-..., loc-..., loc-...
SELFTEST scores=[4964, 4919, 0, 5000, 5000] expected=[4964, 4919, 0, 5000, 5000] total=19883 scoresOk=true mapTextureLoaded=true
SELFTEST COMPLETE screen=TitleScreen tempDirsRemaining=0 scoresOk=true
```

(`screen=MainMenuScreen` appears instead when the optional custom main menu is enabled.)

Inspect `versions/<mc>/run/logs/latest.log` for the result. Afterward stop Gradle with `./gradlew --stop` and close any leftover Minecraft process.

### Visual check modes

- `-PgeoHold`: auto-start, `holdMap=true`, 14 s rounds. HUD appears first, the guess map opens at ~6 s and stays open.
- `-PgeoVisual`: `autoPlay=true`, `holdResult=true`, round 1 result stays on the animated `RoundResultScreen`.
- `-PgeoFinal`: `autoPlay=true`, `holdFinal=true`; plays all five rounds and stops on `FinalResultScreen`.

## Porting / Stonecutter notes

- Node builds skip `mappings loom.officialMojangMappings()` for >=26.1 and use `implementation` instead of `modImplementation` for the loader dependency (non-remap Loom has no `modImplementation`).
- Active 1.21.11 source is canonical; inactive branches are commented. If raw `//? if` blocks are edited, run `./gradlew stonecutterSwitchTo1.21.11` before compiling 1.21.11.
- Never put bare `//` comment lines inside an active conditional branch; put prose comments outside the branch.
- GUI API matrix:
  - `<26.1`: `GuiGraphics`, `drawString`, `drawCenteredString`, `Screen.render(GuiGraphics,int,int,float)`, `Gui.render(GuiGraphics, DeltaTracker)`.
  - `26.1–26.2`: `GuiGraphicsExtractor`, `text`, `centeredText`, `Screen.extractRenderState(GuiGraphicsExtractor,int,int,float)`, `Gui.extractRenderState(GuiGraphicsExtractor, DeltaTracker)`.
  - `26.2–26.3`: screen access moved to `mc.gui.screen()/setScreen()/overlay()`; `InputConstants.isKeyDown(int)` starts at 26.3.
  - `26.2–26.3`: HUD moved to `Hud.extractRenderState(GuiGraphicsExtractor, DeltaTracker)` and `Gui.extractRenderState` no longer receives a graphics buffer; uses `geoguessr.modern.mixins.json` + `HudMixin`, excludes `GuiMixin` via `${gui_mixin}`. (`26.1.x` still uses `GuiMixin`.)
  - `26.4+`: `Screen.extractRenderState(GuiGraphicsExtractor)` (1 arg), `Hud.extractRenderState(GuiGraphicsExtractor)`, `GuiPipeline.TEXTURED` instead of `RenderPipelines.GUI_TEXTURED`, `TextureManager.getTexture(identifier)` loads `assets/<ns>/textures/...png` from the resource manager, and LWJGL GLFW is not on the compile classpath (use numeric key codes + `InputConstants.isKeyDown(int)`).
- Text colors must be full ARGB with alpha `0xFF`. `0xRRGGBB` has alpha 0 and renders invisible on both `GuiGraphics.drawString` and modern `GuiGraphicsExtractor.text/centeredText`.
- `build.gradle` expands `${version}`, `${minecraft_version}`, `${loader_version}`, `${java_version}`, `${mixin_compat}`, `${minecraft_constraint}`, `${extra_mixins}`, `${gui_mixin}` in resources.

## Testing notes

- Core unit tests cover scoring, relocation, world scrubber, NBT, Anvil region files, chunk blocks, world layouts and map projection (24 tests).
- `MapProjection` defines the single pixel↔block rule used by the renderer and UI: pixel `(px, py)` samples block `floor(min + (px + 0.5) * blocks / pixels)`; image top is minimum Z (north), left is minimum X (west).
- A full-map orientation check can be done with the helper described in the project history: compare corner pixels `(0,0)`, `(1023,0)`, `(0,1023)`, `(1023,1023)`, origin pixel `(512,512)` and `(511,511)` against the world blocks under the projection and against `MapRenderer.colorFor`.
