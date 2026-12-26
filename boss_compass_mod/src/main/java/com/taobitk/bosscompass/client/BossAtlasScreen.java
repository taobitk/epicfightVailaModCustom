package com.taobitk.bosscompass.client;

import com.taobitk.bosscompass.BossCatalog;
import com.taobitk.bosscompass.BossCompassMod;
import com.taobitk.bosscompass.LocateBossPacket;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Clean dark-slate RPG panel GUI allowing players to switch between
 * Epic Bosses (10) and Legendary Bosses (9) and locate any of them.
 */
public class BossAtlasScreen extends Screen {

    private static final int PANEL_W = 408;
    private static final int PANEL_H = 236;

    private static final int COLOR_BG = 0xEE13151B;
    private static final int COLOR_BORDER_EPIC = 0xFFD9A441;
    private static final int COLOR_BORDER_LEGEND = 0xFFC06BFF;
    private static final int COLOR_HEADER_LINE = 0xFF2B2F3B;
    private static final int COLOR_CARD_BG = 0xFF1D202A;
    private static final int COLOR_CARD_HOVER = 0xFF282D3B;
    private static final int COLOR_CARD_BORDER = 0xFF343A4A;
    private static final int COLOR_TAB_ACTIVE_EPIC = 0xFF3A2F1B;
    private static final int COLOR_TAB_ACTIVE_LEGEND = 0xFF2E1E3B;
    private static final int COLOR_TAB_INACTIVE = 0xFF191C24;

    private int activeTab = 0; // 0 = Epic (10), 1 = Legendary (9)
    private int panelX;
    private int panelY;

    public BossAtlasScreen() {
        super(Component.literal("La Bàn Chinh Phục Boss"));
    }

    @Override
    protected void init() {
        this.panelX = (this.width - PANEL_W) / 2;
        this.panelY = (this.height - PANEL_H) / 2;

        // Tab buttons
        int tabW = 148;
        int tabY = this.panelY + 34;
        this.addRenderableWidget(new TabButton(this.panelX + 16, tabY, tabW, 20, "Boss Sử Thi (10)", 0));
        this.addRenderableWidget(new TabButton(this.panelX + 170, tabY, tabW, 20, "Boss Huyền Thoại (9)", 1));

        // Close button
        this.addRenderableWidget(
                Button.builder(Component.literal("Đóng"), b -> this.onClose())
                        .bounds(this.panelX + PANEL_W - 64, this.panelY + 10, 48, 18)
                        .build()
        );

        // 2-column grid of boss locate cards
        List<BossCatalog.Entry> entries = activeTab == 0 ? BossCatalog.EPIC_BOSSES : BossCatalog.LEGEND_BOSSES;
        int cardW = 184;
        int cardH = 26;
        int gapX = 8;
        int gapY = 6;
        int startX = this.panelX + 16;
        int startY = this.panelY + 62;

        for (int i = 0; i < entries.size(); i++) {
            BossCatalog.Entry entry = entries.get(i);
            int col = i % 2;
            int row = i / 2;
            int x = startX + col * (cardW + gapX);
            int y = startY + row * (cardH + gapY);
            this.addRenderableWidget(new BossCardButton(x, y, cardW, cardH, entry));
        }
    }

    private void switchTab(int tab) {
        if (this.activeTab == tab) return;
        this.activeTab = tab;
        this.rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gg);

        int accent = activeTab == 0 ? COLOR_BORDER_EPIC : COLOR_BORDER_LEGEND;

        // Outer shadow & dark obsidian panel
        gg.fill(panelX - 2, panelY - 2, panelX + PANEL_W + 2, panelY + PANEL_H + 2, 0x88000000);
        gg.fill(panelX, panelY, panelX + PANEL_W, panelY + PANEL_H, COLOR_BG);
        drawBorder(gg, panelX, panelY, PANEL_W, PANEL_H, accent);

