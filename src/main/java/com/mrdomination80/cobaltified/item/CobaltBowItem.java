package com.mrdomination80.cobaltified.item;
import net.fabricmc.fabric.api.item.v1.EnchantingContext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import java.util.List;

/** A bow with Power V and Flame built in: they can't be ground off, and can't be added a second time. */
public class CobaltBowItem extends BowItem {
    private static final double ARROW_DAMAGE = 2.0 + 3.0; // a plain arrow + what Power V adds
    private static final int BURN_TICKS = 100;            // same as Flame

    public static final ItemLore LORE = new ItemLore(List.of(
        line(Component.translatable("enchantment.minecraft.power").append(" ").append(Component.translatable("enchantment.level.5"))),
        line(Component.translatable("enchantment.minecraft.flame"))));

    private static Component line(net.minecraft.network.chat.MutableComponent c) { return c.withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false)); }

    public CobaltBowItem(Properties p) { super(p); }

    @Override
    protected Projectile createProjectile(Level level, LivingEntity shooter, ItemStack bow, ItemStack ammo, boolean crit) {
        Projectile shot = super.createProjectile(level, shooter, bow, ammo, crit);
        if (shot instanceof AbstractArrow arrow) arrow.setBaseDamage(ARROW_DAMAGE);
        shot.igniteForTicks(BURN_TICKS);
        return shot;
    }

    @Override
    public boolean canBeEnchantedWith(ItemStack stack, Holder<Enchantment> e, EnchantingContext ctx) {
        return !builtIn(e) && super.canBeEnchantedWith(stack, e, ctx);
    }

    /** Takes off a real Power or Flame that got on anyway (creative anvils and commands skip the check above). True if there was one. */
    public static boolean stripBuiltIn(ItemStack bow) {
        if (bow.getEnchantments().keySet().stream().noneMatch(CobaltBowItem::builtIn)) return false;
        EnchantmentHelper.updateEnchantments(bow, m -> m.removeIf(CobaltBowItem::builtIn));
        return true;
    }

    private static boolean builtIn(Holder<Enchantment> e) { return e.is(Enchantments.POWER) || e.is(Enchantments.FLAME); }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity holder, EquipmentSlot slot) {
        super.inventoryTick(stack, level, holder, slot);
        stripBuiltIn(stack);
    }
}
