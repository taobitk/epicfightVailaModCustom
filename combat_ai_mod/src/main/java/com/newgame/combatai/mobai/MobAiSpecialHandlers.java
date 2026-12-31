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
import net.minecraft.world.entity.npc.Villager;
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

    /** Per-tick Creeper enhancements: walkingFuse, committedFuse & aggressive breaching. */
    public static void tickCreeper(Creeper creeper) {
        if (creeper.level().isClientSide || MobAiBlacklist.isExcluded(creeper)) return;
        if (!(creeper.level() instanceof ServerLevel sl)) return;
        LivingEntity target = creeper.getTarget();
        CompoundTag pd = creeper.getPersistentData();

        // walkingFuse: keep moving toward target even while swelling
        if (MobAiConfig.CREEPER_WALKING_FUSE && creeper.getSwellDir() > 0 && target != null && target.isAlive()) {
            creeper.getNavigation().moveTo(target, 1.05);
        }

        // committedFuse: once swelling starts within range, lock ignite() so backing away cannot cancel it
        if (MobAiConfig.CREEPER_COMMITTED_FUSE && !creeper.isIgnited() && creeper.getSwellDir() > 0
                && target != null && target.isAlive()
                && creeper.distanceTo(target) <= MobAiConfig.CREEPER_COMMITTED_FUSE_RANGE) {
            creeper.ignite();
        }

        // breaching: explode walls/doors to reach player/target OR nearby villager houses (when player is nearby)
        if (MobAiConfig.CREEPER_BREACHING && !creeper.isIgnited() && creeper.getSwellDir() <= 0) {
            LivingEntity breachTarget = (target != null && target.isAlive()
                    && creeper.distanceTo(target) <= MobAiConfig.CREEPER_BREACH_RANGE)
                    ? target
                    : findNearbyVillagerBreachTarget(creeper, sl);

            if (breachTarget != null) {
                double dist = creeper.distanceTo(breachTarget);
                boolean blockedView = !creeper.getSensing().hasLineOfSight(breachTarget);
                boolean stuck = creeper.horizontalCollision || creeper.getNavigation().isDone();
                if (dist > 1.8 && (blockedView || stuck)) {
                    int stuckTicks = pd.getInt("hs_creeper_stuck") + 1;
                    pd.putInt("hs_creeper_stuck", stuckTicks);
                    if (creeper.getTarget() == null && breachTarget instanceof Villager) {
                        creeper.getNavigation().moveTo(breachTarget, 1.0);
                    }
                    // Ignite immediately on collision after brief stall, or after stuck threshold if a wall blocks path
                    boolean shouldCheckBreak = (creeper.horizontalCollision && stuckTicks >= 10)
                            || stuckTicks >= MobAiConfig.CREEPER_BREACH_STUCK_TICKS;
                    if (shouldCheckBreak && hasBreachableObstacle(creeper, sl, breachTarget)) {
                        creeper.ignite();
                        pd.remove("hs_creeper_stuck");
                    }
                } else {
                    pd.remove("hs_creeper_stuck");
                }
            } else if (pd.contains("hs_creeper_stuck")) {
                pd.remove("hs_creeper_stuck");
            }
        }
    }

    /** Find a nearby villager behind a wall/door when at least one player is nearby (avoids wiping distant villages). */
    private static Villager findNearbyVillagerBreachTarget(Creeper creeper, ServerLevel sl) {
        if (!MobAiConfig.CREEPER_BREACH_VILLAGERS) return null;
        if (sl.getNearestPlayer(creeper, MobAiConfig.CREEPER_VILLAGER_PLAYER_RANGE) == null) return null;
        double range = MobAiConfig.CREEPER_VILLAGER_BREACH_RANGE;
        double rangeSq = range * range;
        List<Villager> villagers = sl.getEntitiesOfClass(
                Villager.class,
                creeper.getBoundingBox().inflate(range),
                v -> v.isAlive()
                        && !v.getTags().contains(com.newgame.combatai.squad.SquadCoordinator.TAG_ALLY)
                        && creeper.distanceToSqr(v) <= rangeSq
        );
        if (villagers.isEmpty()) return null;
        Villager best = null;
        double bestDist = Double.MAX_VALUE;
        for (Villager v : villagers) {
            double d = creeper.distanceToSqr(v);
            if (d < bestDist) {
                bestDist = d;
                best = v;
            }
        }
        return best;
    }

    /** Check whether a diggable block lies directly in front of the creeper or toward its breach target. */
    private static boolean hasBreachableObstacle(Creeper creeper, ServerLevel sl, LivingEntity target) {
        double dx = target.getX() - creeper.getX();
        double dz = target.getZ() - creeper.getZ();
        BlockPos base = creeper.blockPosition();
        BlockPos toward = (Math.abs(dx) >= Math.abs(dz))
                ? base.offset(dx >= 0 ? 1 : -1, 0, 0)
                : base.offset(0, 0, dz >= 0 ? 1 : -1);
        BlockPos[] candidates = {
                toward,
                toward.above(),
                base.relative(creeper.getDirection()),
                base.relative(creeper.getDirection()).above()
        };
        for (BlockPos pos : candidates) {
            BlockState bs = sl.getBlockState(pos);
            if (!bs.isAir() && !MobAiBlacklist.isUndiggable(sl, pos, bs)) {
                return true;
            }
        }
        return false;
    }

    /** Any LivingEntity hitting a Creeper triggers an unstoppable ignite() (ignores environmental damage). */
    @SubscribeEvent
    public void onCreeperHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (!MobAiConfig.CREEPER_IGNITE_ON_HURT || MobAiConfig.CREEPER_HURT_IGNITE_CHANCE <= 0) return;
        if (!(event.getEntity() instanceof Creeper creeper) || MobAiBlacklist.isExcluded(creeper)) return;
        if (creeper.isIgnited() || event.getAmount() <= 0f) return;
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof LivingEntity) || attacker == creeper) return;
        if (MobAiConfig.CREEPER_HURT_IGNITE_CHANCE >= 1.0
                || creeper.level().getRandom().nextDouble() < MobAiConfig.CREEPER_HURT_IGNITE_CHANCE) {
            creeper.ignite();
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
