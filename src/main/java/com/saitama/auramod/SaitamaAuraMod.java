package com.saitama.auramod;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.saitama.auramod.data.AuraType;
import com.saitama.auramod.data.PlayerAuraState;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public class SaitamaAuraMod implements ModInitializer {
    public static final String MOD_ID = "saitamaauramod";

    public record SyncHudPayload(long strength, boolean combatMode, int auraId, float multiplier, int cooldown) implements CustomPayload {
        public static final Id<SyncHudPayload> ID = new Id<>(Identifier.of(MOD_ID, "sync_hud"));
        public static final PacketCodec<RegistryByteBuf, SyncHudPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_LONG, SyncHudPayload::strength,
            PacketCodecs.BOOL, SyncHudPayload::combatMode,
            PacketCodecs.VAR_INT, SyncHudPayload::auraId,
            PacketCodecs.FLOAT, SyncHudPayload::multiplier,
            PacketCodecs.VAR_INT, SyncHudPayload::cooldown,
            SyncHudPayload::new
        );
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    public record ActionPayload(int actionType, int extraValue) implements CustomPayload {
        public static final Id<ActionPayload> ID = new Id<>(Identifier.of(MOD_ID, "client_action"));
        public static final PacketCodec<RegistryByteBuf, ActionPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, ActionPayload::actionType,
            PacketCodecs.VAR_INT, ActionPayload::extraValue,
            ActionPayload::new
        );
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(SyncHudPayload.ID, SyncHudPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ActionPayload.ID, ActionPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> handleClientAction(player, payload.actionType(), payload.extraValue()));
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!world.isClient && player instanceof ServerPlayerEntity sp) {
                if (PlayerAuraState.getPlayerData(sp).combatMode) return ActionResult.FAIL;
            }
            return ActionResult.PASS;
        });

        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!world.isClient && player instanceof ServerPlayerEntity sp) {
                PlayerAuraState.PlayerData data = PlayerAuraState.getPlayerData(sp);
                if (!data.combatMode) return ActionResult.PASS;

                BlockState state = world.getBlockState(pos);
                if (isProtectedBlock(state)) return ActionResult.FAIL;

                AuraType prevAura = data.getActiveAura();
                long baseGain = state.getHardness(world, pos) >= 20 ? 5 : (state.getHardness(world, pos) >= 1.5f ? 2 : 1);
                data.strength += Math.max(1, Math.round(baseGain * data.getTotalMultiplier()));

                AuraType newAura = AuraType.getHighestForStrength(data.strength);
                if (newAura.id > prevAura.id) {
                    data.selectedAuraId = newAura.id;
                    world.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.0f, 1.2f);
                    if (newAura == AuraType.SAITAMA) {
                        world.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 1.2f, 0.8f);
                    }
                }

                breakScaledVoxels((ServerWorld) world, sp, pos, data.strength);
                syncToClient(sp, data);
                return ActionResult.FAIL;
            }
            return ActionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
                PlayerAuraState.PlayerData data = PlayerAuraState.getPlayerData(sp);
                if (data.cooldownTicks > 0) data.cooldownTicks--;
                if (data.combatMode) {
                    AuraType aura = data.getActiveAura();
                    applyAuraPassives(sp, aura);
                    if (sp.age % 3 == 0 && aura != AuraType.NONE) {
                        ((ServerWorld) sp.getWorld()).spawnParticles(aura.particle, sp.getX(), sp.getY() + 1.0, sp.getZ(), aura == AuraType.SAITAMA ? 12 : 5, 0.45, 0.7, 0.45, 0.02);
                    }
                }
                if (sp.age % 5 == 0) syncToClient(sp, data);
            }
        });

        registerCommands();
    }
    private void breakScaledVoxels(ServerWorld world, ServerPlayerEntity player, BlockPos center, long strength) {
        BlockState targetState = world.getBlockState(center);
        world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, targetState), center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.15);

        if (strength >= 2500) {
            int r = 11;
            for (int x = -r; x <= r; x++) {
                for (int y = -r; y <= r; y++) {
                    for (int z = -r; z <= r; z++) {
                        if (x * x + y * y + z * z <= r * r) {
                            BlockPos p = center.add(x, y, z);
                            if (!isProtectedBlock(world.getBlockState(p))) world.setBlockState(p, Blocks.AIR.getDefaultState(), 3);
                        }
                    }
                }
            }
            world.playSound(null, center, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.5f, 0.6f);
            world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, center.getX(), center.getY(), center.getZ(), 5, 3.0, 3.0, 3.0, 0.1);
        } else if (strength >= 1000) {
            int r = strength >= 1800 ? 2 : 1;
            for (int x = -r; x <= r; x++)
                for (int y = -r; y <= r; y++)
                    for (int z = -r; z <= r; z++) {
                        BlockPos p = center.add(x, y, z);
                        if (!isProtectedBlock(world.getBlockState(p))) world.setBlockState(p, Blocks.AIR.getDefaultState(), 3);
                    }
            world.playSound(null, center, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 1.0f, 0.7f);
        } else if (strength >= 400) {
            world.setBlockState(center, Blocks.AIR.getDefaultState(), 3);
            world.playSound(null, center, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 0.9f, 0.9f);
        } else {
            int hitsNeeded = strength >= 150 ? 2 : (strength >= 50 ? 4 : 8);
            if (world.random.nextInt(hitsNeeded) == 0) {
                world.setBlockState(center, Blocks.AIR.getDefaultState(), 3);
                world.playSound(null, center, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 0.8f, 1.1f);
            } else {
                world.playSound(null, center, SoundEvents.BLOCK_STONE_HIT, SoundCategory.PLAYERS, 0.7f, 0.8f + (strength / 400.0f));
            }
        }
    }

    private boolean isProtectedBlock(BlockState state) {
        return state.isAir() || state.isOf(Blocks.BEDROCK) || state.isOf(Blocks.END_PORTAL_FRAME) || state.isOf(Blocks.END_PORTAL) || state.isOf(Blocks.NETHER_PORTAL) || state.isOf(Blocks.CHEST) || state.isOf(Blocks.BARREL);
    }

    private void applyAuraPassives(ServerPlayerEntity sp, AuraType aura) {
        if (aura.id >= 1) sp.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 15, Math.min(20, aura.id * 2), false, false));
        if (aura.id >= 4) {
            sp.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 15, aura == AuraType.SAITAMA ? 5 : 2, false, false));
            sp.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 15, aura == AuraType.SAITAMA ? 4 : 1, false, false));
        }
        if (aura.id >= 5) sp.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 15, 0, false, false));
        if (aura.id >= 9) sp.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 15, 2, false, false));
    }
    private void handleClientAction(ServerPlayerEntity sp, int type, int extra) {
        PlayerAuraState.PlayerData data = PlayerAuraState.getPlayerData(sp);
        ServerWorld world = (ServerWorld) sp.getWorld();

        if (type == 1) {
            data.combatMode = !data.combatMode;
            world.playSound(null, sp.getBlockPos(), data.combatMode ? SoundEvents.BLOCK_BEACON_ACTIVATE : SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 0.7f, 1.4f);
        } else if (type == 2 && data.combatMode && data.cooldownTicks <= 0) {
            useAuraAbility(sp, world, data, extra == 1);
        } else if (type == 3) {
            if (AuraType.getHighestForStrength(data.strength).id >= extra) {
                data.selectedAuraId = extra;
                world.playSound(null, sp.getBlockPos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundCategory.PLAYERS, 0.8f, 1.2f);
            }
        } else if (type == 4 && sp.hasPermissionLevel(2)) {
            if (extra == 100 || extra == 500 || extra == 2500) data.strength += extra;
            else if (extra == -1) { data.strength = 0; data.selectedAuraId = 0; }
            else if (extra == -2) data.cooldownTicks = 0;
            else if (extra >= 1 && extra <= 10) {
                AuraType t = AuraType.byId(extra);
                if (data.strength < t.requiredStrength) data.strength = t.requiredStrength;
                data.selectedAuraId = extra;
            } else if (extra >= 101 && extra <= 110) {
                data.adminMultiplier = extra - 100;
            }
        }
        syncToClient(sp, data);
    }

    private void useAuraAbility(ServerPlayerEntity sp, ServerWorld world, PlayerAuraState.PlayerData data, boolean shiftPressed) {
        AuraType aura = data.getActiveAura();
        if (aura == AuraType.NONE) return;
        Vec3d look = sp.getRotationVector();
        data.cooldownTicks = 60;

        switch (aura) {
            case WHITE, WIND -> {
                sp.setVelocity(look.multiply(aura == AuraType.WIND ? 2.5 : 1.6).add(0, aura == AuraType.WIND ? 0.8 : 0.2, 0));
                sp.velocityModified = true;
                world.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_WIND_CHARGE_WIND_BURST.value(), SoundCategory.PLAYERS, 1.0f, 1.0f);
            }
            case EARTH, WATER, ICE, COSMIC -> {
                Box area = sp.getBoundingBox().expand(8.0);
                for (Entity e : world.getOtherEntities(sp, area)) {
                    if (e instanceof LivingEntity le) {
                        le.damage(world, sp.getDamageSources().playerAttack(sp), aura.id * 4.0f);
                        if (aura == AuraType.ICE) le.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 10));
                        else le.setVelocity(0, 1.0, 0);
                    }
                }
                world.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 0.8f, 1.2f);
            }
            case FIRE -> {
                FireballEntity fb = new FireballEntity(world, sp, look.multiply(1.5), 3);
                fb.setPosition(sp.getX() + look.x, sp.getEyeY(), sp.getZ() + look.z);
                world.spawnEntity(fb);
            }
            case ELECTRIC -> {
                for (Entity e : world.getOtherEntities(sp, sp.getBoundingBox().expand(10.0))) {
                    if (e instanceof LivingEntity) {
                        LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(world, net.minecraft.entity.SpawnReason.TRIGGERED);
                        if (bolt != null) { bolt.refreshPositionAfterTeleport(e.getPos()); world.spawnEntity(bolt); }
                    }
                }
            }
            case SHADOW -> {
                Vec3d tp = sp.getPos().add(look.multiply(12.0));
                sp.teleport(world, tp.x, tp.y + 0.5, tp.z, java.util.Set.of(), sp.getYaw(), sp.getPitch(), false);
                world.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1.0f, 0.8f);
            }
            case SAITAMA -> {
                for (int i = 1; i <= 25; i++) {
                    Vec3d p = sp.getEyePos().add(look.multiply(i));
                    world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, p.x, p.y, p.z, 2, 1.0, 1.0, 1.0, 0.05);
                    for (Entity e : world.getOtherEntities(sp, Box.of(p, 5, 5, 5))) {
                        if (e instanceof LivingEntity le) le.damage(world, sp.getDamageSources().playerAttack(sp), 9999.0f);
                    }
                    if (shiftPressed) {
                        BlockPos bp = BlockPos.ofFloored(p);
                        for (int x = -3; x <= 3; x++)
                            for (int y = -3; y <= 3; y++)
                                for (int z = -3; z <= 3; z++) {
                                    BlockPos target = bp.add(x, y, z);
                                    if (!isProtectedBlock(world.getBlockState(target))) world.setBlockState(target, Blocks.AIR.getDefaultState(), 3);
                                }
                    }
                }
                world.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 2.0f, 0.5f);
            }
        }
    }

    private void syncToClient(ServerPlayerEntity sp, PlayerAuraState.PlayerData data) {
        ServerPlayNetworking.send(sp, new SyncHudPayload(data.strength, data.combatMode, data.getActiveAura().id, data.getTotalMultiplier(), data.cooldownTicks));
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(CommandManager.literal("aura")
                .requires(src -> src.hasPermissionLevel(2))
                .then(CommandManager.literal("set").then(CommandManager.argument("level", IntegerArgumentType.integer(1, 10)).executes(ctx -> {
                    ServerPlayerEntity sp = ctx.getSource().getPlayerOrThrow();
                    handleClientAction(sp, 4, IntegerArgumentType.getInteger(ctx, "level"));
                    return 1;
                })))
                .then(CommandManager.literal("strength").then(CommandManager.argument("amount", LongArgumentType.longArg(0)).executes(ctx -> {
                    ServerPlayerEntity sp = ctx.getSource().getPlayerOrThrow();
                    PlayerAuraState.PlayerData d = PlayerAuraState.getPlayerData(sp);
                    d.strength = LongArgumentType.getLong(ctx, "amount");
                    syncToClient(sp, d);
                    return 1;
                }))));
        });
    }
}
