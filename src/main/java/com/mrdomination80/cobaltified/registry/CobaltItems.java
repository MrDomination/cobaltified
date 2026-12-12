package com.mrdomination80.cobaltified.registry;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.equipment.*;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public class CobaltItems {
    public static final ResourceKey<EquipmentAsset> COBALT_ASSET = ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath("cobaltified", "cobalt"));
    public static final ResourceKey<EquipmentAsset> CROWN_ASSET = ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath("cobaltified", "cobalt_crown"));
    /** What fixes cobalt gear on an anvil: cobalt ingots. */
    private static final net.minecraft.tags.TagKey<Item> REPAIRS_COBALT = net.minecraft.tags.TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("cobaltified", "repairs_cobalt_gear"));
    public static final ToolMaterial COBALT_TOOL = new ToolMaterial(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 2850, 11.0f, 5.0f, 20, REPAIRS_COBALT);
    public static final ArmorMaterial COBALT_ARMOR = new ArmorMaterial(45, Map.of(ArmorType.BOOTS, 3, ArmorType.LEGGINGS, 6, ArmorType.CHESTPLATE, 8, ArmorType.HELMET, 3, ArmorType.BODY, 14), 20, SoundEvents.ARMOR_EQUIP_NETHERITE, 4.0f, 0.15f, REPAIRS_COBALT, COBALT_ASSET);

    public static final Item COBALT_INGOT = reg("cobalt_ingot", Item::new, new Item.Properties().fireResistant());
    public static final Item COBALT_NUGGET = reg("cobalt_nugget", Item::new, new Item.Properties().fireResistant());
    public static final Item RAW_COBALT = reg("raw_cobalt", Item::new, new Item.Properties());
    public static final Item COBALT_UPGRADE = reg("cobalt_upgrade_smithing_template", Item::new, new Item.Properties().rarity(Rarity.RARE));
    public static final Item COBALT_APPLE = reg("cobalt_apple", Item::new, new Item.Properties().rarity(Rarity.RARE)
        .food(new FoodProperties.Builder().nutrition(6).saturationModifier(1.2f).alwaysEdible().build(),
            Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(List.of(
                new MobEffectInstance(MobEffects.HASTE, 2400, 1),
                new MobEffectInstance(MobEffects.SPEED, 2400, 1),
                new MobEffectInstance(MobEffects.STRENGTH, 2400, 1),
                // a golden apple
                new MobEffectInstance(MobEffects.REGENERATION, 100, 1),
                new MobEffectInstance(MobEffects.ABSORPTION, 2400, 0)
            ))).build()));
    public static final Item ENCHANTED_COBALT_APPLE = reg("enchanted_cobalt_apple", Item::new, new Item.Properties().rarity(Rarity.EPIC)
        .component(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)
        .food(new FoodProperties.Builder().nutrition(6).saturationModifier(1.2f).alwaysEdible().build(),
            Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(List.of(
                new MobEffectInstance(MobEffects.HASTE, 2400, 1),
                new MobEffectInstance(MobEffects.SPEED, 2400, 1),
                new MobEffectInstance(MobEffects.STRENGTH, 2400, 1),
                // an enchanted golden apple
                new MobEffectInstance(MobEffects.REGENERATION, 400, 1),
                new MobEffectInstance(MobEffects.RESISTANCE, 6000, 0),
                new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 6000, 0),
                new MobEffectInstance(MobEffects.ABSORPTION, 2400, 3)
            ))).build()));

    public static final Item COBALT_SWORD = reg("cobalt_sword", Item::new, new Item.Properties().sword(COBALT_TOOL, 4.0f, -2.2f).fireResistant());
    public static final Item COBALT_PICKAXE = reg("cobalt_pickaxe", Item::new, new Item.Properties().pickaxe(COBALT_TOOL, 1.5f, -2.6f).fireResistant());
    public static final Item COBALT_AXE = reg("cobalt_axe", Item::new, new Item.Properties().axe(COBALT_TOOL, 6.0f, -2.9f).fireResistant());
    public static final Item COBALT_SHOVEL = reg("cobalt_shovel", Item::new, new Item.Properties().shovel(COBALT_TOOL, 2.0f, -2.8f).fireResistant());
    public static final Item COBALT_HOE = reg("cobalt_hoe", Item::new, new Item.Properties().hoe(COBALT_TOOL, -4.0f, 0.0f).fireResistant());
    public static final Item COBALT_SPEAR = reg("cobalt_spear", Item::new, new Item.Properties().spear(COBALT_TOOL, 1.05f, 1.35f, 0.35f, 2.5f, 8.5f, 5.5f, 5.1f, 8.75f, 4.6f).fireResistant());

    public static final Item COBALT_BOW = reg("cobalt_bow", com.mrdomination80.cobaltified.item.CobaltBowItem::new, new Item.Properties().durability(1000).repairable(COBALT_INGOT).enchantable(20).fireResistant()
        .component(net.minecraft.core.component.DataComponents.LORE, com.mrdomination80.cobaltified.item.CobaltBowItem.LORE));

    public static final Item COBALT_HELMET = reg("cobalt_helmet", Item::new, new Item.Properties().humanoidArmor(COBALT_ARMOR, ArmorType.HELMET).fireResistant());
    public static final Item COBALT_CHESTPLATE = reg("cobalt_chestplate", Item::new, new Item.Properties().humanoidArmor(COBALT_ARMOR, ArmorType.CHESTPLATE).fireResistant());
    public static final Item COBALT_LEGGINGS = reg("cobalt_leggings", Item::new, new Item.Properties().humanoidArmor(COBALT_ARMOR, ArmorType.LEGGINGS).fireResistant());
    public static final Item COBALT_BOOTS = reg("cobalt_boots", Item::new, new Item.Properties().humanoidArmor(COBALT_ARMOR, ArmorType.BOOTS).fireResistant());
    public static final Item COBALT_KING_SPAWN_EGG = reg("cobalt_king_spawn_egg", SpawnEggItem::new, new Item.Properties().spawnEgg(com.mrdomination80.cobaltified.entity.CobaltKingEntity.TYPE));
    public static final Item COBALT_GUARD_SPAWN_EGG = reg("cobalt_guard_spawn_egg", SpawnEggItem::new, new Item.Properties().spawnEgg(com.mrdomination80.cobaltified.entity.CobaltGuardEntity.TYPE));
    public static final Item COBALT_HORSE_ARMOR = reg("cobalt_horse_armor", Item::new, new Item.Properties().horseArmor(COBALT_ARMOR).fireResistant());
    public static final Item COBALT_NAUTILUS_ARMOR = reg("cobalt_nautilus_armor", Item::new, new Item.Properties().nautilusArmor(COBALT_ARMOR).fireResistant());

    private static Item reg(String name, Function<Item.Properties, Item> fn, Item.Properties props) {
        Identifier id = Identifier.fromNamespaceAndPath("cobaltified", name);
        return Registry.register(BuiltInRegistries.ITEM, id, fn.apply(props.setId(ResourceKey.create(Registries.ITEM, id))));
    }

    public static void init() {
        // Old saves had the helmet as "cobalt_crown": turn those into Cobalt Helmets instead of deleting them
        ((net.fabricmc.fabric.api.event.registry.FabricRegistry) BuiltInRegistries.ITEM).addAlias(Identifier.fromNamespaceAndPath("cobaltified", "cobalt_crown"), Identifier.fromNamespaceAndPath("cobaltified", "cobalt_helmet"));
        // Cobaltified's own creative tab: the only tab Cobaltified items appear in
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath("cobaltified", "cobaltified"),
            net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab.builder()
                .title(net.minecraft.network.chat.Component.translatable("itemGroup.cobaltified"))
                .icon(() -> new ItemStack(CobaltBlocks.COBALT_BLOCK))
                .displayItems((params, out) -> {
                    out.accept(RAW_COBALT); out.accept(COBALT_NUGGET); out.accept(COBALT_INGOT);
                    out.accept(CobaltBlocks.COBALT_ORE); out.accept(CobaltBlocks.DEEPSLATE_COBALT_ORE);
                    out.accept(CobaltBlocks.RAW_COBALT_BLOCK); out.accept(CobaltBlocks.COBALT_BLOCK);
                    out.accept(COBALT_UPGRADE);
                    out.accept(COBALT_SWORD); out.accept(COBALT_SPEAR); out.accept(COBALT_BOW); out.accept(COBALT_PICKAXE);
                    out.accept(COBALT_AXE); out.accept(COBALT_SHOVEL); out.accept(COBALT_HOE);
                    out.accept(COBALT_HELMET); out.accept(COBALT_CHESTPLATE); out.accept(COBALT_LEGGINGS); out.accept(COBALT_BOOTS);
                    out.accept(COBALT_HORSE_ARMOR); out.accept(COBALT_NAUTILUS_ARMOR);
                    out.accept(COBALT_APPLE); out.accept(ENCHANTED_COBALT_APPLE);
                    for (net.minecraft.world.level.block.Block b : List.of(CobaltBlocks.COBALT_BRICKS, CobaltBlocks.COBALT_BRICK_STAIRS, CobaltBlocks.COBALT_BRICK_SLAB, CobaltBlocks.COBALT_BRICK_WALL,
                        CobaltBlocks.DARK_COBALT_BRICKS, CobaltBlocks.DARK_COBALT_BRICK_STAIRS, CobaltBlocks.DARK_COBALT_BRICK_SLAB, CobaltBlocks.DARK_COBALT_BRICK_WALL,
                        CobaltBlocks.POLISHED_COBALT, CobaltBlocks.CHISELED_COBALT, CobaltBlocks.COBALT_PILLAR, CobaltBlocks.COBALT_LAMP, CobaltBlocks.COBALT_THRONE)) out.accept(b);
                    out.accept(COBALT_KING_SPAWN_EGG); out.accept(COBALT_GUARD_SPAWN_EGG);
                })
                .build());
    }
}