        // Header bar accent & divider
        gg.fill(panelX + 1, panelY + 1, panelX + PANEL_W - 1, panelY + 3, accent);
        gg.fill(panelX + 12, panelY + 29, panelX + PANEL_W - 12, panelY + 30, COLOR_HEADER_LINE);

        // Title
        gg.drawString(this.font, "✦ La Bàn Chinh Phục Boss", panelX + 16, panelY + 14, accent, true);

        // Footer hint
        String footer = "Bấm vào bất kỳ Boss nào để dò tọa độ gần nhất ở Overworld (không tiêu hao).";
        int fw = this.font.width(footer);
        gg.drawString(this.font, footer, panelX + (PANEL_W - fw) / 2, panelY + PANEL_H - 14, 0xFF8C94A8, false);

        super.render(gg, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static void drawBorder(GuiGraphics gg, int x, int y, int w, int h, int color) {
        gg.fill(x, y, x + w, y + 1, color);
        gg.fill(x, y + h - 1, x + w, y + h, color);
        gg.fill(x, y, x + 1, y + h, color);
        gg.fill(x + w - 1, y, x + w, y + h, color);
    }

    private class TabButton extends Button {
        private final int tabIndex;
        private final String label;

        TabButton(int x, int y, int w, int h, String label, int tabIndex) {
            super(x, y, w, h, Component.literal(label), b -> switchTab(tabIndex), DEFAULT_NARRATION);
            this.tabIndex = tabIndex;
            this.label = label;
        }

        @Override
        protected void renderWidget(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            boolean active = (activeTab == tabIndex);
            int bg = active ? (tabIndex == 0 ? COLOR_TAB_ACTIVE_EPIC : COLOR_TAB_ACTIVE_LEGEND) : COLOR_TAB_INACTIVE;
            int border = active
                    ? (tabIndex == 0 ? COLOR_BORDER_EPIC : COLOR_BORDER_LEGEND)
                    : (this.isHovered ? 0xFF555E75 : COLOR_CARD_BORDER);
            int textColor = active ? 0xFFFFFFFF : (this.isHovered ? 0xFFDDE2EE : 0xFF9AA3B5);

            gg.fill(getX(), getY(), getX() + width, getY() + height, bg);
            drawBorder(gg, getX(), getY(), width, height, border);
            int tw = font.width(label);
            gg.drawString(font, label, getX() + (width - tw) / 2, getY() + (height - 8) / 2, textColor, active);
        }
    }

    private class BossCardButton extends Button {
        private final BossCatalog.Entry entry;

        BossCardButton(int x, int y, int w, int h, BossCatalog.Entry entry) {
            super(x, y, w, h, Component.literal(entry.displayName()), b -> {
                BossCompassMod.CHANNEL.sendToServer(new LocateBossPacket(entry.structureId()));
                onClose();
            }, DEFAULT_NARRATION);
            this.entry = entry;
        }

        @Override
        protected void renderWidget(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            int accent = entry.legendary() ? COLOR_BORDER_LEGEND : COLOR_BORDER_EPIC;
            int bg = this.isHovered ? COLOR_CARD_HOVER : COLOR_CARD_BG;
            int border = this.isHovered ? accent : COLOR_CARD_BORDER;

            gg.fill(getX(), getY(), getX() + width, getY() + height, bg);
            drawBorder(gg, getX(), getY(), width, height, border);
            // Left color accent bar
            gg.fill(getX() + 1, getY() + 1, getX() + 4, getY() + height - 1, accent);

            gg.drawString(font, entry.displayName(), getX() + 9, getY() + 5, 0xFFF2F4FA, false);
            gg.drawString(font, entry.subtitle(), getX() + 9, getY() + 15, 0xFF8D96AA, false);

            String tag = this.isHovered ? "Dò ›" : "›";
            int tw = font.width(tag);
            gg.drawString(font, tag, getX() + width - tw - 7, getY() + 9, this.isHovered ? accent : 0xFF636B7E, false);
        }
    }
}
