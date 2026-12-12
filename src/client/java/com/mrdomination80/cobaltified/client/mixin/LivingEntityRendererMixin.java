package com.mrdomination80.cobaltified.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mrdomination80.cobaltified.client.render.CobaltKingPlayerRenderer;
import com.mrdomination80.cobaltified.client.render.CobaltKingRenderState;
import com.mrdomination80.cobaltified.client.render.KingRendererHolder;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A transformed player is drawn by the King renderer instead of the normal player model. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"), cancellable = true)
    private void cobaltified$drawAsKing(LivingEntityRenderState state, PoseStack ps, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        if (!((Object) this instanceof KingRendererHolder holder)) return;
        CobaltKingRenderState king = state.getData(CobaltKingPlayerRenderer.KING);
        if (king == null) return;
        holder.cobaltified$king().submit(king, ps, collector, camera);
        ci.cancel();
    }
}
