package com.github.dcysteine.neicustomdiagram.generators.forge.worldgenloot;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.item.Item;

import com.github.dcysteine.neicustomdiagram.api.diagram.component.ItemComponent;
import com.github.dcysteine.neicustomdiagram.main.Lang;

import cpw.mods.fml.common.registry.GameRegistry;
import thaumcraft.api.internal.WeightedRandomLoot;

/**
 * Extracts Thaumcraft 4 loot bag / urn / crate loot tables directly from the live {@link WeightedRandomLoot} lists.
 */
final class ThaumcraftLootTables {

    private static final String MOD_ID = "Thaumcraft";

    private ThaumcraftLootTables() {}

    static List<LootTable> get() {
        List<LootTable> result = new ArrayList<>();

        Item lootBag = GameRegistry.findItem(MOD_ID, "ItemLootBag");
        Block lootUrn = GameRegistry.findBlock(MOD_ID, "blockLootUrn");
        Block lootCrate = GameRegistry.findBlock(MOD_ID, "blockLootCrate");

        addTable(result, "common", 0, WeightedRandomLoot.lootBagCommon, lootBag, lootUrn, lootCrate);
        addTable(result, "uncommon", 1, WeightedRandomLoot.lootBagUncommon, lootBag, lootUrn, lootCrate);
        addTable(result, "rare", 2, WeightedRandomLoot.lootBagRare, lootBag, lootUrn, lootCrate);

        return result;
    }

    private static void addTable(List<LootTable> result, String levelKey, int meta, List<WeightedRandomLoot> lootList,
            Item lootBag, Block lootUrn, Block lootCrate) {
        if (lootList == null || lootList.isEmpty()) return;

        List<LootEntry> entries = new ArrayList<>();
        for (WeightedRandomLoot entry : lootList) {
            if (entry == null || entry.item == null || entry.item.getItem() == null || entry.itemWeight <= 0) {
                continue;
            }
            int count = Math.max(1, entry.item.stackSize);
            entries.add(new LootEntry(ItemComponent.createWithNbt(entry.item), count, count, entry.itemWeight));
        }

        if (entries.isEmpty()) return;

        List<ItemComponent> sources = new ArrayList<>();
        if (lootBag != null) {
            sources.add(ItemComponent.create(lootBag, meta));
        }
        if (lootUrn != null) {
            ItemComponent.create(lootUrn, meta).ifPresent(sources::add);
        }
        if (lootCrate != null) {
            ItemComponent.create(lootCrate, meta).ifPresent(sources::add);
        }

        String level = Lang.FORGE_WORLDGEN_LOOT.trans("thaumcraft.level." + levelKey);
        String name = Lang.FORGE_WORLDGEN_LOOT.transf("thaumcraft.groupname", level);
        result.add(new LootTable(name, entries, sources));
    }
}
