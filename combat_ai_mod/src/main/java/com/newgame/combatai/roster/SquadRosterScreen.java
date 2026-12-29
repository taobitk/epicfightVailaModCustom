package com.newgame.combatai.roster;

import com.newgame.combatai.squad.SquadNetwork;
import com.newgame.combatai.squad.SquadPlayerConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Clean outer Squad Roster screen (Layer 1):
 *   - Updates in-place via updateData(...) so scrollOffset never resets on Deploy/Recall.
 *   - Shows +Slot unlock button for Origin S1/S2 with exact cost tooltip.
 */
public class SquadRosterScreen extends Screen {
    private static final int VISIBLE_ROWS = 5;
    private int maxSoldiers;
    private String originClass;
    private float bgRange;
    private float flRange;
    private List<SquadNetwork.SoldierDTO> soldiers;
    private int scrollOffset = 0;
    private Button btnUnlockSlot = null;

    public SquadRosterScreen(int maxSoldiers, String originClass, float bgRange, float flRange, List<SquadNetwork.SoldierDTO> soldiers) {
        super(Component.literal("Đội Hình Đồng Đội"));
        this.maxSoldiers = maxSoldiers;
        this.originClass = originClass != null ? originClass : "NONE";
        this.bgRange = SquadPlayerConfig.clamp(bgRange, SquadPlayerConfig.MIN_BG_RANGE, SquadPlayerConfig.MAX_BG_RANGE);
        this.flRange = SquadPlayerConfig.clamp(flRange, SquadPlayerConfig.MIN_FL_RANGE, SquadPlayerConfig.MAX_FL_RANGE);
        this.soldiers = new ArrayList<>(soldiers);
    }

    public void updateData(int maxSoldiers, String originClass, float bgRange, float flRange, List<SquadNetwork.SoldierDTO> soldiers) {
        this.maxSoldiers = maxSoldiers;
        this.originClass = originClass != null ? originClass : "NONE";
        this.bgRange = SquadPlayerConfig.clamp(bgRange, SquadPlayerConfig.MIN_BG_RANGE, SquadPlayerConfig.MAX_BG_RANGE);
        this.flRange = SquadPlayerConfig.clamp(flRange, SquadPlayerConfig.MIN_FL_RANGE, SquadPlayerConfig.MAX_FL_RANGE);
        this.soldiers = new ArrayList<>(soldiers);
        this.rebuildWidgets();
    }

    private void sendAction(String action, UUID id, String param) {
        SquadNetwork.CHANNEL.sendToServer(new SquadNetwork.C2SRosterAction(action, id, param));
    }

