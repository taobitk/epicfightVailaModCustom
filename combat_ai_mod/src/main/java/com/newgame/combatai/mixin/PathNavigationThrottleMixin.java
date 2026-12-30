package com.newgame.combatai.mixin;

import com.newgame.combatai.mobai.MobAiBlacklist;
import com.newgame.combatai.mobai.RepathScheduler;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AI-03: Soft per-tick repath budget strictly for managed hostile mobs.
 * Never touches easy_npc, squad_ally, villagers, or passive entities.
 */
@Mixin(PathNavigation.class)
public abstract class PathNavigationThrottleMixin {
    @Shadow @Final protected Mob mob;
    @Shadow @Final protected Level level;

    @Inject(method = "recomputePath", at = @At("HEAD"), cancellable = true)
    private void combatAi$softRepathBudget(CallbackInfo ci) {
        if (this.level == null || this.level.isClientSide) return;
        if (!MobAiBlacklist.isManagedHostile(this.mob)) return;
        if (!RepathScheduler.tryAcquire(this.mob.getUUID(), this.level.getGameTime())) {
            ci.cancel();
        }
    }
}
