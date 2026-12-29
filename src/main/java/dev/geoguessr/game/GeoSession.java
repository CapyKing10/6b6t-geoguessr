package dev.geoguessr.game;

import dev.geoguessr.GeoguessrMod;
import dev.geoguessr.client.screen.FinalResultScreen;
import dev.geoguessr.client.screen.RoundResultScreen;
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
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Client-side game flow: chooses rounds, extracts bundled location zips into
 * geoguessr-temp/ (never saves/), opens each temp world and cleans it up.
 */
public final class GeoSession {
    public static final String TEMP_ROOT_NAME = "geoguessr-temp";
    private static final String TEST_AUTOSTART = "geoguessr.test.autostart";
    private static final String TEST_CLAMP = "geoguessr.test.clamp";
    private static final String TEST_ROUND_SECONDS = "geoguessr.test.roundSeconds";

    private static LocationPackSource source;
    private static PackManifest manifest;
    private static int roundIndex;
    private static final int[] roundScores = new int[Scoring.ROUNDS];
    private static Path currentSessionDir;
    private static boolean resultOpened;
    private static boolean loading;
    private static boolean initializedOnClient;
    private static boolean autostartTried;
    private static int testTicks;
    private static boolean clampTestDone;

    private GeoSession() {
    }

    public static Path tempRoot() {
        return FabricLoader.getInstance().getGameDir().resolve(TEMP_ROOT_NAME).toAbsolutePath().normalize();
    }

    /** Called from the title-screen button. */
    public static void startNewGame() {
        if (loading || currentSessionDir != null) {
            return;
        }
        try {
            source = new BundledPackSource();
            manifest = source.manifest();
            roundIndex = 0;
            java.util.Arrays.fill(roundScores, -1);
            openRound();
        } catch (Exception e) {
            loading = false;
            GeoguessrMod.LOGGER.error("Could not start GeoGuessr game", e);
            Minecraft.getInstance().setScreen(new TitleScreen());
        }
    }

    private static void openRound() throws IOException {
        Minecraft mc = Minecraft.getInstance();
        loading = true;
        resultOpened = false;
        clampTestDone = false;
        testTicks = 0;
        PackManifest.LocationEntry location = manifest.locations().get(roundIndex);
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
        WorldOpenFlows flows = new WorldOpenFlows(mc, LevelStorageSource.createDefault(sessionDir));
        flows.openWorld("world", () -> {
            GeoguessrMod.LOGGER.error("Failed to open temp world for {}", location.id());
            GeoGameServer.clearPending();
            if (sessionDir.equals(currentSessionDir)) {
                currentSessionDir = null;
                deleteRecursively(sessionDir);
            }
            loading = false;
            mc.setScreen(new TitleScreen());
        });
        loading = false;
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
        if (System.getProperty(TEST_AUTOSTART) != null && !autostartTried && mc.screen instanceof TitleScreen
                && mc.getOverlay() == null && currentSessionDir == null && !loading) {
            autostartTried = true;
            GeoguessrMod.LOGGER.info("SELFTEST autostart: starting game from title screen");
            startNewGame();
            return;
        }
        GeoGameServer state = currentState(mc);
        if (state == null) {
            return;
        }
        if (System.getProperty(TEST_CLAMP) != null && state.phase() == GeoGameServer.Phase.PLAYING && !clampTestDone) {
            testTicks++;
            if (testTicks == 25) {
                clampTestDone = true;
                state.debugMovePlayer(150.0, 0.0);
            }
        }
        if (state.phase() == GeoGameServer.Phase.ROUND_OVER && !resultOpened) {
            resultOpened = true;
            GeoguessrMod.LOGGER.info("SELFTEST/FLOW opening round result screen for round {}", roundIndex + 1);
            mc.setScreen(new RoundResultScreen(roundIndex, manifest.locations().get(roundIndex).id(),
                    state.maximumDistance(), state.clamps()));
        }
    }

    public static GeoGameServer currentState(Minecraft mc) {
        return GeoGameServer.state(mc.getSingleplayerServer());
    }

    /** RoundResultScreen "Next round" (or "Final results" on the last round). */
    public static void continueAfterResult() {
        Minecraft mc = Minecraft.getInstance();
        if (roundIndex + 1 < Math.min(Scoring.ROUNDS, manifest.locations().size())) {
            int next = roundIndex + 1;
            closeWorldAnd(() -> {
                roundIndex = next;
                try {
                    openRound();
                } catch (Exception e) {
                    loading = false;
                    GeoguessrMod.LOGGER.error("Could not open next round", e);
                    mc.setScreen(new TitleScreen());
                }
            });
        } else {
            mc.setScreen(new FinalResultScreen());
        }
    }

    public static void leaveToTitle() {
        closeWorldAnd(() -> Minecraft.getInstance().setScreen(new TitleScreen()));
    }

    private static void closeWorldAnd(Runnable next) {
        Minecraft mc = Minecraft.getInstance();
        Path oldSession = currentSessionDir;
        currentSessionDir = null;
        resultOpened = false;
        GeoGameServer.clearPending();
        mc.disconnect(null, false);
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

    public static PackManifest manifest() { return manifest; }
    public static int roundIndex() { return roundIndex; }
    public static int roundCount() { return manifest == null ? 0 : Math.min(Scoring.ROUNDS, manifest.locations().size()); }
    public static int[] roundScores() { return roundScores; }
    public static boolean isLoading() { return loading; }
}
