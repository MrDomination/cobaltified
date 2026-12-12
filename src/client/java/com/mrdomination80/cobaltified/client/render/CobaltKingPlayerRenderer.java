package com.mrdomination80.cobaltified.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mrdomination80.cobaltified.client.CobaltifiedClient;
import com.mrdomination80.cobaltified.client.model.CobaltKingModel;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * Draws a transformed player as the Cobalt King (same model and animations as the boss, player-sized).
 * The vanilla player renderer hands over to this one through AvatarRendererMixin / LivingEntityRendererMixin.
 */
public class CobaltKingPlayerRenderer extends LivingEntityRenderer<AbstractClientPlayer, CobaltKingRenderState, CobaltKingModel> {
    /** Set on a player's render state when they should be drawn as the King. */
    public static final RenderStateDataKey<CobaltKingRenderState> KING = RenderStateDataKey.create(() -> "cobaltified:king");
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("cobaltified", "textures/entity/cobalt_king/cobalt_king.png");
    /** 2 block model -> a bit taller than a normal player, crown included. */
    private static final float SCALE = 0.95f;

    public CobaltKingPlayerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new CobaltKingModel(ctx.bakeLayer(CobaltKingModel.LAYER)), 0.5f);
    }

    @Override public CobaltKingRenderState createRenderState() { return new CobaltKingRenderState(); }
    @Override public Identifier getTextureLocation(CobaltKingRenderState s) { return TEXTURE; }

    @Override
    public void extractRenderState(AbstractClientPlayer p, CobaltKingRenderState s, float pt) {
        super.extractRenderState(p, s, pt);
        ArmedEntityRenderState.extractArmedEntityRenderState(p, s, this.itemModelResolver, pt);
        s.slashT = s.swingAnimation > 0 ? s.swingAnimation * 14 : -1;               // punches/swings use the sword chop
        boolean beaming = p == Minecraft.getInstance().player && CobaltifiedClient.isBeaming();
        s.beamT = beaming ? 15 : -1;                                                // hold the aimed-arm pose
        s.beamLeft = true;                                                          // the Cobalt Beam comes from the left hand
        s.crouching = p.isCrouching();
        s.sit = p.isPassenger() ? 1 : 0;
        s.hurt = p.hurtTime > 0 ? Math.max(0, (p.hurtTime - pt) / 10f) : 0;
        KingFlight.fill(p, s, pt);
    }

    @Override
    protected void setupRotations(CobaltKingRenderState s, PoseStack ps, float bodyRot, float scale) {
        super.setupRotations(s, ps, bodyRot, scale);
        CobaltKingRenderer.tilt(s, ps);
    }

    @Override protected void scale(CobaltKingRenderState s, PoseStack ps) { ps.scale(SCALE, SCALE, SCALE); }
}
