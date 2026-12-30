package com.newgame.combatai.roster;

import net.minecraft.world.entity.Mob;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Reflection bridge to Easy NPC humanoid custom skins in config/easy_npc/skin/humanoid/.
 * Keeps combat_ai_mod free of a compile-time dependency on easy_npc.
 */
public final class SquadSkinHelper {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Random RNG = new Random();
    private static final String SKIN_MODEL_CLASS = "de.markusbordihn.easynpc.data.skin.SkinModel";
    private static final String SERVER_SKIN_INDEX_CLASS = "de.markusbordihn.easynpc.io.ServerSkinIndex";
    private static final String SKIN_DATA_ENTRY_CLASS = "de.markusbordihn.easynpc.data.skin.SkinDataEntry";
    private static final String SKIN_HANDLER_CLASS = "de.markusbordihn.easynpc.handler.SkinHandler";

    private SquadSkinHelper() {}

    public record SkinOption(UUID uuid, String name) {}

    /** Lists all valid humanoid custom skins sorted deterministically by name. */
    public static List<SkinOption> listAvailableSkins() {
        List<SkinOption> out = loadFromServerSkinIndex();
        if (out.isEmpty()) {
            out = loadFromConfigFolder();
        }
        out.sort(Comparator.comparing(s -> s.name().toLowerCase(Locale.ROOT)));
        return out;
    }

    /** Picks a random skin, preferring one not currently used in the player's roster. */
    public static String pickRandomSkin(Collection<String> usedSkins) {
        List<SkinOption> all = listAvailableSkins();
        if (all.isEmpty()) return "";
        Set<String> used = new HashSet<>();
        if (usedSkins != null) {
            for (String s : usedSkins) {
                if (s != null && !s.isBlank()) used.add(s.toLowerCase(Locale.ROOT));
            }
        }
        List<SkinOption> unused = new ArrayList<>();
        for (SkinOption opt : all) {
            if (!used.contains(opt.name().toLowerCase(Locale.ROOT))) {
                unused.add(opt);
            }
        }
        List<SkinOption> pool = unused.isEmpty() ? all : unused;
        return pool.get(RNG.nextInt(pool.size())).name();
    }

    /** Returns the next or previous skin name in sorted order. */
    public static String cycleSkin(String currentSkin, int delta) {
        List<SkinOption> all = listAvailableSkins();
        if (all.isEmpty()) return "";
        int idx = indexOfSkin(all, currentSkin);
        if (idx < 0) {
            return delta >= 0 ? all.get(0).name() : all.get(all.size() - 1).name();
        }
        int step = (delta >= 0) ? 1 : -1;
        int next = (idx + step + all.size()) % all.size();
        return all.get(next).name();
    }

    public static int indexOfSkin(List<SkinOption> all, String skinName) {
        if (all == null || all.isEmpty() || skinName == null || skinName.isBlank()) return -1;
        String target = stripPng(skinName).toLowerCase(Locale.ROOT);
        for (int i = 0; i < all.size(); i++) {
            String cand = stripPng(all.get(i).name()).toLowerCase(Locale.ROOT);
            if (cand.equals(target)) return i;
        }
        return -1;
    }

    /** Applies the named custom humanoid skin onto an Easy NPC entity via reflection. */
    public static boolean applySkinToNpc(Mob npc, String skinName) {
        if (npc == null || skinName == null || skinName.isBlank()) return false;
        UUID uuid = resolveSkinUuid(skinName);
        if (uuid == null) return false;
        try {
            Class<?> entryCls = Class.forName(SKIN_DATA_ENTRY_CLASS);
            Method createCustom = entryCls.getMethod("createCustomSkin", UUID.class, boolean.class);
            Object entry = createCustom.invoke(null, uuid, false);
            try {
                Method withName = entryCls.getMethod("withName", String.class);
                entry = withName.invoke(entry, stripPng(skinName));
            } catch (Throwable ignored) {}

            Class<?> handlerCls = Class.forName(SKIN_HANDLER_CLASS);
            for (Method m : handlerCls.getMethods()) {
                if (!m.getName().equals("setSkin") || m.getParameterCount() != 2) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params[0].isInstance(npc) && params[1].isAssignableFrom(entryCls)) {
                    Object res = m.invoke(null, npc, entry);
                    return !(res instanceof Boolean b) || b;
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[CombatAI] Failed to apply EasyNPC skin '{}': {}", skinName, t.getMessage());
        }
        return false;
    }

    public static UUID resolveSkinUuid(String skinName) {
        if (skinName == null || skinName.isBlank()) return null;
        List<SkinOption> all = listAvailableSkins();
        int idx = indexOfSkin(all, skinName);
        if (idx >= 0) return all.get(idx).uuid();
        String fileName = skinName.toLowerCase(Locale.ROOT).endsWith(".png") ? skinName : (skinName + ".png");
        return computeEasyNpcSkinUuid(fileName);
    }

    /** Mirrors Easy NPC's SkinFileNameUtils.getSkinUUID(String fileName). */
    public static UUID computeEasyNpcSkinUuid(String fileName) {
        if (fileName == null || !fileName.toLowerCase(Locale.ROOT).endsWith(".png")) return null;
        int dot = fileName.indexOf('.');
        String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
        try {
            return UUID.fromString(stem);
        } catch (IllegalArgumentException ignored) {
            return UUID.nameUUIDFromBytes(fileName.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static List<SkinOption> loadFromServerSkinIndex() {
        List<SkinOption> out = new ArrayList<>();
        try {
            Class<?> modelCls = Class.forName(SKIN_MODEL_CLASS);
            Object humanoid = null;
            for (Object c : modelCls.getEnumConstants()) {
                if ("HUMANOID".equals(((Enum<?>) c).name())) {
                    humanoid = c;
                    break;
                }
            }
            if (humanoid == null) return out;
            Class<?> idxCls = Class.forName(SERVER_SKIN_INDEX_CLASS);
            Method getSkins = idxCls.getMethod("getSkins", modelCls);
            Object res = getSkins.invoke(null, humanoid);
            if (!(res instanceof Collection<?> skins) || skins.isEmpty()) return out;
            for (Object s : skins) {
                if (s == null) continue;
                UUID uuid = (UUID) s.getClass().getMethod("skinUUID").invoke(s);
                String name = (String) s.getClass().getMethod("displayName").invoke(s);
                if (uuid != null && name != null && !name.isBlank()) {
                    out.add(new SkinOption(uuid, name));
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static List<SkinOption> loadFromConfigFolder() {
        List<SkinOption> out = new ArrayList<>();
        try {
            Path dir = FMLPaths.CONFIGDIR.get().resolve("easy_npc").resolve("skin").resolve("humanoid");
            if (!Files.isDirectory(dir)) return out;
            try (Stream<Path> stream = Files.list(dir)) {
                stream.filter(Files::isRegularFile).forEach(p -> {
                    String fn = p.getFileName().toString();
                    String low = fn.toLowerCase(Locale.ROOT);
                    if (!low.endsWith(".png") || low.endsWith("_template.png")) return;
                    UUID uuid = computeEasyNpcSkinUuid(fn);
                    if (uuid != null) {
                        out.add(new SkinOption(uuid, stripPng(fn)));
                    }
                });
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static String stripPng(String name) {
        if (name == null) return "";
        return name.toLowerCase(Locale.ROOT).endsWith(".png") ? name.substring(0, name.length() - 4) : name;
    }
}
