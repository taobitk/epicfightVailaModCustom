package com.taobitk.skillrework.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import yesman.epicfight.api.data.reloader.SkillManager;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPChangeSkill;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillCategories;
import yesman.epicfight.skill.SkillCategory;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.capabilities.skill.CapabilitySkill;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Spacious 3-column dark modern Skill Management UI replacing Epic Fight's default SkillEditScreen:
 *   - Left:   Categories (Core slots above divider, extra/modded slots below divider)
 *   - Center: Searchable list of LEARNED skills (checkboxes for multi-slot Passive, click for single-slot)
 *   - Right:  Vietnamese description from codex_skills.json + live stamina/XP cost + Equip/Unequip action
 */
public class ModernSkillEditScreen extends Screen {
    // Dark modern palette
    private static final int COL_FRAME = 0xFF0E131B;
    private static final int COL_PANEL = 0xFF161E2B;
    private static final int COL_CARD = 0xFF1F2A3C;
    private static final int COL_CARD_HOVER = 0xFF28374F;
    private static final int COL_BORDER = 0xFF2E3D55;
    private static final int COL_GOLD = 0xFFF0B429;
    private static final int COL_EQUIPPED = 0xFF38D9A9;
    private static final int COL_TEXT = 0xFFE6EDF3;
    private static final int COL_MUTED = 0xFF8B9AB0;
    private static final int COL_DANGER = 0xFFFF6B6B;

    private static final int CAT_ROW_H = 24;
    private static final int SKILL_ROW_H = 30;

    private final LocalPlayer player;
    private final CapabilitySkill capability;

    private final List<SkillCategory> coreCategories = new ArrayList<>();
    private final List<SkillCategory> modCategories = new ArrayList<>();
    private SkillCategory selectedCategory;
    private Skill selectedSkill;

    private EditBox searchBox;
    private Button btnAction;
    private int scrollOffset = 0;
    private int catScrollOffset = 0;
    private String statusHint = "";
    private int statusHintTimer = 0;

    // Computed layout bounds
    private int px, py, pw, ph;
    private int leftX, leftW, midX, midW, rightX, rightW, bodyY, bodyH;

    public ModernSkillEditScreen(LocalPlayer player, CapabilitySkill capability) {
        super(Component.literal("Bảng Kỹ Năng"));
        this.player = player;
        this.capability = capability;
        buildCategoryLists();
        if (!coreCategories.isEmpty()) {
            selectedCategory = coreCategories.get(0);
        } else if (!modCategories.isEmpty()) {
            selectedCategory = modCategories.get(0);
        }
    }

    private void buildCategoryLists() {
        List<SkillCategory> preferredCore = List.of(
                SkillCategories.DODGE,
                SkillCategories.GUARD,
                SkillCategories.IDENTITY,
                SkillCategories.MOVER,
                SkillCategories.PASSIVE
        );
        Set<SkillCategory> coreSet = new LinkedHashSet<>(preferredCore);
        for (SkillCategory c : preferredCore) {
            // Always place core Epic Fight categories in the upper section even if 0 skills learned yet
            if (c.learnable() && !capability.getSkillContainersFor(c).isEmpty()) {
                coreCategories.add(c);
            }
        }
        Set<SkillCategory> discoveredMod = new LinkedHashSet<>();
        capability.listSkillContainers().forEach(container -> {
            SkillCategory c = container.getSlot().category();
            if (!c.learnable()
                    || c == SkillCategories.BASIC_ATTACK
                    || c == SkillCategories.WEAPON_PASSIVE
                    || c == SkillCategories.WEAPON_INNATE
                    || c == SkillCategories.KNOCKDOWN_WAKEUP
                    || coreSet.contains(c)) {
                return;
            }
            discoveredMod.add(c);
        });
        modCategories.addAll(discoveredMod);
    }

