package co.goop.mediaplayer.mixin;

import co.goop.mediaplayer.ui.Taken;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.SubtitleOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SubtitleOverlay.class)
abstract class SubtitleOverlayMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void mp6$begin(GuiGraphicsExtractor g, CallbackInfo info) { Taken.begin("subtitles"); }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void mp6$end(GuiGraphicsExtractor g, CallbackInfo info) { Taken.end(Taken.Kind.PANEL); }
}
