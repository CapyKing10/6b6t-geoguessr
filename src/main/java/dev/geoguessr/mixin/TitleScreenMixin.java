package dev.geoguessr.mixin;

import dev.geoguessr.client.screen.MainMenuScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//~ if >=26.2 'mc.screen' -> 'mc.gui.screen()' as geo_screen
//~ if >=26.2 'mc.setScreen(' -> 'mc.gui.setScreen(' as geo_setscreen

/** Swaps the vanilla title screen for BLOCKGUESSR's own main menu. */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("HEAD"), cancellable = true)
    private void geoguessr$replaceWithMainMenu(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof MainMenuScreen)) {
            mc.setScreen(new MainMenuScreen());
        }
        ci.cancel();
    }
}
