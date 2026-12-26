package com.newgame.combatai;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * Hooks Forge living events exclusively for PathfinderMob tagged "combat_ai_master".
 */
public class CombatAiEventHandler {
    private static final String[] PARRY_ANIMS = {
            "epicfight:biped/skill/guard_sword_hit_active1",
            "epicfight:biped/skill/guard_sword_hit_active2",
            "epicfight:biped/skill/guard_sword_hit_active3"
    };

    private static boolean isMaster(Entity e) {
        return e instanceof PathfinderMob mob && mob.getTags().contains(CombatAiMod.TAG_MASTER);
    }

    @SubscribeEvent
    public void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !entity.isAlive() || !isMaster(entity)) return;
        CombatAiBrain.tick((PathfinderMob) entity);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !isMaster(victim)) return;

        CombatAiStats st = CombatAiBrain.getStats(victim);
        if (st.enderStepIframeTicks > 0 || st.parryIframeTicks > 0) {
            event.setCanceled(true);
            return;
        }

        boolean isExplosion = event.getSource().is(DamageTypeTags.IS_EXPLOSION);
        Entity rawAttacker = event.getSource().getEntity();
        if (!isExplosion && rawAttacker instanceof LivingEntity attacker && victim.distanceTo(attacker) <= 4.0) {
            if (st.parryWindowTicks > 0 || st.parryCd <= 0) {
                event.setCanceled(true);
                st.parries++;
                st.parryCd = CombatAiBrain.PARRY_CD;
                st.parryWindowTicks = 0;
                st.parryIframeTicks = CombatAiBrain.PARRY_IFRAMES;
                st.riposteBonus = true;

                float before = victim.getHealth();
                victim.heal(3.5f);
                st.parryHealTotal += Math.max(0.0f, victim.getHealth() - before);

                LivingEntityPatch<?> patch = CombatAiBrain.getPatch(victim);
                String anim = PARRY_ANIMS[st.parryAnimStep % PARRY_ANIMS.length];
                st.parryAnimStep++;
                CombatAiBrain.playAnim(patch, anim);

                // Parry shockwave pushes ALL nearby zombies back (creates breathing room in 1v10!)
                if (victim.level() instanceof ServerLevel sl) {
                    for (Monster nearby : sl.getEntitiesOfClass(Monster.class, victim.getBoundingBox().inflate(3.8), LivingEntity::isAlive)) {
                        Vec3 push = nearby.position().subtract(victim.position());
                        double horizSq = push.x * push.x + push.z * push.z;
                        if (Double.isFinite(horizSq) && horizSq > 0.001) {
                            double len = Math.sqrt(horizSq);
                            double strength = (nearby == attacker) ? 0.85 : 0.55;
                            double px = Math.max(-1.0, Math.min(1.0, (push.x / len) * strength));
                            double pz = Math.max(-1.0, Math.min(1.0, (push.z / len) * strength));
                            if (Double.isFinite(px) && Double.isFinite(pz)) {
                                nearby.setDeltaMovement(px, 0.28, pz);
                            }
                        }
                    }
                    sl.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.45f, 1.75f);
                    sl.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + 1.2, victim.getZ(), 14, 0.4, 0.3, 0.4, 0.25);
                }
            }
        }
    }

    @SubscribeEvent
    public void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;

        if (isMaster(victim)) {
            CombatAiStats st = CombatAiBrain.getStats(victim);
            st.hitsTaken++;
            st.damageTaken += event.getAmount();
            if (event.getSource().is(DamageTypeTags.IS_EXPLOSION)) {
                st.tntDamageTaken += event.getAmount();
            }
            return;
        }

        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof LivingEntity la && isMaster(la)) {
            CombatAiStats st = CombatAiBrain.getStats(la);
            float amt = event.getAmount();
            if (st.riposteBonus) {
                amt *= 1.5f;
                event.setAmount(amt);
                st.riposteBonus = false;
            }
            st.damageDealt += amt;
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !isMaster(entity)) return;
        CombatAiStats st = CombatAiBrain.getStats(entity);
        int near = entity.level().getEntitiesOfClass(Monster.class, entity.getBoundingBox().inflate(3.5), LivingEntity::isAlive).size();
        st.deathReason = "src=" + event.getSource().getMsgId()
                + ",near=" + near
                + ",stun=" + st.stunTicksConsecutive
                + ",esCd=" + st.enderStepCd
                + ",parryCd=" + st.parryCd;
    }
}
