package co.goop.mediaplayer.mixin;

import co.goop.mediaplayer.ui.Taken;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.ScreenArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Everything drawn on the GUI passes through here with its bounds. */
@Mixin(GuiRenderState.class)
abstract class GuiRenderStateMixin {
    @Inject(method = "findAppropriateNode", at = @At("HEAD"))
    private void mp6$drew(ScreenArea area, CallbackInfoReturnable<Boolean> info) { Taken.drew(area.bounds()); }
}
