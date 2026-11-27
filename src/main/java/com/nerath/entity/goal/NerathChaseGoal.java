package com.nerath.entity.goal;

import com.nerath.entity.NerathEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/** Persecucion directa (sin pathfinding) a toda velocidad; agarra al contacto. */
public class NerathChaseGoal extends Goal {
    private final NerathEntity nerath;

    public NerathChaseGoal(NerathEntity nerath) {
        this.nerath = nerath;
        setControls(EnumSet.of(Control.MOVE));
    }

    @Override
    public boolean canStart() {
        LivingEntity target = nerath.getTarget();
        return target != null && target.isAlive() && !nerath.isGrabbing();
    }

    @Override
    public boolean shouldContinue() {
        return canStart();
    }

    @Override
    public void tick() {
        LivingEntity target = nerath.getTarget();
        if (target == null) return;
        Vec3d aim = target.getPos().add(0, target.getHeight() * 0.5, 0);
        nerath.setSwimTarget(aim, NerathEntity.CHASE_SPEED);
        if (target instanceof ServerPlayerEntity player && nerath.canGrabNow(player)) {
            nerath.tryGrab(player);
        }
    }
}
