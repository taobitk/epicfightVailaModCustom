package com.taobitk.skillrework;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import yesman.epicfight.api.animation.types.AirSlashAnimation;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.entity.ai.attribute.EpicFightAttributes;

import java.util.UUID;

/**
 * Buffs for efn:crimson_moon (and efn:crimson_moon_e):
 *   1) 100% stun/knockback immunity while held in main hand so swings cannot be interrupted.
 *   2) Full i-frames during jump/air attacks (blocks non-void incoming hits).
 */
@Mod.EventBusSubscriber(modid = "skill_rework", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CrimsonMoonBuffHandler {
    private static final UUID KB_UUID = UUID.fromString("c4a30002-1111-2222-3333-000000000001");
    private static final UUID STUN_ARMOR_UUID = UUID.fromString("c4a30002-1111-2222-3333-000000000002");

    private CrimsonMoonBuffHandler() {}

    public static boolean isHoldingCrimsonMoon(Player player) {
        if (player == null) return false;
        ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (stack.isEmpty()) return false;
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null) return false;
        String id = key.toString();
        return "efn:crimson_moon".equals(id) || "efn:crimson_moon_e".equals(id);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.player instanceof ServerPlayer player)) return;

        boolean holding = isHoldingCrimsonMoon(player);

        AttributeInstance kbAttr = player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kbAttr != null) {
            boolean has = kbAttr.getModifier(KB_UUID) != null;
            if (holding && !has) {
                kbAttr.addTransientModifier(new AttributeModifier(
                        KB_UUID, "Crimson Moon Knockback Immunity", 1.0, AttributeModifier.Operation.ADDITION));
            } else if (!holding && has) {
                kbAttr.removeModifier(KB_UUID);
            }
        }

        AttributeInstance stunAttr = player.getAttribute(EpicFightAttributes.STUN_ARMOR.get());
        if (stunAttr != null) {
            boolean has = stunAttr.getModifier(STUN_ARMOR_UUID) != null;
            if (holding && !has) {
                stunAttr.addTransientModifier(new AttributeModifier(
                        STUN_ARMOR_UUID, "Crimson Moon Stun Immunity", 100.0, AttributeModifier.Operation.ADDITION));
            } else if (!holding && has) {
                stunAttr.removeModifier(STUN_ARMOR_UUID);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.level().isClientSide() || player.isDeadOrDying()) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (!isHoldingCrimsonMoon(player)) return;

        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch == null || patch.getAnimator() == null) return;

        var animPlayer = patch.getAnimator().getPlayerFor(null);
        if (animPlayer == null || animPlayer.getRealAnimation() == null) return;
        StaticAnimation curAnim = animPlayer.getRealAnimation().get();
        if (curAnim == null) return;

        boolean isAirAttack = (curAnim instanceof AirSlashAnimation)
                || (curAnim instanceof AttackAnimation && !player.onGround());
        if (isAirAttack) {
            event.setCanceled(true);
        }
    }
}