    @Override
    protected void init() {
        SkillMetaLoader.ensureLoaded();
        pw = Math.min(Math.max(480, this.width - 36), 860);
        ph = Math.min(Math.max(250, this.height - 32), 480);
        px = (this.width - pw) / 2;
        py = (this.height - ph) / 2;

        bodyY = py + 34;
        bodyH = ph - 44;

        leftW = Math.max(118, (int) (pw * 0.21));
        rightW = Math.max(165, (int) (pw * 0.34));
        midW = pw - leftW - rightW - 24;

        leftX = px + 6;
        midX = leftX + leftW + 6;
        rightX = midX + midW + 6;

        // Close button
        this.addRenderableWidget(Button.builder(Component.literal("✕"), b -> this.onClose())
                .bounds(px + pw - 26, py + 7, 20, 20).build());

        // Search box in center column
        searchBox = new EditBox(this.font, midX + 6, bodyY + 6, midW - 12, 18, Component.literal("Tìm kỹ năng"));
        searchBox.setMaxLength(40);
        searchBox.setHint(Component.literal("§8Tìm kỹ năng..."));
        searchBox.setResponder(s -> scrollOffset = 0);
        this.addRenderableWidget(searchBox);

        // Action button in right column
        btnAction = this.addRenderableWidget(Button.builder(Component.literal("Trang bị"), b -> onActionClick())
                .bounds(rightX + 10, bodyY + bodyH - 30, rightW - 20, 22).build());

        refreshSelectedSkill();
        updateActionButton();
    }

