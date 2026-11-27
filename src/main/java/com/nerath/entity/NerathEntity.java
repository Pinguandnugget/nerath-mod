package com.nerath.entity;

import com.nerath.NerathMod;
import com.nerath.capture.GrabPath;
import com.nerath.entity.goal.NerathChaseGoal;
import com.nerath.entity.goal.NerathWanderGoal;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * Nerath: entidad hostil acuatica.
 *
 * Sincronizacion multijugador (resumen):
 *  - El jugador capturado es PASAJERO de Nerath. Asi el movimiento, salto y natacion quedan bloqueados por
 *    el propio juego, y su posicion se sincroniza a todos los clientes sin paquetes propios.
 *  - La posicion del pasajero y la hitbox se calculan en servidor y en cada cliente con la misma tabla
 *    (GrabPath, generada desde la animacion) indexada por "ticks desde el agarre". El estado del agarre viaja
 *    en el DataTracker (GRABBING, GRAB_YAW, DIVE_SCALE).
 *  - Cada cliente cuenta sus ticks desde que ve GRABBING=true, que es tambien cuando arranca su animacion
 *    GeckoLib, de modo que modelo, jugador y hitbox de ese cliente siempre coinciden entre si.
 *  - El dano y la logica de liberacion viven solo en el servidor.
 */
public class NerathEntity extends HostileEntity implements GeoEntity {

    // ---------------------------------------------------------------- parametros de juego
    public static final double MAX_HEALTH = 100.0;            // 50 corazones
    public static final float INITIAL_DAMAGE = 8.0F;          // 4 corazones al capturar
    public static final float DAMAGE_PER_SECOND = 3.0F;       // 1.5 corazones por segundo
    public static final int DAMAGE_INTERVAL_TICKS = 20;
    public static final double CHASE_SPEED = 0.8;             // bloques/tick (16 bloques/s)
    public static final double WANDER_SPEED = 0.1;
    public static final double GRAB_TOUCH_MARGIN = 1.2;       // margen de contacto para agarrar
    private static final float PLAYER_EYE_HEIGHT = 1.62F;
    private static final float FLOOR_MARGIN = 0.3F;
    private static final double FAST_ANIM_THRESHOLD = 0.25;   // bloques/tick para usar swim_fast

    // ---------------------------------------------------------------- animaciones (nombres del .bbmodel)
    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation ANIM_SWIM = RawAnimation.begin().thenLoop("swim_fast");
    private static final RawAnimation ANIM_GRAB = RawAnimation.begin().thenPlayAndHold("grab_and_dive");

