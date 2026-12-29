package dev.geoguessr.mixin;

import dev.geoguessr.game.GeoGameServer;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Inject(method = "tickServer", at = @At("TAIL"))
    private void geoguessr$tickServer(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        GeoGameServer.onServerTick((MinecraftServer) (Object) this);
    }

    @Inject(method = "stopServer", at = @At("HEAD"))
    private void geoguessr$stopServer(CallbackInfo ci) {
        GeoGameServer.onServerStopped((MinecraftServer) (Object) this);
    }
}
