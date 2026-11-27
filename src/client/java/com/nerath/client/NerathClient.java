package com.nerath.client;

import com.nerath.NerathEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

public class NerathClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(NerathEntities.NERATH, NerathRenderer::new);
        HudRenderCallback.EVENT.register(NerathOverlay::render);
    }
}
