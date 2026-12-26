package com.taobitk.parrytruedamage;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.client.gui.BattleModeGui;
import yesman.epicfight.skill.SkillBuilder;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.passive.PassiveSkill;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;

import java.util.UUID;

/**
 * Passive skill True Riposte (Tier 5):
 *   - Perfect Parry grants 1 stack (max 5) and resets the 30s (600 ticks) out-of-combat timer.
 *   - Staying in combat (dealing or taking damage) refreshes the 30s timer.
 *   - Next landed attack consumes ALL stacks at once (immune to multi-hit double procs):
 *       1: 1.0x | 2: 1.5x | 3: 2.0x | 4: 2.25x | 5: 2.5x True Damage (100% armor negation).
 */
public class TrueRiposteSkill extends PassiveSkill {
    public static final int MAX_STACKS = 5;
    public static final int COMBAT_TIMEOUT_TICKS = 600; // 30 seconds
    public static final float[] MULTIPLIERS = {0.0f, 1.0f, 1.5f, 2.0f, 2.25f, 2.5f};

    private static final UUID ATTACK_UUID = UUID.fromString("c4a30020-1111-4444-8888-000000000001");
    private static final UUID HURT_UUID = UUID.fromString("c4a30020-1111-4444-8888-000000000002");

    public TrueRiposteSkill(SkillBuilder<? extends PassiveSkill> builder) {
        super(builder);
    }

    public static float getMultiplier(int stacks) {
        if (stacks <= 0) return 1.0f;
        return MULTIPLIERS[Math.min(MAX_STACKS, stacks)];
    }

    public static void onPerfectParry(SkillContainer container) {
        if (container.getExecutor().isLogicalClient()) return;
        Integer cur = container.getDataManager().getDataValue(TrueRiposteDataKeys.STACKS.get());
        int next = Math.min(MAX_STACKS, (cur == null ? 0 : cur) + 1);
        container.getDataManager().setDataSync(TrueRiposteDataKeys.STACKS.get(), next);
        container.getDataManager().setDataSync(TrueRiposteDataKeys.TIMER.get(), COMBAT_TIMEOUT_TICKS);

        Player player = container.getExecutor().getOriginal();
        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.55f, 1.1f + (next * 0.12f));
        }
    }

    @Override
    public void onInitiate(SkillContainer container) {
        super.onInitiate(container);

        PlayerEventListener listener = container.getExecutor().getEventListener();
        listener.addEventListener(PlayerEventListener.EventType.DEAL_DAMAGE_EVENT_ATTACK, ATTACK_UUID, event -> {
            if (container.getExecutor().isLogicalClient()) return;

            Integer cur = container.getDataManager().getDataValue(TrueRiposteDataKeys.STACKS.get());
            int stacks = (cur == null) ? 0 : cur;
            if (stacks <= 0) return;

            // Consume ALL stacks immediately so multi-hit animations cannot double-proc
            container.getDataManager().setDataSync(TrueRiposteDataKeys.STACKS.get(), 0);
            container.getDataManager().setDataSync(TrueRiposteDataKeys.TIMER.get(), 0);

            float mult = getMultiplier(stacks);
            EpicFightDamageSource efSource = event.getDamageSource();
            if (efSource != null) {
                efSource.setBaseArmorNegation(100.0f);
                if (mult > 1.0f) {
                    efSource.attachDamageModifier(ValueModifier.multiplier(mult));
                }
            }

            Player player = event.getPlayerPatch().getOriginal();
            LivingEntity target = event.getTarget();
            if (target != null && player.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        target.getX(), target.getY() + target.getBbHeight() * 0.6D, target.getZ(),
                        8 + stacks * 4, 0.35D, 0.35D, 0.35D, 0.18D);
                serverLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9f, 0.85f + stacks * 0.1f);
            }
        });

        // Refresh 30s out-of-combat timer when taking damage while holding stacks
        listener.addEventListener(PlayerEventListener.EventType.TAKE_DAMAGE_EVENT_HURT, HURT_UUID, event -> {
            if (container.getExecutor().isLogicalClient()) return;
            Integer cur = container.getDataManager().getDataValue(TrueRiposteDataKeys.STACKS.get());
            if (cur != null && cur > 0) {
                container.getDataManager().setDataSync(TrueRiposteDataKeys.TIMER.get(), COMBAT_TIMEOUT_TICKS);
            }
        });
    }

    @Override
    public void onRemoved(SkillContainer container) {
        super.onRemoved(container);
        PlayerEventListener listener = container.getExecutor().getEventListener();
        listener.removeListener(PlayerEventListener.EventType.DEAL_DAMAGE_EVENT_ATTACK, ATTACK_UUID);
        listener.removeListener(PlayerEventListener.EventType.TAKE_DAMAGE_EVENT_HURT, HURT_UUID);
    }

    @Override
    public void updateContainer(SkillContainer container) {
        super.updateContainer(container);
        if (container.getExecutor().isLogicalClient()) return;

        Integer cur = container.getDataManager().getDataValue(TrueRiposteDataKeys.STACKS.get());
        int stacks = (cur == null) ? 0 : cur;
        if (stacks <= 0) return;

        Integer t = container.getDataManager().getDataValue(TrueRiposteDataKeys.TIMER.get());
        int timer = (t == null) ? 0 : t;
        if (timer <= 1) {
            container.getDataManager().setDataSync(TrueRiposteDataKeys.STACKS.get(), 0);
            container.getDataManager().setDataSync(TrueRiposteDataKeys.TIMER.get(), 0);
        } else {
            container.getDataManager().setDataSync(TrueRiposteDataKeys.TIMER.get(), timer - 1);
        }
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public boolean shouldDraw(SkillContainer container) {
        Integer cur = container.getDataManager().getDataValue(TrueRiposteDataKeys.STACKS.get());
        return cur != null && cur > 0;
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void drawOnGui(BattleModeGui gui, SkillContainer container, GuiGraphics guiGraphics, float x, float y, float partialTick) {
        super.drawOnGui(gui, container, guiGraphics, x, y, partialTick);
        Integer cur = container.getDataManager().getDataValue(TrueRiposteDataKeys.STACKS.get());
        int stacks = (cur == null) ? 0 : cur;
        if (stacks > 0) {
            int color = (stacks >= MAX_STACKS) ? 0xFFFFD700 : 0xFFFFFFFF;
            guiGraphics.drawString(gui.getFont(), String.valueOf(stacks), x + 15, y + 14, color, true);
        }
    }
}
