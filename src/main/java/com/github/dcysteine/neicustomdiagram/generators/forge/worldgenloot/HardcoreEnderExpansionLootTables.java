package com.github.dcysteine.neicustomdiagram.generators.forge.worldgenloot;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.Item;

import com.github.dcysteine.neicustomdiagram.api.diagram.component.ItemComponent;
import com.github.dcysteine.neicustomdiagram.main.Lang;

/**
 * Extracts Hardcore Ender Expansion loot tables directly from the live {@code WeightedLootList} static fields via
 * reflection.
 */
final class HardcoreEnderExpansionLootTables {

    private static final int MAX_DAMAGE_EXPANSION = 32;
    private static final long MAX_WEIGHT_SCALE = 10_000L;

    private HardcoreEnderExpansionLootTables() {}

    static List<LootTable> get() {
        List<LootTable> result = new ArrayList<>();

        addStaticList(result, "tower", "chylex.hee.world.structure.tower.ComponentTower", "lootTower");
        addStaticList(result, "tower_fuel", "chylex.hee.world.structure.tower.ComponentTower", "lootFuel");

        String ravaged = "chylex.hee.world.structure.island.biome.feature.forest.ravageddungeon.RavagedDungeonLoot";
        addStaticList(result, "ravaged_general", ravaged, "lootGeneral");
        addStaticList(result, "ravaged_uncommon", ravaged, "lootUncommon");
        addStaticList(result, "ravaged_rare", ravaged, "lootRare");
        addStaticList(result, "ravaged_end", ravaged, "lootEnd");

        addStaticList(
                result,
                "silverfish_dungeon",
                "chylex.hee.world.structure.island.biome.feature.forest.StructureSilverfishDungeon",
                "lootDungeon");

        String cellar = "chylex.hee.world.structure.island.biome.feature.island.StructureHiddenCellar";
        addStaticArrayElement(result, "hidden_cellar_homeland_normal", cellar, "normalChestVariation", 0);
        addStaticArrayElement(result, "hidden_cellar_laboratory_normal", cellar, "normalChestVariation", 1);
        addStaticArrayElement(result, "hidden_cellar_homeland_rare", cellar, "rareChestVariation", 0);
        addStaticArrayElement(result, "hidden_cellar_laboratory_rare", cellar, "rareChestVariation", 1);

        String lab = "chylex.hee.world.structure.island.biome.feature.island.laboratory.LaboratoryContent";
        addStaticList(result, "laboratory_small", lab, "smallChestLoot");
        addStaticList(result, "laboratory_large", lab, "largeChestLoot");

        addStaticList(result, "homeland_cache", "chylex.hee.entity.block.EntityBlockHomelandCache", "loot");

        return result;
    }

    private static void addStaticList(List<LootTable> result, String langKey, String className, String fieldName) {
        Object obj = getStaticField(className, fieldName);
        if (obj instanceof List<?>) {
            addTable(result, langKey, (List<?>) obj);
        }
    }

    private static void addStaticArrayElement(List<LootTable> result, String langKey, String className,
            String fieldName, int index) {
        Object arr = getStaticField(className, fieldName);
        if (arr instanceof Object[]) {
            Object[] elements = (Object[]) arr;
            if (index >= 0 && index < elements.length && elements[index] instanceof List<?>) {
                addTable(result, langKey, (List<?>) elements[index]);
            }
        }
    }

    private static Object getStaticField(String className, String fieldName) {
        try {
            Class<?> clazz = Class.forName(className);
            Field field = clazz.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.get(null);
        } catch (Exception e) {
            return null;
        }
    }

    private static void addTable(List<LootTable> result, String langKey, List<?> rawList) {
        if (rawList == null || rawList.isEmpty()) return;

        List<RawHeeEntry> parsed = new ArrayList<>();
        long scale = 1L;
        for (Object obj : rawList) {
            RawHeeEntry entry = parseEntry(obj);
            if (entry == null) continue;
            parsed.add(entry);
            if (entry.span > 1) {
                long nextScale = lcm(scale, entry.span);
                if (nextScale <= MAX_WEIGHT_SCALE) {
                    scale = nextScale;
                }
            }
        }

        if (parsed.isEmpty()) return;

        List<LootEntry> entries = new ArrayList<>();
        for (RawHeeEntry entry : parsed) {
            if (entry.span == 1) {
                entries.add(
                        new LootEntry(
                                ItemComponent.create(entry.item, entry.minDamage),
                                entry.minAmount,
                                entry.maxAmount,
                                (int) (entry.weight * scale)));
            } else {
                int perVariantWeight = Math.max(1, (int) Math.round((double) entry.weight * scale / entry.span));
                for (int dmg = entry.minDamage; dmg <= entry.maxDamage; dmg++) {
                    entries.add(
                            new LootEntry(
                                    ItemComponent.create(entry.item, dmg),
                                    entry.minAmount,
                                    entry.maxAmount,
                                    perVariantWeight));
                }
            }
        }

        if (entries.isEmpty()) return;

        String label = Lang.FORGE_WORLDGEN_LOOT.trans("hee.loot." + langKey);
        String name = Lang.FORGE_WORLDGEN_LOOT.transf("hee.groupname", label);
        result.add(new LootTable(name, entries));
    }

    private static RawHeeEntry parseEntry(Object obj) {
        if (obj == null) return null;
        try {
            Class<?> clazz = obj.getClass();
            Field itemField = clazz.getDeclaredField("item");
            Field minDmgField = clazz.getDeclaredField("minDamage");
            Field maxDmgField = clazz.getDeclaredField("maxDamage");
            Field minAmtField = clazz.getDeclaredField("minAmount");
            Field maxAmtField = clazz.getDeclaredField("maxAmount");
            Field weightField = clazz.getDeclaredField("weight");

            itemField.setAccessible(true);
            minDmgField.setAccessible(true);
            maxDmgField.setAccessible(true);
            minAmtField.setAccessible(true);
            maxAmtField.setAccessible(true);
            weightField.setAccessible(true);

            Item item = (Item) itemField.get(obj);
            int weight = weightField.getShort(obj);
            if (item == null || weight <= 0) return null;

            int minDamage = Math.max(0, minDmgField.getShort(obj));
            int maxDamage = Math.max(minDamage, maxDmgField.getShort(obj));
            int minAmount = Math.max(1, minAmtField.getByte(obj));
            int maxAmount = Math.max(minAmount, maxAmtField.getByte(obj));

            int span = 1;
            if (item.isDamageable()) {
                minDamage = 0;
                maxDamage = 0;
            } else if (maxDamage > minDamage && (maxDamage - minDamage + 1) <= MAX_DAMAGE_EXPANSION) {
                span = maxDamage - minDamage + 1;
            } else {
                maxDamage = minDamage;
            }

            return new RawHeeEntry(item, minDamage, maxDamage, minAmount, maxAmount, weight, span);
        } catch (Exception e) {
            return null;
        }
    }

    private static long lcm(long a, long b) {
        return (a / gcd(a, b)) * b;
    }

    private static long gcd(long a, long b) {
        while (b != 0) {
            long t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    private record RawHeeEntry(Item item, int minDamage, int maxDamage, int minAmount, int maxAmount, int weight,
            int span) {}
}
