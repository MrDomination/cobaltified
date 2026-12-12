package com.mrdomination80.cobaltified.mixin;
import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.network.syncher.EntityDataAccessor;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets the ritual animation drive display entities (their setters are private in vanilla). */
@Mixin(Display.class)
public interface DisplayAccessor {
    @Invoker("setTransformation") void cobaltified$setTransformation(Transformation t);
    @Invoker("setTransformationInterpolationDuration") void cobaltified$setInterpolationDuration(int ticks);
    @Invoker("setTransformationInterpolationDelay") void cobaltified$setInterpolationDelay(int ticks);
    @Invoker("setBrightnessOverride") void cobaltified$setBrightnessOverride(Brightness b);
    @Invoker("setGlowColorOverride") void cobaltified$setGlowColorOverride(int rgb);

    /** The synced "start interpolation" value; re-sending it (forced) restarts a glide from where the piece is now. */
    @Accessor("DATA_TRANSFORMATION_INTERPOLATION_START_DELTA_TICKS_ID")
    static EntityDataAccessor<Integer> cobaltified$startDeltaKey() { throw new AssertionError(); }
}
