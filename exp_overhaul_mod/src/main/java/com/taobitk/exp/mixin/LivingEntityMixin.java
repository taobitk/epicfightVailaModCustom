package com.taobitk.exp.mixin;

import com.taobitk.exp.ExpManager;
import com.taobitk.exp.config.ExpConfigManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Inject(method = {"dropExperience", "m_21226_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void onDropExperience(CallbackInfo ci) {
        LivingEntity victim = (LivingEntity) (Object) this;

        if (victim.level().isClientSide()) return;
        if (victim instanceof ServerPlayer) return;
        if (victim instanceof EnderDragon) return;

        // Bỏ qua EXP của động vật hiền lành nằm trong file config (Bò, Lợn, Cừu...)
        if (ExpConfigManager.isIgnoredMob(victim)) {
            ci.cancel();
            return;
        }

        DamageSource lastDamageSource = victim.getLastDamageSource();
        if (lastDamageSource == null) return;

        Entity killer = lastDamageSource.getEntity();
        if (killer == null) return;

        var server = victim.getServer();
        if (server == null) return;

        // TRƯỜNG HỢP 1: Người chơi trực tiếp tiêu diệt quái ➔ Để Vanilla rơi Hạt EXP (ExperienceOrb) tự nhiên!
        if (killer instanceof ServerPlayer) {
            return;
        }

        // TRƯỜNG HỢP 2: Pet (Petting) hoặc Companion (HumanCompanions) tiêu diệt quái ➔ Thưởng EXP trực tiếp cho Chủ nhân!
        ServerPlayer ownerPlayer = ExpManager.getPetOwnerPlayer(killer, server);
        if (ownerPlayer != null) {
            ci.cancel();

            double maxHp = victim.getMaxHealth();
            int xpAmount = (int) Math.floor(maxHp / 4.0);
            if (xpAmount <= 0) xpAmount = 1;

            // Thưởng EXP trực tiếp vào người chủ nhân (30 EXP = 1 Level)
            ownerPlayer.giveExperiencePoints(xpAmount);

            // Tích hợp lệnh cộng EXP cho Epic Stats
            int epicStatsXp = (int) Math.floor(maxHp / 2.0);
            if (epicStatsXp > 0) {
                server.getCommands().performPrefixedCommand(
                        server.createCommandSourceStack(),
                        "esr_addexp " + ownerPlayer.getScoreboardName() + " " + epicStatsXp
                );
            }
        }
    }
}
