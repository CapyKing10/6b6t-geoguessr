package dev.geoguessr.game;

import dev.geoguessr.GeoguessrMod;
import dev.geoguessr.core.Scoring;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-authoritative round state. Lives on the integrated server and is
 * ticked from a MinecraftServer mixin. The singleplayer client reads it only
 * for HUD/result display; all rules and movement clamping happen here.
 */
public final class GeoGameServer {
    public enum Phase { WAITING_FOR_PLAYER, PLAYING, ROUND_OVER }

    /** The submitted guess and its server-computed score. Null until a guess exists. */
    public record GuessResult(double x, double z, double distance, int score, boolean timeUp) {
    }

    private static final int ROUND_TICKS = Scoring.ROUND_SECONDS * 20;
    private static final double LIMIT = Scoring.WALK_LIMIT;
    private static final double LIMIT_EPSILON = 1.0e-4;
    private static final Map<MinecraftServer, GeoGameServer> STATES = new IdentityHashMap<>();
    private static PendingRound pending;

    private final MinecraftServer server;
    private final PendingRound round;
    private final ServerLevel level;
    private final double dropX;
    private final double dropY;
    private final double dropZ;

    private volatile Phase phase = Phase.WAITING_FOR_PLAYER;
    private ServerPlayer player;
    private volatile int ticksRemaining = ROUND_TICKS;
    private volatile double currentDistance;
    private volatile double maximumDistance;
    private double lastValidX;
    private double lastValidY;
    private double lastValidZ;
    private boolean rulesApplied;
    private boolean clientReady;
    private volatile long clamps;
    private volatile GuessResult guess;

    private GeoGameServer(MinecraftServer server, PendingRound round) {
        this.server = server;
        this.round = round;
        this.level = server.overworld();
        this.dropX = round.location().fakeSpawn().x();
        this.dropY = round.location().fakeSpawn().y();
        this.dropZ = round.location().fakeSpawn().z();
        this.lastValidX = dropX;
        this.lastValidY = dropY;
        this.lastValidZ = dropZ;
    }

    /** Called by the client loader before opening the temporary world. */
    public static void setPending(PendingRound pendingRound) {
        pending = pendingRound;
    }

    public static GeoGameServer state(MinecraftServer server) {
        return server == null ? null : STATES.get(server);
    }

    public static void onServerTick(MinecraftServer server) {
        GeoGameServer state = STATES.get(server);
        if (state == null) {
            PendingRound next = pending;
            if (next == null) {
                return;
            }
            pending = null;
            state = new GeoGameServer(server, next);
            STATES.put(server, state);
        }
        state.tick();
    }

    /**
     * Server-side guess submission. A normal guess is only accepted while the
     * round is running; when the timer has just expired a pin that was already
     * placed on the open map may still be submitted once (timeUp=true).
     */
    public synchronized boolean submitGuess(double guessX, double guessZ, boolean timeUp) {
        if (guess != null || phase == Phase.WAITING_FOR_PLAYER) {
            return false;
        }
        if (!timeUp && phase != Phase.PLAYING) {
            return false;
        }
        PackManifest.MapInfo map = round.manifest().map();
        double gx = Math.max(map.x1(), Math.min(map.x2(), guessX));
        double gz = Math.max(map.z1(), Math.min(map.z2(), guessZ));
        double distance = Scoring.distance(gx, gz, round.location().answer().x(), round.location().answer().z());
        int score = Scoring.roundScore(distance, map.widthBlocks());
        guess = new GuessResult(gx, gz, distance, score, timeUp);
        phase = Phase.ROUND_OVER;
        GeoguessrMod.LOGGER.info("Guess stored: round={} guess=({},{}) timeUp={} distance={} score={}",
                round.roundIndex() + 1, String.format("%.1f", gx), String.format("%.1f", gz), timeUp,
                String.format("%.1f", distance), score);
        return true;
    }

    public synchronized GuessResult guess() {
        return guess;
    }

    public static void onServerStopped(MinecraftServer server) {
        GeoGameServer removed = STATES.remove(server);
        if (removed != null) {
            GeoguessrMod.LOGGER.info("GeoGuessr server state stopped (round {})", removed.round.roundIndex() + 1);
        }
    }

