package com.taobitk.shield.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.fml.ModList;

public class ShieldHUDOverlay {
    public static final IGuiOverlay HUD_SHIELD = (gui, graphics, partialTick, width, height) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;

        Player player = mc.player;
        if (player == null || player.isSpectator()) return;

        double max = ClientShieldData.maxShield;
        if (max <= 0.0) return;

        double current = ClientShieldData.currentShield;
        if (current <= 0.0) return;

        // Tính toán độ cao Y-offset linh hoạt theo các thanh của Classic Bars
        int yOffset = 10; // Mặc định thanh Thức Ăn (Food bar) +10

        // 1. Thanh Độ Bền Giáp (Armor Toughness Bar)
        if (player.getAttributeValue(Attributes.ARMOR_TOUGHNESS) > 0) {
            yOffset += 10;
        }

        // 2. Thanh Thể Lực Parcool (Stamina Bar)
        if (ModList.get().isLoaded("parcool")) {
            yOffset += 10;
        }

        // 3. Thanh Thở Dưới Nước (Air Bar)
        if (player.getAirSupply() < player.getMaxAirSupply()) {
            yOffset += 10;
        }

        // Vị trí căn chỉnh tay phải (Classic Bars Right Side Alignment)
        int x = (width / 2) + 10;
        int y = height - 39 - yOffset;

        // --- RENDER VẼ THANH GIÁP ẢO (MÀU XANH DƯƠNG NEON 3D) ---
        // 1. Viền đen
        graphics.fill(x, y, x + 81, y + 9, 0xFF000000);
        // 2. Nền xám đậm
        graphics.fill(x + 1, y + 1, x + 80, y + 8, 0xFF141414);

        double ratio = Math.min(1.0, Math.max(0.0, current / max));
        int fillWidth = (int) Math.round(78.0 * ratio);

        if (fillWidth > 0) {
            // Thanh màu xanh neon
            graphics.fill(x + 1, y + 1, x + 1 + fillWidth, y + 8, 0xFF0099FF);
            // Vệt sáng 3D phía trên
            graphics.fill(x + 1, y + 1, x + 1 + fillWidth, y + 3, 0xFF4DBCFF);
        }

        // 3. Hiển thị chữ số giáp
        String text = Math.round(current) + "/" + Math.round(max);
        graphics.drawString(mc.font, text, x + 85, y + 1, 0xFF00E6FF, true);
    };
}
