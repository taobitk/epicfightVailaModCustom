package com.taobitk.recipecodex.jei;

import com.taobitk.recipecodex.CodexCatalog;
import com.taobitk.recipecodex.CodexEntry;
import com.taobitk.recipecodex.RecipeCodexMod;
import com.taobitk.recipecodex.client.ClientCodexState;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@JeiPlugin
public class CodexJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = new ResourceLocation(RecipeCodexMod.MODID, "jei_plugin");

    private static final Set<String> WEAPON_NAMESPACES = Set.of(
            "simplyswords",
            "efn",
            "wom",
            "cdmoveset",
            "epicfight",
            "epicfight_dd",
            "epicfight_awaken",
            "epicfightx",
            "invincible_dmc",
            "refm",
            "epic_mobs",
            "tkvm_undead"
    );

    private static IJeiRuntime runtime;
    private static final Map<String, List<ItemStack>> HIDDEN_CACHE = new HashMap<>();

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        HIDDEN_CACHE.clear();
        syncHiddenItems();
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
        HIDDEN_CACHE.clear();
    }

    private static boolean isWeaponModItemToHide(ResourceLocation rl, Item item) {
        if (item == null || item == Items.AIR || rl == null) return false;
        if (!WEAPON_NAMESPACES.contains(rl.getNamespace())) return false;
        if (item instanceof ArmorItem || item instanceof ShieldItem) return false;
        if (item instanceof SwordItem
                || item instanceof TieredItem
                || item instanceof TridentItem
                || item instanceof BowItem
                || item instanceof CrossbowItem) {
            return true;
        }
        try {
            ItemStack probe = new ItemStack(item);
            return probe.getAttributeModifiers(EquipmentSlot.MAINHAND).containsKey(Attributes.ATTACK_DAMAGE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void syncHiddenItems() {
        if (runtime == null) return;
        IIngredientManager mgr = runtime.getIngredientManager();

        Map<String, CodexEntry> codexById = new HashMap<>();
        for (CodexEntry entry : CodexCatalog.getAll()) {
            codexById.put(entry.id, entry);
        }

        // Group currently visible JEI ItemStacks by registry ID so NBT variants are handled accurately
        Map<String, List<ItemStack>> visibleById = new HashMap<>();
        Collection<ItemStack> allVisible = mgr.getAllIngredients(VanillaTypes.ITEM_STACK);
        for (ItemStack stack : allVisible) {
            if (stack == null || stack.isEmpty()) continue;
            ResourceLocation rl = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (rl == null) continue;
            visibleById.computeIfAbsent(rl.toString(), k -> new ArrayList<>()).add(stack);
        }

        List<ItemStack> toHide = new ArrayList<>();
        List<ItemStack> toShow = new ArrayList<>();

        // 1) Handle all Codex entries dynamically based on unlocked stage state
        for (CodexEntry entry : codexById.values()) {
            if (!entry.requiresStage()) continue;
            boolean unlocked = ClientCodexState.isUnlocked(entry);
            boolean currentlyHidden = HIDDEN_CACHE.containsKey(entry.id);

            if (!unlocked && !currentlyHidden) {
                List<ItemStack> stacks = visibleById.get(entry.id);
                if (stacks != null && !stacks.isEmpty()) {
                    toHide.addAll(stacks);
                    HIDDEN_CACHE.put(entry.id, new ArrayList<>(stacks));
                } else {
                    Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(entry.id));
                    if (item != null && item != Items.AIR) {
                        List<ItemStack> fallback = List.of(new ItemStack(item));
                        toHide.addAll(fallback);
                        HIDDEN_CACHE.put(entry.id, new ArrayList<>(fallback));
                    }
                }
            } else if (unlocked && currentlyHidden) {
                toShow.addAll(HIDDEN_CACHE.remove(entry.id));
            }
        }

        // 2) Hide unlisted weapons from weapon mods (e.g., extra Simply Swords items not in Codex)
        for (Map.Entry<String, List<ItemStack>> e : visibleById.entrySet()) {
            String id = e.getKey();
            if (codexById.containsKey(id) || HIDDEN_CACHE.containsKey(id)) continue;
            List<ItemStack> stacks = e.getValue();
            if (stacks.isEmpty()) continue;
            Item item = stacks.get(0).getItem();
            ResourceLocation rl = ForgeRegistries.ITEMS.getKey(item);
            if (isWeaponModItemToHide(rl, item)) {
                toHide.addAll(stacks);
                HIDDEN_CACHE.put(id, new ArrayList<>(stacks));
            }
        }

        if (!toHide.isEmpty()) {
            mgr.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, toHide);
        }
        if (!toShow.isEmpty()) {
            mgr.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, toShow);
        }
        System.out.println("[RecipeCodex] JEI sync: hiddenNow=" + HIDDEN_CACHE.size()
                + " (-" + toHide.size() + " / +" + toShow.size() + ")");
    }

    public static boolean openRecipe(ItemStack stack) {
        if (runtime == null || stack == null || stack.isEmpty()) return false;
        try {
            IFocus<ItemStack> focus = runtime.getJeiHelpers()
                    .getFocusFactory()
                    .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack);
            runtime.getRecipesGui().show(focus);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isHiddenInJei(String itemId) {
        return HIDDEN_CACHE.containsKey(itemId);
    }

    public static int getHiddenCount() {
        return HIDDEN_CACHE.size();
    }
}
