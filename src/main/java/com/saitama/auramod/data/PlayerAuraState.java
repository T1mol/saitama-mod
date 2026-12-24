package com.saitama.auramod.data;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.PersistentState;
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

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, net.minecraft.registry.RegistryWrapper.WrapperLookup registries) {
        NbtCompound list = new NbtCompound();
        players.forEach((uuid, data) -> {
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

    public static PlayerAuraState createFromNbt(NbtCompound nbt, net.minecraft.registry.RegistryWrapper.WrapperLookup registries) {
        PlayerAuraState state = new PlayerAuraState();
        NbtCompound list = nbt.getCompound("players");
        for (String key : list.getKeys()) {
            NbtCompound p = list.getCompound(key);
            PlayerData data = new PlayerData();
            data.strength = p.getLong("strength");
            data.combatMode = p.getBoolean("combat");
            data.selectedAuraId = p.getInt("aura");
            data.adminMultiplier = p.contains("mult") ? p.getFloat("mult") : 1.0f;
            state.players.put(UUID.fromString(key), data);
        }
        return state;
    }

    private static final Type<PlayerAuraState> TYPE = new Type<>(PlayerAuraState::new, PlayerAuraState::createFromNbt, null);

    public static PlayerAuraState getServerState(MinecraftServer server) {
        return server.getWorld(World.OVERWORLD).getPersistentStateManager().getOrCreate(TYPE, "saitama_aura_data");
    }

    public static PlayerData getPlayerData(ServerPlayerEntity player) {
        PlayerAuraState state = getServerState(player.getServer());
        state.markDirty();
        return state.get(player.getUuid());
    }
}
