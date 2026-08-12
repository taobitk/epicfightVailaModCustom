package com.taobitk.exp.mixin;

import com.yesman.epicskills.world.capability.AbilityPoints;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {

    @Inject(method = "getXpNeededForNextLevel", at = @At("HEAD"), cancellable = true)
    private void onGetXpNeededForNextLevel(CallbackInfoReturnable<Integer> cir) {
        // Mỗi cấp độ luôn cần đúng 30 EXP
        cir.setReturnValue(30);
    }

    @Inject(method = {"giveExperiencePoints", "m_6756_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void onGiveExperiencePoints(int points, CallbackInfo ci) {
        Player player = (Player) (Object) this;
        ci.cancel();

        // Ở phía Client: Không trừ lặp lại điểm EXP (do Server là nguồn dữ liệu duy nhất gửi qua ClientboundSetExperiencePacket)
        if (player.level().isClientSide()) {
            return;
        }

        int currentTotal = player.totalExperience;
        int newTotal = Math.max(0, currentTotal + points);
        player.totalExperience = newTotal;

        // Quy đổi trung tâm từ totalExperience sang Level và Progress (30 EXP = 1 Level)
        player.experienceLevel = newTotal / 30;
        player.experienceProgress = (newTotal % 30) / 30.0f;

        if (player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            // Gửi gói tin mạng cập nhật trực tiếp lên Client
            serverPlayer.connection.send(new ClientboundSetExperiencePacket(
                    serverPlayer.experienceProgress,
                    serverPlayer.totalExperience,
                    serverPlayer.experienceLevel
            ));
        }

        try {
            AbilityPoints.getAbilityPoints(player).ifPresent(ap -> {
                ap.markDirty();
                ap.sendChanges();
            });
        } catch (Throwable ignored) {}
    }

    @Inject(method = {"giveExperienceLevels", "m_6749_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void onGiveExperienceLevels(int levels, CallbackInfo ci) {
        Player player = (Player) (Object) this;
        ci.cancel();

        if (player.level().isClientSide()) {
            return;
        }

        int currentTotal = player.totalExperience;
        int newTotal = Math.max(0, currentTotal + levels * 30);
        player.totalExperience = newTotal;

        // Quy đổi trung tâm từ totalExperience sang Level và Progress (30 EXP = 1 Level)
        player.experienceLevel = newTotal / 30;
        player.experienceProgress = (newTotal % 30) / 30.0f;

        if (player instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            // Gửi gói tin mạng cập nhật trực tiếp lên Client
            serverPlayer.connection.send(new ClientboundSetExperiencePacket(
                    serverPlayer.experienceProgress,
                    serverPlayer.totalExperience,
                    serverPlayer.experienceLevel
            ));
        }

        try {
            AbilityPoints.getAbilityPoints(player).ifPresent(ap -> {
                ap.markDirty();
                ap.sendChanges();
            });
        } catch (Throwable ignored) {}
    }
}