    // ---------------------------------------------------------------- estado sincronizado
    private static final TrackedData<Boolean> GRABBING = DataTracker.registerData(NerathEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Float> GRAB_YAW = DataTracker.registerData(NerathEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Float> DIVE_SCALE = DataTracker.registerData(NerathEntity.class, TrackedDataHandlerRegistry.FLOAT);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    /** Solo servidor. */
    @Nullable
    private UUID captiveUuid;
    /** Ticks desde el agarre (servidor y cada cliente llevan el suyo). */
    private int grabTicks;

    private Vec3d desiredVelocity = Vec3d.ZERO;
    private int desiredAge = -10;
    private Vec3d lastPos;
    private float moveSpeed;

    public NerathEntity(EntityType<NerathEntity> type, World world) {
        super(type, world);
        this.experiencePoints = 500;
        this.lastPos = this.getPos();
        this.setPersistent(); // jefe: no se despawnea (y asi nunca suelta a un jugador por despawn)
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, MAX_HEALTH)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 1.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 96.0)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 8.0)
                .add(EntityAttributes.GENERIC_ARMOR, 4.0)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(GRABBING, false);
        builder.add(GRAB_YAW, 0.0F);
        builder.add(DIVE_SCALE, 1.0F);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new NerathChaseGoal(this));
        this.goalSelector.add(5, new NerathWanderGoal(this));
        this.targetSelector.add(1, new RevengeGoal(this));
        this.targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, 5, false, false,
                NerathEntity::canTargetPlayer));
    }

    /** Solo jugadores en el agua (o en barco), vivos y que no esten ya atrapados. */
    public static boolean canTargetPlayer(LivingEntity entity) {
        if (!(entity instanceof PlayerEntity player)) return false;
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return false;
        if (player.getVehicle() instanceof NerathEntity) return false;
        return player.isTouchingWater() || player.getVehicle() instanceof BoatEntity;
    }

    // ================================================================= estado de agarre

    public boolean isGrabbing() {
        return this.dataTracker.get(GRABBING);
    }

    public int getGrabTicks() {
        return grabTicks;
    }

    /** Valido en servidor y cliente. */
    public boolean isCaptive(@Nullable Entity entity) {
        if (entity == null || !isGrabbing()) return false;
        return hasPassenger(entity) || entity.getUuid().equals(captiveUuid);
    }

    @Nullable
    public ServerPlayerEntity getCaptive() {
        if (captiveUuid == null || !(getWorld() instanceof ServerWorld serverWorld)) return null;
        return serverWorld.getServer().getPlayerManager().getPlayer(captiveUuid);
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (GRABBING.equals(data)) {
            this.grabTicks = 0;               // el cliente empieza a contar a la vez que su animacion
            if (!isGrabbing()) updateGrabBox();
        }
    }

    // ================================================================= tick

    @Override
    public void tick() {
        super.tick();

        Vec3d pos = getPos();
        this.moveSpeed = this.age < 2 ? 0.0F : (float) pos.distanceTo(this.lastPos);
        this.lastPos = pos;

        if (isGrabbing()) {
            freezeRotation();
            setVelocity(Vec3d.ZERO);
            if (!getWorld().isClient) serverGrabTick();
            if (isGrabbing()) this.grabTicks++;
        } else {
            this.grabTicks = 0;
            // Pasajero "huerfano" (p. ej. cargado desde NBT tras un cierre forzado): se suelta siempre.
            if (!getWorld().isClient && hasPlayerRider()) removeAllPassengers();
        }
        updateGrabBox();
    }

    private void serverGrabTick() {
        ServerWorld world = (ServerWorld) getWorld();
        ServerPlayerEntity captive = getCaptive();

        // Condiciones de liberacion (evitan bloqueos permanentes)
        if (captive == null || !captive.isAlive() || captive.isRemoved()
                || captive.isCreative() || captive.isSpectator()) {
            release(false);
            return;
        }

        // Intento de escape (sneak, teletransporte, comando, cambio de dimension...): se le devuelve al agarre.
        if (!hasPassenger(captive)) {
            if (captive.getWorld() != world) {
                captive.teleport(world, getX(), getY(), getZ(), captive.getYaw(), captive.getPitch());
            }
            captive.startRiding(this, true);
            if (!hasPassenger(captive)) { // no se puede volver a montar -> no dejar un estado roto
                release(false);
                return;
            }
        }

        if (this.grabTicks == 0) {
            damageCaptive(captive, INITIAL_DAMAGE);
        } else if (this.grabTicks % DAMAGE_INTERVAL_TICKS == 0) {
            damageCaptive(captive, DAMAGE_PER_SECOND);
        }
        if (!captive.isAlive()) release(false);
    }

    private void damageCaptive(ServerPlayerEntity captive, float amount) {
        captive.damage(getWorld().getDamageSources().create(NerathMod.GRAB_DAMAGE, this), amount);
    }

    // ================================================================= agarre / liberacion

    public boolean canGrabNow(ServerPlayerEntity target) {
        if (isGrabbing()) return false;
        Vec3d grabPoint = getPos().add(Vec3d.fromPolar(0.0F, getYaw()).multiply(GrabPath.anchorFwd(0)))
                .add(0, GrabPath.anchorUp(0), 0);
        return getBoundingBox().expand(GRAB_TOUCH_MARGIN).intersects(target.getBoundingBox())
                || grabPoint.squaredDistanceTo(target.getEyePos()) <= 2.5 * 2.5;
    }

    /** Servidor. Devuelve true si el agarre ha comenzado. */
    public boolean tryGrab(ServerPlayerEntity target) {
        World world = getWorld();
        if (world.isClient || isGrabbing() || !target.isAlive() || target.isCreative() || target.isSpectator()) return false;
        if (target.getVehicle() instanceof NerathEntity) return false;

        // Se orienta hacia el jugador y se recoloca para que el punto de agarre (grab_point) quede justo en
        // sus ojos: asi la camara del jugador no da ningun salto al empezar.
        double dx = target.getX() - getX();
        double dz = target.getZ() - getZ();
        float yaw = (dx * dx + dz * dz < 1.0E-6) ? getYaw() : (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
        Vec3d fwd = Vec3d.fromPolar(0.0F, yaw);
        Vec3d eye = target.getEyePos();
        Vec3d newPos = new Vec3d(
                eye.x - fwd.x * GrabPath.anchorFwd(0),
                eye.y - GrabPath.anchorUp(0),
                eye.z - fwd.z * GrabPath.anchorFwd(0));

        if (!world.isSpaceEmpty(this, getDimensions(getPose()).getBoxAt(newPos))) return false; // sitio ocupado

        float scale = computeDiveScale(newPos);
        target.stopRiding(); // p. ej. si iba en un barco

        refreshPositionAndAngles(newPos.x, newPos.y, newPos.z, yaw, 0.0F);
        setVelocity(Vec3d.ZERO);
        setNoGravity(true);
        this.dataTracker.set(GRAB_YAW, yaw);
        this.dataTracker.set(DIVE_SCALE, scale);
        this.captiveUuid = target.getUuid();
        this.grabTicks = 0;
        this.dataTracker.set(GRABBING, true);
        freezeRotation();

        target.startRiding(this, true);
        if (!hasPassenger(target)) {
            release(false);
            return false;
        }
        setTarget(null);
        playSound(SoundEvents.ENTITY_ELDER_GUARDIAN_CURSE, 3.0F, 0.6F);
        return true;
    }

    /**
     * Si el agua no es lo bastante profunda para el descenso completo, se reduce el recorrido (jugador y hitbox)
     * para que nunca queden dentro del fondo: ni asfixia, ni camara dentro de bloques, ni hitbox inalcanzable.
     */
    private float computeDiveScale(Vec3d pos) {
        World world = getWorld();
        int x = MathHelper.floor(pos.x), z = MathHelper.floor(pos.z);
        int y0 = MathHelper.floor(pos.y);
        int count = 0;
        for (int y = y0 - 1; y >= world.getBottomY() && count < 32; y--) {
            if (!world.getFluidState(new net.minecraft.util.math.BlockPos(x, y, z)).isIn(FluidTags.WATER)) break;
            count++;
        }
        double depth = (pos.y - y0) + count;                     // agua disponible bajo el origen
        double up0 = GrabPath.anchorUp(0), upEnd = GrabPath.anchorUp(GrabPath.LAST_TICK);
        double k = (depth - FLOOR_MARGIN + up0 - PLAYER_EYE_HEIGHT) / (up0 - upEnd);
        return (float) MathHelper.clamp(k, 0.0, 1.0);
    }

    /** Servidor. Libera al prisionero (muerte de Nerath, del jugador, desconexion...). */
    public void release(boolean moveToSafeSpot) {
        if (getWorld().isClient) return;
        ServerPlayerEntity captive = getCaptive();
        boolean riding = captive != null && hasPassenger(captive);
        Vec3d safe = (riding && moveToSafeSpot) ? findSafeSpot(captive) : null;

        this.captiveUuid = null;
        if (isGrabbing()) this.dataTracker.set(GRABBING, false);
        this.grabTicks = 0;
        setNoGravity(false);

        if (riding) captive.stopRiding();
        if (safe != null && captive.isAlive()) captive.requestTeleport(safe.x, safe.y, safe.z);
        updateGrabBox();
    }

    private Vec3d findSafeSpot(ServerPlayerEntity player) {
        Vec3d feet = anchorWorld(this.grabTicks).subtract(0, PLAYER_EYE_HEIGHT, 0);
        EntityDimensions dims = player.getDimensions(EntityPose.STANDING);
        for (int dy = 0; dy <= 12; dy++) {
            Vec3d candidate = feet.add(0, dy, 0);
            if (getWorld().isSpaceEmpty(player, dims.getBoxAt(candidate))) return candidate;
        }
        return getPos();
    }

    @Override
    public void onDeath(DamageSource source) {
        if (!getWorld().isClient) release(true);
        super.onDeath(source);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!getWorld().isClient && isGrabbing()) release(true);
        super.remove(reason);
    }

    // ================================================================= posiciones (identicas en servidor y cliente)

    private static double scaled(double start, double now, float k) {
        return start + (now - start) * k;
    }

    /** Posicion de los OJOS del prisionero (= hueso grab_point) tras 'tick' ticks de agarre. */
    public Vec3d anchorWorld(int tick) {
        float k = this.dataTracker.get(DIVE_SCALE);
        double up = scaled(GrabPath.anchorUp(0), GrabPath.anchorUp(tick), k);
        double fwd = scaled(GrabPath.anchorFwd(0), GrabPath.anchorFwd(tick), k);
        Vec3d f = Vec3d.fromPolar(0.0F, this.dataTracker.get(GRAB_YAW));
        return getPos().add(f.x * fwd, up, f.z * fwd);
    }

    private Box boxAt(int tick, EntityDimensions dims) {
        float k = this.dataTracker.get(DIVE_SCALE);
        double up = scaled(GrabPath.boxUp(0), GrabPath.boxUp(tick), k);
        double fwd = scaled(GrabPath.boxFwd(0), GrabPath.boxFwd(tick), k);
        Vec3d f = Vec3d.fromPolar(0.0F, this.dataTracker.get(GRAB_YAW));
        Vec3d center = getPos().add(f.x * fwd, up, f.z * fwd);
        return Box.of(center, dims.width(), dims.height(), dims.width());
    }

    /**
     * La hitbox sigue al cuerpo durante el descenso.
     * Cliente: caja exacta de su propio reloj (lo que ve es lo que golpea).
     * Servidor: union de la caja inicial y la actual, para aceptar siempre los golpes de clientes que
     * empezaron a verla mas tarde (p. ej. el jugador que llega a rescatar).
     */
    private void updateGrabBox() {
        EntityDimensions dims = getDimensions(getPose());
        if (!isGrabbing()) {
            Box base = dims.getBoxAt(getPos());
            if (!base.equals(getBoundingBox())) setBoundingBox(base);
            return;
        }
        Box now = boxAt(this.grabTicks, dims);
        setBoundingBox(getWorld().isClient ? now : now.union(boxAt(0, dims)));
    }

    @Override
    protected void updatePassengerPosition(Entity passenger, PositionUpdater positionUpdater) {
        if (isGrabbing() && hasPassenger(passenger)) {
            Vec3d eye = anchorWorld(this.grabTicks);
            positionUpdater.accept(passenger, eye.x, eye.y - PLAYER_EYE_HEIGHT, eye.z);
        } else {
            super.updatePassengerPosition(passenger, positionUpdater);
        }
    }

    private void freezeRotation() {
        float yaw = this.dataTracker.get(GRAB_YAW);
        setYaw(yaw);
        setBodyYaw(yaw);
        setHeadYaw(yaw);
        this.prevYaw = yaw;
        this.prevBodyYaw = yaw;
        this.prevHeadYaw = yaw;
    }

    // ================================================================= movimiento (nado rapido)

    /** Lo llaman las goals cada tick; si deja de llamarse, Nerath frena solo. */
    public void setSwimTarget(Vec3d target, double speed) {
        Vec3d delta = target.subtract(getBoundingBox().getCenter());
        double dist = delta.length();
        this.desiredAge = this.age;
        if (dist < 1.0E-4) {
            this.desiredVelocity = Vec3d.ZERO;
            return;
        }
        this.desiredVelocity = delta.multiply(Math.min(speed, dist) / dist);
        if (delta.x * delta.x + delta.z * delta.z > 0.01) {
            float yaw = (float) (MathHelper.atan2(delta.z, delta.x) * 180.0 / Math.PI) - 90.0F;
            setYaw(getYaw() + MathHelper.clamp(MathHelper.wrapDegrees(yaw - getYaw()), -40.0F, 40.0F));
            setBodyYaw(getYaw());
            setHeadYaw(getYaw());
        }
    }

    @Override
    public void travel(Vec3d movementInput) {
        if (isGrabbing()) {
            setVelocity(Vec3d.ZERO);
            return;
        }
        if (isTouchingWater()) {
            Vec3d wanted = (this.age - this.desiredAge <= 1) ? this.desiredVelocity : Vec3d.ZERO;
            setVelocity(getVelocity().lerp(wanted, 0.35));
            move(MovementType.SELF, getVelocity());
        } else {
            super.travel(movementInput);
        }
    }

    // ================================================================= reglas de dano

    @Override
    public boolean damage(DamageSource source, float amount) {
        // El prisionero (y cualquier cosa suya: flechas, TNT...) no puede danar a Nerath.
        if (isCaptive(source.getAttacker()) || isCaptive(source.getSource())) return false;
        return super.damage(source, amount);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return source.isOf(DamageTypes.IN_WALL) || source.isOf(DamageTypes.DROWN) || source.isOf(DamageTypes.FALL)
                || super.isInvulnerableTo(source);
    }

    @Override public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) { return false; }
    @Override public boolean canBreatheInWater() { return true; }
    @Override public boolean isPushedByFluids() { return false; }
    @Override public boolean isPushable() { return !isGrabbing() && super.isPushable(); }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.ENTITY_ELDER_GUARDIAN_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.ENTITY_ELDER_GUARDIAN_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.ENTITY_ELDER_GUARDIAN_DEATH; }

    // ================================================================= GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 4, this::animationPredicate));
    }

    private PlayState animationPredicate(AnimationState<NerathEntity> state) {
        if (isGrabbing()) {
            // Sin transicion: la animacion arranca exactamente cuando arranca el reloj del agarre.
            state.getController().transitionLength(0);
            return state.setAndContinue(ANIM_GRAB);
        }
        state.getController().transitionLength(4);
        return state.setAndContinue(this.moveSpeed > FAST_ANIM_THRESHOLD ? ANIM_SWIM : ANIM_IDLE);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
