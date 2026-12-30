package com.newgame.combatai;

import com.newgame.combatai.roster.SquadConfigLoader;
import com.newgame.combatai.roster.SquadItems;
import com.newgame.combatai.roster.SquadMenus;
import com.newgame.combatai.squad.SquadClientHooks;
import com.newgame.combatai.squad.SquadCommand;
import com.newgame.combatai.squad.SquadEventHandler;
import com.newgame.combatai.squad.SquadNetwork;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(CombatAiMod.MOD_ID)
public class CombatAiMod {
    public static final String MOD_ID = "combat_ai_mod";
    public static final String TAG_MASTER = "combat_ai_master";

    public CombatAiMod() {
        SquadConfigLoader.loadAll();
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        SquadItems.register(modBus);
        SquadMenus.register(modBus);
        SquadNetwork.register();
        MinecraftForge.EVENT_BUS.register(new CombatAiEventHandler());
        MinecraftForge.EVENT_BUS.register(new SquadEventHandler());
        MinecraftForge.EVENT_BUS.register(new MobCombatBalanceHandler());
        MinecraftForge.EVENT_BUS.register(new com.newgame.combatai.mobai.MobAiEvents());
        MinecraftForge.EVENT_BUS.register(new com.newgame.combatai.mobai.MobAiSpecialHandlers());
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        DistExecutor.safeRunWhenOn(Dist.CLIENT, () -> SquadClientHooks::initClient);
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        SquadCommand.register(event.getDispatcher());
    }
}
