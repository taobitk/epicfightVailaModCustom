package com.newgame.combatai.roster;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.newgame.combatai.squad.SquadNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.lang.reflect.Field;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Spacious Soldier detail & filtered consumable chest screen (256x230).
 * Uses clean item icons + rich hover tooltips instead of cramped text labels.
 */
public class SoldierContainerScreen extends AbstractContainerScreen<SoldierContainerMenu> {
    private static final ItemStack ICON_FOOD = new ItemStack(Items.COOKED_BEEF);
    private static final ItemStack ICON_DRINK = new ItemStack(Items.POTION);
    private static final ItemStack ICON_SPLASH = new ItemStack(Items.SPLASH_POTION);
    private static final ItemStack ICON_ARMOR = new ItemStack(Items.IRON_CHESTPLATE);
    private static final ItemStack ICON_WEAPON = new ItemStack(Items.IRON_SWORD);
    private static final ItemStack ICON_ENCHANT = new ItemStack(Items.ENCHANTED_BOOK);
    private static boolean renderingPreview = false;
    private static Field epicFightComputeShaderField = null;
    private static boolean epicFightComputeShaderLookedUp = false;

    private static Field getEpicFightComputeShaderField() {
        if (!epicFightComputeShaderLookedUp) {
            epicFightComputeShaderLookedUp = true;
            try {
                Class<?> cfg = Class.forName("yesman.epicfight.config.ClientConfig");
                epicFightComputeShaderField = cfg.getField("activateComputeShader");
            } catch (Throwable ignored) {}
        }
        return epicFightComputeShaderField;
    }

    @Mod.EventBusSubscriber(value = Dist.CLIENT)
    public static class PreviewEvents {
        @SubscribeEvent
        public static void onRenderNameTag(RenderNameTagEvent event) {
            if (renderingPreview) {
                event.setResult(Event.Result.DENY);
            }
        }
    }

    private final Inventory playerInv;
    private EditBox renameBox;
    private Button btnRole, btnStyle, btnScope, btnArmor, btnWeapon, btnProt, btnSharp, btnMaxHp, btnS2Parry;
    private Button btnS3Unlock, btnS3Step, btnS3Parry, btnS3Speed;
    private Button btnSkinPrev, btnSkinNext;

    public SoldierContainerScreen(SoldierContainerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.playerInv = inv;
        this.imageWidth = 256;
        this.imageHeight = 230;
        this.inventoryLabelX = 47;
        this.inventoryLabelY = 138;
    }

