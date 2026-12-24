package com.saitama.auramod.data;

import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;

public enum AuraType {
    NONE(0, "Нет ауры", 0, 1.0f, 0xAAAAAA, ParticleTypes.WHITE_ASH),
    WHITE(1, "Белая", 20, 1.2f, 0xFFFFFF, ParticleTypes.CLOUD),
    EARTH(2, "Земляная", 60, 1.5f, 0x8B5A2B, ParticleTypes.ASH),
    WATER(3, "Водяная", 120, 1.8f, 0x1E90FF, ParticleTypes.SPLASH),
    WIND(4, "Ветряная", 220, 2.2f, 0x98FB98, ParticleTypes.SWEEP_ATTACK),
    FIRE(5, "Огненная", 350, 2.6f, 0xFF4500, ParticleTypes.FLAME),
    ICE(6, "Ледяная", 520, 3.0f, 0x00FFFF, ParticleTypes.SNOWFLAKE),
    ELECTRIC(7, "Электрическая", 750, 3.5f, 0x00BFFF, ParticleTypes.ELECTRIC_SPARK),
    SHADOW(8, "Теневая", 1050, 4.2f, 0x4B0082, ParticleTypes.PORTAL),
    COSMIC(9, "Космическая", 1500, 5.0f, 0xDA70D6, ParticleTypes.END_ROD),
    SAITAMA(10, "САЙТАМА", 2500, 10.0f, 0xFF0000, ParticleTypes.EXPLOSION);

    public final int id;
    public final String displayName;
    public final long requiredStrength;
    public final float baseMultiplier;
    public final int color;
    public final ParticleEffect particle;

    AuraType(int id, String displayName, long requiredStrength, float baseMultiplier, int color, ParticleEffect particle) {
        this.id = id;
        this.displayName = displayName;
        this.requiredStrength = requiredStrength;
        this.baseMultiplier = baseMultiplier;
        this.color = color;
        this.particle = particle;
    }

    public static AuraType getHighestForStrength(long strength) {
        AuraType best = NONE;
        for (AuraType type : values()) {
            if (strength >= type.requiredStrength) best = type;
        }
        return best;
    }

    public static AuraType byId(int id) {
        for (AuraType type : values()) {
            if (type.id == id) return type;
        }
        return NONE;
    }
}
