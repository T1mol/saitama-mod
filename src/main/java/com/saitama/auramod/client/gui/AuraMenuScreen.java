package com.saitama.auramod.client.gui;

import com.saitama.auramod.SaitamaAuraClient;
import com.saitama.auramod.SaitamaAuraMod;
import com.saitama.auramod.data.AuraType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class AuraMenuScreen extends Screen {
    public AuraMenuScreen() {
        super(Text.literal("Выбор Ауры"));
    }

    @Override
    protected void init() {
        int startX = this.width / 2 - 155;
        int startY = this.height / 2 - 75;
        AuraType maxUnlocked = AuraType.getHighestForStrength(SaitamaAuraClient.clientStrength);

        for (int i = 1; i <= 10; i++) {
            AuraType aura = AuraType.byId(i);
            int col = (i - 1) % 2;
            int row = (i - 1) / 2;
            int bx = startX + col * 160;
            int by = startY + row * 28;

            boolean unlocked = maxUnlocked.id >= i;
            String label = unlocked ? aura.displayName + " (" + (int)aura.baseMultiplier + "x)" : "??? (Нужно " + aura.requiredStrength + ")";
            int auraId = i;

            ButtonWidget btn = ButtonWidget.builder(Text.literal(label), b -> {
                ClientPlayNetworking.send(new SaitamaAuraMod.ActionPayload(3, auraId));
                this.close();
            }).dimensions(bx, by, 150, 22).build();
            btn.active = unlocked;
            this.addDrawableChild(btn);
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderBackground(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "§lМЕНЮ АУР §7| §eТвоя сила: " + SaitamaAuraClient.clientStrength, this.width / 2, this.height / 2 - 95, 0xFFFFFF);
        super.render(ctx, mouseX, mouseY, delta);
    }
}
