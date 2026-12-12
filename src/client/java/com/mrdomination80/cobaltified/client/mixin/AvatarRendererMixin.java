package com.mrdomination80.cobaltified.client.mixin;

import com.mrdomination80.cobaltified.client.render.CobaltKingPlayerRenderer;
import com.mrdomination80.cobaltified.client.render.CobaltKingRenderState;
import com.mrdomination80.cobaltified.client.render.KingRendererHolder;
import com.mrdomination80.cobaltified.power.KingState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every player renderer gets a King renderer next to it, and tags transformed players' render states. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin implements KingRendererHolder {
    @Unique private CobaltKingPlayerRenderer cobaltified$king;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void cobaltified$createKing(EntityRendererProvider.Context ctx, boolean slim, CallbackInfo ci) {
        cobaltified$king = new CobaltKingPlayerRenderer(ctx);
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void cobaltified$extractKing(Avatar entity, AvatarRenderState state, float pt, CallbackInfo ci) {
        if (entity instanceof AbstractClientPlayer p && KingState.isKing(p)) {
            CobaltKingRenderState ks = cobaltified$king.createRenderState();
            cobaltified$king.extractRenderState(p, ks, pt);
            state.setData(CobaltKingPlayerRenderer.KING, ks);
        } else {
            state.setData(CobaltKingPlayerRenderer.KING, null);
        }
    }

    @Override
    public CobaltKingPlayerRenderer cobaltified$king() { return cobaltified$king; }
}
