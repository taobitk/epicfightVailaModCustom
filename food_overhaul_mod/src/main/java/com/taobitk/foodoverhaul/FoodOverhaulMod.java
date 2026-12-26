package com.taobitk.foodoverhaul;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

@Mod(FoodOverhaulMod.MODID)
public class FoodOverhaulMod {
    public static final String MODID = "food_overhaul";

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<CreativeModeTab> SEAFOOD_TAB = TABS.register("seafood_tab", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.food_overhaul"))
                    .icon(() -> new ItemStack(SeafoodDishes.STARSHELL_ROYAL_FEAST.get()))
                    .displayItems((params, out) -> {
                        out.accept(SeafoodDishes.SEAFOOD_HERB_PLATTER.get());
                        out.accept(SeafoodDishes.SPICY_SEAFOOD_POT.get());
                        out.accept(SeafoodDishes.ABYSSAL_POWER_FEAST.get());
                        out.accept(SeafoodDishes.BASTION_HALIBUT_FILLET.get());
                        out.accept(SeafoodDishes.CATFISH_VITAL_BROTH.get());
                        out.accept(SeafoodDishes.TURTLE_BASTION_STEW.get());
                        out.accept(SeafoodDishes.STARSHELL_ROYAL_FEAST.get());
                    })
                    .build());

    public FoodOverhaulMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        FoodOverhaulEffects.MOB_EFFECTS.register(modBus);
        SeafoodDishes.ITEMS.register(modBus);
        TABS.register(modBus);

        MinecraftForge.EVENT_BUS.register(new FoodOverhaulEffects());
        MinecraftForge.EVENT_BUS.register(new CropGrowthHandler());
    }
}