    private void sendAction(String action, String param) {
        SquadNetwork.CHANNEL.sendToServer(new SquadNetwork.C2SRosterAction(action, menu.soldierId, param));
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        // Top bar (generous spacing across 256px)
        this.addRenderableWidget(Button.builder(Component.literal("←"), b ->
                sendAction("BACK_TO_ROSTER", "")).bounds(x + 8, y + 8, 18, 18).build());

        renameBox = new EditBox(this.font, x + 30, y + 8, 100, 18, Component.literal("Tên"));
        renameBox.setMaxLength(24);
        renameBox.setValue(menu.name);
        this.addRenderableWidget(renameBox);

        this.addRenderableWidget(Button.builder(Component.literal("✓"), b ->
                sendAction("RENAME", renameBox.getValue())).bounds(x + 134, y + 8, 18, 18).build());

        boolean isFl = "FRONTLINE".equals(menu.role);
        btnRole = this.addRenderableWidget(Button.builder(Component.literal(isFl ? "§dTT" : "§bHV"), b ->
                sendAction("SET_ROLE", isFl ? "BODYGUARD" : "FRONTLINE")).bounds(x + 156, y + 8, 40, 18).build());

        boolean active = "ACTIVE".equals(menu.state);
        String stLabel = "DEAD_CD".equals(menu.state) ? ("§c" + menu.reviveSecLeft + "s") : (active ? "§eTắt" : "§aGọi");
        this.addRenderableWidget(Button.builder(Component.literal(stLabel), b ->
                sendAction(active ? "RECALL" : "DEPLOY", "")).bounds(x + 200, y + 8, 48, 18).build());

        // Skin cycle buttons flanking the HP label directly below the 3D preview box
        btnSkinPrev = this.addRenderableWidget(Button.builder(Component.literal("◀"), b ->
                sendAction("CYCLE_SKIN", "-1")).bounds(x + 31, y + 96, 18, 13).build());
        btnSkinNext = this.addRenderableWidget(Button.builder(Component.literal("▶"), b ->
                sendAction("CYCLE_SKIN", "1")).bounds(x + 113, y + 96, 18, 13).build());
        btnSkinPrev.active = menu.skinCount > 0;
        btnSkinNext.active = menu.skinCount > 0;

        // Right column row 1: Style toggle (hidden unless /squad testswap on) + TargetScope toggle
        boolean isStyle02 = menu.isStyle02();
        boolean isStyle03 = menu.isStyle03();
        if (menu.testSwapAllowed) {
            String styleLabel = isStyle03 ? "§e03 ⇄" : (isStyle02 ? "§602 ⇄" : "§701 ⇄");
            String nextStyle = isStyle03 ? "STYLE_01" : (isStyle02 ? "STYLE_03" : "STYLE_02");
            btnStyle = this.addRenderableWidget(Button.builder(Component.literal(styleLabel), b ->
                    sendAction("SET_STYLE", nextStyle)).bounds(x + 144, y + 34, 49, 18).build());
            String scope = menu.targetScope != null ? menu.targetScope : "HOSTILES_ONLY";
            String scopeLabel = switch (scope) {
                case "ALL" -> "§cTất cả";
                case "DEFENSIVE" -> "§bThủ";
                default -> "§aQuái";
            };
            String nextScope = switch (scope) {
                case "HOSTILES_ONLY" -> "DEFENSIVE";
                case "DEFENSIVE" -> "ALL";
                default -> "HOSTILES_ONLY";
            };
            btnScope = this.addRenderableWidget(Button.builder(Component.literal(scopeLabel), b ->
                    sendAction("SET_SCOPE", nextScope)).bounds(x + 197, y + 34, 49, 18).build());
        } else {
            btnStyle = null;
            String scope = menu.targetScope != null ? menu.targetScope : "HOSTILES_ONLY";
            String scopeLabel = switch (scope) {
                case "ALL" -> "§cMục tiêu: Tất cả";
                case "DEFENSIVE" -> "§bMục tiêu: Thủ";
                default -> "§aMục tiêu: Quái";
            };
            String nextScope = switch (scope) {
                case "HOSTILES_ONLY" -> "DEFENSIVE";
                case "DEFENSIVE" -> "ALL";
                default -> "HOSTILES_ONLY";
            };
            btnScope = this.addRenderableWidget(Button.builder(Component.literal(scopeLabel), b ->
                    sendAction("SET_SCOPE", nextScope)).bounds(x + 144, y + 34, 102, 18).build());
        }

        // Right column upgrades:
        //   S1 / S2: 2x2 grid (Armor / Weapon / Prot / Sharp) + Max HP (+1/step)
        //   S3:      free 5-slot gear + Max HP (+1/step)
        OriginClassHelper.OriginClass effOc = resolveDisplayClass();
        if (effOc != OriginClassHelper.OriginClass.S3) {
            btnArmor = this.addRenderableWidget(Button.builder(Component.empty(), b ->
                    sendAction("UPGRADE", "armor")).bounds(x + 144, y + 54, 49, 18).build());
            btnWeapon = this.addRenderableWidget(Button.builder(Component.empty(), b ->
                    sendAction("UPGRADE", "weapon")).bounds(x + 197, y + 54, 49, 18).build());
            btnProt = this.addRenderableWidget(Button.builder(Component.empty(), b ->
                    sendAction("UPGRADE", "prot")).bounds(x + 144, y + 74, 49, 18).build());
            btnSharp = this.addRenderableWidget(Button.builder(Component.empty(), b ->
                    sendAction("UPGRADE", "sharp")).bounds(x + 197, y + 74, 49, 18).build());
            if (effOc == OriginClassHelper.OriginClass.S2) {
                btnMaxHp = this.addRenderableWidget(Button.builder(Component.literal("§c+1 HP"), b ->
                        sendAction("UPGRADE", "maxhp")).bounds(x + 144, y + 94, 49, 15).build());
                String s2ParryLbl = menu.s2ParryLv >= 2 ? "§bP:1.8s✓"
                        : String.format("§bP:%.1fs", OriginClassHelper.getS2NormalParryCd(menu.s2ParryLv) / 20.0f);
                btnS2Parry = this.addRenderableWidget(Button.builder(Component.literal(s2ParryLbl), b ->
                        sendAction("UPGRADE", "s2_parry")).bounds(x + 197, y + 94, 49, 15).build());
            } else {
                btnMaxHp = this.addRenderableWidget(Button.builder(Component.literal("§c+1 HP"), b ->
                        sendAction("UPGRADE", "maxhp")).bounds(x + 144, y + 94, 102, 15).build());
                btnS2Parry = null;
            }
            btnS3Unlock = null; btnS3Step = null; btnS3Parry = null; btnS3Speed = null;
        } else {
            btnArmor = null; btnWeapon = null; btnProt = null; btnSharp = null; btnS2Parry = null;
            btnS3Unlock = null;
            String stepLbl = menu.s3StepLv >= 1 ? "§dEnder✓" : "§aStep→Ender";
            String parryLbl = menu.s3ParryLv >= 3 ? "§bP:0.5s✓"
                    : String.format("§bP:%.1fs", OriginClassHelper.getS3PressuredParryCd(menu.s3ParryLv) / 20.0f);
            String spdLbl = menu.s3SpeedLv >= 3 ? "§e1.35×✓"
                    : String.format("§e%.2f×", OriginClassHelper.getS3AttackSpeed(menu.s3SpeedLv));
            btnS3Step = this.addRenderableWidget(Button.builder(Component.literal(stepLbl), b ->
                    sendAction("UPGRADE", "s3_step")).bounds(x + 144, y + 54, 49, 18).build());
            btnS3Parry = this.addRenderableWidget(Button.builder(Component.literal(parryLbl), b ->
                    sendAction("UPGRADE", "s3_parry")).bounds(x + 197, y + 54, 49, 18).build());
            btnS3Speed = this.addRenderableWidget(Button.builder(Component.literal(spdLbl), b ->
                    sendAction("UPGRADE", "s3_speed")).bounds(x + 144, y + 74, 49, 18).build());
            btnMaxHp = this.addRenderableWidget(Button.builder(Component.literal("§c+1 HP"), b ->
                    sendAction("UPGRADE", "maxhp")).bounds(x + 197, y + 74, 49, 18).build());
        }
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // Crisp spacious vanilla raised panel
        drawRaisedPanel(gg, x, y, imageWidth, imageHeight);

        // Subtle divider between Hero/Gear column and Action column
        gg.fill(x + 137, y + 32, x + 138, y + 106, 0xFF8B8B8B);
        gg.fill(x + 138, y + 32, x + 139, y + 106, 0xFFFFFFFF);

        // Subtle horizontal divider above consumables
        gg.fill(x + 8, y + 111, x + imageWidth - 8, y + 112, 0xFF8B8B8B);
        gg.fill(x + 8, y + 112, x + imageWidth - 8, y + 113, 0xFFFFFFFF);

        // Neutral slate gradient 3D entity preview box (keeps both dark and bright skins readable)
        int boxX = x + 54, boxY = y + 34, boxW = 56, boxH = 62;
        gg.fill(boxX - 1, boxY - 1, boxX + boxW + 1, boxY + boxH + 1, 0xFF373737);
        gg.fillGradient(boxX, boxY, boxX + boxW, boxY + boxH, 0xFF3A3F4A, 0xFF23262E);

        // Gear slots around 3D preview
        drawRecessedSlot(gg, x + 9, y + 57);   // Weapon
        drawRecessedSlot(gg, x + 31, y + 37);  // Helmet
        drawRecessedSlot(gg, x + 31, y + 77);  // Chestplate
        drawRecessedSlot(gg, x + 113, y + 37); // Leggings
        drawRecessedSlot(gg, x + 113, y + 77); // Boots

        // Render read-only upgraded enchanted gear icons for STYLE_01 and STYLE_02 (STYLE_03 uses live GearSlots)
        if (!menu.isStyle03()) {
            var armor = SquadRosterManager.findArmor(menu.armorTier);
            var wpn = SquadRosterManager.findWeapon(menu.weaponTier);
            if (wpn != null) {
                String wpnId = (menu.isStyle02() && wpn.itemStyle02 != null && !wpn.itemStyle02.isBlank())
                        ? wpn.itemStyle02 : wpn.item;
                renderGearIcon(gg, wpnId, x + 10, y + 58, menu.sharpLevel, true);
            }
            if (armor != null) {
                renderGearIcon(gg, armor.helmet, x + 32, y + 38, menu.protLevel, false);
                renderGearIcon(gg, armor.chestplate, x + 32, y + 78, menu.protLevel, false);
                renderGearIcon(gg, armor.leggings, x + 114, y + 38, menu.protLevel, false);
                renderGearIcon(gg, armor.boots, x + 114, y + 78, menu.protLevel, false);
            }
        }

        // Live 3D soldier preview following mouse (renders directly to bypass Epic Fight GUI lighting glitches)
        if (this.minecraft != null && this.minecraft.level != null && menu.entityId >= 0) {
            Entity ent = this.minecraft.level.getEntity(menu.entityId);
            if (ent instanceof LivingEntity living) {
                renderSoldierPreview(
                        gg, boxX + boxW / 2, boxY + boxH - 6, 26,
                        (float) (boxX + boxW / 2) - mouseX,
                        (float) (boxY + 22) - mouseY, living);
            }
        } else {
            gg.drawCenteredString(this.font, "§7Đã thu", boxX + boxW / 2, boxY + 27, 0xAAAAAA);
        }

        // Consumable icon headers + 3 slot groups evenly spaced across 256px
        gg.renderItem(ICON_FOOD, x + 9, y + 118);
        gg.renderItem(ICON_DRINK, x + 89, y + 118);
        gg.renderItem(ICON_SPLASH, x + 169, y + 118);
        for (int i = 0; i < 3; i++) {
            drawRecessedSlot(gg, x + 27 + i * 18, y + 117);
            drawRecessedSlot(gg, x + 107 + i * 18, y + 117);
            drawRecessedSlot(gg, x + 187 + i * 18, y + 117);
        }

        // Player inventory (3x9) + hotbar (1x9) centered at x + 46
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                drawRecessedSlot(gg, x + 46 + c * 18, y + 147 + r * 18);
            }
        }
        for (int c = 0; c < 9; c++) {
            drawRecessedSlot(gg, x + 46 + c * 18, y + 205);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawCenteredString(this.font, String.format("§c♥ §f%.0f/%.0f", menu.hp, menu.maxHp), 82, 99, 0xFFFFFF);
        if (menu.isStyle03()) {
            gg.drawString(this.font, "§8TNT✓ Hủy✓ · 5 ô đồ", 145, 97, 0x333333, false);
        }
        gg.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0x404040, false);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gg);
        super.render(gg, mouseX, mouseY, partialTick);

        // Draw crisp icons + compact tier numbers on top of the 2x2 S1/S2 upgrade buttons
        int x = this.leftPos;
        int y = this.topPos;
        drawArmorHideToggle(gg, x + 31, y + 56, (menu.armorHideMask & 1) != 0, mouseX, mouseY, "M");
        drawArmorHideToggle(gg, x + 31, y + 67, (menu.armorHideMask & 2) != 0, mouseX, mouseY, "A");
        drawArmorHideToggle(gg, x + 113, y + 56, (menu.armorHideMask & 4) != 0, mouseX, mouseY, "Q");
        drawArmorHideToggle(gg, x + 113, y + 67, (menu.armorHideMask & 8) != 0, mouseX, mouseY, "G");
        if (resolveDisplayClass() != OriginClassHelper.OriginClass.S3) {
            gg.renderItem(ICON_ARMOR, x + 146, y + 55);
            gg.drawString(this.font, "§fT" + menu.armorTier, x + 165, y + 59, 0xFFFFFF, true);
            gg.renderItem(ICON_WEAPON, x + 199, y + 55);
            gg.drawString(this.font, "§fT" + menu.weaponTier, x + 218, y + 59, 0xFFFFFF, true);
            gg.renderItem(ICON_ENCHANT, x + 146, y + 75);
            gg.drawString(this.font, "§bP" + menu.protLevel, x + 165, y + 79, 0xFFFFFF, true);
            gg.renderItem(ICON_ENCHANT, x + 199, y + 75);
            gg.drawString(this.font, "§eS" + menu.sharpLevel, x + 218, y + 79, 0xFFFFFF, true);
        }

        this.renderTooltip(gg, mouseX, mouseY);

        // Rich hover tooltips for icons & compact buttons
        if (btnRole != null && btnRole.isHovered()) {
            boolean isFl = "FRONTLINE".equals(menu.role);
            gg.renderComponentTooltip(this.font, List.of(
                    Component.literal(isFl ? "§dTiền Tuyến (TT)" : "§bHộ Vệ (HV)"),
                    Component.literal(isFl ? "§7Tầm rộng, chủ động săn quái" : "§7Theo sát bảo vệ bạn"),
                    Component.literal("§8Bấm để đổi vai")
            ), mouseX, mouseY);
        } else if (btnStyle != null && btnStyle.isHovered()) {
            String title = menu.isStyle03() ? "§eKiểu 03 (Độc Cô)" : (menu.isStyle02() ? "§6Kiểu 02 (Tinh Nhuệ)" : "§7Kiểu 01 (Quân Đoàn)");
            String desc = menu.isStyle03() ? "§725 HP, 5 ô đồ tự do; mở sẵn S3 → nâng Step/Parry/Tốc"
                    : (menu.isStyle02() ? "§7Tốc 1.25×, 30 HP +5 giáp, vũ khí cuối Uchigatana" : "§7Lao vào chém chuẩn zombie, nâng cấp 2x2");
            gg.renderComponentTooltip(this.font, List.of(
                    Component.literal(title),
                    Component.literal(desc),
                    Component.literal("§8Bấm để xoay vòng 01 → 02 → 03")
            ), mouseX, mouseY);
        } else if (btnScope != null && btnScope.isHovered()) {
            String sc = menu.targetScope != null ? menu.targetScope : "HOSTILES_ONLY";
            String t = switch (sc) {
                case "ALL" -> "§cMục tiêu: Tất cả";
                case "DEFENSIVE" -> "§bMục tiêu: Phòng thủ";
                default -> "§aMục tiêu: Chỉ quái";
            };
            String d = switch (sc) {
                case "ALL" -> "§7Đánh mọi mob (trừ chủ & đồng đội)";
                case "DEFENSIVE" -> "§7Chỉ đánh khi bị đánh / chủ ra đòn";
                default -> "§7Không đánh dân làng, thú, golem";
            };
            gg.renderComponentTooltip(this.font, List.of(
                    Component.literal(t),
                    Component.literal(d),
                    Component.literal("§8Bấm để đổi chế độ")
            ), mouseX, mouseY);
        } else if (btnArmor != null && btnArmor.isHovered()) {
            gg.renderComponentTooltip(this.font, buildArmorTooltip(), mouseX, mouseY);
        } else if (btnWeapon != null && btnWeapon.isHovered()) {
            gg.renderComponentTooltip(this.font, buildWeaponTooltip(), mouseX, mouseY);
        } else if (btnProt != null && btnProt.isHovered()) {
            gg.renderComponentTooltip(this.font, buildProtTooltip(), mouseX, mouseY);
        } else if (btnSharp != null && btnSharp.isHovered()) {
            gg.renderComponentTooltip(this.font, buildSharpTooltip(), mouseX, mouseY);
        } else if (btnS3Unlock != null && btnS3Unlock.isHovered()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("§eMở khóa Bộ Kỹ Năng Độc Cô (S3)"));
            tip.add(Component.literal("§7• Mặc định: Hủy đòn sau chém, né TNT (0 dame)"));
            tip.add(Component.literal("§7• Mở Step Back, Parry 1.4s, Tốc 1.00×"));
            var cost = OriginClassHelper.getS3UnlockCost();
            appendCostLines(tip, cost.items, cost.xpLevels);
            gg.renderComponentTooltip(this.font, tip, mouseX, mouseY);
        } else if (btnS3Step != null && btnS3Step.isHovered()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("§dNâng cấp Né Đòn"));
            var cost = OriginClassHelper.getS3StepCost(menu.s3StepLv + 1);
            if (cost == null) {
                tip.add(Component.literal("§eĐã mở khóa Ender Step (tối đa)"));
            } else {
                tip.add(Component.literal("§fstep_backward → §dEnder Step (blink ~4 block)"));
                appendCostLines(tip, cost.items, cost.xpLevels);
            }
            gg.renderComponentTooltip(this.font, tip, mouseX, mouseY);
        } else if (btnS3Parry != null && btnS3Parry.isHovered()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("§bNâng cấp Parry CD (khi bị ép)"));
            var cost = OriginClassHelper.getS3ParryCost(menu.s3ParryLv + 1);
            float cur = OriginClassHelper.getS3PressuredParryCd(menu.s3ParryLv) / 20.0f;
            if (cost == null) {
                tip.add(Component.literal("§eĐã tối đa (0.5s bị ép / 1.4s thường)"));
            } else {
                float nxt = OriginClassHelper.getS3PressuredParryCd(menu.s3ParryLv + 1) / 20.0f;
                tip.add(Component.literal(String.format("§f%.1fs → §a%.1fs §8(CD thường: 1.4s)", cur, nxt)));
                appendCostLines(tip, cost.items, cost.xpLevels);
            }
            gg.renderComponentTooltip(this.font, tip, mouseX, mouseY);
        } else if (btnS3Speed != null && btnS3Speed.isHovered()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("§eNâng cấp Tốc Độ Đánh"));
            var cost = OriginClassHelper.getS3SpeedCost(menu.s3SpeedLv + 1);
            float cur = OriginClassHelper.getS3AttackSpeed(menu.s3SpeedLv);
            if (cost == null) {
                tip.add(Component.literal("§eĐã tối đa (1.35×)"));
            } else {
                float nxt = OriginClassHelper.getS3AttackSpeed(menu.s3SpeedLv + 1);
                tip.add(Component.literal(String.format("§f%.2f× → §a%.2f×", cur, nxt)));
                appendCostLines(tip, cost.items, cost.xpLevels);
            }
            gg.renderComponentTooltip(this.font, tip, mouseX, mouseY);
        } else if (btnS2Parry != null && btnS2Parry.isHovered()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("§bNâng cấp Parry CD (Tinh Nhuệ)"));
            var cost = OriginClassHelper.getS2ParryCost(menu.s2ParryLv + 1);
            float curNorm = OriginClassHelper.getS2NormalParryCd(menu.s2ParryLv) / 20.0f;
            float curPres = OriginClassHelper.getS2PressuredParryCd(menu.s2ParryLv) / 20.0f;
            if (cost == null) {
                tip.add(Component.literal(String.format("§eĐã tối đa (%.1fs thường / %.1fs bị ép)", curNorm, curPres)));
            } else {
                float nxtNorm = OriginClassHelper.getS2NormalParryCd(menu.s2ParryLv + 1) / 20.0f;
                float nxtPres = OriginClassHelper.getS2PressuredParryCd(menu.s2ParryLv + 1) / 20.0f;
                tip.add(Component.literal(String.format("§fThường: %.1fs → §a%.1fs", curNorm, nxtNorm)));
                tip.add(Component.literal(String.format("§fBị ép:  %.1fs → §a%.1fs", curPres, nxtPres)));
                appendCostLines(tip, cost.items, cost.xpLevels);
            }
            gg.renderComponentTooltip(this.font, tip, mouseX, mouseY);
        } else if (btnMaxHp != null && btnMaxHp.isHovered()) {
            gg.renderComponentTooltip(this.font, buildMaxHpTooltip(), mouseX, mouseY);
        } else if (isOverToggle(mouseX, mouseY, x + 31, y + 56)) {
            renderArmorHideTooltip(gg, mouseX, mouseY, "Mũ", (menu.armorHideMask & 1) != 0);
        } else if (isOverToggle(mouseX, mouseY, x + 31, y + 67)) {
            renderArmorHideTooltip(gg, mouseX, mouseY, "Áo giáp", (menu.armorHideMask & 2) != 0);
        } else if (isOverToggle(mouseX, mouseY, x + 113, y + 56)) {
            renderArmorHideTooltip(gg, mouseX, mouseY, "Quần giáp", (menu.armorHideMask & 4) != 0);
        } else if (isOverToggle(mouseX, mouseY, x + 113, y + 67)) {
            renderArmorHideTooltip(gg, mouseX, mouseY, "Giày", (menu.armorHideMask & 8) != 0);
        } else if ((btnSkinPrev != null && btnSkinPrev.isHovered()) || (btnSkinNext != null && btnSkinNext.isHovered())) {
            String dir = (btnSkinPrev != null && btnSkinPrev.isHovered()) ? "Skin trước" : "Skin tiếp theo";
            String curText = menu.skinCount > 0
                    ? String.format("§f%d/%d §7(%s)", Math.max(0, menu.skinIndex) + 1, menu.skinCount,
                    (menu.skinFile == null || menu.skinFile.isBlank()) ? "mặc định" : menu.skinFile)
                    : "§cChưa có file skin trong humanoid/";
            gg.renderComponentTooltip(this.font, List.of(
                    Component.literal("§d" + dir),
                    Component.literal(curText)
            ), mouseX, mouseY);
        } else if (this.hoveredSlot != null && this.hoveredSlot.hasItem() && this.hoveredSlot.index < SoldierContainerMenu.CHEST_SIZE) {
            ItemStack st = this.hoveredSlot.getItem();
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(st.getItem());
            if (key != null) {
                var cfg = SquadConfigLoader.findConsumable(key.toString());
                if (cfg != null) {
                    List<Component> lines = new ArrayList<>();
                    lines.add(st.getHoverName());
                    lines.add(Component.literal(String.format("§aHồi dần (5s): +%.0f HP", cfg.healAmount)));
                    lines.add(Component.literal("§7Số lượng: " + st.getCount()));
                    gg.renderComponentTooltip(this.font, lines, mouseX, mouseY);
                }
            }
        } else if (mouseX >= x + 9 && mouseX <= x + 25 && mouseY >= y + 118 && mouseY <= y + 134) {
            gg.renderComponentTooltip(this.font, List.of(
                    Component.literal("§2Đồ Ăn"),
                    Component.literal("§7Hồi dần trong 5s + áp dụng buff khi HP ≤70%")
            ), mouseX, mouseY);
        } else if (mouseX >= x + 89 && mouseX <= x + 105 && mouseY >= y + 118 && mouseY <= y + 134) {
            gg.renderComponentTooltip(this.font, List.of(
                    Component.literal("§3Thuốc Uống"),
                    Component.literal("§7Hồi dần trong 5s khi HP ≤50%")
            ), mouseX, mouseY);
        } else if (mouseX >= x + 169 && mouseX <= x + 185 && mouseY >= y + 118 && mouseY <= y + 134) {
            gg.renderComponentTooltip(this.font, List.of(
                    Component.literal("§5Thuốc Ném"),
                    Component.literal("§7Ném hồi ngay lập tức cho đồng đội <50% HP")
            ), mouseX, mouseY);
        } else if (!menu.isStyle03()) {
            ItemStack preview = findReadOnlyGearAt(mouseX, mouseY, x, y);
            if (preview != null && !preview.isEmpty()) {
                List<Component> lines = new ArrayList<>(this.getTooltipFromItem(this.minecraft, preview));
                lines.add(Component.literal("§8(Chỉ xem — nâng cấp ở bảng bên phải)"));
                gg.renderComponentTooltip(this.font, lines, mouseX, mouseY);
            }
        }
    }

    private ItemStack findReadOnlyGearAt(int mouseX, int mouseY, int x, int y) {
        var armor = SquadRosterManager.findArmor(menu.armorTier);
        var wpn = SquadRosterManager.findWeapon(menu.weaponTier);
        if (wpn != null && mouseX >= x + 9 && mouseX <= x + 27 && mouseY >= y + 57 && mouseY <= y + 75) {
            String wpnId = (menu.isStyle02() && wpn.itemStyle02 != null && !wpn.itemStyle02.isBlank())
                    ? wpn.itemStyle02 : wpn.item;
            return makePreviewStack(wpnId, menu.sharpLevel, true);
        }
        if (armor == null) return null;
        if (mouseX >= x + 31 && mouseX <= x + 49 && mouseY >= y + 37 && mouseY <= y + 55)
            return makePreviewStack(armor.helmet, menu.protLevel, false);
        if (mouseX >= x + 31 && mouseX <= x + 49 && mouseY >= y + 77 && mouseY <= y + 95)
            return makePreviewStack(armor.chestplate, menu.protLevel, false);
        if (mouseX >= x + 113 && mouseX <= x + 131 && mouseY >= y + 37 && mouseY <= y + 55)
            return makePreviewStack(armor.leggings, menu.protLevel, false);
        if (mouseX >= x + 113 && mouseX <= x + 131 && mouseY >= y + 77 && mouseY <= y + 95)
            return makePreviewStack(armor.boots, menu.protLevel, false);
        return null;
    }

    private ItemStack makePreviewStack(String itemId, int enchLvl, boolean isWeapon) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (item == null) return ItemStack.EMPTY;
        ItemStack st = new ItemStack(item);
        if (enchLvl > 0) {
            if (isWeapon) {
                st.enchant(Enchantments.SHARPNESS, enchLvl);
            } else {
                st.enchant(Enchantments.ALL_DAMAGE_PROTECTION, enchLvl);
                st.enchant(Enchantments.BLAST_PROTECTION, enchLvl);
            }
        }
        return st;
    }

    private OriginClassHelper.OriginClass resolveDisplayClass() {
        OriginClassHelper.OriginClass oc = OriginClassHelper.fromName(menu.originClass);
        if (oc != OriginClassHelper.OriginClass.NONE) return oc;
        if (menu.isStyle03()) return OriginClassHelper.OriginClass.S3;
        if (menu.isStyle02()) return OriginClassHelper.OriginClass.S2;
        return OriginClassHelper.OriginClass.S1;
    }

    private List<Component> buildArmorTooltip() {
        List<Component> out = new ArrayList<>();
        var oc = resolveDisplayClass();
        var cur = SquadRosterManager.findArmor(menu.armorTier);
        var next = SquadRosterManager.findArmor(menu.armorTier + 1);
        var cost = OriginClassHelper.getArmorCost(oc, menu.armorTier + 1);
        out.add(Component.literal("§6Nâng Cấp Giáp"));
        if (next == null || cost == null) {
            out.add(Component.literal("§eĐã đạt cấp tối đa (" + (cur != null ? cur.name : "Max") + ")"));
            return out;
        }
        out.add(Component.literal("§f" + (cur != null ? cur.name : "?") + " → §a" + next.name + String.format(" (Giáp %.0f)", next.armorPoints)));
        appendCostLines(out, cost.items, cost.xpLevels);
        return out;
    }

    private List<Component> buildWeaponTooltip() {
        List<Component> out = new ArrayList<>();
        var oc = resolveDisplayClass();
        var cur = SquadRosterManager.findWeapon(menu.weaponTier);
        var next = SquadRosterManager.findWeapon(menu.weaponTier + 1);
        var cost = OriginClassHelper.getWeaponCost(oc, menu.weaponTier + 1);
        out.add(Component.literal("§6Nâng Cấp Vũ Khí"));
        if (next == null || cost == null) {
            out.add(Component.literal("§eĐã đạt cấp tối đa (" + (cur != null ? cur.name : "Max") + ")"));
            return out;
        }
        String nextName = (oc == OriginClassHelper.OriginClass.S2 && next.itemStyle02 != null && !next.itemStyle02.isBlank())
                ? "Uchigatana" : next.name;
        out.add(Component.literal(String.format("§f%s → §a%s (+%.1f DMG)",
                cur != null ? cur.name : "?", nextName, next.bonusDamage)));
        appendCostLines(out, cost.items, cost.xpLevels);
        return out;
    }

    private List<Component> buildProtTooltip() {
        List<Component> out = new ArrayList<>();
        var cost = OriginClassHelper.getProtCost(resolveDisplayClass(), menu.protLevel + 1);
        out.add(Component.literal("§bNâng Cấp Protection (×4 món)"));
        if (cost == null) {
            out.add(Component.literal("§eĐã đạt cấp tối đa (" + menu.protLevel + ")"));
            return out;
        }
        out.add(Component.literal("§fCấp " + menu.protLevel + " → §aCấp " + (menu.protLevel + 1)));
        appendCostLines(out, cost.items, cost.xpLevels);
        return out;
    }

    private List<Component> buildSharpTooltip() {
        List<Component> out = new ArrayList<>();
        var cost = OriginClassHelper.getSharpCost(resolveDisplayClass(), menu.sharpLevel + 1);
        out.add(Component.literal("§eNâng Cấp Sharpness"));
        if (cost == null) {
            out.add(Component.literal("§eĐã đạt cấp tối đa (" + menu.sharpLevel + "/15)"));
            return out;
        }
        out.add(Component.literal("§fCấp " + menu.sharpLevel + " → §aCấp " + (menu.sharpLevel + 1)));
        appendCostLines(out, cost.items, cost.xpLevels);
        return out;
    }

    private List<Component> buildMaxHpTooltip() {
        List<Component> out = new ArrayList<>();
        var cost = OriginClassHelper.getMaxHpCost(resolveDisplayClass(), menu.bonusHpLevels);
        out.add(Component.literal("§cNâng Cấp Max HP (+1 HP)"));
        out.add(Component.literal(String.format("§fHiện tại: §c%.0f HP §7(+%d bậc) → §a%.0f HP", menu.maxHp, menu.bonusHpLevels, menu.maxHp + 1)));
        if (cost != null) appendCostLines(out, cost.items, cost.xpLevels);
        return out;
    }

    private void appendCostLines(List<Component> out, Map<String, Integer> items, int xpLevels) {
        if (xpLevels > 0) {
            int myXp = playerInv.player.experienceLevel;
            out.add(Component.literal((myXp >= xpLevels ? "§a" : "§c") + "• XP: " + myXp + "/" + xpLevels + " cấp"));
        }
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
        if (enchLvl > 0) {
            if (isWeapon) {
                st.enchant(Enchantments.SHARPNESS, enchLvl);
            } else {
                st.enchant(Enchantments.ALL_DAMAGE_PROTECTION, enchLvl);
                st.enchant(Enchantments.BLAST_PROTECTION, enchLvl);
            }
        }
        gg.renderItem(st, x, y);
    }

    @SuppressWarnings("unchecked")
    private void renderSoldierPreview(GuiGraphics gg, int x, int y, int scale, float xMouse, float yMouse, LivingEntity entity) {
        if (this.minecraft == null) return;
        float f = (float) Math.atan(xMouse / 40.0f);
        float f1 = (float) Math.atan(yMouse / 40.0f);

        float oldBodyRot = entity.yBodyRot;
        float oldYRot = entity.getYRot();
        float oldXRot = entity.getXRot();
        float oldHeadRotO = entity.yHeadRotO;
        float oldHeadRot = entity.yHeadRot;
        boolean oldNameVis = entity.isCustomNameVisible();

        PoseStack pose = gg.pose();
        pose.pushPose();
        pose.translate(x, y, 50.0);
        pose.mulPoseMatrix((new Matrix4f()).scaling(scale, scale, -scale));
        Quaternionf zRot = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf xRot = new Quaternionf().rotateX(f1 * 20.0f * ((float) Math.PI / 180.0f));
        zRot.mul(xRot);
        pose.mulPose(zRot);

        entity.yBodyRot = 180.0f + f * 20.0f;
        entity.setYRot(180.0f + f * 40.0f);
        entity.setXRot(-f1 * 20.0f);
        entity.yHeadRot = entity.getYRot();
        entity.yHeadRotO = entity.getYRot();
        entity.setCustomNameVisible(false);

        Lighting.setupForEntityInInventory();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        EntityRenderDispatcher dispatcher = this.minecraft.getEntityRenderDispatcher();
        Quaternionf camOrient = new Quaternionf(xRot).conjugate();
        dispatcher.overrideCameraOrientation(camOrient);
        dispatcher.setRenderShadow(false);

        Field computeField = getEpicFightComputeShaderField();
        boolean prevCompute = false;
        boolean changedCompute = false;
        try {
            // Epic Fight 20.15 only disables activateComputeShader for LocalPlayerPatch in GUIs,
            // leaving non-player NPC skinned bodies invisible in orthographic preview boxes.
            if (computeField != null) {
                prevCompute = computeField.getBoolean(null);
                if (prevCompute) {
                    computeField.setBoolean(null, false);
                    changedCompute = true;
                }
            }
            renderingPreview = true;
            EntityRenderer<? super LivingEntity> renderer = (EntityRenderer<? super LivingEntity>) dispatcher.getRenderer(entity);
            renderer.render(entity, 0.0f, 1.0f, pose, gg.bufferSource(), LightTexture.FULL_BRIGHT);
            gg.flush();
        } catch (Throwable ignored) {
        } finally {
            renderingPreview = false;
            if (changedCompute && computeField != null) {
                try { computeField.setBoolean(null, prevCompute); } catch (Throwable ignored) {}
            }
            dispatcher.setRenderShadow(true);
            entity.yBodyRot = oldBodyRot;
            entity.setYRot(oldYRot);
            entity.setXRot(oldXRot);
            entity.yHeadRotO = oldHeadRotO;
            entity.yHeadRot = oldHeadRot;
            entity.setCustomNameVisible(oldNameVis);
            pose.popPose();
            Lighting.setupFor3DItems();
        }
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

    private static boolean isOverToggle(double mouseX, double mouseY, int bx, int by) {
        return mouseX >= bx && mouseX < bx + 18 && mouseY >= by && mouseY < by + 9;
    }

    private void drawArmorHideToggle(GuiGraphics gg, int bx, int by, boolean hidden, int mouseX, int mouseY, String tag) {
        boolean hover = isOverToggle(mouseX, mouseY, bx, by);
        int bg = hidden ? (hover ? 0xFF6E2E2E : 0xFF4A2020) : (hover ? 0xFF2E6B3E : 0xFF224D2E);
        int border = hover ? 0xFFFFFFFF : (hidden ? 0xFF9C4B4B : 0xFF4BA865);
        gg.fill(bx, by, bx + 18, by + 9, border);
        gg.fill(bx + 1, by + 1, bx + 17, by + 8, bg);
        String txt = hidden ? "§c×" : "§a" + tag;
        int tw = this.font.width(txt);
        gg.drawString(this.font, txt, bx + (18 - tw) / 2, by + 1, 0xFFFFFF, false);
    }

    private void renderArmorHideTooltip(GuiGraphics gg, int mouseX, int mouseY, String slotLabel, boolean hidden) {
        gg.renderComponentTooltip(this.font, List.of(
                Component.literal(slotLabel + ": " + (hidden ? "§cĐang ẩn" : "§aĐang hiện")),
                Component.literal("§7Bấm để " + (hidden ? "hiện lại" : "ẩn đi")),
                Component.literal("§8(Chỉ ẩn hình ảnh — giữ nguyên 100% giáp & enchant)")
        ), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = this.leftPos;
            int y = this.topPos;
            if (isOverToggle(mouseX, mouseY, x + 31, y + 56)) { sendAction("TOGGLE_ARMOR_HIDE", "HEAD"); return true; }
            if (isOverToggle(mouseX, mouseY, x + 31, y + 67)) { sendAction("TOGGLE_ARMOR_HIDE", "CHEST"); return true; }
            if (isOverToggle(mouseX, mouseY, x + 113, y + 56)) { sendAction("TOGGLE_ARMOR_HIDE", "LEGS"); return true; }
            if (isOverToggle(mouseX, mouseY, x + 113, y + 67)) { sendAction("TOGGLE_ARMOR_HIDE", "FEET"); return true; }
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
