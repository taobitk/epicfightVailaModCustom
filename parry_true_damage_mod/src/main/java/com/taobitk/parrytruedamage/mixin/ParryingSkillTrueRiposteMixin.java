package com.taobitk.parrytruedamage.mixin;

import com.taobitk.parrytruedamage.TrueRiposteSkill;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillDataKeys;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.skill.guard.ParryingSkill;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

/**
 * Grants 1 True Riposte stack whenever the player lands a valid Perfect Parry.
 */
@Mixin(value = ParryingSkill.class, remap = false)
public abstract class ParryingSkillTrueRiposteMixin extends GuardSkill {
    @Shadow
    private int PARRY_WINDOW;

    protected ParryingSkillTrueRiposteMixin(Builder builder) {
        super(builder);
    }

    @Shadow
    protected abstract boolean isBlockableSource(DamageSource damageSource, boolean advanced);

    @Inject(method = "guard", at = @At("HEAD"))
    private void parryTrueDamage$onParry(
            SkillContainer container,
            CapabilityItem itemCap,
            TakeDamageEvent.Attack event,
            float knockback,
            float impact,
            boolean advanced,
            CallbackInfo ci
    ) {
        PlayerPatch<?> playerPatch = event.getPlayerPatch();
        if (!(playerPatch instanceof ServerPlayerPatch serverPatch)) return;
        if (!this.isHoldingWeaponAvailable(serverPatch, itemCap, BlockType.ADVANCED_GUARD)) return;

        DamageSource source = event.getDamageSource();
        Entity offender = getOffender(source);
        if (offender == null) return;
        if (!this.isBlockableSource(source, true)) return;

        ServerPlayer serverPlayer = serverPatch.getOriginal();
        Integer lastActive = container.getDataManager().getDataValue(SkillDataKeys.LAST_ACTIVE.get());
        if (lastActive == null || serverPlayer.tickCount - lastActive >= this.PARRY_WINDOW) return;

        for (SkillSlots slot : SkillSlots.values()) {
            SkillContainer sc = serverPatch.getSkill(slot);
            if (sc != null && sc.getSkill() instanceof TrueRiposteSkill) {
                TrueRiposteSkill.onPerfectParry(sc);
                break;
            }
        }
    }
}
