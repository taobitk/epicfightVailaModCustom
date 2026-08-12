package com.taobitk.bountifuldebug.mixin;

import io.ejekta.bountiful.bounty.BountyDataEntry;
import io.ejekta.bountiful.content.BountyCreator;
import io.ejekta.bountiful.data.Decree;
import io.ejekta.bountiful.data.PoolEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Set;

@Mixin(value = BountyCreator.class, remap = false)
public class BountyCreatorMixin {

    @Shadow
    private Set<Decree> decrees;

    @Shadow
    private int rep;

    @Inject(method = "create", at = @At("HEAD"))
    private void onCreateHead(CallbackInfoReturnable<?> cir) {
        System.out.println("==================================================");
        System.out.println("[BountifulDebugger] === BountyCreator.create() START ===");
        System.out.println("[BountifulDebugger] Player Reputation: " + rep);
        if (decrees == null || decrees.isEmpty()) {
            System.out.println("[BountifulDebugger] WARNING: No active Decrees passed to BountyCreator!");
        } else {
            System.out.println("[BountifulDebugger] Active Decrees count: " + decrees.size());
            for (Decree decree : decrees) {
                System.out.println("[BountifulDebugger]  - Decree ID: " + decree.getId() + " | Objectives: " + decree.getObjectives() + " | Rewards: " + decree.getRewards());
            }
        }
    }

    @Inject(method = "genRewardEntries", at = @At("RETURN"))
    private void onGenRewardEntriesReturn(CallbackInfoReturnable<List<PoolEntry>> cir) {
        List<PoolEntry> result = cir.getReturnValue();
        System.out.println("[BountifulDebugger] genRewardEntries() returned " + (result != null ? result.size() : 0) + " items:");
        if (result != null) {
            for (PoolEntry entry : result) {
                System.out.println("[BountifulDebugger]   * Reward: " + entry.getContent() + " (Rarity: " + entry.getRarity() + ", Worth: " + entry.getUnitWorth() + ")");
            }
        }
    }

    @Inject(method = "genObjectives", at = @At("RETURN"))
    private void onGenObjectivesReturn(double budget, List<PoolEntry> chosenRewards, CallbackInfoReturnable<List<BountyDataEntry>> cir) {
        List<BountyDataEntry> result = cir.getReturnValue();
        System.out.println("[BountifulDebugger] genObjectives(budget=" + budget + ") returned " + (result != null ? result.size() : 0) + " items:");
        if (result != null) {
            for (BountyDataEntry entry : result) {
                System.out.println("[BountifulDebugger]   * Objective: " + entry.getContent() + " (Amount: " + entry.getAmount() + ")");
            }
        }
        System.out.println("==================================================");
    }
}
