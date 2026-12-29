package dev.geoguessr.mixin;

import dev.geoguessr.client.GeoHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.3+ extracts the HUD through Hud; draw the GeoGuessr overlay after vanilla HUD elements. */
@Mixin(Hud.class)
public abstract class HudMixin {
    //? if >=26.4 {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void geoguessr$renderHud(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        GeoHud.render(graphics);
    }
    //?} else {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void geoguessr$renderHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        GeoHud.render(graphics);
    }
    //?}
}
