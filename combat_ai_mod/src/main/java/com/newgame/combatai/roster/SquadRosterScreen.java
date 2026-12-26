package com.newgame.combatai.roster;

import com.newgame.combatai.squad.SquadNetwork;
import com.newgame.combatai.squad.SquadPlayerConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Clean outer Squad Roster screen (Layer 1):
 *   Shows airy soldier cards — clicking any soldier opens the inner Image-2
 *   SoldierContainerScreen (3D preview, locked gear + upgrade tooltips, filtered Bigger-Stacks chest).
 */
public class SquadRosterScreen extends Screen {
    private final int maxSoldiers;
    private float bgRange;
    private float flRange;
    private final List<SquadNetwork.SoldierDTO> soldiers;

    public SquadRosterScreen(int maxSoldiers, float bgRange, float flRange, List<SquadNetwork.SoldierDTO> soldiers) {
        super(Component.literal("Đội Hình Đồng Đội"));
        this.maxSoldiers = maxSoldiers;
        this.bgRange = SquadPlayerConfig.clamp(bgRange, SquadPlayerConfig.MIN_BG_RANGE, SquadPlayerConfig.MAX_BG_RANGE);
        this.flRange = SquadPlayerConfig.clamp(flRange, SquadPlayerConfig.MIN_FL_RANGE, SquadPlayerConfig.MAX_FL_RANGE);
        this.soldiers = soldiers;
    }

    private void sendAction(String action, UUID id, String param) {
        SquadNetwork.CHANNEL.sendToServer(new SquadNetwork.C2SRosterAction(action, id, param));
    }

    @Override
    protected void init() {
        int panelW = 248, panelH = 196;
        int x = (this.width - panelW) / 2;
        int y = (this.height - panelH) / 2;

        // Soldier card buttons (click opens inner 3D + chest container screen!)
        int showCount = Math.min(soldiers.size(), 5);
        for (int i = 0; i < showCount; i++) {
            SquadNetwork.SoldierDTO d = soldiers.get(i);
            String stDot = switch (d.state) {
                case "ACTIVE" -> "§a● ";
                case "DEAD_CD" -> "§c" + d.reviveSecLeft + "s ";
                default -> "§7○ ";
            };
            String roleTag = "FRONTLINE".equals(d.role) ? "§d[TT]" : "§b[HV]";
            String cardText = stDot + "§f" + d.name + " " + roleTag + String.format("  §7%.0f/%.0f", d.hp, d.maxHp);
            this.addRenderableWidget(Button.builder(Component.literal(cardText), b ->
                    sendAction("OPEN_DETAIL", d.id, "")).bounds(x + 12, y + 26 + i * 23, 186, 20).build());

            boolean isActive = "ACTIVE".equals(d.state);
            String toggleTxt = "DEAD_CD".equals(d.state) ? "§cCD" : (isActive ? "Tắt" : "Gọi");
            this.addRenderableWidget(Button.builder(Component.literal(toggleTxt), b ->
                    sendAction(isActive ? "RECALL" : "DEPLOY", d.id, "")).bounds(x + 202, y + 26 + i * 23, 34, 20).build());
        }

        // Balanced bottom controls (free '+ Tuyển' button removed — players now use Lệnh Bài Chiêu Mộ!)
        this.addRenderableWidget(Button.builder(Component.literal("§aGọi Hết"), b ->
                sendAction("DEPLOY_ALL", null, "")).bounds(x + 12, y + 144, 110, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal("§eTắt Hết"), b ->
                sendAction("RECALL_ALL", null, "")).bounds(x + 126, y + 144, 110, 18).build());

        double bgNorm = (bgRange - SquadPlayerConfig.MIN_BG_RANGE) / (SquadPlayerConfig.MAX_BG_RANGE - SquadPlayerConfig.MIN_BG_RANGE);
        this.addRenderableWidget(new RangeSlider(x + 12, y + 168, 76, 18, bgNorm, "HV",
                SquadPlayerConfig.MIN_BG_RANGE, SquadPlayerConfig.MAX_BG_RANGE, v -> bgRange = v));
        double flNorm = (flRange - SquadPlayerConfig.MIN_FL_RANGE) / (SquadPlayerConfig.MAX_FL_RANGE - SquadPlayerConfig.MIN_FL_RANGE);
        this.addRenderableWidget(new RangeSlider(x + 92, y + 168, 76, 18, flNorm, "TT",
                SquadPlayerConfig.MIN_FL_RANGE, SquadPlayerConfig.MAX_FL_RANGE, v -> flRange = v));

        this.addRenderableWidget(Button.builder(Component.literal("Lưu"), b ->
                SquadNetwork.CHANNEL.sendToServer(new SquadNetwork.C2SSaveSquadConfig(1, bgRange, flRange)))
                .bounds(x + 172, y + 168, 34, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal("✕"), b -> this.onClose())
                .bounds(x + 210, y + 168, 26, 18).build());
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gg);
        int panelW = 248, panelH = 196;
        int x = (this.width - panelW) / 2;
        int y = (this.height - panelH) / 2;

        // Raised vanilla panel matching the inner SoldierContainerScreen
        gg.fill(x - 1, y - 1, x + panelW + 1, y + panelH + 1, 0xFF000000);
        gg.fill(x, y, x + panelW, y + panelH, 0xFFC6C6C6);
        gg.fill(x, y, x + panelW - 1, y + 2, 0xFFFFFFFF);
        gg.fill(x, y, x + 2, y + panelH - 1, 0xFFFFFFFF);
        gg.fill(x + 1, y + panelH - 2, x + panelW, y + panelH, 0xFF555555);
        gg.fill(x + panelW - 2, y + 1, x + panelW, y + panelH, 0xFF555555);

        gg.drawCenteredString(this.font, "Đội Hình (" + soldiers.size() + "/" + maxSoldiers + ") — Bấm tên để mở kho",
                this.width / 2, y + 10, 0x222222);
        if (soldiers.isEmpty()) {
            gg.drawCenteredString(this.font, "Dùng Lệnh Bài Chiêu Mộ để thêm lính!",
                    this.width / 2, y + 76, 0x555555);
        }
        super.render(gg, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static class RangeSlider extends AbstractSliderButton {
        private final String label;
        private final float minVal, maxVal;
        private final Consumer<Float> onChange;

        RangeSlider(int x, int y, int w, int h, double norm, String label, float minVal, float maxVal, Consumer<Float> onChange) {
            super(x, y, w, h, Component.empty(), Math.max(0.0, Math.min(1.0, norm)));
            this.label = label; this.minVal = minVal; this.maxVal = maxVal; this.onChange = onChange;
            updateMessage();
        }
        private float val() { return Math.round(minVal + (float) this.value * (maxVal - minVal)); }
        @Override protected void updateMessage() { setMessage(Component.literal(String.format("%s ≤%.0fb", label, val()))); }
        @Override protected void applyValue() { onChange.accept(SquadPlayerConfig.clamp(val(), minVal, maxVal)); }
    }
}
