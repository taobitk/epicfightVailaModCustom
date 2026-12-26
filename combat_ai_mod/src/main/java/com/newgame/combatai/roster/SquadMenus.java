package com.newgame.combatai.roster;

import com.newgame.combatai.CombatAiMod;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registers MenuType for the inner Soldier detail/chest container screen.
 */
public class SquadMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, CombatAiMod.MOD_ID);

    public static final RegistryObject<MenuType<SoldierContainerMenu>> SOLDIER_MENU =
            MENUS.register("soldier_menu", () -> IForgeMenuType.create(SoldierContainerMenu::fromNetwork));

    public static void register(IEventBus modBus) {
        MENUS.register(modBus);
    }
}
