package dev.geoguessr.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.geoguessr.game.GeoGameServer;
import dev.geoguessr.game.GeoSession;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** M opens the guess map during a round (Fabric API keybinds are not used). */
@Mixin(Minecraft.class)
public abstract class KeybindMixin {
    @Inject(method = "handleKeybinds", at = @At("TAIL"))
    private void geoguessr$handleKeybinds(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (mc.screen != null || mc.player == null) {
            return;
        }
        if (!InputConstants.isKeyDown(mc.getWindow(), GLFW.GLFW_KEY_M)) {
            return;
        }
        GeoGameServer state = GeoSession.currentState(mc);
        if (state != null && state.phase() == GeoGameServer.Phase.PLAYING) {
            GeoSession.openGuessMap();
        }
    }
}
