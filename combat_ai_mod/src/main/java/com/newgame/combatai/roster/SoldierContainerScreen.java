package com.newgame.combatai.roster;

import com.newgame.combatai.squad.SquadNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Inner Soldier detail & filtered consumable chest screen (Image-2 inspired vanilla panel).
 * Shows live 3D soldier preview, locked gear slots, 4 upgrade buttons with color-coded
 * cost hover tooltips, 9 Bigger-Stacks consumable slots (Food/Drink/Splash), and player inventory.
 */
public class SoldierContainerScreen extends AbstractContainerScreen<SoldierContainerMenu> {
    private final Inventory playerInv;
    private EditBox renameBox;
    private Button btnArmor, btnWeapon, btnProt, btnSharp;

    public SoldierContainerScreen(SoldierContainerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.playerInv = inv;
        this.imageWidth = 190;
        this.imageHeight = 216;
        this.inventoryLabelX = 14;
        this.inventoryLabelY = 122;
    }

    private void sendAction(String action, String param) {
        SquadNetwork.CHANNEL.sendToServer(new SquadNetwork.C2SRosterAction(action, menu.soldierId, param));
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        // Top bar: Back, Rename EditBox + ✓, Role, Deploy/Recall
        this.addRenderableWidget(Button.builder(Component.literal("←"), b ->
                sendAction("BACK_TO_ROSTER", "")).bounds(x + 6, y + 6, 18, 16).build());

        renameBox = new EditBox(this.font, x + 26, y + 6, 70, 16, Component.literal("Tên"));
        renameBox.setMaxLength(24);
        renameBox.setValue(menu.name);
        this.addRenderableWidget(renameBox);

        this.addRenderableWidget(Button.builder(Component.literal("✓"), b ->
                sendAction("RENAME", renameBox.getValue())).bounds(x + 98, y + 6, 16, 16).build());

        boolean isFl = "FRONTLINE".equals(menu.role);
        this.addRenderableWidget(Button.builder(Component.literal(isFl ? "§dTT" : "§bHV"), b ->
                sendAction("SET_ROLE", isFl ? "BODYGUARD" : "FRONTLINE")).bounds(x + 116, y + 6, 26, 16).build());

        boolean active = "ACTIVE".equals(menu.state);
        String stLabel = "DEAD_CD".equals(menu.state) ? ("§c" + menu.reviveSecLeft + "s") : (active ? "§eTắt" : "§aGọi");
        this.addRenderableWidget(Button.builder(Component.literal(stLabel), b ->
                sendAction(active ? "RECALL" : "DEPLOY", "")).bounds(x + 144, y + 6, 40, 16).build());

        // 4 compact upgrade buttons on the right of the hero box (rich hover tooltips!)
        btnArmor = this.addRenderableWidget(Button.builder(Component.literal("Giáp ↑"), b ->
                sendAction("UPGRADE", "armor")).bounds(x + 126, y + 26, 58, 14).build());
        btnWeapon = this.addRenderableWidget(Button.builder(Component.literal("Kiếm ↑"), b ->
                sendAction("UPGRADE", "weapon")).bounds(x + 126, y + 41, 58, 14).build());
        btnProt = this.addRenderableWidget(Button.builder(Component.literal("Prot ↑"), b ->
                sendAction("UPGRADE", "prot")).bounds(x + 126, y + 56, 58, 14).build());
        btnSharp = this.addRenderableWidget(Button.builder(Component.literal("Sharp ↑"), b ->
                sendAction("UPGRADE", "sharp")).bounds(x + 126, y + 71, 58, 14).build());
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // Crisp vanilla light-gray raised panel (Image-2 aesthetic)
        drawRaisedPanel(gg, x, y, imageWidth, imageHeight);

        // Black 3D entity preview box
        int boxX = x + 50, boxY = y + 26, boxW = 50, boxH = 58;
        gg.fill(boxX - 1, boxY - 1, boxX + boxW + 1, boxY + boxH + 1, 0xFF373737);
        gg.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xFF000000);

        // Locked gear display slots (around 3D box)
        drawRecessedSlot(gg, x + 8, y + 46);   // Weapon
        drawRecessedSlot(gg, x + 29, y + 27);  // Helmet
        drawRecessedSlot(gg, x + 29, y + 65);  // Chestplate
        drawRecessedSlot(gg, x + 104, y + 27); // Leggings
        drawRecessedSlot(gg, x + 104, y + 65); // Boots

