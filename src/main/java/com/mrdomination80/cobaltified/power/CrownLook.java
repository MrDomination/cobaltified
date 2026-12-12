package com.mrdomination80.cobaltified.power;
import com.mrdomination80.cobaltified.registry.CobaltItems;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import java.util.Optional;

/**
 * The Cobalt Helmet turns into the Cobalt Crown while its wearer is the Cobalt King.
 * It is the same item the whole time; only its look (icon, name, worn texture) is swapped,
 * so nothing can be duplicated or lost.
 */
public class CrownLook {
    private static final Identifier CROWN_MODEL = Identifier.fromNamespaceAndPath("cobaltified", "cobalt_crown");

    public static boolean isCrown(ItemStack s) {
        return s.is(CobaltItems.COBALT_HELMET) && CROWN_MODEL.equals(s.get(DataComponents.ITEM_MODEL));
    }

    public static void makeCrown(ItemStack s) {
        if (!s.is(CobaltItems.COBALT_HELMET)) return;
        Equippable e = s.get(DataComponents.EQUIPPABLE);
        if (e != null) s.set(DataComponents.EQUIPPABLE, new Equippable(e.slot(), e.equipSound(), Optional.of(CobaltItems.CROWN_ASSET), e.cameraOverlay(),
            e.allowedEntities(), e.dispensable(), e.swappable(), e.damageOnHurt(), e.equipOnInteract(), e.canBeSheared(), e.shearingSound()));
        s.set(DataComponents.ITEM_MODEL, CROWN_MODEL);
        s.set(DataComponents.ITEM_NAME, Component.translatable("item.cobaltified.cobalt_crown"));
    }

    public static void makeHelmet(ItemStack s) {
        if (!isCrown(s)) return;
        DataComponentMap proto = s.getPrototype();
        s.set(DataComponents.EQUIPPABLE, proto.get(DataComponents.EQUIPPABLE));
        s.set(DataComponents.ITEM_MODEL, proto.get(DataComponents.ITEM_MODEL));
        s.set(DataComponents.ITEM_NAME, proto.get(DataComponents.ITEM_NAME));
    }

    private static final String BOUND = "cobaltified_king_bound"; // marks a curse WE added, so a player's own curse is never touched

    /** Curse of Binding on every worn cobalt piece, for as long as the King form lasts. */
    public static void bindArmor(ServerPlayer p) {
        Holder<Enchantment> curse = p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.BINDING_CURSE);
        for (EquipmentSlot slot : new EquipmentSlot[]{ EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET }) {
            ItemStack s = p.getItemBySlot(slot);
            if (!s.is(CobaltItems.COBALT_HELMET) && !s.is(CobaltItems.COBALT_CHESTPLATE) && !s.is(CobaltItems.COBALT_LEGGINGS) && !s.is(CobaltItems.COBALT_BOOTS)) continue;
            if (EnchantmentHelper.getItemEnchantmentLevel(curse, s) > 0) continue; // already cursed for real
            s.enchant(curse, 1);
            CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putBoolean(BOUND, true));
        }
    }

    private static void unbind(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        if (d == null || !d.copyTag().contains(BOUND)) return;
        EnchantmentHelper.updateEnchantments(s, m -> m.removeIf(e -> e.is(Enchantments.BINDING_CURSE)));
        CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.remove(BOUND));
    }

    /** A crown or a King-bound piece is ordinary cobalt armor again. */
    public static void revert(ItemStack s) { makeHelmet(s); unbind(s); }

    /** Crowns only exist on a King's head: one that ends up on the ground anyway (creative mode, commands) is a plain helmet again. */
    public static void init() {
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
            if (!(e instanceof ItemEntity item)) return;
            ItemStack s = item.getItem().copy();
            revert(s);
            if (!ItemStack.matches(s, item.getItem())) item.setItem(s);
        });
    }

    /** Turns everything the player is carrying (armor, inventory, cursor) back to normal. */
    public static void revertAll(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) revert(inv.getItem(i));
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) revert(p.getItemBySlot(slot));
        revert(p.containerMenu.getCarried());
    }
}
