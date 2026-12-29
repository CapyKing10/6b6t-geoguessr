package dev.geoguessr.game;

import java.nio.file.Path;

/** Hand-off from the client-side session loader to the server-side round game. */
public record PendingRound(int roundIndex, LocationPackSource source, PackManifest manifest,
                           PackManifest.LocationEntry location, Path sessionDir, String levelId,
                           int roundSeconds) {
}
