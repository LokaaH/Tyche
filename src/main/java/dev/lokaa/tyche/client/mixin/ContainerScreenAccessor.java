package dev.lokaa.tyche.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a menu's picture is. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {

    @Accessor("leftPos")
    int tyche$left();

    @Accessor("topPos")
    int tyche$top();

    @Accessor("imageWidth")
    int tyche$width();

    @Accessor("imageHeight")
    int tyche$height();
}
