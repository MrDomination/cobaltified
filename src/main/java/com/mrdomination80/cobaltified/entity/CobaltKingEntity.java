package com.mrdomination80.cobaltified.entity;
import com.mrdomination80.cobaltified.power.BeamEffects;
import com.mrdomination80.cobaltified.power.CobaltBeam;
import com.mrdomination80.cobaltified.power.CobaltTeleport;
import com.mrdomination80.cobaltified.registry.CobaltItems;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

public class CobaltKingEntity extends Monster {
    public static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("cobaltified", "cobalt_king"));
    public static final EntityType<CobaltKingEntity> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
        EntityType.Builder.of(CobaltKingEntity::new, MobCategory.MONSTER).sized(0.75f, 2.35f).fireImmune().build(KEY));

    private final ServerBossEvent bossBar = new ServerBossEvent(java.util.UUID.randomUUID(), Component.literal("The Cobalt King").withColor(0x1E64FF), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_20);
    private int laserCooldown = 40;
    private int teleportCooldown = 100;

    // ---- animation events (server -> client through broadcastEntityEvent) ----
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_FLYING =
        net.minecraft.network.syncher.SynchedEntityData.defineId(CobaltKingEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_SWEEPING =
        net.minecraft.network.syncher.SynchedEntityData.defineId(CobaltKingEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    public static final byte EVT_INTRO = 100, EVT_BEAM_LEFT = 101, EVT_BEAM_RIGHT = 102, EVT_TELEPORT = 103, EVT_SLASH = 104;
    public static final int INTRO_TICKS = 58;   // awaken -> flex -> roar -> slam, he stands still meanwhile
    public static final int BEAM_WINDUP = 10;   // arm draws back and points before the laser fires
    public static final int DEATH_TICKS = 70;   // stagger -> knees -> reach -> collapse -> shatter

    private int introAge = -1;                  // server: ticks into the intro, -1 = not playing
    private int beamWindup = 0;                 // server: ticks left until the charged laser fires
    private boolean beamLeft;
    // held laser: two or more targets close together get swept with one long beam instead of single shots
    private static final int SWEEP_TICKS = 80;  // 4 s
    private static final double GROUP = 12;     // "in one area" = within 12 blocks of his target
    private static final float SWEEP_DAMAGE = 5f;
    private int sweepTicks, sweepIndex;
    private Vec3 sweepAim;
    private java.util.List<LivingEntity> sweepGroup = java.util.List.of();
    private DamageSource deathSource;           // loot is held back until the body shatters

    // ---- flight: take off -> circle above the target firing lasers -> dive-bomb slam ----
    private enum Flight { NONE, TAKEOFF, HOVER, DIVE }
    private Flight flight = Flight.NONE;
    private int flightTicks;
    private int strikeCooldown = 160;           // in the air: ticks until the next dive-bomb or teleport sword strike
    private int groundTicks;                    // on foot after a strike/dive before he may take off again
    private int groundCheck;
    private int breachWindup, breachCooldown;   // burning a shaft through the roof over a hiding target
    private static final int BREACH_DEPTH = 8;  // roofs up to 8 blocks thick get burned open; deeper = he teleports down
    private float orbit;                        // angle around the target (or his patrol point) while hovering
    private int footTicks;                      // how long he has been on foot
    private static final int MAX_FOOT = 120;    // 6 s at most chasing someone under cover, then back to the sky
    private int coverCooldown;                  // in the air: ticks before he may come down for a hiding target again
    private Vec3 roamTo, roamVel = Vec3.ZERO;   // where he is flying when he has nobody to fight
    private int roamTicks, unseenTicks;
    private Vec3 stuckPos;                      // where he was 2 s ago: hardly moved since = boxed in

    // ---- palace life: only Kings that generated in a Cobalt Palace have a home ----
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_NAPPING =
        net.minecraft.network.syncher.SynchedEntityData.defineId(CobaltKingEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private net.minecraft.world.phys.AABB palace, hall;  // the whole building / the throne hall, null = no home
    private net.minecraft.core.BlockPos throne;
    private float throneYaw;
    private int lonelyTicks;                    // awake at home with nobody to fight: back to the throne after 10 s
    private static final int PATROL_TICKS = 600; // lost someone outside: search around for 30 s, then fly home
    private int patrolTicks, homeTicks;
    private Vec3 lastSeen;                      // where he lost them
    private final java.util.Set<java.util.UUID> snuckIn = new java.util.HashSet<>(); // sneaked into the hall unnoticed
    public float nap, napO;                     // client: eases the sitting pose

    // client-only: tickCount when each animation started (far in the past = not playing)
    public int introStart = -10000, beamStart = -10000, teleportStart = -10000, slashStart = -10000;
    public boolean beamFromLeft;
    public float aggro, aggroO;                 // eases the battle stance in and out

    public CobaltKingEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 500;
        this.setGlowingTag(true);
        this.setPersistenceRequired();
    }

    /** His balance, in one place. (Warden: 500 health, no armor, 30 melee, 10 sonic boom.) The sword adds 9 to MELEE. */
    private static final double HEALTH = 600, MELEE = 13, ARMOR = 10, TOUGHNESS = 4;
    private static final float LASER_DAMAGE = 12f, SLAM_DAMAGE = 13f;
    private static final int AIR_LASER_COOLDOWN = 80; // 4 s between lasers while flying

    /** What he wears is only for show: ARMOR above is all the protection he gets. */
    private static ItemStack forShow(ItemStack s) {
        s.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
        return s;
    }

    /** Kings saved before the rebalance keep their old numbers in the save file: bring them up to date. */
    private void rebalanceOldSave() {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET})
            if (!this.getItemBySlot(slot).isEmpty()) forShow(this.getItemBySlot(slot));
        if (this.getAttributeBaseValue(Attributes.MAX_HEALTH) != 1000) return;
        float left = this.getHealth() / 1000f;
        this.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
        this.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(MELEE);
        this.getAttribute(Attributes.ARMOR).setBaseValue(ARMOR);
        this.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(TOUGHNESS);
        this.setHealth((float) HEALTH * left);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, HEALTH)
            .add(Attributes.MOVEMENT_SPEED, 0.42)
            .add(Attributes.ATTACK_DAMAGE, MELEE)
            .add(Attributes.ARMOR, ARMOR)
            .add(Attributes.ARMOR_TOUGHNESS, TOUGHNESS)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
            .add(Attributes.FOLLOW_RANGE, 64.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(0, new IntroGoal());
        this.goalSelector.addGoal(0, new HoldStillGoal(() -> flight != Flight.NONE || sweepTicks > 0 || isNapping())); // flight steers him itself
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.35, true));
        this.goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 1.0));
        this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 32.0f));
        // targets are picked in pickTarget()
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance diff, EntitySpawnReason reason, SpawnGroupData data) {
        SpawnGroupData result = super.finalizeSpawn(level, diff, reason, data);
        // he only ever holds his own sword
        this.setCanPickUpLoot(false);
        ItemStack crown = new ItemStack(CobaltItems.COBALT_HELMET);
        com.mrdomination80.cobaltified.power.CrownLook.makeCrown(crown); // the King always wears his crown
        this.setItemSlot(EquipmentSlot.HEAD, forShow(crown));
        this.setItemSlot(EquipmentSlot.CHEST, forShow(new ItemStack(CobaltItems.COBALT_CHESTPLATE)));
        this.setItemSlot(EquipmentSlot.LEGS, forShow(new ItemStack(CobaltItems.COBALT_LEGGINGS)));
        this.setItemSlot(EquipmentSlot.FEET, forShow(new ItemStack(CobaltItems.COBALT_BOOTS)));
        this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(CobaltItems.COBALT_SWORD));
        for (EquipmentSlot s : EquipmentSlot.values()) this.setDropChance(s, 0.0f);
        this.setPersistenceRequired();
        this.introAge = 0; // ritual, spawn egg and /summon all get the awakening
        return result;
    }

    /** Holds the King in place (no walking, looking around or attacking) while the awakening plays. */
    private class IntroGoal extends Goal {
        IntroGoal() { this.setFlags(java.util.EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP)); }
        @Override public boolean canUse() { return introAge >= 0; }
        @Override public void start() { getNavigation().stop(); }
    }

    private class HoldStillGoal extends Goal {
        private final java.util.function.BooleanSupplier when;
        HoldStillGoal(java.util.function.BooleanSupplier when) { this.when = when; this.setFlags(java.util.EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP)); }
        @Override public boolean canUse() { return when.getAsBoolean(); }
        @Override public void start() { getNavigation().stop(); }
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(DATA_FLYING, false);
        b.define(DATA_SWEEPING, false);
        b.define(DATA_NAPPING, false);
    }

    public boolean isSweeping() { return this.entityData.get(DATA_SWEEPING); }
    public boolean isKingFlying() { return this.entityData.get(DATA_FLYING); }

    private void setFlight(Flight f) {
        flight = f; flightTicks = 0; footTicks = 0;
        this.entityData.set(DATA_FLYING, f != Flight.NONE);
        this.setNoGravity(f != Flight.NONE);
        this.resetFallDistance();
    }

    @Override
    public boolean causeFallDamage(double distance, float mult, DamageSource src) { return false; } // he lands on purpose

    @Override
    public void handleEntityEvent(byte id) {
        switch (id) {
            case EVT_INTRO -> introStart = this.tickCount;
            case EVT_BEAM_LEFT, EVT_BEAM_RIGHT -> { beamStart = this.tickCount; beamFromLeft = id == EVT_BEAM_LEFT; }
            case EVT_TELEPORT -> teleportStart = this.tickCount;
            case EVT_SLASH -> slashStart = this.tickCount;
            default -> super.handleEntityEvent(id);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            aggroO = aggro;
            float want = this.isAggressive() && this.isAlive() ? 1f : 0f;
            aggro += (want - aggro) * 0.15f;
            napO = nap;
            nap = this.tickCount < 3 ? (this.isNapping() ? 1 : 0) : nap + ((this.isNapping() ? 1 : 0) - nap) * 0.2f;
            // keep the arm pointing for as long as he holds the laser
            if (this.isSweeping() && this.tickCount - beamStart > 22) beamStart = this.tickCount - 22;
        }
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        level.broadcastEntityEvent(this, EVT_SLASH); // heavy overhead sword chop
        return hit;
    }

    // A boss never despawns, never burns in daylight and never turns into a drowned
    @Override public boolean removeWhenFarAway(double distance) { return false; }

    // ---- his own voice: metal, not a zombie's moan ----
    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return this.isNapping() ? null : SoundEvents.BEACON_AMBIENT; }
    @Override public int getAmbientSoundInterval() { return 160; }
    @Override protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource src) { return SoundEvents.IRON_GOLEM_HURT; }
    @Override protected net.minecraft.sounds.SoundEvent getDeathSound() { return SoundEvents.IRON_GOLEM_DEATH; }
    @Override public float getVoicePitch() { return 0.6f + this.random.nextFloat() * 0.1f; }
    @Override protected float getSoundVolume() { return 2.0f; }
    @Override
    protected void playStepSound(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        this.playSound(SoundEvents.IRON_GOLEM_STEP, 0.8f, 0.7f); // heavy armoured footsteps
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(this.level() instanceof ServerLevel sl)) return;
        this.bossBar.setProgress(this.getHealth() / this.getMaxHealth());
        if (palace != null && this.tickCount % 5 == 0) updateBossBar(sl);
        if (this.isDeadOrDying()) { endSweep(); if (flight != Flight.NONE) setFlight(Flight.NONE); return; }
        if (this.isNoAi()) return; // a statue for builders and screenshots
        if (this.isNapping()) { tickNap(sl); return; }
        if (flight == Flight.NONE && this.isNoGravity()) this.setNoGravity(false); // never stuck floating after a reload
        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 1.2, this.getZ(), 3, 0.4, 0.7, 0.4, 0.02);
        if (introAge >= 0) { tickIntro(sl); return; }
        if (this.tickCount % 10 == 0) pickTarget(sl);
        LivingEntity target = this.getTarget();
        if (target != null && (!target.isAlive() || target.level() != sl)) target = null;
        if (palace != null) {
            if (target != null) { lonelyTicks = homeTicks = 0; patrolTicks = PATROL_TICKS; if (lastSeen == null || this.distanceTo(target) <= 72) lastSeen = target.position(); }
            else if (hall.contains(this.position()) || patrolTicks <= 0 && palace.contains(this.position())) { if (++lonelyTicks >= 200 && throneStands(sl)) { startNap(sl); return; } }
            else if (patrolTicks > 0) patrolTicks--;
        }
        if (flight != Flight.NONE) { tickFlight(sl, target); return; }

        // ---------------- on foot: only when flying makes no sense ----------------
        footTicks++;
        if (sweepTicks > 0) { this.getNavigation().stop(); tickSweep(sl); return; }
        if (groundTicks > 0) groundTicks--;
        boolean wet = this.isInLiquid(); // never wades or swims: straight back up
        if (++groundCheck >= (wet ? 2 : 10)) {
            groundCheck = 0;
            boolean covered = target != null && isUnderCover(sl, target);
            boolean hunting = inSideRoom(target) || covered && footTicks < MAX_FOOT; // in the palace rooms flying makes no sense at all
            if (wet || (groundTicks <= 0 && beamWindup == 0 && !hunting)) {
                if (covered) coverCooldown = 240; // stay up for 12 s before coming down for them again
                if (hasRoomToFly(sl)) { takeOff(sl); return; }
                if (escapeToSky(sl)) return; // boxed in (pit, cave, room): teleport out to open sky
            }
        }
        if (beamWindup > 0) { tickBeamWindup(sl, target); return; }
        // Teleport next to the target when it is far away or out of sight (5s cooldown)
        if (teleportCooldown > 0) teleportCooldown--;
        if (target != null && teleportCooldown <= 0
            && (this.distanceTo(target) > 16 || !this.hasLineOfSight(target)) && this.distanceTo(target) <= CobaltTeleport.MAX_RANGE) {
            Vec3 spot = drySpotNear(sl, target);
            if (spot != null) {
                CobaltTeleport.teleport(sl, this, spot, net.minecraft.sounds.SoundSource.HOSTILE);
                this.getLookControl().setLookAt(target, 180, 180);
                sl.broadcastEntityEvent(this, EVT_TELEPORT); // landing crouch
                teleportCooldown = 100;
            }
        }
        if (target != null && --laserCooldown <= 0 && this.hasLineOfSight(target)) {
            laserCooldown = 120; // 6 seconds
            startBeam(sl, target);
            this.getNavigation().stop();
        }
    }

    // ---------------------------------------------------------------- the throne
    /** Called by the palace when it generates: he lives here and starts out asleep on his throne. */
    public void setHome(net.minecraft.world.phys.AABB palace, net.minecraft.world.phys.AABB hall, net.minecraft.core.BlockPos throne, float yaw) {
        this.palace = palace; this.hall = hall; this.throne = throne; this.throneYaw = yaw;
        this.introAge = -1;
        nod();
    }

    public boolean isNapping() { return this.entityData.get(DATA_NAPPING); }
    public net.minecraft.world.phys.AABB getHall() { return hall; }

    /** Inside the palace but not in the throne hall. */
    private boolean inSideRoom(LivingEntity t) { return t != null && palace != null && palace.contains(t.position()) && !hall.contains(t.position()); }

    private Vec3 hallCentre(double up) { return new Vec3((hall.minX + hall.maxX) / 2, hall.minY + up, (hall.minZ + hall.maxZ) / 2); }

    private boolean throneStands(ServerLevel sl) {
        return throne != null && sl.isLoaded(throne) && sl.getBlockState(throne).is(com.mrdomination80.cobaltified.registry.CobaltBlocks.COBALT_THRONE);
    }

    private void nod() {
        this.entityData.set(DATA_NAPPING, true);
        this.setNoGravity(true);
        this.setGlowingTag(false); // no glowing outline through the walls while he sleeps
        this.setTarget(null);
        snuckIn.clear();
        sitStill();
    }

    private void sitStill() {
        this.setDeltaMovement(Vec3.ZERO);
        this.setPos(throne.getX() + 0.5, throne.getY(), throne.getZ() + 0.5);
        this.setYRot(throneYaw); this.setYBodyRot(throneYaw); this.setYHeadRot(throneYaw); this.setXRot(0);
    }

    private void startNap(ServerLevel sl) {
        if (flight != Flight.NONE) setFlight(Flight.NONE);
        beamWindup = breachWindup = lonelyTicks = patrolTicks = homeTicks = 0;
        lastSeen = null;
        CobaltTeleport.teleport(sl, this, Vec3.atBottomCenterOf(throne), net.minecraft.sounds.SoundSource.HOSTILE);
        nod();
    }

    /** Asleep. Walking into the hall wakes him; sneaking in doesn't, until he or a player in the hall gets hurt. */
    private void tickNap(ServerLevel sl) {
        sitStill();
        if (this.tickCount % 10 == 0 && sl.isLoaded(throne) && !throneStands(sl)) { wake(null); return; } // someone took his throne!
        if (this.tickCount % 70 == 0) this.playSound(SoundEvents.FOX_SLEEP, 0.8f, 0.4f); // snoring
        for (ServerPlayer p : sl.players()) {
            if (!hall.contains(p.position())) { snuckIn.remove(p.getUUID()); continue; }
            if (snuckIn.contains(p.getUUID()) || !validPrey(sl, p)) continue;
            if (p.isShiftKeyDown() || p.isCrouching()) snuckIn.add(p.getUUID());
            else { wake(p); return; }
        }
    }

    public void wake(LivingEntity who) {
        if (!this.isNapping()) return;
        this.entityData.set(DATA_NAPPING, false);
        this.setNoGravity(false);
        this.setGlowingTag(true);
        snuckIn.clear();
        lonelyTicks = 0;
        Vec3 fwd = Vec3.directionFromRotation(0, throneYaw);
        this.teleportTo(throne.getX() + 0.5 + fwd.x * 2, throne.getY(), throne.getZ() + 0.5 + fwd.z * 2);
        this.introAge = 0; // stands up with the full awakening: flex, roar, slam
        if (who != null && this.level() instanceof ServerLevel sl && validPrey(sl, who)) this.setTarget(who);
    }

    @Override
    public boolean hurtServer(ServerLevel sl, DamageSource src, float amount) {
        boolean hurt = super.hurtServer(sl, src, amount);
        if (hurt && this.isNapping() && this.isAlive()) wake(src.getEntity() instanceof LivingEntity l ? l : null);
        return hurt;
    }

    /** Palace Kings keep their boss bar secret until you are inside, or they are coming for you. */
    private void updateBossBar(ServerLevel sl) {
        for (ServerPlayer p : java.util.List.copyOf(this.bossBar.getPlayers())) if (!showsBar(sl, p)) this.bossBar.removePlayer(p);
        for (ServerPlayer p : sl.players()) if (showsBar(sl, p)) this.bossBar.addPlayer(p);
    }
    private boolean showsBar(ServerLevel sl, ServerPlayer p) {
        return !p.isRemoved() && p.level() == sl && (palace.inflate(0.5).contains(p.position()) || (!this.isNapping() && this.getTarget() == p));
    }

    private static int[] ints(net.minecraft.world.phys.AABB b) { return new int[]{(int) b.minX, (int) b.minY, (int) b.minZ, (int) b.maxX, (int) b.maxY, (int) b.maxZ}; }
    private static net.minecraft.world.phys.AABB box(int[] i) { return new net.minecraft.world.phys.AABB(i[0], i[1], i[2], i[3], i[4], i[5]); }

    @Override
    protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput out) {
        super.addAdditionalSaveData(out);
        if (palace == null) return;
        out.putIntArray("CobaltPalace", ints(palace));
        out.putIntArray("CobaltHall", ints(hall));
        out.putIntArray("CobaltThrone", new int[]{throne.getX(), throne.getY(), throne.getZ()});
        out.putFloat("CobaltThroneYaw", throneYaw);
        out.putBoolean("CobaltNapping", this.isNapping());
    }

    @Override
    protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput in) {
        super.readAdditionalSaveData(in);
        rebalanceOldSave();
        int[] a = in.getIntArray("CobaltPalace").orElse(null), b = in.getIntArray("CobaltHall").orElse(null), c = in.getIntArray("CobaltThrone").orElse(null);
        if (a == null || b == null || c == null || a.length != 6 || b.length != 6 || c.length != 3) return;
        palace = box(a); hall = box(b); throne = new net.minecraft.core.BlockPos(c[0], c[1], c[2]);
        throneYaw = in.getFloatOr("CobaltThroneYaw", 0);
        if (in.getBooleanOr("CobaltNapping", false)) nod();
    }

    /** Rogue: players within 64 blocks first, then whoever hit him, then the nearest living thing he can see. */
    private void pickTarget(ServerLevel sl) {
        LivingEntity cur = this.getTarget();
        if (cur != null && (!validPrey(sl, cur) || this.distanceTo(cur) > 96)) cur = null;
        if (cur instanceof Player && palace != null && !palace.contains(cur.position())) { // chased outside: they can shake him off
            unseenTicks = this.hasLineOfSight(cur) ? 0 : unseenTicks + 10;
            if (unseenTicks >= 300 || this.distanceTo(cur) > 72) cur = null;
        }
        if (cur != null && !(cur instanceof Player)) { // a mob he can't get a look at for 10 s isn't worth it
            unseenTicks = this.hasLineOfSight(cur) ? 0 : unseenTicks + 10;
            if (unseenTicks >= 200) cur = null;
        }
        if (!(cur instanceof Player)) {
            LivingEntity best = null;
            for (ServerPlayer p : sl.players())
                if (validPrey(sl, p) && notices(p) && (best == null || this.distanceTo(p) < this.distanceTo(best))) best = p;
            LivingEntity by = this.getLastHurtByMob();
            if (best == null && by != null && this.tickCount - this.getLastHurtByMobTimestamp() < 100 && validPrey(sl, by)) best = by;
            if (best == null && cur == null) {
                java.util.List<LivingEntity> prey = sl.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(64), e -> !(e instanceof Player) && validPrey(sl, e) && (palace == null || palace.contains(e.position())));
                // land animals and monsters before fish and squid
                prey.sort(java.util.Comparator.comparingDouble(e -> this.distanceTo(e) + (e.isInWater() ? 48 : 0)));
                for (int i = 0; i < Math.min(prey.size(), 24) && best == null; i++)
                    if (this.hasLineOfSight(prey.get(i))) best = prey.get(i);
            }
            if (best != null) cur = best;
        }
        if (cur != this.getTarget()) { unseenTicks = 0; this.setTarget(cur); }
    }

    /** A palace King knows about everyone in his palace, but outside he has to actually spot you. */
    private boolean notices(ServerPlayer p) {
        if (palace == null) return this.distanceTo(p) <= 64;
        return palace.contains(p.position()) && palace.inflate(8).contains(this.position()) || this.distanceTo(p) <= 48 && this.hasLineOfSight(p);
    }

    private boolean validPrey(ServerLevel sl, LivingEntity e) {
        return e != this && e.isAlive() && e.level() == sl && !e.isSpectator() && this.canAttack(e)
            && !(e instanceof CobaltKingEntity) && !(e instanceof CobaltGuardEntity) && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand);
    }

    /** Wind up the arm closer to the target; the laser fires BEAM_WINDUP ticks later. */
    private void startBeam(ServerLevel sl, LivingEntity target) {
        Vec3 aim = target.getEyePosition();
        beamLeft = CobaltBeam.hand(this, true).distanceToSqr(aim) <= CobaltBeam.hand(this, false).distanceToSqr(aim);
        beamWindup = BEAM_WINDUP;
        this.playSound(SoundEvents.BEACON_POWER_SELECT, 2.0f, 1.8f);
        sl.broadcastEntityEvent(this, beamLeft ? EVT_BEAM_LEFT : EVT_BEAM_RIGHT);
    }

    private void tickBeamWindup(ServerLevel sl, LivingEntity target) {
        if (target == null) { beamWindup = 0; return; }
        this.getNavigation().stop();
        if (flight == Flight.NONE) this.getLookControl().setLookAt(target, 60, 60);
        Vec3 hand = CobaltBeam.hand(this, beamLeft);
        sl.sendParticles(CobaltBeam.CORE, hand.x, hand.y, hand.z, 4, 0.08, 0.08, 0.08, 0.0); // charging glow
        if (--beamWindup > 0) return;
        java.util.List<LivingEntity> group = groupAround(sl, target);
        if (group.size() >= 2) { startSweep(sl, target, group); return; }
        Vec3 start = CobaltBeam.hand(this, beamLeft);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 2.0f, 1.6f);
        CobaltBeam.fire(sl, this, start, target.getEyePosition().subtract(start), 32, LASER_DAMAGE, this.damageSources().indirectMagic(this, this));
    }

    // ---------------------------------------------------------------- held laser
    /** His target plus everything else he can see and hit right around it, nearest to the target first. */
    private java.util.List<LivingEntity> groupAround(ServerLevel sl, LivingEntity target) {
        java.util.List<LivingEntity> l = sl.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(GROUP),
            e -> validPrey(sl, e) && e.distanceTo(target) <= GROUP && this.distanceTo(e) <= 32 && this.hasLineOfSight(e));
        l.sort(java.util.Comparator.comparingDouble(target::distanceTo));
        return l;
    }

    private void startSweep(ServerLevel sl, LivingEntity target, java.util.List<LivingEntity> group) {
        sweepGroup = group;
        sweepIndex = 0;
        sweepAim = target.getBoundingBox().getCenter();
        sweepTicks = SWEEP_TICKS;
        this.entityData.set(DATA_SWEEPING, true);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 2.5f, 1.3f);
    }

    /** One tick of the held laser: drag it from one target to the next, over and over. */
    private void tickSweep(ServerLevel sl) {
        sweepTicks--;
        if (sweepTicks % 10 == 0) { // newcomers join, the dead and hidden drop out
            LivingEntity centre = this.getTarget();
            if (centre == null || !validPrey(sl, centre)) centre = sweepGroup.stream().filter(e -> validPrey(sl, e)).findFirst().orElse(null);
            sweepGroup = centre == null ? java.util.List.of() : groupAround(sl, centre);
        }
        if (sweepTicks % 12 == 0) sweepIndex++;
        LivingEntity at = null;
        for (int i = 0; i < sweepGroup.size() && at == null; i++) {
            LivingEntity e = sweepGroup.get((sweepIndex + i) % sweepGroup.size());
            if (validPrey(sl, e)) at = e;
        }
        if (at == null || sweepTicks <= 0) { endSweep(); return; }
        sweepAim = sweepAim.lerp(at.getBoundingBox().getCenter(), 0.35);
        face(sweepAim);
        Vec3 start = CobaltBeam.hand(this, beamLeft);
        // fired every tick; the normal half-second hurt cooldown makes that one hit per target per half second
        CobaltBeam.fire(sl, this, start, sweepAim.subtract(start), 36, SWEEP_DAMAGE, this.damageSources().indirectMagic(this, this), 1);
        if (sweepTicks % 20 == 0) this.playSound(SoundEvents.BEACON_AMBIENT, 2.0f, 1.6f);
    }

    private void endSweep() {
        if (sweepTicks <= 0 && !this.isSweeping()) return;
        sweepTicks = 0;
        sweepGroup = java.util.List.of();
        this.entityData.set(DATA_SWEEPING, false);
        laserCooldown = 100;
        this.playSound(SoundEvents.BEACON_DEACTIVATE, 2.0f, 1.6f);
    }

    // ---------------------------------------------------------------- when to fly
    /** A few blocks of open air straight above him (a cave, tunnel or low room is no place to fly). */
    private boolean hasRoomToFly(ServerLevel sl) {
        return sl.noCollision(this, this.getBoundingBox().move(0, 2.5, 0))
            && sl.noCollision(this, this.getBoundingBox().move(0, 5, 0));
    }

    /** Stuck somewhere he can't take off from: find open ground under the sky within 24 blocks, teleport, lift off. */
    private boolean escapeToSky(ServerLevel sl) {
        if (sl.dimensionType().hasCeiling()) { groundCheck = -30; return false; } // no sky down there
        if (palace != null && palace.contains(this.position()) && (this.getTarget() == null || palace.contains(this.getTarget().position()))) {
            // at home the throne hall is his sky: tall enough to fly in
            CobaltTeleport.teleport(sl, this, hallCentre(1), net.minecraft.sounds.SoundSource.HOSTILE);
            takeOff(sl);
            return true;
        }
        for (int i = 0; i < 24; i++) {
            double x = Math.floor(this.getX() + this.random.nextInt(49) - 24) + 0.5;
            double z = Math.floor(this.getZ() + this.random.nextInt(49) - 24) + 0.5;
            int y = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
            if (y <= sl.getMinY() + 1) continue;
            net.minecraft.core.BlockPos below = net.minecraft.core.BlockPos.containing(x, y - 1, z);
            if (sl.getFluidState(below).is(net.minecraft.tags.FluidTags.LAVA)) continue;
            net.minecraft.world.phys.AABB box = this.getBoundingBox().move(x - this.getX(), y - this.getY(), z - this.getZ());
            if (!sl.noCollision(this, box) || !sl.noCollision(this, box.move(0, 5, 0))) continue;
            CobaltTeleport.teleport(sl, this, new Vec3(x, y, z), net.minecraft.sounds.SoundSource.HOSTILE);
            takeOff(sl);
            return true;
        }
        groundCheck = -30; // nowhere found: walk a bit and look again in 2 seconds
        return false;
    }

    /** Something solid between the target and the sky (underground, indoors). Water and leaves don't count. */
    private boolean isUnderCover(ServerLevel sl, LivingEntity t) {
        if (hall != null && hall.contains(t.position()) && hall.contains(this.position())) return false; // both in the throne hall: that's his arena
        return !t.isInWater() && coverDepth(sl, t) > 0;
    }

    /** How far above the target's head the roof reaches (its highest solid block), 0 = open sky. */
    private static int coverDepth(ServerLevel sl, LivingEntity t) {
        int eye = (int) Math.floor(t.getEyeY()), x = t.getBlockX(), z = t.getBlockZ();
        int top = sl.dimensionType().hasCeiling() ? eye + 8 // the Nether always has a roof: only a low one counts
            : sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        for (int y = top; y > eye; y--) {
            net.minecraft.core.BlockPos p = new net.minecraft.core.BlockPos(x, y, z);
            net.minecraft.world.level.block.state.BlockState st = sl.getBlockState(p);
            if (!st.is(net.minecraft.tags.BlockTags.LEAVES) && !st.getCollisionShape(sl, p).isEmpty()) return y - eye;
        }
        return 0;
    }

    // ---------------------------------------------------------------- flight
    private void takeOff(ServerLevel sl) {
        setFlight(Flight.TAKEOFF);
        this.getNavigation().stop();
        orbit = (float) Math.toRadians(this.getYRot() + 90);
        roamTo = null;
        stuckPos = null;
        roamVel = Vec3.ZERO;
        this.playSound(SoundEvents.ENDER_DRAGON_FLAP, 3.0f, 0.6f);
        this.playSound(SoundEvents.BEACON_POWER_SELECT, 2.0f, 0.7f);
        sl.sendParticles(CobaltBeam.OUTER, this.getX(), this.getY() + 0.1, this.getZ(), 70, 1.0, 0.1, 1.0, 0.0);
        sl.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.1, this.getZ(), 20, 0.8, 0.05, 0.8, 0.05);
    }

    private void tickFlight(ServerLevel sl, LivingEntity target) {
        flightTicks++;
        this.resetFallDistance();
        sl.sendParticles(CobaltBeam.OUTER, this.getX(), this.getY() - 0.1, this.getZ(), 3, 0.15, 0.05, 0.15, 0.0); // thruster trail
        if (flightTicks % 20 == 0 && flight != Flight.DIVE) this.playSound(SoundEvents.ELYTRA_FLYING, 0.6f, 0.6f);
        switch (flight) {
            case TAKEOFF -> {
                this.setDeltaMovement(0, 0.5, 0);
                if (this.verticalCollision && flightTicks > 2) { setFlight(Flight.NONE); escapeToSky(sl); return; } // hit a ceiling
                if (flightTicks >= 12) setFlight(Flight.HOVER);
            }
            case HOVER -> {
                if (breachCooldown > 0) breachCooldown--;
                if (coverCooldown > 0) coverCooldown--;
                // airborne but going nowhere (walled in, under an overhang): teleport out to open sky
                if (flightTicks % 40 == 0) {
                    boolean stuck = stuckPos != null && stuckPos.distanceTo(this.position()) < 1.5;
                    stuckPos = this.position();
                    if (stuck && beamWindup == 0 && breachWindup == 0 && sweepTicks == 0) {
                        stuckPos = null;
                        if (!escapeToSky(sl)) { setFlight(Flight.NONE); groundTicks = 40; }
                        return;
                    }
                }
                if (sweepTicks > 0) { // keep drifting around the group while the beam is on
                    LivingEntity c = target != null ? target : sweepGroup.stream().filter(e -> validPrey(sl, e)).findFirst().orElse(null);
                    if (c != null) circle(sl, c);
                    tickSweep(sl);
                    return;
                }
                if (target != null && hall != null && hall.contains(this.position()) && !palace.contains(target.position())) { // they ran: out of the palace and after them
                    if (escapeToSky(sl)) return;
                }
                if (target == null && hall != null && hall.contains(this.position())) { // home alone: drift to the middle of the hall until he gets bored
                    beamWindup = breachWindup = 0;
                    stuckPos = null;
                    faceMotion(steer(hallCentre(6)));
                    return;
                }
                if (target == null) { roam(sl); return; }
                if (inSideRoom(target) && palace.contains(this.position())) { // hiding in a room of his own palace: go in after them, sword first
                    circle(sl, target);
                    face(target);
                    if (flightTicks % 20 == 0) strike(sl, target, 40);
                    return;
                }
                if (coverCooldown <= 0 && isUnderCover(sl, target)) {
                    // shallow cover: hover over the roof and burn a shaft down to them (needs mob griefing)
                    if (breachWindup > 0 || (BeamEffects.griefing(sl) && (palace == null || !palace.contains(target.position())) && coverDepth(sl, target) <= BREACH_DEPTH && breachCooldown <= 0)) {
                        steer(new Vec3(target.getX(), groundY(sl, target.getX(), target.getZ()) + 5, target.getZ()));
                        face(target);
                        if (breachWindup == 0) {
                            breachWindup = BEAM_WINDUP + 4;
                            beamWindup = 0;
                            beamLeft = this.random.nextBoolean();
                            this.playSound(SoundEvents.BEACON_POWER_SELECT, 2.5f, 0.9f);
                            sl.broadcastEntityEvent(this, beamLeft ? EVT_BEAM_LEFT : EVT_BEAM_RIGHT);
                        } else if (--breachWindup == 0) {
                            Vec3 hand = CobaltBeam.hand(this, beamLeft);
                            CobaltBeam.drawLine(sl, hand, new Vec3(target.getX(), target.getEyeY() + 1, target.getZ()), 8);
                            this.playSound(SoundEvents.BEACON_ACTIVATE, 2.5f, 1.2f);
                            int broken = BeamEffects.breach(sl, this, target, BREACH_DEPTH);
                            breachCooldown = broken > 0 ? 40 : 200; // nothing breakable (obsidian roof?): teleport down instead
                            laserCooldown = 12;                      // follow up with a real shot through the hole
                        } else {
                            Vec3 hand = CobaltBeam.hand(this, beamLeft);
                            sl.sendParticles(CobaltBeam.CORE, hand.x, hand.y, hand.z, 6, 0.1, 0.1, 0.1, 0.0);
                        }
                        return;
                    }
                    // deep underground (or griefing off): come down to them, sword first
                    if (strike(sl, target, 30)) return;
                    coverCooldown = 100; // nowhere dry to stand next to them: keep circling, try again later
                }
                circle(sl, target);
                face(target);
                // lasers from the sky, more often than on foot
                if (beamWindup > 0) tickBeamWindup(sl, target);
                else if (--laserCooldown <= 0 && this.hasLineOfSight(target)) { laserCooldown = AIR_LASER_COOLDOWN; startBeam(sl, target); }
                // every 12-20 seconds: mostly a dive-bomb, sometimes a teleport sword strike
                if (--strikeCooldown <= 0 && beamWindup == 0 && sweepTicks == 0) {
                    strikeCooldown = 240 + this.random.nextInt(160);
                    if (this.random.nextInt(4) != 0 || !strike(sl, target, 30)) {
                        setFlight(Flight.DIVE);
                        this.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 2.5f, 1.2f);
                        this.playSound(SoundEvents.ENDER_DRAGON_GROWL, 2.0f, 1.5f);
                    }
                }
            }
            case DIVE -> {
                if (target == null) { setFlight(Flight.HOVER); return; }
                if (flightTicks < 8) { this.setDeltaMovement(0, 0.15, 0); face(target); return; } // brief hang before the plunge
                Vec3 d = target.position().subtract(this.position());
                this.setDeltaMovement(d.normalize().scale(1.4));
                face(target);
                sl.sendParticles(CobaltBeam.CORE, this.getX(), this.getY() + 1.2, this.getZ(), 6, 0.3, 0.6, 0.3, 0.0);
                if (this.onGround() || this.horizontalCollision || this.verticalCollision || this.isInLiquid() || flightTicks > 60) land(sl, true);
            }
            default -> {}
        }
    }

    /** Teleport onto the ground right next to the target and swing; he fights on foot for `stay` ticks. */
    private boolean strike(ServerLevel sl, LivingEntity target, int stay) {
        Vec3 spot = drySpotNear(sl, target);
        if (spot == null) return false;
        setFlight(Flight.NONE);
        beamWindup = 0;
        CobaltTeleport.teleport(sl, this, spot, net.minecraft.sounds.SoundSource.HOSTILE);
        face(target);
        sl.broadcastEntityEvent(this, EVT_TELEPORT);
        groundTicks = stay;
        teleportCooldown = 60;
        this.setTarget(target);
        if (this.distanceTo(target) < 3.5) this.doHurtTarget(sl, target); // the blade arrives with him
        return true;
    }

    /** Fly toward a point (eased, capped at 0.7 blocks/tick, climbing over anything he bumps into). */
    private Vec3 steer(Vec3 want) {
        Vec3 v = want.subtract(this.position()).scale(0.1);
        if (v.length() > 0.7) v = v.normalize().scale(0.7);
        if (this.horizontalCollision) v = v.add(0, 0.3, 0);
        this.setDeltaMovement(v);
        return v;
    }

    /** Ground (or water surface) height below a point. */
    private double groundY(ServerLevel sl, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!sl.dimensionType().hasCeiling() && (hall == null || !hall.contains(this.position())))
            return sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz);
        for (int y = this.getBlockY(); y > sl.getMinY(); y--) { // under a ceiling: first floor below him
            net.minecraft.core.BlockPos p = new net.minecraft.core.BlockPos(bx, y, bz);
            if (!sl.getFluidState(p).isEmpty() || !sl.getBlockState(p).getCollisionShape(sl, p).isEmpty()) return y + 1;
        }
        return sl.getMinY();
    }

    /** Circle above the target, 6 blocks up and 7 out, never skimming the terrain. */
    private void circle(ServerLevel sl, LivingEntity target) {
        orbit += 0.025f;
        double gx = target.getX() + Math.cos(orbit) * 7, gz = target.getZ() + Math.sin(orbit) * 7;
        double y = Math.max(target.getY() + 6, groundY(sl, gx, gz) + 3);
        if (hall != null && hall.contains(this.position()) && hall.contains(target.position())) { // stay off the walls and the ceiling
            gx = net.minecraft.util.Mth.clamp(gx, hall.minX + 2.5, hall.maxX - 2.5);
            gz = net.minecraft.util.Mth.clamp(gz, hall.minZ + 2.5, hall.maxZ - 2.5);
            y = Math.min(y, hall.maxY - 4);
        }
        roamVel = steer(new Vec3(gx, y + Math.sin(flightTicks * 0.08) * 0.6, gz)).multiply(1, 0, 1);
        roamTo = null;
    }

    /** Nobody to fight: cruise over the land from one far-off point to the next, looking for prey. */
    private void roam(ServerLevel sl) {
        beamWindup = 0;
        breachWindup = 0;
        if (palace != null && patrolTicks <= 0) { // gave up the search: fly back to the castle
            Vec3 castle = palace.getCenter(), way = castle.subtract(this.position()).multiply(1, 0, 1);
            boolean frozenAhead = !sl.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(this.position().add(way.normalize().scale(20))));
            if (way.length() < 14 || ++homeTicks > 900 || frozenAhead) { returnHome(sl); return; }
            roamTo = castle;
        } else if (roamTo == null || --roamTicks <= 0 || roamTo.subtract(this.position()).horizontalDistance() < 6) pickRoamPoint(sl);
        Vec3 dir = roamTo.subtract(this.position()).multiply(1, 0, 1).normalize();
        Vec3 ahead = this.position().add(dir.scale(10));
        // 12 blocks over the highest ground here or just ahead, so hills are climbed before he reaches them
        double floor = Math.max(groundY(sl, this.getX(), this.getZ()), groundY(sl, ahead.x, ahead.z));
        double vy = net.minecraft.util.Mth.clamp((floor + 12 + Math.sin(flightTicks * 0.05) - this.getY()) * 0.08, -0.3, 0.4);
        if (this.horizontalCollision) vy = 0.4;
        roamVel = roamVel.add(dir.scale(0.5).subtract(roamVel).scale(0.08)); // wide, smooth turns
        this.setDeltaMovement(roamVel.x, vy, roamVel.z);
        faceMotion(roamVel);
    }

    /** Home again: back onto the throne. If the land in between is too far from any player to be running, he teleports the rest. */
    private void returnHome(ServerLevel sl) {
        homeTicks = 0;
        sl.getChunk(throne); // make sure the throne room is there to come back to
        if (throneStands(sl)) { startNap(sl); return; }
        patrolTicks = PATROL_TICKS; // someone took his throne: he keeps circling the castle instead
        lastSeen = palace.getCenter();
        roamTo = null;
    }

    private void pickRoamPoint(ServerLevel sl) {
        roamTicks = 400;
        if (palace != null) { // patrol: search around the place where he lost them
            Vec3 c = lastSeen != null ? lastSeen : this.position();
            for (int i = 0; i < 16; i++) {
                double a = this.random.nextDouble() * Math.PI * 2, r = 10 + this.random.nextDouble() * 35;
                Vec3 to = c.add(Math.cos(a) * r, 0, Math.sin(a) * r);
                if (to.subtract(this.position()).horizontalDistance() < 20 || !sl.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(to))) continue;
                roamTo = to;
                return;
            }
            patrolTicks = 0; // nowhere left to search
            roamTo = palace.getCenter();
            return;
        }
        // stay around the nearest player: chunks far from everyone freeze, and he would hang there with them
        Vec3 home = this.position();
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : sl.players()) {
            double d = this.distanceToSqr(p);
            if (d < best) { best = d; home = p.position(); }
        }
        for (int i = 0; i < 16; i++) {
            double a = this.random.nextDouble() * Math.PI * 2, r = 20 + this.random.nextDouble() * 45;
            Vec3 to = home.add(Math.cos(a) * r, 0, Math.sin(a) * r);
            if (to.subtract(this.position()).horizontalDistance() < 30) continue; // a real journey, not a wobble
            if (!sl.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(to))) continue;
            roamTo = to;
            return;
        }
        double a = this.random.nextDouble() * Math.PI * 2;
        roamTo = home.add(Math.cos(a) * 12, 0, Math.sin(a) * 12);
    }

    /** A dry place to stand next to the target, or null. */
    private Vec3 drySpotNear(ServerLevel sl, LivingEntity target) {
        Vec3 spot = CobaltTeleport.spotNear(sl, this, target, this.random);
        return spot != null && sl.getFluidState(net.minecraft.core.BlockPos.containing(spot)).isEmpty() ? spot : null;
    }

    private void faceMotion(Vec3 v) {
        if (v.horizontalDistanceSqr() < 0.0004) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
        this.setYRot(yaw); this.setYBodyRot(yaw); this.setYHeadRot(yaw);
        this.setXRot(0);
    }

    private void face(LivingEntity target) { face(target.getEyePosition()); }

    private void face(Vec3 at) {
        double dx = at.x - this.getX(), dz = at.z - this.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        this.setYRot(yaw); this.setYBodyRot(yaw); this.setYHeadRot(yaw);
        double dy = at.y - this.getEyeY();
        this.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    /** Back on the ground. A dive ends in a slam that hurts and throws everything nearby. */
    private void land(ServerLevel sl, boolean slam) {
        setFlight(Flight.NONE);
        groundTicks = slam ? 30 : 10; // a few swings on foot, then back up
        laserCooldown = Math.max(laserCooldown, 40);
        sl.broadcastEntityEvent(this, EVT_TELEPORT); // landing crouch
        if (!slam) return;
        this.setDeltaMovement(Vec3.ZERO);
        double x = this.getX(), y = this.getY(), z = this.getZ();
        this.playSound(SoundEvents.MACE_SMASH_GROUND_HEAVY, 3.0f, 0.6f);
        this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.9f);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y + 0.2, z, 1, 0, 0, 0, 0);
        for (int ring = 1; ring <= 3; ring++)
            for (int i = 0; i < 40; i++) {
                double a = i * Math.PI * 2 / 40, r = ring * 1.3;
                sl.sendParticles(CobaltBeam.OUTER, x + Math.cos(a) * r, y + 0.15, z + Math.sin(a) * r, 1, 0.05, 0.05, 0.05, 0.0);
            }
        sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, this.getBlockStateOn()), x, y + 0.1, z, 80, 1.5, 0.1, 1.5, 0.3);
        DamageSource dmg = this.damageSources().mobAttack(this);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(4.5, 2, 4.5), e -> e != this && e.isAlive())) {
            double dist = e.distanceTo(this);
            if (dist > 4.5) continue;
            e.hurtServer(sl, dmg, (float) (SLAM_DAMAGE * (1 - dist / 6)));
            Vec3 push = e.position().subtract(this.position()).multiply(1, 0, 1).normalize().scale(1.4);
            if (e instanceof CobaltGuardEntity) continue;
            e.push(push.x, 0.7, push.z);
            e.needsSync = true; // send the knockback to players right away
        }
    }

    /** Awakening, timed to the client animation: limp -> flex -> ROAR -> slam into his battle stance. */
    private void tickIntro(ServerLevel sl) {
        this.getNavigation().stop();
        if (introAge == 1) sl.broadcastEntityEvent(this, EVT_INTRO); // a tick late so every watching client already has him
        int t = introAge - 1; // animation time
        if (t == 12) this.playSound(SoundEvents.IRON_GOLEM_REPAIR, 2.0f, 0.5f);
        if (t == 24) {
            this.playSound(SoundEvents.RAVAGER_ROAR, 3.0f, 0.6f);
            this.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 2.0f, 1.4f);
            sl.sendParticles(CobaltBeam.OUTER, this.getX(), this.getY() + 2.1, this.getZ(), 80, 0.9, 0.5, 0.9, 0.0);
        }
        if (t == 44) { // fists come down: ground slam
            this.playSound(SoundEvents.MACE_SMASH_GROUND_HEAVY, 3.0f, 0.7f);
            for (int i = 0; i < 48; i++) {
                double a = i * Math.PI * 2 / 48;
                sl.sendParticles(CobaltBeam.OUTER, this.getX() + Math.cos(a) * 1.6, this.getY() + 0.1, this.getZ() + Math.sin(a) * 1.6, 2, 0.1, 0.05, 0.1, 0.0);
            }
            sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, this.getBlockStateOn()), this.getX(), this.getY() + 0.1, this.getZ(), 60, 1.0, 0.1, 1.0, 0.2);
        }
        if (++introAge > INTRO_TICKS + 1) introAge = -1;
    }

    // ---- death: a 3.5 second fall instead of the vanilla 1 second topple ----
    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        this.deathSource = source; // dropped when the body shatters
    }

    @Override
    protected void tickDeath() {
        this.deathTime++;
        if (this.isNoGravity()) { this.setNoGravity(false); this.entityData.set(DATA_FLYING, false); }
        if (!(this.level() instanceof ServerLevel sl) || this.isRemoved()) return;
        int t = this.deathTime;
        double x = this.getX(), y = this.getY(), z = this.getZ();
        if (t % 3 == 0) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 1.2, z, 6, 0.4, 0.6, 0.4, 0.15);
        if (t == 1) this.playSound(SoundEvents.WITHER_HURT, 3.0f, 0.5f);
        if (t == 14) this.playSound(SoundEvents.ANVIL_LAND, 2.0f, 0.5f);           // knees hit the ground
        if (t == 30) this.playSound(SoundEvents.BEACON_DEACTIVATE, 3.0f, 0.7f);    // the light goes out of him
        if (t == 60) this.playSound(SoundEvents.ANVIL_LAND, 2.0f, 0.4f);           // face first into the ground
        if (t >= DEATH_TICKS) {
            // shatter: the King breaks back into the cobalt he was built from
            sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, com.mrdomination80.cobaltified.registry.CobaltBlocks.COBALT_BLOCK.defaultBlockState()), x, y + 0.5, z, 200, 0.8, 0.4, 0.8, 0.3);
            sl.sendParticles(CobaltBeam.OUTER, x, y + 0.5, z, 120, 1.0, 0.5, 1.0, 0.0);
            sl.sendParticles(CobaltBeam.CORE, x, y + 0.5, z, 60, 0.8, 0.4, 0.8, 0.0);
            sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y + 0.5, z, 1, 0, 0, 0, 0);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 3.0f, 0.8f);
            this.playSound(SoundEvents.TOTEM_USE, 2.0f, 0.5f);
            if (deathSource != null) super.dropAllDeathLoot(sl, deathSource);
            sl.broadcastEntityEvent(this, (byte) 60);
            this.remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, source, recentlyHit);
        // 25% a random cobalt tool, 25% boots, 25% helmet, 15% leggings, 10% chestplate
        float roll = this.random.nextFloat();
        ItemStack drop;
        if (roll < 0.25f) {
            net.minecraft.world.item.Item[] tools = { CobaltItems.COBALT_SWORD, CobaltItems.COBALT_PICKAXE, CobaltItems.COBALT_AXE, CobaltItems.COBALT_SHOVEL, CobaltItems.COBALT_HOE, CobaltItems.COBALT_SPEAR, CobaltItems.COBALT_BOW };
            drop = new ItemStack(tools[this.random.nextInt(tools.length)]);
        }
        else if (roll < 0.50f) drop = new ItemStack(CobaltItems.COBALT_BOOTS);
        else if (roll < 0.75f) drop = new ItemStack(CobaltItems.COBALT_HELMET);
        else if (roll < 0.90f) drop = new ItemStack(CobaltItems.COBALT_LEGGINGS);
        else drop = new ItemStack(CobaltItems.COBALT_CHESTPLATE);
        this.spawnAtLocation(level, drop);
        // and on top of that, rarely, a whole Block of Cobalt
        if (this.random.nextFloat() < 0.05f) this.spawnAtLocation(level, new ItemStack(com.mrdomination80.cobaltified.registry.CobaltBlocks.COBALT_BLOCK));
    }

    @Override public void startSeenByPlayer(ServerPlayer p) { super.startSeenByPlayer(p); if (palace == null) this.bossBar.addPlayer(p); }
    @Override public void stopSeenByPlayer(ServerPlayer p) { super.stopSeenByPlayer(p); this.bossBar.removePlayer(p); }
    public static void init() {
        FabricDefaultAttributeRegistry.register(TYPE, createAttributes());
        // a player getting hurt anywhere in the throne hall wakes the sleeping King, however quietly they came in
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((e, src, base, taken, blocked) -> {
            if (!(e instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel sl)) return;
            for (CobaltKingEntity k : sl.getEntitiesOfClass(CobaltKingEntity.class, p.getBoundingBox().inflate(64), CobaltKingEntity::isNapping))
                if (k.hall.contains(p.position())) k.wake(p);
        });
    }
}
