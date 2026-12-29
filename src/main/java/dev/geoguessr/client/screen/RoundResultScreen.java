package dev.geoguessr.client.screen;

import dev.geoguessr.client.MapTexture;
import dev.geoguessr.client.ui.MapMarkers;
import dev.geoguessr.client.ui.MapWidget;
import dev.geoguessr.client.ui.PillButton;
import dev.geoguessr.client.ui.ScreenFade;
import dev.geoguessr.client.ui.Theme;
import dev.geoguessr.client.ui.UiProgressBar;
import dev.geoguessr.game.GeoGameServer;
import dev.geoguessr.game.GeoSession;
import dev.geoguessr.game.PackManifest;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}

//~ if >=26.1 'GuiGraphics g' -> 'GuiGraphicsExtractor g' as geo_g
//~ if >=26.1 'drawString(' -> 'text(' as geo_text
//~ if >=26.1 <26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)' as geo_render
//~ if >=26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics)' as geo_render264

/**
 * Round result: a map animates a guess pin, camera move, dashed line and real
 * spot flag over ~2.5 s, then points count up while the score bar fills.
 * Click/Enter/Space skips; afterwards scroll zooms, drag pans and Enter/Space
 * activates the action button.
 */
public final class RoundResultScreen extends Screen {
    private static final double ANIMATION_SECONDS = 2.5;
    private static final int KEY_SPACE = 32;
    private static final int KEY_ENTER = 257;
    private static final int KEY_KP_ENTER = 335;
    private static final int MOUSE_LEFT = 0;

    private final int roundIndex;
    private final PackManifest.LocationEntry location;
    private final GeoGameServer.GuessResult guess;
    private final long startNanos;
    private final PillButton actionButton;

    private boolean animationDone;
    private boolean userMovedView;
    private boolean pinSoundPlayed;
    private boolean flagSoundPlayed;
    private int lastCountBucket = -1;

    private MapWidget mapWidget;
    private int layoutW = -1;
    private int layoutH = -1;
    private double animFromX;
    private double animFromZ;
    private double animFromZoom;
    private double animToX;
    private double animToZ;
    private double animToZoom;

    private boolean dragging;
    private double dragLastX;
    private double dragLastY;

    public RoundResultScreen(int roundIndex, PackManifest.LocationEntry location, GeoGameServer.GuessResult guess) {
        super(Component.literal("Round " + (roundIndex + 1) + " result"));
        this.roundIndex = roundIndex;
        this.location = location;
        this.guess = guess;
        this.startNanos = System.nanoTime();
        boolean last = roundIndex + 1 >= GeoSession.roundCount();
        this.actionButton = new PillButton(last ? "FINAL RESULTS" : "NEXT ROUND", true, GeoSession::continueAfterResult);
        MapTexture.ensureLoaded();
        ScreenFade.begin();
    }

    private boolean hasGuess() {
        return guess != null;
    }

    private void skipAnimation() {
        if (animationDone) {
            return;
        }
        animationDone = true;
        userMovedView = false;
    }

