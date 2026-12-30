package com.newgame.combatai.mobai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

/**
 * Modular Forge Goals replacing Improved Mobs + Epic Siege without overriding vanilla navigation.
 * Covers: Awareness/Xray, Ladder, BlockDig, PillarBuild, JumpAtTarget, ItemAI (safe TNT,
 * Fishing Rod pull, Ender Pearl blink), AvoidExplosion/Strafe, EnhancedSwim, VillagerAvoid, Wander.
 */
public final class MobAiGoals {
    private MobAiGoals() {}

    /** AI-01 / AI-02: Extended 48-block awareness & 64-block Xray player targeting (staggered scan). */
    public static class AwarenessXrayTargetGoal extends Goal {
        private final Mob mob;
        private int scanCd;

        public AwarenessXrayTargetGoal(Mob mob) {
            this.mob = mob;
            this.scanCd = Math.abs(mob.getId() * 7) % 20;
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null && mob.getTarget().isAlive()) return false;
            if (--scanCd > 0) return false;
            scanCd = 20;
            return findPlayer() != null;
        }

        @Override
        public boolean canContinueToUse() {
            return false; // One-shot target acquisition; vanilla target keeps chasing
        }

        @Override
        public void start() {
            Player p = findPlayer();
            if (p != null) {
                mob.setTarget(p);
            }
        }

