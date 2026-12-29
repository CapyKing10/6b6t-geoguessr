package dev.geoguessr.mixin;

import dev.geoguessr.game.GeoSession;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void geoguessr$addPlayButton(CallbackInfo ci) {
        int y = Math.min(this.height - 28, this.height / 4 + 160);
        addRenderableWidget(Button.builder(Component.translatable("geoguessr.title.play"), button -> GeoSession.startNewGame())
                .bounds(this.width / 2 - 100, y, 200, 20).build());
    }
}
