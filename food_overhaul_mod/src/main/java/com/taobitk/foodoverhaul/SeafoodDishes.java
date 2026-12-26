package com.taobitk.foodoverhaul;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * Registers 7 boss-tier Seafood Dishes crafted from Aquaculture 2 fish + Farmer's Delight ingredients.
 * Effects are applied cleanly for both Players and NPCs via finishUsingItem().
 */
public class SeafoodDishes {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, FoodOverhaulMod.MODID);

    private static final int MIN = 20 * 60;

    public static final RegistryObject<Item> SEAFOOD_HERB_PLATTER = ITEMS.register("seafood_herb_platter", () ->
            new BossSeafoodItem(10, 0.8f, Rarity.UNCOMMON, "Hải Sản Thảo Mộc (Cá Trung — 3.5p)", List.of(
                    () -> new MobEffectInstance(MobEffects.DAMAGE_BOOST, (int) (3.5 * MIN), 0),
                    () -> new MobEffectInstance(MobEffects.DIG_SPEED, (int) (3.5 * MIN), 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.FORTIFY.get(), (int) (3.5 * MIN), 0),
                    () -> new MobEffectInstance(MobEffects.NIGHT_VISION, (int) (3.5 * MIN), 0)
            )));

    public static final RegistryObject<Item> SPICY_SEAFOOD_POT = ITEMS.register("spicy_seafood_pot", () ->
            new BossSeafoodItem(11, 0.85f, Rarity.UNCOMMON, "Lẩu Hải Sản Cay (Cá Trung — 4.0p)", List.of(
                    () -> new MobEffectInstance(MobEffects.DAMAGE_BOOST, 4 * MIN, 1),
                    () -> new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 4 * MIN, 0),
                    () -> new MobEffectInstance(FoodOverhaulEffects.FORTIFY.get(), 4 * MIN, 0),
                    () -> new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 4 * MIN, 0)
            )));

    public static final RegistryObject<Item> ABYSSAL_POWER_FEAST = ITEMS.register("abyssal_power_feast", () ->
            new BossSeafoodItem(14, 0.9f, Rarity.RARE, "Thịnh Soạn Biển Sâu - Công (Cá Hiếm — 4.5p)", List.of(
                    () -> new MobEffectInstance(MobEffects.DAMAGE_BOOST, (int) (4.5 * MIN), 1),
                    () -> new MobEffectInstance(MobEffects.MOVEMENT_SPEED, (int) (4.5 * MIN), 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.VITALITY.get(), (int) (4.5 * MIN), 1)
            ), "farmersdelight:nourishment", (int) (4.5 * MIN)));

    public static final RegistryObject<Item> BASTION_HALIBUT_FILLET = ITEMS.register("bastion_halibut_fillet", () ->
            new BossSeafoodItem(13, 0.9f, Rarity.RARE, "Phi-lê Thiết Giáp - Thủ (Cá Hiếm — 4.5p)", List.of(
                    () -> new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, (int) (4.5 * MIN), 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.FORTIFY.get(), (int) (4.5 * MIN), 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.VENOM_WARD.get(), (int) (4.5 * MIN), 0)
            ), "farmersdelight:comfort", (int) (4.5 * MIN)));

    public static final RegistryObject<Item> CATFISH_VITAL_BROTH = ITEMS.register("catfish_vital_broth", () ->
            new BossSeafoodItem(13, 0.9f, Rarity.RARE, "Canh Trường Sinh - Hồi (Catfish — 5.0p)", List.of(
                    () -> new MobEffectInstance(FoodOverhaulEffects.VITALITY.get(), 5 * MIN, 1),
                    () -> new MobEffectInstance(MobEffects.REGENERATION, 5 * MIN, 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.WITHER_WARD.get(), 5 * MIN, 0)
            ), "farmersdelight:comfort", 5 * MIN));

    public static final RegistryObject<Item> TURTLE_BASTION_STEW = ITEMS.register("turtle_bastion_stew", () ->
            new BossSeafoodItem(14, 0.9f, Rarity.RARE, "Súp Mai Rùa Cổ Đại (Rùa Hiếm — 4.5p)", List.of(
                    () -> new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, (int) (4.5 * MIN), 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.FORTIFY.get(), (int) (4.5 * MIN), 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.WITHER_WARD.get(), (int) (4.5 * MIN), 0),
                    () -> new MobEffectInstance(FoodOverhaulEffects.VENOM_WARD.get(), (int) (4.5 * MIN), 0)
            )));

    public static final RegistryObject<Item> STARSHELL_ROYAL_FEAST = ITEMS.register("starshell_royal_feast", () ->
            new BossSeafoodItem(16, 1.0f, Rarity.EPIC, "Ngự Thiện Thần Rùa Sao (Final Boss — 5.0p)", List.of(
                    () -> new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 5 * MIN, 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.VITALITY.get(), 5 * MIN, 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.FORTIFY.get(), 5 * MIN, 1),
                    () -> new MobEffectInstance(FoodOverhaulEffects.WITHER_WARD.get(), 5 * MIN, 0),
                    () -> new MobEffectInstance(MobEffects.DAMAGE_BOOST, 5 * MIN, 1)
            ), "farmersdelight:comfort", 5 * MIN));

    public static class BossSeafoodItem extends Item {
        private final String summaryTooltip;
        private final List<Supplier<MobEffectInstance>> effects;
        private final String extraEffectId;
        private final int extraDuration;

        public BossSeafoodItem(int nutrition, float satMod, Rarity rarity, String summaryTooltip,
                               List<Supplier<MobEffectInstance>> effects) {
            this(nutrition, satMod, rarity, summaryTooltip, effects, null, 0);
        }

        public BossSeafoodItem(int nutrition, float satMod, Rarity rarity, String summaryTooltip,
                               List<Supplier<MobEffectInstance>> effects,
                               @Nullable String extraEffectId, int extraDuration) {
            super(new Item.Properties()
                    .rarity(rarity)
                    .stacksTo(16)
                    .food(new FoodProperties.Builder()
                            .nutrition(nutrition)
                            .saturationMod(satMod)
                            .alwaysEat()
                            .build()));
            this.summaryTooltip = summaryTooltip;
            this.effects = effects;
            this.extraEffectId = extraEffectId;
            this.extraDuration = extraDuration;
        }

        @Override
        public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
            if (!level.isClientSide()) {
                for (Supplier<MobEffectInstance> sup : effects) {
                    entity.addEffect(sup.get());
                }
                if (extraEffectId != null) {
                    MobEffect extra = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(extraEffectId));
                    if (extra != null) {
                        entity.addEffect(new MobEffectInstance(extra, extraDuration, 0));
                    }
                }
            }
            return super.finishUsingItem(stack, level, entity);
        }

        @Override
        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.literal(summaryTooltip).withStyle(ChatFormatting.GOLD));
            for (Supplier<MobEffectInstance> sup : effects) {
                MobEffectInstance inst = sup.get();
                lines.add(Component.literal(" • ")
                        .append(inst.getEffect().getDisplayName())
                        .append(inst.getAmplifier() > 0 ? " II" : " I")
                        .withStyle(ChatFormatting.AQUA));
            }
        }
    }
}