    private void recomputeTargetView() {
        PackManifest.MapInfo map = mapWidget.map();
        double ax = location.answer().x();
        double az = location.answer().z();
        if (hasGuess()) {
            double gx = guess.x();
            double gz = guess.z();
            double[] fit = mapWidget.viewForBounds(Math.min(gx, ax), Math.min(gz, az),
                    Math.max(gx, ax), Math.max(gz, az), 0.32, 1.35, 8.0);
            animToX = fit[0];
            animToZ = fit[1];
            animToZoom = fit[2];
            animFromX = gx;
            animFromZ = gz;
            animFromZoom = Math.min(mapWidget.maxZoom(), animToZoom * 1.35);
        } else {
            double[] fit = mapWidget.viewForBounds(ax, az, ax, az, 0.0, 1.7, 2.4);
            animToX = fit[0];
            animToZ = fit[1];
            animToZoom = fit[2];
            animFromX = ax;
            animFromZ = az;
            animFromZoom = Math.min(mapWidget.maxZoom(), animToZoom * 1.18);
        }
        // Keep the initial view inside the map.
        if (map != null) {
            animFromZoom = Math.max(mapWidget.minZoom(), animFromZoom);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int w = this.width;
        int h = this.height;
        double now = (System.nanoTime() - startNanos) / 1_000_000_000.0;
        boolean animating = !animationDone;
        if (!animationDone && now >= ANIMATION_SECONDS) {
            animationDone = true;
            animating = false;
        }
        double t = animationDone ? ANIMATION_SECONDS : Math.max(0.0, now);

        Theme.background(graphics, w, h);
        boolean compact = Theme.isCompact(w, h);
        int margin = compact ? 8 : 16;
        int cardX = margin;
        int cardY = margin;
        int cardW = w - margin * 2;
        int cardH = h - margin * 2;
        Theme.panel(graphics, cardX, cardY, cardW, cardH, 14);

        int pad = compact ? 8 : 12;
        int innerX = cardX + pad;
        int innerY = cardY + pad;
        int innerW = cardW - pad * 2;
        int innerH = cardH - pad * 2;
        int headerH = compact ? 16 : 22;
        int headerGap = compact ? 4 : 6;
        int gap = compact ? 6 : 8;
        int infoH = compact ? 60 : Math.max(74, Math.min(102, (int) Math.round(innerH * 0.25)));
        int mapX = innerX;
        int mapY = innerY + headerH + headerGap;
        int mapW = innerW;
        int mapH = Math.max(56, innerH - headerH - headerGap - gap - infoH);
        int mapBottom = mapY + mapH;
        int infoTop = mapBottom + gap;
        int infoHActual = Math.max(48, innerY + innerH - infoTop);

        // ---- layout the map widget (also on window resize) ----
        if (mapWidget == null) {
            mapWidget = new MapWidget(GeoSession.manifest().map());
            mapWidget.setZoomLimits(1.0, 8.0);
        }
        if (layoutW != w || layoutH != h) {
            layoutW = w;
            layoutH = h;
            mapWidget.layout(mapX, mapY, mapW, mapH);
            recomputeTargetView();
            if (!animationDone || !userMovedView) {
                mapWidget.setView(animFromX, animFromZ, animFromZoom);
            }
        } else {
            mapWidget.layout(mapX, mapY, mapW, mapH);
        }

        // ---- header ----
        int headerTextY = innerY + (headerH - 9) / 2 + 1;
        Theme.roundedRect(graphics, innerX, innerY + (headerH - 11) / 2, 4, 11, 2, Theme.ACCENT);
        String roundLabel = "ROUND " + (roundIndex + 1) + " OF " + GeoSession.roundCount();
        graphics.drawString(font, roundLabel, innerX + 10, headerTextY, Theme.ACCENT, true);
        String brand = Theme.BRAND;
        graphics.drawString(font, brand, innerX + innerW - font.width(brand), headerTextY, Theme.MUTED, true);

        // ---- animation phases (all time-based) ----
        double pinP = animationDone ? 1.0 : Theme.phase(t, 0.0, 0.45);
        double cameraP = animationDone ? 1.0 : Theme.easeInOutCubic(Theme.phase(t, 0.30, 1.15));
        double lineP = animationDone ? 1.0 : Theme.easeOutCubic(Theme.phase(t, 1.05, 1.55));
        double flagP = animationDone ? 1.0 : Theme.phase(t, 1.40, 1.80);
        double ringP = animationDone ? 0.0 : Theme.phase(t, 1.45, 1.95);
        double countP = animationDone ? 1.0 : Theme.easeOutCubic(Theme.phase(t, 1.80, 2.45));

        if (!userMovedView) {
            double camX = animFromX + (animToX - animFromX) * cameraP;
            double camZ = animFromZ + (animToZ - animFromZ) * cameraP;
            double camZoom = animFromZoom + (animToZoom - animFromZoom) * cameraP;
            mapWidget.setView(camX, camZ, camZoom);
        }

        // Sound cues for the animation (subtle; skipped animations stay quiet).
        if (animating) {
            if (!pinSoundPlayed && hasGuess() && pinP >= 1.0) {
                pinSoundPlayed = true;
                Theme.playTick(1.65f);
            }
            if (!flagSoundPlayed && flagP > 0.15) {
                flagSoundPlayed = true;
                Theme.playPin();
            }
            if (countP > 0.0 && countP < 1.0) {
                int bucket = (int) (countP * 10.0);
                if (bucket != lastCountBucket) {
                    lastCountBucket = bucket;
                    Theme.playTick(0.85f + bucket * 0.05f);
                }
            }
        }

        // ---- map + markers (clipped inside the widget until end) ----
        mapWidget.begin(graphics);
        double markerScale = Theme.clamp(Math.min(mapW, mapH) / 190.0, 0.78, 1.12);
        double answerSx = mapWidget.worldToScreenX(location.answer().x());
        double answerSy = mapWidget.worldToScreenY(location.answer().z());
        if (hasGuess()) {
            double guessSx = mapWidget.worldToScreenX(guess.x());
            double guessSy = mapWidget.worldToScreenY(guess.z());
            double bounce = Theme.easeOutBounce(pinP);
            double dropOffset = -(1.0 - bounce) * 30.0 * markerScale;
            double pinAlpha = Theme.clamp01(pinP * 4.0);
            double pinScale = markerScale * (0.86 + 0.14 * bounce);
            MapMarkers.drawPin(graphics, guessSx, guessSy + dropOffset, pinScale, pinAlpha, Theme.GUESS);
        }
        double flagScale = flagP <= 0.0 ? 0.0 : markerScale * Theme.easeOutBack(flagP);
        MapMarkers.drawFlag(graphics, answerSx, answerSy, flagScale, 1.0, Theme.ACCENT, ringP, 1.0);
        if (hasGuess() && lineP > 0.0) {
            // Draw the connector last and trim its ends slightly so it stays readable
            // between the pin and the flag even for close guesses.
            double guessSx = mapWidget.worldToScreenX(guess.x());
            double guessSy = mapWidget.worldToScreenY(guess.z());
            double dx = answerSx - guessSx;
            double dy = answerSy - guessSy;
            double len = Math.hypot(dx, dy);
            if (len > 2.0) {
                double ux = dx / len;
                double uy = dy / len;
                double trim = Math.min(5.0, len * 0.18);
                MapMarkers.drawDashedLine(graphics,
                        guessSx + ux * trim, guessSy + uy * trim,
                        answerSx - ux * trim, answerSy - uy * trim,
                        lineP, Theme.CONNECTOR, 2.5);
            }
        }
        mapWidget.end(graphics);

        // Map overlay hints.
        if (animating) {
            drawTag(graphics, "Click to skip", mapX + mapW / 2, mapBottom - 17, true, 0xFFFFFFFF);
        } else {
            drawTag(graphics, "Drag to pan  ·  Scroll to zoom", mapX + 6, mapBottom - 17, false, Theme.MUTED);
        }

        // ---- info row: distance, points, action button, score bar ----
        int barH = compact ? 8 : 10;
        int barY = infoTop + infoHActual - barH - (compact ? 0 : 1);
        int rowBottom = barY - (compact ? 5 : 8);
        int rowH = Math.max(28, rowBottom - infoTop);
        int buttonH = compact ? 24 : 28;
        int buttonW = compact ? Math.min(150, (int) Math.round(innerW * 0.38))
                : Math.min(178, (int) Math.round(innerW * 0.30));
        int buttonX = innerX + innerW - buttonW;
        int buttonY = infoTop + (rowH - buttonH) / 2;
        actionButton.bounds(buttonX, buttonY, buttonW, buttonH);
        actionButton.setEnabled(animationDone);
        actionButton.render(graphics, font, Theme.mouseX(), Theme.mouseY());

        int labelY = infoTop + Math.max(0, (rowH - 25) / 2);
        graphics.drawString(font, "DISTANCE", innerX, labelY, Theme.ACCENT, true);
        String distanceText = hasGuess() ? String.format("%.1f blocks", guess.distance()) : "No guess";
        graphics.drawString(font, distanceText, innerX, labelY + 12,
                hasGuess() ? Theme.TEXT : Theme.DANGER, true);

        int pointsX = innerX + Math.min((int) Math.round(innerW * 0.37), Math.max(116, buttonX - innerX - 132));
        graphics.drawString(font, "POINTS", pointsX, labelY, Theme.ACCENT, true);
        int targetScore = hasGuess() ? guess.score() : 0;
        int shownScore = (int) Math.round(targetScore * countP);
        String pointsText = String.format("%,d / 5,000", shownScore);
        graphics.drawString(font, pointsText, pointsX, labelY + 12, Theme.TEXT, true);

        double barProgress = (targetScore / 5000.0) * countP;
        UiProgressBar.render(graphics, innerX, barY, innerW, barH, barProgress, Theme.SUCCESS, Theme.ACCENT);
        ScreenFade.render(graphics, w, h);
    }

    private void drawTag(GuiGraphics g, String text, int x, int y, boolean centered, int textColor) {
        int textW = font.width(text);
        int tagW = textW + 12;
        int tagH = 14;
        int left = centered ? x - tagW / 2 : x;
        Theme.roundedRect(g, left, y, tagW, tagH, 7, Theme.TAG_BG);
        Theme.roundedOutline(g, left, y, tagW, tagH, 7, Theme.withAlpha(0xFFFFFFFF, 0.16));
        g.drawString(font, text, left + 6, y + 3, textColor, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!animationDone) {
            skipAnimation();
            return true;
        }
        if (actionButton.click(event.x(), event.y())) {
            return true;
        }
        if (event.button() == MOUSE_LEFT && mapWidget != null && mapWidget.inside(event.x(), event.y())) {
            dragging = true;
            dragLastX = event.x();
            dragLastY = event.y();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging && event.button() == MOUSE_LEFT && mapWidget != null) {
            mapWidget.panByPixels(event.x() - dragLastX, event.y() - dragLastY);
            dragLastX = event.x();
            dragLastY = event.y();
            userMovedView = true;
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging && event.button() == MOUSE_LEFT) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (animationDone && mapWidget != null && mapWidget.zoomAt(mouseX, mouseY, scrollY)) {
            userMovedView = true;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (!animationDone) {
            if (key == KEY_SPACE || key == KEY_ENTER || key == KEY_KP_ENTER) {
                skipAnimation();
                return true;
            }
        } else if (key == KEY_SPACE || key == KEY_ENTER || key == KEY_KP_ENTER) {
            return actionButton.trigger();
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
