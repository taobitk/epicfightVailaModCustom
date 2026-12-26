package com.taobitk.parrytruedamage;

import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import yesman.epicfight.api.utils.PacketBufferCodec;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.skill.SkillDataKey;

/**
 * Custom Epic Fight SkillDataKeys bound to TrueRiposteSkill.
 */
public final class TrueRiposteDataKeys {
    public static final DeferredRegister<SkillDataKey<?>> DATA_KEYS =
            DeferredRegister.create(EpicFightMod.identifier("skill_data_keys"), ParryTrueDamageMod.MOD_ID);

    public static final RegistryObject<SkillDataKey<Integer>> STACKS = DATA_KEYS.register(
            "riposte_stacks",
            () -> SkillDataKey.createSkillDataKey(PacketBufferCodec.INTEGER, 0, true, TrueRiposteSkill.class)
    );

    public static final RegistryObject<SkillDataKey<Integer>> TIMER = DATA_KEYS.register(
            "riposte_timer",
            () -> SkillDataKey.createSkillDataKey(PacketBufferCodec.INTEGER, 0, false, TrueRiposteSkill.class)
    );

    private TrueRiposteDataKeys() {
    }
}
