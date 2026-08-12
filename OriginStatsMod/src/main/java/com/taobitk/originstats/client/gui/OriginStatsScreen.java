package com.taobitk.originstats.client.gui;

import com.taobitk.originstats.network.EvolvePacket;
import com.taobitk.originstats.network.NetworkHandler;
import com.taobitk.originstats.network.ResetQuestsPacket;
import com.taobitk.originstats.network.SubmitQuestPacket;
import com.taobitk.originstats.network.SyncManaPacket;
import com.taobitk.originstats.network.SyncStatsPacket;
import com.taobitk.originstats.network.UnlockPassiveSlotPacket;
import com.taobitk.originstats.network.UpdateElementalWeightPacket;
import com.taobitk.originstats.network.UpdateMagicSkillSlotsPacket;
import com.taobitk.originstats.network.UpdateSummonerSettingsPacket;
import com.taobitk.originstats.network.UpgradeStatPacket;
import com.taobitk.originstats.stats.ElementalEffectConfigLoader;
import com.taobitk.originstats.stats.ElementalEffectDefinition;
import com.taobitk.originstats.stats.EvolutionConfigLoader;
import com.taobitk.originstats.stats.EvolutionDefinition;
import com.taobitk.originstats.stats.QuestConfigLoader;
import com.taobitk.originstats.stats.QuestDefinition;
import com.taobitk.originstats.stats.StatConfigLoader;
import com.taobitk.originstats.stats.StatDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

public class OriginStatsScreen extends Screen {
    private static final int PANEL_WIDTH = 320;
    private static final int PANEL_HEIGHT = 250;
    private static final int ROW_HEIGHT = 21;
    private static final int ELEMENT_ROW_HEIGHT = 38;

    private int activeTab = 0; // 0 = Stats, 1 = Evolutions, 2 = Special Class Tab
    private int scrollOffset = 0;

    private int popupTargetSlot = 0;
    private int summonerModalType = 0; // 0 = Closed, 1 = Đội Hình (Mix Đệ), 2 = Giáp, 3 = Tay Phải, 4 = Tay Trái

    public OriginStatsScreen() {
        super(Component.literal("Origin Stats"));
    }

