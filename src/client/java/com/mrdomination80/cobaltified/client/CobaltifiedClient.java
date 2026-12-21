package com.mrdomination80.cobaltified.client;
import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import com.mrdomination80.cobaltified.network.CobaltKingPower;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public class CobaltifiedClient implements ClientModInitializer {
    public static final Set<UUID> TRANSFORMED_PLAYERS = com.mrdomination80.cobaltified.power.KingState.CLIENT; // shared so the empty-hands mixin can see it
    private static final KeyMapping.Category CAT = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("cobaltified", "cobaltified"));
    private static final int CHANNEL_TICKS = 40;
    private static final int N = CobaltKingPower.ABILITY_COUNT;
    public static KeyMapping KEY_TRANSFORM;

    private static int holdTicks = 0;
    private static boolean holdBlocked = false;
    private static int activeTicks = 0, cooldownTicks = 0;
    private static final int[] abilityCd = new int[N], abilityCdMax = new int[N];
    private static ItemStack[] icons;
    private static int lastSelected = -1, nameTimer = 0; // ability-name popup when switching slots
    private static boolean beamHeld = false; // right-click is holding the Cobalt Beam
    public static boolean isBeaming() { return beamHeld; }
    private static int beamTicks = 0;

    private static String secs(int ticks) {
        int s = (ticks + 19) / 20;
        return s >= 60 ? (s / 60) + "m " + (s % 60) + "s" : s + "s";
    }

    private static boolean isTransformed(Minecraft mc) {
        return mc.player != null && TRANSFORMED_PLAYERS.contains(mc.player.getUUID());
    }

    private static boolean blocksUse(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.player && isTransformed(mc);
    }

    @Override
    public void onInitializeClient() {
        net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry.registerModelLayer(
            com.mrdomination80.cobaltified.client.model.CobaltKingModel.LAYER, com.mrdomination80.cobaltified.client.model.CobaltKingModel::createBodyLayer);
        registerRenderer(CobaltKingEntity.TYPE, com.mrdomination80.cobaltified.client.render.CobaltKingRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry.registerModelLayer(
            com.mrdomination80.cobaltified.client.model.CobaltGuardModel.LAYER, com.mrdomination80.cobaltified.client.model.CobaltGuardModel::createBodyLayer);
        registerRenderer(com.mrdomination80.cobaltified.entity.CobaltGuardEntity.TYPE, com.mrdomination80.cobaltified.client.render.CobaltGuardRenderer::new);
        registerRenderer(com.mrdomination80.cobaltified.entity.SeatEntity.TYPE, net.minecraft.client.renderer.entity.NoopRenderer::new);
        KEY_TRANSFORM = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.cobaltified.transform", InputConstants.getKey("key.keyboard.r").getValue(), CAT));

        // ---- packets from the server ----
        ClientPlayNetworking.registerGlobalReceiver(CobaltKingPower.SyncStatePayload.ID, (payload, ctx) -> ctx.client().execute(() -> {
            if (payload.active()) TRANSFORMED_PLAYERS.add(payload.playerId());
            else TRANSFORMED_PLAYERS.remove(payload.playerId());
        }));
        ClientPlayNetworking.registerGlobalReceiver(CobaltKingPower.OwnStatePayload.ID, (payload, ctx) -> ctx.client().execute(() -> {
            activeTicks = payload.activeTicks();
            cooldownTicks = payload.cooldownTicks();
            if (activeTicks > 0) Arrays.fill(abilityCd, 0);
        }));
        ClientPlayNetworking.registerGlobalReceiver(CobaltKingPower.AbilityCooldownPayload.ID, (payload, ctx) -> ctx.client().execute(() -> {
            int a = payload.ability();
            if (a < 0 || a >= N) return;
            abilityCd[a] = abilityCdMax[a] = payload.ticks();
            if (a == 2 && ctx.client().player != null) { // Cobalt Dash: launch the way you're looking
                Vec3 look = ctx.client().player.getLookAngle();
                ctx.client().player.setDeltaMovement(look.x * 2.4, Math.max(0.4, look.y * 1.6 + 0.3), look.z * 2.4);
            }
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            TRANSFORMED_PLAYERS.clear(); beamHeld = false; beamTicks = 0; activeTicks = 0; cooldownTicks = 0; Arrays.fill(abilityCd, 0);
        });

        // ---- while transformed, right-click uses the selected ability instead of items/blocks ----
        UseItemCallback.EVENT.register((player, world, hand) -> blocksUse(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> blocksUse(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> blocksUse(player) ? InteractionResult.FAIL : InteractionResult.PASS);

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (!isTransformed(client)) {
                if (beamHeld) { beamHeld = false; beamTicks = 0; }
                return;
            }
            // Ability bar has N slots: keep the selected hotbar slot inside it (scrolling wraps around)
            Inventory inv = client.player.getInventory();
            int s = inv.getSelectedSlot();
            if (s >= N) inv.setSelectedSlot(s >= (N + 9) / 2 + 1 ? N - 1 : 0);
            int sel = inv.getSelectedSlot();
            boolean useDown = client.gui.screen() == null && client.options.keyUse.isDown();
            if (sel == 0) {
                // Cobalt Beam: fires while right-click is held (server caps it at 10s, then 5s cooldown)
                while (client.options.keyUse.consumeClick()) { }
                if (useDown && !beamHeld) {
                    beamHeld = true; beamTicks = 0;
                    ClientPlayNetworking.send(new CobaltKingPower.ActionPayload(CobaltKingPower.ACTION_BEAM_START));
                }
            } else if (client.gui.screen() == null) {
                while (client.options.keyUse.consumeClick())
                    ClientPlayNetworking.send(new CobaltKingPower.ActionPayload(CobaltKingPower.ACTION_ABILITY_BASE + sel));
            }
            if (beamHeld && (!useDown || sel != 0)) {
                beamHeld = false; beamTicks = 0;
                ClientPlayNetworking.send(new CobaltKingPower.ActionPayload(CobaltKingPower.ACTION_BEAM_STOP));
            }
            if (beamHeld && abilityCd[0] == 0 && beamTicks < CobaltKingPower.BEAM_MAX_TICKS) beamTicks++;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != null) com.mrdomination80.cobaltified.client.render.KingFlight.tick(client.level);
            if (activeTicks > 0) activeTicks--;
            if (cooldownTicks > 0) cooldownTicks--;
            for (int i = 0; i < N; i++) if (abilityCd[i] > 0) abilityCd[i]--;
            if (client.player == null) return;

            // Show the ability's name above the bar whenever the selection changes
            if (isTransformed(client)) {
                int sel = client.player.getInventory().getSelectedSlot();
                if (sel != lastSelected) { lastSelected = sel; nameTimer = 40; }
                else if (nameTimer > 0) nameTimer--;
            } else { lastSelected = -1; nameTimer = 0; }

            if (KEY_TRANSFORM.isDown()) {
                if (holdBlocked) return;
                if (holdTicks == 0) {
                    // Check everything the moment R is pressed, before any channeling
                    String err = null;
                    if (isTransformed(client)) err = "You are already the Cobalt King! (" + secs(activeTicks) + " left)";
                    else if (!CobaltKingPower.hasFullCobaltSet(client.player)) err = "Requires the full Armor set!";
                    else if (cooldownTicks > 0) err = "Cobalt King on cooldown: " + secs(cooldownTicks);
                    if (err != null) {
                        client.player.sendOverlayMessage(Component.literal(err).withColor(0xFF5555));
                        holdBlocked = true;
                        return;
                    }
                }
                holdTicks++;
                int pct = Math.min(100, holdTicks * 100 / CHANNEL_TICKS);
                int bars = pct / 10;
                client.player.sendOverlayMessage(Component.literal("Channeling Cobalt King Power  " + "|".repeat(bars) + ".".repeat(10 - bars) + "  " + pct + "%").withColor(0x3898FF));
                if (holdTicks % 3 == 0)
                    client.level.addParticle(ParticleTypes.ELECTRIC_SPARK, client.player.getX() + (Math.random() - 0.5), client.player.getY() + 1.0, client.player.getZ() + (Math.random() - 0.5), 0, 0.05, 0);
                if (holdTicks >= CHANNEL_TICKS) {
                    ClientPlayNetworking.send(new CobaltKingPower.ActionPayload(CobaltKingPower.ACTION_TRANSFORM));
                    holdTicks = 0;
                    holdBlocked = true; // let go of R before it can do anything again
                }
            } else {
                if (holdTicks > 0) client.player.sendOverlayMessage(Component.literal("Transformation Cancelled.").withColor(0x888888));
                holdTicks = 0;
                holdBlocked = false;
            }
        });

        // ---- ability hotbar replaces the normal hotbar while transformed ----
        HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, original -> replacing(original, g -> {
            Minecraft mc = Minecraft.getInstance();
            if (isTransformed(mc)) drawAbilityBar(g, mc);
            else original.extractRenderState(g);
        }));
        // ...and the item-name popup shows the ability name instead of the held item's name
        HudElementRegistry.replaceElement(VanillaHudElements.HELD_ITEM_TOOLTIP, original -> replacing(original, g -> {
            Minecraft mc = Minecraft.getInstance();
            if (!isTransformed(mc)) { original.extractRenderState(g); return; }
            if (nameTimer <= 0) return;
            int sel = Math.min(mc.player.getInventory().getSelectedSlot(), N - 1);
            int alpha = Math.min(255, nameTimer * 256 / 10);
            if (alpha > 8) g.centeredText(mc.font, CobaltKingPower.ABILITY_NAMES[sel], g.guiWidth() / 2, g.guiHeight() - 59, (alpha << 24) | 0x6FE4FF);
        }));
    }

    /** Draws our version of a HUD element, while the original keeps ticking its own animations. */
    private static HudElement replacing(HudElement original, java.util.function.Consumer<GuiGraphicsExtractor> draw) {
        return new HudElement() {
            @Override public void update(net.minecraft.client.DeltaTracker delta) { original.update(delta); }
            @Override public void extractRenderState(GuiGraphicsExtractor g) { draw.accept(g); }
        };
    }

    private static <T extends net.minecraft.world.entity.Entity> void registerRenderer(net.minecraft.world.entity.EntityType<? extends T> type, net.minecraft.client.renderer.entity.EntityRendererProvider<T> provider) {
        net.minecraft.client.renderer.entity.EntityRenderers.register(net.minecraft.client.core.registries.BuiltInClientRegistries.ENTITY_RENDERER, type, provider);
    }

    private static void drawAbilityBar(GuiGraphicsExtractor g, Minecraft mc) {
        int slot = 22;
        int x0 = g.guiWidth() / 2 - (N * slot) / 2;
        int y0 = g.guiHeight() - 23;
        int sel = mc.player.getInventory().getSelectedSlot();
        // Created here (not at startup) because items aren't ready yet while the game is loading
        if (icons == null) icons = new ItemStack[] { new ItemStack(Items.BEACON), new ItemStack(Items.MACE), new ItemStack(Items.FEATHER), new ItemStack(Items.TRIDENT), new ItemStack(Items.SHIELD), new ItemStack(Items.ENDER_PEARL) };

        g.fill(x0 - 3, y0 - 3, x0 + N * slot + 1, y0 + slot + 1, 0xC0081030);
        for (int i = 0; i < N; i++) {
            int x = x0 + i * slot;
            boolean selected = i == sel;
            g.fill(x - 1, y0 - 1, x + 21, y0 + 21, selected ? 0xFF6FE4FF : 0xFF23408F);
            g.fill(x, y0, x + 20, y0 + 20, selected ? 0xFF1A3A8A : 0xFF0B1638);
            g.item(icons[i], x + 2, y0 + 2);
            if (i == 0 && beamHeld && abilityCd[0] == 0) { // beam firing: cyan bar drains over 10s
                int h = 20 * (CobaltKingPower.BEAM_MAX_TICKS - beamTicks) / CobaltKingPower.BEAM_MAX_TICKS;
                g.fill(x, y0 + 20 - h, x + 20, y0 + 20, 0x6040E0FF);
            }
            if (abilityCd[i] > 0 && abilityCdMax[i] > 0) {
                int h = 20 * abilityCd[i] / abilityCdMax[i];
                g.fill(x, y0 + 20 - h, x + 20, y0 + 20, 0xB0000000);
                g.centeredText(mc.font, String.valueOf((abilityCd[i] + 19) / 20), x + 10, y0 + 6, 0xFFFFFFFF);
            }
            g.text(mc.font, String.valueOf(i + 1), x + 1, y0 + 1, 0xFF9FC8FF, true);
        }
        // Info sits to the LEFT of the bar, right-aligned, so it never runs off the screen edge
        String name = CobaltKingPower.ABILITY_NAMES[Math.min(sel, N - 1)] + (sel == 0 ? " (hold)" : "");
        String timer = "King: " + secs(activeTicks);
        int right = x0 - 6;
        g.text(mc.font, name, Math.max(2, right - mc.font.width(name)), y0 + 1, 0xFF6FE4FF, true);
        g.text(mc.font, timer, Math.max(2, right - mc.font.width(timer)), y0 + 12, 0xFF9FC8FF, true);
    }
}
