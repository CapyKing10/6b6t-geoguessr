package dev.geoguessr.mixin;

import dev.geoguessr.client.GeoHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
//? if >=26.1 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
    //? if >=26.1 {
    /*@Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void geoguessr$renderHud(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        GeoHud.render(graphics);
    }
    *///?} else {
    @Inject(method = "render", at = @At("TAIL"))
    private void geoguessr$renderHud(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        GeoHud.render(graphics);
    }
    //?}
}
