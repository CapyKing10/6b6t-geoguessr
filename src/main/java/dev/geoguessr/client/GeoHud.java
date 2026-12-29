package dev.geoguessr.client;

import dev.geoguessr.core.Scoring;
import dev.geoguessr.game.GeoGameServer;
import dev.geoguessr.game.GeoSession;
import net.minecraft.client.Minecraft;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}
//~ if >=26.1 'render(GuiGraphics graphics' -> 'render(GuiGraphicsExtractor graphics' as geo_gui
//~ if >=26.1 'drawString(' -> 'text(' as geo_text

//~ if >=26.2 'mc.screen' -> 'mc.gui.screen()' as geo_screen

/** In-game round HUD: timer, round number and the 100-block walk budget. */
public final class GeoHud {
    private GeoHud() {
    }

    public static void render(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            return;
        }
        GeoGameServer state = GeoSession.currentState(mc);
        if (state == null || state.phase() != GeoGameServer.Phase.PLAYING) {
            return;
        }
        int seconds = state.secondsRemaining();
        String timeLine = String.format("Round %d/%d   Time %d:%02d", state.roundIndex() + 1, GeoSession.roundCount(),
                seconds / 60, seconds % 60);
        double distance = Math.min(Scoring.WALK_LIMIT, state.currentDistance());
        String walkLine = String.format("Walked %.1f / %d   (remaining %.1f)", distance, Scoring.WALK_LIMIT,
                Math.max(0.0, Scoring.WALK_LIMIT - distance));
        String hintLine = "Press M to open the guess map";
        int width = Math.max(mc.font.width(timeLine), Math.max(mc.font.width(walkLine), mc.font.width(hintLine)));
        graphics.fill(6, 6, 6 + width + 12, 6 + 50, 0x80000000);
        graphics.drawString(mc.font, timeLine, 12, 11, 0xFFFFFFFF, true);
        graphics.drawString(mc.font, walkLine, 12, 24, 0xFFFFFF80, true);
        graphics.drawString(mc.font, hintLine, 12, 37, 0xFFA0FFA0, true);
    }
}
