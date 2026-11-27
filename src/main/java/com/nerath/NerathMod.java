package com.nerath;

import com.nerath.capture.CaptureRules;
import net.fabricmc.api.ModInitializer;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;

public class NerathMod implements ModInitializer {
    public static final String MOD_ID = "nerath";

    /** Tipo de dano definido en data/nerath/damage_type/nerath_grab.json (ignora armadura, resistencia, cooldown...). */
    public static final RegistryKey<DamageType> GRAB_DAMAGE =
            RegistryKey.of(RegistryKeys.DAMAGE_TYPE, id("nerath_grab"));

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        NerathEntities.register();
        CaptureRules.register();
    }
}