        // Render actual upgraded enchanted gear icons inside locked slots
        var armor = SquadRosterManager.findArmor(menu.armorTier);
        var wpn = SquadRosterManager.findWeapon(menu.weaponTier);
        if (wpn != null) renderGearIcon(gg, wpn.item, x + 9, y + 47, menu.sharpLevel, true);
        if (armor != null) {
            renderGearIcon(gg, armor.helmet, x + 30, y + 28, menu.protLevel, false);
            renderGearIcon(gg, armor.chestplate, x + 30, y + 66, menu.protLevel, false);
            renderGearIcon(gg, armor.leggings, x + 105, y + 28, menu.protLevel, false);
            renderGearIcon(gg, armor.boots, x + 105, y + 66, menu.protLevel, false);
        }

        // Render live 3D soldier model following cursor
        if (this.minecraft != null && this.minecraft.level != null && menu.entityId >= 0) {
            Entity ent = this.minecraft.level.getEntity(menu.entityId);
            if (ent instanceof LivingEntity living) {
                InventoryScreen.renderEntityInInventoryFollowsMouse(
                        gg, boxX + boxW / 2, boxY + boxH - 5, 24,
                        (float) (boxX + boxW / 2) - mouseX,
                        (float) (boxY + 20) - mouseY, living);
            }
        } else {
            gg.drawCenteredString(this.font, "§7Đã thu", boxX + boxW / 2, boxY + 25, 0xAAAAAA);
        }

        // Consumable chest slot backgrounds (3 groups: Food | Drink | Splash)
        for (int i = 0; i < 3; i++) {
            drawRecessedSlot(gg, x + 7 + i * 18, y + 103);
            drawRecessedSlot(gg, x + 67 + i * 18, y + 103);
            drawRecessedSlot(gg, x + 127 + i * 18, y + 103);
        }

