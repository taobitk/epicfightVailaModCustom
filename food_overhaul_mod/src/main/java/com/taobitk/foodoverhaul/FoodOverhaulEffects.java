package com.taobitk.foodoverhaul;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registers the 4 custom combat food MobEffects (Vitality, Fortify, Venom Ward, Wither Ward)
 * and blocks Poison / Wither application while the corresponding ward is active.
 */
public class FoodOverhaulEffects {
    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, FoodOverhaulMod.MODID);

    public static final RegistryObject<MobEffect> VITALITY = MOB_EFFECTS.register("vitality", () ->
            new MobEffect(MobEffectCategory.BENEFICIAL, 0xFF425A) {}
                    .addAttributeModifier(Attributes.MAX_HEALTH, "91b03c1e-6c44-4a91-9b3a-20c1a0001001",
                            4.0D, AttributeModifier.Operation.ADDITION)
    );

    public static final RegistryObject<MobEffect> FORTIFY = MOB_EFFECTS.register("fortify", () ->
            new MobEffect(MobEffectCategory.BENEFICIAL, 0x7EB8DA) {}
                    .addAttributeModifier(Attributes.ARMOR, "91b03c1e-6c44-4a91-9b3a-20c1a0001002",
                            4.0D, AttributeModifier.Operation.ADDITION)
                    .addAttributeModifier(Attributes.ARMOR_TOUGHNESS, "91b03c1e-6c44-4a91-9b3a-20c1a0001003",
                            2.0D, AttributeModifier.Operation.ADDITION)
    );

    public static final RegistryObject<MobEffect> VENOM_WARD = MOB_EFFECTS.register("venom_ward", () ->
            new WardMobEffect(MobEffectCategory.BENEFICIAL, 0x48DA7A, MobEffects.POISON)
    );

    public static final RegistryObject<MobEffect> WITHER_WARD = MOB_EFFECTS.register("wither_ward", () ->
            new WardMobEffect(MobEffectCategory.BENEFICIAL, 0xFFD666, MobEffects.WITHER)
    );

    @SubscribeEvent
    public void onEffectApplicable(MobEffectEvent.Applicable event) {
        MobEffect incoming = event.getEffectInstance().getEffect();
        if (incoming == MobEffects.POISON && event.getEntity().hasEffect(VENOM_WARD.get())) {
            event.setResult(Event.Result.DENY);
        } else if (incoming == MobEffects.WITHER && event.getEntity().hasEffect(WITHER_WARD.get())) {
            event.setResult(Event.Result.DENY);
        }
    }
}