    private List<Skill> getLearnedSkillsFor(SkillCategory cat) {
        if (cat == null) return List.of();
        String query = (searchBox != null ? searchBox.getValue() : "").trim().toLowerCase(Locale.ROOT);
        List<Skill> out = new ArrayList<>();
        // Mirror original Epic Fight SkillEditScreen logic:
        //   - Creative mode: ALL skills in the category (from SkillManager)
        //   - Survival mode: ONLY learned skills (from CapabilitySkill)
        Iterable<Skill> source = player.isCreative()
                ? SkillManager.getSkills(s -> s.getCategory() == cat)
                : capability.listAcquiredSkills().filter(s -> s.getCategory() == cat).toList();
        for (Skill skill : source) {
            if (!player.isCreative() && !isSkillVisibleForHeldWeapon(skill)) continue;
            if (!query.isEmpty()) {
                String id = String.valueOf(skill.getRegistryName()).toLowerCase(Locale.ROOT);
                String name = getDisplayName(skill).toLowerCase(Locale.ROOT);
                if (!id.contains(query) && !name.contains(query)) continue;
            }
            out.add(skill);
        }
        out.sort(Comparator.comparing(this::getDisplayName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /**
     * Hides weapon-exclusive (EXC) skills from the Survival skill list unless the player
     * is currently holding the matching weapon (or already has the skill equipped so they can unequip it).
     * Permanent general skills (e.g. wom:ender_step) remain always visible.
     */
    private boolean isSkillVisibleForHeldWeapon(Skill skill) {
        if (capability.isEquipping(skill)) return true;
        String sid = String.valueOf(skill.getRegistryName());
        ItemStack main = player.getItemInHand(InteractionHand.MAIN_HAND);
        ResourceLocation heldRl = main.isEmpty() ? null : ForgeRegistries.ITEMS.getKey(main.getItem());
        String held = heldRl != null ? heldRl.toString() : "";

        return switch (sid) {
            case "efn:yamato_step", "efn:judgementcutend" ->
                    held.startsWith("efn:yamato_dmc");
            case "efn:murasama_dodge", "efn:murasama_parry", "efn:zansetsu" ->
                    "efn:hf_murasama".equals(held);
            case "cdmoveset:yamato_step", "cdmoveset:ex_yamato_step" ->
                    "cdmoveset:yamato".equals(held);
            case "invincible_dmc:yamato_step", "invincible_dmc:instant_judgement_cut_end" ->
                    held.startsWith("invincible_dmc:");
            default -> true;
        };
    }

    private void refreshSelectedSkill() {
        List<Skill> list = getLearnedSkillsFor(selectedCategory);
        if (selectedSkill != null && list.contains(selectedSkill)) return;
        selectedSkill = list.isEmpty() ? null : list.get(0);
    }

    private void updateActionButton() {
        if (btnAction == null) return;
        if (selectedSkill == null || selectedCategory == null) {
            btnAction.active = false;
            btnAction.setMessage(Component.literal("§7Chọn kỹ năng"));
            return;
        }
        boolean equipped = capability.isEquipping(selectedSkill);
        btnAction.active = true;
        if (equipped) {
            btnAction.setMessage(Component.literal("§cGỡ bỏ"));
        } else {
            boolean isMulti = isMultiSlotCategory(selectedCategory);
            if (isMulti && !capability.hasEmptyContainer(selectedCategory)) {
                int cap = capability.getSkillContainersFor(selectedCategory).size();
                btnAction.active = false;
                btnAction.setMessage(Component.literal("§eĐã đầy " + cap + "/" + cap + " ô"));
            } else {
                btnAction.setMessage(Component.literal("§aTrang bị"));
            }
        }
    }

    private boolean isMultiSlotCategory(SkillCategory cat) {
        return cat != null && capability.getSkillContainersFor(cat).size() > 1;
    }

    private void onActionClick() {
        if (selectedSkill == null || selectedCategory == null) return;
        toggleEquipSkill(selectedSkill);
    }

    private void toggleEquipSkill(Skill skill) {
        SkillCategory cat = skill.getCategory();
        if (capability.isEquipping(skill)) {
            SkillContainer container = capability.getSkillContainer(skill);
            if (container != null) {
                container.setSkill(null);
                EpicFightNetworkManager.sendToServer(new CPChangeSkill(container.getSlot(), -1, null));
                setHint("§eĐã gỡ: §f" + getDisplayName(skill));
            }
        } else if (isMultiSlotCategory(cat)) {
            SkillContainer empty = capability.getFirstEmptyContainer(cat);
            if (empty == null) {
                int cap = capability.getSkillContainersFor(cat).size();
                setHint("§cĐã đầy " + cap + "/" + cap + " ô bị động! Bỏ tích 1 ô trước.");
                return;
            }
            empty.setSkill(skill);
            EpicFightNetworkManager.sendToServer(new CPChangeSkill(empty.getSlot(), -1, skill));
            capability.addLearnedSkill(skill);
            setHint("§aĐã trang bị: §f" + getDisplayName(skill));
        } else {
            Set<SkillContainer> containers = capability.getSkillContainersFor(cat);
            if (containers.isEmpty()) return;
            SkillContainer target = containers.iterator().next();
            target.setSkill(skill);
            EpicFightNetworkManager.sendToServer(new CPChangeSkill(target.getSlot(), -1, skill));
            capability.addLearnedSkill(skill);
            setHint("§aĐã trang bị: §f" + getDisplayName(skill));
        }
        updateActionButton();
    }

    private void setHint(String msg) {
        this.statusHint = msg;
        this.statusHintTimer = 90;
    }

    @Override
    public void tick() {
        super.tick();
        if (statusHintTimer > 0) statusHintTimer--;
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        // Dim world backdrop
        gg.fill(0, 0, this.width, this.height, 0xA805080D);

        // Outer frame & header
        drawBox(gg, px, py, pw, ph, COL_FRAME, COL_BORDER);
        gg.fill(px + 1, py + 1, px + pw - 1, py + 31, COL_PANEL);
        gg.fill(px + 1, py + 31, px + pw - 1, py + 32, COL_BORDER);
        String title = player.isCreative() ? "§6§l✦ §fBảng Kỹ Năng §d[Creative]" : "§6§l✦ §fBảng Kỹ Năng";
        gg.drawString(this.font, title, px + 12, py + 12, COL_TEXT, false);
        if (statusHintTimer > 0 && !statusHint.isEmpty()) {
            int hw = this.font.width(statusHint);
            gg.drawString(this.font, statusHint, px + pw - 36 - hw, py + 12, COL_TEXT, false);
        }

        // 3 Column panels
        drawBox(gg, leftX, bodyY, leftW, bodyH, COL_PANEL, COL_BORDER);
        drawBox(gg, midX, bodyY, midW, bodyH, COL_PANEL, COL_BORDER);
        drawBox(gg, rightX, bodyY, rightW, bodyH, COL_PANEL, COL_BORDER);

        renderCategories(gg, mouseX, mouseY);
        renderSkillList(gg, mouseX, mouseY);
        renderDetailPanel(gg);

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private int getCategoryContentHeight() {
        int h = 14 + coreCategories.size() * (CAT_ROW_H + 3);
        if (!modCategories.isEmpty()) {
            h += 23 + modCategories.size() * (CAT_ROW_H + 3);
        }
        return h + 8;
    }

    private void renderCategories(GuiGraphics gg, int mouseX, int mouseY) {
        int viewTop = bodyY + 4;
        int viewBottom = bodyY + bodyH - 4;
        int viewH = viewBottom - viewTop;
        int totalH = getCategoryContentHeight();
        int maxCatScroll = Math.max(0, totalH - viewH);
        if (catScrollOffset > maxCatScroll) catScrollOffset = maxCatScroll;
        if (catScrollOffset < 0) catScrollOffset = 0;

        gg.enableScissor(leftX + 2, viewTop, leftX + leftW - 2, viewBottom);
        int y = bodyY + 8 - catScrollOffset;
        gg.drawString(this.font, "§8MAIN", leftX + 8, y, COL_MUTED, false);
        y += 14;

        for (SkillCategory cat : coreCategories) {
            if (y + CAT_ROW_H >= viewTop && y <= viewBottom) {
                drawCategoryRow(gg, cat, leftX + 6, y, leftW - 14, mouseX, mouseY, viewTop, viewBottom);
            }
            y += CAT_ROW_H + 3;
        }

        if (!modCategories.isEmpty()) {
            y += 4;
            gg.fill(leftX + 10, y, leftX + leftW - 10, y + 1, COL_BORDER);
            y += 7;
            gg.drawString(this.font, "§8MODS", leftX + 8, y, COL_MUTED, false);
            y += 12;
            for (SkillCategory cat : modCategories) {
                if (y + CAT_ROW_H >= viewTop && y <= viewBottom) {
                    drawCategoryRow(gg, cat, leftX + 6, y, leftW - 14, mouseX, mouseY, viewTop, viewBottom);
                }
                y += CAT_ROW_H + 3;
            }
        }
        gg.disableScissor();

        if (maxCatScroll > 0) {
            int barX = leftX + leftW - 5;
            int barH = Math.max(18, (int) ((viewH / (float) (viewH + maxCatScroll)) * viewH));
            int barY = viewTop + (int) ((catScrollOffset / (float) maxCatScroll) * (viewH - barH));
            gg.fill(barX, viewTop, barX + 3, viewBottom, 0xFF101620);
            gg.fill(barX, barY, barX + 3, barY + barH, COL_GOLD);
        }
    }

    private void drawCategoryRow(GuiGraphics gg, SkillCategory cat, int rx, int ry, int rw, int mouseX, int mouseY, int viewTop, int viewBottom) {
        boolean sel = (cat == selectedCategory);
        boolean hover = mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + CAT_ROW_H
                && mouseY >= viewTop && mouseY < viewBottom;
        int bg = sel ? COL_CARD_HOVER : (hover ? 0xFF233044 : COL_CARD);
        int border = sel ? COL_GOLD : COL_BORDER;
        drawBox(gg, rx, ry, rw, CAT_ROW_H, bg, border);

        Set<SkillContainer> slots = capability.getSkillContainersFor(cat);
        int used = 0;
        for (SkillContainer sc : slots) {
            if (sc.getSkill() != null) used++;
        }
        String label = formatCategoryLabel(cat);
        String badge = used + "/" + slots.size();
        int bw = this.font.width(badge);
        String trimmedLabel = this.font.plainSubstrByWidth(label, Math.max(30, rw - bw - 18));
        gg.drawString(this.font, (sel ? "§e" : "§f") + trimmedLabel, rx + 7, ry + 8, COL_TEXT, false);
        gg.drawString(this.font, (used > 0 ? "§a" : "§7") + badge, rx + rw - bw - 6, ry + 8, COL_MUTED, false);
    }

    private void renderSkillList(GuiGraphics gg, int mouseX, int mouseY) {
        int listTop = bodyY + 30;
        int listBottom = bodyY + bodyH - 6;
        int listH = listBottom - listTop;

        List<Skill> skills = getLearnedSkillsFor(selectedCategory);
        int maxScroll = Math.max(0, skills.size() * (SKILL_ROW_H + 4) - listH);
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;
        if (scrollOffset < 0) scrollOffset = 0;

        if (skills.isEmpty()) {
            String emptyMsg = player.isCreative() ? "§7Không có kỹ năng nào trong mục này" : "§7Chưa học kỹ năng nào";
            gg.drawCenteredString(this.font, emptyMsg, midX + midW / 2, listTop + 26, COL_MUTED);
            return;
        }

        boolean isMulti = isMultiSlotCategory(selectedCategory);
        gg.enableScissor(midX + 2, listTop, midX + midW - 2, listBottom);
        int rowY = listTop - scrollOffset;
        for (Skill skill : skills) {
            if (rowY + SKILL_ROW_H >= listTop && rowY <= listBottom) {
                int rx = midX + 6;
                int rw = midW - 16;
                boolean sel = (skill == selectedSkill);
                boolean eq = capability.isEquipping(skill);
                boolean hover = mouseX >= rx && mouseX < rx + rw && mouseY >= rowY && mouseY < rowY + SKILL_ROW_H
                        && mouseY >= listTop && mouseY < listBottom;
                int bg = sel ? COL_CARD_HOVER : (hover ? 0xFF233044 : COL_CARD);
                int border = sel ? COL_GOLD : (eq ? COL_EQUIPPED : COL_BORDER);
                drawBox(gg, rx, rowY, rw, SKILL_ROW_H, bg, border);

                // Skill icon
                drawSkillIcon(gg, skill, rx + 6, rowY + 5, 20);

                // Name + mod/tier subtitle
                String name = getDisplayName(skill);
                int maxNameW = rw - (isMulti ? 62 : 42);
                String trimmed = this.font.plainSubstrByWidth(name, Math.max(40, maxNameW));
                gg.drawString(this.font, (eq ? "§a" : "§f") + trimmed, rx + 31, rowY + 6, COL_TEXT, false);

                String id = String.valueOf(skill.getRegistryName());
                String modNs = id.contains(":") ? id.substring(0, id.indexOf(':')) : id;
                SkillMetaLoader.SkillMeta meta = SkillMetaLoader.get(id);
                String sub = (meta != null && !meta.tier.isEmpty() ? "§e" + meta.tier + " §7· " : "§7") + modNs;
                gg.drawString(this.font, sub, rx + 31, rowY + 17, COL_MUTED, false);

                // Checkbox for multi-slot Passive, or equipped dot for single-slot
                if (isMulti) {
                    int cbX = rx + rw - 21;
                    int cbY = rowY + 8;
                    drawBox(gg, cbX, cbY, 14, 14, eq ? 0xFF1A4D3E : 0xFF121822, eq ? COL_EQUIPPED : COL_BORDER);
                    if (eq) {
                        gg.drawCenteredString(this.font, "§a✓", cbX + 7, cbY + 3, COL_EQUIPPED);
                    }
                } else if (eq) {
                    gg.drawString(this.font, "§a●", rx + rw - 13, rowY + 11, COL_EQUIPPED, false);
                }
            }
            rowY += SKILL_ROW_H + 4;
        }
        gg.disableScissor();

        // Slim scrollbar indicator
        if (maxScroll > 0) {
            int barX = midX + midW - 6;
            int barH = Math.max(20, (int) ((listH / (float) (listH + maxScroll)) * listH));
            int barY = listTop + (int) ((scrollOffset / (float) maxScroll) * (listH - barH));
            gg.fill(barX, listTop, barX + 3, listBottom, 0xFF101620);
            gg.fill(barX, barY, barX + 3, barY + barH, COL_GOLD);
        }
    }

    private void renderDetailPanel(GuiGraphics gg) {
        int x = rightX + 10;
        int w = rightW - 20;
        int y = bodyY + 10;

        if (selectedSkill == null) {
            gg.drawCenteredString(this.font, "§7Chọn 1 kỹ năng", rightX + rightW / 2, bodyY + bodyH / 2 - 4, COL_MUTED);
            return;
        }

        String id = String.valueOf(selectedSkill.getRegistryName());
        SkillMetaLoader.SkillMeta meta = SkillMetaLoader.get(id);
        boolean eq = capability.isEquipping(selectedSkill);

        // Header card with large icon
        drawSkillIcon(gg, selectedSkill, x, y, 28);
        String name = getDisplayName(selectedSkill);
        gg.drawString(this.font, "§f" + this.font.plainSubstrByWidth(name, w - 36), x + 34, y + 2, COL_TEXT, false);
        String stateText = eq ? "§a✔ Đang trang bị" : "§7Chưa trang bị";
        if (meta != null && !meta.tier.isEmpty()) {
            stateText = "§e" + meta.tier + " §8| " + stateText;
        }
        gg.drawString(this.font, stateText, x + 34, y + 14, COL_MUTED, false);

        y += 36;
        gg.fill(x, y, x + w, y + 1, COL_BORDER);
        y += 7;

        // Live Stamina cost straight from Epic Fight Skill (reflects KubeJS JSON overrides!)
        float cons = selectedSkill.getConsumption();
        String costLine = (cons > 0.001f)
                ? String.format(Locale.ROOT, "§bStamina: §f%.1f   §7(%s)", cons, formatCategoryLabel(selectedSkill.getCategory()))
                : String.format(Locale.ROOT, "§aMiễn stamina   §7(%s)", formatCategoryLabel(selectedSkill.getCategory()));
        gg.drawString(this.font, costLine, x, y, COL_TEXT, false);
        y += 14;

        String idTrim = this.font.plainSubstrByWidth(id, w);
        gg.drawString(this.font, "§8" + idTrim, x, y, COL_MUTED, false);
        y += 13;

        gg.fill(x, y, x + w, y + 1, COL_BORDER);
        y += 8;

        // Vietnamese description (prefers codex_skills.json)
        gg.drawString(this.font, "§6Mô tả", x, y, COL_GOLD, false);
        y += 12;

        String desc = (meta != null && !meta.desc.isEmpty())
                ? meta.desc
                : "Chưa có mô tả tiếng Việt trong Sổ Công Thức.";
        int maxDescY = bodyY + bodyH - 38;
        List<FormattedCharSequence> lines = this.font.split(Component.literal(desc), w);
        for (FormattedCharSequence line : lines) {
            if (y + 10 > maxDescY) break;
            gg.drawString(this.font, line, x, y, COL_TEXT, false);
            y += 11;
        }
    }

    private void drawSkillIcon(GuiGraphics gg, Skill skill, int x, int y, int size) {
        ResourceLocation tex = skill.getSkillTexture();
        if (tex == null) return;
        try {
            gg.blit(tex, x, y, 0, 0, size, size, size, size);
        } catch (Throwable ignored) {}
    }

    private String getDisplayName(Skill skill) {
        String id = String.valueOf(skill.getRegistryName());
        SkillMetaLoader.SkillMeta meta = SkillMetaLoader.get(id);
        if (meta != null && !meta.name.isEmpty()) return meta.name;
        try {
            return skill.getDisplayName().getString();
        } catch (Throwable ignored) {
            return id;
        }
    }

    private String formatCategoryLabel(SkillCategory cat) {
        if (cat == SkillCategories.DODGE) return "Dodge";
        if (cat == SkillCategories.GUARD) return "Guard";
        if (cat == SkillCategories.IDENTITY) return "Identity";
        if (cat == SkillCategories.MOVER) return "Mover";
        if (cat == SkillCategories.PASSIVE) return "Passive";
        String raw = String.valueOf(cat).toLowerCase(Locale.ROOT).replace('_', ' ');
        return raw.length() > 0 ? Character.toUpperCase(raw.charAt(0)) + raw.substring(1) : raw;
    }

    private static void drawBox(GuiGraphics gg, int x, int y, int w, int h, int fill, int border) {
        gg.fill(x, y, x + w, y + h, border);
        gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            // Check category clicks (accounting for catScrollOffset)
            int viewTop = bodyY + 4;
            int viewBottom = bodyY + bodyH - 4;
            if (mouseX >= leftX + 6 && mouseX < leftX + leftW - 8 && mouseY >= viewTop && mouseY < viewBottom) {
                int y = bodyY + 22 - catScrollOffset;
                for (SkillCategory cat : coreCategories) {
                    if (mouseY >= y && mouseY < y + CAT_ROW_H) {
                        selectedCategory = cat;
                        scrollOffset = 0;
                        refreshSelectedSkill();
                        updateActionButton();
                        return true;
                    }
                    y += CAT_ROW_H + 3;
                }
                if (!modCategories.isEmpty()) {
                    y += 23;
                    for (SkillCategory cat : modCategories) {
                        if (mouseY >= y && mouseY < y + CAT_ROW_H) {
                            selectedCategory = cat;
                            scrollOffset = 0;
                            refreshSelectedSkill();
                            updateActionButton();
                            return true;
                        }
                        y += CAT_ROW_H + 3;
                    }
                }
            }

            // Check skill list clicks
            int listTop = bodyY + 30;
            int listBottom = bodyY + bodyH - 6;
            if (mouseX >= midX + 6 && mouseX < midX + midW - 10 && mouseY >= listTop && mouseY < listBottom) {
                List<Skill> skills = getLearnedSkillsFor(selectedCategory);
                int rowY = listTop - scrollOffset;
                boolean isMulti = isMultiSlotCategory(selectedCategory);
                for (Skill skill : skills) {
                    if (mouseY >= rowY && mouseY < rowY + SKILL_ROW_H) {
                        int rx = midX + 6;
                        int rw = midW - 16;
                        boolean clickedCheckbox = isMulti && mouseX >= rx + rw - 24 && mouseX < rx + rw - 2;
                        selectedSkill = skill;
                        if (clickedCheckbox) {
                            toggleEquipSkill(skill);
                        } else {
                            updateActionButton();
                        }
                        return true;
                    }
                    rowY += SKILL_ROW_H + 4;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (mouseX >= leftX && mouseX < leftX + leftW && mouseY >= bodyY && mouseY < bodyY + bodyH) {
            catScrollOffset -= (int) (delta * 20);
            return true;
        }
        if (mouseX >= midX && mouseX < midX + midW && mouseY >= bodyY && mouseY < bodyY + bodyH) {
            scrollOffset -= (int) (delta * 26);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (searchBox != null && searchBox.isFocused()) {
            if (keyCode == 256) {
                searchBox.setFocused(false);
                return true;
            }
            return searchBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
