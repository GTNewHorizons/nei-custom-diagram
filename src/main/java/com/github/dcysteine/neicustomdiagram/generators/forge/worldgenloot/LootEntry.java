package com.github.dcysteine.neicustomdiagram.generators.forge.worldgenloot;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import com.github.dcysteine.neicustomdiagram.api.diagram.component.ItemComponent;

public record LootEntry(List<ItemComponent> items, int min, int max, int weight, Optional<String> badge,
        List<String> extraTooltipLines, boolean indexForLookup) {

    public LootEntry(ItemComponent item, int min, int max, int weight) {
        this(Collections.singletonList(item), min, max, weight, Optional.empty(), Collections.emptyList(), true);
    }
}
