package com.newgame.combatai.squad;

import com.newgame.combatai.CombatAiBrain;
import com.newgame.combatai.roster.OriginClassHelper;
import com.newgame.combatai.roster.SquadRosterManager;
import yesman.epicfight.world.entity.ai.goal.AnimatedAttackGoal;
import yesman.epicfight.world.entity.ai.goal.TargetChasingGoal;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.List;
import java.util.UUID;

/**
 * Forge event hooks for Player Sim + Companion NPC squad coordination & friendly-fire protection.
 */
public class SquadEventHandler {
    private static final String[] PARRY_ANIMS = {
            "epicfight:biped/skill/guard_sword_hit_active1",
            "epicfight:biped/skill/guard_sword_hit_active2",
            "epicfight:biped/skill/guard_sword_hit_active3"
    };

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            SquadRosterManager.recallAll(sp);
            SquadNetwork.syncAllyEntityIds(sp);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            SquadRosterManager.recallAll(sp);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            SquadNetwork.syncAllyEntityIds(sp);
        }
    }

    @SubscribeEvent
    public void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getEntity().level().isClientSide) return;
        var oldData = event.getOriginal().getPersistentData();
        var newData = event.getEntity().getPersistentData();
        if (oldData.contains(SquadRosterManager.NBT_ROSTER)) {
            newData.put(SquadRosterManager.NBT_ROSTER, oldData.get(SquadRosterManager.NBT_ROSTER).copy());
        }
        if (oldData.contains(SquadPlayerConfig.NBT_KEY)) {
            newData.put(SquadPlayerConfig.NBT_KEY, oldData.get(SquadPlayerConfig.NBT_KEY).copy());
        }
        if (oldData.contains(OriginClassHelper.NBT_EXTRA_SLOTS)) {
            newData.putInt(OriginClassHelper.NBT_EXTRA_SLOTS, oldData.getInt(OriginClassHelper.NBT_EXTRA_SLOTS));
        }
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer newPlayer) {
            SquadRosterManager.recallAll(newPlayer);
        }
    }

    private static final class SquadTargetGoal extends NearestAttackableTargetGoal<PathfinderMob> {
        SquadTargetGoal(Monster monster) {
            super(monster, PathfinderMob.class, 2, false, false,
                    e -> e != null && e.isAlive() && !e.isRemoved() && SquadCoordinator.isAlly(e));
        }

        @Override
        protected void findTarget() {
            double range = Math.max(24.0, this.getFollowDistance());
            List<PathfinderMob> allies = this.mob.level().getEntitiesOfClass(
                    PathfinderMob.class,
                    this.mob.getBoundingBox().inflate(range, 8.0, range),
                    e -> e.isAlive() && !e.isRemoved() && SquadCoordinator.isAlly(e) && this.mob.canAttack(e)
            );
            PathfinderMob nearest = null;
            double bestSq = Double.MAX_VALUE;
            for (PathfinderMob a : allies) {
                double dSq = this.mob.distanceToSqr(a);
                if (dSq < bestSq) {
                    bestSq = dSq;
                    nearest = a;
                }
            }
            this.target = nearest;
        }

        @Override
        public boolean canUse() {
            LivingEntity cur = this.mob.getTarget();
            if (cur != null && cur.isAlive() && !cur.isRemoved()) return false;
            this.findTarget();
            return this.target != null;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = this.mob.getTarget();
            if (target == null || !target.isAlive() || target.isRemoved()) {
                this.mob.setTarget(null);
                this.target = null;
                return false;
            }
            return super.canContinueToUse();
        }
    }

    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!(event.getEntity() instanceof Monster monster)) return;
        if (SquadCoordinator.isAlly(monster)) return;
        // Remove EasyNPC's buggy NearestAttackableEasyNPCTargetGoal which locks onto discarded/recalled NPCs forever!
        monster.targetSelector.getAvailableGoals().removeIf(wg ->
                wg.getGoal().getClass().getSimpleName().equals("NearestAttackableEasyNPCTargetGoal"));
        // Check live targetSelector instead of a persistent NBT tag so chunk/world reload re-attaches it!
        for (var wg : monster.targetSelector.getAvailableGoals()) {
            if (wg.getGoal() instanceof SquadTargetGoal) return;
        }
        monster.targetSelector.addGoal(2, new SquadTargetGoal(monster));
    }

    @SubscribeEvent
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide) return;
        if (event.getTarget().getTags().contains(SquadCoordinator.TAG_ALLY)) {
            // Block manual right-click gear swapping: upgrades MUST go through /squad GUI!
            event.setCanceled(true);
            event.getEntity().displayClientMessage(
                    Component.literal("§e[Squad] Dùng §b/squad §eđể quản lý & nâng cấp trang bị cho lính!"), true);
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) return;
        if (entity instanceof ServerPlayer sp) {
            SquadRosterManager.recallAll(sp);
            return;
        }
        if (!(entity instanceof Mob mob)) return;
        if (mob.getTags().contains(SquadCoordinator.TAG_ALLY) && mob.level() instanceof ServerLevel sl) {
            SquadRosterManager.handleSoldierDeath(sl, mob);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !SquadCoordinator.isAlly(entity)) return;
        LivingEntity next = event.getNewTarget();
        if (next != null && SquadCoordinator.isSameSquad(entity, next)) {
            event.setCanceled(true);
        }
    }

    private int serverAggroTick = 0;

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        serverAggroTick++;
        if (serverAggroTick % 10 != 0) return;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            java.util.List<PathfinderMob> allies = new java.util.ArrayList<>();
            java.util.List<Monster> idleMonsters = new java.util.ArrayList<>();
            for (Entity ent : level.getAllEntities()) {
                if (!ent.isAlive() || ent.isRemoved()) continue;
                if (ent instanceof PathfinderMob pm && SquadCoordinator.isAlly(pm)) {
                    allies.add(pm);
                } else if (ent instanceof Monster m && !SquadCoordinator.isAlly(m)) {
                    LivingEntity t = m.getTarget();
                    if (t == null || !t.isAlive() || t.isRemoved()) {
                        idleMonsters.add(m);
                    }
                }
            }
            if (allies.isEmpty() || idleMonsters.isEmpty()) continue;
            for (Monster m : idleMonsters) {
                PathfinderMob nearest = null;
                double bestSq = 24.0 * 24.0;
                for (PathfinderMob a : allies) {
                    if (Math.abs(a.getY() - m.getY()) > 8.0) continue;
                    double dSq = m.distanceToSqr(a);
                    if (dSq < bestSq && m.canAttack(a)) {
                        bestSq = dSq;
                        nearest = a;
                    }
                }
                if (nearest != null) {
                    m.setTarget(nearest);
                }
            }
        }
    }

    @SubscribeEvent
    public void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !entity.isAlive() || !(entity instanceof PathfinderMob mob)) return;
        if (!SquadCoordinator.isAlly(mob)) return;

        // Strip Easy NPC / Epic Fight built-in goals while keeping AnimatedAttackGoal
        // (TargetChasingGoal is stripped so SquadPathing has uncontested navigation control!)
        SquadMemberState st = SquadCoordinator.getState(mob);
        LivingEntity curTarget = mob.getTarget();
        boolean blockedByWall = (curTarget != null && !SquadPathing.hasPhysicalLineOfSight(mob, curTarget));
        if (blockedByWall) {
            mob.goalSelector.removeAllGoals(g -> g instanceof AnimatedAttackGoal);
        }
        if (st.goalStripTimer <= 0 || !blockedByWall) {
            if (st.goalStripTimer <= 0) {
                mob.goalSelector.removeAllGoals(g -> !(g instanceof FloatGoal)
                        && !(g instanceof OpenDoorGoal)
                        && !(g instanceof AnimatedAttackGoal));
                boolean hasOpenDoorGoal = false;
                for (var wg : mob.goalSelector.getAvailableGoals()) {
                    if (wg.getGoal() instanceof OpenDoorGoal) {
                        hasOpenDoorGoal = true;
                        break;
                    }
                }
                if (!hasOpenDoorGoal) {
                    mob.goalSelector.addGoal(1, new OpenDoorGoal(mob, false));
                }
                mob.targetSelector.removeAllGoals(g -> true);
                st.goalStripTimer = 40;
            } else {
                st.goalStripTimer--;
            }
            if (!blockedByWall) {
                boolean hasAnimatedGoal = false;
                for (var wg : mob.goalSelector.getAvailableGoals()) {
                    if (wg.getGoal() instanceof AnimatedAttackGoal) {
                        hasAnimatedGoal = true;
                        break;
                    }
                }
                if (!hasAnimatedGoal) {
                    SquadRosterManager.refreshEpicFightWeaponAI(mob);
                }
            }
        } else {
            st.goalStripTimer--;
        }

        // Never keep owner or squadmate as target (blocks Easy NPC default aggro & retaliation)
        if (mob.getTarget() != null && SquadCoordinator.isSameSquad(mob, mob.getTarget())) {
            mob.setTarget(null);
        }
        if (mob.getLastHurtByMob() != null && SquadCoordinator.isSameSquad(mob, mob.getLastHurtByMob())) {
            mob.setLastHurtByMob(null);
        }

        LivingEntity leader = null;
        if (!SquadCoordinator.isPlayerSim(mob)) {
            UUID ownerId = SquadCoordinator.getOwnerUUID(mob);
            if (ownerId != null && mob.level() instanceof ServerLevel sl) {
                leader = sl.getPlayerByUUID(ownerId);
            } else {
                List<LivingEntity> found = mob.level().getEntitiesOfClass(LivingEntity.class,
                        mob.getBoundingBox().inflate(32.0),
                        e -> e.isAlive() && SquadCoordinator.isPlayerSim(e));
                if (!found.isEmpty()) leader = found.get(0);
            }
        }
        SquadTactics.tickMember(mob, leader);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (event.getLevel().isClientSide) return;
        event.getAffectedEntities().removeIf(ent -> {
            if (!(ent instanceof LivingEntity le) || !le.getTags().contains(SquadRosterManager.TAG_S3_UNLOCKED)) return false;
            SquadMemberState st = SquadCoordinator.getState(le);
            return st.stepIframeTicks > 0 || st.parryIframeTicks > 0;
        });
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        Entity rawAttacker = event.getSource().getEntity();

        // Friendly fire is strictly OFF between same-faction allies
        if (SquadCoordinator.isSameSquad(victim, rawAttacker)) {
            event.setCanceled(true);
            SquadCoordinator.recordFriendlyFireBlocked();
            return;
        }
        // Block stray melee hits through solid walls/glass
        if (rawAttacker instanceof PathfinderMob attackerMob
                && SquadCoordinator.isAlly(attackerMob)
                && event.getSource().getDirectEntity() == attackerMob
                && !SquadPathing.hasPhysicalLineOfSight(attackerMob, victim)) {
            event.setCanceled(true);
            return;
        }

        if (!SquadCoordinator.isAlly(victim)) return;
        SquadMemberState st = SquadCoordinator.getState(victim);

        if (st.stepIframeTicks > 0 || st.parryIframeTicks > 0) {
            event.setCanceled(true);
            return;
        }

        // Priority #1 S3 Explosion Dodge: if explosion damage reaches S3 (TNT/Creeper/instant fuse),
        // cancel ALL animations, blink in-place with WHITE_AFTERIMAGE, and grant 0.6s i-frames.
        if (victim.getTags().contains(SquadRosterManager.TAG_S3_UNLOCKED)
                && event.getSource().is(DamageTypeTags.IS_EXPLOSION)
                && victim.level() instanceof ServerLevel slExp) {
            Vec3 pos = victim.position();
            SquadNetwork.sendAfterimage(slExp, victim.getId(), pos.x, pos.y, pos.z);
            slExp.playSound(null, victim.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.85f, 1.3f);
            LivingEntityPatch<?> expPatch = CombatAiBrain.getPatch(victim);
            if (expPatch != null) {
                CombatAiBrain.playAnim(expPatch, "epicfight:biped/living/idle");
            }
            if (victim instanceof Mob vm) vm.getNavigation().stop();
            st.hitDealtThisSwing = false;
            st.stepIframeTicks = 12;
            st.steps++;
            event.setCanceled(true);
            return;
        }

        // Pure STYLE_01 = zombie-style rush-in brawler (no parry!)
        boolean isStyle02 = victim.getTags().contains(SquadRosterManager.TAG_STYLE_02);
        if (isStyle02 && rawAttacker instanceof LivingEntity attacker && SquadCoordinator.edgeDistance(victim, attacker) <= 4.2 && st.parryCd <= 0) {
            boolean isStyle03 = victim.getTags().contains(SquadRosterManager.TAG_STYLE_03);
            event.setCanceled(true);
            st.parries++;
            float hpPct = victim.getHealth() / Math.max(1.0f, victim.getMaxHealth());
            int closeFoes = 0;
            if (victim.level() instanceof ServerLevel slCnt) {
                closeFoes = slCnt.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(3.5),
                        e -> e.isAlive() && !SquadCoordinator.isSameSquad(victim, e)
                                && (e instanceof Monster || e.getTarget() == victim || e == attacker)).size();
            }
            boolean pressured = (hpPct < 0.45f || closeFoes >= 2);
            if (isStyle03) {
                int parryLv = SquadRosterManager.getS3ParryLv(victim);
                st.parryCd = pressured
                        ? com.newgame.combatai.roster.OriginClassHelper.getS3PressuredParryCd(parryLv)
                        : 28; // S3: 1.4s normal, pressured scales 1.4s -> 1.2s -> 1.0s -> 0.5s
                st.parryIframeTicks = 8; // S3: 0.4s active window
            } else {
                int s2ParryLv = SquadRosterManager.getS2ParryLv(victim);
                st.parryCd = pressured
                        ? com.newgame.combatai.roster.OriginClassHelper.getS2PressuredParryCd(s2ParryLv)
                        : com.newgame.combatai.roster.OriginClassHelper.getS2NormalParryCd(s2ParryLv);
                st.parryIframeTicks = 6;          // S2: 0.3s active window
            }
            st.riposteBonus = true; // Next hit deals 1.5x damage

            // STYLE_02 buff: 10% chance on successful parry to restore 1.0 HP
            if (!isStyle03 && victim.level() instanceof ServerLevel slHeal && slHeal.random.nextFloat() < 0.10f) {
                victim.heal(1.0f);
                slHeal.sendParticles(ParticleTypes.HEART, victim.getX(), victim.getY() + 1.8, victim.getZ(), 2, 0.25, 0.1, 0.25, 0.0);
            }

            LivingEntityPatch<?> patch = CombatAiBrain.getPatch(victim);
            CombatAiBrain.playAnim(patch, PARRY_ANIMS[st.parryAnimStep % PARRY_ANIMS.length]);
            st.parryAnimStep++;

            if (victim.level() instanceof ServerLevel sl) {
                for (Mob nearby : sl.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(3.6),
                        e -> e.isAlive() && !SquadCoordinator.isSameSquad(victim, e)
                                && (e instanceof Monster || e.getTarget() == victim || e == attacker))) {
                    Vec3 push = nearby.position().subtract(victim.position());
                    double hSq = push.x * push.x + push.z * push.z;
                    if (Double.isFinite(hSq) && hSq > 0.001) {
                        double len = Math.sqrt(hSq);
                        double strength = isStyle03
                                ? ((nearby == attacker) ? 0.20 : 0.15)
                                : ((nearby == attacker) ? 0.15 : 0.12);
                        double px = Math.max(-0.85, Math.min(0.85, (push.x / len) * strength));
                        double pz = Math.max(-0.85, Math.min(0.85, (push.z / len) * strength));
                        if (Double.isFinite(px) && Double.isFinite(pz)) nearby.setDeltaMovement(px, 0.08, pz);
                    }
                }
                sl.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.35f, 1.8f);
                sl.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + 1.2, victim.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
            }
            return;
        }

        // Reactive pre-hit evade: when parry is on CD but roll/Ender Step is ready,
        // cancel the incoming hit and evade BEFORE taking damage.
        // For S3, don't cut off an AttackAnimation before it has dealt damage (allows instant cancel right after hit!).
        if (isStyle02 && victim instanceof PathfinderMob pm
                && rawAttacker instanceof LivingEntity attacker
                && SquadCoordinator.edgeDistance(victim, attacker) <= 4.2
                && st.parryCd > 0 && st.stepCd <= 0
                && victim.level() instanceof ServerLevel slEvade) {
            boolean isStyle03 = victim.getTags().contains(SquadRosterManager.TAG_STYLE_03);
            boolean canEvadeNow = true;
            if (isStyle03) {
                LivingEntityPatch<?> evPatch = CombatAiBrain.getPatch(pm);
                if (evPatch != null) {
                    var curAnim = evPatch.getServerAnimator().getPlayerFor(null).getAnimation().get();
                    boolean inSwing = curAnim instanceof yesman.epicfight.api.animation.types.AttackAnimation;
                    if (inSwing && !st.hitDealtThisSwing && !evPatch.getEntityState().canBasicAttack()) {
                        canEvadeNow = false;
                    }
                }
            }
            if (canEvadeNow) {
                var nearbyEnemies = slEvade.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(8.0),
                        e -> e.isAlive() && !SquadCoordinator.isSameSquad(victim, e));
                if (SquadTactics.performStep(pm, slEvade, attacker.position(), nearbyEnemies, st, false)) {
                    event.setCanceled(true);
                }
            }
        }
    }

    @SubscribeEvent
    public void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        Entity rawAttacker = event.getSource().getEntity();

        if (SquadCoordinator.isSameSquad(victim, rawAttacker)) {
            event.setCanceled(true);
            SquadCoordinator.recordFriendlyFireBlocked();
            return;
        }

        // Mark that this squad NPC dealt damage during its current swing (unlocks S3 post-hit Ender Step cancel),
        // and apply STYLE_02/03 riposteBonus (1.5x counterattack damage) on real Epic Fight hits!
        if (rawAttacker instanceof LivingEntity atk && SquadCoordinator.isAlly(atk)) {
            SquadMemberState atkSt = SquadCoordinator.getState(atk);
            atkSt.lastCombatTick = atk.level().getGameTime();
            if (atk.getTags().contains(SquadRosterManager.TAG_STYLE_02)) {
                atkSt.hitDealtThisSwing = true;
                if (atkSt.riposteBonus) {
                    atkSt.riposteBonus = false;
                    event.setAmount(event.getAmount() * 1.5f);
                    if (victim.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + 1.1, victim.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
                    }
                }
            }
        }

        if (SquadCoordinator.isAlly(victim)) {
            SquadMemberState st = SquadCoordinator.getState(victim);
            if (st.stepIframeTicks > 0 || st.parryIframeTicks > 0) {
                event.setCanceled(true);
                return;
            }
            st.lastCombatTick = victim.level().getGameTime();
            st.hitsTaken++;
            st.dmgTaken += event.getAmount();
            if (rawAttacker instanceof LivingEntity la && SquadCoordinator.isAlly(la)) {
                SquadCoordinator.getState(la).dmgDealt += event.getAmount();
            }
            return;
        }

        // Emergency Bodyguard recall: ONLY on real hostile LivingEntity hits (NEVER lava/fire/fall/environmental!)
        if (victim instanceof ServerPlayer owner
                && rawAttacker instanceof LivingEntity attacker
                && !(attacker instanceof Player)
                && !SquadCoordinator.isSameSquad(owner, attacker)) {
            SquadTactics.recallBodyguardsOnOwnerHurt(owner, attacker);
            return;
        }

        if (rawAttacker instanceof LivingEntity la && (SquadCoordinator.isAlly(la) || la instanceof Player)) {
            if (SquadCoordinator.isAlly(la)) {
                SquadMemberState st = SquadCoordinator.getState(la);
                st.dmgDealt += event.getAmount();
            }
            if (SquadCoordinator.isPlayerLeader(la)) {
                SquadCoordinator.setFocusTarget(victim.getUUID(), victim.level().getGameTime());
            }
        }
    }
}