    public static void clearPending() {
        pending = null;
    }

    private synchronized void tick() {
        if (level == null) {
            return;
        }
        if (!rulesApplied) {
            applyRules();
            rulesApplied = true;
        }
        if (phase == Phase.WAITING_FOR_PLAYER) {
            List<ServerPlayer> players = server.getPlayerList().getPlayers();
            if (players.isEmpty()) {
                return;
            }
            if (player == null) {
                player = players.get(0);
                dropPlayerAtStart(player);
                GeoguessrMod.LOGGER.info("Round {} world ready: player at drop, waiting for client chunks",
                        round.roundIndex() + 1);
            }
            if (!clientReady) {
                return;
            }
            startTimer();
        }
        if (phase != Phase.PLAYING || player == null) {
            return;
        }
        if (player.isRemoved() || player.level() != level) {
            phase = Phase.ROUND_OVER;
            return;
        }
        keepPlayerSafe(player);
        if (server.getTickCount() % 20 == 0) {
            removeMobs();
        }

        double dx = player.getX() - dropX;
        double dz = player.getZ() - dropZ;
        double distance = Math.hypot(dx, dz);
        if (distance > LIMIT + LIMIT_EPSILON) {
            clamps++;
            player.teleportTo(lastValidX, lastValidY, lastValidZ);
            player.setDeltaMovement(0.0, Math.min(0.0, player.getDeltaMovement().y), 0.0);
            if (clamps <= 3 || clamps % 20 == 0) {
                GeoguessrMod.LOGGER.info("Movement limit enforced: attempted {} blocks from drop, clamped to {} (clamp #{})",
                        String.format("%.2f", distance), String.format("%.2f", Math.hypot(lastValidX - dropX, lastValidZ - dropZ)), clamps);
            }
            distance = Math.min(distance, Math.hypot(lastValidX - dropX, lastValidZ - dropZ));
        } else {
            lastValidX = player.getX();
            lastValidY = player.getY();
            lastValidZ = player.getZ();
        }
        currentDistance = distance;
        maximumDistance = Math.max(maximumDistance, distance);

        ticksRemaining--;
        if (ticksRemaining <= 0) {
            ticksRemaining = 0;
            phase = Phase.ROUND_OVER;
            GeoguessrMod.LOGGER.info("Round {} timer finished: maxDistance={} clamps={}",
                    round.roundIndex() + 1, String.format("%.2f", maximumDistance), clamps);
        }
    }

    /** Called by the client loading screen once the chunks around the drop are rendered. */
    public synchronized void markClientReady() {
        if (phase == Phase.WAITING_FOR_PLAYER) {
            clientReady = true;
        }
    }

    private void startTimer() {
        int seconds = round.roundSeconds() > 0 ? round.roundSeconds() : Scoring.ROUND_SECONDS;
        ticksRemaining = seconds * 20;
        phase = Phase.PLAYING;
        GeoguessrMod.LOGGER.info("Round {} started: location={} drop=({}, {}, {}) seconds={} roundTicks={}",
                round.roundIndex() + 1, round.location().id(), dropX, dropY, dropZ, seconds, ticksRemaining);
    }

    private void dropPlayerAtStart(ServerPlayer target) {
        target.setGameMode(GameType.ADVENTURE);
        var abilities = target.getAbilities();
        abilities.invulnerable = true;
        abilities.mayBuild = false;
        abilities.flying = false;
        abilities.mayfly = false;
        abilities.instabuild = false;
        target.onUpdateAbilities();
        target.getInventory().clearContent();
        target.getFoodData().setFoodLevel(20);
        target.getFoodData().setSaturation(5.0f);
        target.setHealth(target.getMaxHealth());
        target.teleportTo(dropX, dropY, dropZ);
        target.setDeltaMovement(0.0, 0.0, 0.0);
        lastValidX = dropX;
        lastValidY = dropY;
        lastValidZ = dropZ;
    }

