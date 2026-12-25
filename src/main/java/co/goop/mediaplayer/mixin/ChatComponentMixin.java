package co.goop.mediaplayer.mixin;

import co.goop.mediaplayer.ui.Taken;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
abstract class ChatComponentMixin {
    private static final String DRAW = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;III"
            + "Lnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V";

    @Inject(method = DRAW, at = @At("HEAD"))
    private void mp6$begin(GuiGraphicsExtractor g, Font font, int ticks, int mx, int my, ChatComponent.DisplayMode mode, boolean cursor,
                           CallbackInfo info) { Taken.begin("chat"); }

    @Inject(method = DRAW, at = @At("RETURN"))
    private void mp6$end(GuiGraphicsExtractor g, Font font, int ticks, int mx, int my, ChatComponent.DisplayMode mode, boolean cursor,
                         CallbackInfo info) {
        Taken.end(mode == ChatComponent.DisplayMode.BACKGROUND ? Taken.Kind.PANEL : Taken.Kind.OPEN_CHAT);
    }
}
