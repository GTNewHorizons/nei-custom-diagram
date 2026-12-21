package com.github.dcysteine.neicustomdiagram.generators.forge.worldgenloot;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.block.Block;
import net.minecraft.init.Items;
import net.minecraft.util.WeightedRandomChestContent;

import com.github.dcysteine.neicustomdiagram.api.diagram.component.ItemComponent;
import com.github.dcysteine.neicustomdiagram.main.Lang;

import cpw.mods.fml.common.registry.GameRegistry;

/**
 * Extracts Blood Magic Demon Village Chest loot table directly from the live {@code DemonVillageLootRegistry.list1}.
 */
final class BloodMagicLootTables {

    private static final String MOD_ID = "AWWayofTime";
    private static final String REGISTRY_CLASS = "WayofTime.alchemicalWizardry.common.demonVillage.loot.DemonVillageLootRegistry";

    private record MergeKey(List<ItemComponent> items, Optional<String> badge, List<String> extraTooltipLines,
            boolean indexForLookup) {}

    private BloodMagicLootTables() {}

    @SuppressWarnings("unchecked")
    static List<LootTable> get() {
        try {
            Class<?> registryClass = Class.forName(REGISTRY_CLASS);
            Field listField = registryClass.getDeclaredField("list1");
            listField.setAccessible(true);
            List<WeightedRandomChestContent> contents = (List<WeightedRandomChestContent>) listField.get(null);
            if (contents == null || contents.isEmpty()) {
                return Collections.emptyList();
            }

            // DemonVillageLootRegistry.list1 concatenates DUNGEON_CHEST and PYRAMID_DESERT_CHEST via
            // ChestGenHooks#getItems(Random), so overlapping items appear twice and vanilla enchanted_book entries
            // carry random enchantments rolled once at startup. Normalize random enchanted books to a blank book and
            // merge identical entries by summing weights without altering totalWeight or true odds.
            Map<MergeKey, LootEntry> merged = new LinkedHashMap<>();
            for (WeightedRandomChestContent c : contents) {
                LootEntry entry = LootTable.fromChestContent(c);
                if (entry == null) continue;
                if (c.theItemId.getItem() == Items.enchanted_book) {
                    entry = new LootEntry(
                            ItemComponent.create(Items.enchanted_book, 0),
                            entry.min(),
                            entry.max(),
                            entry.weight());
                }

                MergeKey key = new MergeKey(
                        entry.items(),
                        entry.badge(),
                        entry.extraTooltipLines(),
                        entry.indexForLookup());
                merged.merge(
                        key,
                        entry,
                        (a, b) -> new LootEntry(
                                a.items(),
                                Math.min(a.min(), b.min()),
                                Math.max(a.max(), b.max()),
                                a.weight() + b.weight(),
                                a.badge(),
                                a.extraTooltipLines(),
                                a.indexForLookup()));
            }

            List<LootEntry> entries = new ArrayList<>(merged.values());
            if (entries.isEmpty()) {
                return Collections.emptyList();
            }

            List<ItemComponent> sources = new ArrayList<>();
            Block demonChest = GameRegistry.findBlock(MOD_ID, "blockDemonChest");
            if (demonChest != null) {
                ItemComponent.create(demonChest, 0).ifPresent(sources::add);
            }

            String name = Lang.FORGE_WORLDGEN_LOOT.trans("bloodmagic.loot.demon_village_chest");
            return Collections.singletonList(new LootTable(name, entries, sources));
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}
