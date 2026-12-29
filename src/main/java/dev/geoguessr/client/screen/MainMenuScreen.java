package dev.geoguessr.client.screen;

import dev.geoguessr.client.MapTexture;
import dev.geoguessr.client.ui.MapMarkers;
import dev.geoguessr.client.ui.MapWidget;
import dev.geoguessr.client.ui.PillButton;
import dev.geoguessr.client.ui.ScreenFade;
import dev.geoguessr.client.ui.Theme;
import dev.geoguessr.core.Scoring;
import dev.geoguessr.game.GeoSession;
import dev.geoguessr.game.PackManifest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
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
//~ if >=26.2 'mc.setScreen(' -> 'mc.gui.setScreen(' as geo_setscreen
//~ if >=26.1 'drawCenteredString(' -> 'centeredText(' as geo_ctext
//~ if >=26.1 <26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)' as geo_render
//~ if >=26.4 'public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)' -> 'public void extractRenderState(GuiGraphicsExtractor graphics)' as geo_render264

/** Main menu: drifting map background, BLOCKGUESSR title, Play and best score. */
public final class MainMenuScreen extends Screen {
    private static final int KEY_SPACE = 32;
    private static final int KEY_ENTER = 257;
    private static final int KEY_KP_ENTER = 335;

    private static final String TOGGLE_LABEL = "CUSTOM MENU: ON";

    private final long startNanos = System.nanoTime();
    private final PillButton playButton = new PillButton("PLAY", true, GeoSession::startNewGame);
    private final PillButton menuToggleButton = new PillButton(TOGGLE_LABEL, false, MainMenuScreen::disableCustomMenu);
    private MapWidget backgroundMap;
    private int backgroundW = -1;
    private int backgroundH = -1;

    public MainMenuScreen() {
        super(Component.literal(Theme.BRAND));
        GeoSession.ensurePackLoaded();
        MapTexture.ensureLoaded();
        ScreenFade.begin();
    }

    private static void disableCustomMenu() {
        GeoSession.setCustomMenuEnabled(false);
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new TitleScreen());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int w = this.width;
        int h = this.height;
        boolean compact = Theme.isCompact(w, h);
        PackManifest manifest = GeoSession.manifest();
        double mouseXNow = Theme.mouseX();
        double mouseYNow = Theme.mouseY();

        // Top-right toggle back to the vanilla title screen.
        int toggleW = Math.min(w - 16, font.width(TOGGLE_LABEL) + 26);
        int toggleH = compact ? 18 : 20;
        menuToggleButton.bounds(w - toggleW - 8, 8, toggleW, toggleH);
        menuToggleButton.setEnabled(true);
        menuToggleButton.render(graphics, font, mouseXNow, mouseYNow);

        // ---- slowly drifting map background ----
        if (manifest != null && MapTexture.isLoaded()) {
            if (backgroundMap == null) {
                backgroundMap = new MapWidget(manifest.map());
                backgroundMap.setZoomLimits(1.0, 4.5);
            }
            if (backgroundW != w || backgroundH != h) {
                backgroundW = w;
                backgroundH = h;
                backgroundMap.layout(0, 0, w, h);
            }
            double base = backgroundMap.baseScale();
            double coverZoom = Math.max(w / (manifest.map().widthBlocks() * base), h / (manifest.map().depthBlocks() * base)) * 1.12;
            double t = (System.nanoTime() - startNanos) / 1_000_000_000.0;
            double scale = base * coverZoom;
            double roomX = Math.max(0.0, manifest.map().widthBlocks() / 2.0 - w / (2.0 * scale));
            double roomZ = Math.max(0.0, manifest.map().depthBlocks() / 2.0 - h / (2.0 * scale));
            double driftX = Math.min(roomX * 0.78, manifest.map().widthBlocks() * 0.13);
            double driftZ = Math.min(roomZ * 0.78, manifest.map().depthBlocks() * 0.13);
            double centerX = (manifest.map().x1() + manifest.map().x2()) / 2.0 + Math.sin(t * Math.PI * 2.0 / 54.0) * driftX;
            double centerZ = (manifest.map().z1() + manifest.map().z2()) / 2.0 + Math.cos(t * Math.PI * 2.0 / 71.0) * driftZ;
            backgroundMap.setView(centerX, centerZ, coverZoom);
            backgroundMap.begin(graphics);
            backgroundMap.end(graphics);
            // Darkening gradient so foreground text stays crisp.
            graphics.fillGradient(0, 0, w, h, Theme.withAlpha(Theme.BG_TOP, 0.72), Theme.withAlpha(Theme.BG_BOTTOM, 0.88));
            Theme.fillCircle(graphics, w / 2, (int) (h * 0.34), Math.max(40, h / 4), 0x221E2A70);
        } else {
            Theme.background(graphics, w, h);
        }

