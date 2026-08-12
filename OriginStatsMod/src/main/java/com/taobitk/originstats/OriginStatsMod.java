package com.taobitk.originstats;

import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.client.KeyBindings;
import com.taobitk.originstats.client.gui.OriginStatsScreen;
import com.taobitk.originstats.command.OriginStatsCommand;
import com.taobitk.originstats.network.NetworkHandler;
import com.taobitk.originstats.network.SyncManaPacket;
import com.taobitk.originstats.network.SyncStatsPacket;
import com.taobitk.originstats.stats.StatConfigLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.PacketDistributor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mod("originstats")
public class OriginStatsMod {
    public static final String MOD_ID = "originstats";
    public static final Logger LOGGER = LogManager.getLogger("OriginStats");

    @SuppressWarnings({ "unchecked", "rawtypes" })
    public OriginStatsMod(FMLJavaModLoadingContext context) {
        LOGGER.info("OriginStats Mod initialized with Commands & Points System!");
        com.taobitk.originstats.effect.ModEffects.register(context.getModEventBus());
        com.taobitk.originstats.enchantment.ModEnchantments.register(context.getModEventBus());
        try {
            Class<?> eventClass = Class.forName("yesman.epicfight.api.forgeevent.EntityPatchRegistryEvent");
            context.getModEventBus().addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, false,
                    (Class) eventClass, e -> {
                        try {
                            Object mapObj = e.getClass().getMethod("getTypeEntry").invoke(e);
                            if (mapObj instanceof Map<?, ?> typeMap) {
                                net.minecraft.world.entity.EntityType<?> horseType = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                                        .getValue(new net.minecraft.resources.ResourceLocation("minecraft", "horse"));
                                net.minecraft.world.entity.EntityType<?> skelHorseType = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                                        .getValue(new net.minecraft.resources.ResourceLocation("minecraft",
                                                "skeleton_horse"));
                                if (horseType != null)
                                    typeMap.remove(horseType);
                                if (skelHorseType != null)
                                    typeMap.remove(skelHorseType);
                                LOGGER.info("[OriginStats] Successfully unhooked bugged EpicFight HorsePatch!");
                            }
                        } catch (Exception ex) {
                            LOGGER.warn("Failed to unhook HorsePatch: {}", ex.getMessage());
                        }
                    });
        } catch (ClassNotFoundException ignored) {
        }
    }

    public static String getPlayerOriginClass(ServerPlayer player) {
        if (player == null)
            return "";
        try {
            Class<?> containerClass = Class
                    .forName("io.github.edwinmindcraft.origins.api.capabilities.IOriginContainer");
            Object lazyOpt = containerClass.getMethod("get", Entity.class).invoke(null, player);
            if (lazyOpt != null) {
                Object container = lazyOpt.getClass().getMethod("orElse", Object.class).invoke(lazyOpt, (Object) null);
                if (container != null) {
                    Object mapObj = container.getClass().getMethod("getOrigins").invoke(container);
                    if (mapObj instanceof Map<?, ?> originMap) {
                        for (Map.Entry<?, ?> entry : originMap.entrySet()) {
                            String layerStr = String.valueOf(entry.getKey()).toLowerCase();
                            String originStr = String.valueOf(entry.getValue()).toLowerCase();
                            LOGGER.info("[OriginStatsDebug] Player: {} | Layer: {} | Origin: {}",
                                    player.getScoreboardName(), layerStr, originStr);

                            if (originStr.contains("empty"))
                                continue;

                            if (originStr.contains("lord"))
                                return "lord";
                            if (originStr.contains("assassin"))
                                return "assassin";
                            if (originStr.contains("archer"))
                                return "archer";
                            if (originStr.contains("warrior"))
                                return "warrior";

                            if (originStr.contains(":")) {
                                String id = originStr.substring(originStr.lastIndexOf(":") + 1);
                                id = id.replaceAll("[^a-zA-Z0-9_]", "");
                                if (!id.equalsIgnoreCase("empty")) {
                                    return id;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("[OriginStatsDebug] Failed to query OriginsAPI: {}", e.getMessage());
        }

        return "";
    }

    public static String getPlayerEffectiveClass(ServerPlayer player) {
        if (player == null)
            return "";
        var capOpt = player.getCapability(PlayerStatsProvider.PLAYER_STATS);
        if (capOpt.isPresent()) {
            String evo = capOpt.orElse(null) != null ? capOpt.orElse(null).getEvolvedClass() : "";
            if (evo != null && !evo.isEmpty()) {
                return evo;
            }
        }
        return getPlayerOriginClass(player);
    }

    public static void syncEpicFightSkillTree(ServerPlayer player) {
        if (player == null)
            return;
        try {
            Class<?> patchClass = Class
                    .forName("yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch");
            Class<?> capabilityClass = Class.forName("yesman.epicfight.world.capabilities.EpicFightCapabilities");
            Object capabilityObj = capabilityClass.getField("CAPABILITY_ENTITY").get(null);

            Object playerPatchOpt = player
                    .getCapability((net.minecraftforge.common.capabilities.Capability<?>) capabilityObj).orElse(null);
            if (playerPatchOpt != null && patchClass.isInstance(playerPatchOpt)) {
                Object skillCap = patchClass.getMethod("getSkillCapability").invoke(playerPatchOpt);
                if (skillCap != null) {
                    Object learnedSkillsObj = skillCap.getClass().getMethod("getLearnedSkills").invoke(skillCap);
                    if (learnedSkillsObj instanceof List<?> learnedSkills) {
                        Class<?> treeProvClass = Class
                                .forName("com.yesman.epicskills.world.capability.SkillTreeProgression$Provider");
                        Object treeCapObj = treeProvClass.getField("SKILL_TREE_PROGRESSION").get(null);

                        Object progOpt = player
                                .getCapability((net.minecraftforge.common.capabilities.Capability<?>) treeCapObj)
                                .orElse(null);
                        if (progOpt != null) {
                            for (Object skillObj : learnedSkills) {
                                try {
                                    // unlockNode(ResourceKey treeKey, Skill skill, ServerPlayer player)
                                    progOpt.getClass()
                                            .getMethod("unlockNode", net.minecraft.resources.ResourceKey.class,
                                                    skillObj.getClass(), ServerPlayer.class)
                                            .invoke(progOpt, null, skillObj, player);
                                } catch (Exception ignored) {
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static void syncPlayerMana(ServerPlayer player) {
        if (player == null)
            return;
        player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
            player.getCapability(com.taobitk.originstats.capability.ManaProvider.MANA_CAPABILITY).ifPresent(mana -> {
                String originClass = getPlayerOriginClass(player);
                String evolvedClass = cap.getEvolvedClass();

                float calculatedMax = 100.0f;
                float calculatedRegen = 2.0f;

                if ("tier2_high_lord".equalsIgnoreCase(evolvedClass)) {
                    int maxManaLvl = cap.getStatLevel("highlord_max_mana");
                    int regenLvl = cap.getStatLevel("highlord_mana_regen");
                    calculatedMax = 50.0f + (maxManaLvl * 10.0f);
                    calculatedRegen = 1.0f + (regenLvl * 0.5f);
                } else if ("tier2_summoner_lord".equalsIgnoreCase(evolvedClass)) {
                    int maxManaLvl = cap.getStatLevel("summoner_max_mana");
                    int regenLvl = cap.getStatLevel("summoner_mana_regen");
                    calculatedMax = 100.0f + (maxManaLvl * 5.0f);
                    calculatedRegen = 1.0f + (regenLvl * 0.5f);
                } else if ("lord".equalsIgnoreCase(originClass)) {
                    calculatedMax = 50.0f;
                    calculatedRegen = 1.0f;
                } else {
                    int maxManaLvl = cap.getStatLevel("magic_max_mana");
                    int regenLvl = cap.getStatLevel("magic_mana_regen");
                    calculatedMax = 100.0f + (maxManaLvl * 10.0f);
                    calculatedRegen = 2.0f + (regenLvl * 0.5f);
                }

                mana.setMaxMana(calculatedMax);
                mana.setManaRegenRate(calculatedRegen);

                NetworkHandler.INSTANCE.send(
                        PacketDistributor.PLAYER.with(() -> player),
                        new SyncManaPacket(mana.getCurrentMana(), mana.getMaxMana(), mana.getElementWeights()));
            });
        });
    }

    public static void syncPlayerStats(ServerPlayer player) {
        syncEpicFightSkillTree(player);
        syncPlayerMana(player);
        player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
            cap.applyModifiers(player);
            com.taobitk.originstats.handler.CompanionStatHandler.updateOwnerCompanions(player);
            String effClass = getPlayerEffectiveClass(player);
            if (!effClass.isEmpty()) {
                if (cap.getQuest1Id().isEmpty() && cap.getQuest2Id().isEmpty() && cap.getQuest3Id().isEmpty()) {
                    cap.rollNewQuests(effClass);
                } else if (!cap.hasValidQuestsForClass(effClass)) {
                    cap.rollNewQuests(effClass);
                }
            }
            String originClass = getPlayerOriginClass(player);
            NetworkHandler.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new SyncStatsPacket(cap, originClass));
        });
    }

    public static void autoGrantGameStages(ServerPlayer player) {
        if (player == null || player.getServer() == null)
            return;
        String originClass = getPlayerOriginClass(player);
        if (originClass != null && !originClass.isEmpty()) {
            String targetStage = "stage_" + originClass;
            try {
                Class<?> helperClass = Class.forName("net.darkhax.gamestages.GameStageHelper");
                boolean has = (boolean) helperClass.getMethod("hasStage", ServerPlayer.class, String.class).invoke(null,
                        player, targetStage);
                if (!has) {
                    helperClass.getMethod("addStage", ServerPlayer.class, String.class).invoke(null, player,
                            targetStage);
                }
            } catch (Throwable t) {
                // Ignore fallback exception if stage exists
            }
        }
        player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
            String evo = cap.getEvolvedClass();
            if (evo != null && !evo.isEmpty()) {
                String targetEvoStage = "stage_" + evo;
                try {
                    Class<?> helperClass = Class.forName("net.darkhax.gamestages.GameStageHelper");
                    boolean has = (boolean) helperClass.getMethod("hasStage", ServerPlayer.class, String.class)
                            .invoke(null, player, targetEvoStage);
                    if (!has) {
                        helperClass.getMethod("addStage", ServerPlayer.class, String.class).invoke(null, player,
                                targetEvoStage);
                    }
                } catch (Throwable t) {
                    // Ignore fallback exception if stage exists
                }
            }
        });
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class ModEvents {
        @SubscribeEvent
        public static void setup(final FMLCommonSetupEvent event) {
            event.enqueueWork(() -> {
                NetworkHandler.register();
                StatConfigLoader.loadConfig();
                com.taobitk.originstats.stats.EvolutionConfigLoader.loadConfig();
                com.taobitk.originstats.stats.ElementalEffectConfigLoader.loadConfig();
            });
        }

        @SubscribeEvent
        public static void registerCapabilities(RegisterCapabilitiesEvent event) {
            event.register(PlayerStatsProvider.class);
            event.register(com.taobitk.originstats.capability.ManaProvider.class);
        }
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ClientModEvents {
        @SubscribeEvent
        public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(KeyBindings.OPEN_GUI_KEY);
            event.register(KeyBindings.MAGIC_SKILL_1_KEY);
            event.register(KeyBindings.MAGIC_SKILL_2_KEY);
        }

        @SubscribeEvent
        public static void registerGuiOverlays(net.minecraftforge.client.event.RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("mana_hud", com.taobitk.originstats.client.gui.ManaHudOverlay.HUD_MANA);
        }
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static class ForgeEvents {
        @SubscribeEvent
        public static void onRegisterCommands(RegisterCommandsEvent event) {
            OriginStatsCommand.register(event.getDispatcher());
        }

        @SubscribeEvent
        public static void onAttachCapabilities(AttachCapabilitiesEvent<Entity> event) {
            if (event.getObject() instanceof Player) {
                if (!event.getObject().getCapability(PlayerStatsProvider.PLAYER_STATS).isPresent()) {
                    event.addCapability(new ResourceLocation(MOD_ID, "player_stats"), new PlayerStatsProvider());
                }
                if (!event.getObject().getCapability(com.taobitk.originstats.capability.ManaProvider.MANA_CAPABILITY)
                        .isPresent()) {
                    event.addCapability(new ResourceLocation(MOD_ID, "mana_capability"),
                            new com.taobitk.originstats.capability.ManaProvider());
                }
            }
        }

        @SubscribeEvent
        public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
            if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
                if (player.tickCount % 40 == 0) {
                    autoGrantGameStages(player);
                }
            }
        }

        @SubscribeEvent
        public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
                    String effClass = OriginStatsMod.getPlayerEffectiveClass(player);
                    if (!effClass.isEmpty() && cap.getQuest1Id().isEmpty() && cap.getQuest2Id().isEmpty()
                            && cap.getQuest3Id().isEmpty()) {
                        cap.rollNewQuests(effClass);
                    }
                });
                syncPlayerStats(player);
                autoGrantGameStages(player);
            }
        }

        @SubscribeEvent
        public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                syncPlayerStats(player);
            }
        }

        @SubscribeEvent
        public static void onPlayerClone(PlayerEvent.Clone event) {
            Player oldPlayer = event.getOriginal();
            Player newPlayer = event.getEntity();
            oldPlayer.reviveCaps();
            oldPlayer.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(oldCap -> {
                newPlayer.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(newCap -> {
                    newCap.setAllLevels(oldCap.getAllLevels());
                    newCap.setStatPoints(oldCap.getStatPoints());
                    newCap.setEvolvedClass(oldCap.getEvolvedClass());
                    newCap.setSummonerTeleportDist(oldCap.getSummonerTeleportDist());
                    newCap.setSummonerFollowMode(oldCap.getSummonerFollowMode());
                    newCap.setSummonerCombatStance(oldCap.getSummonerCombatStance());
                    newCap.setActiveSkill1(oldCap.getActiveSkill1());
                    newCap.setActiveSkill2(oldCap.getActiveSkill2());
                    newCap.setUnlockedPassiveSlots(oldCap.getUnlockedPassiveSlots());
                    newCap.setPassiveSkill1(oldCap.getPassiveSkill1());
                    newCap.setPassiveSkill2(oldCap.getPassiveSkill2());
                    newCap.setPassiveSkill3(oldCap.getPassiveSkill3());

                    // Copy quest progress and active quests on player clone
                    // (death/respawn/dimension change)
                    newCap.setQuest1Id(oldCap.getQuest1Id());
                    newCap.setQuest1Progress(oldCap.getQuest1Progress());
                    newCap.setQuest1Completed(oldCap.isQuest1Completed());

                    newCap.setQuest2Id(oldCap.getQuest2Id());
                    newCap.setQuest2Progress(oldCap.getQuest2Progress());
                    newCap.setQuest2Completed(oldCap.isQuest2Completed());

                    newCap.setQuest3Id(oldCap.getQuest3Id());
                    newCap.setQuest3Progress(oldCap.getQuest3Progress());
                    newCap.setQuest3Completed(oldCap.isQuest3Completed());

                    newCap.setQuestPointsEarned(oldCap.getQuestPointsEarned());
                });
            });
            oldPlayer.getCapability(com.taobitk.originstats.capability.ManaProvider.MANA_CAPABILITY)
                    .ifPresent(oldMana -> {
                        newPlayer.getCapability(com.taobitk.originstats.capability.ManaProvider.MANA_CAPABILITY)
                                .ifPresent(newMana -> {
                                    newMana.copyFrom(oldMana);
                                });
                    });
            oldPlayer.invalidateCaps();

            if (newPlayer instanceof ServerPlayer serverPlayer) {
                syncPlayerStats(serverPlayer);
            }
        }
    }

    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static class ClientForgeEvents {
        private static java.lang.reflect.Method consumeClickMethod = null;
        private static boolean methodResolved = false;

        private static boolean tryConsumeClick(KeyMapping key) {
            if (!methodResolved) {
                methodResolved = true;
                for (String name : new String[] { "consumeClick", "m_90857_" }) {
                    try {
                        consumeClickMethod = KeyMapping.class.getDeclaredMethod(name);
                        consumeClickMethod.setAccessible(true);
                        break;
                    } catch (NoSuchMethodException ignored) {
                    }
                }
                if (consumeClickMethod == null) {
                    LOGGER.error("[OriginStats] Could not find consumeClick/m_90857_ method on KeyMapping!");
                }
            }
            if (consumeClickMethod == null)
                return false;
            try {
                return (boolean) consumeClickMethod.invoke(key);
            } catch (Exception e) {
                return false;
            }
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END)
                return;
            KeyMapping key = KeyBindings.OPEN_GUI_KEY;
            if (tryConsumeClick(key)) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen == null) {
                    com.taobitk.originstats.network.NetworkHandler.INSTANCE
                            .sendToServer(new com.taobitk.originstats.network.RequestSyncPacket());
                    mc.setScreen(new OriginStatsScreen());
                }

            }

            if (tryConsumeClick(KeyBindings.MAGIC_SKILL_1_KEY)) {
                com.taobitk.originstats.network.NetworkHandler.INSTANCE
                        .sendToServer(new com.taobitk.originstats.network.UseActiveMagicSkillPacket(1));
            }

            if (tryConsumeClick(KeyBindings.MAGIC_SKILL_2_KEY)) {
                com.taobitk.originstats.network.NetworkHandler.INSTANCE
                        .sendToServer(new com.taobitk.originstats.network.UseActiveMagicSkillPacket(2));
            }
        }

        @SubscribeEvent
        public static void onItemTooltip(ItemTooltipEvent event) {
            ItemStack stack = event.getItemStack();
            if (stack.isEmpty())
                return;

            Item item = stack.getItem();
            String itemId = item.toString().toLowerCase();
            if (!itemId.contains("sword") && !itemId.contains("blade")
                    && !itemId.contains("dagger") && !itemId.contains("axe")) {
                return;
            }

            Player player = event.getEntity();
            if (player == null)
                return;

            AttributeInstance attr = player.getAttribute(Attributes.ATTACK_DAMAGE);
            if (attr == null)
                return;

            double itemModSum = stack.getAttributeModifiers(net.minecraft.world.entity.EquipmentSlot.MAINHAND)
                    .get(Attributes.ATTACK_DAMAGE)
                    .stream()

                    .mapToDouble(AttributeModifier::getAmount)
                    .sum();

            double originBonus = attr.getValue() - attr.getBaseValue() - itemModSum;

            if (originBonus <= 0.001)
                return;

            List<Component> tooltips = event.getToolTip();
            Pattern pattern = Pattern.compile(
                    "(?<prefix>.*?)(?<dmg>\\d+(?:\\.\\d+)?)(?<suffix>\\s+Attack Damage.*)",
                    Pattern.CASE_INSENSITIVE);

            final double bonus = originBonus;
            for (int i = 0; i < tooltips.size(); i++) {
                String text = tooltips.get(i).getString();
                Matcher matcher = pattern.matcher(text);
                if (matcher.find()) {
                    double baseDmg = Double.parseDouble(matcher.group("dmg"));
                    double newDmg = baseDmg + bonus;
                    String formatted = (newDmg == Math.floor(newDmg))
                            ? String.format("%.0f", newDmg)
                            : String.format("%.1f", newDmg);
                    String updatedText = matcher.group("prefix") + formatted + matcher.group("suffix");
                    Component newComp = Component.literal(updatedText).withStyle(tooltips.get(i).getStyle());
                    tooltips.set(i, newComp);
                }
            }
        }
    }
}