    @Override
    protected void init() {
        super.init();
        this.clearWidgets();

        int panelX = (this.width - PANEL_WIDTH) / 2;
        int panelY = (this.height - PANEL_HEIGHT) / 2;

        boolean isElementalArcher = "tier2_elemental_archer"
                .equalsIgnoreCase(SyncStatsPacket.ClientStatsCache.getEvolvedClass());
        boolean isSummonerLord = "tier2_summoner_lord"
                .equalsIgnoreCase(SyncStatsPacket.ClientStatsCache.getEvolvedClass());

        // --- 4 Nút Chuyển Tab Bằng Icon ---
        Button tab0Btn = Button.builder(Component.literal(""), btn -> {
            activeTab = 0;
            scrollOffset = 0;
            popupTargetSlot = 0;
            this.init();
        }).pos(panelX + 15, panelY + 22).size(28, 20).build();

        Button tab1Btn = Button.builder(Component.literal(""), btn -> {
            activeTab = 1;
            scrollOffset = 0;
            popupTargetSlot = 0;
            this.init();
        }).pos(panelX + 48, panelY + 22).size(28, 20).build();

        Button tab2Btn = Button.builder(Component.literal(""), btn -> {
            activeTab = 2;
            scrollOffset = 0;
            popupTargetSlot = 0;
            this.init();
        }).pos(panelX + 81, panelY + 22).size(28, 20).build();

        Button tab3Btn = Button.builder(Component.literal(""), btn -> {
            activeTab = 3;
            scrollOffset = 0;
            popupTargetSlot = 0;
            this.init();
        }).pos(panelX + 114, panelY + 22).size(28, 20).build();

        this.addRenderableWidget(tab0Btn);
        this.addRenderableWidget(tab1Btn);
        this.addRenderableWidget(tab2Btn);
        this.addRenderableWidget(tab3Btn);

        // --- Tab 0: Nút Nâng Điểm ---
        if (activeTab == 0) {
            List<StatDefinition> stats = getFilteredStats();
            int startY = panelY + 62;
            int topLimit = panelY + 58;
            int bottomLimit = panelY + PANEL_HEIGHT - 5;

            for (int i = 0; i < stats.size(); i++) {
                StatDefinition stat = stats.get(i);
                int yPos = startY + i * ROW_HEIGHT - scrollOffset;

                if (yPos >= topLimit && (yPos + 18) <= bottomLimit) {
                    int level = SyncStatsPacket.ClientStatsCache.getLevel(stat.getId());
                    boolean isMax = stat.getMaxLevel() > 0 && level >= stat.getMaxLevel();
                    String buttonText = isMax ? "MAX" : "+" + stat.getCostPerLevel() + " PTS";

                    Button btn = Button.builder(
                            Component.literal(buttonText),
                            button -> NetworkHandler.INSTANCE.sendToServer(new UpgradeStatPacket(stat.getId())))
                            .pos(panelX + PANEL_WIDTH - 80, yPos)
                            .size(68, 18)
                            .build();

                    btn.active = !isMax;
                    this.addRenderableWidget(btn);
                }
            }
        }
        // --- Tab 1: Cây Tiến Hóa ---
        else if (activeTab == 1) {
            String originClass = SyncStatsPacket.ClientStatsCache.getOriginClass();
            String currentEvolved = SyncStatsPacket.ClientStatsCache.getEvolvedClass();
            boolean hasEvolvedAny = currentEvolved != null && !currentEvolved.isEmpty();
            List<EvolutionDefinition> evolutions = EvolutionConfigLoader.getEvolutionsForClass(originClass);

            int startY = panelY + 54;
            int cardHeight = 85;
            int topLimit = panelY + 50;
            int bottomLimit = panelY + PANEL_HEIGHT - 10;

            for (int i = 0; i < evolutions.size(); i++) {
                EvolutionDefinition evo = evolutions.get(i);
                int yPos = startY + i * cardHeight - scrollOffset;

                if (yPos + cardHeight >= topLimit && yPos <= bottomLimit) {
                    boolean isAlreadyThisClass = currentEvolved.equalsIgnoreCase(evo.getTargetClass());
                    boolean canEvolve = !hasEvolvedAny && !evo.isComingSoon() && checkRequirementsMet(evo);

                    String btnText = evo.isComingSoon() ? "SẮP CÓ"
                            : (isAlreadyThisClass ? "ĐÃ CHỌN" : (canEvolve ? "CHỌN" : "KHOÁ"));

                    Button btn = Button.builder(
                            Component.literal(btnText),
                            button -> NetworkHandler.INSTANCE.sendToServer(new EvolvePacket(evo.getTargetClass())))
                            .pos(panelX + PANEL_WIDTH - 80, yPos + 30)
                            .size(65, 20)
                            .build();

                    btn.active = canEvolve;
                    this.addRenderableWidget(btn);
                }
            }
        }
        // --- Tab 2: Xạ Thủ Nguyên Tố ---
        else if (activeTab == 2 && isElementalArcher) {
            List<ElementalEffectDefinition> effects = ElementalEffectConfigLoader.getEffects();
            int startY = panelY + 80;

            for (int i = 0; i < effects.size(); i++) {
                ElementalEffectDefinition def = effects.get(i);
                int rowY = startY + i * ELEMENT_ROW_HEIGHT - scrollOffset;

                Button minusBtn = Button.builder(Component.literal("§c-1"), btn -> {
                    NetworkHandler.INSTANCE.sendToServer(new UpdateElementalWeightPacket(def.getId(), -1));
                }).pos(panelX + PANEL_WIDTH - 110, rowY + 4).size(30, 18).build();

                Button plusBtn = Button.builder(Component.literal("§a+1"), btn -> {
                    NetworkHandler.INSTANCE.sendToServer(new UpdateElementalWeightPacket(def.getId(), 1));
                }).pos(panelX + PANEL_WIDTH - 75, rowY + 4).size(30, 18).build();

                Button resetBtn = Button.builder(Component.literal("§70"), btn -> {
                    NetworkHandler.INSTANCE.sendToServer(new UpdateElementalWeightPacket(def.getId(), -9999));
                }).pos(panelX + PANEL_WIDTH - 40, rowY + 4).size(25, 18).build();

                this.addRenderableWidget(minusBtn);
                this.addRenderableWidget(plusBtn);
                this.addRenderableWidget(resetBtn);
            }
        }
        // --- Tab 2: Triệu Hồi Ma Vương ---
        else if (activeTab == 2 && isSummonerLord) {
            int startY = panelY + 76;

            // 1. Khoảng cách Teleport nút + / -
            Button distMinus = Button.builder(Component.literal("§c-5m"), btn -> {
                NetworkHandler.INSTANCE.sendToServer(new UpdateSummonerSettingsPacket(0, -5));
                this.init();
            }).pos(panelX + PANEL_WIDTH - 115, startY).size(45, 18).build();

            Button distPlus = Button.builder(Component.literal("§a+5m"), btn -> {
                NetworkHandler.INSTANCE.sendToServer(new UpdateSummonerSettingsPacket(0, 5));
                this.init();
            }).pos(panelX + PANEL_WIDTH - 65, startY).size(45, 18).build();

            this.addRenderableWidget(distMinus);
            this.addRenderableWidget(distPlus);

            // 2. Chế độ Di Chuyển nút toggle
            int mode = SyncStatsPacket.ClientStatsCache.getSummonerFollowMode();
            String modeText = (mode == 0) ? "§a[ DI CHUYỂN THEO BẠN ]" : "§e[ ĐỨNG YÊN TẠI CHỖ ]";
            Button modeBtn = Button.builder(Component.literal(modeText), btn -> {
                int nextMode = 1 - mode;
                SyncStatsPacket.ClientStatsCache.setSummonerFollowMode(nextMode);
                NetworkHandler.INSTANCE.sendToServer(new UpdateSummonerSettingsPacket(1, nextMode));
                this.init();
            }).pos(panelX + PANEL_WIDTH - 165, startY + 22).size(145, 18).build();

            this.addRenderableWidget(modeBtn);

            // 3. Chế độ Chiến Đấu nút toggle 3 trạng thái
            int stance = SyncStatsPacket.ClientStatsCache.getSummonerCombatStance();
            String stanceText = (stance == 0) ? "§c[ CHỦ ĐỘNG ]"
                    : ((stance == 1) ? "§e[ PHÒNG THỦ ]" : "§a[ HÒA BÌNH ]");
            Button stanceBtn = Button.builder(Component.literal(stanceText), btn -> {
                int nextStance = (stance + 1) % 3;
                SyncStatsPacket.ClientStatsCache.setSummonerCombatStance(nextStance);
                NetworkHandler.INSTANCE.sendToServer(new UpdateSummonerSettingsPacket(2, nextStance));
                this.init();
            }).pos(panelX + PANEL_WIDTH - 165, startY + 44).size(145, 18).build();

            this.addRenderableWidget(stanceBtn);

            // 4. Các nút MỞ POPUP MODAL TÙY CHỈNH BINH ĐOÀN
            int customY = startY + 82;

            // Modal 1: Phối Đội Hình
            Button mobModalBtn = Button.builder(Component.literal("§d[ PHỐI ĐỘI HÌNH... ]"), btn -> {
                this.summonerModalType = 1;
            }).pos(panelX + 15, customY).size(140, 18).build();
            this.addRenderableWidget(mobModalBtn);

            // Modal 2: Giáp Binh Lính
            Button armorModalBtn = Button.builder(Component.literal("§e[ BỘ GIÁP BINH LÍNH... ]"), btn -> {
                this.summonerModalType = 2;
            }).pos(panelX + 165, customY).size(140, 18).build();
            this.addRenderableWidget(armorModalBtn);

            // Modal 3: Vũ Khí Tay Phải
            Button mhModalBtn = Button.builder(Component.literal("§b[ VŨ KHÍ TAY PHẢI... ]"), btn -> {
                this.summonerModalType = 3;
            }).pos(panelX + 15, customY + 22).size(140, 18).build();
            this.addRenderableWidget(mhModalBtn);

            // Modal 4: Trang Bị Tay Trái
            Button ohModalBtn = Button.builder(Component.literal("§c[ TRANG BỊ TAY TRÁI... ]"), btn -> {
                this.summonerModalType = 4;
            }).pos(panelX + 165, customY + 22).size(140, 18).build();
            this.addRenderableWidget(ohModalBtn);
        }

        // --- Tab 3: Bảng Nhiệm Vụ Class ---
        if (activeTab == 3) {
            Button resetQuestsBtn = Button.builder(Component.literal("§e🔄 Reset"), btn -> {
                NetworkHandler.INSTANCE.sendToServer(new ResetQuestsPacket());
                this.init();
            }).pos(panelX + PANEL_WIDTH - 85, panelY + 58).size(70, 16).build();
            this.addRenderableWidget(resetQuestsBtn);

            int cardY = panelY + 86;
            for (int slot = 0; slot < 3; slot++) {
                final int currentSlot = slot;
                String qId = (slot == 0) ? SyncStatsPacket.ClientStatsCache.getQuest1Id()
                        : (slot == 1) ? SyncStatsPacket.ClientStatsCache.getQuest2Id()
                                : SyncStatsPacket.ClientStatsCache.getQuest3Id();
                boolean qComp = (slot == 0) ? SyncStatsPacket.ClientStatsCache.isQuest1Completed()
                        : (slot == 1) ? SyncStatsPacket.ClientStatsCache.isQuest2Completed()
                                : SyncStatsPacket.ClientStatsCache.isQuest3Completed();

                if (!qId.isEmpty()) {
                    QuestDefinition qDef = QuestConfigLoader.getQuestById(qId);
                    if (qDef != null) {
                        int slotY = cardY + (slot * 50);
                        String btnLabel = qComp ? "§a✔ HOÀN THÀNH"
                                : ("SUBMIT_ITEM".equalsIgnoreCase(qDef.getType()) ? "§b[ 📦 NỘP ĐỒ ]"
                                        : "§e[ XÁC NHẬN ]");
                        Button actionBtn = Button.builder(Component.literal(btnLabel), btn -> {
                            if (!qComp) {
                                NetworkHandler.INSTANCE.sendToServer(new SubmitQuestPacket(currentSlot));
                                this.init();
                            }
                        }).pos(panelX + PANEL_WIDTH - 125, slotY + 22).size(105, 18).build();
                        actionBtn.active = !qComp;
                        this.addRenderableWidget(actionBtn);
                    }
                }
            }
        }
    }

    private List<StatDefinition> getFilteredStats() {
        String effectiveClass = SyncStatsPacket.ClientStatsCache.getEffectiveClass();
        String originClass = SyncStatsPacket.ClientStatsCache.getOriginClass();
        boolean isEvolved = effectiveClass != null && !effectiveClass.isEmpty()
                && !effectiveClass.equalsIgnoreCase(originClass);

        List<StatDefinition> filtered = new ArrayList<>();
        for (StatDefinition stat : StatConfigLoader.getAllStats()) {
            if (stat.isAllowedForClass(effectiveClass)) {
                int level = SyncStatsPacket.ClientStatsCache.getLevel(stat.getId());
                boolean isMax = stat.getMaxLevel() > 0 && level >= stat.getMaxLevel();

                // Ẩn các stat sơ cấp Tier 1 (maxLevel <= 5) đã nâng MAX sau khi tiến hóa Class
                if (isEvolved && isMax && stat.getMaxLevel() <= 5) {
                    continue;
                }
                filtered.add(stat);
            }
        }
        return filtered;
    }

    private boolean checkRequirementsMet(EvolutionDefinition evo) {
        if (evo == null)
            return false;

        if (evo.getRequiredStatsMaxed() != null) {
            for (String statId : evo.getRequiredStatsMaxed()) {
                StatDefinition def = StatConfigLoader.getStat(statId);
                if (def != null) {
                    int level = SyncStatsPacket.ClientStatsCache.getLevel(statId);
                    if (level < def.getMaxLevel())
                        return false;
                }
            }
        }

        if (evo.getRequiredItems() != null && Minecraft.getInstance().player != null) {
            Inventory inv = Minecraft.getInstance().player.getInventory();
            for (EvolutionDefinition.ItemRequirement req : evo.getRequiredItems()) {
                ResourceLocation itemRl = new ResourceLocation(req.getItem());
                Item targetItem = ForgeRegistries.ITEMS.getValue(itemRl);
                if (targetItem == null)
                    continue;

                int count = 0;
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack stack = inv.getItem(i);
                    if (stack.getItem() == targetItem) {
                        count += stack.getCount();
                    }
                }
                if (count < req.getCount())
                    return false;
            }
        }

