package com.nerath.capture;

import com.nerath.entity.NerathEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.StriderEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.VehicleEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.TypedActionResult;
import org.jetbrains.annotations.Nullable;

/**
 * Reglas del jugador capturado y red de seguridad contra bloqueos permanentes.
 *
 * Permitido: girar la camara, romper bloques, interactuar.
 * Bloqueado: movimiento/salto/natacion (por ir de pasajero), danar a Nerath, objetos de escape,
 *            montar vehiculos, comandos (ver CommandManagerMixin) y cualquier intento de desmontar.
 */
public final class CaptureRules {
    private CaptureRules() {}

    public static boolean isCaptured(@Nullable Entity entity) {
        return entity != null && entity.getVehicle() instanceof NerathEntity nerath && nerath.isCaptive(entity);
    }

    private static boolean isEscapeItem(ItemStack stack) {
        return stack.isOf(Items.ENDER_PEARL) || stack.isOf(Items.CHORUS_FRUIT)
                || stack.isOf(Items.WIND_CHARGE) || stack.isOf(Items.TRIDENT);
    }

    private static boolean isMount(Entity entity) {
        return entity instanceof VehicleEntity || entity instanceof AbstractHorseEntity
                || entity instanceof PigEntity || entity instanceof StriderEntity;
    }

    private static void notify(PlayerEntity player, String key) {
        if (!player.getWorld().isClient) player.sendMessage(Text.translatable(key), true);
    }

    private static void releaseIfCaptured(ServerPlayerEntity player) {
        if (player.getVehicle() instanceof NerathEntity nerath && nerath.isCaptive(player)) nerath.release(false);
    }

    public static void register() {
        // No puede danar a Nerath (la barrera definitiva esta tambien en NerathEntity#damage).
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
                entity instanceof NerathEntity && isCaptured(player) ? ActionResult.FAIL : ActionResult.PASS);

        // Sin objetos de escape.
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (isCaptured(player) && isEscapeItem(stack)) {
                notify(player, "message.nerath.item_blocked");
                return TypedActionResult.fail(stack);
            }
            return TypedActionResult.pass(stack);
        });

        // Sin vehiculos / monturas.
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (isCaptured(player) && isMount(entity)) {
                notify(player, "message.nerath.item_blocked");
                return ActionResult.FAIL;
            }
            return ActionResult.PASS;
        });

        // Si el jugador muere, se libera al instante (no queda un cadaver "montado").
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity player) releaseIfCaptured(player);
        });

        // Desconexion / cierre del servidor: nunca se guarda a un jugador montado en Nerath.
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> releaseIfCaptured(handler.player));
        ServerLifecycleEvents.SERVER_STOPPING.register(server ->
                server.getPlayerManager().getPlayerList().forEach(CaptureRules::releaseIfCaptured));

        // Red de seguridad: un jugador montado en un Nerath que NO lo tiene capturado se baja siempre.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (player.getVehicle() instanceof NerathEntity nerath && !nerath.isCaptive(player)) player.stopRiding();
            }
        });
    }
}
