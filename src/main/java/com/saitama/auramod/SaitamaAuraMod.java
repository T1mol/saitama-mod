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
import net.minecraft.entity.*;
import net.minecraft.entity.effect.*;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.particle.*;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import java.util.Set;

public class SaitamaAuraMod implements ModInitializer {
    public static final String MOD_ID = "saitamaauramod";

    public record SyncHudPayload(long strength, boolean combatMode, int auraId, float multiplier, int cooldown) implements CustomPayload {
        public static final Id<SyncHudPayload> ID = new Id<>(Identifier.of(MOD_ID, "sync_hud"));
        public static final PacketCodec<RegistryByteBuf, SyncHudPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_LONG, SyncHudPayload::strength, PacketCodecs.BOOLEAN, SyncHudPayload::combatMode,
            PacketCodecs.VAR_INT, SyncHudPayload::auraId, PacketCodecs.FLOAT, SyncHudPayload::multiplier,
            PacketCodecs.VAR_INT, SyncHudPayload::cooldown, SyncHudPayload::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    public record ActionPayload(int actionType, int extraValue) implements CustomPayload {
        public static final Id<ActionPayload> ID = new Id<>(Identifier.of(MOD_ID, "client_action"));
        public static final PacketCodec<RegistryByteBuf, ActionPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, ActionPayload::actionType, PacketCodecs.VAR_INT, ActionPayload::extraValue, ActionPayload::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(SyncHudPayload.ID, SyncHudPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ActionPayload.ID, ActionPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.ID, (payload, ctx) ->
            ctx.player().getEntityWorld().getServer().execute(() -> handleAction(ctx.player(), payload.actionType(), payload.extraValue())));
        UseBlockCallback.EVENT.register((player, world, hand, hit) ->
            (!world.isClient() && player instanceof ServerPlayerEntity sp && PlayerAuraState.getPlayerData(sp).combatMode) ? ActionResult.FAIL : ActionResult.PASS);
        AttackBlockCallback.EVENT.register((player, world, hand, pos, dir) -> {
            if (world.isClient() || !(player instanceof ServerPlayerEntity sp)) return ActionResult.PASS;
            PlayerAuraState.PlayerData data = PlayerAuraState.getPlayerData(sp);
            if (!data.combatMode) return ActionResult.PASS;
            BlockState state = world.getBlockState(pos);
            if (isProtected(state)) return ActionResult.FAIL;
            AuraType prev = data.getActiveAura();
            long base = state.getHardness(world, pos) >= 20 ? 5 : (state.getHardness(world, pos) >= 1.5f ? 2 : 1);
            data.strength += Math.max(1, Math.round(base * data.getTotalMultiplier()));
            AuraType next = AuraType.getHighestForStrength(data.strength);
            if (next.id > prev.id) {
                data.selectedAuraId = next.id;
                world.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1f, 1.2f);
                if (next == AuraType.SAITAMA) world.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 1.2f, 0.8f);
            }
            breakVoxels((ServerWorld) world, pos, data.strength);
            sync(sp, data);
            return ActionResult.FAIL;
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayerEntity sp : server.getPlayerManager().getPlayerList()) {
                PlayerAuraState.PlayerData data = PlayerAuraState.getPlayerData(sp);
                if (data.cooldownTicks > 0) data.cooldownTicks--;
                if (data.combatMode) {
                    AuraType a = data.getActiveAura();
                    if (a.id >= 1) sp.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 15, Math.min(20, a.id * 2), false, false));
                    if (a.id >= 4) {
                        sp.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 15, a == AuraType.SAITAMA ? 5 : 2, false, false));
                        sp.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 15, a == AuraType.SAITAMA ? 4 : 1, false, false));
                    }
                    if (a.id >= 5) sp.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 15, 0, false, false));
                    if (a.id >= 9) sp.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 15, 2, false, false));
                    if (sp.age % 3 == 0 && a != AuraType.NONE)
                        ((ServerWorld) sp.getEntityWorld()).spawnParticles(a.particle, sp.getX(), sp.getY() + 1, sp.getZ(), a == AuraType.SAITAMA ? 12 : 5, 0.45, 0.7, 0.45, 0.02);
                }
                if (sp.age % 5 == 0) sync(sp, data);
            }
        });
        CommandRegistrationCallback.EVENT.register((disp, reg, env) -> disp.register(CommandManager.literal("aura").requires(s -> s.hasPermissionLevel(2))
            .then(CommandManager.literal("set").then(CommandManager.argument("lvl", IntegerArgumentType.integer(1, 10)).executes(c -> {
                handleAction(c.getSource().getPlayerOrThrow(), 4, IntegerArgumentType.getInteger(c, "lvl")); return 1;
            })))
            .then(CommandManager.literal("strength").then(CommandManager.argument("amt", LongArgumentType.longArg(0)).executes(c -> {
                ServerPlayerEntity sp = c.getSource().getPlayerOrThrow();
                PlayerAuraState.PlayerData d = PlayerAuraState.getPlayerData(sp);
                d.strength = LongArgumentType.getLong(c, "amt"); sync(sp, d); return 1;
            })))));
    }
    private void breakVoxels(ServerWorld world, BlockPos c, long str) {
        world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, world.getBlockState(c)), c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.15);
        if (str >= 2500) {
            for (int x = -11; x <= 11; x++) for (int y = -11; y <= 11; y++) for (int z = -11; z <= 11; z++)
                if (x * x + y * y + z * z <= 121 && !isProtected(world.getBlockState(c.add(x, y, z))))
                    world.setBlockState(c.add(x, y, z), Blocks.AIR.getDefaultState(), 3);
            world.playSound(null, c, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.5f, 0.6f);
            world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.getX(), c.getY(), c.getZ(), 5, 3, 3, 3, 0.1);
        } else if (str >= 1000) {
            int r = str >= 1800 ? 2 : 1;
            for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++)
                if (!isProtected(world.getBlockState(c.add(x, y, z)))) world.setBlockState(c.add(x, y, z), Blocks.AIR.getDefaultState(), 3);
            world.playSound(null, c, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 1f, 0.7f);
        } else if (str >= 400 || world.random.nextInt(str >= 150 ? 2 : (str >= 50 ? 4 : 8)) == 0) {
            world.setBlockState(c, Blocks.AIR.getDefaultState(), 3);
            world.playSound(null, c, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 0.8f, 1f);
        } else {
            world.playSound(null, c, SoundEvents.BLOCK_STONE_HIT, SoundCategory.PLAYERS, 0.7f, 0.8f + (str / 400f));
        }
    }

    private boolean isProtected(BlockState s) {
        return s.isAir() || s.isOf(Blocks.BEDROCK) || s.isOf(Blocks.END_PORTAL_FRAME) || s.isOf(Blocks.END_PORTAL) || s.isOf(Blocks.NETHER_PORTAL) || s.isOf(Blocks.CHEST) || s.isOf(Blocks.BARREL);
    }

    private void handleAction(ServerPlayerEntity sp, int type, int extra) {
        PlayerAuraState.PlayerData d = PlayerAuraState.getPlayerData(sp);
        ServerWorld w = (ServerWorld) sp.getEntityWorld();
        if (type == 1) {
            d.combatMode = !d.combatMode;
            w.playSound(null, sp.getBlockPos(), d.combatMode ? SoundEvents.BLOCK_BEACON_ACTIVATE : SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 0.7f, 1.4f);
        } else if (type == 2 && d.combatMode && d.cooldownTicks <= 0) {
            AuraType a = d.getActiveAura();
            if (a != AuraType.NONE) {
                Vec3d look = sp.getRotationVector();
                d.cooldownTicks = 60;
                if (a == AuraType.WHITE || a == AuraType.WIND) {
                    sp.setVelocity(look.multiply(a == AuraType.WIND ? 2.5 : 1.6).add(0, a == AuraType.WIND ? 0.8 : 0.2, 0));
                    sp.velocityModified = true;
                } else if (a == AuraType.FIRE) {
                    FireballEntity fb = new FireballEntity(w, sp, look.multiply(1.5), 3);
                    fb.setPosition(sp.getX() + look.x, sp.getEyeY(), sp.getZ() + look.z);
                    w.spawnEntity(fb);
                } else if (a == AuraType.ELECTRIC) {
                    for (Entity e : w.getOtherEntities(sp, sp.getBoundingBox().expand(10)))
                        if (e instanceof LivingEntity) {
                            LightningEntity b = EntityType.LIGHTNING_BOLT.create(w, SpawnReason.TRIGGERED);
                            if (b != null) { b.refreshPositionAfterTeleport(e.getEntityPos()); w.spawnEntity(b); }
                        }
                } else if (a == AuraType.SHADOW) {
                    Vec3d tp = sp.getEntityPos().add(look.multiply(12));
                    sp.teleport(w, tp.x, tp.y + 0.5, tp.z, Set.of(), sp.getYaw(), sp.getPitch(), false);
                } else if (a == AuraType.SAITAMA) {
                    for (int i = 1; i <= 25; i++) {
                        Vec3d p = sp.getEyePos().add(look.multiply(i));
                        w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, p.x, p.y, p.z, 2, 1, 1, 1, 0.05);
                        for (Entity e : w.getOtherEntities(sp, Box.of(p, 5, 5, 5)))
                            if (e instanceof LivingEntity le) le.damage(w, sp.getDamageSources().playerAttack(sp), 9999f);
                        if (extra == 1) {
                            BlockPos bp = BlockPos.ofFloored(p);
                            for (int x = -3; x <= 3; x++) for (int y = -3; y <= 3; y++) for (int z = -3; z <= 3; z++)
                                if (!isProtected(w.getBlockState(bp.add(x, y, z)))) w.setBlockState(bp.add(x, y, z), Blocks.AIR.getDefaultState(), 3);
                        }
                    }
                    w.playSound(null, sp.getBlockPos(), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 2f, 0.5f);
                } else {
                    for (Entity e : w.getOtherEntities(sp, sp.getBoundingBox().expand(8)))
                        if (e instanceof LivingEntity le) {
                            le.damage(w, sp.getDamageSources().playerAttack(sp), a.id * 4f);
                            if (a == AuraType.ICE) le.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 10));
                            else le.setVelocity(0, 1, 0);
                        }
                }
            }
        } else if (type == 3 && AuraType.getHighestForStrength(d.strength).id >= extra) {
            d.selectedAuraId = extra;
            w.playSound(null, sp.getBlockPos(), SoundEvents.UI_BUTTON_CLICK.value(), SoundCategory.PLAYERS, 0.8f, 1.2f);
        } else if (type == 4 && sp.hasPermissionLevel(2)) {
            if (extra == 100 || extra == 500 || extra == 2500) d.strength += extra;
            else if (extra == -1) { d.strength = 0; d.selectedAuraId = 0; }
            else if (extra == -2) d.cooldownTicks = 0;
            else if (extra >= 1 && extra <= 10) {
                AuraType t = AuraType.byId(extra);
                if (d.strength < t.requiredStrength) d.strength = t.requiredStrength;
                d.selectedAuraId = extra;
            } else if (extra >= 101 && extra <= 110) d.adminMultiplier = extra - 100;
        }
        sync(sp, d);
    }

    private void sync(ServerPlayerEntity sp, PlayerAuraState.PlayerData d) {
        ServerPlayNetworking.send(sp, new SyncHudPayload(d.strength, d.combatMode, d.getActiveAura().id, d.getTotalMultiplier(), d.cooldownTicks));
    }
}
