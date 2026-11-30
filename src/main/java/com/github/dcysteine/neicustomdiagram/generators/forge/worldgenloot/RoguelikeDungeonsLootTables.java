package com.github.dcysteine.neicustomdiagram.generators.forge.worldgenloot;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.github.dcysteine.neicustomdiagram.api.diagram.component.ItemComponent;
import com.github.dcysteine.neicustomdiagram.main.Lang;

import greymerk.roguelike.config.RogueConfig;
import greymerk.roguelike.dungeon.Dungeon;
import greymerk.roguelike.dungeon.settings.DungeonSettings;
import greymerk.roguelike.dungeon.settings.ISettings;
import greymerk.roguelike.dungeon.settings.SettingsResolver;
import greymerk.roguelike.dungeon.settings.SpawnCriteria;
import greymerk.roguelike.treasure.Treasure;
import greymerk.roguelike.treasure.loot.ILoot;
import greymerk.roguelike.treasure.loot.Loot;
import greymerk.roguelike.treasure.loot.LootRule;
import greymerk.roguelike.treasure.loot.WeightedRandomLoot;
import greymerk.roguelike.treasure.loot.provider.ItemBase;
import greymerk.roguelike.util.IWeighted;
import greymerk.roguelike.util.WeightedRandomizer;

/**
 * Extracts Roguelike Dungeons loot tables (Loot category × dungeon level) by reading the LootSettings providers via
 * reflection, since there is no public registry API.
 */
final class RoguelikeDungeonsLootTables {

    private static final int LEVELS = 5;

    private RoguelikeDungeonsLootTables() {}

