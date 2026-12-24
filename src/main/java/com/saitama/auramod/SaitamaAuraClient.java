package com.saitama.auramod;

import com.saitama.auramod.client.gui.AdminScreen;
import com.saitama.auramod.client.gui.AuraMenuScreen;
import com.saitama.auramod.data.AuraType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class SaitamaAuraClient implements ClientModInitializer {
    public static long clientStrength = 0;
    public static boolean clientCombatMode = false;
    public static int clientAuraId = 0;
    public static float clientMultiplier = 1.0f;
    public static int clientCooldown = 0;

    private static KeyBinding toggleModeKey;
    private static KeyBinding abilityKey;
    private static KeyBinding auraMenuKey;
    private static KeyBinding adminMenuKey;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("saitamaauramod", "keys"));
        toggleModeKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.saitama.mode", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, cat));
        abilityKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.saitama.ability", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, cat));
        auraMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.saitama.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, cat));
        adminMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.saitama.admin", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_M, cat));

        ClientPlayNetworking.registerGlobalReceiver(SaitamaAuraMod.SyncHudPayload.ID, (payload, context) -> {
            context.client().execute(() -> {
                clientStrength = payload.strength();
                clientCombatMode = payload.combatMode();
                clientAuraId = payload.auraId();
                clientMultiplier = payload.multiplier();
                clientCooldown = payload.cooldown();
            });
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            while (toggleModeKey.wasPressed()) ClientPlayNetworking.send(new SaitamaAuraMod.ActionPayload(1, 0));
            while (abilityKey.wasPressed()) ClientPlayNetworking.send(new SaitamaAuraMod.ActionPayload(2, client.player.isSneaking() ? 1 : 0));
            while (auraMenuKey.wasPressed()) {
                client.player.playSound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.8f, 1.0f);
                client.setScreen(new AuraMenuScreen());
            }
            while (adminMenuKey.wasPressed()) {
                if (client.player.hasPermissionLevel(2)) {
                    client.player.playSound(SoundEvents.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
                    client.setScreen(new AdminScreen());
                }
            }
        });

        HudRenderCallback.EVENT.register((context, tickCounter) -> renderCustomHud(context));
    }

    private void renderCustomHud(DrawContext ctx) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden) return;
        int w = ctx.getScaledWindowWidth();
        int h = ctx.getScaledWindowHeight();

        int alpha = clientCombatMode ? 0xFF000000 : 0x77000000;
        drawSaitamaFist(ctx, 10, 10, clientCombatMode);
        String multStr = (clientMultiplier == (long) clientMultiplier) ? String.format("%dx", (long) clientMultiplier) : String.format("%.1fx", clientMultiplier);
        ctx.drawTextWithShadow(client.textRenderer, multStr, 30, 14, alpha | 0xFFD700);

        String strText = String.valueOf(clientStrength);
        int textW = client.textRenderer.getWidth(strText);
        int color = clientAuraId > 0 ? AuraType.byId(clientAuraId).color : 0xFFFFFF;
        ctx.drawTextWithShadow(client.textRenderer, strText, (w - textW) / 2, h - 49, 0xFF000000 | color);

        int leftSlotX = 10;
        int leftSlotY = h - 30;
        drawVanillaSlot(ctx, leftSlotX, leftSlotY, clientCombatMode);
        if (clientCombatMode) {
            drawSaitamaFist(ctx, leftSlotX + 3, leftSlotY + 3, true);
        } else {
            ctx.drawItem(new ItemStack(Items.GRASS_BLOCK), leftSlotX + 3, leftSlotY + 3);
        }

        if (clientCombatMode && clientAuraId > 0) {
            int slotsCount = (clientAuraId == 10) ? 2 : 1;
            for (int i = 0; i < slotsCount; i++) {
                int sx = w - 32;
                int sy = h - 30 - (i * 24);
                drawVanillaSlot(ctx, sx, sy, clientCooldown <= 0);
                AuraType aura = AuraType.byId(clientAuraId);
                ctx.fill(sx + 5, sy + 5, sx + 17, sy + 17, 0xFF000000 | aura.color);
                String keyLabel = (i == 0) ? "R" : "S+R";
                ctx.drawTextWithShadow(client.textRenderer, keyLabel, sx + 3, sy + 3, 0xFFFFFFFF);
                if (clientCooldown > 0) {
                    int cdH = Math.min(18, (int) ((clientCooldown / 60.0f) * 18));
                    ctx.fill(sx + 2, sy + 20 - cdH, sx + 20, sy + 20, 0xAA000000);
                }
            }
        }
    }

    public static void drawVanillaSlot(DrawContext ctx, int x, int y, boolean active) {
        ctx.fill(x, y, x + 22, y + 22, active ? 0xFF555555 : 0xFF2B2B2B);
        ctx.fill(x + 1, y + 1, x + 21, y + 21, 0xFF8B8B8B);
        ctx.fill(x + 2, y + 2, x + 20, y + 20, 0xFF373737);
        if (active) {
            ctx.fill(x, y, x + 22, y + 1, 0xFFFF3333);
            ctx.fill(x, y + 21, x + 22, y + 22, 0xFFFF3333);
            ctx.fill(x, y, x + 1, y + 22, 0xFFFF3333);
            ctx.fill(x + 21, y, x + 22, y + 22, 0xFFFF3333);
        }
    }

    public static void drawSaitamaFist(DrawContext ctx, int x, int y, boolean bright) {
        int red = bright ? 0xFFE51C23 : 0x77881115;
        int dark = bright ? 0xFF9E0B0F : 0x77550508;
        ctx.fill(x + 2, y + 3, x + 14, y + 13, red);
        ctx.fill(x + 4, y + 13, x + 12, y + 16, dark);
        ctx.fill(x + 1, y + 6, x + 4, y + 11, red);
        ctx.fill(x + 5, y + 3, x + 6, y + 7, dark);
        ctx.fill(x + 8, y + 3, x + 9, y + 7, dark);
        ctx.fill(x + 11, y + 3, x + 12, y + 7, dark);
    }
}
