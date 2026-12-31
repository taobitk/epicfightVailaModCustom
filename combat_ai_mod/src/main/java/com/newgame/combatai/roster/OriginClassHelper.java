package com.newgame.combatai.roster;

import net.minecraft.server.level.ServerPlayer;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Central source of truth for the 3 Origins companion classes (S1 Quân Đoàn, S2 Tinh Nhuệ, S3 Độc Cô):
 * slot caps, revive cooldowns, regen rules, upgrade cost tables, and test-swap gate.
 */
public class OriginClassHelper {
    public static final String TAG_ORIGIN_S1 = "origin_s1";
    public static final String TAG_ORIGIN_S2 = "origin_s2";
    public static final String TAG_ORIGIN_S3 = "origin_s3";
    public static final String TAG_TEST_SWAP = "squad_test_swap";
    public static final String NBT_EXTRA_SLOTS = "CombatAiExtraSlots";

    public enum OriginClass { NONE, S1, S2, S3 }

    public static class Cost {
        public final Map<String, Integer> items;
        public final int xpLevels;

        public Cost(Map<String, Integer> items, int xpLevels) {
            this.items = new LinkedHashMap<>(items);
            this.xpLevels = xpLevels;
        }

        public static Cost of(Object... kv) {
            Map<String, Integer> m = new LinkedHashMap<>();
            for (int i = 0; i + 1 < kv.length; i += 2) {
                m.put((String) kv[i], ((Number) kv[i + 1]).intValue());
            }
            return new Cost(m, 0);
        }

        public static Cost ofXp(int xp, Object... kv) {
            Map<String, Integer> m = new LinkedHashMap<>();
            for (int i = 0; i + 1 < kv.length; i += 2) {
                m.put((String) kv[i], ((Number) kv[i + 1]).intValue());
            }
            return new Cost(m, xp);
        }
    }

    private static final String COPPER = "minecraft:copper_ingot";
    private static final String IRON = "minecraft:iron_ingot";
    private static final String GOLD = "minecraft:gold_ingot";
    private static final String DIAMOND = "minecraft:diamond";
    private static final String NETHERITE = "minecraft:netherite_ingot";

    public static OriginClass getOrigin(ServerPlayer player) {
        if (player == null) return OriginClass.NONE;
        var tags = player.getTags();
        if (tags.contains(TAG_ORIGIN_S3)) return OriginClass.S3;
        if (tags.contains(TAG_ORIGIN_S2)) return OriginClass.S2;
        if (tags.contains(TAG_ORIGIN_S1)) return OriginClass.S1;
        return OriginClass.NONE;
    }

    public static boolean isTestSwapEnabled(ServerPlayer player) {
        return player != null && player.getTags().contains(TAG_TEST_SWAP);
    }

    public static int getStartSlots(OriginClass oc) {
        return switch (oc) {
            case S1 -> 3;
            case S2 -> 1;
            case S3 -> 1;
            case NONE -> SquadConfigLoader.ROSTER.baseMaxSoldiers;
        };
    }

    public static int getMaxSlots(OriginClass oc) {
        return switch (oc) {
            case S1 -> 10;
            case S2 -> 3;
            case S3 -> 1;
            case NONE -> 10;
        };
    }

    public static int getExtraSlots(ServerPlayer player) {
        return player != null ? Math.max(0, player.getPersistentData().getInt(NBT_EXTRA_SLOTS)) : 0;
    }

    public static int getEffectiveMaxSoldiers(ServerPlayer player) {
        OriginClass oc = getOrigin(player);
        if (oc == OriginClass.NONE) {
            return Math.max(1, SquadConfigLoader.ROSTER.baseMaxSoldiers);
        }
        return Math.min(getMaxSlots(oc), getStartSlots(oc) + getExtraSlots(player));
    }

    public static int getReviveCooldownSec(OriginClass oc) {
        return switch (oc) {
            case S1 -> 180;
            case S2 -> 120;
            case S3 -> 90;
            case NONE -> SquadConfigLoader.ROSTER.reviveCooldownSeconds;
        };
    }

