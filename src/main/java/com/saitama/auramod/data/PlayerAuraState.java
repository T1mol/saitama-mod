package com.saitama.auramod.data;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;
import net.minecraft.world.World;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class PlayerAuraState extends PersistentState {
    public static class PlayerData {
        public long strength = 0;
        public boolean combatMode = false;
        public int selectedAuraId = 0;
        public float adminMultiplier = 1.0f;
        public int cooldownTicks = 0;

        public AuraType getActiveAura() {
            AuraType maxUnlocked = AuraType.getHighestForStrength(strength);
            if (selectedAuraId > 0 && selectedAuraId <= maxUnlocked.id) {
                return AuraType.byId(selectedAuraId);
            }
            return maxUnlocked;
        }

        public float getTotalMultiplier() {
            return getActiveAura().baseMultiplier * adminMultiplier;
        }
    }

    private final Map<UUID, PlayerData> players = new HashMap<>();

    public PlayerData get(UUID uuid) {
        return players.computeIfAbsent(uuid, k -> {
            markDirty();
            return new PlayerData();
        });
    }

    public static final Codec<PlayerAuraState> CODEC = NbtCompound.CODEC.xmap(
        nbt -> {
            PlayerAuraState state = new PlayerAuraState();
            NbtCompound list = nbt.getCompoundOrEmpty("players");
            for (String key : list.getKeys()) {
                NbtCompound p = list.getCompoundOrEmpty(key);
                PlayerData data = new PlayerData();
                data.strength = p.getLong("strength", 0L);
                data.combatMode = p.getBoolean("combat", false);
                data.selectedAuraId = p.getInt("aura", 0);
                data.adminMultiplier = p.getFloat("mult", 1.0f);
                state.players.put(UUID.fromString(key), data);
            }
            return state;
        },
        state -> {
            NbtCompound nbt = new NbtCompound();
            NbtCompound list = new NbtCompound();
            state.players.forEach((uuid, data) -> {
                NbtCompound p = new NbtCompound();
                p.putLong("strength", data.strength);
                p.putBoolean("combat", data.combatMode);
                p.putInt("aura", data.selectedAuraId);
                p.putFloat("mult", data.adminMultiplier);
                list.put(uuid.toString(), p);
            });
            nbt.put("players", list);
            return nbt;
        }
    );

    private static final PersistentStateType<PlayerAuraState> TYPE = new PersistentStateType<>(
        "saitama_aura_data",
        PlayerAuraState::new,
        CODEC,
        null
    );

    public static PlayerAuraState getServerState(MinecraftServer server) {
        return server.getWorld(World.OVERWORLD).getPersistentStateManager().getOrCreate(TYPE);
    }

    public static PlayerData getPlayerData(ServerPlayerEntity player) {
        PlayerAuraState state = getServerState(player.getEntityWorld().getServer());
        state.markDirty();
        return state.get(player.getUuid());
    }
}
