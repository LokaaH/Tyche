package dev.lokaa.tyche.client.mixin;

import dev.lokaa.tyche.client.BehindMenu;
import dev.lokaa.tyche.client.KismetClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The world is darkened here, and a menu draws its own picture next. */
@Mixin(Screen.class)
abstract class ScreenMixin {

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void tyche$drawBehindMenu(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!KismetClient.off() && (Object) this instanceof AbstractContainerScreen<?> screen) BehindMenu.draw(screen, g, mouseX, mouseY);
    }
}
