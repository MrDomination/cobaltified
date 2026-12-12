package com.mrdomination80.cobaltified.mixin;
import com.mrdomination80.cobaltified.network.CobaltKingPower;
import com.mrdomination80.cobaltified.power.KingState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While transformed, the Cobalt King's hands are empty: no item is shown, held, used or swung.
 * The items stay safely in the inventory; the hotbar slots are only used to pick abilities.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "getItemBySlot", at = @At("HEAD"), cancellable = true)
    private void cobaltified$emptyKingHands(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> cir) {
        if (slot != EquipmentSlot.MAINHAND && slot != EquipmentSlot.OFFHAND) return;
        if ((Object) this instanceof Player p && KingState.isKing(p)) cir.setReturnValue(ItemStack.EMPTY);
    }

    /** Each worn piece of cobalt armor softens fire and magic. */
    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float cobaltified$resist(float amount, ServerLevel level, DamageSource source) {
        return CobaltKingPower.resist((LivingEntity) (Object) this, source, amount);
    }
}
