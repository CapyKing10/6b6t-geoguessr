package dev.geoguessr.game;

import com.google.gson.Gson;
import dev.geoguessr.GeoguessrMod;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Location pack bundled in the jar under assets/geoguessr/pack/. */
public final class BundledPackSource implements LocationPackSource {
    public static final String PACK_ROOT = "/assets/geoguessr/pack/";
    private PackManifest manifest;

    @Override
    public synchronized PackManifest manifest() throws IOException {
        if (manifest == null) {
            try (InputStream in = open("manifest.json")) {
                manifest = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), PackManifest.class);
            }
            if (manifest == null || manifest.locations() == null || manifest.locations().isEmpty()) {
                throw new IOException("Bundled location pack is empty or invalid");
            }
            if (manifest.locations().size() < 5) {
                throw new IOException("Bundled pack has only " + manifest.locations().size() + " locations (need 5)");
            }
        }
        return manifest;
    }

    @Override
    public InputStream open(String relativePath) throws IOException {
        String normalized = relativePath.startsWith("/") ? relativePath.substring(1) : relativePath;
        InputStream in = BundledPackSource.class.getResourceAsStream(PACK_ROOT + normalized);
        if (in == null) {
            GeoguessrMod.LOGGER.error("Missing bundled pack resource: {}", PACK_ROOT + normalized);
            throw new IOException("Missing bundled pack resource: " + PACK_ROOT + normalized);
        }
        return in;
    }
}
