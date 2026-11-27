package com.nerath.client;

import com.nerath.entity.NerathEntity;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.entity.EntityRendererFactory;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class NerathRenderer extends GeoEntityRenderer<NerathEntity> {
    public NerathRenderer(EntityRendererFactory.Context context) {
        super(context, new NerathModel());
        this.shadowRadius = 0.0F;
    }

    /** Los tentaculos sobresalen mucho de la hitbox: se amplia la caja de culling para que no desaparezca el modelo. */
    @Override
    public boolean shouldRender(NerathEntity entity, Frustum frustum, double x, double y, double z) {
        return frustum.isVisible(entity.getBoundingBox().expand(10.0));
    }
}
