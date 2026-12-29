package com.taobitk.skillrework.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.client.gui.screen.SkillBookScreen;
import yesman.epicfight.skill.Skill;

/**
 * Removes ALL prior-skill prerequisite checks (e.g. "You need to equip Step/Guard first")
 * from every Skill Book across Epic Fight and all addons (WoM, EFN, CDMoveset, etc.).
 */
@Mixin(value = SkillBookScreen.class, remap = false)
public abstract class SkillBookScreenMixin {

    @Redirect(
            method = "m_7856_",
            at = @At(
                    value = "INVOKE",
                    target = "Lyesman/epicfight/skill/Skill;getPriorSkill()Lyesman/epicfight/skill/Skill;"
            ),
            require = 0
    )
    private Skill skillRework$ignorePriorSkillSrg(Skill instance) {
        return null;
    }

    @Redirect(
            method = "init",
            at = @At(
                    value = "INVOKE",
                    target = "Lyesman/epicfight/skill/Skill;getPriorSkill()Lyesman/epicfight/skill/Skill;"
            ),
            require = 0
    )
    private Skill skillRework$ignorePriorSkillMcp(Skill instance) {
        return null;
    }
}
