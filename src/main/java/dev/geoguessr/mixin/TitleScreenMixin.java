package dev.geoguessr.mixin;

import dev.geoguessr.client.screen.MainMenuScreen;
import dev.geoguessr.game.GeoSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//~ if >=26.2 'mc.screen' -> 'mc.gui.screen()' as geo_screen
//~ if >=26.2 'mc.setScreen(' -> 'mc.gui.setScreen(' as geo_setscreen

/**
 * Custom BLOCKGUESSR main menu is opt-in (off by default). When enabled,
 * vanilla TitleScreen redirects to it; when off, a small button in the top
 * right of the vanilla title screen turns the custom menu on.
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("HEAD"), cancellable = true)
    private void geoguessr$redirectToCustomMenu(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (GeoSession.customMenuEnabled() && !(mc.screen instanceof MainMenuScreen)) {
            mc.setScreen(new MainMenuScreen());
            ci.cancel();
        }
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void geoguessr$addMenuToggleButton(CallbackInfo ci) {
        if (GeoSession.customMenuEnabled()) {
            return;
        }
        int buttonW = 132;
        int x = Math.max(4, this.width - buttonW - 8);
        int y = 8;
        addRenderableWidget(Button.builder(Component.literal("BLOCKGUESSR: OFF"), button -> {
            Minecraft mc = Minecraft.getInstance();
            GeoSession.setCustomMenuEnabled(true);
            mc.setScreen(new MainMenuScreen());
        }).bounds(x, y, buttonW, 20).build());
    }
}
