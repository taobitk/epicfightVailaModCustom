package com.taobitk.originstats.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

public class KeyBindings {
    public static final String KEY_CATEGORY = "key.categories.originstats";
    public static final String KEY_OPEN_GUI = "key.originstats.open_gui";
    public static final String KEY_MAGIC_SKILL_1 = "key.originstats.magic_skill_1";
    public static final String KEY_MAGIC_SKILL_2 = "key.originstats.magic_skill_2";

    public static final KeyMapping OPEN_GUI_KEY = new KeyMapping(
            KEY_OPEN_GUI,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_O,
            KEY_CATEGORY);

    public static final KeyMapping MAGIC_SKILL_1_KEY = new KeyMapping(
            KEY_MAGIC_SKILL_1,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Z,
            KEY_CATEGORY);

    public static final KeyMapping MAGIC_SKILL_2_KEY = new KeyMapping(
            KEY_MAGIC_SKILL_2,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
            KEY_CATEGORY);
}