    public static SoldierRecord.CombatStyle getDefaultStyle(OriginClass oc) {
        return switch (oc) {
            case S2 -> SoldierRecord.CombatStyle.STYLE_02;
            case S3 -> SoldierRecord.CombatStyle.STYLE_03;
            default -> SoldierRecord.CombatStyle.STYLE_01;
        };
    }

    /** Returns the cost to unlock the NEXT slot (slotNumber = currentMax + 1), or null if at cap. */
    public static Cost getSlotUnlockCost(OriginClass oc, int nextSlotNumber) {
        if (oc == OriginClass.S1) {
            if (nextSlotNumber >= 4 && nextSlotNumber <= 7) return Cost.of(IRON, 10);
            if (nextSlotNumber >= 8 && nextSlotNumber <= 10) return Cost.of(IRON, 15);
            return null;
        }
        if (oc == OriginClass.S2) {
            return (nextSlotNumber == 2 || nextSlotNumber == 3) ? Cost.of(IRON, 20) : null;
        }
        if (oc == OriginClass.S3) {
            return null; // S3 starts with 1 free unlocked soldier
        }
        return null;
    }

    public static Cost getArmorCost(OriginClass oc, int nextTier) {
        if (oc == OriginClass.S2) {
            return switch (nextTier) {
                case 1 -> Cost.of(COPPER, 18);
                case 2 -> Cost.of(IRON, 9);
                case 3 -> Cost.of(GOLD, 18);
                case 4 -> Cost.of(GOLD, 15);
                case 5 -> Cost.of(DIAMOND, 12);
                case 6 -> Cost.of(DIAMOND, 10);
                case 7 -> Cost.of(NETHERITE, 1);
                default -> null;
            };
        }
        // S1 & fallback
        return switch (nextTier) {
            case 1 -> Cost.of(COPPER, 12);
            case 2 -> Cost.of(IRON, 6);
            case 3 -> Cost.of(GOLD, 5);
            case 4 -> Cost.of(GOLD, 8);
            case 5 -> Cost.of(DIAMOND, 5);
            case 6 -> Cost.of(DIAMOND, 6, NETHERITE, 1);
            case 7 -> Cost.of(DIAMOND, 6, NETHERITE, 1);
            default -> null;
        };
    }

    public static Cost getWeaponCost(OriginClass oc, int nextTier) {
        if (oc == OriginClass.S2) {
            return switch (nextTier) {
                case 1 -> Cost.of(COPPER, 12, IRON, 3);
                case 2 -> Cost.of(GOLD, 9);
                case 3 -> Cost.of(DIAMOND, 6);
                default -> null;
            };
        }
        return switch (nextTier) {
            case 1 -> Cost.of(COPPER, 8, IRON, 2);
            case 2 -> Cost.of(GOLD, 6);
            case 3 -> Cost.of(DIAMOND, 3);
            default -> null;
        };
    }

    public static Cost getProtCost(OriginClass oc, int nextLevel) {
        if (oc == OriginClass.S2) {
            return switch (nextLevel) {
                case 1 -> Cost.of(IRON, 9);
                case 2 -> Cost.of(GOLD, 20);
                case 3 -> Cost.of(DIAMOND, 10);
                case 4 -> Cost.of(NETHERITE, 4);
                default -> null;
            };
        }
        return switch (nextLevel) {
            case 1 -> Cost.of(IRON, 6);
            case 2 -> Cost.of(GOLD, 12);
            case 3 -> Cost.of(DIAMOND, 10, NETHERITE, 1);
            case 4 -> Cost.of(DIAMOND, 16, NETHERITE, 2);
            default -> null;
        };
    }

    public static Cost getSharpCost(OriginClass oc, int nextLevel) {
        if (nextLevel <= 0 || nextLevel > 15) return null;
        if (oc == OriginClass.S2) {
            return switch (nextLevel) {
                case 1 -> Cost.of(IRON, 5);
                case 2 -> Cost.of(GOLD, 12);
                case 3 -> Cost.of(DIAMOND, 6);
                default -> Cost.of(DIAMOND, 6); // S4..S15: 6 KC / level
            };
        }
        return switch (nextLevel) {
            case 1 -> Cost.of(IRON, 3);
            case 2 -> Cost.of(GOLD, 8);
            case 3 -> Cost.of(DIAMOND, 4);
            default -> Cost.of(DIAMOND, 8); // S4..S15: 8 KC / level
        };
    }