    static List<LootTable> get() {
        SettingsResolver resolver = Dungeon.settingsResolver;
        if (resolver == null || !RogueConfig.getBoolean(RogueConfig.DONATURALSPAWN)) return Collections.emptyList();

        try {
            Map<String, DungeonSettings> configs = getConfigs(resolver);
            Map<String, Set<LootRule>> reachableByConfig = new HashMap<>();
            Set<LootRule> reachable = getReachableRules(resolver, configs, reachableByConfig);
            List<LootTable> result = new ArrayList<>();
            extractDefaultLoot(reachable, result);
            for (Map.Entry<String, DungeonSettings> config : configs.entrySet()) {
                Set<LootRule> configRules = reachableByConfig.getOrDefault(config.getKey(), reachable);
                extractConfigLoot(config.getKey(), config.getValue(), configRules, result);
            }
            return result;
        } catch (ReflectiveOperationException e) {
            return Collections.emptyList();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, DungeonSettings> getConfigs(SettingsResolver resolver)
            throws ReflectiveOperationException {
        return RoguelikeDungeonsChestTypes.readField(resolver, "settings", Map.class);
    }

    private static Set<LootRule> getReachableRules(SettingsResolver resolver, Map<String, DungeonSettings> configs,
            Map<String, Set<LootRule>> reachableByConfig) throws ReflectiveOperationException {
        // Inheritance copies the rule lists and keeps the same rule instances.
        Set<LootRule> reachable = Collections.newSetFromMap(new IdentityHashMap<>());
        addReachableRules(resolver.getDefaultSettings(), reachable);
        if (RogueConfig.getBoolean(RogueConfig.DONOVELTYSPAWN)) {
            DungeonSettings base = RoguelikeDungeonsChestTypes.readField(resolver, "base", DungeonSettings.class);
            for (Object builtin : RoguelikeDungeonsChestTypes.readField(resolver, "builtin", List.class)) {
                addReachableRules(new DungeonSettings(base, (DungeonSettings) builtin), reachable);
            }
        }
        for (Map.Entry<String, DungeonSettings> config : configs.entrySet()) {
            SpawnCriteria criteria = RoguelikeDungeonsChestTypes
                    .readField(config.getValue(), "criteria", SpawnCriteria.class);
            if (criteria == null) continue;
            Set<LootRule> configRules = Collections.newSetFromMap(new IdentityHashMap<>());
            if (RoguelikeDungeonsChestTypes.readField(criteria, "weight", Integer.class) > 0) {
                addReachableRules(resolver.getWithDefault(config.getKey()), configRules);
                reachable.addAll(configRules);
            }
            reachableByConfig.put(config.getKey(), configRules);
        }
        return reachable;
    }

    private static void addReachableRules(ISettings settings, Set<LootRule> reachable)
            throws ReflectiveOperationException {
        RoguelikeDungeonsChestTypes chests = RoguelikeDungeonsChestTypes.get(settings);
        for (LootRule rule : getRules(settings)) {
            int amount = RoguelikeDungeonsChestTypes.readField(rule, "amount", Integer.class);
            Treasure type = RoguelikeDungeonsChestTypes.readField(rule, "type", Treasure.class);
            if (amount > 0 && chests.contains(type, getRuleLevel(rule))) reachable.add(rule);
        }
    }

    private static void extractDefaultLoot(Set<LootRule> reachable, List<LootTable> out)
            throws ReflectiveOperationException {
        Map<Integer, Set<Class<?>>> providerTypes = new HashMap<>();
        for (LootRule rule : reachable) {
            Object item = RoguelikeDungeonsChestTypes.readField(rule, "item", Object.class);
            // Novelty dungeons also use WeightedRandomLoot for standalone items.
            if (item instanceof WeightedRandomLoot
                    && RoguelikeDungeonsChestTypes.readField(rule, "type", Treasure.class) != Treasure.REWARD) {
                continue;
            }
            providerTypes.computeIfAbsent(getRuleLevel(rule), ignored -> new HashSet<>()).add(item.getClass());
        }

        // Loot.getLoot() creates fresh instances of the built-in providers.
        ILoot lootProvider = Loot.getLoot();
        for (Loot lootType : Loot.values()) {
            for (int level = 0; level < LEVELS; level++) {
                IWeighted<ItemStack> provider = lootProvider.get(lootType, level);
                if (provider == null
                        || !providerTypes.getOrDefault(level, Collections.emptySet()).contains(provider.getClass())) {
                    continue;
                }
                List<LootEntry> entries = new ArrayList<>();
                extractRecursive(provider, level, entries);
                if (!entries.isEmpty()) out.add(new LootTable(getLootLabel(lootType.name(), level), entries));
            }
        }
    }

    private static void extractConfigLoot(String configKey, ISettings settings, Set<LootRule> reachable,
            List<LootTable> out) throws ReflectiveOperationException {
        Map<Integer, List<LootEntry>> byLevel = new TreeMap<>();
        for (LootRule rule : getRules(settings)) {
            if (!reachable.contains(rule)) continue;
            Object item = RoguelikeDungeonsChestTypes.readField(rule, "item", Object.class);
            if (item instanceof ItemBase) continue;
            int level = getRuleLevel(rule);
            extractRecursive(item, level, byLevel.computeIfAbsent(level, ignored -> new ArrayList<>()));
        }
        for (Map.Entry<Integer, List<LootEntry>> levelEntry : byLevel.entrySet()) {
            if (!levelEntry.getValue().isEmpty()) {
                out.add(new LootTable(getLootLabel(configKey, levelEntry.getKey()), levelEntry.getValue()));
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static List<LootRule> getRules(ISettings settings) throws ReflectiveOperationException {
        return RoguelikeDungeonsChestTypes.readField(settings.getLootRules(), "rules", List.class);
    }

    private static int getRuleLevel(LootRule rule) throws ReflectiveOperationException {
        return RoguelikeDungeonsChestTypes.readField(rule, "level", Integer.class);
    }

    private static String getLootLabel(String configKey, int level) {
        final String key = "roguelikedungeons.loot." + configKey.toLowerCase().replaceAll("[^a-z0-9]+", "_");
        final String lootName = Lang.FORGE_WORLDGEN_LOOT.canTranslate(key) ? Lang.FORGE_WORLDGEN_LOOT.trans(key)
                : configKey;
        return Lang.FORGE_WORLDGEN_LOOT.transf("roguelikedungeons.groupname", lootName, level);
    }

    private static void extractRecursive(Object obj, int level, List<LootEntry> out) {
        if (obj instanceof WeightedRandomLoot) {
            extractLeaf((WeightedRandomLoot) obj, out);
        } else if (obj instanceof WeightedRandomizer) {
            extractRandomizer((WeightedRandomizer<?>) obj, level, out);
        } else if (obj != null) {
            // ItemBase subclass — try to find a Map<Integer, WeightedRandomizer> field
            extractItemBase(obj, level, out);
        }
    }

    private static void extractRandomizer(WeightedRandomizer<?> randomizer, int level, List<LootEntry> out) {
        try {
            Field f = WeightedRandomizer.class.getDeclaredField("items");
            f.setAccessible(true);
            List<IWeighted<ItemStack>> items = (List<IWeighted<ItemStack>>) f.get(randomizer);
            for (IWeighted<ItemStack> item : items) {
                extractRecursive(item, level, out);
            }
        } catch (Exception ignored) {}
    }

    private static void extractItemBase(Object provider, int level, List<LootEntry> out) {
        for (Field f : provider.getClass().getDeclaredFields()) {
            if (!Map.class.isAssignableFrom(f.getType())) continue;
            f.setAccessible(true);
            try {
                Map<?, ?> map = (Map<?, ?>) f.get(provider);
                Object value = map.get(level);
                if (value instanceof IWeighted) {
                    extractRecursive(value, level, out);
                    return;
                }
            } catch (Exception ignored) {}
        }
    }

    private static void extractLeaf(WeightedRandomLoot leaf, List<LootEntry> out) {
        try {
            Item item = getField(leaf, "item", Item.class);
            Block block = getField(leaf, "block", Block.class);
            int damage = getIntField(leaf, "damage");
            int min = getIntField(leaf, "min");
            int max = getIntField(leaf, "max");
            int weight = getIntField(leaf, "weight");

            ItemStack stack = null;
            if (item != null) stack = new ItemStack(item, 1, damage);
            else if (block != null) stack = new ItemStack(block, 1, damage);

            if (stack != null && stack.getItem() != null) {
                out.add(new LootEntry(ItemComponent.create(stack), min, max, weight));
            }
        } catch (Exception ignored) {}
    }

    private static <T> T getField(Object obj, String name, Class<T> type) throws Exception {
        Field f = findField(obj.getClass(), name);
        f.setAccessible(true);
        return type.cast(f.get(obj));
    }

    private static int getIntField(Object obj, String name) throws Exception {
        Field f = findField(obj.getClass(), name);
        f.setAccessible(true);
        return f.getInt(obj);
    }

    private static Field findField(Class<?> clazz, String name) throws NoSuchFieldException {
        while (clazz != null) {
            try {
                return clazz.getDeclaredField(name);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
