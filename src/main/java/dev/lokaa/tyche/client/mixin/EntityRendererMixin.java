package dev.lokaa.tyche.client.mixin;

import dev.lokaa.tyche.client.NpcHighlight;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game's own outline has its colour from here on, whatever the server says about glowing. */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void tyche$outlineNpc(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        int color = NpcHighlight.outline(entity);
        if (color != 0) state.outlineColor = color;
    }
}
