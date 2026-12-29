package dev.geoguessr.client.screen;

import dev.geoguessr.game.GeoSession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Placeholder final screen; the real per-round scores and total arrive in milestone 4. */
public final class FinalResultScreen extends Screen {
    public FinalResultScreen() {
        super(Component.literal("Game complete"));
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Back to title"), button -> GeoSession.leaveToTitle())
                .bounds(width / 2 - 100, height / 2 + 56, 200, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(width / 2 - 170, 36, width / 2 + 170, height - 36, 0xC0101010);
        graphics.drawCenteredString(font, title, width / 2, 56, 0xFFFFFF);
        int total = 0;
        int[] scores = GeoSession.roundScores();
        for (int i = 0; i < GeoSession.roundCount(); i++) {
            int score = Math.max(0, scores[i]);
            total += score;
            graphics.drawCenteredString(font, Component.literal("Round " + (i + 1) + ": " + score + " points"),
                    width / 2, 90 + i * 18, 0xCCCCCC);
        }
        graphics.drawCenteredString(font, Component.literal("Total: " + total + " / " + (GeoSession.roundCount() * 5000)),
                width / 2, 90 + GeoSession.roundCount() * 18 + 12, 0xFFE080);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
