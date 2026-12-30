package com.newgame.combatai.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.newgame.combatai.squad.ArmorHideHelper;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.patched.layer.WearableItemLayer;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * Delegates per-slot armor hiding to ArmorHideHelper (outside the mixin package).
 */
@Mixin(value = WearableItemLayer.class, remap = false)
public class ArmorHideMixin {
    @Inject(
            method = "renderLayer(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/layers/HumanoidArmorLayer;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I[Lyesman/epicfight/api/utils/math/OpenMatrix4f;FFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void combatai$hideArmorHead(
            LivingEntityPatch<?> entitypatch,
            LivingEntity entity,
            HumanoidArmorLayer<?, ?, ?> vanillaLayer,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            OpenMatrix4f[] poses,
            float bob,
            float yRot,
            float xRot,
            float partialTicks,
            CallbackInfo ci
    ) {
        if (ArmorHideHelper.beginHidePass(entity)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderLayer(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/layers/HumanoidArmorLayer;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I[Lyesman/epicfight/api/utils/math/OpenMatrix4f;FFFF)V",
            at = @At("RETURN"),
            remap = false
    )
    private void combatai$hideArmorReturn(
            LivingEntityPatch<?> entitypatch,
            LivingEntity entity,
            HumanoidArmorLayer<?, ?, ?> vanillaLayer,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            OpenMatrix4f[] poses,
            float bob,
            float yRot,
            float xRot,
            float partialTicks,
            CallbackInfo ci
    ) {
        ArmorHideHelper.endHidePass();
    }
}
