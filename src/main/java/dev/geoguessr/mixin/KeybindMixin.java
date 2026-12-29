package dev.geoguessr.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.geoguessr.game.GeoGameServer;
import dev.geoguessr.game.GeoSession;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//~ if >=26.2 'mc.screen' -> 'mc.gui.screen()' as geo_screen

/** M (GLFW key code 77) opens the guess map during a round. */
@Mixin(Minecraft.class)
public abstract class KeybindMixin {
    private static final int KEY_M = 77;

    @Inject(method = "handleKeybinds", at = @At("TAIL"))
    private void geoguessr$handleKeybinds(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (mc.screen != null || mc.player == null) {
            return;
        }
        boolean down;
        //? if >=26.3 {
        /*down = InputConstants.isKeyDown(KEY_M);
        *///?} else {
        down = InputConstants.isKeyDown(mc.getWindow(), KEY_M);
        //?}
        if (!down) {
            return;
        }
        GeoGameServer state = GeoSession.currentState(mc);
        if (state != null && state.phase() == GeoGameServer.Phase.PLAYING) {
            GeoSession.openGuessMap();
        }
    }
}
