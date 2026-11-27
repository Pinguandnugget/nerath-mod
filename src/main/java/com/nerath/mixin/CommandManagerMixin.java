package com.nerath.mixin;

import com.mojang.brigadier.ParseResults;
import com.nerath.capture.CaptureRules;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Bloquea los comandos "normales" (permiso < 2) del jugador capturado.
 * Los operadores conservan sus comandos: es la salida de emergencia para administradores.
 * Aunque este mixin no se aplicara, NerathEntity devuelve al jugador al agarre si un comando lo moviera.
 */
@Mixin(CommandManager.class)
public abstract class CommandManagerMixin {
    @Inject(method = "execute", at = @At("HEAD"), cancellable = true, require = 0)
    private void nerath$blockCommandsWhileGrabbed(ParseResults<ServerCommandSource> parseResults, String command, CallbackInfo ci) {
        ServerCommandSource source = parseResults.getContext().getSource();
        if (source.getEntity() instanceof ServerPlayerEntity player
                && CaptureRules.isCaptured(player)
                && !source.hasPermissionLevel(2)) {
            player.sendMessage(Text.translatable("message.nerath.commands_blocked"), true);
            ci.cancel();
        }
    }
}
