package com.newgame.combatai.mobai;

import com.newgame.combatai.squad.SquadCoordinator;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Single source of truth for entity & block exclusions across all MobAI goals and hooks.
 */
public final class MobAiBlacklist {
    public static final String TAG_AI_APPLIED = "hs_mobai_init";
    public static final String TAG_AI_ITEM_USER = "hs_mobai_item_user";
    public static final String TAG_AI_TNT = "hs_ai_tnt";
    public static final String TAG_CENA = "hs_creeper_cena";

    private MobAiBlacklist() {}

    public static String entityId(Entity e) {
        if (e == null) return "";
        ResourceLocation rl = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return rl != null ? rl.toString() : "";
    }

    /** Hard exclusion: never modify AI of easy_npc, squad allies, VFX, or passive entities. */
    public static boolean isExcluded(Entity e) {
        if (e == null) return true;
        if (e.getTags().contains(SquadCoordinator.TAG_ALLY)) return true;
        ResourceLocation rl = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        if (rl == null) return true;
        String ns = rl.getNamespace();
        if (MobAiConfig.EXCLUDED_NAMESPACES.contains(ns)) return true;
        if ("efn".equals(ns) && isEfnVfx(rl.getPath())) return true;
        return MobAiConfig.EXCLUDED_ENTITIES.contains(rl.toString());
    }

    private static boolean isEfnVfx(String path) {
        return path.contains("slash") || path.contains("trail") || path.contains("firewind")
                || path.contains("charging") || path.contains("summoned_sword")
                || path.contains("judgementcut") || path.contains("soulhunt_lightning")
                || path.equals("excalibur") || path.equals("doppelganger")
                || path.equals("secluded") || path.equals("guardian");
    }

    /** Hostile mobs eligible for core MobAI (Awareness, Xray, RepathThrottle, ItemAI, Swim, etc.). */
    public static boolean isManagedHostile(Entity e) {
        if (!(e instanceof Mob) || isExcluded(e) || isBoss(e)) return false;
        return e instanceof Monster;
    }

    /** Undead mobs allowed to dig blocks, pillar up, wall-climb, and leap at targets. */
    public static boolean isUndeadSieger(Entity e) {
        if (!(e instanceof Mob mob) || isExcluded(e) || isBoss(e)) return false;
        String id = entityId(e);
        if (MobAiConfig.UNDEAD_SIEGERS.contains(id)) return true;
        if (id.startsWith("tkvm_undead:") && !id.contains("reaper")) return true;
        return mob.getMobType() == MobType.UNDEAD && !id.contains("reaper");
    }

    /** True for skeletons or mobs currently holding a bow/crossbow (swap uses OFFHAND). */
    public static boolean isRangedBowUser(Mob mob) {
        if (mob == null) return false;
        if (mob instanceof AbstractSkeleton) return true;
        return mob.getMainHandItem().getItem() instanceof ProjectileWeaponItem;
    }

    public static boolean isBoss(Entity e) {
        if (e == null) return false;
        String id = entityId(e);
        if (id.equals("minecraft:ender_dragon") || id.equals("minecraft:wither")
                || id.equals("minecraft:warden") || id.equals("minecraft:elder_guardian")) {
            return true;
        }
        return id.startsWith("efnbossesvjakr:") || id.startsWith("epicfight_leonidas:")
                || id.startsWith("epicfight_arachne:");
    }

    public static boolean isUndiggable(Level level, BlockPos pos, BlockState state) {
        if (state == null || state.isAir()) return true;
        if (state.getDestroySpeed(level, pos) < 0.0f) return true; // unbreakable
        if (state.is(BlockTags.BEDS)) return true;
        if (level.getBlockEntity(pos) != null) return true; // protect all chests/barrels/spawners/machines
        ResourceLocation rl = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (rl == null) return true;
        String id = rl.toString();
        if (MobAiConfig.UNDIGGABLE_BLOCKS.contains(id)) return true;
        return id.endsWith("_shulker_box");
    }
}