        // Player inventory (3x9) + hotbar (1x9)
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                drawRecessedSlot(gg, x + 13 + c * 18, y + 131 + r * 18);
            }
        }
        for (int c = 0; c < 9; c++) {
            drawRecessedSlot(gg, x + 13 + c * 18, y + 189);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        // Group labels above the 3 consumable chest sections
        gg.drawString(this.font, "§2Đồ Ăn", 8, 93, 0x333333, false);
        gg.drawString(this.font, "§3Thuốc Uống", 68, 93, 0x333333, false);
        gg.drawString(this.font, "§5Ném", 128, 93, 0x333333, false);
        gg.drawString(this.font, String.format("HP %.0f/%.0f", menu.hp, menu.maxHp), 50, 86, 0x222222, false);
        gg.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0x404040, false);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gg);
        super.render(gg, mouseX, mouseY, partialTick);
        this.renderTooltip(gg, mouseX, mouseY);

        // Live color-coded cost hover tooltips for the 4 upgrade buttons
        if (btnArmor != null && btnArmor.isHovered()) {
            gg.renderComponentTooltip(this.font, buildArmorTooltip(), mouseX, mouseY);
        } else if (btnWeapon != null && btnWeapon.isHovered()) {
            gg.renderComponentTooltip(this.font, buildWeaponTooltip(), mouseX, mouseY);
        } else if (btnProt != null && btnProt.isHovered()) {
            gg.renderComponentTooltip(this.font, buildEnchantTooltip("Protection", menu.protLevel,
                    SquadConfigLoader.UPGRADES.protectionLevels), mouseX, mouseY);
        } else if (btnSharp != null && btnSharp.isHovered()) {
            gg.renderComponentTooltip(this.font, buildEnchantTooltip("Sharpness", menu.sharpLevel,
                    SquadConfigLoader.UPGRADES.sharpnessLevels), mouseX, mouseY);
        } else if (this.hoveredSlot != null && this.hoveredSlot.hasItem() && this.hoveredSlot.index < SoldierContainerMenu.CHEST_SIZE) {
            ItemStack st = this.hoveredSlot.getItem();
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(st.getItem());
            if (key != null) {
                var cfg = SquadConfigLoader.findConsumable(key.toString());
                if (cfg != null) {
                    List<Component> lines = new ArrayList<>();
                    lines.add(st.getHoverName());
                    lines.add(Component.literal(String.format("§aHồi máu: +%.0f HP", cfg.healAmount)));
                    lines.add(Component.literal("§7Số lượng: " + st.getCount()));
                    gg.renderComponentTooltip(this.font, lines, mouseX, mouseY);
                }
            }
        }
    }

    private List<Component> buildArmorTooltip() {
        List<Component> out = new ArrayList<>();
        var cur = SquadRosterManager.findArmor(menu.armorTier);
        var next = SquadRosterManager.findArmor(menu.armorTier + 1);
        out.add(Component.literal("§6Nâng Cấp Giáp"));
        if (next == null) {
            out.add(Component.literal("§eĐã đạt cấp tối đa (" + (cur != null ? cur.name : "Max") + ")"));
            return out;
        }
        out.add(Component.literal("§f" + (cur != null ? cur.name : "?") + " → §a" + next.name + " (+" + (int) next.bonusMaxHp + " MaxHP)"));
        appendCostLines(out, next.costItems, next.costXpLevels);
        return out;
    }

    private List<Component> buildWeaponTooltip() {
        List<Component> out = new ArrayList<>();
        var cur = SquadRosterManager.findWeapon(menu.weaponTier);
        var next = SquadRosterManager.findWeapon(menu.weaponTier + 1);
        out.add(Component.literal("§6Nâng Cấp Kiếm"));
        if (next == null) {
            out.add(Component.literal("§eĐã đạt cấp tối đa (" + (cur != null ? cur.name : "Max") + ")"));
            return out;
        }
        out.add(Component.literal(String.format("§f%s → §a%s (+%.1f DMG)",
                cur != null ? cur.name : "?", next.name, next.bonusDamage)));
        appendCostLines(out, next.costItems, next.costXpLevels);
        return out;
    }

    private List<Component> buildEnchantTooltip(String label, int curLvl, List<SquadConfigLoader.EnchantStep> steps) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal("§bNâng Cấp " + label));
        var next = SquadRosterManager.findEnchant(steps, curLvl + 1);
        if (next == null) {
            out.add(Component.literal("§eĐã đạt cấp tối đa (" + curLvl + ")"));
            return out;
        }
        out.add(Component.literal("§fCấp " + curLvl + " → §aCấp " + next.level));
        appendCostLines(out, next.costItems, next.costXpLevels);
        return out;
    }

    private void appendCostLines(List<Component> out, Map<String, Integer> items, int xpLevels) {
        int myXp = playerInv.player.experienceLevel;
        out.add(Component.literal((myXp >= xpLevels ? "§a" : "§c") + "• XP: " + myXp + "/" + xpLevels + " cấp"));
        for (Map.Entry<String, Integer> req : items.entrySet()) {
            Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation(req.getKey()));
            if (it == null) continue;
            int have = 0;
            for (int i = 0; i < playerInv.getContainerSize(); i++) {
                ItemStack st = playerInv.getItem(i);
                if (st.is(it)) have += st.getCount();
            }
            String color = have >= req.getValue() ? "§a" : "§c";
            out.add(Component.literal(color + "• " + it.getDescription().getString() + ": " + have + "/" + req.getValue()));
        }
    }

    private void renderGearIcon(GuiGraphics gg, String itemId, int x, int y, int enchLvl, boolean isWeapon) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (item == null) return;
        ItemStack st = new ItemStack(item);
        if (enchLvl > 0) st.enchant(isWeapon ? Enchantments.SHARPNESS : Enchantments.ALL_DAMAGE_PROTECTION, enchLvl);
        gg.renderItem(st, x, y);
    }

    private static void drawRaisedPanel(GuiGraphics gg, int x, int y, int w, int h) {
        gg.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        gg.fill(x, y, x + w, y + h, 0xFFC6C6C6);
        gg.fill(x, y, x + w - 1, y + 2, 0xFFFFFFFF);
        gg.fill(x, y, x + 2, y + h - 1, 0xFFFFFFFF);
        gg.fill(x + 1, y + h - 2, x + w, y + h, 0xFF555555);
        gg.fill(x + w - 2, y + 1, x + w, y + h, 0xFF555555);
    }

    private static void drawRecessedSlot(GuiGraphics gg, int x, int y) {
        gg.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        gg.fill(x, y, x + 17, y + 1, 0xFF373737);
        gg.fill(x, y, x + 1, y + 17, 0xFF373737);
        gg.fill(x + 1, y + 17, x + 18, y + 18, 0xFFFFFFFF);
        gg.fill(x + 17, y + 1, x + 18, y + 18, 0xFFFFFFFF);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (renameBox != null && renameBox.isFocused()) {
            if (keyCode == 256) { renameBox.setFocused(false); return true; }
            return renameBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
