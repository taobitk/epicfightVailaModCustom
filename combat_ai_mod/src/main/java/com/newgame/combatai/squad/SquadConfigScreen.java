package com.newgame.combatai.squad;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Vanilla-styled per-player Squad Management GUI.
 * Allows adjusting bodyguard count, bodyguard leash (max 10b), and frontline leash (max 100b).
 */
public class SquadConfigScreen extends Screen {
    private final int totalOwned;
    private int bodyguardCount;
    private float bodyguardRange;
    private float frontlineRange;

    public SquadConfigScreen(int totalOwned, int activeBodyguards, int desiredBodyguards,
                             float bodyguardRange, float frontlineRange) {
        super(Component.literal("Quản Lý Đội Hình"));
        this.totalOwned = Math.max(0, totalOwned);
        this.bodyguardCount = Math.max(0, desiredBodyguards);
        this.bodyguardRange = SquadPlayerConfig.clamp(bodyguardRange,
                SquadPlayerConfig.MIN_BG_RANGE, SquadPlayerConfig.MAX_BG_RANGE);
        this.frontlineRange = SquadPlayerConfig.clamp(frontlineRange,
                SquadPlayerConfig.MIN_FL_RANGE, SquadPlayerConfig.MAX_FL_RANGE);
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int top = Math.max(36, this.height / 2 - 78);

        // Row 1: Bodyguard count (- / +)
        this.addRenderableWidget(Button.builder(Component.literal("-"), b -> {
            if (bodyguardCount > 0) bodyguardCount--;
        }).bounds(cx - 100, top + 28, 32, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("+"), b -> {
            int maxAllowed = Math.max(1, totalOwned);
            if (bodyguardCount < maxAllowed) bodyguardCount++;
        }).bounds(cx + 68, top + 28, 32, 20).build());

        // Row 2: Bodyguard max range slider (2..10 blocks, hard cap 10)
        double bgNorm = (bodyguardRange - SquadPlayerConfig.MIN_BG_RANGE)
                / (SquadPlayerConfig.MAX_BG_RANGE - SquadPlayerConfig.MIN_BG_RANGE);
        this.addRenderableWidget(new RangeSlider(cx - 100, top + 58, 200, 20, bgNorm,
                "Tầm Hộ Vệ", SquadPlayerConfig.MIN_BG_RANGE, SquadPlayerConfig.MAX_BG_RANGE,
                val -> bodyguardRange = val));

        // Row 3: Frontline max range slider (10..100 blocks, hard cap 100)
        double flNorm = (frontlineRange - SquadPlayerConfig.MIN_FL_RANGE)
                / (SquadPlayerConfig.MAX_FL_RANGE - SquadPlayerConfig.MIN_FL_RANGE);
        this.addRenderableWidget(new RangeSlider(cx - 100, top + 86, 200, 20, flNorm,
                "Tầm Tiền Tuyến", SquadPlayerConfig.MIN_FL_RANGE, SquadPlayerConfig.MAX_FL_RANGE,
                val -> frontlineRange = val));

        // Save & Close
        this.addRenderableWidget(Button.builder(Component.literal("Lưu"), b -> {
            SquadNetwork.CHANNEL.sendToServer(
                    new SquadNetwork.C2SSaveSquadConfig(bodyguardCount, bodyguardRange, frontlineRange));
            this.onClose();
        }).bounds(cx - 100, top + 118, 96, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Đóng"), b -> this.onClose())
                .bounds(cx + 4, top + 118, 96, 20).build());
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gg);
        int cx = this.width / 2;
        int top = Math.max(36, this.height / 2 - 78);

        int bgActive = Math.min(bodyguardCount, totalOwned);
        int flActive = Math.max(0, totalOwned - bgActive);

        gg.drawCenteredString(this.font, "§lQuản Lý Đội Hình Đồng Đội", cx, top - 10, 0xFFFFFF);
        gg.drawCenteredString(this.font,
                String.format("§eSở hữu: %d §7| §bHộ Vệ: %d §7| §dTiền Tuyến: %d", totalOwned, bgActive, flActive),
                cx, top + 8, 0xFFFFFF);
        gg.drawCenteredString(this.font,
                String.format("§fSố Hộ Vệ: §b%d", bodyguardCount),
                cx, top + 34, 0xFFFFFF);

        super.render(gg, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static class RangeSlider extends AbstractSliderButton {
        private final String label;
        private final float minVal;
        private final float maxVal;
        private final java.util.function.Consumer<Float> onChange;

        RangeSlider(int x, int y, int w, int h, double initialNorm, String label,
                    float minVal, float maxVal, java.util.function.Consumer<Float> onChange) {
            super(x, y, w, h, Component.empty(), Math.max(0.0, Math.min(1.0, initialNorm)));
            this.label = label;
            this.minVal = minVal;
            this.maxVal = maxVal;
            this.onChange = onChange;
            updateMessage();
        }

        private float currentVal() {
            return Math.round((minVal + (float) this.value * (maxVal - minVal)));
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Component.literal(String.format("%s: %.0f block", label, currentVal())));
        }

        @Override
        protected void applyValue() {
            onChange.accept(SquadPlayerConfig.clamp(currentVal(), minVal, maxVal));
        }
    }
}
