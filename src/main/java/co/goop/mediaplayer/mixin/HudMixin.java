package co.goop.mediaplayer.mixin;

import co.goop.mediaplayer.ui.Taken;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class HudMixin {
    @Inject(method = "extractDebugOverlay", at = @At("HEAD"))
    private void mp6$begin(GuiGraphicsExtractor g, CallbackInfo info) { Taken.begin("debug"); }

    @Inject(method = "extractDebugOverlay", at = @At("RETURN"))
    private void mp6$end(GuiGraphicsExtractor g, CallbackInfo info) { Taken.end(Taken.Kind.PANEL); }
}
