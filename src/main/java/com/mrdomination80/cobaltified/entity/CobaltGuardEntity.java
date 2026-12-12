package com.mrdomination80.cobaltified.entity;

import com.mrdomination80.cobaltified.registry.CobaltItems;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Guards the Cobalt Palace with one random piece of cobalt armor nobody can see.
 * On duty he stands at his post (or walks his round), chases intruders only so far, then goes back.
 * Sword guards hold the floors; archers with a Cobalt Bow shoot from the roofs and never leave their spot.
 */
public class CobaltGuardEntity extends Monster {
    private static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("cobaltified", "cobalt_guard"));
    public static final EntityType<CobaltGuardEntity> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
        EntityType.Builder.of(CobaltGuardEntity::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.7f).clientTrackingRange(8).build(KEY));

    public CobaltGuardEntity(EntityType<? extends Monster> t, Level l) { super(t, l); this.xpReward = 10; this.setPersistenceRequired(); }

    public static void init() { FabricDefaultAttributeRegistry.register(TYPE, createAttributes()); }
    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 40.0)
            .add(Attributes.MOVEMENT_SPEED, 0.29)
            .add(Attributes.ATTACK_DAMAGE, 0.0)        // the cobalt sword does the damage
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.4)
            .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    @Override protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new SniperGoal());
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.15, false) {
            @Override public boolean canUse() { return !isArcher() && super.canUse(); }
            @Override public boolean canContinueToUse() { return !isArcher() && super.canContinueToUse(); }
        });
        this.goalSelector.addGoal(2, new DutyGoal());
        this.goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 0.7, 0.0f)); // only without a post (spawn egg)
        this.goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 10.0f));
        this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            // only the comrades close by come running, the rest hold their posts
            @Override protected void alertOther(Mob m, LivingEntity enemy) { if (m.distanceTo(CobaltGuardEntity.this) <= ALERT_RANGE) super.alertOther(m, enemy); }
        }.setAlertOthers());
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true, (e, l) -> isArcher() || route == null || fromPost(e) <= WATCH_RANGE));
    }

    // ------------------------------------------------------------------ on duty
    private static final double WATCH_RANGE = 14, CHASE_RANGE = 20, REVENGE_RANGE = 32, ALERT_RANGE = 10;
    private static final int PATROL_PAUSE = 60, LOST_TICKS = 300;
    private static final float ARROW_SPEED = 2.5f; // a good deal faster than a skeleton's 1.6
    private static final double ARROW_DAMAGE = 1.5; // times the speed, rounded up: 4, where a player with this bow does 15+
    private java.util.List<BlockPos> route; // one spot = a post, several = a round, walked back and forth
    private float postYaw;

    public boolean isArcher() { return this.getMainHandItem().is(CobaltItems.COBALT_BOW); }
    public java.util.List<BlockPos> getRoute() { return route; }

    public void setDuty(java.util.List<BlockPos> spots, float yaw) {
        this.route = java.util.List.copyOf(spots); this.postYaw = yaw;
        this.setHomeTo(spots.get(0), (int) CHASE_RANGE);
        this.snapTo(this.getX(), this.getY(), this.getZ(), yaw, 0); this.setYBodyRot(yaw); this.setYHeadRot(yaw);
    }

    public void makeArcher() {
        this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(CobaltItems.COBALT_BOW));
        this.setDropChance(EquipmentSlot.MAINHAND, 0.0f);
        this.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(48);
        this.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1); // not so easily knocked off a roof
    }

    private double fromPost(Entity e) {
        double best = 1e9;
        for (BlockPos p : route) best = Math.min(best, Math.sqrt(e.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(p))));
        return best;
    }

    @Override protected void customServerAiStep(ServerLevel sl) {
        super.customServerAiStep(sl);
        LivingEntity t = this.getTarget();
        if (t != null && route != null && !isArcher() && fromPost(t) > (t == this.getLastHurtByMob() ? REVENGE_RANGE : CHASE_RANGE)) this.setTarget(null);
    }

    @Override protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput out) {
        super.addAdditionalSaveData(out);
        if (route == null) return;
        out.putIntArray("CobaltRoute", route.stream().flatMapToInt(p -> java.util.stream.IntStream.of(p.getX(), p.getY(), p.getZ())).toArray());
        out.putFloat("CobaltPostYaw", postYaw);
    }

    @Override protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput in) {
        super.readAdditionalSaveData(in);
        int[] a = in.getIntArray("CobaltRoute").orElse(null);
        if (a != null && a.length >= 3) {
            java.util.List<BlockPos> l = new java.util.ArrayList<>();
            for (int i = 0; i + 2 < a.length; i += 3) l.add(new BlockPos(a[i], a[i + 1], a[i + 2]));
            route = java.util.List.copyOf(l);
            postYaw = in.getFloatOr("CobaltPostYaw", 0);
        } else if (this.hasHome()) { // palaces from before guards had posts: the spot he was placed on is his post
            route = java.util.List.of(this.getHomePosition());
            postYaw = this.getYRot();
        }
    }

    /** Nobody to fight: stand at the post facing the right way, or walk the round. */
    private class DutyGoal extends Goal {
        private int at, step = 1, pause, lost, repath;
        DutyGoal() { this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return route != null && getTarget() == null; }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { pause = lost = repath = 0; at = Math.min(at, route.size() - 1); }
        @Override public void stop() { getNavigation().stop(); }
        @Override public void tick() {
            net.minecraft.world.phys.Vec3 spot = net.minecraft.world.phys.Vec3.atBottomCenterOf(route.get(at));
            boolean there = position().subtract(spot).horizontalDistanceSqr() < (route.size() > 1 ? 1.0 : 0.09) && Math.abs(getY() - spot.y) < 1;
            if (!there) {
                pause = 0;
                if (--repath <= 0) {
                    repath = 20;
                    // the last step: walk straight onto the spot instead of stopping next to it
                    if (position().distanceToSqr(spot) < 2.5) { getNavigation().stop(); getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, 0.7); }
                    else getNavigation().moveTo(spot.x, spot.y, spot.z, 0, route.size() > 1 ? 0.7 : 0.9);
                }
                if (position().distanceToSqr(spot) < 2.5) getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, 0.7);
                if (++lost > LOST_TICKS) { // fell off the roof or got shut out: report back
                    lost = 0;
                    getNavigation().stop();
                    snapTo(spot.x, spot.y, spot.z, postYaw, 0);
                }
                return;
            }
            lost = 0; repath = 0;
            if (route.size() > 1) {
                if (++pause < PATROL_PAUSE && (at == 0 || at == route.size() - 1)) return;
                if (at + step < 0 || at + step >= route.size()) step = -step;
                at += step; pause = 0;
                return;
            }
            getNavigation().stop();
            setYRot(Mth.approachDegrees(getYRot(), postYaw, 10)); setYBodyRot(getYRot());
            double r = Math.toRadians(postYaw);
            getLookControl().setLookAt(getX() - Math.sin(r) * 8, getEyeY(), getZ() + Math.cos(r) * 8);
        }
    }

    /** Draw, hold, loose: slow, far and accurate, without ever moving. */
    private class SniperGoal extends Goal {
        private int cooldown = 20, unseen;
        SniperGoal() { this.setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return isArcher() && getTarget() != null && getTarget().isAlive(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { setAggressive(true); getNavigation().stop(); unseen = 0; cooldown = 10 + getRandom().nextInt(30); } // so they don't all fire at once
        @Override public void stop() { setAggressive(false); stopUsingItem(); }
        @Override public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            getLookControl().setLookAt(t, 30, 60);
            setYRot(getYHeadRot());
            boolean sees = getSensing().hasLineOfSight(t);
            unseen = sees ? 0 : unseen + 1;
            if (isUsingItem()) {
                if (unseen > 40) stopUsingItem();
                else if (sees && getTicksUsingItem() >= 25) { stopUsingItem(); loose(t); cooldown = 30 + getRandom().nextInt(20); }
            } else if (--cooldown <= 0 && sees) startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        }
    }

    private void loose(LivingEntity t) {
        if (!(this.level() instanceof ServerLevel sl)) return;
        ItemStack ammo = new ItemStack(net.minecraft.world.item.Items.ARROW);
        var arrow = net.minecraft.world.entity.projectile.ProjectileUtil.getMobArrow(this, ammo, 1.0f, this.getMainHandItem());
        arrow.setBaseDamage(ARROW_DAMAGE);
        arrow.igniteForTicks(100);
        double dx = t.getX() - this.getX(), dz = t.getZ() - this.getZ(), flat = Math.sqrt(dx * dx + dz * dz);
        double dy = t.getY(0.5) - arrow.getY() + flat * flat * 0.0042; // how far it drops on the way
        net.minecraft.world.entity.projectile.Projectile.spawnProjectileUsingShoot(arrow, sl, ammo, dx, dy, dz, ARROW_SPEED, 1.0f);
        this.playSound(SoundEvents.SKELETON_SHOOT, 1.2f, 0.7f);
    }

    @Override public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance diff, EntitySpawnReason reason, SpawnGroupData data) {
        SpawnGroupData r = super.finalizeSpawn(level, diff, reason, data);
        this.setLeftHanded(false);
        this.setCanPickUpLoot(false);
        this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(CobaltItems.COBALT_SWORD));
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        Item[] armor = {CobaltItems.COBALT_HELMET, CobaltItems.COBALT_CHESTPLATE, CobaltItems.COBALT_LEGGINGS, CobaltItems.COBALT_BOOTS};
        int i = this.random.nextInt(4);
        this.setItemSlot(slots[i], new ItemStack(armor[i])); // protects him, but his renderer never draws it
        for (EquipmentSlot s : EquipmentSlot.values()) this.setDropChance(s, 0.0f);
        this.setPersistenceRequired();
        return r;
    }

    // loyal to the King: neither side can hurt the other
    private static boolean palaceFolk(Entity e) { return e instanceof CobaltKingEntity || e instanceof CobaltGuardEntity; }
    @Override public boolean canAttack(LivingEntity e) { return !palaceFolk(e) && super.canAttack(e); }
    @Override public boolean hurtServer(ServerLevel l, DamageSource s, float a) { return !palaceFolk(s.getEntity()) && super.hurtServer(l, s, a); }
    @Override public boolean removeWhenFarAway(double d) { return false; }

    @Override protected SoundEvent getAmbientSound() { return null; }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.IRON_GOLEM_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.IRON_GOLEM_DEATH; }
    @Override public float getVoicePitch() { return 1.1f + this.random.nextFloat() * 0.2f; }
    @Override protected float getSoundVolume() { return 0.7f; }
    @Override protected void playStepSound(BlockPos p, BlockState s) { this.playSound(SoundEvents.IRON_GOLEM_STEP, 0.25f, 1.4f); }
}
