package com.mrdomination80.cobaltified.client.render;

import com.mrdomination80.cobaltified.client.model.CobaltGuardModel;
import com.mrdomination80.cobaltified.entity.CobaltGuardEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.resources.Identifier;

/** No armor layer on purpose: the cobalt piece he wears stays a secret. */
public class CobaltGuardRenderer extends MobRenderer<CobaltGuardEntity, CobaltGuardRenderState, CobaltGuardModel> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("cobaltified", "textures/entity/cobalt_guard.png");
    public CobaltGuardRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new CobaltGuardModel(ctx.bakeLayer(CobaltGuardModel.LAYER)), 0.5f);
        this.addLayer(new ItemInHandLayer<>(this));
    }
    @Override public CobaltGuardRenderState createRenderState() { return new CobaltGuardRenderState(); }
    @Override public Identifier getTextureLocation(CobaltGuardRenderState s) { return TEXTURE; }
    @Override public void extractRenderState(CobaltGuardEntity e, CobaltGuardRenderState s, float pt) {
        super.extractRenderState(e, s, pt);
        ArmedEntityRenderState.extractArmedEntityRenderState(e, s, this.itemModelResolver, pt);
        s.aggressive = e.isAggressive();
        s.archer = e.isArcher();
    }
}
