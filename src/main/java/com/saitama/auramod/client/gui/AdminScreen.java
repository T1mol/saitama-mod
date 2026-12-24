package com.saitama.auramod.client.gui;

import com.saitama.auramod.SaitamaAuraClient;
import com.saitama.auramod.SaitamaAuraMod;
import com.saitama.auramod.data.AuraType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class AdminScreen extends Screen {
    public AdminScreen() {
        super(Text.literal("Админ-панель Saitama Aura"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int cy = this.height / 2 - 80;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("+100 Силы"), b -> send(100)).dimensions(cx - 155, cy, 72, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("+500 Силы"), b -> send(500)).dimensions(cx - 78, cy, 72, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("+2500 (Сайтама)"), b -> send(2500)).dimensions(cx, cy, 95, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Сброс 0"), b -> send(-1)).dimensions(cx + 100, cy, 55, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Множ: 1x"), b -> send(101)).dimensions(cx - 155, cy + 25, 58, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Множ: 2x"), b -> send(102)).dimensions(cx - 93, cy + 25, 58, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Множ: 5x"), b -> send(105)).dimensions(cx - 31, cy + 25, 58, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Множ: 10x"), b -> send(110)).dimensions(cx + 31, cy + 25, 62, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Без КД"), b -> send(-2)).dimensions(cx + 98, cy + 25, 57, 20).build());

        for (int i = 1; i <= 10; i++) {
            AuraType a = AuraType.byId(i);
            int col = (i - 1) % 2;
            int row = (i - 1) / 2;
            int id = i;
            this.addDrawableChild(ButtonWidget.builder(Text.literal(i + ". " + a.displayName), b -> send(id))
                .dimensions(cx - 155 + col * 160, cy + 55 + row * 23, 150, 20).build());
        }
    }

    private void send(int val) {
        ClientPlayNetworking.send(new SaitamaAuraMod.ActionPayload(4, val));
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        this.renderBackground(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "§c§lАДМИН-МЕНЮ §7| §fСила: " + SaitamaAuraClient.clientStrength, this.width / 2, this.height / 2 - 98, 0xFFFFFF);
        super.render(ctx, mouseX, mouseY, delta);
    }
}
