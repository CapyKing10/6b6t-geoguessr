package dev.geoguessr.game;

import dev.geoguessr.GeoguessrMod;
import dev.geoguessr.client.screen.FinalResultScreen;
import dev.geoguessr.client.screen.GuessMapScreen;
import dev.geoguessr.client.screen.LoadingScreen;
import dev.geoguessr.client.screen.MainMenuScreen;
import dev.geoguessr.client.screen.RoundResultScreen;
import dev.geoguessr.client.ui.ScreenFade;
import dev.geoguessr.client.ui.Theme;
import dev.geoguessr.core.Scoring;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

//~ if >=26.2 'mc.screen' -> 'mc.gui.screen()' as geo_screen
//~ if >=26.2 'mc.setScreen(' -> 'mc.gui.setScreen(' as geo_setscreen
//~ if >=26.2 'Minecraft.getInstance().setScreen(' -> 'Minecraft.getInstance().gui.setScreen(' as geo_setscreen2
//~ if >=26.2 'mc.getOverlay()' -> 'mc.gui.overlay()' as geo_overlay
//~ if >=26.1 'pos.x + dx' -> 'pos.x() + dx' as geo_chunkposx
//~ if >=26.1 'pos.z + dz' -> 'pos.z() + dz' as geo_chunkposz

/**
 * Client-side game flow: chooses rounds, extracts bundled location zips into
 * geoguessr-temp/ (never saves/), opens each temp world and cleans it up.
 */
public final class GeoSession {
    public static final String TEMP_ROOT_NAME = "geoguessr-temp";
    private static final String TEST_AUTOSTART = "geoguessr.test.autostart";
    private static final String TEST_CLAMP = "geoguessr.test.clamp";
    private static final String TEST_AUTO_PLAY = "geoguessr.test.autoPlay";
    private static final String TEST_HOLD_MAP = "geoguessr.test.holdMap";
    private static final String TEST_HOLD_RESULT = "geoguessr.test.holdResult";
    private static final String TEST_HOLD_FINAL = "geoguessr.test.holdFinal";
    private static final String TEST_ROUND_SECONDS = "geoguessr.test.roundSeconds";

    private static LocationPackSource source;
    private static PackManifest manifest;
    private static List<PackManifest.LocationEntry> roundLocations = List.of();
    private static final java.util.Set<String> previousRoundIds = new java.util.HashSet<>();
    private static int roundIndex;
    private static final int[] roundScores = new int[Scoring.ROUNDS];
    private static final GeoGameServer.GuessResult[] roundGuesses = new GeoGameServer.GuessResult[Scoring.ROUNDS];
    private static Path currentSessionDir;
    private static boolean awaitingRoundStart;
    private static int roundReadyTicks;
    private static int lastWarnSecond = -1;
    private static int bestScoreCache = -1;
    private static Boolean customMenuEnabled;
    private static LoadingScreen loadingScreen;
    private static long suppressVanillaScreensUntilNanos;
    private static boolean resultOpened;
    private static boolean loading;
    private static boolean initializedOnClient;
    private static boolean autostartTried;
    private static int autostartWaitTicks;
    private static int testTicks;
    private static boolean clampTestDone;
    private static int autoRoundTicks;
    private static int holdTicks;
    private static net.minecraft.client.gui.screens.Screen autoScreen;
    private static int autoScreenTicks;
    private static boolean autoDone;

    private GeoSession() {
    }

    public static Path tempRoot() {
        return FabricLoader.getInstance().getGameDir().resolve(TEMP_ROOT_NAME).toAbsolutePath().normalize();
    }

