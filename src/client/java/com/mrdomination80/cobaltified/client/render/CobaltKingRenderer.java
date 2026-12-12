package com.mrdomination80.cobaltified.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mrdomination80.cobaltified.client.model.CobaltKingModel;
import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.resources.Identifier;

public class CobaltKingRenderer extends MobRenderer<CobaltKingEntity, CobaltKingRenderState, CobaltKingModel> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("cobaltified", "textures/entity/cobalt_king/cobalt_king.png");
    /** The model is 32px (2 blocks) tall; the King's hitbox is 2.35 blocks. */
    private static final float SCALE = 2.35f / 2.0f;

    public CobaltKingRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new CobaltKingModel(ctx.bakeLayer(CobaltKingModel.LAYER)), 0.75f);
        this.addLayer(new ItemInHandLayer<>(this)); // his cobalt sword
    }

    @Override public CobaltKingRenderState createRenderState() { return new CobaltKingRenderState(); }
    @Override public Identifier getTextureLocation(CobaltKingRenderState s) { return TEXTURE; }

    @Override
    public void extractRenderState(CobaltKingEntity e, CobaltKingRenderState s, float pt) {
        super.extractRenderState(e, s, pt);
        ArmedEntityRenderState.extractArmedEntityRenderState(e, s, this.itemModelResolver, pt);
        s.aggro = e.aggroO + (e.aggro - e.aggroO) * pt;
        s.introT = since(e, e.introStart, pt, 60);
        s.beamT = since(e, e.beamStart, pt, 32);
        if (e.isSweeping()) s.beamT = Math.min(s.beamT, 22); // held laser: freeze on the aiming pose
        s.beamLeft = e.beamFromLeft;
        s.teleportT = since(e, e.teleportStart, pt, 14);
        s.slashT = since(e, e.slashStart, pt, 16);
        s.hurt = e.hurtTime > 0 ? Math.max(0, (e.hurtTime - pt) / 10f) : 0;
        s.sit = e.napO + (e.nap - e.napO) * pt;
        s.asleep = e.isNapping();
        KingFlight.fill(e, s, pt);
    }

    @Override
    protected void setupRotations(CobaltKingRenderState s, PoseStack ps, float bodyRot, float scale) {
        super.setupRotations(s, ps, bodyRot, scale);
        tilt(s, ps);
    }

    /** Pitch and bank the whole body around its middle while flying. */
    static void tilt(CobaltKingRenderState s, PoseStack ps) {
        if (s.flyPitch == 0 && s.flyRoll == 0) return;
        float mid = s.boundingBoxHeight * 0.5f;
        ps.translate(0, mid, 0);
        ps.rotateDegrees(com.mojang.math.Axis.XP, -s.flyPitch);
        ps.rotateDegrees(com.mojang.math.Axis.ZP, s.flyRoll);
        ps.translate(0, -mid, 0);
    }

    private static float since(CobaltKingEntity e, int start, float pt, int length) {
        float t = e.tickCount - start + pt;
        return t >= 0 && t <= length ? t : -1;
    }

    @Override protected void scale(CobaltKingRenderState s, PoseStack ps) { ps.scale(SCALE, SCALE, SCALE); }

    /** No vanilla sideways topple: the model plays its own death. */
    @Override protected float getFlipDegrees() { return 0; }
}
