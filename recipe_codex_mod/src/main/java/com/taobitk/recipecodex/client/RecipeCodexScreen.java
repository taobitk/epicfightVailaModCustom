package com.taobitk.recipecodex.client;

import com.taobitk.recipecodex.CodexCatalog;
import com.taobitk.recipecodex.CodexEntry;
import com.taobitk.recipecodex.SkillCatalog;
import com.taobitk.recipecodex.SkillEntry;
import com.taobitk.recipecodex.jei.CodexJeiPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public class RecipeCodexScreen extends Screen {
    private static final String[] TABS = {"T2", "T4", "T5", "GOD", "ARMOR", "SKILL"};
    private static final String[] TAB_LABELS = {"T2", "T3-T4", "T5", "Siêu Đỉnh", "Giáp", "Skill"};
    private static final String[] SKILL_CATS = {"ALL", "DODGE", "GUARD", "PASSIVE", "IDENTITY", "MOVER", "EXCLUSIVE"};
    private static final int COLS = 8;
    private static final int CELL = 22;
    private static final int SKILL_ROWS = 10;

    private String currentTab = "T5";
    private int filterMode = 0; // Item tabs: 0=All, 1=Unlocked, 2=Locked
    private int skillCatIdx = 0;
    private int scrollRow = 0;
    private List<CodexEntry> filtered = new ArrayList<>();
    private List<SkillEntry> filteredSkills = new ArrayList<>();
    private CodexEntry selected = null;
    private SkillEntry selectedSkill = null;
    private Button jeiBtn;
    private Button filterBtn;
    private EditBox searchBox;

    private int px, py, pw = 382, ph = 232;
    private int gridX, gridY;

    public RecipeCodexScreen() {
        super(Component.literal("Sổ Công Thức"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new RecipeCodexScreen());
    }

    @Override
    protected void init() {
        px = (this.width - pw) / 2;
        py = (this.height - ph) / 2;
        gridX = px + 14;
        gridY = py + 52;

        // Top 6 Tabs
        int tabW = 58;
        for (int i = 0; i < TABS.length; i++) {
            final String tabKey = TABS[i];
            addRenderableWidget(Button.builder(Component.literal(TAB_LABELS[i]), b -> {
                currentTab = tabKey;
                scrollRow = 0;
                filterBtn.setMessage(Component.literal(filterLabel()));
                searchBox.setVisible(isSkillTab());
                rebuildList();
            }).bounds(px + 10 + i * (tabW + 3), py + 24, tabW, 18).build());
        }

        // Filter / Category Button
        filterBtn = addRenderableWidget(Button.builder(Component.literal(filterLabel()), b -> {
            if (isSkillTab()) {
                skillCatIdx = (skillCatIdx + 1) % SKILL_CATS.length;
            } else {
                filterMode = (filterMode + 1) % 3;
            }
            scrollRow = 0;
            filterBtn.setMessage(Component.literal(filterLabel()));
            rebuildList();
        }).bounds(px + pw - 102, py + 4, 92, 16).build());

        // Search box (visible only on Skill tab)
        searchBox = new EditBox(this.font, px + 14, py + 51, 174, 14, Component.literal("Search skill..."));
        searchBox.setHint(Component.literal("Search English..."));
        searchBox.setMaxLength(40);
        searchBox.setResponder(s -> {
            scrollRow = 0;
            rebuildList();
        });
        searchBox.setVisible(isSkillTab());
        addRenderableWidget(searchBox);

        // Open in JEI button on right detail panel
        jeiBtn = addRenderableWidget(Button.builder(Component.literal("Xem trong JEI"), b -> {
            if (!isSkillTab() && selected != null && ClientCodexState.isUnlocked(selected)) {
                ItemStack st = resolveStack(selected.id);
                if (!st.isEmpty()) CodexJeiPlugin.openRecipe(st);
            }
        }).bounds(px + 208, py + ph - 30, 158, 20).build());

        rebuildList();
    }

    private boolean isSkillTab() {
        return "SKILL".equals(currentTab);
    }

    private String filterLabel() {
        if (isSkillTab()) {
            String c = SKILL_CATS[skillCatIdx];
            return "Loại: " + ("ALL".equals(c) ? "Tất cả" : c);
        }
        return switch (filterMode) {
            case 1 -> "Lọc: Đã mở";
            case 2 -> "Lọc: Chưa mở";
            default -> "Lọc: Tất cả";
        };
    }

    private void rebuildList() {
        if (isSkillTab()) {
            filteredSkills.clear();
            String cat = SKILL_CATS[skillCatIdx];
            String q = searchBox != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
            for (SkillEntry s : SkillCatalog.getAll()) {
                if (!"ALL".equals(cat) && !cat.equals(s.category)) continue;
                if (!q.isEmpty()) {
                    String hay = (s.name + " " + s.id + " " + s.desc + " " + s.tier).toLowerCase(Locale.ROOT);
                    if (!hay.contains(q)) continue;
                }
                filteredSkills.add(s);
            }
            if (filteredSkills.isEmpty()) {
                selectedSkill = null;
            } else if (selectedSkill == null || !filteredSkills.contains(selectedSkill)) {
                selectedSkill = filteredSkills.get(0);
            }
            if (jeiBtn != null) {
                jeiBtn.visible = false;
            }
            return;
        }

        if (jeiBtn != null) jeiBtn.visible = true;
        filtered.clear();
        for (CodexEntry e : CodexCatalog.getByTab(currentTab)) {
            ItemStack st = resolveStack(e.id);
            if (st.isEmpty()) continue;
            boolean un = ClientCodexState.isUnlocked(e);
            if (filterMode == 1 && !un) continue;
            if (filterMode == 2 && un) continue;
            filtered.add(e);
        }
        if (filtered.isEmpty()) {
            selected = null;
        } else if (selected == null || !filtered.contains(selected)) {
            selected = filtered.get(0);
        }
        updateJeiButton();
    }

    private void updateJeiButton() {
        if (jeiBtn == null) return;
        boolean ok = selected != null && ClientCodexState.isUnlocked(selected);
        jeiBtn.active = ok;
        jeiBtn.setMessage(Component.literal(ok ? "Xem công thức JEI" : "Chưa mở khoá"));
    }

    private ItemStack resolveStack(String id) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
        if (item == null || item == Items.AIR) return ItemStack.EMPTY;
        return new ItemStack(item);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int maxRows;
        if (isSkillTab()) {
            maxRows = Math.max(0, filteredSkills.size() - SKILL_ROWS);
        } else if ("ARMOR".equals(currentTab) && filterMode == 0) {
            maxRows = Math.max(0, armorMaxScrollRows());
        } else {
            maxRows = Math.max(0, (int) Math.ceil(filtered.size() / (double) COLS) - 6);
        }
        if (delta < 0 && scrollRow < maxRows) scrollRow++;
        else if (delta > 0 && scrollRow > 0) scrollRow--;
        return true;
    }

    private static final int ARMOR_SEC1 = 5;   // Basic & Special (leather, chain, iron, neptunium, wither)
    private static final int ARMOR_SEC2 = 6;   // Tanker (gold, emerald, diamond, netherite, ruinfighter, duskfire)
    private static final int ARMOR_SEC3 = 5;   // WoM (gold, emerald, diamond, netherite, phantom)

    private int armorContentHeight() {
        int faCount = Math.max(0, filtered.size() - (ARMOR_SEC1 + ARMOR_SEC2 + ARMOR_SEC3));
        int faRows = (int) Math.ceil(faCount / (double) COLS);
        return 112 + 12 + faRows * CELL + 6;
    }

    private int armorMaxScrollRows() {
        int viewH = ph - 62;
        return Math.max(0, (int) Math.ceil((armorContentHeight() - viewH) / 22.0));
    }

    private void forEachArmorSlot(java.util.function.Consumer<int[]> fn) {
        int yOff = -scrollRow * 22;
        // 0..4: Basic & Special
        for (int i = 0; i < Math.min(ARMOR_SEC1, filtered.size()); i++) {
            fn.accept(new int[]{i, gridX + i * CELL, gridY + 12 + yOff});
        }
        // 5..10: Tanker
        int s2 = ARMOR_SEC1;
        for (int i = s2; i < Math.min(s2 + ARMOR_SEC2, filtered.size()); i++) {
            fn.accept(new int[]{i, gridX + (i - s2) * CELL, gridY + 49 + yOff});
        }
        // 11..15: WoM
        int s3 = ARMOR_SEC1 + ARMOR_SEC2;
        for (int i = s3; i < Math.min(s3 + ARMOR_SEC3, filtered.size()); i++) {
            fn.accept(new int[]{i, gridX + (i - s3) * CELL, gridY + 86 + yOff});
        }
        // 16+: Fantasy Armor (8-col grid)
        int s4 = ARMOR_SEC1 + ARMOR_SEC2 + ARMOR_SEC3;
        for (int i = s4; i < filtered.size(); i++) {
            int k = i - s4;
            int col = k % COLS;
            int row = k / COLS;
            fn.accept(new int[]{i, gridX + col * CELL, gridY + 123 + row * CELL + yOff});
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (isSkillTab()) {
            int listY = py + 69;
            for (int i = 0; i < SKILL_ROWS; i++) {
                int idx = scrollRow + i;
                if (idx >= filteredSkills.size()) break;
                int ry = listY + i * 14;
                if (mx >= px + 14 && mx < px + 190 && my >= ry && my < ry + 13) {
                    selectedSkill = filteredSkills.get(idx);
                    return true;
                }
            }
            return false;
        }
        if ("ARMOR".equals(currentTab) && filterMode == 0) {
            if (mx < px + 10 || mx > px + 198 || my < py + 47 || my > py + ph - 10) return false;
            final boolean[] hit = {false};
            forEachArmorSlot(pos -> {
                if (hit[0]) return;
                int idx = pos[0], cx = pos[1], cy = pos[2];
                if (mx >= cx && mx < cx + 20 && my >= cy && my < cy + 20) {
                    selected = filtered.get(idx);
                    updateJeiButton();
                    hit[0] = true;
                }
            });
            return hit[0];
        }
        int startIdx = scrollRow * COLS;
        for (int i = 0; i < 6 * COLS; i++) {
            int idx = startIdx + i;
            if (idx >= filtered.size()) break;
            int col = i % COLS;
            int row = i / COLS;
            int cx = gridX + col * CELL;
            int cy = gridY + row * CELL;
            if (mx >= cx && mx < cx + 20 && my >= cy && my < cy + 20) {
                selected = filtered.get(idx);
                updateJeiButton();
                return true;
            }
        }
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.fill(px, py, px + pw, py + ph, 0xEE151824);
        g.renderOutline(px, py, pw, ph, 0xFFD4AF37);
        g.fill(px + 1, py + 1, px + pw - 1, py + 22, 0xFF1F2538);

        if (isSkillTab()) {
            g.drawString(this.font, "Skill Wiki — " + filteredSkills.size() + "/" + SkillCatalog.getAll().size() + " skill", px + 12, py + 8, 0xFFF5D77A);
        } else {
            List<CodexEntry> tabAll = CodexCatalog.getByTab(currentTab);
            int unlockedCount = 0;
            for (CodexEntry e : tabAll) {
                if (ClientCodexState.isUnlocked(e)) unlockedCount++;
            }
            g.drawString(this.font, "Sổ Công Thức — Đã mở: " + unlockedCount + "/" + tabAll.size(), px + 12, py + 8, 0xFFF5D77A);
        }

        // Left Panel
        g.fill(px + 10, py + 47, px + 198, py + ph - 10, 0xAA0D101A);
        g.renderOutline(px + 10, py + 47, 188, ph - 57, 0xFF3A4466);

        // Right Panel
        int rx = px + 202, ry = py + 47, rw = 170, rh = ph - 57;
        g.fill(rx, ry, rx + rw, ry + rh, 0xAA0D101A);
        g.renderOutline(rx, ry, rw, rh, 0xFF3A4466);

        CodexEntry hovered = null;
        if (isSkillTab()) {
            int listY = py + 69;
            for (int i = 0; i < SKILL_ROWS; i++) {
                int idx = scrollRow + i;
                if (idx >= filteredSkills.size()) break;
                SkillEntry s = filteredSkills.get(idx);
                int rowY = listY + i * 14;
                boolean sel = (s == selectedSkill);
                g.fill(px + 14, rowY, px + 192, rowY + 13, sel ? 0xFF364970 : 0xFF161C2C);
                int tc = tierColor(s.tier);
                String tag = "[" + s.tier + "] ";
                g.drawString(this.font, tag, px + 17, rowY + 3, tc);
                int tw = this.font.width(tag);
                String nm = this.font.plainSubstrByWidth(s.name, 170 - tw);
                g.drawString(this.font, nm, px + 17 + tw, rowY + 3, sel ? 0xFFFFFFFF : 0xFFD5DCEB);
            }
            if (selectedSkill != null) {
                g.drawString(this.font, selectedSkill.name, rx + 8, ry + 8, 0xFFFFE599);
                g.drawString(this.font, selectedSkill.tier + " • " + selectedSkill.category, rx + 8, ry + 20, tierColor(selectedSkill.tier));
                g.drawString(this.font, this.font.plainSubstrByWidth(selectedSkill.id, rw - 16), rx + 8, ry + 31, 0xFF8894B0);
                int yCur = ry + 45;
                if (selectedSkill.desc != null && !selectedSkill.desc.isEmpty()) {
                    yCur = drawWrapped(g, selectedSkill.desc, rx + 8, yCur, rw - 16, 0xFFDDE3F0, 7);
                } else {
                    g.drawString(this.font, "(Không có mô tả gốc)", rx + 8, yCur, 0xFF888888);
                    yCur += 10;
                }
                yCur += 5;
                g.drawString(this.font, "Lấy ở đâu:", rx + 8, yCur, 0xFFD4AF37);
                yCur += 10;
                drawWrapped(g, selectedSkill.source, rx + 8, yCur, rw - 16, 0xFF7CE8A8, 3);
            }
        } else {
            int startIdx = scrollRow * COLS;
            if ("ARMOR".equals(currentTab) && filterMode == 0) {
                int yOff = -scrollRow * 22;
                int clipTop = py + 48;
                int clipBottom = py + ph - 11;
                g.enableScissor(px + 11, clipTop, px + 197, clipBottom);
                g.drawString(this.font, "Cơ bản & Đặc biệt", gridX, gridY + 1 + yOff, 0xFFB0BEC5);
                g.drawString(this.font, "Nhánh Tanker (Giáp cao)", gridX, gridY + 38 + yOff, 0xFFFFE599);
                g.drawString(this.font, "Nhánh Máu WoM (Nhẹ, +HP)", gridX, gridY + 75 + yOff, 0xFF7EE0FF);
                g.drawString(this.font, "Thời trang Fantasy (+0→+5)", gridX, gridY + 112 + yOff, 0xFFEA80FC);
                final CodexEntry[] hovRef = {null};
                forEachArmorSlot(pos -> {
                    int idx = pos[0], cx = pos[1], cy = pos[2];
                    if (cy + 20 < clipTop || cy > clipBottom) return;
                    CodexEntry e = filtered.get(idx);
                    drawSlot(g, e, cx, cy);
                    if (mx >= cx && mx < cx + 20 && my >= Math.max(my, clipTop) && my <= Math.min(my, clipBottom) && my >= cy && my < cy + 20) {
                        hovRef[0] = e;
                    }
                });
                g.disableScissor();
                hovered = hovRef[0];
            } else {
                for (int i = 0; i < 6 * COLS; i++) {
                    int idx = startIdx + i;
                    if (idx >= filtered.size()) break;
                    CodexEntry e = filtered.get(idx);
                    int col = i % COLS;
                    int row = i / COLS;
                    int cx = gridX + col * CELL;
                    int cy = gridY + row * CELL;
                    drawSlot(g, e, cx, cy);
                    if (mx >= cx && mx < cx + 20 && my >= cy && my < cy + 20) hovered = e;
                }
            }

            if (selected != null) {
                ItemStack st = resolveStack(selected.id);
                boolean un = ClientCodexState.isUnlocked(selected);
                if (!st.isEmpty()) g.renderItem(st, rx + 8, ry + 8);
                String title = st.isEmpty() ? selected.id : st.getHoverName().getString();
                drawWrapped(g, title, rx + 30, ry + 6, rw - 36, 0xFFFFE599, 2);
                g.drawString(this.font, un ? "✓ ĐÃ MỞ KHOÁ" : "🔒 CHƯA MỞ KHOÁ", rx + 8, ry + 30, un ? 0xFF55E08A : 0xFFFF7A8A);
                int yCur = ry + 45;
                int yLimit = py + ph - 33;
                yCur = drawItemStats(g, st, selected, rx + 8, yCur, rw - 16);
                if (selected.note != null && !selected.note.isEmpty()) {
                    yCur += 2;
                    int availNote = Math.max(0, (yLimit - yCur - 18) / 9);
                    yCur = drawWrapped(g, selected.note, rx + 8, yCur, rw - 16, 0xFF7EE0FF, Math.min(6, Math.max(2, availNote)));
                }
                yCur += 4;
                if (yCur + 10 <= yLimit) {
                    g.drawString(this.font, "Lấy ở đâu:", rx + 8, yCur, 0xFFD4AF37);
                    yCur += 10;
                    int availSrc = Math.max(1, (yLimit - yCur) / 9);
                    drawWrapped(g, selected.source != null ? selected.source : "Không rõ", rx + 8, yCur, rw - 16, 0xFFCCCCCC, Math.min(6, availSrc));
                }
            } else {
                g.drawString(this.font, "Không có mục phù hợp", rx + 14, ry + 20, 0xFFAAAAAA);
            }
        }

        super.render(g, mx, my, pt);
        if (hovered != null) {
            ItemStack hst = resolveStack(hovered.id);
            if (!hst.isEmpty()) g.renderTooltip(this.font, hst.getHoverName(), mx, my);
        }
    }

    private int tierColor(String tier) {
        if (tier == null) return 0xFFFFFFFF;
        return switch (tier) {
            case "T1" -> 0xFFB0BEC5;
            case "T2" -> 0xFF69F0AE;
            case "T3" -> 0xFF40C4FF;
            case "T4" -> 0xFFEA80FC;
            case "T5" -> 0xFFFFD740;
            case "EXC" -> 0xFFFF6E6E;
            default -> 0xFFFFFFFF;
        };
    }

    private void drawSlot(GuiGraphics g, CodexEntry e, int cx, int cy) {
        boolean un = ClientCodexState.isUnlocked(e);
        boolean sel = (e == selected);
        g.fill(cx, cy, cx + 20, cy + 20, sel ? 0xFF3F5685 : (un ? 0xFF2B6B4F : 0xFF141118));
        g.renderOutline(cx, cy, 20, 20, sel ? 0xFFFFE066 : (un ? 0xFF69F0AE : 0xFF4A3139));
        ItemStack st = resolveStack(e.id);
        if (!st.isEmpty()) {
            g.renderItem(st, cx + 2, cy + 2);
            if (!un) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.fill(cx + 1, cy + 1, cx + 19, cy + 19, 0x8808080C);
                g.pose().popPose();
            }
        }
    }

    private int drawItemStats(GuiGraphics g, ItemStack st, CodexEntry e, int x, int y, int maxW) {
        if (!st.isEmpty()) {
            double dmg = sumAttr(st, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE);
            double spd = sumAttr(st, EquipmentSlot.MAINHAND, Attributes.ATTACK_SPEED);
            if (dmg != 0) {
                g.drawString(this.font, String.format("DMG: %.1f  |  SPD: %.2f", 1.0 + dmg, 4.0 + spd), x, y, 0xFFFFFFFF);
                y += 10;
            }
        }
        if (e.an > 0 || e.imp > 0 || e.ms > 0) {
            g.drawString(this.font, String.format("AN: %.0f%%  IMP: %.1f  MS: %d", e.an, e.imp, e.ms), x, y, 0xFFB8E2FF);
            y += 10;
        }
        return y;
    }

    private double sumAttr(ItemStack st, EquipmentSlot slot, net.minecraft.world.entity.ai.attributes.Attribute attr) {
        Collection<AttributeModifier> mods = st.getAttributeModifiers(slot).get(attr);
        double total = 0.0;
        for (AttributeModifier m : mods) {
            if (m.getOperation() == AttributeModifier.Operation.ADDITION) total += m.getAmount();
        }
        return total;
    }

    private int drawWrapped(GuiGraphics g, String text, int x, int y, int maxW, int color, int maxLines) {
        List<FormattedCharSequence> lines = this.font.split(Component.literal(text), maxW);
        int count = Math.min(maxLines, lines.size());
        for (int i = 0; i < count; i++) {
            g.drawString(this.font, lines.get(i), x, y + i * 9, color);
        }
        return y + count * 9;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
