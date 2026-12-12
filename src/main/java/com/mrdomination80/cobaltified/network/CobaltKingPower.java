package com.mrdomination80.cobaltified.network;
import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import com.mrdomination80.cobaltified.power.CobaltBeam;
import com.mrdomination80.cobaltified.power.CobaltTeleport;
import com.mrdomination80.cobaltified.power.CrownLook;
import com.mrdomination80.cobaltified.registry.CobaltItems;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public class CobaltKingPower {
    public static final int TRANSFORM_TICKS = 1200;     // 1 minute
    public static final float KING_FLY_SPEED = 0.1f; // creative flight is 0.05
    public static final int TRANSFORM_COOLDOWN = 12000; // 10 minutes
    public static final String[] ABILITY_NAMES = { "Cobalt Beam", "Shockwave", "Cobalt Dash", "Lightning Strike", "Cobalt Shield", "Teleport" };
    public static final int[] ABILITY_COOLDOWNS = { 20, 160, 60, 100, 600, 100 }; // beam's real cooldown = seconds held (see stopBeam)
    public static final int ABILITY_COUNT = ABILITY_NAMES.length;
    public static final int ACTION_TRANSFORM = 0, ACTION_ABILITY_BASE = 10, ACTION_BEAM_START = 20, ACTION_BEAM_STOP = 21;
    public static final int BEAM_MAX_TICKS = 200; // 10 seconds of continuous beam

    /** client -> server: 0 = transform, 10+n = use ability n */
    public record ActionPayload(int action) implements CustomPacketPayload {
        public static final Type<ActionPayload> ID = new Type<>(Identifier.fromNamespaceAndPath("cobaltified", "king_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ActionPayload::action, ActionPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }
    /** server -> all clients: who is transformed */
    public record SyncStatePayload(UUID playerId, boolean active) implements CustomPacketPayload {
        public static final Type<SyncStatePayload> ID = new Type<>(Identifier.fromNamespaceAndPath("cobaltified", "king_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncStatePayload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8.map(UUID::fromString, UUID::toString), SyncStatePayload::playerId, ByteBufCodecs.BOOL, SyncStatePayload::active, SyncStatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }
    /** server -> owner: remaining form time and transform cooldown, so the client can answer R instantly */
    public record OwnStatePayload(int activeTicks, int cooldownTicks) implements CustomPacketPayload {
        public static final Type<OwnStatePayload> ID = new Type<>(Identifier.fromNamespaceAndPath("cobaltified", "king_own_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OwnStatePayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, OwnStatePayload::activeTicks, ByteBufCodecs.VAR_INT, OwnStatePayload::cooldownTicks, OwnStatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }
    /** server -> owner: an ability was used and is now recharging */
    public record AbilityCooldownPayload(int ability, int ticks) implements CustomPacketPayload {
        public static final Type<AbilityCooldownPayload> ID = new Type<>(Identifier.fromNamespaceAndPath("cobaltified", "king_ability_cd"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AbilityCooldownPayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, AbilityCooldownPayload::ability, ByteBufCodecs.VAR_INT, AbilityCooldownPayload::ticks, AbilityCooldownPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    private static final Map<UUID, Integer> ACTIVE_TICKS = new HashMap<>();
    private static final Map<UUID, Integer> COOLDOWN_TICKS = new HashMap<>();
    private static final Map<UUID, int[]> ABILITY_CD = new HashMap<>();
    private static final Map<UUID, Integer> NO_FALL = new HashMap<>();
    private static final Map<UUID, Integer> BEAMING = new HashMap<>(); // ticks the beam has been held

    /** True while this player is the Cobalt King (server side). */
    public static boolean isActive(UUID id) { return ACTIVE_TICKS.getOrDefault(id, 0) > 0; }
    private static final DustParticleOptions RING = new DustParticleOptions(0x3A7BFF, 1.2f);

    /** Fire and magic resistance per worn cobalt piece: 15% each, 60% for the full set (the King's own attacks ignore it). */
    public static final float RESIST_PER_PIECE = 0.15f;

    private static int cobaltPieces(LivingEntity p) {
        int n = 0;
        if (p.getItemBySlot(EquipmentSlot.HEAD).is(CobaltItems.COBALT_HELMET)) n++;
        if (p.getItemBySlot(EquipmentSlot.CHEST).is(CobaltItems.COBALT_CHESTPLATE)) n++;
        if (p.getItemBySlot(EquipmentSlot.LEGS).is(CobaltItems.COBALT_LEGGINGS)) n++;
        if (p.getItemBySlot(EquipmentSlot.FEET).is(CobaltItems.COBALT_BOOTS)) n++;
        return n;
    }

    public static float resist(LivingEntity e, net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (!(e instanceof ServerPlayer) || source.getEntity() instanceof CobaltKingEntity) return amount;
        if (!source.is(DamageTypeTags.IS_FIRE) && !source.is(DamageTypes.MAGIC) && !source.is(DamageTypes.INDIRECT_MAGIC)) return amount;
        return amount * (1 - RESIST_PER_PIECE * cobaltPieces(e));
    }

    public static boolean hasFullCobaltSet(LivingEntity p) {
        return p.getItemBySlot(EquipmentSlot.HEAD).is(CobaltItems.COBALT_HELMET)
            && p.getItemBySlot(EquipmentSlot.CHEST).is(CobaltItems.COBALT_CHESTPLATE)
            && p.getItemBySlot(EquipmentSlot.LEGS).is(CobaltItems.COBALT_LEGGINGS)
            && p.getItemBySlot(EquipmentSlot.FEET).is(CobaltItems.COBALT_BOOTS);
    }

    private static String secs(int ticks) {
        int s = (ticks + 19) / 20;
        return s >= 60 ? (s / 60) + "m " + (s % 60) + "s" : s + "s";
    }

    public static void init() {
        CrownLook.init();
        PayloadTypeRegistry.serverboundPlay().register(ActionPayload.ID, ActionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncStatePayload.ID, SyncStatePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OwnStatePayload.ID, OwnStatePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AbilityCooldownPayload.ID, AbilityCooldownPayload.CODEC);

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer p) {
                if (NO_FALL.getOrDefault(p.getUUID(), 0) > 0 && source.is(DamageTypes.FALL)) return false;
                if (ACTIVE_TICKS.getOrDefault(p.getUUID(), 0) > 0 && source.is(DamageTypes.LIGHTNING_BOLT)) return false;
            }
            return true;
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer p && ACTIVE_TICKS.getOrDefault(p.getUUID(), 0) > 0) endForm(p);
            return true;
        });

        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.ID, (payload, ctx) -> {
            ServerPlayer p = ctx.player();
            ctx.server().execute(() -> {
                int a = payload.action();
                if (a == ACTION_TRANSFORM) tryTransform(p);
                else if (a >= ACTION_ABILITY_BASE && a < ACTION_ABILITY_BASE + ABILITY_COUNT) useAbility(p, a - ACTION_ABILITY_BASE);
                else if (a == ACTION_BEAM_START) startBeam(p);
                else if (a == ACTION_BEAM_STOP) stopBeam(p);
            });
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer p = handler.getPlayer();
            load(p);
            boolean king = isActive(p.getUUID());
            if (!king) CrownLook.revertAll(p);
            if (!king && p.getAbilities().getFlyingSpeed() == KING_FLY_SPEED) { p.getAbilities().setFlyingSpeed(0.05f); p.onUpdateAbilities(); }
            if (king) { // pick up exactly where they left off, in mid-air if need be
                NO_FALL.put(p.getUUID(), 100);
                p.getAbilities().mayfly = true;
                p.getAbilities().setFlyingSpeed(KING_FLY_SPEED);
                if (!p.onGround()) p.getAbilities().flying = true;
                p.onUpdateAbilities();
                p.setGlowingTag(true);
                syncAll(p, true);
            }
            // tell the newcomer who is a King already (themselves included): a fresh game knows nobody
            for (UUID id : ACTIVE_TICKS.keySet()) if (id.equals(p.getUUID()) || server.getPlayerList().getPlayer(id) != null) ServerPlayNetworking.send(p, new SyncStatePayload(id, true));
            ServerPlayNetworking.send(p, new OwnStatePayload(ACTIVE_TICKS.getOrDefault(p.getUUID(), 0), COOLDOWN_TICKS.getOrDefault(p.getUUID(), 0)));
        });

        // a King who leaves keeps their form (load() picks it up again); the others just stop seeing one
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
            UUID id = handler.getPlayer().getUUID();
            if (isActive(id) && server.getPlayerList().getPlayer(id) == null)
                for (ServerPlayer other : server.getPlayerList().getPlayers()) ServerPlayNetworking.send(other, new SyncStatePayload(id, false));
        }));
        // nothing may leak from one singleplayer world into the next
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            for (Map<UUID, ?> m : List.of(ACTIVE_TICKS, COOLDOWN_TICKS, ABILITY_CD, NO_FALL, BEAMING)) m.clear();
            FREE.clear();
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                UUID id = p.getUUID();
                COOLDOWN_TICKS.computeIfPresent(id, (k, v) -> v > 1 ? v - 1 : null);
                NO_FALL.computeIfPresent(id, (k, v) -> v > 1 ? v - 1 : null);
                int[] cds = ABILITY_CD.get(id);
                if (cds != null) for (int i = 0; i < cds.length; i++) if (cds[i] > 0) cds[i]--;
                int rem = ACTIVE_TICKS.getOrDefault(id, 0);
                if (rem > 0) {
                    if ((!hasFullCobaltSet(p) && !FREE.contains(id)) || rem == 1 || !p.isAlive()) endForm(p);
                    else {
                        ACTIVE_TICKS.put(id, rem - 1);
                        // King flight: double-tap jump, twice creative speed
                        if (!p.getAbilities().mayfly || p.getAbilities().getFlyingSpeed() != KING_FLY_SPEED) {
                            p.getAbilities().mayfly = true; p.getAbilities().setFlyingSpeed(KING_FLY_SPEED); p.onUpdateAbilities();
                        }
                        if (p.getAbilities().flying && p.tickCount % 2 == 0) // cobalt thruster trail
                            ((ServerLevel) p.level()).sendParticles(com.mrdomination80.cobaltified.power.CobaltBeam.OUTER, p.getX(), p.getY() - 0.1, p.getZ(), 2, 0.12, 0.05, 0.12, 0.0);
                        p.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 25, 4, true, false));
                        ServerLevel sl = (ServerLevel) p.level();
                        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.getX(), p.getY() + 1.0, p.getZ(), 4, 0.35, 0.6, 0.35, 0.02);
                        tickBeam(p, sl);
                    }
                }
                save(p);
            }
        });
    }

    /** Form time left, transform cooldown and whether it came from a throne: saved with the player, so it survives leaving the world. */
    private static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<List<Integer>> SAVED =
        net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("cobaltified", "king_form"), com.mojang.serialization.Codec.INT.listOf());

    private static void save(ServerPlayer p) {
        UUID id = p.getUUID();
        int active = ACTIVE_TICKS.getOrDefault(id, 0), cooldown = COOLDOWN_TICKS.getOrDefault(id, 0);
        if (active > 0 || cooldown > 0) p.setAttached(SAVED, List.of(active, cooldown, FREE.contains(id) ? 1 : 0));
        else if (p.hasAttached(SAVED)) p.removeAttached(SAVED);
    }

    private static void load(ServerPlayer p) {
        UUID id = p.getUUID();
        forget(id);
        List<Integer> l = p.getAttached(SAVED);
        if (l == null || l.size() != 3) return;
        if (l.get(0) > 0) { ACTIVE_TICKS.put(id, l.get(0)); ABILITY_CD.put(id, new int[ABILITY_COUNT]); if (l.get(2) == 1) FREE.add(id); }
        if (l.get(1) > 0) COOLDOWN_TICKS.put(id, l.get(1));
    }

    private static void forget(UUID id) {
        ACTIVE_TICKS.remove(id); COOLDOWN_TICKS.remove(id); ABILITY_CD.remove(id); NO_FALL.remove(id); BEAMING.remove(id); FREE.remove(id);
    }

    private static void endForm(ServerPlayer p) {
        UUID id = p.getUUID();
        ACTIVE_TICKS.remove(id);
        FREE.remove(id);
        ABILITY_CD.remove(id);
        BEAMING.remove(id);
        CrownLook.revertAll(p);
        if (p.getAbilities().flying || !p.onGround()) NO_FALL.put(id, 200); // form ran out mid-air: no splat
        p.getAbilities().setFlyingSpeed(0.05f);
        if (!p.isCreative() && !p.isSpectator()) { p.getAbilities().mayfly = false; p.getAbilities().flying = false; }
        p.onUpdateAbilities();
        p.setGlowingTag(false);
        syncAll(p, false);
        ServerPlayNetworking.send(p, new OwnStatePayload(0, COOLDOWN_TICKS.getOrDefault(id, 0)));
        p.sendOverlayMessage(Component.literal("Cobalt King Form Ended.").withColor(0x3898FF));
    }

    /** Players transformed by a throne: no armor needed, and their normal cooldown is left alone. */
    private static final java.util.Set<UUID> FREE = new java.util.HashSet<>();

    public static void transformFree(ServerPlayer p) {
        UUID id = p.getUUID();
        if (ACTIVE_TICKS.getOrDefault(id, 0) > 0) return;
        FREE.add(id);
        award(p, "throne");
        begin(p, COOLDOWN_TICKS.getOrDefault(id, 0));
    }

    private static void tryTransform(ServerPlayer p) {
        UUID id = p.getUUID();
        if (!hasFullCobaltSet(p)) { p.sendOverlayMessage(Component.literal("Requires the full Armor set!").withColor(0xFF5555)); return; }
        if (ACTIVE_TICKS.getOrDefault(id, 0) > 0) return;
        int cd = COOLDOWN_TICKS.getOrDefault(id, 0);
        if (cd > 0) { p.sendOverlayMessage(Component.literal("Cobalt King on cooldown: " + secs(cd)).withColor(0xFFAA00)); return; }
        COOLDOWN_TICKS.put(id, TRANSFORM_COOLDOWN);
        begin(p, TRANSFORM_COOLDOWN);
    }

    /** Completes one of our advancements that no vanilla trigger can spot. */
    public static void award(ServerPlayer p, String name) {
        var a = ((ServerLevel) p.level()).getServer().getAdvancements().get(Identifier.fromNamespaceAndPath("cobaltified", name));
        if (a != null) p.getAdvancements().award(a, "done");
    }

    private static void begin(ServerPlayer p, int cooldown) {
        UUID id = p.getUUID();
        award(p, "transform");
        ACTIVE_TICKS.put(id, TRANSFORM_TICKS);
        ABILITY_CD.put(id, new int[ABILITY_COUNT]);
        p.setGlowingTag(true);
        CrownLook.makeCrown(p.getItemBySlot(EquipmentSlot.HEAD));
        CrownLook.bindArmor(p);
        p.level().playSound(null, p.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.5f, 0.75f);
        syncAll(p, true);
        ServerPlayNetworking.send(p, new OwnStatePayload(TRANSFORM_TICKS, cooldown));
        p.sendOverlayMessage(Component.literal("YOU ARE NOW THE COBALT KING! (1 min)").withColor(0x1E64FF));
    }

    private static void useAbility(ServerPlayer p, int a) {
        UUID id = p.getUUID();
        if (ACTIVE_TICKS.getOrDefault(id, 0) <= 0) return;
        int[] cds = ABILITY_CD.computeIfAbsent(id, k -> new int[ABILITY_COUNT]);
        if (cds[a] > 0) { p.sendOverlayMessage(Component.literal(ABILITY_NAMES[a] + " recharging: " + secs(cds[a])).withColor(0xFFAA00)); return; }
        ServerLevel sl = (ServerLevel) p.level();
        Vec3 look = p.getLookAngle();

        switch (a) {
            case 0 -> { return; } // Cobalt Beam is held down: see startBeam / tickBeam / stopBeam
            case 1 -> { // Shockwave
                sl.playSound(null, p.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.5f, 1.3f);
                for (int i = 0; i < 48; i++) {
                    double ang = i * Math.PI * 2 / 48;
                    for (double r = 2; r <= 7; r += 2.5)
                        sl.sendParticles(RING, p.getX() + Math.cos(ang) * r, p.getY() + 0.3, p.getZ() + Math.sin(ang) * r, 1, 0, 0.1, 0, 0);
                }
                for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(p.blockPosition()).inflate(7), e -> e != p && e.isAlive() && e.distanceTo(p) <= 7)) {
                    e.hurtServer(sl, p.damageSources().playerAttack(p), 14.0f);
                    e.knockback(2.0, p.getX() - e.getX(), p.getZ() - e.getZ(), p.damageSources().playerAttack(p), 0.0f);
                }
            }
            case 2 -> { // Cobalt Dash (the client applies the launch when it hears this succeeded)
                NO_FALL.put(id, 80);
                sl.playSound(null, p.blockPosition(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 1.5f, 1.4f);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 1, p.getZ(), 30, 0.4, 0.6, 0.4, 0.2);
            }
            case 3 -> { // Lightning Strike where you look
                Vec3 pos = p.pick(64, 0, false).getLocation();
                LightningBolt bolt = ((EntityType<LightningBolt>) BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("lightning_bolt"))).create(sl, EntitySpawnReason.TRIGGERED);
                if (bolt != null) { bolt.snapTo(pos); sl.addFreshEntity(bolt); }
                for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(pos, pos).inflate(3), e -> e != p && e.isAlive()))
                    e.hurtServer(sl, p.damageSources().playerAttack(p), 16.0f);
            }
            case 4 -> { // Cobalt Shield
                sl.playSound(null, p.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0f, 1.6f);
                p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 160, 2, true, true));
                p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 160, 3, true, true));
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 1, p.getZ(), 40, 0.7, 1.0, 0.7, 0.05);
            }
            case 5 -> { // Teleport to the block under the crosshair (max 500 blocks)
                Vec3 to = CobaltTeleport.aimedSpot(sl, p);
                if (to == null) { p.sendOverlayMessage(Component.literal("No block to teleport to (max 500 blocks)").withColor(0xFF5555)); return; }
                CobaltTeleport.teleport(sl, p, to, SoundSource.PLAYERS);
                NO_FALL.put(id, 40);
            }
            default -> { return; }
        }
        cds[a] = ABILITY_COOLDOWNS[a];
        ServerPlayNetworking.send(p, new AbilityCooldownPayload(a, cds[a]));
    }

    // ---- Cobalt Beam: hold right-click. Max 10s, then (or on release) 5s cooldown ----
    private static void startBeam(ServerPlayer p) {
        UUID id = p.getUUID();
        if (!isActive(id) || BEAMING.containsKey(id)) return;
        int[] cds = ABILITY_CD.computeIfAbsent(id, k -> new int[ABILITY_COUNT]);
        if (cds[0] > 0) { p.sendOverlayMessage(Component.literal(ABILITY_NAMES[0] + " recharging: " + secs(cds[0])).withColor(0xFFAA00)); return; }
        BEAMING.put(id, 0);
        p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4f, 1.8f);
    }

    private static void tickBeam(ServerPlayer p, ServerLevel sl) {
        UUID id = p.getUUID();
        Integer t = BEAMING.get(id);
        if (t == null) return;
        t++;
        BEAMING.put(id, t);
        // drawn every tick; deals 12 damage every half second (= 24 damage per second)
        float dmg = (t % 10 == 1) ? 12.0f : 0.0f;
        // fired from the LEFT hand, aimed at whatever the crosshair is on
        Vec3 start = CobaltBeam.hand(p, true);
        Vec3 aim = p.pick(40, 0, false).getLocation();
        Vec3 dir = aim.distanceToSqr(start) > 1.0 ? aim.subtract(start) : p.getLookAngle();
        CobaltBeam.fire(sl, p, start, dir, 40, dmg, p.damageSources().indirectMagic(p, p), 1);
        if (t % 20 == 0) sl.playSound(null, p.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 1.2f, 1.6f);
        if (t >= BEAM_MAX_TICKS) stopBeam(p);
    }

    private static void stopBeam(ServerPlayer p) {
        UUID id = p.getUUID();
        Integer held = BEAMING.remove(id);
        if (held == null) return;
        int[] cds = ABILITY_CD.computeIfAbsent(id, k -> new int[ABILITY_COUNT]);
        // cooldown = however many seconds you held it (rounded up, at least 1s)
        cds[0] = Math.max(20, ((held + 19) / 20) * 20);
        ServerPlayNetworking.send(p, new AbilityCooldownPayload(0, cds[0]));
        p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2f, 1.6f);
    }

    private static void syncAll(ServerPlayer target, boolean active) {
        SyncStatePayload pkt = new SyncStatePayload(target.getUUID(), active);
        for (ServerPlayer other : ((ServerLevel) target.level()).getServer().getPlayerList().getPlayers()) ServerPlayNetworking.send(other, pkt);
    }
}
