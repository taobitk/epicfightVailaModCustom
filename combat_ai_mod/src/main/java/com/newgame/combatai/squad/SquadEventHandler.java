package com.newgame.combatai.squad;

import com.newgame.combatai.CombatAiBrain;
import com.newgame.combatai.roster.SquadRosterManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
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
            SquadNetwork.syncAllyEntityIds(sp);
        }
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
        if (entity.level().isClientSide || !(entity instanceof Mob mob)) return;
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

    @SubscribeEvent
    public void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !entity.isAlive() || !(entity instanceof PathfinderMob mob)) return;
        if (!SquadCoordinator.isAlly(mob)) return;

        // Strip Easy NPC / Epic Fight built-in AnimatedAttackGoal & MeleeAttackGoal so they NEVER
        // hijack the NPC with slow 1.1s-2.5s animations behind SquadTactics' back!
        SquadMemberState st = SquadCoordinator.getState(mob);
        if (st.goalStripTimer <= 0) {
            mob.goalSelector.removeAllGoals(g -> !(g instanceof FloatGoal));
            mob.targetSelector.removeAllGoals(g -> true);
            st.goalStripTimer = 40;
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

        if (!SquadCoordinator.isAlly(victim)) return;
        SquadMemberState st = SquadCoordinator.getState(victim);

        if (st.stepIframeTicks > 0 || st.parryIframeTicks > 0) {
            event.setCanceled(true);
            return;
        }

        if (rawAttacker instanceof LivingEntity attacker && victim.distanceTo(attacker) <= 4.2 && st.parryCd <= 0 && st.channelTicksLeft <= 0) {
            event.setCanceled(true);
            st.parries++;
            st.parryCd = 14;         // Sharp 0.7s parry cooldown
            st.parryIframeTicks = 6; // 0.3s active window
            st.riposteBonus = true;
            if (victim.getHealth() < victim.getMaxHealth()) {
                victim.heal(2.5f);   // Reward clean parry with modest sustain
            }

            LivingEntityPatch<?> patch = CombatAiBrain.getPatch(victim);
            CombatAiBrain.playAnim(patch, PARRY_ANIMS[st.parryAnimStep % PARRY_ANIMS.length]);
            st.parryAnimStep++;

            if (victim.level() instanceof ServerLevel sl) {
                for (Monster nearby : sl.getEntitiesOfClass(Monster.class, victim.getBoundingBox().inflate(3.0), LivingEntity::isAlive)) {
                    Vec3 push = nearby.position().subtract(victim.position());
                    double hSq = push.x * push.x + push.z * push.z;
                    if (Double.isFinite(hSq) && hSq > 0.001) {
                        double len = Math.sqrt(hSq);
                        double px = Math.max(-1.0, Math.min(1.0, (push.x / len) * 0.6));
                        double pz = Math.max(-1.0, Math.min(1.0, (push.z / len) * 0.6));
                        if (Double.isFinite(px) && Double.isFinite(pz)) nearby.setDeltaMovement(px, 0.22, pz);
                    }
                }
                sl.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.35f, 1.8f);
                sl.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + 1.2, victim.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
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

        if (SquadCoordinator.isAlly(victim)) {
            SquadMemberState st = SquadCoordinator.getState(victim);
            st.hitsTaken++;
            st.dmgTaken += event.getAmount();
            // Taking real damage while drinking/eating interrupts the heal channel
            if (st.channelTicksLeft > 0) {
                st.healInterrupts++;
                st.channelTicksLeft = 0;
                st.channelType = SquadMemberState.ChannelType.NONE;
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
