package com.newgame.combatai.roster;

import com.newgame.combatai.CombatAiMod;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registers Squad Roster items (currently: recruit_token).
 */
public class SquadItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, CombatAiMod.MOD_ID);

    public static final RegistryObject<Item> RECRUIT_TOKEN =
            ITEMS.register("recruit_token", () -> new RecruitTokenItem(
                    new Item.Properties().stacksTo(16).rarity(Rarity.RARE)));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(SquadItems::addCreative);
    }

    private static void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT || event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(RECRUIT_TOKEN);
        }
    }
}
