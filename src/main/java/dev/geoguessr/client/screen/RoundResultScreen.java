package dev.geoguessr.client.screen;

import dev.geoguessr.game.GeoGameServer;
import dev.geoguessr.game.GeoSession;
import dev.geoguessr.game.PackManifest;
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

/** Shows the guess, the real spot, the distance and the round score. */
public final class RoundResultScreen extends Screen {
    private final int roundIndex;
    private final PackManifest.LocationEntry location;
    private final GeoGameServer.GuessResult guess;

    public RoundResultScreen(int roundIndex, PackManifest.LocationEntry location, GeoGameServer.GuessResult guess) {
        super(Component.literal("Round " + (roundIndex + 1) + " result"));
        this.roundIndex = roundIndex;
        this.location = location;
        this.guess = guess;
    }

    @Override
    protected void init() {
        boolean last = roundIndex + 1 >= GeoSession.roundCount();
        addRenderableWidget(Button.builder(Component.literal(last ? "Final results" : "Next round"),
                        button -> GeoSession.continueAfterResult())
                .bounds(width / 2 - 100, height / 2 + 74, 200, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = width / 2 - 190;
        int right = width / 2 + 190;
        graphics.fill(left, 30, right, Math.min(height - 20, 30 + 250), 0xD8101010);
        graphics.drawCenteredString(font, title, width / 2, 46, 0xFFFFFFFF);

        double answerX = location.answer().x();
        double answerZ = location.answer().z();
        int y = 74;
        if (guess == null) {
            graphics.drawCenteredString(font, Component.literal("No guess placed - 0 points"), width / 2, y, 0xFFFF8080);
            y += 20;
        } else {
            graphics.drawCenteredString(font,
                    Component.literal(String.format("Your guess:  %.1f, %.1f", guess.x(), guess.z())),
                    width / 2, y, 0xFFFFFFFF);
            y += 20;
        }
        graphics.drawCenteredString(font,
                Component.literal(String.format("Real spot:  %.1f, %.1f", answerX, answerZ)),
                width / 2, y, 0xFFFFFFFF);
        y += 24;
        if (guess != null) {
            graphics.drawCenteredString(font,
                    Component.literal(String.format("Distance:  %.1f blocks", guess.distance())),
                    width / 2, y, 0xFFCCCCCC);
        } else {
            graphics.drawCenteredString(font, Component.literal("Distance:  -"), width / 2, y, 0xFFCCCCCC);
        }
        y += 30;
        int score = guess == null ? 0 : guess.score();
        graphics.drawCenteredString(font, Component.literal(score + " / 5000 points"), width / 2, y, 0xFFFFE060);
        y += 22;
        double mapWidth = GeoSession.manifest().map().widthBlocks();
        graphics.drawCenteredString(font,
                Component.literal(String.format("Round %d of %d   |   map width %d, S = %.1f blocks",
                        roundIndex + 1, GeoSession.roundCount(), (int) mapWidth, GeoSession.manifest().map().scale())),
                width / 2, y, 0xFF999999);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
