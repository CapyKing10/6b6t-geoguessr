package dev.geoguessr.client.screen;

import dev.geoguessr.client.ui.ScreenFade;
import dev.geoguessr.client.ui.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g
//~ if >=26.1 'drawString(' -> 'text(' as geo_text
//~ if >=26.1 'drawCenteredString(' -> 'centeredText(' as geo_ctext
//~ if >=26.1 <26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)' as geo_render
//~ if >=26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics)' as geo_render264

/** Shown while the temporary world loads and its chunks render; the round timer has not started yet. */
public final class LoadingScreen extends Screen {
    private final int roundIndex;
    private final int roundCount;
    private final long startNanos = System.nanoTime();

    public LoadingScreen(int roundIndex, int roundCount) {
        super(Component.literal("Loading round"));
        this.roundIndex = roundIndex;
        this.roundCount = roundCount;
        ScreenFade.begin();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int w = this.width;
        int h = this.height;
        Theme.background(graphics, w, h);
        boolean compact = Theme.isCompact(w, h);

        String brand = Theme.BRAND;
        graphics.drawString(font, brand, w / 2 - font.width(brand) / 2, compact ? 12 : 20, Theme.ACCENT, true);

        int panelW = Math.min(w - 24, compact ? 300 : 360);
        int panelH = compact ? 116 : 136;
        int px = (w - panelW) / 2;
        int py = (h - panelH) / 2;
        Theme.panel(graphics, px, py, panelW, panelH, 14);

        String title = "LOADING ROUND " + (roundIndex + 1) + " OF " + roundCount;
        int centerX = w / 2;
        int textY = py + (compact ? 14 : 18);
        double titleScale = compact ? 1.25 : 1.5;
        graphics.pose().pushMatrix();
        graphics.pose().scale((float) titleScale, (float) titleScale);
        graphics.drawString(font, title, (int) ((centerX - font.width(title) * titleScale / 2.0) / titleScale), (int) (textY / titleScale), Theme.TEXT, true);
        graphics.pose().popMatrix();

        String sub = "Preparing chunks and finding your drop spot...";
        graphics.drawString(font, sub, centerX - font.width(sub) / 2, textY + (compact ? 20 : 24), Theme.MUTED, false);

        // Rotating dotted spinner, driven purely by elapsed time.
        double elapsed = (System.nanoTime() - startNanos) / 1_000_000_000.0;
        double spinnerRadius = compact ? 11.0 : 13.0;
        double spinnerY = py + panelH - (compact ? 26 : 31);
        int dots = 9;
        for (int i = 0; i < dots; i++) {
            double angle = elapsed * Math.PI * 2.0 * 1.15 + i * (Math.PI * 2.0 / dots);
            double cx = centerX + Math.cos(angle) * spinnerRadius;
            double cy = spinnerY + Math.sin(angle) * spinnerRadius;
            double trail = i / (double) (dots - 1);
            double alpha = 1.0 - trail * 0.78;
            int color = Theme.lerpColor(Theme.ACCENT, Theme.GUESS, trail);
            Theme.fillCircle(graphics, (int) Math.round(cx), (int) Math.round(cy), compact ? 2 : 3, Theme.withAlpha(color, alpha));
        }
        ScreenFade.render(graphics, w, h);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        // The integrated server must keep ticking so the player can join and be
        // prepared at the drop while chunks load. The round timer is not started
        // until the client calls markClientReady().
        return false;
    }
}
