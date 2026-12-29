package com.taobitk.attackstamina;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCategory;
import yesman.epicfight.world.entity.ai.attribute.EpicFightAttributes;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 4-tier weapon stamina multiplier detector using:
 *   1) Actual AttackAnimation totalTime (so light-feeling "great" weapons aren't over-penalized)
 *   2) Epic Fight WeaponCategory (DAGGER/FIST vs SWORD vs LONGSWORD/TACHI/SPEAR/AXE vs GREATSWORD)
 *   3) Real player combat stats (attack_speed & impact)
 */
public final class WeaponStaminaHelper {
    private static final Map<UUID, Integer> LAST_DRAIN_TICK = new ConcurrentHashMap<>();

    private WeaponStaminaHelper() {}

    public static boolean isZeroStaminaWeapon(Player player) {
        ItemStack mainHand = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (mainHand.isEmpty()) return false;
        ResourceLocation rl = ForgeRegistries.ITEMS.getKey(mainHand.getItem());
        if (rl == null) return false;
        String id = rl.toString();
        var list = AttackStaminaConfig.ZERO_STAMINA_WEAPONS.get();
        return list != null && list.contains(id);
    }

    /**
     * Drains attack stamina once per swing (deduped across BasicAttackMixin and AttackAnimationStaminaMixin
     * so custom combo engines like EFN Nightfall & DevilMineCraft cannot bypass stamina drain).
     */
    public static void drainAttackStamina(ServerPlayerPatch patch, boolean forceAir) {
        if (!AttackStaminaConfig.ENABLE_ATTACK_STAMINA.get() || patch == null) return;
        Player player = patch.getOriginal();
        if (player == null || player.isCreative() || player.isSpectator()) return;
        if (isZeroStaminaWeapon(player)) return;

        int now = player.tickCount;
        Integer prev = LAST_DRAIN_TICK.get(player.getUUID());
        if (prev != null && now >= prev && (now - prev) <= 1) return;

        boolean isAir = forceAir || (!player.onGround() && !player.isInWater());
        float baseCost = isAir
                ? AttackStaminaConfig.AIR_ATTACK_COST.get().floatValue()
                : AttackStaminaConfig.BASIC_ATTACK_COST.get().floatValue();

        float mult = getWeaponMultiplier(patch, player);
        float finalCost = baseCost * mult;
        if (finalCost <= 0.0001f) return;

        LAST_DRAIN_TICK.put(player.getUUID(), now);

        float before = patch.getStamina();
        float after = Math.max(0.0f, before - finalCost);
        patch.setStamina(after);
        patch.resetActionTick();

        if (before < finalCost || after <= 0.01f) {
            ((ExhaustionAccessor) patch).attackStamina$triggerExhaustion(
                    AttackStaminaConfig.EXHAUSTED_DURATION_TICKS.get()
            );
        }
    }

    public static float getWeaponMultiplier(ServerPlayerPatch patch, Player player) {
        if (isZeroStaminaWeapon(player)) return 0.0f;
        ItemStack mainHand = player.getItemInHand(InteractionHand.MAIN_HAND);
        CapabilityItem cap = EpicFightCapabilities.getItemStackCapability(mainHand);
        WeaponCategory cat = cap != null ? cap.getWeaponCategory() : CapabilityItem.WeaponCategories.FIST;

        // 1. Read the actual animation duration currently triggered by this swing
        float animTime = 0.70f;
        try {
            var animPlayer = patch.getAnimator().getPlayerFor(null);
            if (animPlayer != null) {
                StaticAnimation realAnim = animPlayer.getRealAnimation().get();
                if (realAnim instanceof AttackAnimation attackAnim) {
                    animTime = attackAnim.getTotalTime();
                } else if (realAnim != null) {
                    animTime = realAnim.getTotalTime();
                }
            }
        } catch (Exception ignored) {
            // Fall back to category & stats if animation player is unavailable
        }

        double atkSpeed = player.getAttributeValue(Attributes.ATTACK_SPEED);
        double impact = player.getAttributeValue(EpicFightAttributes.IMPACT.get());

        boolean isVeryLightCat = (cat == CapabilityItem.WeaponCategories.DAGGER
                || cat == CapabilityItem.WeaponCategories.FIST
                || cat == CapabilityItem.WeaponCategories.NOT_WEAPON);
        boolean isHeavyCat = (cat == CapabilityItem.WeaponCategories.GREATSWORD);
        boolean isMediumCat = (cat == CapabilityItem.WeaponCategories.LONGSWORD
                || cat == CapabilityItem.WeaponCategories.TACHI
                || cat == CapabilityItem.WeaponCategories.SPEAR
                || cat == CapabilityItem.WeaponCategories.AXE);

        // Tier 1 (0.5x): Very light weapons with quick animations
        if (isVeryLightCat && animTime < 0.85f && impact < 2.0) {
            return AttackStaminaConfig.TIER1_VERY_LIGHT_MULT.get().floatValue();
        }
        if (animTime <= 0.52f && impact < 1.5) {
            return AttackStaminaConfig.TIER1_VERY_LIGHT_MULT.get().floatValue();
        }

        // Tier 4 (1.6x): Truly heavy animations, or heavy category / slow high-impact swing
        if (animTime > 1.25f) {
            return AttackStaminaConfig.TIER4_HEAVY_MULT.get().floatValue();
        }
        if (isHeavyCat && animTime >= 0.90f) {
            return AttackStaminaConfig.TIER4_HEAVY_MULT.get().floatValue();
        }
        if (atkSpeed <= 1.05 && impact >= 2.5 && animTime >= 0.85f) {
            return AttackStaminaConfig.TIER4_HEAVY_MULT.get().floatValue();
        }

        // Tier 3 (1.3x): Medium weapons or noticeably long / high-impact swings
        if (animTime > 0.90f || isMediumCat || impact >= 1.8) {
            return AttackStaminaConfig.TIER3_MEDIUM_MULT.get().floatValue();
        }

        // Tier 2 (1.0x): Standard weapons (e.g. Swords, Uchigatana, fast "great" weapons)
        return AttackStaminaConfig.TIER2_LIGHT_MULT.get().floatValue();
    }
}
