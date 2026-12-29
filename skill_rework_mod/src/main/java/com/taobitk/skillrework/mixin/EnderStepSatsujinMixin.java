package com.taobitk.skillrework.mixin;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import reascer.wom.skill.dodges.EnderStepSkill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes wom:ender_step cost 0 stamina exclusively while holding wom:satsujin in main hand.
 * Every other weapon (including wom:moonless) retains the normal KubeJS override (2.0) stamina cost.
 */
@Mixin(value = EnderStepSkill.class, remap = false)
public abstract class EnderStepSatsujinMixin {
    @Unique
    private static final ResourceLocation SATSUJIN_ID = new ResourceLocation("wom", "satsujin");
    @Unique
    private static final Map<UUID, Float> SAVED_STAMINA = new ConcurrentHashMap<>();

    @Unique
    private static boolean skillRework$isHoldingSatsujin(SkillContainer container) {
        if (container == null || container.getExecutor() == null) return false;
        Player player = container.getExecutor().getOriginal();
        if (player == null) return false;
        ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (stack.isEmpty()) return false;
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return SATSUJIN_ID.equals(key);
    }

    @Inject(method = "executeOnServer", at = @At("HEAD"))
    private void skillRework$saveStaminaBeforeStep(SkillContainer container, FriendlyByteBuf args, CallbackInfo ci) {
        if (!skillRework$isHoldingSatsujin(container)) return;
        ServerPlayerPatch patch = container.getServerExecutor();
        if (patch == null || patch.getOriginal() == null) return;
        SAVED_STAMINA.put(patch.getOriginal().getUUID(), patch.getStamina());
    }

    @Inject(method = "executeOnServer", at = @At("TAIL"))
    private void skillRework$refundStaminaAfterStep(SkillContainer container, FriendlyByteBuf args, CallbackInfo ci) {
        ServerPlayerPatch patch = container.getServerExecutor();
        if (patch == null || patch.getOriginal() == null) return;
        Float prev = SAVED_STAMINA.remove(patch.getOriginal().getUUID());
        if (prev != null && patch.getStamina() < prev) {
            patch.setStamina(prev);
        }
    }

    @Inject(method = "canExecute", at = @At("RETURN"), cancellable = true)
    private void skillRework$allowFreeStepWhenLowStamina(SkillContainer container, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue()) return;
        if (!skillRework$isHoldingSatsujin(container)) return;
        var exec = container.getExecutor();
        if (exec != null && exec.getEntityState().canBasicAttack()) {
            cir.setReturnValue(true);
        }
    }
}
