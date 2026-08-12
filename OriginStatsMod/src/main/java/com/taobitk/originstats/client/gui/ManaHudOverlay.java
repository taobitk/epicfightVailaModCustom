package com.taobitk.originstats.client.gui;

import com.taobitk.originstats.client.KeyBindings;
import com.taobitk.originstats.network.SyncManaPacket;
import com.taobitk.originstats.network.SyncStatsPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

public class ManaHudOverlay {
    public static final IGuiOverlay HUD_MANA = ManaHudOverlay::renderOverlay;

    private static ResourceLocation getSkillIcon(String skillId) {
        if ("fire".equalsIgnoreCase(skillId))
            return new ResourceLocation("originstats", "textures/mob_effect/magic_fire_dot.png");
        if ("frost".equalsIgnoreCase(skillId))
            return new ResourceLocation("originstats", "textures/mob_effect/magic_frost_dot.png");
        if ("truedmg".equalsIgnoreCase(skillId))
            return new ResourceLocation("originstats", "textures/mob_effect/magic_truedmg_dot.png");
        if ("steal".equalsIgnoreCase(skillId))
            return new ResourceLocation("originstats", "textures/mob_effect/magic_steal_dot.png");
        return null;
    }

    private static String getSkillName(String skillId) {
        if ("fire".equalsIgnoreCase(skillId)) return "Lửa";
        if ("frost".equalsIgnoreCase(skillId)) return "Băng";
        if ("truedmg".equalsIgnoreCase(skillId)) return "Chuẩn";
        if ("steal".equalsIgnoreCase(skillId)) return "Tước Đoạt";
        return "Trống";
    }

    private static void renderOverlay(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) return;

        String originClass = SyncStatsPacket.ClientStatsCache.getOriginClass();
        String evolvedClass = SyncStatsPacket.ClientStatsCache.getEvolvedClass();

        boolean isArcher = "tier2_elemental_archer".equalsIgnoreCase(evolvedClass);
        boolean isAssassin = "tier2_magic_assassin".equalsIgnoreCase(evolvedClass);
        boolean isHighLord = "tier2_high_lord".equalsIgnoreCase(evolvedClass);
        boolean isSummoner = "tier2_summoner_lord".equalsIgnoreCase(evolvedClass);
        boolean isLord = "lord".equalsIgnoreCase(originClass) || isHighLord || isSummoner;
        boolean isMage = "magic_user".equalsIgnoreCase(originClass) || isArcher || isAssassin;

        if (!isMage && !isLord) {
            return;
        }

        // --- 1. RENDER THANH MANA ---
        float currentMana = SyncManaPacket.ClientManaCache.getCurrentMana();
        float maxMana = SyncManaPacket.ClientManaCache.getMaxMana();

        int x = width / 2 - 91;
        int y = height - 68; // Đẩy lên cao để không bị chèn vào thanh Giáp & Máu

        int barWidth = 182;
        int barHeight = 5;

        // Mana Bar Background
        graphics.fill(x, y, x + barWidth, y + barHeight, 0xAA000000);

        // Fill Progress Mana (Xanh Dương Lơ / Cyan)
        float pct = Math.max(0.0f, Math.min(1.0f, currentMana / maxMana));
        int filledWidth = (int) (barWidth * pct);
        graphics.fill(x, y, x + filledWidth, y + barHeight, 0xFF00AAFF);

        // Outline Border
        graphics.renderOutline(x - 1, y - 1, barWidth + 2, barHeight + 2, 0xFF0088CC);

        // Text Hiển Thị Số Mana
        String text = (int) currentMana + " / " + (int) maxMana + " MANA";
        graphics.drawString(mc.font, text, x + (barWidth - mc.font.width(text)) / 2, y - 9, 0xFF00E5FF, true);

        // --- 2. RENDER HUD SLOTS PHÍM ĐỘNG BÊN TRÁI MÀN HÌNH ---
        int hudX = 10;
        int hudY = height - 44;

        if (isAssassin) {
            String active1 = SyncStatsPacket.ClientStatsCache.getActiveSkill1();
            String active2 = SyncStatsPacket.ClientStatsCache.getActiveSkill2();

            String key1 = KeyBindings.MAGIC_SKILL_1_KEY.getTranslatedKeyMessage().getString().toUpperCase();
            String key2 = KeyBindings.MAGIC_SKILL_2_KEY.getTranslatedKeyMessage().getString().toUpperCase();

            // Render Frame Slot 1
            renderSkillSlotHud(graphics, mc, hudX, hudY, key1, active1);
            // Render Frame Slot 2
            renderSkillSlotHud(graphics, mc, hudX + 40, hudY, key2, active2);
        } else if (isHighLord) {
            String key1 = KeyBindings.MAGIC_SKILL_1_KEY.getTranslatedKeyMessage().getString().toUpperCase();
            String key2 = KeyBindings.MAGIC_SKILL_2_KEY.getTranslatedKeyMessage().getString().toUpperCase();

            renderCustomSkillSlotHud(graphics, mc, hudX, hudY, key1, "Hồi HP", 0xFF55FF55);
            renderCustomSkillSlotHud(graphics, mc, hudX + 50, hudY, key2, "Buff ATK", 0xFFFF5555);
        } else if (isSummoner) {
            String key1 = KeyBindings.MAGIC_SKILL_1_KEY.getTranslatedKeyMessage().getString().toUpperCase();

            renderCustomSkillSlotHud(graphics, mc, hudX, hudY, key1, "Triệu Hồi", 0xFFCC66FF);
        }
    }

    private static void renderSkillSlotHud(GuiGraphics graphics, Minecraft mc, int x, int y, String key, String skillId) {
        int w = 36;
        int h = 36;

        // Khung đen bóng viền xám
        graphics.fill(x, y, x + w, y + h, 0xDD111111);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF222222);
        graphics.renderOutline(x, y, w, h, 0xFF555555);

        // Badge phím tùy chỉnh màu vàng ở góc trên
        int keyStrWidth = mc.font.width(key);
        int badgeW = Math.max(12, keyStrWidth + 4);
        graphics.fill(x + 2, y + 2, x + 2 + badgeW, y + 12, 0xFFFFAA00);
        graphics.drawString(mc.font, key, x + 4, y + 3, 0xFF000000, false);

        // Icon Kỹ Năng
        ResourceLocation icon = getSkillIcon(skillId);
        if (icon != null) {
            graphics.blit(icon, x + 9, y + 11, 0, 0, 18, 18, 18, 18);
        } else {
            graphics.drawCenteredString(mc.font, "X", x + w / 2, y + 13, 0x888888);
        }

        // Tên kỹ năng ngắn phía dưới
        String name = getSkillName(skillId);
        graphics.drawCenteredString(mc.font, "§f" + name, x + w / 2, y + h - 8, 0xDDDDDD);
    }

    private static void renderCustomSkillSlotHud(GuiGraphics graphics, Minecraft mc, int x, int y, String key, String label, int color) {
        int w = 46;
        int h = 36;

        graphics.fill(x, y, x + w, y + h, 0xDD111111);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF222222);
        graphics.renderOutline(x, y, w, h, 0xFF555555);

        int keyStrWidth = mc.font.width(key);
        int badgeW = Math.max(12, keyStrWidth + 4);
        graphics.fill(x + 2, y + 2, x + 2 + badgeW, y + 12, 0xFFFFAA00);
        graphics.drawString(mc.font, key, x + 4, y + 3, 0xFF000000, false);

        graphics.drawCenteredString(mc.font, label, x + w / 2, y + 18, color);
    }
}
