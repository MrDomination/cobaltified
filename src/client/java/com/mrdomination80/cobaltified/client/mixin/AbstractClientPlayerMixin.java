package com.mrdomination80.cobaltified.client.mixin;
import com.mrdomination80.cobaltified.client.CobaltifiedClient;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While a player is the Cobalt King, they render with an all-blue skin and the bluish-cyan Cobalt cape. */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
    private static final ClientAsset.Texture COBALTIFIED_SKIN_WIDE = new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("cobaltified", "entity/cobalt_king/skin_wide"));
    private static final ClientAsset.Texture COBALTIFIED_SKIN_SLIM = new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("cobaltified", "entity/cobalt_king/skin_slim"));
    private static final ClientAsset.Texture COBALTIFIED_CAPE = new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("cobaltified", "entity/cobalt_king/cape"));

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void cobaltified$kingSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        if (!CobaltifiedClient.TRANSFORMED_PLAYERS.contains(self.getUUID())) return;
        PlayerSkin s = cir.getReturnValue();
        boolean slim = s.model() == PlayerModelType.SLIM;
        cir.setReturnValue(new PlayerSkin(slim ? COBALTIFIED_SKIN_SLIM : COBALTIFIED_SKIN_WIDE, COBALTIFIED_CAPE, s.elytra(), s.model(), s.secure()));
    }

    /** Drawing the Cobalt Bow zooms in like any bow (the game only checks for its own). */
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "getFieldOfViewModifier", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;is(Ljava/lang/Object;)Z", ordinal = 0))
    private boolean cobaltified$bowZoom(boolean vanillaBow) {
        return vanillaBow || ((AbstractClientPlayer) (Object) this).getUseItem().is(com.mrdomination80.cobaltified.registry.CobaltItems.COBALT_BOW);
    }
}
