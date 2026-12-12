package com.mrdomination80.cobaltified.entity;

import com.mrdomination80.cobaltified.block.ThroneBlock;
import com.mrdomination80.cobaltified.network.CobaltKingPower;
import com.mrdomination80.cobaltified.power.CobaltBeam;
import com.mrdomination80.cobaltified.registry.CobaltBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** Invisible seat on a throne. On an unwaxed throne it crowns the sitter after a moment, then the throne shatters. */
public class SeatEntity extends Entity {
    private static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("cobaltified", "throne_seat"));
    public static final EntityType<SeatEntity> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
        EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC).sized(0.1f, 0.1f).passengerAttachments(0f).noSummon().clientTrackingRange(8).build(KEY));
    private static final int CROWNING_TICKS = 40;
    private int crowning = -1;
    private Direction facing = Direction.NORTH;

    public SeatEntity(EntityType<?> t, Level l) { super(t, l); this.noPhysics = true; this.setNoGravity(true); }
    public static void init() {}

    public static void sit(ServerLevel sl, BlockPos base, BlockState throne, ServerPlayer p) {
        SeatEntity seat = new SeatEntity(TYPE, sl);
        seat.facing = throne.getValue(ThroneBlock.FACING);
        float yaw = seat.facing.toYRot();
        seat.snapTo(base.getX() + 0.5, base.getY() + 0.765, base.getZ() + 0.5, yaw, 0);
        sl.addFreshEntity(seat);
        p.setYRot(yaw); p.setYHeadRot(yaw);
        p.startRiding(seat);
        if (!throne.getValue(ThroneBlock.WAXED) && !CobaltKingPower.isActive(p.getUUID())) {
            seat.crowning = 0;
            sl.playSound(null, base, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.5f, 0.6f);
        }
    }

    @Override public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel sl)) return;
        BlockPos base = this.blockPosition();
        if (!sl.getBlockState(base).is(CobaltBlocks.COBALT_THRONE) || this.getPassengers().isEmpty()) { this.discard(); return; }
        if (crowning < 0 || !(this.getFirstPassenger() instanceof ServerPlayer p)) return;
        crowning++;
        double a = crowning * 0.5, r = 1.3 * (1 - crowning / (double) CROWNING_TICKS) + 0.3;
        for (int i = 0; i < 3; i++) {
            double b = a + i * Math.PI * 2 / 3;
            sl.sendParticles(CobaltBeam.OUTER, getX() + Math.cos(b) * r, getY() + crowning * 0.045, getZ() + Math.sin(b) * r, 3, 0.04, 0.04, 0.04, 0);
        }
        if (crowning % 10 == 0) sl.playSound(null, base, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1.0f, 0.7f + crowning * 0.02f);
        if (crowning < CROWNING_TICKS) return;
        // the throne gives everything it has, once
        this.ejectPassengers();
        CobaltKingPower.transformFree(p);
        sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(), 3, 0.4, 0.5, 0.4, 0);
        sl.sendParticles(CobaltBeam.CORE, getX(), getY() + 0.6, getZ(), 60, 0.6, 0.9, 0.6, 0);
        sl.setBlock(base.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16); // no neighbour update: that would drop the lower half
        sl.destroyBlock(base, false);
        this.discard();
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity e) {
        BlockState s = this.level().getBlockState(this.blockPosition());
        if (s.is(CobaltBlocks.COBALT_THRONE)) facing = s.getValue(ThroneBlock.FACING);
        Vec3 front = Vec3.atBottomCenterOf(this.blockPosition().relative(facing));
        for (int dy = 1; dy >= -1; dy--) {
            Vec3 v = front.add(0, dy, 0);
            if (this.level().noCollision(e, e.getDimensions(Pose.STANDING).makeBoundingBox(v))
                && !this.level().noCollision(e, e.getDimensions(Pose.STANDING).makeBoundingBox(v.add(0, -0.6, 0)))) return v;
        }
        return super.getDismountLocationForPassenger(e);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override public boolean hurtServer(ServerLevel l, DamageSource s, float a) { return false; }
    @Override protected void readAdditionalSaveData(ValueInput in) {}
    @Override protected void addAdditionalSaveData(ValueOutput out) {}
}
