package com.nerath.entity.goal;

import com.nerath.entity.NerathEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/** Merodeo lento por el agua cuando no hay objetivo. */
public class NerathWanderGoal extends Goal {
    private final NerathEntity nerath;
    private Vec3d destination;
    private int ticks;

    public NerathWanderGoal(NerathEntity nerath) {
        this.nerath = nerath;
        setControls(EnumSet.of(Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (nerath.getTarget() != null || nerath.isGrabbing() || !nerath.isTouchingWater()) return false;
        if (nerath.getRandom().nextInt(40) != 0) return false;
        for (int i = 0; i < 10; i++) {
            BlockPos p = nerath.getBlockPos().add(
                    nerath.getRandom().nextInt(25) - 12,
                    nerath.getRandom().nextInt(11) - 5,
                    nerath.getRandom().nextInt(25) - 12);
            if (nerath.getWorld().getFluidState(p).isIn(FluidTags.WATER)
                    && nerath.getWorld().getFluidState(p.up()).isIn(FluidTags.WATER)) {
                destination = p.toCenterPos();
                return true;
            }
        }
        return false;
    }

    @Override
    public void start() {
        ticks = 0;
    }

    @Override
    public boolean shouldContinue() {
        return destination != null && ticks < 100 && nerath.getTarget() == null && !nerath.isGrabbing()
                && nerath.getPos().squaredDistanceTo(destination) > 2.0;
    }

    @Override
    public void tick() {
        ticks++;
        nerath.setSwimTarget(destination, NerathEntity.WANDER_SPEED);
    }

    @Override
    public void stop() {
        destination = null;
    }
}