    private void keepPlayerSafe(ServerPlayer target) {
        if (target.gameMode.getGameModeForPlayer() != GameType.ADVENTURE) {
            target.setGameMode(GameType.ADVENTURE);
        }
        var abilities = target.getAbilities();
        if (!abilities.invulnerable || abilities.mayBuild || abilities.flying || abilities.instabuild) {
            abilities.invulnerable = true;
            abilities.mayBuild = false;
            abilities.flying = false;
            abilities.mayfly = false;
            abilities.instabuild = false;
            target.onUpdateAbilities();
        }
        target.getFoodData().setFoodLevel(20);
        target.getFoodData().setSaturation(5.0f);
        if (target.getHealth() < target.getMaxHealth()) {
            target.setHealth(target.getMaxHealth());
        }
        if (target.getY() < level.getMinY() - 32) {
            target.teleportTo(dropX, dropY, dropZ);
        }
    }

    private void applyRules() {
        // 26.1+ dropped these setters; ADVANCE_TIME/ADVANCE_WEATHER=false keeps loaded weather/time frozen.
        //? if <26.1 {
        level.setDayTime(6000L);
        level.setWeatherParameters(6_000_000, 6_000_000, false, false);
        //?}
        GameRules rules = level.getGameRules();
        setRule(rules, GameRules.ADVANCE_TIME, false);
        setRule(rules, GameRules.ADVANCE_WEATHER, false);
        setRule(rules, GameRules.SPAWN_MOBS, false);
        setRule(rules, GameRules.SPAWN_MONSTERS, false);
        setRule(rules, GameRules.SPAWN_PATROLS, false);
        setRule(rules, GameRules.SPAWN_PHANTOMS, false);
        setRule(rules, GameRules.SPAWN_WANDERING_TRADERS, false);
        setRule(rules, GameRules.SPAWN_WARDENS, false);
        setRule(rules, GameRules.SPAWNER_BLOCKS_WORK, false);
        setRule(rules, GameRules.FALL_DAMAGE, false);
        setRule(rules, GameRules.FIRE_DAMAGE, false);
        setRule(rules, GameRules.DROWNING_DAMAGE, false);
        setRule(rules, GameRules.FREEZE_DAMAGE, false);
        setRule(rules, GameRules.MOB_GRIEFING, false);
        setRule(rules, GameRules.TNT_EXPLODES, false);
        setRule(rules, GameRules.PVP, false);
        setRule(rules, GameRules.RAIDS, false);
        setRule(rules, GameRules.KEEP_INVENTORY, true);
        setRule(rules, GameRules.IMMEDIATE_RESPAWN, true);
        setRule(rules, GameRules.NATURAL_HEALTH_REGENERATION, true);
        server.setDifficulty(net.minecraft.world.Difficulty.PEACEFUL, true);
        removeMobs();
    }

    private <T> void setRule(GameRules rules, net.minecraft.world.level.gamerules.GameRule<T> rule, T value) {
        rules.set(rule, value, server);
    }

    private void removeMobs() {
        List<Entity> toRemove = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Mob && !(entity instanceof Player)) {
                toRemove.add(entity);
            }
        }
        for (Entity entity : toRemove) {
            entity.discard();
        }
    }

    /** Automated-test hook: put the active player at drop + (dx, dz) so the next tick must clamp it. */
    public void debugMovePlayer(double dx, double dz) {
        // Scheduled onto the server thread: teleporting a ServerPlayer from the render thread
        // races with server entity/chunk ticking.
        server.execute(() -> {
            if (phase != Phase.PLAYING || player == null) {
                return;
            }
            GeoguessrMod.LOGGER.info("SELFTEST teleporting player to drop+({},{}) to exercise the 100-block limit", dx, dz);
            player.teleportTo(dropX + dx, dropY, dropZ + dz);
            player.setDeltaMovement(0.0, 0.0, 0.0);
        });
    }

    public Phase phase() { return phase; }
    public int roundIndex() { return round.roundIndex(); }
    public PackManifest.LocationEntry location() { return round.location(); }
    public double dropX() { return dropX; }
    public double dropZ() { return dropZ; }
    public int ticksRemaining() { return ticksRemaining; }
    public double currentDistance() { return currentDistance; }
    public double maximumDistance() { return maximumDistance; }
    public long clamps() { return clamps; }
    public int secondsRemaining() { return (ticksRemaining + 19) / 20; }
}
