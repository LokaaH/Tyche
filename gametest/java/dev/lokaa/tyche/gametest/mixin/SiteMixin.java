package dev.lokaa.tyche.gametest.mixin;

import dev.lokaa.tyche.gametest.StoredPrices;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Every request of the mod passes here, so none of a test reaches Coflnet, whatever the test does to the settings. */
@Mixin(targets = "dev.lokaa.tyche.price.Site")
public class SiteMixin {

    @ModifyVariable(method = "get", at = @At("HEAD"), argsOnly = true)
    private String kismet$storedPrices(String url) {
        return StoredPrices.inPlaceOf(url);
    }
}
