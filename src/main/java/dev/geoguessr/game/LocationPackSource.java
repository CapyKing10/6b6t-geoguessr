package dev.geoguessr.game;

import java.io.IOException;
import java.io.InputStream;

/**
 * Where a location pack comes from. Bundled locations are read from the jar;
 * a future downloadable-pack source can implement this same interface.
 */
public interface LocationPackSource {
    PackManifest manifest() throws IOException;

    /** Opens a pack-relative resource, e.g. "map.png" or "locations/loc-01.zip". */
    InputStream open(String relativePath) throws IOException;
}