    /** Called from the main-menu Play button. */
    public static void startNewGame() {
        if (loading) {
            return;
        }
        if (currentSessionDir != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null || awaitingRoundStart) {
                return; // a round is still active
            }
            // The player quit an earlier round through the vanilla pause menu, which left the
            // session pointers behind. Clean that abandoned world up and let Play start fresh.
            abandonCurrentSession();
        }
        launchNewGame();
    }

    private static void launchNewGame() {
        try {
            source = new BundledPackSource();
            manifest = source.manifest();
            chooseRoundLocations();
            roundIndex = 0;
            java.util.Arrays.fill(roundScores, -1);
            java.util.Arrays.fill(roundGuesses, null);
            openRound();
        } catch (Exception e) {
            loading = false;
            awaitingRoundStart = false;
            GeoguessrMod.LOGGER.error("Could not start GeoGuessr game", e);
            openTitleScreen();
        }
    }

    /** Picks five distinct locations for one game, avoiding the previous game's five when possible. */
    private static void chooseRoundLocations() {
        List<PackManifest.LocationEntry> all = new java.util.ArrayList<>(manifest.locations());
        if (all.isEmpty()) {
            roundLocations = List.of();
            return;
        }
        int need = Math.min(Scoring.ROUNDS, all.size());
        List<PackManifest.LocationEntry> fresh = new java.util.ArrayList<>();
        for (PackManifest.LocationEntry entry : all) {
            if (!previousRoundIds.contains(entry.id())) {
                fresh.add(entry);
            }
        }
        List<PackManifest.LocationEntry> pool = fresh.size() >= need ? fresh : all;
        java.util.Collections.shuffle(pool, java.util.concurrent.ThreadLocalRandom.current());
        List<PackManifest.LocationEntry> chosen = List.copyOf(pool.subList(0, need));
        previousRoundIds.clear();
        StringBuilder ids = new StringBuilder();
        for (PackManifest.LocationEntry entry : chosen) {
            previousRoundIds.add(entry.id());
            if (ids.length() > 0) {
                ids.append(", ");
            }
            ids.append(entry.id());
        }
        roundLocations = chosen;
        GeoguessrMod.LOGGER.info("Selected round locations: {}", ids);
    }

    private static void abandonCurrentSession() {
        Path old = currentSessionDir;
        currentSessionDir = null;
        awaitingRoundStart = false;
        loading = false;
        loadingScreen = null;
        resultOpened = false;
        GeoGameServer.clearPending();
        deleteRecursively(old);
        GeoguessrMod.LOGGER.info("Cleaned up abandoned GeoGuessr session {}", old == null ? "none" : old.getFileName());
    }

    /** Whether BLOCKGUESSR's own main menu replaces the vanilla title screen. Off by default. */
    public static boolean customMenuEnabled() {
        if (customMenuEnabled == null) {
            boolean value = false;
            try {
                Path file = menuSettingFile();
                if (Files.isRegularFile(file)) {
                    value = Files.readString(file).trim().equals("1");
                }
            } catch (Exception e) {
                GeoguessrMod.LOGGER.warn("Could not read custom menu setting", e);
            }
            customMenuEnabled = value;
        }
        return customMenuEnabled;
    }

    public static void setCustomMenuEnabled(boolean enabled) {
        customMenuEnabled = enabled;
        try {
            Path file = menuSettingFile();
            Files.createDirectories(file.getParent());
            Files.writeString(file, enabled ? "1" : "0");
        } catch (Exception e) {
            GeoguessrMod.LOGGER.warn("Could not save custom menu setting", e);
        }
    }

    private static Path menuSettingFile() {
        return FabricLoader.getInstance().getGameDir().resolve("config").resolve("geoguessr-menu.txt");
    }

    /** Opens the configured title screen: vanilla (default) or the custom BLOCKGUESSR menu. */
    public static void openTitleScreen() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(customMenuEnabled() ? new MainMenuScreen() : new TitleScreen());
    }

    /** Final-result "Play Again": close the old temp world, then start again at round 1. */
    public static void playAgain() {
        if (currentSessionDir == null && !awaitingRoundStart) {
            launchNewGame();
            return;
        }
        closeWorldAnd(GeoSession::launchNewGame);
    }

    /** Loads the bundled pack for menus without starting a game. */
    public static void ensurePackLoaded() {
        if (source != null && manifest != null) {
            return;
        }
        try {
            source = new BundledPackSource();
            manifest = source.manifest();
        } catch (Exception e) {
            GeoguessrMod.LOGGER.error("Could not load bundled location pack", e);
        }
    }

    private static Path bestScoreFile() {
        return FabricLoader.getInstance().getGameDir().resolve("config").resolve("geoguessr-best.txt");
    }

    public static int bestScore() {
        if (bestScoreCache >= 0) {
            return bestScoreCache;
        }
        bestScoreCache = 0;
        try {
            Path file = bestScoreFile();
            if (Files.isRegularFile(file)) {
                String text = Files.readString(file).trim();
                bestScoreCache = Math.max(0, Integer.parseInt(text));
            }
        } catch (Exception e) {
            GeoguessrMod.LOGGER.warn("Could not read best score", e);
        }
        return bestScoreCache;
    }

    private static void recordBestScore(int total) {
        int best = bestScore();
        if (total <= best) {
            return;
        }
        bestScoreCache = total;
        try {
            Path file = bestScoreFile();
            Files.createDirectories(file.getParent());
            Files.writeString(file, Integer.toString(total));
        } catch (Exception e) {
            GeoguessrMod.LOGGER.warn("Could not save best score", e);
        }
    }

    public static int totalScore() {
        int total = 0;
        for (int i = 0; i < roundCount(); i++) {
            total += Math.max(0, roundScores[i]);
        }
        return total;
    }

    private static void openRound() throws IOException {
        Minecraft mc = Minecraft.getInstance();
        loading = true;
        awaitingRoundStart = true;
        roundReadyTicks = 0;
        lastWarnSecond = -1;
        resultOpened = false;
        clampTestDone = false;
        testTicks = 0;
        autoRoundTicks = 0;
        holdTicks = 0;
        autoScreen = null;
        autoScreenTicks = 0;
        autoDone = false;
        PackManifest.LocationEntry location = roundLocations.get(roundIndex);
        Path sessionRoot = tempRoot();
        Path savesRoot = mc.gameDirectory.toPath().resolve("saves").toAbsolutePath().normalize();
        Path sessionDir = sessionRoot.resolve(UUID.randomUUID().toString()).normalize();
        if (sessionDir.startsWith(savesRoot) || !sessionDir.startsWith(sessionRoot)) {
            throw new IOException("Refusing temp world path outside " + sessionRoot + ": " + sessionDir);
        }
        Path worldDir = sessionDir.resolve("world");
        Files.createDirectories(worldDir);
        try {
            extractLocation(source, location, worldDir);
        } catch (IOException e) {
            deleteRecursively(sessionDir);
            loading = false;
            throw e;
        }
        currentSessionDir = sessionDir;
        int seconds = Integer.getInteger(TEST_ROUND_SECONDS, Scoring.ROUND_SECONDS);
        PendingRound pending = new PendingRound(roundIndex, source, manifest, location, sessionDir, "world", seconds);
        GeoGameServer.setPending(pending);
        GeoguessrMod.LOGGER.info("Opening temp world for {} at {} (round {})", location.id(), worldDir, roundIndex + 1);
        LevelStorageSource levelSource = LevelStorageSource.createDefault(sessionDir);
        WorldOpenFlows flows = new WorldOpenFlows(mc, levelSource);
        try {
            loadingScreen = new LoadingScreen(roundIndex, roundCount());
            mc.setScreenAndShow(loadingScreen);
            LevelStorageSource.LevelStorageAccess access = levelSource.createAccess("world");
            try {
                net.minecraft.server.packs.repository.PackRepository packs =
                        net.minecraft.server.packs.repository.ServerPacksSource.createPackRepository(access);
                //? if >=26.1 {
                /*com.mojang.serialization.Dynamic<?> unfixed = access.getUnfixedDataTagWithFallback();
                com.mojang.serialization.Dynamic<?> fixed = net.minecraft.util.datafix.DataFixers.getFileFixer().fix(access, unfixed, new net.minecraft.util.worldupdate.UpgradeProgress.Noop());
                net.minecraft.server.WorldStem stem = flows.loadWorldStem(access, fixed, false, packs);
                *///?} else {
                net.minecraft.server.WorldStem stem = flows.loadWorldStem(access.getDataTag(), false, packs);
                //?}
                ((dev.geoguessr.mixin.WorldOpenFlowsInvoker) flows).geoguessr$openWorldDoLoad(access, stem, packs);
            } catch (Exception e) {
                access.safeClose();
                GeoGameServer.clearPending();
                if (sessionDir.equals(currentSessionDir)) {
                    currentSessionDir = null;
                    deleteRecursively(sessionDir);
                }
                loading = false;
                awaitingRoundStart = false;
                GeoguessrMod.LOGGER.error("Failed to open temp world for {}", location.id(), e);
                openTitleScreen();
                return;
            }
        } finally {
            loading = false;
        }
    }

    private static void extractLocation(LocationPackSource pack, PackManifest.LocationEntry location, Path worldDir) throws IOException {
        int entries = 0;
        try (InputStream raw = pack.open(location.zip()); ZipInputStream zip = new ZipInputStream(raw)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                Path target = worldDir.resolve(entry.getName()).normalize();
                if (!target.startsWith(worldDir)) {
                    throw new IOException("Unsafe zip entry " + entry.getName());
                }
                Files.createDirectories(target.getParent());
                Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
                entries++;
            }
        }
        if (!Files.isRegularFile(worldDir.resolve("level.dat"))) {
            throw new IOException("Location zip " + location.zip() + " has no level.dat");
        }
        GeoguessrMod.LOGGER.info("Extracted {} ({} files) from bundle", location.id(), entries);
    }

    /** Called at the end of Minecraft.tick on the client thread. */
    public static void onClientTick(Minecraft mc) {
        if (!initializedOnClient) {
            initializedOnClient = true;
            cleanupStaleTemp();
        }
        if (currentSessionDir != null && !loading && !awaitingRoundStart && mc.level == null
                && (mc.screen instanceof TitleScreen || mc.screen instanceof MainMenuScreen)) {
            abandonCurrentSession();
        }
        if (System.getProperty(TEST_AUTOSTART) != null && !autostartTried && currentSessionDir == null && !loading
                && mc.level == null) {
            autostartWaitTicks++;
            if (autostartWaitTicks >= 20 && mc.screen != null && mc.getOverlay() == null) {
                autostartTried = true;
                GeoguessrMod.LOGGER.info("SELFTEST autostart: starting game from {}",
                        mc.screen.getClass().getSimpleName());
                startNewGame();
                return;
            }
            if (autostartWaitTicks % 60 == 0) {
                GeoguessrMod.LOGGER.info("SELFTEST autostart waiting: screen={} overlay={} ticks={}",
                        mc.screen == null ? "null" : mc.screen.getClass().getSimpleName(),
                        mc.getOverlay() == null ? "null" : mc.getOverlay().getClass().getSimpleName(),
                        autostartWaitTicks);
            }
        }
        GeoGameServer state = currentState(mc);
        if (awaitingRoundStart) {
            handleRoundLoading(mc, state);
            return;
        }
        if (state == null) {
            return;
        }
        // Joining a world can set a late vanilla loading/pause screen just after we hide
        // our loading screen; clear such stray screens briefly so the round clock runs.
        if (System.nanoTime() < suppressVanillaScreensUntilNanos && mc.screen != null && !isOurScreen(mc.screen)) {
            GeoguessrMod.LOGGER.info("Clearing late vanilla screen {} after round start",
                    mc.screen.getClass().getSimpleName());
            mc.setScreen(null);
        }
        updateTimerWarning(state);
        if (System.getProperty(TEST_CLAMP) != null && state.phase() == GeoGameServer.Phase.PLAYING && !clampTestDone) {
            testTicks++;
            if (testTicks == 25) {
                clampTestDone = true;
                state.debugMovePlayer(150.0, 0.0);
            }
        }
        if (System.getProperty(TEST_AUTO_PLAY) != null && state.phase() == GeoGameServer.Phase.PLAYING) {
            runAutoPlay(mc, state);
        }
        if (System.getProperty(TEST_HOLD_MAP) != null && state.phase() == GeoGameServer.Phase.PLAYING) {
            // Visual-test mode: show the HUD first, then leave the guess map open until time runs out.
            holdTicks++;
            if (holdTicks == 120) {
                openGuessMap();
            }
        }
        if (state.phase() == GeoGameServer.Phase.ROUND_OVER && !resultOpened) {
            if (mc.screen instanceof GuessMapScreen guessMap) {
                // Time ran out while the map is open: submit the placed pin (if any) first.
                guessMap.handleTimeUp();
            } else {
                showRoundResult(mc, state);
            }
        }
        if (System.getProperty(TEST_AUTO_PLAY) != null) {
            runAutoAdvance(mc);
        }
    }

    /** Keeps our loading screen up until the client has received and rendered chunks around the drop. */
    private static void handleRoundLoading(Minecraft mc, GeoGameServer state) {
        if (currentSessionDir == null) {
            awaitingRoundStart = false;
            loading = false;
            loadingScreen = null;
            return;
        }
        if (loadingScreen != null && mc.screen != loadingScreen) {
            mc.setScreen(loadingScreen);
        }
        if (state == null || mc.player == null || mc.level == null || !clientChunksReady(mc)) {
            roundReadyTicks = 0;
            return;
        }
        roundReadyTicks++;
        if (roundReadyTicks >= 4) {
            awaitingRoundStart = false;
            loading = false;
            roundReadyTicks = 0;
            loadingScreen = null;
            state.markClientReady();
            ScreenFade.clear();
            mc.setScreen(null);
            ScreenFade.begin();
            suppressVanillaScreensUntilNanos = System.nanoTime() + 1_500_000_000L;
            GeoguessrMod.LOGGER.info("Client chunks rendered for round {}; hiding loading screen", roundIndex + 1);
        }
    }

    private static boolean isOurScreen(net.minecraft.client.gui.screens.Screen screen) {
        return screen instanceof GuessMapScreen || screen instanceof RoundResultScreen || screen instanceof FinalResultScreen
                || screen instanceof LoadingScreen || screen instanceof MainMenuScreen;
    }

    private static boolean clientChunksReady(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return false;
        }
        var pos = mc.player.chunkPosition();
        var source = mc.level.getChunkSource();
        var full = net.minecraft.world.level.chunk.status.ChunkStatus.FULL;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (source.getChunk(pos.x + dx, pos.z + dz, full, false) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void updateTimerWarning(GeoGameServer state) {
        if (state.phase() != GeoGameServer.Phase.PLAYING) {
            return;
        }
        if (state.ticksRemaining() > 200) {
            lastWarnSecond = -1;
            return;
        }
        int seconds = state.secondsRemaining();
        if (seconds > 0 && seconds != lastWarnSecond) {
            lastWarnSecond = seconds;
            Theme.playWarning();
        }
    }

    /** Gated by -Dgeoguessr.test.autoPlay: drives all five rounds through the real screens/server. */
    private static void runAutoPlay(Minecraft mc, GeoGameServer state) {
        autoRoundTicks++;
        PackManifest.LocationEntry entry = roundLocations.get(roundIndex);
        double ax = entry.answer().x();
        double az = entry.answer().z();
        switch (roundIndex) {
            case 0 -> {
                if (autoRoundTicks == 30) {
                    openGuessMap();
                } else if (autoRoundTicks == 40 && mc.screen instanceof GuessMapScreen map) {
                    map.selftestZoomAndPan(2.0, 15, -10);
                    map.selftestPlacePin(ax + 37.5, az - 24.5);
                    map.selftestConfirm();
                }
            }
            case 1 -> {
                if (autoRoundTicks == 20) {
                    openGuessMap();
                } else if (autoRoundTicks == 28 && mc.screen instanceof GuessMapScreen map) {
                    // Leave the pin on the map without confirming: the timer must submit it.
                    map.selftestZoomAndPan(1.0, 10, 10);
                    map.selftestPlacePin(ax - 60.0, az + 80.0);
                }
            }
            case 2 -> {
                // No guess at all: timer expiry must produce 0 points.
            }
            case 3 -> {
                if (autoRoundTicks == 20) {
                    openGuessMap();
                } else if (autoRoundTicks == 28 && mc.screen instanceof GuessMapScreen map) {
                    map.selftestZoomAndPan(-2.0, -12, 8);
                    map.selftestPlacePin(ax, az);
                    map.selftestConfirm();
                }
            }
            case 4 -> {
                if (autoRoundTicks == 20) {
                    openGuessMap();
                } else if (autoRoundTicks == 28 && mc.screen instanceof GuessMapScreen map) {
                    map.selftestPlacePin(ax, az); // time-up auto-submits this pin
                }
            }
            default -> { }
        }
    }

    private static void runAutoAdvance(Minecraft mc) {
        if (autoDone) {
            return;
        }
        if (System.getProperty(TEST_HOLD_RESULT) != null && mc.screen instanceof RoundResultScreen) {
            return; // visual-test mode: keep the round result on screen
        }
        if (System.getProperty(TEST_HOLD_FINAL) != null && mc.screen instanceof FinalResultScreen) {
            return; // visual-test mode: keep the final result on screen
        }
        net.minecraft.client.gui.screens.Screen screen = mc.screen;
        if (screen != autoScreen) {
            autoScreen = screen;
            autoScreenTicks = 0;
        }
        if (!(screen instanceof RoundResultScreen) && !(screen instanceof FinalResultScreen)) {
            return;
        }
        autoScreenTicks++;
        if (autoScreenTicks < 20) {
            return;
        }
        if (screen instanceof FinalResultScreen) {
            int total = 0;
            for (int score : roundScores) {
                total += Math.max(0, score);
            }
            double mapWidth = manifest.map().widthBlocks();
            int[] expected = {
                    Scoring.roundScore(Math.hypot(37.5, 24.5), mapWidth),
                    Scoring.roundScore(Math.hypot(60.0, 80.0), mapWidth),
                    0,
                    Scoring.roundScore(0.0, mapWidth),
                    Scoring.roundScore(0.0, mapWidth)
            };
            boolean scoresOk = java.util.Arrays.equals(roundScores, expected);
            GeoguessrMod.LOGGER.info("SELFTEST scores={} expected={} total={} scoresOk={} mapTextureLoaded={}",
                    java.util.Arrays.toString(roundScores), java.util.Arrays.toString(expected), total, scoresOk,
                    dev.geoguessr.client.MapTexture.isLoaded());
            autoDone = true;
            leaveToTitle();
            long remaining;
            try (Stream<Path> children = Files.list(tempRoot())) {
                remaining = children.count();
            } catch (IOException e) {
                remaining = -1;
            }
            GeoguessrMod.LOGGER.info("SELFTEST COMPLETE screen={} tempDirsRemaining={} scoresOk={}",
                    mc.screen == null ? "null" : mc.screen.getClass().getSimpleName(), remaining, scoresOk);
        } else {
            continueAfterResult();
        }
    }

    /** M keybind: open the guess map while a round is running. */
    public static void openGuessMap() {
        Minecraft mc = Minecraft.getInstance();
        GeoGameServer state = currentState(mc);
        if (state == null || state.phase() != GeoGameServer.Phase.PLAYING || resultOpened || loading) {
            return;
        }
        if (mc.screen != null && !(mc.screen instanceof GuessMapScreen)) {
            return;
        }
        mc.setScreen(new GuessMapScreen());
    }

    /**
     * Stores the guess on the server state and opens the round result screen.
     * A null pin means no guess was placed, which scores 0.
     */
    public static void submitGuessAndShowResult(Double guessX, Double guessZ, boolean timeUp) {
        Minecraft mc = Minecraft.getInstance();
        GeoGameServer state = currentState(mc);
        if (state == null) {
            return;
        }
        if (guessX != null && guessZ != null) {
            boolean accepted = state.submitGuess(guessX, guessZ, timeUp);
            if (!accepted) {
                GeoguessrMod.LOGGER.info("Guess was not accepted (already stored or round not accepting guesses)");
            }
        }
        showRoundResult(mc, state);
    }

    private static void showRoundResult(Minecraft mc, GeoGameServer state) {
        if (resultOpened) {
            return;
        }
        resultOpened = true;
        GeoGameServer.GuessResult guess = state.guess();
        roundGuesses[roundIndex] = guess;
        roundScores[roundIndex] = guess == null ? 0 : guess.score();
        GeoguessrMod.LOGGER.info("FLOW opening round result screen for round {}: guess={} score={}",
                roundIndex + 1, guess == null ? "none" : "(" + String.format("%.1f", guess.x()) + "," + String.format("%.1f", guess.z()) + ")",
                roundScores[roundIndex]);
        mc.setScreen(new RoundResultScreen(roundIndex, roundLocations.get(roundIndex), guess));
    }

    public static GeoGameServer currentState(Minecraft mc) {
        return GeoGameServer.state(mc.getSingleplayerServer());
    }

    /** RoundResultScreen "Next round" (or "Final results" on the last round). */
    public static void continueAfterResult() {
        Minecraft mc = Minecraft.getInstance();
        if (roundIndex + 1 < roundCount()) {
            int next = roundIndex + 1;
            closeWorldAnd(() -> {
                roundIndex = next;
                try {
                    openRound();
                } catch (Exception e) {
                    loading = false;
                    awaitingRoundStart = false;
                    GeoguessrMod.LOGGER.error("Could not open next round", e);
                    openTitleScreen();
                }
            });
        } else {
            int total = totalScore();
            recordBestScore(total);
            GeoguessrMod.LOGGER.info("FLOW opening final result screen: total={} best={}", total, bestScore());
            mc.setScreen(new FinalResultScreen());
        }
    }

    public static void leaveToTitle() {
        closeWorldAnd(GeoSession::openTitleScreen);
    }

    private static void closeWorldAnd(Runnable next) {
        Minecraft mc = Minecraft.getInstance();
        Path oldSession = currentSessionDir;
        currentSessionDir = null;
        resultOpened = false;
        GeoGameServer.clearPending();
        // Stop the integrated server first: otherwise disconnectFromWorld can wait forever
        // for a paused singleplayer server that still has its result screen open.
        var integrated = mc.getSingleplayerServer();
        if (integrated != null) {
            integrated.halt(false);
        }
        mc.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(
                net.minecraft.network.chat.Component.literal("Loading...")), false);
        deleteRecursively(oldSession);
        next.run();
    }

    private static void cleanupStaleTemp() {
        Path root = tempRoot();
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> children = Files.list(root)) {
            for (Path child : children.toList()) {
                deleteRecursively(child);
            }
        } catch (IOException e) {
            GeoguessrMod.LOGGER.warn("Could not clean stale temp worlds", e);
        }
    }

    public static void deleteRecursively(Path target) {
        if (target == null) {
            return;
        }
        Path normalized = target.toAbsolutePath().normalize();
        Path root = tempRoot();
        Path saves = FabricLoader.getInstance().getGameDir().resolve("saves").toAbsolutePath().normalize();
        if (!normalized.startsWith(root) || normalized.equals(root) || normalized.startsWith(saves)) {
            GeoguessrMod.LOGGER.warn("Refusing to delete non-temp path {}", normalized);
            return;
        }
        if (!Files.exists(normalized)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(normalized)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            GeoguessrMod.LOGGER.warn("Could not delete temp world {}", normalized, e);
        }
    }

    public static LocationPackSource source() { return source; }
    public static PackManifest manifest() { return manifest; }
    public static int roundIndex() { return roundIndex; }
    public static List<PackManifest.LocationEntry> roundLocations() { return roundLocations; }
    public static int roundCount() { return roundLocations.isEmpty() ? (manifest == null ? 0 : Math.min(Scoring.ROUNDS, manifest.locations().size())) : roundLocations.size(); }
    public static int[] roundScores() { return roundScores; }
    public static GeoGameServer.GuessResult[] roundGuesses() { return roundGuesses; }
    public static boolean isLoading() { return loading; }
}