    /** Cost to add +1 Max HP given the NPC's current bonusHpLevels (before increment). */
    public static Cost getMaxHpCost(OriginClass oc, int currentBonusHpLevels) {
        if (oc == OriginClass.S3) {
            int nextHp = 25 + currentBonusHpLevels + 1;
            if (nextHp <= 40) return Cost.of(IRON, 20);
            if (nextHp <= 50) return Cost.of(GOLD, 20);
            if (nextHp <= 60) return Cost.of(DIAMOND, 5);
            return Cost.ofXp(10, NETHERITE, 1);
        }
        if (oc == OriginClass.S2) {
            int nextHp = 30 + currentBonusHpLevels + 1;
            if (nextHp <= 38) return Cost.of(IRON, 20);
            if (nextHp <= 50) return Cost.of(GOLD, 20);
            if (nextHp <= 86) return Cost.of(DIAMOND, 5);
            return Cost.of(DIAMOND, 6);
        }
        // S1 & fallback
        int nextHp = 24 + currentBonusHpLevels + 1;
        if (nextHp <= 32) return Cost.of(IRON, 4);
        if (nextHp <= 44) return Cost.of(GOLD, 4);
        if (nextHp <= 80) return Cost.of(DIAMOND, 3);
        return Cost.of(DIAMOND, 4);
    }

    public static Cost getS2ParryCost(int nextLv) {
        return switch (nextLv) {
            case 1 -> Cost.of(IRON, 15);
            case 2 -> Cost.of(GOLD, 15);
            default -> null;
        };
    }

    /** Normal parry cooldown in ticks for S2 (2.6s -> 2.2s -> 1.8s). */
    public static int getS2NormalParryCd(int lv) {
        return switch (lv) {
            case 1 -> 44; // 2.2s
            case 2 -> 36; // 1.8s
            default -> 52; // 2.6s
        };
    }

    /** Pressured parry cooldown in ticks for S2 (1.8s -> 1.5s -> 1.2s). */
    public static int getS2PressuredParryCd(int lv) {
        return switch (lv) {
            case 1 -> 30; // 1.5s
            case 2 -> 24; // 1.2s
            default -> 36; // 1.8s
        };
    }

    public static Cost getS3UnlockCost() {
        return Cost.of(); // S3 is unlocked by default
    }

    public static Cost getS3StepCost(int nextLv) {
        return (nextLv == 1) ? Cost.of(IRON, 30) : null;
    }

    public static Cost getS3ParryCost(int nextLv) {
        return switch (nextLv) {
            case 1 -> Cost.of(IRON, 20);
            case 2 -> Cost.of(GOLD, 20);
            case 3 -> Cost.of(DIAMOND, 5);
            default -> null;
        };
    }

    public static Cost getS3SpeedCost(int nextLv) {
        return switch (nextLv) {
            case 1 -> Cost.of(IRON, 20);
            case 2 -> Cost.of(GOLD, 20);
            case 3 -> Cost.of(DIAMOND, 5);
            default -> null;
        };
    }

    /** Pressured parry cooldown in ticks for unlocked S3 (normal CD stays 28t = 1.4s). */
    public static int getS3PressuredParryCd(int lv) {
        return switch (lv) {
            case 1 -> 24; // 1.2s
            case 2 -> 20; // 1.0s
            case 3 -> 10; // 0.5s
            default -> 28; // 1.4s
        };
    }

    /** Attack animation speed multiplier for unlocked S3. */
    public static float getS3AttackSpeed(int lv) {
        return switch (lv) {
            case 1 -> 1.15f;
            case 2 -> 1.25f;
            case 3 -> 1.35f;
            default -> 1.00f;
        };
    }

    public static OriginClass fromName(String s) {
        if (s == null) return OriginClass.NONE;
        try { return OriginClass.valueOf(s); } catch (Exception ignored) { return OriginClass.NONE; }
    }
}
