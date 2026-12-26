package com.taobitk.parrytruedamage;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import yesman.epicfight.api.forgeevent.SkillBuildEvent;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.passive.PassiveSkill;

/**
 * Registers the True Riposte passive skill and its Epic Fight SkillDataKeys.
 */
@Mod(ParryTrueDamageMod.MOD_ID)
public class ParryTrueDamageMod {
    public static final String MOD_ID = "parry_true_damage";
    public static Skill TRUE_RIPOSTE;

    public ParryTrueDamageMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        TrueRiposteDataKeys.DATA_KEYS.register(modBus);
        modBus.addListener(this::onBuildSkills);
    }

    private void onBuildSkills(SkillBuildEvent event) {
        SkillBuildEvent.ModRegistryWorker worker = event.createRegistryWorker(MOD_ID);
        TRUE_RIPOSTE = worker.build(
                "true_riposte",
                TrueRiposteSkill::new,
                PassiveSkill.createPassiveBuilder()
        );
    }
}