        return true;
    }

    private ResourceLocation getSkillIcon(String skillId) {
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

    private String getSkillName(String skillId) {
        if ("fire".equalsIgnoreCase(skillId))
            return "🔥 Ma Hỏa";
        if ("frost".equalsIgnoreCase(skillId))
            return "🧊 Băng Sương";
        if ("truedmg".equalsIgnoreCase(skillId))
            return "⚡ Sát Thương Chuẩn";
        if ("steal".equalsIgnoreCase(skillId))
            return "🩸 Tước Đoạt";
        return "Trống";
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int panelX = (this.width - PANEL_WIDTH) / 2;
        int panelY = (this.height - PANEL_HEIGHT) / 2;

        // Nếu Popup đang mở, xử lý click vào Popup
        if (popupTargetSlot > 0) {
            int popupW = 250;
            int popupH = 175;
            int popupX = panelX + (PANEL_WIDTH - popupW) / 2;
            int popupY = panelY + (PANEL_HEIGHT - popupH) / 2;

            String[] skills = { "fire", "frost", "truedmg", "steal", "" };
            for (int i = 0; i < skills.length; i++) {
                int itemY = popupY + 26 + i * 28;
                if (mouseX >= popupX + 8 && mouseX <= popupX + popupW - 8 && mouseY >= itemY && mouseY <= itemY + 25) {
                    // Chọn skill tương ứng
                    NetworkHandler.INSTANCE.sendToServer(new UpdateMagicSkillSlotsPacket(popupTargetSlot, skills[i]));
                    popupTargetSlot = 0;
                    this.init();
                    return true;
                }
            }

            // Click ngoài popup để đóng
            if (mouseX < popupX || mouseX > popupX + popupW || mouseY < popupY || mouseY > popupY + popupH) {
                popupTargetSlot = 0;
                return true;
            }
            return true;
        }

        // Xử lý Popup Modal của Triệu Hồi Ma Vương
        if (summonerModalType > 0) {
            int popupW = 250;
            int popupH = 175;
            int popupX = panelX + (PANEL_WIDTH - popupW) / 2;
            int popupY = panelY + (PANEL_HEIGHT - popupH) / 2;

            int unlockLvl = SyncStatsPacket.ClientStatsCache.getLevel("summoner_pet_unlock");

            // Click nút Đóng [X] (Góc trên bên phải popup)
            if (mouseX >= popupX + popupW - 30 && mouseX <= popupX + popupW - 6 && mouseY >= popupY + 4
                    && mouseY <= popupY + 20) {
                summonerModalType = 0;
                this.init();
                return true;
            }

            // Modal 1: Phối Đội Hình (Mix Mob)
            if (summonerModalType == 1) {
                int countLvl = SyncStatsPacket.ClientStatsCache.getLevel("summoner_pet_count");
                int maxMinionCount = Math.min(3, 1 + countLvl);
                int total = SyncStatsPacket.ClientStatsCache.getSummonerZombieCount()
                        + SyncStatsPacket.ClientStatsCache.getSummonerSkeletonCount()
                        + SyncStatsPacket.ClientStatsCache.getSummonerWitherSkeletonCount()
                        + SyncStatsPacket.ClientStatsCache.getSummonerPiglinBruteCount();

                int[] reqs = { 0, 0, 2, 3 };
                int[] settingTypes = { 3, 4, 5, 6 };

                for (int i = 0; i < 4; i++) {
                    int rowY = popupY + 30 + i * 32;
                    if (unlockLvl >= reqs[i]) {
                        if (mouseY >= rowY + 4 && mouseY <= rowY + 24) {
                            if (mouseX >= popupX + 170 && mouseX <= popupX + 195) { // Nút -
                                NetworkHandler.INSTANCE
                                        .sendToServer(new UpdateSummonerSettingsPacket(settingTypes[i], -1));
                                this.init();
                                return true;
                            } else if (mouseX >= popupX + 200 && mouseX <= popupX + 225) { // Nút +
                                if (total < maxMinionCount) {
                                    NetworkHandler.INSTANCE
                                            .sendToServer(new UpdateSummonerSettingsPacket(settingTypes[i], 1));
                                    this.init();
                                }
                                return true;
                            }
                        }
                    }
                }
            }
            // Modal 2: Bộ Giáp Binh Lính
            else if (summonerModalType == 2) {
                int[] reqLvls = { 0, 3, 5, 6, 7 };
                for (int i = 0; i < 5; i++) {
                    int itemY = popupY + 28 + i * 26;
                    if (mouseX >= popupX + 12 && mouseX <= popupX + popupW - 12 && mouseY >= itemY
                            && mouseY <= itemY + 22) {
                        if (unlockLvl >= reqLvls[i]) {
                            NetworkHandler.INSTANCE.sendToServer(new UpdateSummonerSettingsPacket(7, i));
                            summonerModalType = 0;
                            this.init();
                            return true;
                        }
                    }
                }
            }
            // Modal 3: Vũ Khí Tay Phải
            else if (summonerModalType == 3) {
                int[] reqLvls = { 0, 4, 4, 8 };
                for (int i = 0; i < 4; i++) {
                    int itemY = popupY + 32 + i * 28;
                    if (mouseX >= popupX + 12 && mouseX <= popupX + popupW - 12 && mouseY >= itemY
                            && mouseY <= itemY + 24) {

                        if (unlockLvl >= reqLvls[i]) {
                            NetworkHandler.INSTANCE.sendToServer(new UpdateSummonerSettingsPacket(8, i));
                            summonerModalType = 0;
                            this.init();
                            return true;

                        }
                    }
                }
            }
            // Modal 4: Trang Bị Tay Trái
            else if (summonerModalType == 4) {
                int[] reqLvls = { 0, 9, 10 };
                for (int i = 0; i < 3; i++) {
                    int itemY = popupY + 36 + i * 32;
                    if (mouseX >= popupX + 12 && mouseX <= popupX + popupW - 12 && mouseY >= itemY
                            && mouseY <= itemY + 28) {
                        if (unlockLvl >= reqLvls[i]) {
                            NetworkHandler.INSTANCE.sendToServer(new UpdateSummonerSettingsPacket(9, i));
                            summonerModalType = 0;
                            this.init();
                            return true;
                        }
                    }
                }
            }

            // Click ngoài Modal để đóng
            if (mouseX < popupX || mouseX > popupX + popupW || mouseY < popupY || mouseY > popupY + popupH) {
                summonerModalType = 0;
                this.init();
                return true;
            }
            return true;
        }

        // Xử lý click vào các ô Slot Box trong Tab [ MA THUẬT ]
        boolean isMagicAssassin = "tier2_magic_assassin"
                .equalsIgnoreCase(SyncStatsPacket.ClientStatsCache.getEvolvedClass());
        if (activeTab == 2 && isMagicAssassin) {
            int boxY = panelY + 115;
            int boxW = 42;
            int boxH = 42;

            // 1. Slot Active 1 (Phím Z)
            if (mouseX >= panelX + 30 && mouseX <= panelX + 30 + boxW && mouseY >= boxY && mouseY <= boxY + boxH) {
                popupTargetSlot = 1;
                return true;
            }
            // 2. Slot Active 2 (Phím X)
            if (mouseX >= panelX + 85 && mouseX <= panelX + 85 + boxW && mouseY >= boxY && mouseY <= boxY + boxH) {
                popupTargetSlot = 2;
                return true;
            }

            // 3. Slot Passive 1
            if (mouseX >= panelX + 160 && mouseX <= panelX + 160 + boxW && mouseY >= boxY && mouseY <= boxY + boxH) {
                popupTargetSlot = 3;
                return true;
            }

            int unlocked = SyncStatsPacket.ClientStatsCache.getUnlockedPassiveSlots();

            // 4. Slot Passive 2
            if (mouseX >= panelX + 210 && mouseX <= panelX + 210 + boxW && mouseY >= boxY && mouseY <= boxY + boxH) {
                if (unlocked >= 2) {
                    popupTargetSlot = 4;
                } else {
                    NetworkHandler.INSTANCE.sendToServer(new UnlockPassiveSlotPacket());
                }
                return true;
            }

            // 5. Slot Passive 3
            if (mouseX >= panelX + 260 && mouseX <= panelX + 260 + boxW && mouseY >= boxY && mouseY <= boxY + boxH) {
                if (unlocked >= 3) {
                    popupTargetSlot = 5;
                } else if (unlocked == 2) {
                    NetworkHandler.INSTANCE.sendToServer(new UnlockPassiveSlotPacket());
                }
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (popupTargetSlot > 0)
            return true;

        if (delta != 0) {
            this.scrollOffset -= (int) (delta * 12);
            if (this.scrollOffset < 0)
                this.scrollOffset = 0;

            int maxScroll = 0;
            if (activeTab == 0) {
                int contentHeight = getFilteredStats().size() * ROW_HEIGHT;
                maxScroll = Math.max(0, contentHeight - (PANEL_HEIGHT - 80));
            } else if (activeTab == 1) {
                String originClass = SyncStatsPacket.ClientStatsCache.getOriginClass();
                int contentHeight = EvolutionConfigLoader.getEvolutionsForClass(originClass).size() * 85;
                maxScroll = Math.max(0, contentHeight - (PANEL_HEIGHT - 60));
            } else if (activeTab == 2
                    && SyncStatsPacket.ClientStatsCache.getEvolvedClass().equalsIgnoreCase("tier2_elemental_archer")) {
                int contentHeight = ElementalEffectConfigLoader.getEffects().size() * ELEMENT_ROW_HEIGHT;
                maxScroll = Math.max(0, contentHeight - (PANEL_HEIGHT - 80));
            }

            if (this.scrollOffset > maxScroll) {
                this.scrollOffset = maxScroll;
            }

            this.init();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Tự động BẬT / TẮT hiển thị các nút registered Widget theo trạng thái Popup
        for (net.minecraft.client.gui.components.Renderable w : this.renderables) {
            if (w instanceof Button b) {
                b.visible = (popupTargetSlot == 0 && summonerModalType == 0);
            }
        }

        this.renderBackground(graphics);

        int panelX = (this.width - PANEL_WIDTH) / 2;
        int panelY = (this.height - PANEL_HEIGHT) / 2;

        graphics.fill(panelX, panelY, panelX + PANEL_WIDTH, panelY + PANEL_HEIGHT, 0xF0101010);
        graphics.fill(panelX + 2, panelY + 2, panelX + PANEL_WIDTH - 2, panelY + PANEL_HEIGHT - 2, 0xF0050505);

        String activeClassStr = SyncStatsPacket.ClientStatsCache.getEffectiveClass().toUpperCase();
        graphics.drawCenteredString(this.font, Component.literal("§f✦ ORIGIN STATS - " + activeClassStr + " ✦"),
                panelX + PANEL_WIDTH / 2, panelY + 8, 0xFFFF55);

        int points = SyncStatsPacket.ClientStatsCache.getStatPoints();
        graphics.drawString(this.font,
                Component.literal("§eĐiểm Chỉ Số (SP): §c" + points + " PTS §7(Kiếm từ Nhiệm Vụ Class)"),
                panelX + 15, panelY + 44, 0xFFFFFF, false);

        graphics.fill(panelX + 10, panelY + 56, panelX + PANEL_WIDTH - 10, panelY + 57, 0xFF444444);

        // --- Render Icons & Outlines cho 4 Tab Buttons ---
        int tabX0 = panelX + 15;
        int tabX1 = panelX + 48;
        int tabX2 = panelX + 81;
        int tabX3 = panelX + 114;
        int tabY = panelY + 22;

        boolean isElementalArcher = "tier2_elemental_archer"
                .equalsIgnoreCase(SyncStatsPacket.ClientStatsCache.getEvolvedClass());
        boolean isSummonerLord = "tier2_summoner_lord"
                .equalsIgnoreCase(SyncStatsPacket.ClientStatsCache.getEvolvedClass());
        boolean isHighLord = "tier2_high_lord"
                .equalsIgnoreCase(SyncStatsPacket.ClientStatsCache.getEvolvedClass());
        boolean isMagicAssassin = "tier2_magic_assassin"
                .equalsIgnoreCase(SyncStatsPacket.ClientStatsCache.getEvolvedClass());

        graphics.renderItem(new ItemStack(Items.EXPERIENCE_BOTTLE), tabX0 + 6, tabY + 2);
        if (activeTab == 0)
            graphics.renderOutline(tabX0, tabY, 28, 20, 0xFFFFCC00);

        graphics.renderItem(new ItemStack(Items.NETHER_STAR), tabX1 + 6, tabY + 2);
        if (activeTab == 1)
            graphics.renderOutline(tabX1, tabY, 28, 20, 0xFFFFCC00);

        Item tab2Item = Items.IRON_SWORD;
        if (isSummonerLord)
            tab2Item = Items.WITHER_SKELETON_SKULL;
        else if (isHighLord)
            tab2Item = Items.GOLDEN_CHESTPLATE;
        else if (isElementalArcher)
            tab2Item = Items.BOW;
        else if (isMagicAssassin)
            tab2Item = Items.DIAMOND_SWORD;
        graphics.renderItem(new ItemStack(tab2Item), tabX2 + 6, tabY + 2);
        if (activeTab == 2)
            graphics.renderOutline(tabX2, tabY, 28, 20, 0xFFFFCC00);

        graphics.renderItem(new ItemStack(Items.TARGET), tabX3 + 6, tabY + 2);
        if (activeTab == 3)
            graphics.renderOutline(tabX3, tabY, 28, 20, 0xFFFFCC00);

        // --- Tab 0: Nâng Điểm ---
        if (activeTab == 0) {
            List<StatDefinition> stats = getFilteredStats();
            int startY = panelY + 62;
            graphics.enableScissor(panelX + 5, panelY + 58, panelX + PANEL_WIDTH - 5, panelY + PANEL_HEIGHT - 5);

            for (int i = 0; i < stats.size(); i++) {
                StatDefinition stat = stats.get(i);
                int rowY = startY + i * ROW_HEIGHT - scrollOffset;

                Item iconItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(stat.getIcon()));
                if (iconItem != null) {
                    graphics.renderItem(new ItemStack(iconItem), panelX + 15, rowY + 1);
                }

                int level = SyncStatsPacket.ClientStatsCache.getLevel(stat.getId());
                String maxStr = stat.getMaxLevel() > 0 ? "/" + stat.getMaxLevel() : "";
                String line = String.format("%s §e(Cấp %d%s)", stat.getName(), level, maxStr);

                graphics.drawString(this.font, Component.literal(line), panelX + 38, rowY + 5, 0xFFFFFF, false);
            }
            graphics.disableScissor();
        }
        // --- Tab 1: Tiến Hóa ---
        else if (activeTab == 1) {
            String originClass = SyncStatsPacket.ClientStatsCache.getOriginClass();
            List<EvolutionDefinition> evolutions = EvolutionConfigLoader.getEvolutionsForClass(originClass);

            int startY = panelY + 54;
            int cardHeight = 85;

            graphics.enableScissor(panelX + 5, panelY + 46, panelX + PANEL_WIDTH - 5, panelY + PANEL_HEIGHT - 5);

            for (int i = 0; i < evolutions.size(); i++) {
                EvolutionDefinition evo = evolutions.get(i);
                int cardY = startY + i * cardHeight - scrollOffset;

                graphics.fill(panelX + 10, cardY, panelX + PANEL_WIDTH - 10, cardY + cardHeight - 5, 0x88222222);

                Item iconItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(evo.getIcon()));
                if (iconItem != null) {
                    graphics.renderItem(new ItemStack(iconItem), panelX + 15, cardY + 6);
                }

                graphics.drawString(this.font, Component.literal("§e§l" + evo.getName()), panelX + 38, cardY + 6,
                        0xFFFFFF, false);
                graphics.drawString(this.font, Component.literal("§7" + evo.getDescription()), panelX + 15, cardY + 24,
                        0xAAAAAA, false);

                int reqY = cardY + 36;
                if (!evo.isComingSoon()) {
                    if (evo.getRequiredStatsMaxed() != null) {
                        for (String statId : evo.getRequiredStatsMaxed()) {
                            StatDefinition def = StatConfigLoader.getStat(statId);
                            if (def != null) {
                                int level = SyncStatsPacket.ClientStatsCache.getLevel(statId);
                                boolean ok = level >= def.getMaxLevel();
                                String checkStr = (ok ? "§a[✓]" : "§c[✗]") + " §fMax " + def.getName() + " (" + level
                                        + "/" + def.getMaxLevel() + ")";
                                graphics.drawString(this.font, Component.literal(checkStr), panelX + 25, reqY, 0xFFFFFF,
                                        false);
                                reqY += 10;
                            }
                        }
                    }

                    if (evo.getRequiredItems() != null && Minecraft.getInstance().player != null) {
                        Inventory inv = Minecraft.getInstance().player.getInventory();
                        for (EvolutionDefinition.ItemRequirement req : evo.getRequiredItems()) {
                            ResourceLocation itemRl = new ResourceLocation(req.getItem());
                            Item targetItem = ForgeRegistries.ITEMS.getValue(itemRl);
                            if (targetItem == null)
                                continue;

                            int count = 0;
                            for (int k = 0; k < inv.getContainerSize(); k++) {
                                ItemStack stack = inv.getItem(k);
                                if (stack.getItem() == targetItem) {
                                    count += stack.getCount();
                                }
                            }
                            boolean ok = count >= req.getCount();
                            String itemCheckStr = (ok ? "§a[✓]" : "§c[✗]") + " §f" + req.getCount() + "x "
                                    + targetItem.getDescription().getString() + " §7(Có: " + count + ")";
                            graphics.drawString(this.font, Component.literal(itemCheckStr), panelX + 25, reqY, 0xFFFFFF,
                                    false);
                            reqY += 10;
                        }
                    }
                }
            }

            graphics.disableScissor();
        }
        // --- Tab 2: Xạ Thủ Nguyên Tố ---
        else if (activeTab == 2
                && SyncStatsPacket.ClientStatsCache.getEvolvedClass().equalsIgnoreCase("tier2_elemental_archer")) {
            graphics.drawString(this.font, Component.literal("§b§l★ CẤU HÌNH TỶ LỆ BẮN TÊN NGUYÊN TỐ ★"), panelX + 15,
                    panelY + 62, 0xFFFFFF, false);
            graphics.drawString(this.font,
                    Component.literal("§7Bắn tên tiêu hao 10 Mana/phát. Tỷ lệ được tính theo trọng số:"), panelX + 15,
                    panelY + 74, 0xCCCCCC, false);

            List<ElementalEffectDefinition> effects = ElementalEffectConfigLoader.getEffects();

            int totalW = 0;
            for (ElementalEffectDefinition e : effects) {
                totalW += SyncManaPacket.ClientManaCache.getWeight(e.getId());
            }

            int startY = panelY + 88;
            graphics.enableScissor(panelX + 5, panelY + 84, panelX + PANEL_WIDTH - 5, panelY + PANEL_HEIGHT - 8);

            for (int i = 0; i < effects.size(); i++) {
                ElementalEffectDefinition def = effects.get(i);
                int rowY = startY + i * ELEMENT_ROW_HEIGHT - scrollOffset;

                int w = SyncManaPacket.ClientManaCache.getWeight(def.getId());
                float pct = (totalW > 0) ? (w * 100.0f / totalW) : 0.0f;
                String rowText = String.format("%s: §e%d điểm §f(§a%.1f%%§f)", def.getName(), w, pct);
                graphics.drawString(this.font, Component.literal(rowText), panelX + 15, rowY + 8, def.getColorInt(),
                        false);
            }

            graphics.disableScissor();
        }
        // --- Tab 2: Triệu Hồi Ma Vương ---
        else if (activeTab == 2
                && SyncStatsPacket.ClientStatsCache.getEvolvedClass().equalsIgnoreCase("tier2_summoner_lord")) {
            graphics.drawString(this.font, Component.literal("§d§l★ BẢNG ĐIỀU KHIỂN BINH ĐOÀN MA VƯƠNG ★"), panelX + 15,
                    panelY + 62, 0xFFFFFF, false);

            int startY = panelY + 76;

            // 1. Khoảng cách Teleport
            int dist = SyncStatsPacket.ClientStatsCache.getSummonerTeleportDist();
            graphics.drawString(this.font, Component.literal("§fKhoảng Cách Teleport: §e" + dist + " mét"), panelX + 15,
                    startY + 4, 0xFFFFFF, false);

            // 2. Chế độ Di Chuyển
            graphics.drawString(this.font, Component.literal("§fChế Độ Di Chuyển:"), panelX + 15, startY + 26, 0xFFFFFF,
                    false);

            // 3. Chế độ Chiến Đấu
            graphics.drawString(this.font, Component.literal("§fChế Độ Chiến Đấu:"), panelX + 15, startY + 48, 0xFFFFFF,
                    false);

            // 4. Tùy chỉnh Binh Trang Quân Đoàn (Hiển thị tóm tắt thông số)
            graphics.drawString(this.font, Component.literal("§e✦ TÙY CHỈNH BINH TRANG & ĐỘI HÌNH:"), panelX + 15,
                    startY + 68, 0xFFCC00, false);

            int zCnt = SyncStatsPacket.ClientStatsCache.getSummonerZombieCount();
            int skCnt = SyncStatsPacket.ClientStatsCache.getSummonerSkeletonCount();
            int wCnt = SyncStatsPacket.ClientStatsCache.getSummonerWitherSkeletonCount();
            int pCnt = SyncStatsPacket.ClientStatsCache.getSummonerPiglinBruteCount();
            int countLvl = SyncStatsPacket.ClientStatsCache.getLevel("summoner_pet_count");
            int maxMinionCount = Math.min(3, 1 + countLvl);
            int total = zCnt + skCnt + wCnt + pCnt;

            int curArmor = SyncStatsPacket.ClientStatsCache.getSummonerSelectedArmor();
            String[] armorShort = { "Không", "Sắt", "Vàng", "Kim Cương", "Netherite" };

            int curMh = SyncStatsPacket.ClientStatsCache.getSummonerSelectedMainhand();
            String[] mhShort = { "Tay Không", "Kiếm Sắt", "Kiếm KC", "Kiếm Tinh Tú" };

            int curOh = SyncStatsPacket.ClientStatsCache.getSummonerSelectedOffhand();
            String[] ohShort = { "Không", "Khiên", "TNT" };

            graphics.drawString(
                    this.font, Component.literal("§fĐội Hình: §d" + total + "/" + maxMinionCount + " Đệ §7(Z:" + zCnt
                            + " S:" + skCnt + " W:" + wCnt + " P:" + pCnt + ")"),
                    panelX + 15, startY + 128, 0xFFFFFF, false);
            graphics.drawString(this.font,
                    Component.literal("§fGiáp: §e" + armorShort[Math.min(curArmor, 4)] + " §7| §fVũ Khí: §b"
                            + mhShort[Math.min(curMh, 3)] + " §7| §fTay Trái: §c" + ohShort[Math.min(curOh, 2)]),
                    panelX + 15, startY + 140, 0xFFFFFF, false);

            graphics.drawString(this.font,
                    Component.literal("§7(Ấn phím [Z] để thi triển Kỹ Năng Triệu Hồi - 50 Mana)"), panelX + 15,
                    startY + 154, 0xAAAAAA, false);
        }
        // --- Tab 2: Sát Thủ Ma Thuật (Giao diện Khung Ô Slot Box & Popup) ---
        else if (activeTab == 2
                && SyncStatsPacket.ClientStatsCache.getEvolvedClass().equalsIgnoreCase("tier2_magic_assassin")) {

            graphics.drawString(this.font, Component.literal("§c§l★ BẢNG GÁN KỸ NĂNG MA THUẬT ★"), panelX + 15,
                    panelY + 62, 0xFFFFFF, false);
            graphics.drawString(this.font, Component.literal("§7Click vào ô Slot để mở Popup chọn kỹ năng:"),
                    panelX + 15,
                    panelY + 74, 0xAAAAAA, false);

            int boxY = panelY + 115;
            int boxW = 42;
            int boxH = 42;

            // --- Phần 1: Active Slots ---
            graphics.drawString(this.font, Component.literal("⚔️ CHỦ ĐỘNG:"), panelX + 30, panelY + 96, 0xFFCC00,
                    false);

            String active1 = SyncStatsPacket.ClientStatsCache.getActiveSkill1();
            String active2 = SyncStatsPacket.ClientStatsCache.getActiveSkill2();

            String k1 = com.taobitk.originstats.client.KeyBindings.MAGIC_SKILL_1_KEY.getTranslatedKeyMessage()
                    .getString().toUpperCase();
            String k2 = com.taobitk.originstats.client.KeyBindings.MAGIC_SKILL_2_KEY.getTranslatedKeyMessage()
                    .getString().toUpperCase();

            // Render Slot 1 Box
            renderSlotBox(graphics, panelX + 30, boxY, boxW, boxH, active1, "Slot 1 [" + k1 + "]");
            // Render Slot 2 Box
            renderSlotBox(graphics, panelX + 85, boxY, boxW, boxH, active2, "Slot 2 [" + k2 + "]");

            // --- Phần 2: Passive Slots ---
            graphics.drawString(this.font, Component.literal("🗡️ BỊ ĐỘNG (ĐÁNH THƯỜNG):"), panelX + 160, panelY + 96,
                    0x55FF55, false);

            int unlocked = SyncStatsPacket.ClientStatsCache.getUnlockedPassiveSlots();
            String pass1 = SyncStatsPacket.ClientStatsCache.getPassiveSkill1();
            String pass2 = SyncStatsPacket.ClientStatsCache.getPassiveSkill2();
            String pass3 = SyncStatsPacket.ClientStatsCache.getPassiveSkill3();

            // Slot Passive 1 (Mở sẵn)
            renderSlotBox(graphics, panelX + 160, boxY, boxW, boxH, pass1, "Passive 1");

            // Slot Passive 2
            if (unlocked >= 2) {
                renderSlotBox(graphics, panelX + 210, boxY, boxW, boxH, pass2, "Passive 2");
            } else {
                renderLockedBox(graphics, panelX + 210, boxY, boxW, boxH, "Khóa (+10 Pts)");
            }

            // Slot Passive 3
            if (unlocked >= 3) {
                renderSlotBox(graphics, panelX + 260, boxY, boxW, boxH, pass3, "Passive 3");
            } else {
                renderLockedBox(graphics, panelX + 260, boxY, boxW, boxH, "Khóa (+10 Pts)");
            }

            // Chú thích chi tiết bên dưới
            graphics.drawString(this.font,
                    Component.literal(
                            "§e✦ Slot 1 & 2: §fẤn Phím [" + k1 + "] & [" + k2 + "] để thi triển chiêu Chủ Động"),
                    panelX + 15, panelY + 175, 0xCCCCCC, false);
            graphics.drawString(this.font,
                    Component.literal("§a✦ Passive Slots: §fKích hoạt hiệu ứng tương ứng khi chém đòn thường"),
                    panelX + 15, panelY + 188, 0x888888, false);
        }
        // --- Tab 3: Bảng Nhiệm Vụ & Thử Thách Class (3 Slot Active) ---
        else if (activeTab == 3) {
            graphics.drawString(this.font, Component.literal("§e§l★ BẢNG NHIỆM VỤ CLASS (3 SLOT ACTIVE) ★"),
                    panelX + 15,
                    panelY + 62, 0xFFCC00, false);

            int ptsEarned = SyncStatsPacket.ClientStatsCache.getQuestPointsEarned();
            int currentStatPts = SyncStatsPacket.ClientStatsCache.getStatPoints();
            graphics.drawString(this.font,
                    Component.literal("§7Tích lũy Quest: §a" + ptsEarned + " PTS §7| Điểm hiện tại (SP): §e"
                            + currentStatPts + " PTS"),
                    panelX + 15, panelY + 76, 0xAAAAAA, false);

            int cardY = panelY + 86;
            int cardW = PANEL_WIDTH - 30;
            int cardH = 46;

            for (int slot = 0; slot < 3; slot++) {
                int y = cardY + (slot * 50);
                String qId = (slot == 0) ? SyncStatsPacket.ClientStatsCache.getQuest1Id()
                        : (slot == 1) ? SyncStatsPacket.ClientStatsCache.getQuest2Id()
                                : SyncStatsPacket.ClientStatsCache.getQuest3Id();
                boolean qComp = (slot == 0) ? SyncStatsPacket.ClientStatsCache.isQuest1Completed()
                        : (slot == 1) ? SyncStatsPacket.ClientStatsCache.isQuest2Completed()
                                : SyncStatsPacket.ClientStatsCache.isQuest3Completed();

                graphics.fill(panelX + 15, y, panelX + 15 + cardW, y + cardH, 0x88141420);
                graphics.fill(panelX + 17, y + 2, panelX + 13 + cardW, y + cardH - 2, 0x88080812);
                graphics.renderOutline(panelX + 15, y, cardW, cardH, qComp ? 0xFF55FF55 : 0xFF444455);

                if (qId.isEmpty()) {
                    graphics.drawString(this.font,
                            Component.literal("§7[ Slot " + (slot + 1) + " ] Trống (Bấm Reset để nhận Quest)"),
                            panelX + 25, y + 18, 0x888888, false);
                } else {
                    QuestDefinition qDef = QuestConfigLoader.getQuestById(qId);
                    if (qDef != null) {
                        graphics.drawString(this.font, Component.literal("§f" + qDef.getName()), panelX + 25, y + 6,
                                0xFFFFFF, false);
                        graphics.drawString(this.font, Component.literal("§7" + qDef.getDescription()), panelX + 25,
                                y + 18, 0xAAAAAA, false);

                        if ("SUBMIT_ITEM".equalsIgnoreCase(qDef.getType())) {
                            Item reqItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(qDef.getItem()));
                            int hasCount = 0;
                            if (Minecraft.getInstance().player != null && reqItem != null) {
                                Inventory inv = Minecraft.getInstance().player.getInventory();
                                for (int i = 0; i < inv.getContainerSize(); i++) {
                                    ItemStack stack = inv.getItem(i);
                                    if (stack.getItem() == reqItem)
                                        hasCount += stack.getCount();
                                }
                            }
                            String countStr = (hasCount >= qDef.getRequiredAmount() ? "§a" : "§c") + hasCount
                                    + "§7/§a"
                                    + qDef.getRequiredAmount();
                            graphics.drawString(this.font, Component.literal("Túi đồ: " + countStr), panelX + 25,
                                    y + 30, 0xFFFFFF, false);
                        } else if ("KILL_MOB".equalsIgnoreCase(qDef.getType())) {
                            int prog = (slot == 0) ? SyncStatsPacket.ClientStatsCache.getQuest1Progress()
                                    : (slot == 1) ? SyncStatsPacket.ClientStatsCache.getQuest2Progress()
                                            : SyncStatsPacket.ClientStatsCache.getQuest3Progress();
                            String progStr = (prog >= qDef.getRequiredAmount() ? "§a" : "§e") + prog + "§7/§a"
                                    + qDef.getRequiredAmount();
                            graphics.drawString(this.font, Component.literal("Tiến độ: " + progStr), panelX + 25,
                                    y + 30, 0xFFFFFF, false);
                        }

                        graphics.drawString(this.font, Component.literal("§e+" + qDef.getRewardPoints() + " PTS"),
                                panelX + cardW - 105, y + 6, 0xFFFF00, false);
                    }
                }
            }
        }

        super.render(graphics, mouseX, mouseY, partialTick);

        // --- Tooltip Hover Cho các Nút Tab Icon ---
        if (popupTargetSlot == 0 && summonerModalType == 0) {
            if (mouseX >= tabX0 && mouseX <= tabX0 + 28 && mouseY >= tabY && mouseY <= tabY + 20) {
                graphics.renderTooltip(this.font, Component.literal("§fChỉ Số Nhân Vật"), mouseX, mouseY);
            } else if (mouseX >= tabX1 && mouseX <= tabX1 + 28 && mouseY >= tabY && mouseY <= tabY + 20) {
                graphics.renderTooltip(this.font, Component.literal("§eTiến Hóa Nhánh Class"), mouseX, mouseY);
            } else if (mouseX >= tabX2 && mouseX <= tabX2 + 28 && mouseY >= tabY && mouseY <= tabY + 20) {
                graphics.renderTooltip(this.font, Component.literal("§bKỹ Năng Chuyên Ngành"), mouseX, mouseY);
            } else if (mouseX >= tabX3 && mouseX <= tabX3 + 28 && mouseY >= tabY && mouseY <= tabY + 20) {
                graphics.renderTooltip(this.font, Component.literal("§cNhiệm Vụ & Thử Thách Class"), mouseX, mouseY);
            } else if (activeTab == 3) {
                int btnX = panelX + PANEL_WIDTH - 85;
                int btnY = panelY + 58;
                if (mouseX >= btnX && mouseX <= btnX + 70 && mouseY >= btnY && mouseY <= btnY + 16) {
                    List<Component> resetTooltip = List.of(
                            Component.literal("§e§l🔄 Reset Nhiệm Vụ"),
                            Component.literal("§7Tiêu tốn: §c-1 Điểm Stat (-1 PTS)"),
                            Component.literal("§fĐổi 3 nhiệm vụ ngẫu nhiên mới cho Class."));
                    graphics.renderComponentTooltip(this.font, resetTooltip, mouseX, mouseY);
                }
            }
        }

        // --- RENDER POPUP CHỌN KỸ NĂNG / MODAL SUMMONER (NẰM Ở LỚP TRÊN CÙNG TRUYỆT
        // ĐỐI) ---
        if (popupTargetSlot > 0) {
            renderSkillSelectionPopup(graphics, panelX, panelY, mouseX, mouseY);
        } else if (summonerModalType > 0) {
            renderSummonerModalPopup(graphics, panelX, panelY, mouseX, mouseY);
        }
    }

    private void renderSlotBox(GuiGraphics graphics, int x, int y, int width, int height, String skillId,
            String label) {
        graphics.fill(x, y, x + width, y + height, 0xFF333333);
        graphics.fill(x + 2, y + 2, x + width - 2, y + height - 2, 0xFF141414);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 2, 0xFF888888);
        graphics.fill(x + 1, y + 1, x + 2, y + height - 1, 0xFF888888);

        ResourceLocation icon = getSkillIcon(skillId);
        if (icon != null) {
            graphics.blit(icon, x + (width - 18) / 2, y + 6, 0, 0, 18, 18, 18, 18);
        } else {
            graphics.drawCenteredString(this.font, Component.literal("§7Trống"), x + width / 2, y + 10, 0x888888);
        }

        graphics.drawCenteredString(this.font, Component.literal("§e" + label), x + width / 2, y + height - 12,
                0xFFFFFF);
    }

    private void renderLockedBox(GuiGraphics graphics, int x, int y, int width, int height, String label) {
        graphics.fill(x, y, x + width, y + height, 0xFF441111);
        graphics.fill(x + 2, y + 2, x + width - 2, y + height - 2, 0xFF220808);
        graphics.drawCenteredString(this.font, Component.literal("🔒"), x + width / 2, y + 6, 0xFF5555);
        graphics.drawCenteredString(this.font, Component.literal("§c" + label), x + width / 2, y + height - 12,
                0xAAAAAA);
    }

    private void renderSkillSelectionPopup(GuiGraphics graphics, int panelX, int panelY, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400.0f); // Nâng Z-index của Popup lên +400.0f đè bệt mọi text bên dưới

        int popupW = 250;
        int popupH = 175;
        int popupX = panelX + (PANEL_WIDTH - popupW) / 2;
        int popupY = panelY + (PANEL_HEIGHT - popupH) / 2;

        // 1. Phủ lớp bóng tối làm mờ màn hình phía sau
        graphics.fill(-this.width, -this.height, this.width * 2, this.height * 2, 0xF0000000);

        // 2. Khung Popup đen nhám viền vàng
        graphics.fill(popupX, popupY, popupX + popupW, popupY + popupH, 0xFF222222);
        graphics.fill(popupX + 2, popupY + 2, popupX + popupW - 2, popupY + popupH - 2, 0xFF101010);
        graphics.fill(popupX + 1, popupY + 1, popupX + popupW - 1, popupY + 3, 0xFFFFAA00);

        String k1 = com.taobitk.originstats.client.KeyBindings.MAGIC_SKILL_1_KEY.getTranslatedKeyMessage().getString()
                .toUpperCase();
        String k2 = com.taobitk.originstats.client.KeyBindings.MAGIC_SKILL_2_KEY.getTranslatedKeyMessage().getString()
                .toUpperCase();

        String slotTitle = popupTargetSlot == 1 ? "SLOT 1 [PHÍM " + k1 + "]"
                : (popupTargetSlot == 2 ? "SLOT 2 [PHÍM " + k2 + "]" : "SLOT PASSIVE " + (popupTargetSlot - 2));
        graphics.drawCenteredString(this.font, Component.literal("§e§l✦ CHỌN KỸ NĂNG CHO " + slotTitle + " ✦"),
                popupX + popupW / 2, popupY + 8, 0xFFFFFF);
        graphics.fill(popupX + 10, popupY + 22, popupX + popupW - 10, popupY + 23, 0xFF444444);

        String[] skills = { "fire", "frost", "truedmg", "steal", "" };
        String[] descriptions = {
                "Gây sát thương AoE / DoT Lửa",
                "Gây sát thương AoE / Làm chậm III",
                "Sát thương chuẩn xuyên mọi giáp",
                "Rút Máu & Stamina hồi bản thân",
                "Gỡ bỏ kỹ năng khỏi Slot này"
        };

        for (int i = 0; i < skills.length; i++) {
            String sk = skills[i];
            int itemY = popupY + 26 + i * 28;

            boolean isHovered = mouseX >= popupX + 8 && mouseX <= popupX + popupW - 8 && mouseY >= itemY
                    && mouseY <= itemY + 25;
            int bgCol = isHovered ? 0xFF3A3A55 : 0xFF1C1C24;
            graphics.fill(popupX + 8, itemY, popupX + popupW - 8, itemY + 25, bgCol);

            ResourceLocation icon = getSkillIcon(sk);
            if (icon != null) {
                graphics.blit(icon, popupX + 14, itemY + 3, 0, 0, 18, 18, 18, 18);
            } else {
                graphics.drawString(this.font, Component.literal("❌"), popupX + 16, itemY + 5, 0xFF5555, false);
            }

            graphics.drawString(this.font, Component.literal(getSkillName(sk)), popupX + 38, itemY + 3, 0xFFFFFF,
                    false);
            graphics.drawString(this.font, Component.literal("§7" + descriptions[i]), popupX + 38, itemY + 14, 0xAAAAAA,
                    false);
        }

        graphics.pose().popPose();
    }

    private void renderSummonerModalPopup(GuiGraphics graphics, int panelX, int panelY, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400.0f);

        int popupW = 250;
        int popupH = 175;
        int popupX = panelX + (PANEL_WIDTH - popupW) / 2;
        int popupY = panelY + (PANEL_HEIGHT - popupH) / 2;

        // Overlay bóng tối
        graphics.fill(-this.width, -this.height, this.width * 2, this.height * 2, 0xF0000000);

        // Khung Popup
        graphics.fill(popupX, popupY, popupX + popupW, popupY + popupH, 0xFF221828);
        graphics.fill(popupX + 2, popupY + 2, popupX + popupW - 2, popupY + popupH - 2, 0xFF120C18);
        graphics.fill(popupX + 1, popupY + 1, popupX + popupW - 1, popupY + 3, 0xFFCC66FF);

        // Nút X đóng
        boolean isCloseHovered = mouseX >= popupX + popupW - 30 && mouseX <= popupX + popupW - 6 && mouseY >= popupY + 4
                && mouseY <= popupY + 20;
        graphics.drawString(this.font, Component.literal(isCloseHovered ? "§c[ X ]" : "§7[ X ]"), popupX + popupW - 28,
                popupY + 6, 0xFFFFFF, false);

        int unlockLvl = SyncStatsPacket.ClientStatsCache.getLevel("summoner_pet_unlock");

        // Modal 1: Phối Đội Hình
        if (summonerModalType == 1) {
            int countLvl = SyncStatsPacket.ClientStatsCache.getLevel("summoner_pet_count");
            int maxMinionCount = Math.min(3, 1 + countLvl);
            int total = SyncStatsPacket.ClientStatsCache.getSummonerZombieCount()
                    + SyncStatsPacket.ClientStatsCache.getSummonerSkeletonCount()
                    + SyncStatsPacket.ClientStatsCache.getSummonerWitherSkeletonCount()
                    + SyncStatsPacket.ClientStatsCache.getSummonerPiglinBruteCount();

            graphics.drawCenteredString(this.font,
                    Component.literal("§d§l[ CẤU HÌNH ĐỘI HÌNH ĐỆ (" + total + "/" + maxMinionCount + ") ]"),
                    popupX + popupW / 2, popupY + 8, 0xFFFFFF);
            graphics.fill(popupX + 10, popupY + 22, popupX + popupW - 10, popupY + 23, 0xFF444444);

            String[] names = { "§fZombie", "§fSkeleton", "§7Wither Skel (Lv2)", "§ePiglin Brute (Lv3)" };
            int[] currentCounts = {
                    SyncStatsPacket.ClientStatsCache.getSummonerZombieCount(),
                    SyncStatsPacket.ClientStatsCache.getSummonerSkeletonCount(),
                    SyncStatsPacket.ClientStatsCache.getSummonerWitherSkeletonCount(),
                    SyncStatsPacket.ClientStatsCache.getSummonerPiglinBruteCount()
            };
            int[] reqs = { 0, 0, 2, 3 };

            for (int i = 0; i < 4; i++) {
                int rowY = popupY + 30 + i * 32;
                boolean isUnlocked = unlockLvl >= reqs[i];

                int bgCol = isUnlocked ? 0xFF1C1C28 : 0xFF141016;
                graphics.fill(popupX + 10, rowY, popupX + popupW - 10, rowY + 28, bgCol);

                String text = isUnlocked ? names[i] : "§8[Khóa] " + names[i];
                graphics.drawString(this.font, Component.literal(text), popupX + 16, rowY + 9, 0xFFFFFF, false);

                if (isUnlocked) {
                    // Nút -
                    boolean minusH = mouseX >= popupX + 170 && mouseX <= popupX + 195 && mouseY >= rowY + 4
                            && mouseY <= rowY + 24;
                    graphics.fill(popupX + 170, rowY + 4, popupX + 195, rowY + 24, minusH ? 0xFF552222 : 0xFF331111);
                    graphics.drawCenteredString(this.font, Component.literal("§c-"), popupX + 182, rowY + 9, 0xFFFFFF);

                    // Lượng đệ
                    graphics.drawCenteredString(this.font, Component.literal("§e" + currentCounts[i]), popupX + 197,
                            rowY + 9, 0xFFFFFF);

                    // Nút +
                    boolean plusH = mouseX >= popupX + 200 && mouseX <= popupX + 225 && mouseY >= rowY + 4
                            && mouseY <= rowY + 24;
                    graphics.fill(popupX + 200, rowY + 4, popupX + 225, rowY + 24, plusH ? 0xFF225522 : 0xFF113311);
                    graphics.drawCenteredString(this.font, Component.literal("§a+"), popupX + 212, rowY + 9, 0xFFFFFF);
                }
            }
        }
        // Modal 2: Giáp Binh Lính
        else if (summonerModalType == 2) {
            graphics.drawCenteredString(this.font, Component.literal("§e§l[ BỘ GIÁP BINH LÍNH ]"), popupX + popupW / 2,
                    popupY + 8, 0xFFFFFF);
            graphics.fill(popupX + 10, popupY + 22, popupX + popupW - 10, popupY + 23, 0xFF444444);

            String[] armorLabels = { "Không Giáp", "Giáp Sắt (Unlock Lv 3)", "Giáp Vàng (Unlock Lv 5)",
                    "Giáp Kim Cương (Unlock Lv 6)", "Giáp Netherite (Unlock Lv 7)" };
            int[] reqLvls = { 0, 3, 5, 6, 7 };
            int curArmor = SyncStatsPacket.ClientStatsCache.getSummonerSelectedArmor();

            for (int i = 0; i < 5; i++) {
                int itemY = popupY + 28 + i * 26;
                boolean isUnlocked = unlockLvl >= reqLvls[i];
                boolean isSelected = curArmor == i;
                boolean isHovered = mouseX >= popupX + 12 && mouseX <= popupX + popupW - 12 && mouseY >= itemY
                        && mouseY <= itemY + 22;

                int bgCol = isSelected ? 0xFF3A3A66 : (isHovered && isUnlocked ? 0xFF2A2A44 : 0xFF1C1C24);
                graphics.fill(popupX + 12, itemY, popupX + popupW - 12, itemY + 22, bgCol);

                String prefix = isSelected ? "§a[✔] " : (isUnlocked ? "§f" : "§8[Khóa] ");
                graphics.drawString(this.font, Component.literal(prefix + armorLabels[i]), popupX + 18, itemY + 6,
                        0xFFFFFF, false);
            }
        }
        // Modal 3: Vũ Khí Tay Phải
        else if (summonerModalType == 3) {
            graphics.drawCenteredString(this.font, Component.literal("§b§l[ VŨ KHÍ TAY PHẢI ]"), popupX + popupW / 2,
                    popupY + 8, 0xFFFFFF);
            graphics.fill(popupX + 10, popupY + 22, popupX + popupW - 10, popupY + 23, 0xFF444444);

            String[] mhLabels = { "Tay Không", "Kiếm Sắt (Unlock Lv 4)", "Kiếm Kim Cương (Unlock Lv 4)",
                    "Kiếm Tinh Tú Binh Lính (Unlock Lv 8)" };
            int[] reqLvls = { 0, 4, 4, 8 };
            int curMh = SyncStatsPacket.ClientStatsCache.getSummonerSelectedMainhand();

            for (int i = 0; i < 4; i++) {
                int itemY = popupY + 32 + i * 28;
                boolean isUnlocked = unlockLvl >= reqLvls[i];
                boolean isSelected = curMh == i;
                boolean isHovered = mouseX >= popupX + 12 && mouseX <= popupX + popupW - 12 && mouseY >= itemY
                        && mouseY <= itemY + 24;

                int bgCol = isSelected ? 0xFF3A3A66 : (isHovered && isUnlocked ? 0xFF2A2A44 : 0xFF1C1C24);
                graphics.fill(popupX + 12, itemY, popupX + popupW - 12, itemY + 24, bgCol);

                String prefix = isSelected ? "§a[✔] " : (isUnlocked ? "§f" : "§8[Khóa] ");
                graphics.drawString(this.font, Component.literal(prefix + mhLabels[i]), popupX + 18, itemY + 7,
                        0xFFFFFF, false);
            }
        }
        // Modal 4: Trang Bị Tay Trái
        else if (summonerModalType == 4) {
            graphics.drawCenteredString(this.font, Component.literal("§c§l[ TRANG BỊ TAY TRÁI ]"), popupX + popupW / 2,
                    popupY + 8, 0xFFFFFF);
            graphics.fill(popupX + 10, popupY + 22, popupX + popupW - 10, popupY + 23, 0xFF444444);

            String[] ohLabels = { "Không Cầm Đồ", "Khiên (Unlock Lv 9)", "TNT (Unlock Lv 10)" };
            int[] reqLvls = { 0, 9, 10 };
            int curOh = SyncStatsPacket.ClientStatsCache.getSummonerSelectedOffhand();

            for (int i = 0; i < 3; i++) {
                int itemY = popupY + 36 + i * 32;
                boolean isUnlocked = unlockLvl >= reqLvls[i];
                boolean isSelected = curOh == i;
                boolean isHovered = mouseX >= popupX + 12 && mouseX <= popupX + popupW - 12 && mouseY >= itemY
                        && mouseY <= itemY + 28;

                int bgCol = isSelected ? 0xFF3A3A66 : (isHovered && isUnlocked ? 0xFF2A2A44 : 0xFF1C1C24);
                graphics.fill(popupX + 12, itemY, popupX + popupW - 12, itemY + 28, bgCol);

                String prefix = isSelected ? "§a[✔] " : (isUnlocked ? "§f" : "§8[Khóa] ");
                graphics.drawString(this.font, Component.literal(prefix + ohLabels[i]), popupX + 18, itemY + 9,
                        0xFFFFFF, false);
            }
        }

        graphics.pose().popPose();
    }

}