    @Override
    protected void init() {
        int panelW = 248, panelH = 196;
        int x = (this.width - panelW) / 2;
        int y = (this.height - panelH) / 2;

        int maxScroll = Math.max(0, soldiers.size() - VISIBLE_ROWS);
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;
        if (scrollOffset < 0) scrollOffset = 0;

        // Soldier card buttons + well-separated Deploy/Recall buttons (6px gap prevents misclicks)
        int showCount = Math.min(soldiers.size() - scrollOffset, VISIBLE_ROWS);
        for (int i = 0; i < showCount; i++) {
            SquadNetwork.SoldierDTO d = soldiers.get(scrollOffset + i);
            String stDot = switch (d.state) {
                case "ACTIVE" -> "§a● ";
                case "DEAD_CD" -> "§c" + d.reviveSecLeft + "s ";
                default -> "§7○ ";
            };
            String roleTag = "FRONTLINE".equals(d.role) ? "§d[TT]" : "§b[HV]";
            String styleBadge = "STYLE_03".equals(d.combatStyle) ? " §e[03]"
                    : ("STYLE_02".equals(d.combatStyle) ? " §6[02]" : "");
            String cardText = stDot + "§f" + d.name + " " + roleTag + styleBadge + String.format("  §7%.0f/%.0f", d.hp, d.maxHp);
            this.addRenderableWidget(Button.builder(Component.literal(cardText), b ->
                    sendAction("OPEN_DETAIL", d.id, "")).bounds(x + 12, y + 26 + i * 23, 182, 20).build());

            boolean isActive = "ACTIVE".equals(d.state);
            String toggleTxt = "DEAD_CD".equals(d.state) ? "§cCD" : (isActive ? "Tắt" : "Gọi");
            this.addRenderableWidget(Button.builder(Component.literal(toggleTxt), b ->
                    sendAction(isActive ? "RECALL" : "DEPLOY", d.id, "")).bounds(x + 200, y + 26 + i * 23, 36, 20).build());
        }

        // +Slot unlock button (top right) for S1/S2 when below max cap
        OriginClassHelper.OriginClass oc = OriginClassHelper.fromName(originClass);
        OriginClassHelper.Cost nextSlotCost = OriginClassHelper.getSlotUnlockCost(oc, maxSoldiers + 1);
        if (nextSlotCost != null) {
            btnUnlockSlot = this.addRenderableWidget(Button.builder(Component.literal("§a+Slot"), b ->
                    sendAction("UNLOCK_SLOT", null, "")).bounds(x + 194, y + 5, 42, 16).build());
        } else {
            btnUnlockSlot = null;
        }

        // Balanced bottom controls
        String allScope = soldiers.isEmpty() ? "HOSTILES_ONLY"
                : (soldiers.get(0).targetScope != null ? soldiers.get(0).targetScope : "HOSTILES_ONLY");
        String allScopeLabel = switch (allScope) {
            case "ALL" -> "§cĐội: Tất cả";
            case "DEFENSIVE" -> "§bĐội: P.Thủ";
            default -> "§aĐội: Chỉ quái";
        };
        String nextAllScope = switch (allScope) {
            case "HOSTILES_ONLY" -> "DEFENSIVE";
            case "DEFENSIVE" -> "ALL";
            default -> "HOSTILES_ONLY";
        };
        this.addRenderableWidget(Button.builder(Component.literal("§aGọi Hết"), b ->
                sendAction("DEPLOY_ALL", null, "")).bounds(x + 12, y + 144, 68, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal("§eTắt Hết"), b ->
                sendAction("RECALL_ALL", null, "")).bounds(x + 84, y + 144, 68, 18).build());
        this.addRenderableWidget(Button.builder(Component.literal(allScopeLabel), b ->
                sendAction("SET_SCOPE_ALL", null, nextAllScope)).bounds(x + 156, y + 144, 80, 18).build());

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

        gg.fill(x - 1, y - 1, x + panelW + 1, y + panelH + 1, 0xFF000000);
        gg.fill(x, y, x + panelW, y + panelH, 0xFFC6C6C6);
        gg.fill(x, y, x + panelW - 1, y + 2, 0xFFFFFFFF);
        gg.fill(x, y, x + 2, y + panelH - 1, 0xFFFFFFFF);
        gg.fill(x + 1, y + panelH - 2, x + panelW, y + panelH, 0xFF555555);
        gg.fill(x + panelW - 2, y + 1, x + panelW, y + panelH, 0xFF555555);

        String title = "Đội Hình (" + soldiers.size() + "/" + maxSoldiers + ")";
        gg.drawString(this.font, title, x + 12, y + 9, 0x222222, false);
        if (soldiers.isEmpty()) {
            gg.drawCenteredString(this.font, "Dùng Lệnh Bài Chiêu Mộ để thêm lính!",
                    this.width / 2, y + 76, 0x555555);
        } else if (soldiers.size() > VISIBLE_ROWS) {
            int trackX = x + 239;
            int trackY = y + 26;
            int trackH = VISIBLE_ROWS * 23 - 3;
            int maxScroll = soldiers.size() - VISIBLE_ROWS;
            int thumbH = Math.max(16, (int) ((VISIBLE_ROWS / (float) soldiers.size()) * trackH));
            int thumbY = trackY + (int) ((scrollOffset / (float) maxScroll) * (trackH - thumbH));
            gg.fill(trackX, trackY, trackX + 5, trackY + trackH, 0xFF555555);
            gg.fill(trackX + 1, thumbY, trackX + 4, thumbY + thumbH, 0xFFDDDDDD);
        }
        super.render(gg, mouseX, mouseY, partialTick);

        if (btnUnlockSlot != null && btnUnlockSlot.isHovered() && this.minecraft != null && this.minecraft.player != null) {
            OriginClassHelper.OriginClass oc = OriginClassHelper.fromName(originClass);
            OriginClassHelper.Cost cost = OriginClassHelper.getSlotUnlockCost(oc, maxSoldiers + 1);
            if (cost != null) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal("§aMở khóa Slot #" + (maxSoldiers + 1)));
                var inv = this.minecraft.player.getInventory();
                for (Map.Entry<String, Integer> req : cost.items.entrySet()) {
                    Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation(req.getKey()));
                    if (it == null) continue;
                    int have = 0;
                    for (int i = 0; i < inv.getContainerSize(); i++) {
                        ItemStack st = inv.getItem(i);
                        if (st.is(it)) have += st.getCount();
                    }
                    lines.add(Component.literal((have >= req.getValue() ? "§a" : "§c") + "• " + it.getDescription().getString() + ": " + have + "/" + req.getValue()));
                }
                gg.renderComponentTooltip(this.font, lines, mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int maxScroll = Math.max(0, soldiers.size() - VISIBLE_ROWS);
        if (maxScroll > 0 && delta != 0.0) {
            int next = scrollOffset + (delta < 0 ? 1 : -1);
            next = Math.max(0, Math.min(maxScroll, next));
            if (next != scrollOffset) {
                scrollOffset = next;
                this.rebuildWidgets();
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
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
