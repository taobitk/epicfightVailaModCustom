package com.taobitk.originstats.handler;

import com.taobitk.originstats.capability.PlayerStatsProvider;
import com.taobitk.originstats.stats.StatConfigLoader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = "originstats", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class CompanionStatHandler {

    private static final UUID COMP_HP_UUID = UUID.fromString("c3d4e5f6-3333-3333-3333-000000000001");
    private static final UUID COMP_ATK_UUID = UUID.fromString("c3d4e5f6-3333-3333-3333-000000000002");
    private static final UUID COMP_ARMOR_UUID = UUID.fromString("c3d4e5f6-3333-3333-3333-000000000003");

    public static void updateCompanionStats(LivingEntity entity, Player owner) {
        if (entity == null || !entity.isAlive() || owner == null) return;

        owner.getCapability(PlayerStatsProvider.PLAYER_STATS).ifPresent(cap -> {
            int petHpLvl = cap.getStatLevel("pet_hp");
            int highHpLvl = cap.getStatLevel("highlord_pet_hp");
            int sumHpLvl = cap.getStatLevel("summoner_pet_hp");

            int petAtkLvl = cap.getStatLevel("pet_atk");
            int highAtkLvl = cap.getStatLevel("highlord_pet_atk");
            int sumAtkLvl = cap.getStatLevel("summoner_pet_atk");

            int petDefLvl = cap.getStatLevel("pet_def");
            int highDefLvl = cap.getStatLevel("highlord_pet_def");
            int sumDefLvl = cap.getStatLevel("summoner_pet_def");

            double petHpFactor = StatConfigLoader.getStat("pet_hp") != null ? StatConfigLoader.getStat("pet_hp").getAmountPerLevel() : 2.0;
            double highHpFactor = StatConfigLoader.getStat("highlord_pet_hp") != null ? StatConfigLoader.getStat("highlord_pet_hp").getAmountPerLevel() : 3.0;
            double sumHpFactor = StatConfigLoader.getStat("summoner_pet_hp") != null ? StatConfigLoader.getStat("summoner_pet_hp").getAmountPerLevel() : 5.0;

            double petAtkFactor = StatConfigLoader.getStat("pet_atk") != null ? StatConfigLoader.getStat("pet_atk").getAmountPerLevel() : 0.5;
            double highAtkFactor = StatConfigLoader.getStat("highlord_pet_atk") != null ? StatConfigLoader.getStat("highlord_pet_atk").getAmountPerLevel() : 1.0;
            double sumAtkFactor = StatConfigLoader.getStat("summoner_pet_atk") != null ? StatConfigLoader.getStat("summoner_pet_atk").getAmountPerLevel() : 1.5;

            double petDefFactor = StatConfigLoader.getStat("pet_def") != null ? StatConfigLoader.getStat("pet_def").getAmountPerLevel() : 1.0;
            double highDefFactor = StatConfigLoader.getStat("highlord_pet_def") != null ? StatConfigLoader.getStat("highlord_pet_def").getAmountPerLevel() : 2.0;
            double sumDefFactor = StatConfigLoader.getStat("summoner_pet_def") != null ? StatConfigLoader.getStat("summoner_pet_def").getAmountPerLevel() : 2.0;

            double bonusHp = (petHpLvl * petHpFactor) + (highHpLvl * highHpFactor) + (sumHpLvl * sumHpFactor);
            double bonusAtk = (petAtkLvl * petAtkFactor) + (highAtkLvl * highAtkFactor) + (sumAtkLvl * sumAtkFactor);
            double bonusArmor = (petDefLvl * petDefFactor) + (highDefLvl * highDefFactor) + (sumDefLvl * sumDefFactor);

            // 1. Máu (HP)
            AttributeInstance hpAttr = entity.getAttribute(Attributes.MAX_HEALTH);
            if (hpAttr != null) {
                double oldMax = hpAttr.getValue();
                float oldHealth = entity.getHealth();

                hpAttr.removeModifier(COMP_HP_UUID);
                if (bonusHp > 0) {
                    hpAttr.addPermanentModifier(new AttributeModifier(COMP_HP_UUID, "OriginStats Companion HP", bonusHp, AttributeModifier.Operation.ADDITION));
                }

                double newMax = hpAttr.getValue();
                if (newMax > oldMax) {
                    float diff = (float) (newMax - oldMax);
                    entity.setHealth(oldHealth + diff);
                } else if (entity.getHealth() > newMax) {
                    entity.setHealth((float) newMax);
                }
            }

            // 2. Sát Thương (ATK)
            AttributeInstance atkAttr = entity.getAttribute(Attributes.ATTACK_DAMAGE);
            if (atkAttr != null) {
                atkAttr.removeModifier(COMP_ATK_UUID);
                if (bonusAtk > 0) {
                    atkAttr.addPermanentModifier(new AttributeModifier(COMP_ATK_UUID, "OriginStats Companion ATK", bonusAtk, AttributeModifier.Operation.ADDITION));
                }
            }

            // 3. Giáp (Armor)
            AttributeInstance armorAttr = entity.getAttribute(Attributes.ARMOR);
            if (armorAttr != null) {
                armorAttr.removeModifier(COMP_ARMOR_UUID);
                if (bonusArmor > 0) {
                    armorAttr.addPermanentModifier(new AttributeModifier(COMP_ARMOR_UUID, "OriginStats Companion Armor", bonusArmor, AttributeModifier.Operation.ADDITION));
                }
            }
        });
    }

    public static void updateOwnerCompanions(ServerPlayer player) {
        if (player == null || player.level() == null) return;
        ServerLevel level = player.serverLevel();
        UUID playerUuid = player.getUUID();

        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof LivingEntity living && isCompanionOf(living, playerUuid)) {
                updateCompanionStats(living, player);
            }
        }
    }

    public static boolean isCompanionOf(Entity entity, UUID playerUuid) {
        if (entity == null || playerUuid == null) return false;
        if (entity instanceof net.minecraft.world.entity.OwnableEntity ownable) {
            if (playerUuid.equals(ownable.getOwnerUUID())) return true;
        }
        if (entity.getTags().contains("owner_" + playerUuid.toString())) return true;

        CompoundTag nbt = entity.getPersistentData();
        if (nbt.contains("ownerUUID")) {
            try {
                if (playerUuid.equals(UUID.fromString(nbt.getString("ownerUUID")))) return true;
            } catch (Exception e) {}
        }
        if (nbt.contains("Owner")) {
            try {
                if (playerUuid.equals(nbt.getUUID("Owner"))) return true;
            } catch (Exception e) {}
        }

        // Tải NBT đầy đủ (Loại 1: Petting Mobs & Loại 2: HumanCompanions)
        CompoundTag fullNbt = entity.saveWithoutId(new CompoundTag());
        if (fullNbt.contains("Owner")) {
            try {
                if (playerUuid.equals(fullNbt.getUUID("Owner"))) return true;
            } catch (Exception e) {}
        }
        return false;
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel() == null || event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof LivingEntity living) {
            MinecraftServer server = living.getServer();
            if (server != null) {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    if (isCompanionOf(living, player.getUUID())) {
                        updateCompanionStats(living, player);
                        break;
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel() == null || event.getLevel().isClientSide()) return;
        if (event.getTarget() instanceof LivingEntity living && event.getEntity() instanceof ServerPlayer player) {
            // Khi người chơi tương tác chuột phải (thuê lính, mở túi đồ, đổi tên, ra lệnh)
            if (isCompanionOf(living, player.getUUID())) {
                updateCompanionStats(living, player);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (event.getEntity() == null || event.getEntity().level() == null || event.getEntity().level().isClientSide()) return;
        LivingEntity living = event.getEntity();
        MinecraftServer server = living.getServer();
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (isCompanionOf(living, player.getUUID())) {
                    updateCompanionStats(living, player);
                    break;
                }
            }
        }
    }
}
