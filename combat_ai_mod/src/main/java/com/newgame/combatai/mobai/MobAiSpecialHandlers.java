package com.newgame.combatai.mobai;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Species mechanics replacing Epic Siege:
 *  - Creeper: jockey, breaching, napalm, powered, walkingFuse, John Cena variant
 *  - Spider: cobweb snare
 *  - Witch: custom potion pool
 *  - Safe AI TNT: breaks ZERO blocks while retaining damage & knockback
 */
public class MobAiSpecialHandlers {

    private static void setCreeperPowered(Creeper creeper) {
        CompoundTag tag = new CompoundTag();
        creeper.addAdditionalSaveData(tag);
        tag.putBoolean("powered", true);
        creeper.readAdditionalSaveData(tag);
    }

    /** Applied once per newly spawned Creeper in MobAiEvents. */
    public static void enhanceCreeper(Creeper creeper, ServerLevel level) {
        if (MobAiBlacklist.isExcluded(creeper)) return;
        var rng = level.getRandom();

        // Powered rarity
        if (MobAiConfig.CREEPER_POWERED_CHANCE > 0 && rng.nextDouble() < MobAiConfig.CREEPER_POWERED_CHANCE) {
            setCreeperPowered(creeper);
        }

        // John Cena rare variant
        if (MobAiConfig.CREEPER_CENA_CHANCE > 0 && rng.nextDouble() < MobAiConfig.CREEPER_CENA_CHANCE) {
            creeper.addTag(MobAiBlacklist.TAG_CENA);
            creeper.setCustomName(Component.literal("§6JOHN CENA"));
            creeper.setCustomNameVisible(true);
            setCreeperPowered(creeper);
            level.playSound(null, creeper.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 1.0f, 1.0f);
        }

        // Creeper Jockey (never mounts easy_npc / squad_ally)
        if (!creeper.isPassenger() && MobAiConfig.CREEPER_JOCKEY_CHANCE > 0
                && rng.nextDouble() < MobAiConfig.CREEPER_JOCKEY_CHANCE) {
            List<Mob> candidates = level.getEntitiesOfClass(Mob.class, creeper.getBoundingBox().inflate(5.0),
                    m -> m != creeper && m.isAlive() && m.getPassengers().isEmpty()
                            && MobAiBlacklist.isManagedHostile(m) && !(m instanceof Creeper));
            if (!candidates.isEmpty()) {
                Mob mount = candidates.get(rng.nextInt(candidates.size()));
                creeper.startRiding(mount, true);
            }
        }
    }

    /** Per-tick Creeper enhancements: walkingFuse & breaching. */
    public static void tickCreeper(Creeper creeper) {
        if (creeper.level().isClientSide || MobAiBlacklist.isExcluded(creeper)) return;
        LivingEntity target = creeper.getTarget();

        // walkingFuse: keep moving toward target even while swelling
        if (MobAiConfig.CREEPER_WALKING_FUSE && creeper.getSwellDir() > 0 && target != null && target.isAlive()) {
            creeper.getNavigation().moveTo(target, 1.05);
        }

        // breaching: if blocked right against a diggable wall with target behind it, start swelling
        if (MobAiConfig.CREEPER_BREACHING && target != null && target.isAlive() && creeper.getSwellDir() <= 0) {
            double dist = creeper.distanceTo(target);
            if (dist > 2.5 && dist < 8.0 && !creeper.getSensing().hasLineOfSight(target)
                    && creeper.horizontalCollision && creeper.tickCount % 20 == 0) {
                BlockPos front = creeper.blockPosition().relative(creeper.getDirection());
                if (!MobAiBlacklist.isUndiggable(creeper.level(), front, creeper.level().getBlockState(front))) {
                    creeper.ignite();
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (event.getLevel().isClientSide) return;
        Entity source = event.getExplosion().getDirectSourceEntity();

        // Safe AI TNT: ZERO block destruction AND zero damage/knockback to thrower & hostile allies!
        if (source instanceof PrimedTnt tnt && tnt.getTags().contains(MobAiBlacklist.TAG_AI_TNT)) {
            event.getAffectedBlocks().clear();
            Entity owner = tnt.getOwner();
            event.getAffectedEntities().removeIf(ent -> ent == owner || MobAiBlacklist.isManagedHostile(ent));
            return;
        }

        // Creeper napalm: leave a small harmless fire patch on craters
        if (MobAiConfig.CREEPER_NAPALM && source instanceof Creeper c && !MobAiBlacklist.isExcluded(c)) {
            ServerLevel sl = (ServerLevel) event.getLevel();
            var rng = sl.getRandom();
            for (BlockPos bp : event.getAffectedBlocks()) {
                if (rng.nextFloat() < 0.22f) {
                    BlockPos below = bp.below();
                    BlockState bs = sl.getBlockState(below);
                    if (!bs.isAir() && bs.isSolidRender(sl, below) && sl.getBlockState(bp).isAir()) {
                        sl.setBlock(bp, Blocks.FIRE.defaultBlockState(), 3);
                    }
                }
            }
        }
    }

    /** Spider webbing: chance to snare target in a cobweb (never overwrites non-replaceable blocks). */
    @SubscribeEvent
    public void onSpiderHit(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        Entity atk = event.getSource().getEntity();
        if (!(atk instanceof Spider spider) || MobAiBlacklist.isExcluded(spider)) return;
        if (MobAiConfig.SPIDER_WEBBING_CHANCE <= 0) return;
        if (spider.level().getRandom().nextDouble() >= MobAiConfig.SPIDER_WEBBING_CHANCE) return;

        LivingEntity victim = event.getEntity();
        BlockPos pos = victim.blockPosition();
        BlockState cur = victim.level().getBlockState(pos);
        if (cur.isAir() || cur.canBeReplaced()) {
            victim.level().setBlock(pos, Blocks.COBWEB.defaultBlockState(), 3);
        }
    }

    /** Pick a custom Witch potion stack from MobAiConfig.WITCH_POTIONS. */
    public static ItemStack createCustomWitchPotion(ServerLevel level) {
        String spec = MobAiConfig.WITCH_POTIONS[level.getRandom().nextInt(MobAiConfig.WITCH_POTIONS.length)];
        String[] parts = spec.split(":");
        if (parts.length < 4) return ItemStack.EMPTY;
        ResourceLocation id = new ResourceLocation(parts[0], parts[1]);
        int duration = Integer.parseInt(parts[2]);
        int amp = Integer.parseInt(parts[3]);
        MobEffect eff = ForgeRegistries.MOB_EFFECTS.getValue(id);
        if (eff == null) return ItemStack.EMPTY;
        ItemStack pot = new ItemStack(Items.SPLASH_POTION);
        PotionUtils.setCustomEffects(pot, List.of(new MobEffectInstance(eff, duration, amp)));
        return pot;
    }

    /** Replace Witch's default thrown potion with one from the configured custom pool. */
    public static void customizeWitchPotion(ThrownPotion thrown, Witch witch) {
        if (!(witch.level() instanceof ServerLevel sl) || MobAiBlacklist.isExcluded(witch)) return;
        ItemStack custom = createCustomWitchPotion(sl);
        if (!custom.isEmpty()) {
            thrown.setItem(custom);
        }
    }
}
