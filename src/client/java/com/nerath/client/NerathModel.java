package com.nerath.client;

import com.nerath.NerathMod;
import com.nerath.entity.NerathEntity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.model.GeoModel;

/** Rutas de los assets exportados desde nerath.bbmodel (sin modificar). */
public class NerathModel extends GeoModel<NerathEntity> {
    private static final Identifier MODEL = NerathMod.id("geo/nerath.geo.json");
    private static final Identifier TEXTURE = NerathMod.id("textures/entity/nerath.png");
    private static final Identifier ANIMATION = NerathMod.id("animations/nerath.animation.json");

    @Override public Identifier getModelResource(NerathEntity animatable) { return MODEL; }
    @Override public Identifier getTextureResource(NerathEntity animatable) { return TEXTURE; }
    @Override public Identifier getAnimationResource(NerathEntity animatable) { return ANIMATION; }
}