        // ---- emblem (own artwork: rounded tile with cyan pin) ----
        int emblem = compact ? 28 : 34;
        int emblemTop = (int) (h * (compact ? 0.125 : 0.16)) - emblem / 2;
        int emblemX = (w - emblem) / 2;
        Theme.roundedRect(graphics, emblemX + 1, emblemTop + 3, emblem, emblem, 9, Theme.withAlpha(0xFF000000, 0.35));
        Theme.roundedRect(graphics, emblemX - 1, emblemTop - 1, emblem + 2, emblem + 2, 10, Theme.withAlpha(0xFFFFFFFF, 0.28));
        Theme.roundedRect(graphics, emblemX, emblemTop, emblem, emblem, 9, 0xFF24305C);
        graphics.fillGradient(emblemX + 9, emblemTop + 1, emblemX + emblem - 9, emblemTop + emblem / 2, 0x33FFFFFF, 0x00FFFFFF);
        MapMarkers.drawPin(graphics, w / 2.0, emblemTop + emblem * 0.82, emblem / 36.0, 1.0, Theme.GUESS);

        // ---- title ----
        double titleScale = Theme.clamp(w / 160.0, 1.5, 2.6);
        String left = "BLOCK";
        String right = "GUESSR";
        double totalWidth = (font.width(left) + font.width(right)) * titleScale;
        float titleY = compact ? 60f : (float) (h * 0.27);
        graphics.pose().pushMatrix();
        graphics.pose().scale((float) titleScale, (float) titleScale);
        float titleX = (float) ((w - totalWidth) / 2.0 / titleScale);
        graphics.drawString(font, left, (int) titleX, (int) (titleY / titleScale), 0xFFFFFFFF, true);
        graphics.drawString(font, right, (int) (titleX + font.width(left)), (int) (titleY / titleScale), Theme.ACCENT, true);
        graphics.pose().popMatrix();

        int titleBottom = (int) titleY + (int) Math.ceil(9 * titleScale) + 2;
        String edition = Theme.TAGLINE;
        graphics.drawString(font, edition, w / 2 - font.width(edition) / 2, titleBottom, Theme.ACCENT_SOFT, true);
        String tagline = manifest != null ? "FIND YOUR SPOT.  GUESS THE PLACE." : "LOCATION PACK MISSING - RUN THE CUTTER";
        int taglineColor = manifest != null ? Theme.TEXT : Theme.DANGER;
        graphics.drawString(font, tagline, w / 2 - font.width(tagline) / 2, titleBottom + 13, taglineColor, false);

        // ---- Play pill + best score ----
        int buttonW = Math.min(compact ? 196 : 224, w - 56);
        int buttonH = compact ? 30 : 38;
        int buttonX = (w - buttonW) / 2;
        int buttonY = Math.max(titleBottom + 46, (int) (h * 0.54));
        playButton.bounds(buttonX, buttonY, buttonW, buttonH);
        playButton.setEnabled(manifest != null);
        playButton.render(graphics, font, mouseXNow, mouseYNow);

        int best = GeoSession.bestScore();
        String scoreLabel = "BEST SCORE";
        String scoreValue = best > 0 ? String.format("%,d / %,d", best, Scoring.ROUNDS * Scoring.MAX_ROUND_SCORE) : "No games yet";
        int labelW = font.width(scoreLabel);
        int valueW = font.width(scoreValue);
        int contentW = 6 + 5 + labelW + 10 + valueW;
        int tagW = Math.min(w - 40, contentW + 24);
        int tagX = (w - tagW) / 2;
        int tagY = buttonY + buttonH + (compact ? 12 : 16);
        Theme.roundedRect(graphics, tagX, tagY, tagW, 20, 10, 0x99101730);
        Theme.roundedOutline(graphics, tagX, tagY, tagW, 20, 10, Theme.withAlpha(0xFFFFFFFF, 0.20));
        int startX = (w - contentW) / 2;
        int textY = tagY + 6;
        Theme.fillCircle(graphics, startX + 2, tagY + 10, 2, Theme.ACCENT);
        int labelX = startX + 11;
        graphics.drawString(font, scoreLabel, labelX, textY, Theme.ACCENT, true);
        graphics.drawString(font, scoreValue, labelX + labelW + 10, textY, best > 0 ? Theme.TEXT : Theme.MUTED, true);

        String footer = "5 ROUNDS  ·  90 SECONDS  ·  MAP KEY: M";
        graphics.drawString(font, footer, w / 2 - font.width(footer) / 2, h - (compact ? 13 : 17), Theme.DIM, false);

        ScreenFade.render(graphics, w, h);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (menuToggleButton.click(event.x(), event.y())) {
            return true;
        }
        if (playButton.click(event.x(), event.y())) {
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == KEY_SPACE || key == KEY_ENTER || key == KEY_KP_ENTER) {
            if (playButton.trigger()) {
                return true;
            }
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
