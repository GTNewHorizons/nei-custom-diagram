package com.github.dcysteine.neicustomdiagram.generators.forge.worldgenloot;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.WeightedRandomChestContent;
import net.minecraftforge.common.ChestGenHooks;

import com.github.dcysteine.neicustomdiagram.api.diagram.component.ItemComponent;
import com.github.dcysteine.neicustomdiagram.main.Lang;

public record LootTable(String name, List<LootEntry> entries, List<ItemComponent> sources, int totalWeight) {

    private static final String IGUANA_RANDOM_WEAPON_CLASS = "iguanaman.iguanatweakstconstruct.worldgen.RandomWeaponChestContent";
    private static final String TCONSTRUCT_TOOL_CORE_CLASS = "tconstruct.library.tools.ToolCore";
    private static final int[] PREVIEW_MATERIAL_IDS = { 2, 0, 1, 3 };

    public LootTable(String name, List<LootEntry> entries) {
        this(name, entries, Collections.emptyList());
    }

    public LootTable(String name, List<LootEntry> entries, List<ItemComponent> sources) {
        this(name, entries, sources, entries.stream().mapToInt(LootEntry::weight).sum());
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public static LootTable fromChestGenHooks(String name, ChestGenHooks hooks) {
        List<WeightedRandomChestContent> contents = getRawContents(hooks);
        if (contents == null) return null;

        List<LootEntry> entries = new ArrayList<>();
        for (WeightedRandomChestContent c : contents) {
            LootEntry entry = fromChestContent(c);
            if (entry != null) {
                entries.add(entry);
            }
        }
        return new LootTable(name, entries);
    }

    @SuppressWarnings("unchecked")
    private static List<WeightedRandomChestContent> getRawContents(ChestGenHooks hooks) {
        try {
            // Read the registered templates directly rather than hooks.getItems(Random), which invokes
            // Item#getChestGenBase and rolls a random enchantment onto vanilla enchanted_book entries each startup.
            Field contentsField = ChestGenHooks.class.getDeclaredField("contents");
            contentsField.setAccessible(true);
            List<WeightedRandomChestContent> raw = (List<WeightedRandomChestContent>) contentsField.get(hooks);
            if (raw != null) {
                return raw;
            }
        } catch (Exception ignored) {}

        WeightedRandomChestContent[] fallback = hooks.getItems(new Random());
        if (fallback == null) return null;
        List<WeightedRandomChestContent> list = new ArrayList<>(fallback.length);
        Collections.addAll(list, fallback);
        return list;
    }

    static LootEntry fromChestContent(WeightedRandomChestContent c) {
        if (c == null || c.theItemId == null || c.theItemId.getItem() == null || c.itemWeight <= 0) {
            return null;
        }

        if (IGUANA_RANDOM_WEAPON_CLASS.equals(c.getClass().getName())) {
            return createRandomTinkerWeaponEntry(c);
        }

        if (isBareTinkerTool(c.theItemId)) {
            String displayName = Lang.FORGE_WORLDGEN_LOOT.trans("randomtinkertool.name");
            List<ItemComponent> icons = buildTinkerToolPreview(c.theItemId.getItem(), displayName);
            if (icons.isEmpty()) {
                icons = Collections.singletonList(createFallbackIcon(Items.iron_pickaxe, displayName));
            }
            return new LootEntry(
                    icons,
                    c.theMinimumChanceToGenerateItem,
                    c.theMaximumChanceToGenerateItem,
                    c.itemWeight,
                    Optional.of("?"),
                    Collections.singletonList(Lang.FORGE_WORLDGEN_LOOT.trans("randomtinkertool.desc")),
                    false);
        }

        return new LootEntry(
                ItemComponent.createWithNbt(c.theItemId),
                c.theMinimumChanceToGenerateItem,
                c.theMaximumChanceToGenerateItem,
                c.itemWeight);
    }

    private static LootEntry createRandomTinkerWeaponEntry(WeightedRandomChestContent c) {
        List<String> extra = new ArrayList<>();
        extra.add(Lang.FORGE_WORLDGEN_LOOT.trans("randomtinkerweapon.desc"));

        int maxQuality = getIntField(c, "maxQuality", -1);
        if (maxQuality >= 0) {
            extra.add(Lang.FORGE_WORLDGEN_LOOT.transf("randomtinkerweapon.maxquality", maxQuality));
        }

        int minModifiers = getIntField(c, "minModifiers", -1);
        int maxModifiers = getIntField(c, "maxModifiers", -1);
        if (minModifiers >= 0 && maxModifiers >= minModifiers && maxModifiers > 0) {
            if (minModifiers == maxModifiers) {
                extra.add(Lang.FORGE_WORLDGEN_LOOT.transf("randomtinkerweapon.modifiers", maxModifiers));
            } else {
                extra.add(
                        Lang.FORGE_WORLDGEN_LOOT
                                .transf("randomtinkerweapon.modifiersrange", minModifiers, maxModifiers));
            }
        }

        String displayName = Lang.FORGE_WORLDGEN_LOOT.trans("randomtinkerweapon.name");
        List<ItemComponent> cyclingIcons = buildRandomWeaponPreviews(c, displayName);
        if (cyclingIcons.isEmpty()) {
            cyclingIcons = buildTinkerToolPreview(c.theItemId.getItem(), displayName);
        }
        if (cyclingIcons.isEmpty()) {
            cyclingIcons = Collections.singletonList(createFallbackIcon(Items.iron_sword, displayName));
        }

        return new LootEntry(
                cyclingIcons,
                c.theMinimumChanceToGenerateItem,
                c.theMaximumChanceToGenerateItem,
                c.itemWeight,
                Optional.of("?"),
                extra,
                false);
    }

    private static List<ItemComponent> buildRandomWeaponPreviews(WeightedRandomChestContent c, String displayName) {
        Set<ItemComponent> result = new LinkedHashSet<>();
        try {
            Field weaponsField = c.getClass().getDeclaredField("weapons");
            weaponsField.setAccessible(true);
            List<?> weapons = (List<?>) weaponsField.get(c);
            if (weapons == null || weapons.isEmpty()) {
                return Collections.emptyList();
            }

            int maxParts = getIntField(c, "maxParts", Integer.MAX_VALUE);
            for (Object recipe : weapons) {
                if (recipe == null) continue;
                Method getType = recipe.getClass().getMethod("getType");
                Object toolCore = getType.invoke(recipe);
                if (!(toolCore instanceof Item)) continue;

                Method getPartAmount = toolCore.getClass().getMethod("getPartAmount");
                int partAmount = (Integer) getPartAmount.invoke(toolCore);
                if (maxParts > 0 && partAmount > maxParts) continue;

                result.addAll(buildTinkerToolPreview((Item) toolCore, displayName));
            }
        } catch (Exception ignored) {}
        return new ArrayList<>(result);
    }

    private static List<ItemComponent> buildTinkerToolPreview(Item toolCore, String displayName) {
        try {
            Method buildTool = toolCore.getClass().getMethod("buildTool", int.class, String.class, List.class);
            List<ItemStack> built = new ArrayList<>();
            for (int materialId : PREVIEW_MATERIAL_IDS) {
                built.clear();
                buildTool.invoke(toolCore, materialId, displayName, built);
                if (!built.isEmpty() && built.get(0) != null) {
                    return Collections.singletonList(ItemComponent.createWithNbt(built.get(0)));
                }
            }
        } catch (Exception ignored) {}
        return Collections.emptyList();
    }

    private static ItemComponent createFallbackIcon(Item iconItem, String displayName) {
        ItemStack placeholder = new ItemStack(iconItem, 1, 0);
        placeholder.setStackDisplayName(displayName);
        placeholder.getTagCompound().setTag("AttributeModifiers", new NBTTagList());
        return ItemComponent.createWithNbt(placeholder);
    }

    private static boolean isBareTinkerTool(ItemStack stack) {
        if (stack.hasTagCompound() && stack.getTagCompound().hasKey("InfiTool")) {
            return false;
        }
        for (Class<?> clazz = stack.getItem().getClass(); clazz != null; clazz = clazz.getSuperclass()) {
            if (TCONSTRUCT_TOOL_CORE_CLASS.equals(clazz.getName())) {
                return true;
            }
        }
        return false;
    }

    private static int getIntField(Object obj, String fieldName, int fallback) {
        try {
            Field f = obj.getClass().getDeclaredField(fieldName);
            f.setAccessible(true);
            return f.getInt(obj);
        } catch (Exception e) {
            return fallback;
        }
    }
}
