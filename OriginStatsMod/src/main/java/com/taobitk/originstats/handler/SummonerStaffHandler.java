package com.taobitk.originstats.handler;

import com.taobitk.originstats.OriginStatsMod;
import com.taobitk.originstats.capability.ManaProvider;
import com.taobitk.originstats.capability.PlayerStatsCapability;
import com.taobitk.originstats.capability.PlayerStatsProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = OriginStatsMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class SummonerStaffHandler {

    public static void useSummonSkill(ServerPlayer player) {
        player.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(stats -> {
            if (!"tier2_summoner_lord".equalsIgnoreCase(stats.getEvolvedClass()))
                return;

            player.getCapability(ManaProvider.MANA_CAPABILITY).ifPresent(mana -> {
                if (mana.getCurrentMana() < 50.0f) {
                    player.sendSystemMessage(Component.literal("§cKhông đủ Mana! (Cần 50 Mana để triệu hồi)"));
                    return;
                }

                // Tiêu tốn 50 Mana
                mana.consumeMana(50.0f);
                OriginStatsMod.syncPlayerMana(player);

                int unlockLvl = stats.getStatLevel("summoner_pet_unlock");
                int countLvl = stats.getStatLevel("summoner_pet_count");
                int durationLvl = stats.getStatLevel("summoner_pet_duration");

                int maxMinionCount = Math.min(3, 1 + countLvl); // Base 1, max 3
                int durationTicks = (30 + (durationLvl * 3)) * 20; // 30s đến 60s

                ServerLevel level = player.serverLevel();

                // Đội hình triệu hồi từ tùy chỉnh của player
                List<EntityType<? extends Mob>> selectedTypes = getSelectedMobTypes(stats, unlockLvl, maxMinionCount);

                player.sendSystemMessage(Component
                        .literal("§d§l[MA VƯƠNG] §fĐã triệu hồi §b" + selectedTypes.size() + " §fQuân Đoàn Hắc Ám!"));

                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_SPAWN,
                        SoundSource.PLAYERS, 0.8f, 1.2f);
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 1, player.getZ(), 45,
                        1.0, 1.0, 1.0, 0.1);

                for (EntityType<? extends Mob> entityType : selectedTypes) {
                    Mob minion = entityType.create(level);
                    if (minion != null) {
                        double offsetX = (level.random.nextDouble() - 0.5) * 3.0;
                        double offsetZ = (level.random.nextDouble() - 0.5) * 3.0;
                        minion.moveTo(player.getX() + offsetX, player.getY(), player.getZ() + offsetZ, player.getYRot(),
                                player.getXRot());

                        minion.setCustomName(
                                Component.literal("§d[Quỷ Ma Vương] §f(" + player.getScoreboardName() + ")"));
                        minion.setCustomNameVisible(true);
                        minion.setPersistenceRequired();
                        minion.addTag("summoned_minion");
                        minion.addTag("origin_custom_equip");
                        minion.addTag("owner_" + player.getUUID().toString());

                        if (minion instanceof net.minecraft.world.entity.TamableAnimal tamable) {
                            tamable.setOwnerUUID(player.getUUID());
                            tamable.setTame(true);
                        }
                        if (minion instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin piglin) {
                            piglin.setImmuneToZombification(true);
                        }

                        CompoundTag forgeData = minion.getPersistentData();
                        forgeData.putString("ownerUUID", player.getUUID().toString());
                        forgeData.putString("OwnerUUID", player.getUUID().toString());
                        forgeData.putUUID("Owner", player.getUUID());
                        forgeData.putUUID("owner", player.getUUID());
                        forgeData.putBoolean("pettingtamed", true);
                        forgeData.putBoolean("attackifownerattacks", true);
                        forgeData.putBoolean("attackifownerattacked", true);
                        forgeData.putBoolean("attackifselfattacked", true);
                        forgeData.putBoolean("damageOwner", false);
                        forgeData.putBoolean("sitstill", false);
                        forgeData.putInt("SummonLifeTicks", durationTicks);

                        level.addFreshEntity(minion);

                        // Đặt trang bị SAU KHI addFreshEntity và gán drop chance = 0 để tránh
                        // KubeJS/ImprovedMobs đè lại!
                        applyCustomEquipment(minion, stats, unlockLvl);
                        CompanionStatHandler.updateCompanionStats(minion, player);

                        // Đồng bộ Team với người chơi để Minecraft nhận diện là cùng Đội / Thuộc sở hữu
                        if (player.getServer() != null) {
                            net.minecraft.world.scores.Scoreboard sb = player.getServer().getScoreboard();
                            net.minecraft.world.scores.Team pTeam = player.getTeam();
                            String teamName = (pTeam != null) ? pTeam.getName() : ("sum_" + player.getScoreboardName());
                            if (teamName.length() > 16)
                                teamName = teamName.substring(0, 16);

                            net.minecraft.world.scores.PlayerTeam targetTeam = sb.getPlayerTeam(teamName);
                            if (targetTeam == null) {
                                targetTeam = sb.addPlayerTeam(teamName);
                                targetTeam.setAllowFriendlyFire(false);
                                targetTeam.setSeeFriendlyInvisibles(true);
                            }

                            sb.addPlayerToTeam(player.getScoreboardName(), targetTeam);
                            sb.addPlayerToTeam(minion.getStringUUID(), targetTeam);
                        }
                    }
                }
            });
        });
    }

    private static List<EntityType<? extends Mob>> getSelectedMobTypes(PlayerStatsCapability stats, int unlockLvl,
            int maxCount) {
        List<EntityType<? extends Mob>> result = new ArrayList<>();

        int zombieReq = stats.getSummonerZombieCount();
        int skelReq = stats.getSummonerSkeletonCount();
        int witherSkelReq = (unlockLvl >= 2) ? stats.getSummonerWitherSkeletonCount() : 0;
        int piglinReq = (unlockLvl >= 3) ? stats.getSummonerPiglinBruteCount() : 0;

        for (int i = 0; i < zombieReq && result.size() < maxCount; i++)
            result.add(EntityType.ZOMBIE);
        for (int i = 0; i < skelReq && result.size() < maxCount; i++)
            result.add(EntityType.SKELETON);
        for (int i = 0; i < witherSkelReq && result.size() < maxCount; i++)
            result.add(EntityType.WITHER_SKELETON);
        for (int i = 0; i < piglinReq && result.size() < maxCount; i++)
            result.add(EntityType.PIGLIN_BRUTE);

        // Fallback nếu người chơi chưa chọn đệ nào
        while (result.size() < maxCount) {
            result.add(EntityType.ZOMBIE);
        }
        return result;
    }

    private static void applyCustomEquipment(Mob minion, PlayerStatsCapability stats, int unlockLvl) {
        // 1. Giáp (Armor)
        int armorSel = stats.getSummonerSelectedArmor();
        Item helmet = Items.AIR, chest = Items.AIR, legs = Items.AIR, boots = Items.AIR;
        if (armorSel == 1 && unlockLvl >= 3) { // Giáp Sắt
            helmet = Items.IRON_HELMET;
            chest = Items.IRON_CHESTPLATE;
            legs = Items.IRON_LEGGINGS;
            boots = Items.IRON_BOOTS;
        } else if (armorSel == 2 && unlockLvl >= 5) { // Giáp Vàng
            helmet = Items.GOLDEN_HELMET;
            chest = Items.GOLDEN_CHESTPLATE;
            legs = Items.GOLDEN_LEGGINGS;
            boots = Items.GOLDEN_BOOTS;
        } else if (armorSel == 3 && unlockLvl >= 6) { // Giáp Kim Cương
            helmet = Items.DIAMOND_HELMET;
            chest = Items.DIAMOND_CHESTPLATE;
            legs = Items.DIAMOND_LEGGINGS;
            boots = Items.DIAMOND_BOOTS;
        } else if (armorSel == 4 && unlockLvl >= 7) { // Giáp Netherite
            helmet = Items.NETHERITE_HELMET;
            chest = Items.NETHERITE_CHESTPLATE;
            legs = Items.NETHERITE_LEGGINGS;
            boots = Items.NETHERITE_BOOTS;
        }

        minion.setItemSlot(EquipmentSlot.HEAD, new ItemStack(helmet));
        minion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(chest));
        minion.setItemSlot(EquipmentSlot.LEGS, new ItemStack(legs));
        minion.setItemSlot(EquipmentSlot.FEET, new ItemStack(boots));

        // 2. Tay Phải (Mainhand Weapon)
        if (minion.getType() == EntityType.PIGLIN_BRUTE) {
            // Piglin Brute luôn luôn cầm Rìu Vàng (Golden Axe), không bị can thiệp bởi cài đặt vũ khí!
            minion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_AXE));
        } else {
            int mhSel = stats.getSummonerSelectedMainhand();
            ItemStack mainhandStack = ItemStack.EMPTY;
            if (mhSel == 1 && unlockLvl >= 4) {
                mainhandStack = new ItemStack(Items.IRON_SWORD);
            } else if (mhSel == 2 && unlockLvl >= 4) {
                mainhandStack = new ItemStack(Items.DIAMOND_SWORD);
            } else if (mhSel == 3 && unlockLvl >= 8) {
                Item starSword = ForgeRegistries.ITEMS
                        .getValue(new ResourceLocation("kubejs", "netherite_sword_blue_fw_stars"));
                if (starSword != null) {
                    mainhandStack = new ItemStack(starSword);
                    mainhandStack.getOrCreateTag().putBoolean("soldier_only", true);
                } else {
                    mainhandStack = new ItemStack(Items.NETHERITE_SWORD);
                }
            }
            minion.setItemSlot(EquipmentSlot.MAINHAND, mainhandStack);
        }

        // 3. Tay Trái (Offhand Equipment)
        int ohSel = stats.getSummonerSelectedOffhand();
        ItemStack offhandStack = ItemStack.EMPTY;
        if (ohSel == 1 && unlockLvl >= 9) {
            offhandStack = new ItemStack(Items.SHIELD);
        } else if (ohSel == 2 && unlockLvl >= 10) {
            offhandStack = new ItemStack(Items.TNT);
        }
        minion.setItemSlot(EquipmentSlot.OFFHAND, offhandStack);

        // Set drop chance = 0% cho tất cả slot trang bị
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            minion.setDropChance(slot, 0.0f);
        }
    }

    @SubscribeEvent
    public static void onMinionTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity() == null || event.getEntity().level() == null || event.getEntity().level().isClientSide())
            return;

        if (event.getEntity() instanceof Mob minion) {
            CompoundTag nbt = minion.getPersistentData();
            if (!nbt.contains("Owner") && !nbt.contains("ownerUUID"))
                return;

            // 1. Quản lý thời gian tồn tại
            if (nbt.contains("SummonLifeTicks")) {
                int life = nbt.getInt("SummonLifeTicks") - 1;
                if (life <= 0) {
                    if (minion.level() instanceof ServerLevel serverLevel) {
                        serverLevel.sendParticles(ParticleTypes.SMOKE, minion.getX(), minion.getY() + 1, minion.getZ(),
                                20, 0.3, 0.5, 0.3, 0.05);
                    }
                    minion.discard();
                    return;
                } else {
                    nbt.putInt("SummonLifeTicks", life);
                }
            }

            // 2. Lấy thông tin Chủ Nhân & Cài Đặt
            UUID tempUuid = null;
            if (nbt.hasUUID("Owner")) {
                tempUuid = nbt.getUUID("Owner");
            } else if (nbt.contains("ownerUUID")) {
                try {
                    tempUuid = UUID.fromString(nbt.getString("ownerUUID"));
                } catch (Exception ignored) {
                }
            }

            if (tempUuid == null)
                return;
            final UUID ownerUuid = tempUuid;

            ServerLevel level = (ServerLevel) minion.level();
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerUuid);
            if (owner == null || !owner.isAlive())
                return;

            owner.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(stats -> {
                int teleportDist = stats.getSummonerTeleportDist();
                int followMode = stats.getSummonerFollowMode();
                int combatStance = stats.getSummonerCombatStance();

                double distSq = minion.distanceToSqr(owner);

                // A. Tự động Teleport theo Chủ Nhân
                if (followMode == 0 && distSq > (teleportDist * teleportDist)) {
                    BlockPos targetPos = findSolidGroundNear(level, owner.blockPosition());
                    minion.teleportTo(targetPos.getX() + 0.5, targetPos.getY() + 0.1, targetPos.getZ() + 0.5);
                    level.sendParticles(ParticleTypes.PORTAL, minion.getX(), minion.getY() + 1, minion.getZ(), 15, 0.3,
                            0.5, 0.3, 0.1);
                }

                // Ngăn đệ tấn công chủ nhân (nếu Vanilla AI tự nhắm vào chủ nhân)
                if (minion.getTarget() == owner) {
                    minion.setTarget(null);
                }

                // B. Quản lý AI Tấn Công theo Combat Stance (0 = Chủ động, 1 = Phòng thủ, 2 =
                // Hòa bình)
                if (combatStance == 2) { // Hòa Bình (Passive)
                    minion.setTarget(null);
                    minion.setLastHurtByMob(null);
                } else if (combatStance == 1) { // Phòng Thủ (Defensive)
                    LivingEntity target = null;
                    if (owner.getLastHurtByMob() != null && owner.getLastHurtByMob().isAlive()
                            && !CompanionStatHandler.isCompanionOf(owner.getLastHurtByMob(), ownerUuid)) {
                        target = owner.getLastHurtByMob();
                    } else if (owner.getLastHurtMob() != null && owner.getLastHurtMob().isAlive()
                            && !CompanionStatHandler.isCompanionOf(owner.getLastHurtMob(), ownerUuid)) {
                        target = owner.getLastHurtMob();
                    } else if (minion.getLastHurtByMob() != null && minion.getLastHurtByMob().isAlive()
                            && minion.getLastHurtByMob() != owner) {
                        target = minion.getLastHurtByMob();
                    }

                    if (target != null) {
                        minion.setTarget(target);
                    } else if (minion.getTarget() != null
                            && (!minion.getTarget().isAlive() || minion.getTarget() == owner)) {
                        minion.setTarget(null);
                    }
                } else if (combatStance == 0) { // Chủ Động (Aggressive)
                    if (minion.getTarget() == null || !minion.getTarget().isAlive() || minion.getTarget() == owner) {
                        AABB box = minion.getBoundingBox().inflate(16.0);
                        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class, box,
                                e -> e != owner && e != minion && e.isAlive()
                                        && !(e instanceof net.minecraft.world.entity.player.Player)
                                        && !CompanionStatHandler.isCompanionOf(e, ownerUuid)
                                        && (e instanceof Enemy || e instanceof net.minecraft.world.entity.monster.Monster
                                                || (e instanceof Mob mob && (mob.getTarget() == owner || mob.getTarget() == minion))));
                        if (!enemies.isEmpty()) {
                            enemies.sort(java.util.Comparator.comparingDouble(minion::distanceToSqr));
                            minion.setTarget(enemies.get(0));
                        }
                    }
                }

                // C. Đặt đường dẫn di chuyển & Tấn công trực tiếp (Pathfinding & Navigation)
                LivingEntity currentTarget = minion.getTarget();
                if (currentTarget != null && currentTarget.isAlive() && currentTarget != owner) {
                    if (minion.tickCount % 5 == 0 || minion.getNavigation().isDone()) {
                        minion.getNavigation().moveTo(currentTarget, 1.25D);
                    }

                    if (minion.distanceToSqr(currentTarget) <= 6.25) {
                        minion.doHurtTarget(currentTarget);
                    }
                } else if (followMode == 0 && distSq > 9.0) {
                    if (minion.tickCount % 10 == 0 || minion.getNavigation().isDone()) {
                        minion.getNavigation().moveTo(owner, 1.2D);
                    }
                }
            });
        }
    }

    private static BlockPos findSolidGroundNear(ServerLevel level, BlockPos center) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos pos = center.offset(dx, 0, dz);
                if (level.getBlockState(pos).isAir()
                        && level.getBlockState(pos.below()).isSolidRender(level, pos.below())) {
                    return pos;
                }
            }
        }
        return center;
    }

    @SubscribeEvent
    public static void onMinionDrops(net.minecraftforge.event.entity.living.LivingDropsEvent event) {
        if (event.getEntity() == null) return;
        LivingEntity entity = event.getEntity();
        if (entity.getTags().contains("summoned_minion") || entity.getPersistentData().contains("SummonLifeTicks")) {
            event.setCanceled(true);
            org.apache.logging.log4j.LogManager.getLogger().info("[SummonerMinion] Canceled item drops for minion {}", entity.getScoreboardName());
        }
    }

    @SubscribeEvent
    public static void onMinionExpDrop(net.minecraftforge.event.entity.living.LivingExperienceDropEvent event) {
        if (event.getEntity() == null) return;
        LivingEntity entity = event.getEntity();
        if (entity.getTags().contains("summoned_minion") || entity.getPersistentData().contains("SummonLifeTicks")) {
            event.setCanceled(true);
            org.apache.logging.log4j.LogManager.getLogger().info("[SummonerMinion] Canceled EXP drop for minion {}", entity.getScoreboardName());
        }
    }
}