        private Player findPlayer() {
            Level lv = mob.level();
            double maxR = MobAiConfig.XRAY_DISTANCE;
            Player nearest = lv.getNearestPlayer(mob.getX(), mob.getY(), mob.getZ(), maxR,
                    e -> e instanceof Player pl && pl.isAlive() && !pl.isCreative() && !pl.isSpectator());
            if (nearest == null) return null;
            double dist = mob.distanceTo(nearest);
            boolean los = mob.getSensing().hasLineOfSight(nearest);
            double losMax = (mob instanceof net.minecraft.world.entity.monster.AbstractSkeleton)
                    ? MobAiConfig.SKELETON_FIRE_DISTANCE : MobAiConfig.AWARENESS_RADIUS;
            if (los && dist <= losMax) return nearest;
            if (!los && dist <= MobAiConfig.XRAY_DISTANCE) return nearest;
            return null;
        }
    }

    /** AI-09: Climb ladders smoothly toward target located above. */
    public static class LadderClimbGoal extends Goal {
        private final Mob mob;

        public LadderClimbGoal(Mob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            LivingEntity t = mob.getTarget();
            return t != null && t.isAlive() && t.getY() > mob.getY() + 0.6 && mob.onClimbable();
        }

        @Override
        public void tick() {
            Vec3 dm = mob.getDeltaMovement();
            mob.setDeltaMovement(dm.x * 0.85, Math.max(dm.y, 0.22), dm.z * 0.85);
            mob.hasImpulse = true;
        }
    }

    /** AI-10: Undead dig through blocking walls (respecting diggingBlacklist & tool check). */
    public static class BlockDigGoal extends Goal {
        private final Mob mob;
        private BlockPos targetBlock = null;
        private int breakProgress = 0;
        private int maxTicks = 60;
        private int scanCd = 0;

        public BlockDigGoal(Mob mob) {
            this.mob = mob;
            this.scanCd = Math.abs(mob.getId() * 5) % MobAiConfig.DIG_SCAN_INTERVAL;
        }

        private boolean hasDigTool() {
            if (!MobAiConfig.DIG_REQUIRES_TOOL) return true;
            ItemStack main = mob.getMainHandItem();
            return !main.isEmpty() && (main.getItem().toString().contains("pickaxe")
                    || main.getItem().toString().contains("axe")
                    || main.getItem().toString().contains("shovel"));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive() || !hasDigTool()) return false;
            if (mob.getSensing().hasLineOfSight(t) && !mob.horizontalCollision) return false;
            if (--scanCd > 0) return false;
            scanCd = MobAiConfig.DIG_SCAN_INTERVAL;
            BlockPos bp = findBlockingBlock(t);
            if (bp == null) return false;
            targetBlock = bp;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (targetBlock == null || mob.getTarget() == null || !mob.getTarget().isAlive()) return false;
            if (mob.distanceToSqr(Vec3.atCenterOf(targetBlock)) > 16.0) return false;
            return !MobAiBlacklist.isUndiggable(mob.level(), targetBlock, mob.level().getBlockState(targetBlock));
        }

        @Override
        public void start() {
            breakProgress = 0;
            BlockState st = mob.level().getBlockState(targetBlock);
            float hardness = Math.max(0.5f, st.getDestroySpeed(mob.level(), targetBlock));
            maxTicks = Mth.clamp(Math.round(hardness * 18.0f), 16, 120);
        }

        @Override
        public void stop() {
            if (targetBlock != null) {
                mob.level().destroyBlockProgress(mob.getId(), targetBlock, -1);
            }
            targetBlock = null;
            breakProgress = 0;
        }

        @Override
        public void tick() {
            if (targetBlock == null) return;
            mob.getLookControl().setLookAt(Vec3.atCenterOf(targetBlock));
            breakProgress++;
            if (breakProgress % 8 == 0) {
                mob.swing(InteractionHand.MAIN_HAND);
                mob.level().playSound(null, targetBlock,
                        mob.level().getBlockState(targetBlock).getSoundType().getHitSound(),
                        SoundSource.HOSTILE, 0.5f, 0.9f);
            }
            int stage = Math.min(9, (breakProgress * 10) / Math.max(1, maxTicks));
            mob.level().destroyBlockProgress(mob.getId(), targetBlock, stage);
            if (breakProgress >= maxTicks) {
                mob.level().destroyBlock(targetBlock, true, mob);
                mob.level().destroyBlockProgress(mob.getId(), targetBlock, -1);
                targetBlock = null;
                breakProgress = 0;
            }
        }

        private BlockPos findBlockingBlock(LivingEntity t) {
            Vec3 dir = t.position().subtract(mob.position());
            double h = dir.horizontalDistance();
            if (h < 0.01) return null;
            Direction facing = Direction.getNearest(dir.x, 0, dir.z);
            BlockPos eyeFront = mob.blockPosition().above().relative(facing);
            BlockState bsEye = mob.level().getBlockState(eyeFront);
            if (!MobAiBlacklist.isUndiggable(mob.level(), eyeFront, bsEye)) return eyeFront;
            BlockPos footFront = mob.blockPosition().relative(facing);
            BlockState bsFoot = mob.level().getBlockState(footFront);
            if (!MobAiBlacklist.isUndiggable(mob.level(), footFront, bsFoot)) return footFront;
            return null;
        }
    }

    /** AI-11: Capped anti-pillar cobblestone climbing when target stands higher up. */
    public static class PillarBuildGoal extends Goal {
        private final Mob mob;
        private int cd = 20;
        private int placed = 0;

        public PillarBuildGoal(Mob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            if (placed >= MobAiConfig.PILLAR_MAX_PLACED_PER_MOB) return false;
            if (--cd > 0) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            double dy = t.getY() - mob.getY();
            double hDist = Math.hypot(t.getX() - mob.getX(), t.getZ() - mob.getZ());
            if (dy < 0.8 || hDist > 10.0) return false;
            if (!mob.onGround()) return false;
            // Local active builder density cap (uses expiring gameTime stamp instead of permanent tag)
            long now = mob.level().getGameTime();
            List<Mob> near = mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(10.0),
                    m -> m != mob && m.isAlive() && m.getPersistentData().getLong("hs_pillar_until") > now);
            return near.size() < MobAiConfig.PILLAR_LOCAL_MOB_CAP;
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            BlockPos feet = mob.blockPosition();
            BlockPos head = feet.above(2);
            if (!mob.level().getBlockState(head).isAir() || !mob.level().getBlockState(feet).isAir()) {
                cd = MobAiConfig.PILLAR_COOLDOWN_TICKS;
                return;
            }
            mob.getPersistentData().putLong("hs_pillar_until", mob.level().getGameTime() + 80L);
            mob.setPos(feet.getX() + 0.5, feet.getY() + 1.05, feet.getZ() + 0.5);
            mob.level().setBlock(feet, Blocks.COBBLESTONE.defaultBlockState(), 3);
            mob.level().playSound(null, feet, SoundEvents.STONE_PLACE, SoundSource.HOSTILE, 0.7f, 1.0f);
            placed++;
            cd = MobAiConfig.PILLAR_COOLDOWN_TICKS;
        }
    }

    /** AI-12: Jump/leap toward target across low ledges/gaps. */
    public static class JumpAtTargetGoal extends Goal {
        private final Mob mob;
        private int cd = 0;

        public JumpAtTargetGoal(Mob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            if (--cd > 0 || !mob.onGround()) return false;
            LivingEntity t = mob.getTarget();
            if (t == null || !t.isAlive()) return false;
            double d = mob.distanceTo(t);
            return d >= 2.2 && d <= 5.0 && (mob.horizontalCollision || t.getY() > mob.getY() + 0.8);
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            Vec3 dir = t.position().subtract(mob.position()).normalize();
            mob.setDeltaMovement(dir.x * 0.35, MobAiConfig.JUMP_HEIGHT, dir.z * 0.35);
            mob.hasImpulse = true;
            cd = 45;
        }
    }

    /**
     * AI-08: Intelligent ItemAI replacing Improved Mobs' ItemUseGoal.
     * Supports anti-pillar Safe TNT (ZERO block damage!), Fishing Rod pull-down, and Ender Pearl blink.
     */
    public static class ItemUseAiGoal extends Goal {
        private final Mob mob;
        private int cd;

        public ItemUseAiGoal(Mob mob) {
            this.mob = mob;
            this.cd = 40 + Math.abs(mob.getId() * 13) % 40;
        }

        @Override
        public boolean canUse() {
            if (!mob.getTags().contains(MobAiBlacklist.TAG_AI_ITEM_USER)) return false;
            if (--cd > 0) return false;
            LivingEntity t = mob.getTarget();
            return t != null && t.isAlive() && mob.level() instanceof ServerLevel;
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            LivingEntity t = mob.getTarget();
            if (t == null || !(mob.level() instanceof ServerLevel sl)) return;
            double dist = mob.distanceTo(t);
            double dy = t.getY() - mob.getY();
            var rng = sl.getRandom();

            // Priority 1: If target is elevated (>= 2.5 blocks above), use Fishing Rod pull, Ender Pearl, or Safe TNT!
            if (dy >= 2.5 && dist <= MobAiConfig.ITEM_PEARL_RANGE) {
                int roll = rng.nextInt(3);
                if (roll == 0 && dist <= MobAiConfig.ITEM_ROD_RANGE) {
                    pullTargetDown(t, sl);
                } else if (roll == 1 && dist >= 4.0) {
                    throwEnderPearl(t, sl);
                } else if (dist <= MobAiConfig.ITEM_TNT_RANGE) {
                    throwSafeTnt(t, sl);
                }
                cd = MobAiConfig.ITEM_AI_COOLDOWN_TICKS;
                return;
            }

            // Priority 2: Mid-range safe TNT flush-out (knockback + damage, ZERO blocks destroyed)
            if (dist >= 4.5 && dist <= MobAiConfig.ITEM_TNT_RANGE && mob.getSensing().hasLineOfSight(t)) {
                throwSafeTnt(t, sl);
                cd = MobAiConfig.ITEM_AI_COOLDOWN_TICKS + 40;
            } else {
                cd = 30;
            }
        }

        private void throwSafeTnt(LivingEntity t, ServerLevel sl) {
            PrimedTnt tnt = new PrimedTnt(sl, mob.getX(), mob.getEyeY(), mob.getZ(), mob);
            tnt.addTag(MobAiBlacklist.TAG_AI_TNT);
            tnt.setFuse(45);
            Vec3 d = t.position().add(0, 0.5, 0).subtract(mob.getEyePosition());
            double h = Math.max(0.1, d.horizontalDistance());
            tnt.setDeltaMovement(d.x / h * 0.52, Math.min(0.65, 0.25 + d.y / h * 0.3), d.z / h * 0.52);
            sl.addFreshEntity(tnt);
            sl.playSound(null, mob.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.HOSTILE, 0.8f, 1.1f);
            mob.swing(InteractionHand.MAIN_HAND);
        }

        private void pullTargetDown(LivingEntity t, ServerLevel sl) {
            Vec3 pull = mob.position().subtract(t.position());
            double len = Math.max(0.1, pull.horizontalDistance());
            t.setDeltaMovement(pull.x / len * 0.75, Math.min(-0.25, t.getDeltaMovement().y - 0.15), pull.z / len * 0.75);
            t.hurtMarked = true;
            sl.playSound(null, mob.blockPosition(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.HOSTILE, 0.9f, 0.9f);
            mob.swing(InteractionHand.MAIN_HAND);
        }

        private void throwEnderPearl(LivingEntity t, ServerLevel sl) {
            ThrownEnderpearl pearl = new ThrownEnderpearl(sl, mob);
            double dx = t.getX() - mob.getX();
            double dy = t.getY() + 0.5 - pearl.getY();
            double dz = t.getZ() - mob.getZ();
            pearl.shoot(dx, dy + Math.hypot(dx, dz) * 0.2, dz, 1.25f, 1.0f);
            sl.addFreshEntity(pearl);
            sl.playSound(null, mob.blockPosition(), SoundEvents.ENDER_PEARL_THROW, SoundSource.HOSTILE, 0.9f, 1.0f);
            mob.swing(InteractionHand.MAIN_HAND);
        }
    }

    /** AI-07: Flee imminent primed TNT + subtle combat strafing. */
    public static class AvoidExplosionStrafeGoal extends Goal {
        private final PathfinderMob mob;
        private Vec3 fleeTarget = null;

        public AvoidExplosionStrafeGoal(PathfinderMob mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            List<PrimedTnt> tnts = mob.level().getEntitiesOfClass(PrimedTnt.class, mob.getBoundingBox().inflate(7.0));
            if (tnts.isEmpty()) return false;
            PrimedTnt nearest = tnts.get(0);
            Vec3 away = mob.position().subtract(nearest.position());
            if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
            fleeTarget = mob.position().add(away.normalize().scale(8.0));
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return fleeTarget != null && !mob.level().getEntitiesOfClass(PrimedTnt.class, mob.getBoundingBox().inflate(7.5)).isEmpty();
        }

        @Override
        public void tick() {
            if (fleeTarget != null) {
                if (mob.getNavigation().isDone()) {
                    mob.getNavigation().moveTo(fleeTarget.x, fleeTarget.y, fleeTarget.z, 1.35);
                }
                Vec3 dir = fleeTarget.subtract(mob.position());
                double h = dir.horizontalDistance();
                if (h > 0.1) {
                    mob.getMoveControl().setWantedPosition(fleeTarget.x, fleeTarget.y, fleeTarget.z, 1.35);
                }
            }
        }

        @Override
        public void stop() {
            fleeTarget = null;
        }
    }

    /** AI-04: Keep chasing mobs buoyant & steering cleanly across deep water. */
    public static class EnhancedSwimGoal extends Goal {
        private final Mob mob;

        public EnhancedSwimGoal(Mob mob) {
            this.mob = mob;
        }

        @Override
        public boolean canUse() {
            return mob.isInWater() && mob.getTarget() != null && mob.getTarget().isAlive();
        }

        @Override
        public void tick() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            Vec3 dm = mob.getDeltaMovement();
            Vec3 dir = t.position().subtract(mob.position()).normalize();
            double up = (mob.isUnderWater() || t.getY() >= mob.getY()) ? 0.06 : 0.02;
            mob.setDeltaMovement(dm.x + dir.x * 0.035, Math.min(0.18, dm.y + up), dm.z + dir.z * 0.035);
            mob.hasImpulse = true;
        }
    }

    /** AI-06: Villagers actively flee nearby hostile undead mobs. */
    public static class VillagerAvoidHostileGoal extends Goal {
        private final Villager villager;
        private Monster threat;

        public VillagerAvoidHostileGoal(Villager villager) {
            this.villager = villager;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            List<Monster> near = villager.level().getEntitiesOfClass(Monster.class, villager.getBoundingBox().inflate(10.0),
                    m -> m.isAlive() && !MobAiBlacklist.isExcluded(m));
            if (near.isEmpty()) return false;
            threat = near.get(0);
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return threat != null && threat.isAlive() && villager.distanceTo(threat) < 13.0;
        }

        @Override
        public void tick() {
            if (threat == null) return;
            if (villager.getNavigation().isDone()) {
                Vec3 pos = DefaultRandomPos.getPosAway(villager, 12, 5, threat.position());
                if (pos != null) {
                    villager.getNavigation().moveTo(pos.x, pos.y, pos.z, 0.85);
                } else {
                    Vec3 away = villager.position().subtract(threat.position()).normalize().scale(8.0);
                    villager.getNavigation().moveTo(villager.getX() + away.x, villager.getY(), villager.getZ() + away.z, 0.85);
                }
            }
        }
    }

    /** AI-05: Low-cost extended wandering so idle mobs do not stand frozen. */
    public static class ExtendedWanderGoal extends Goal {
        private final PathfinderMob mob;
        private int cd;

        public ExtendedWanderGoal(PathfinderMob mob) {
            this.mob = mob;
            this.cd = 40 + Math.abs(mob.getId() * 11) % 60;
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null) return false;
            if (--cd > 0) return false;
            cd = 60 + mob.getRandom().nextInt(60);
            return mob.getNavigation().isDone();
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            Vec3 pos = DefaultRandomPos.getPos(mob, 14, 5);
            if (pos != null) {
                mob.getNavigation().moveTo(pos.x, pos.y, pos.z, 0.9);
            }
        }
    }
}
