package dev.geoguessr.mixin;

import dev.geoguessr.game.GeoSession;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftClientMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void geoguessr$tick(CallbackInfo ci) {
        GeoSession.onClientTick((Minecraft) (Object) this);
    }
}
