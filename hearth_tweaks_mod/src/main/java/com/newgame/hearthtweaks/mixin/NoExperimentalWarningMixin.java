package com.newgame.hearthtweaks.mixin;

import com.mojang.serialization.Lifecycle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.world.level.storage.WorldData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses the vanilla "Worlds using Experimental Settings are not supported"
 * confirmation dialog when creating or opening worlds on the client.
 */
@Mixin(WorldOpenFlows.class)
public abstract class NoExperimentalWarningMixin {

    @Inject(method = "confirmWorldCreation", at = @At("HEAD"), cancellable = true)
    private static void hearthTweaks$skipCreateWarning(
            Minecraft minecraft,
            CreateWorldScreen screen,
            Lifecycle lifecycle,
            Runnable proceed,
            boolean skipConfirm,
            CallbackInfo ci
    ) {
        proceed.run();
        ci.cancel();
    }

    @Redirect(
            method = "doLoadLevel(Lnet/minecraft/client/gui/screens/Screen;Ljava/lang/String;ZZZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/WorldData;worldGenSettingsLifecycle()Lcom/mojang/serialization/Lifecycle;")
    )
    private Lifecycle hearthTweaks$treatLifecycleStable(WorldData worldData) {
        return Lifecycle.stable();
    }
}
