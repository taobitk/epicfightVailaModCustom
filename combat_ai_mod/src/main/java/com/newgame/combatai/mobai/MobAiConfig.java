package com.newgame.combatai.mobai;

import java.util.Set;

/**
 * Unified config constants replacing Improved Mobs + Epic Siege.
 * Hard-blacklists easy_npc / squad_ally / passive mobs at every entry point.
 */
public final class MobAiConfig {
    private MobAiConfig() {}

    // Core detection & horde scheduling (no hard target cap!)
    public static final double AWARENESS_RADIUS = 48.0;
    public static final double XRAY_DISTANCE = 64.0;
    public static final float SKELETON_FIRE_DISTANCE = 64.0f;
    public static final int SOFT_REPATH_BUDGET_PER_TICK = 8;
    public static final int MAX_REPATH_WAIT_TICKS = 3;

    // Terrain interaction (undead siegers only)
    public static final int DIG_SCAN_INTERVAL = 12;
    public static final boolean DIG_REQUIRES_TOOL = true;
    public static final double DIG_TOOL_GIFT_CHANCE = 0.20;
    public static final int PILLAR_COOLDOWN_TICKS = 30;
    public static final int PILLAR_LOCAL_MOB_CAP = 2; // legacy reference
    public static final int PILLAR_MAX_PLACED_PER_MOB = 20;
    public static double PILLAR_MIN_DY = 3.0;
    public static double PILLAR_CONTINUE_DY = 1.5;
    public static long PILLAR_UNREACHABLE_TICKS = 30L;
    public static long PILLAR_DECAY_TICKS = 600L; // 30 seconds before idle temp cobblestone decays
    public static long PILLAR_DECAY_EXTEND_TICKS = 100L; // 5s grace when an entity stands on top
    public static final double JUMP_HEIGHT = 0.4;

    // Siege v2 Blackboard + Utility AI cluster limits (runtime-mutable for headless tests)
    public static double CLUSTER_RADIUS = 18.0;
    public static long CLUSTER_PRUNE_TICKS = 600L;
    public static int CLUSTER_MAX_BLOCKS = 24;
    public static long BUILDER_LEASE_TICKS = 80L;
    public static long BUILDER_FAIL_COOLDOWN_TICKS = 100L;
    public static int CLIMBER_CAP = 4;
    public static long CLIMBER_LEASE_TICKS = 40L;
    public static int WALL_CLIMB_STUCK_TICKS = 25;
    public static int WALL_CLIMB_CEILING_TICKS = 6;
    public static double WALL_CLIMB_SPEED = 0.22;
    public static int PEARL_CAP = 2;
    public static long CLUSTER_PEARL_CD_TICKS = 100L;
    public static int DISRUPTOR_CAP = 2;
    public static long CLUSTER_DISRUPTOR_CD_TICKS = 60L;
    public static int SAPPER_CAP = 2;
    public static double UTILITY_HYSTERESIS = 0.15;
    public static int SWAP_HOLD_TICKS = 15;

    // ItemAI (anti-pillar + ranged utility; TNT breaks ZERO blocks!)
    public static final int ITEM_AI_COOLDOWN_TICKS = 80;
    public static final double ITEM_TNT_RANGE = 18.0;
    public static final double ITEM_ROD_RANGE = 16.0;
    public static final double ITEM_PEARL_RANGE = 24.0;
    public static final double ITEM_AI_CHANCE = 0.60; // eligible mobs per wave
    // Day-gated Safe AI TNT scaling (synced to Overworld day = dayTime / 24000)
    public static long TNT_UNLOCK_DAY = 5L;
    public static long TNT_FULL_DAY = 10L;
    public static double TNT_START_MULT = 0.20;

    public static double getTntChanceMultiplierForDay(long day) {
        if (day < TNT_UNLOCK_DAY) return 0.0;
        if (day >= TNT_FULL_DAY || TNT_FULL_DAY <= TNT_UNLOCK_DAY) return 1.0;
        double progress = (double) (day - TNT_UNLOCK_DAY) / (double) (TNT_FULL_DAY - TNT_UNLOCK_DAY);
        return TNT_START_MULT + progress * (1.0 - TNT_START_MULT);
    }

    // Species mechanics (runtime-mutable fields for headless Forge verification)
    public static double CREEPER_JOCKEY_CHANCE = 0.10;
    public static double CREEPER_POWERED_CHANCE = 0.10;
    public static double CREEPER_CENA_CHANCE = 0.01;
    public static boolean CREEPER_BREACHING = true;
    public static boolean CREEPER_NAPALM = true;
    public static boolean CREEPER_WALKING_FUSE = true;
    public static boolean CREEPER_COMMITTED_FUSE = true;
    public static double CREEPER_COMMITTED_FUSE_RANGE = 6.0;
    public static boolean CREEPER_IGNITE_ON_HURT = true;
    public static double CREEPER_HURT_IGNITE_CHANCE = 1.0;
    public static double CREEPER_BREACH_RANGE = 8.0;
    public static int CREEPER_BREACH_STUCK_TICKS = 40;
    public static boolean CREEPER_BREACH_VILLAGERS = true;
    public static double CREEPER_VILLAGER_BREACH_RANGE = 10.0;
    public static double CREEPER_VILLAGER_PLAYER_RANGE = 48.0;
    public static double SPIDER_WEBBING_CHANCE = 0.10;
    public static double SKELETON_ARROW_ERROR = 0.0;

