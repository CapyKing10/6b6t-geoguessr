package dev.geoguessr.client.screen;

import dev.geoguessr.game.GeoSession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Shown when a round ends. The full guess/answer result is added in milestone 4. */
public final class RoundResultScreen extends Screen {
    private final int roundIndex;
    private final String locationId;
    private final double maxDistance;
    private final long clamps;

    public RoundResultScreen(int roundIndex, String locationId, double maxDistance, long clamps) {
        super(Component.literal("Round " + (roundIndex + 1) + " complete"));
        this.roundIndex = roundIndex;
        this.locationId = locationId;
        this.maxDistance = maxDistance;
        this.clamps = clamps;
    }

    @Override
    protected void init() {
        boolean last = roundIndex + 1 >= GeoSession.roundCount();
        addRenderableWidget(Button.builder(Component.literal(last ? "Final results" : "Next round"),
                        button -> GeoSession.continueAfterResult())
                .bounds(width / 2 - 100, height / 2 + 56, 200, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(width / 2 - 170, 36, width / 2 + 170, height - 36, 0xC0101010);
        graphics.drawCenteredString(font, title, width / 2, 56, 0xFFFFFF);
        graphics.drawCenteredString(font, Component.literal("Time's up!"), width / 2, 82, 0xFFE080);
        graphics.drawCenteredString(font, Component.literal("Location: " + locationId), width / 2, 106, 0xCCCCCC);
        graphics.drawCenteredString(font, Component.literal(String.format("Walked: %.1f / 100 blocks", maxDistance)),
                width / 2, 122, 0xCCCCCC);
        graphics.drawCenteredString(font, Component.literal("Movement-limit clamps: " + clamps),
                width / 2, 138, 0x999999);
        graphics.drawCenteredString(font, Component.literal("Guess map and scoring come in the next milestone"),
                width / 2, 170, 0x888888);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
