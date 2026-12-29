package dev.geoguessr.client.screen;

import dev.geoguessr.game.GeoSession;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

//~ if >=26.1 <26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)' as geo_render
//~ if >=26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics)' as geo_render264
//~ if >=26.1 <26.4 'super.render(graphics, mouseX, mouseY, partialTick)' -> 'super.extractRenderState(graphics, mouseX, mouseY, partialTick)' as geo_super
//~ if >=26.4 'super.render(graphics, mouseX, mouseY, partialTick)' -> 'super.extractRenderState(graphics)' as geo_super264
//~ if >=26.1 'drawCenteredString(' -> 'centeredText(' as geo_ctext

/** Final screen with every round score and the total. */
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
        graphics.drawCenteredString(font, title, width / 2, 56, 0xFFFFFFFF);
        int total = 0;
        int[] scores = GeoSession.roundScores();
        for (int i = 0; i < GeoSession.roundCount(); i++) {
            int score = Math.max(0, scores[i]);
            total += score;
            graphics.drawCenteredString(font, Component.literal("Round " + (i + 1) + ": " + score + " points"),
                    width / 2, 90 + i * 18, 0xFFCCCCCC);
        }
        graphics.drawCenteredString(font, Component.literal("Total: " + total + " / " + (GeoSession.roundCount() * 5000)),
                width / 2, 90 + GeoSession.roundCount() * 18 + 12, 0xFFFFE080);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
