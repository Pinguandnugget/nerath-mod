package com.nerath.client;

import com.nerath.entity.NerathEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

/** Oscurece los bordes de la pantalla mientras el jugador esta atrapado, reforzando la sensacion de ser engullido. */
public final class NerathOverlay {
    private NerathOverlay() {}

    private static int argb(int a, int r, int g, int b) {
        return (Math.max(0, Math.min(255, a)) << 24) | (r << 16) | (g << 8) | b;
    }

    public static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || !(mc.player.getVehicle() instanceof NerathEntity nerath) || !nerath.isGrabbing()) return;

        int w = ctx.getScaledWindowWidth();
        int h = ctx.getScaledWindowHeight();
        float fade = Math.min(1.0F, nerath.getGrabTicks() / 20.0F);

        ctx.fillGradient(0, 0, w, h, argb((int) (fade * 70), 4, 18, 24), argb((int) (fade * 120), 0, 6, 10));

        int bands = 12;
        int stripW = Math.max(2, w / 40);
        for (int i = 0; i < bands; i++) {
            int a = (int) (fade * 150 * (1.0F - i / (float) bands));
            int c = argb(a, 0, 4, 8);
            ctx.fill(i * stripW, 0, (i + 1) * stripW, h, c);
            ctx.fill(w - (i + 1) * stripW, 0, w - i * stripW, h, c);
        }
    }
}