    // Undead mobs allowed to dig, pillar, and jump-leap (vanilla + unique_mobs + variantsandventures)
    public static final Set<String> UNDEAD_SIEGERS = Set.of(
            "minecraft:zombie",
            "minecraft:husk",
            "minecraft:drowned",
            "minecraft:zombie_villager",
            "minecraft:zombified_piglin",
            "minecraft:zombie_horse",
            "minecraft:skeleton",
            "minecraft:stray",
            "minecraft:wither_skeleton",
            "minecraft:skeleton_horse",
            "unique_mobs:sprinter_zombie",
            "unique_mobs:armored_zombie",
            "unique_mobs:venomous_zombie",
            "unique_mobs:plague_zombie",
            "unique_mobs:builder_zombie",
            "unique_mobs:frozen_zombie",
            "unique_mobs:infernal_zombie",
            "unique_mobs:wither_zombie",
            "unique_mobs:ender_zombie",
            "unique_mobs:blossom_zombie",
            "unique_mobs:multishot_skeleton",
            "unique_mobs:sniper_skeleton",
            "unique_mobs:poison_skeleton",
            "unique_mobs:ember_skeleton",
            "unique_mobs:ender_skeleton",
            "unique_mobs:blossom_skeleton",
            "variantsandventures:thicket",
            "variantsandventures:gelid",
            "variantsandventures:verdant",
            "variantsandventures:murk"
    );

    // Blocks forbidden from AI digging (protect containers, spawners, beds, bedrock)
    public static final Set<String> UNDIGGABLE_BLOCKS = Set.of(
            "minecraft:bedrock",
            "minecraft:barrier",
            "minecraft:command_block",
            "minecraft:chain_command_block",
            "minecraft:repeating_command_block",
            "minecraft:structure_block",
            "minecraft:jigsaw",
            "minecraft:obsidian",
            "minecraft:crying_obsidian",
            "minecraft:reinforced_deepslate",
            "minecraft:end_portal_frame",
            "minecraft:spawner",
            "minecraft:chest",
            "minecraft:trapped_chest",
            "minecraft:barrel",
            "minecraft:ender_chest",
            "minecraft:shulker_box"
    );

    // Excluded namespaces (allies, VFX, dummy helpers)
    public static final Set<String> EXCLUDED_NAMESPACES = Set.of(
            "easy_npc",
            "humancompanions",
            "epic_fight_avalon"
    );

    // Specific excluded entity IDs (passive/utility/VFX)
    public static final Set<String> EXCLUDED_ENTITIES = Set.of(
            "minecraft:villager",
            "minecraft:wandering_trader",
            "minecraft:iron_golem",
            "minecraft:snow_golem",
            "minecraft:armor_stand",
            "minecraft:bat",
            "minecraft:parrot",
            "minecraft:horse",
            "minecraft:donkey",
            "minecraft:mule",
            "minecraft:skeleton_horse",
            "minecraft:zombie_horse",
            "minecraft:llama",
            "minecraft:trader_llama",
            "minecraft:camel",
            "minecraft:wolf",
            "minecraft:cat",
            "minecraft:ocelot",
            "minecraft:fox",
            "minecraft:panda",
            "minecraft:polar_bear",
            "minecraft:dolphin",
            "minecraft:squid",
            "minecraft:glow_squid",
            "minecraft:cod",
            "minecraft:salmon",
            "minecraft:pufferfish",
            "minecraft:tropical_fish",
            "minecraft:turtle",
            "minecraft:frog",
            "minecraft:tadpole",
            "minecraft:axolotl",
            "minecraft:cow",
            "minecraft:mooshroom",
            "minecraft:pig",
            "minecraft:sheep",
            "minecraft:chicken",
            "minecraft:rabbit",
            "minecraft:goat",
            "minecraft:sniffer",
            "minecraft:strider",
            "minecraft:bee",
            "minecraft:allay",
            "wom:targeting_helper",
            "wom:ender_hand",
            "wom:lupus_rex",
            "epicfight:wither_ghost",
            "supplementaries:red_merchant",
            "cdmoveset:corrupt_dog",
            "yungscavebiomes:sand_snapper"
    );

    // Custom Witch potion pool (id:durationTicks:amplifier)
    public static final String[] WITCH_POTIONS = {
            "minecraft:harming:1:0",
            "minecraft:slowness:200:0",
            "minecraft:blindness:200:0",
            "minecraft:poison:200:0",
            "minecraft:weakness:200:1",
            "minecraft:mining_fatigue:200:2"
    };
}
