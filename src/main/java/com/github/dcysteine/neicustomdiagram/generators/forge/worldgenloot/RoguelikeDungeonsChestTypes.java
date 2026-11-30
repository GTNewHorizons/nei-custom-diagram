package com.github.dcysteine.neicustomdiagram.generators.forge.worldgenloot;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import greymerk.roguelike.dungeon.Dungeon;
import greymerk.roguelike.dungeon.DungeonGenerator;
import greymerk.roguelike.dungeon.LevelGenerator;
import greymerk.roguelike.dungeon.base.DungeonRoom;
import greymerk.roguelike.dungeon.base.SecretFactory;
import greymerk.roguelike.dungeon.segment.Segment;
import greymerk.roguelike.dungeon.settings.ISettings;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.dungeon.towers.Tower;
import greymerk.roguelike.treasure.Treasure;
import greymerk.roguelike.util.IWeighted;
import greymerk.roguelike.util.WeightedRandomizer;
import greymerk.roguelike.worldgen.Coord;

final class RoguelikeDungeonsChestTypes {

    private static final Set<Segment> SECRET_ENTRANCES = EnumSet
            .of(Segment.BOOKS, Segment.CELL, Segment.DOOR, Segment.MOSSYARCH, Segment.SEWERDOOR, Segment.WALL);
    private static final Set<Treasure> COMMON_CHESTS = EnumSet.of(Treasure.ARMOUR, Treasure.WEAPONS, Treasure.TOOLS);

    private final Map<Integer, Set<Treasure>> byLevel = new HashMap<>();

    static RoguelikeDungeonsChestTypes get(ISettings settings) throws ReflectiveOperationException {
        RoguelikeDungeonsChestTypes chests = new RoguelikeDungeonsChestTypes();
        if (settings.getTower().getTower() == Tower.HOUSE) chests.add(0, Treasure.STARTER);
        for (int floor = 0; floor < settings.getNumLevels(); floor++) {
            LevelSettings level = settings.getLevelSettings(floor);
            int y = DungeonGenerator.TOPLEVEL - floor * DungeonGenerator.VERTICAL_SPACING;
            chests.addLevel(level, y);
        }
        return chests;
    }

    boolean contains(Treasure type, int level) {
        Set<Treasure> types = byLevel.getOrDefault(level, Collections.emptySet());
        return type == null ? types.stream().anyMatch(chest -> chest != Treasure.EMPTY) : types.contains(type);
    }

    private void addLevel(LevelSettings level, int y) throws ReflectiveOperationException {
        if (level.getGenerator() == LevelGenerator.CLASSIC && (level.getNumRooms() <= 1 || level.getRange() <= 0)) {
            return;
        }

        Object rooms = level.getRooms();
        if (rooms != null) {
            List<?> singles = readField(rooms, "singles", List.class);
            for (Object room : singles) addRoom((DungeonRoom) room, level, y);
            Set<DungeonRoom> choices = EnumSet.noneOf(DungeonRoom.class);
            addChoices(choices, readField(rooms, "multiple", WeightedRandomizer.class), DungeonRoom.class);
            for (DungeonRoom room : choices) addRoom(room, level, y);
        }

        Object generator = level.getSegments();
        if (generator == null) return;
        Set<Segment> segments = EnumSet.of(readField(generator, "arch", Segment.class));
        addChoices(segments, readField(generator, "segments", WeightedRandomizer.class), Segment.class);
        int floor = Dungeon.getLevel(y);
        if (segments.contains(Segment.CHEST)) add(floor, COMMON_CHESTS);
        if (segments.contains(Segment.TOMB)) add(floor, Treasure.ARMOUR, Treasure.WEAPONS);
        if (level.getSecrets() != null && !Collections.disjoint(segments, SECRET_ENTRANCES)) {
            addSecrets(level.getSecrets(), level, y);
        }
    }

    private void addSecrets(SecretFactory factory, LevelSettings level, int y) throws ReflectiveOperationException {
        if (readField(factory, "count", Integer.class) <= 0) return;
        for (Object secret : readField(factory, "secrets", List.class)) {
            if (secret instanceof SecretFactory) {
                addSecrets((SecretFactory) secret, level, y);
            } else if (readField(secret, "count", Integer.class) > 0) {
                addRoom(readField(secret, "type", DungeonRoom.class), level, y);
            }
        }
    }

    private void addRoom(DungeonRoom room, LevelSettings level, int y) {
        int floor = Dungeon.getLevel(y);
        int difficulty = level.getDifficulty(new Coord(0, y, 0));
        switch (room) {
            case BEDROOM -> add(floor, Treasure.STARTER);
            case BRICK, NETHER, PIT, PYRAMIDSPAWNER, SPIDER -> add(floor, COMMON_CHESTS);
            case BTEAM -> add(difficulty, Treasure.EMPTY);
            case CAKE -> add(floor, Treasure.FOOD);
            case CREEPER -> add(difficulty, Treasure.ORE);
            case CRYPT -> add(floor, Treasure.ARMOUR, Treasure.WEAPONS);
            case ENCHANT -> add(difficulty, Treasure.ENCHANTING);
            case ENIKO -> add(difficulty, COMMON_CHESTS);
            case LAB -> add(floor, Treasure.POTIONS);
            case MESS -> add(difficulty, Treasure.FOOD);
            case MUSIC -> add(difficulty, Treasure.MUSIC);
            case NETHERFORT -> add(
                    difficulty,
                    Treasure.ARMOUR,
                    Treasure.WEAPONS,
                    Treasure.ENCHANTING,
                    Treasure.ORE,
                    Treasure.TOOLS);
            case OBSIDIAN -> add(Dungeon.getLevel(y - 3), Treasure.ARMOUR, Treasure.WEAPONS, Treasure.ORE);
            case PYRAMIDTOMB -> add(floor, Treasure.ORE);
            case REWARD -> add(floor, Treasure.REWARD);
            case SMITH -> {
                add(1, Treasure.EMPTY);
                add(floor, Treasure.SMITH);
            }
            case STORAGE -> add(difficulty, Treasure.BLOCKS, Treasure.SUPPLIES);
            default -> {}
        }
    }

    private void add(int level, Treasure first, Treasure... rest) {
        add(level, EnumSet.of(first, rest));
    }

    private void add(int level, Set<Treasure> types) {
        byLevel.computeIfAbsent(level, ignored -> EnumSet.noneOf(Treasure.class)).addAll(types);
    }

    private static <E extends Enum<E>> void addChoices(Set<E> out, WeightedRandomizer<?> randomizer, Class<E> type)
            throws ReflectiveOperationException {
        for (Object item : readField(randomizer, "items", List.class)) {
            IWeighted<?> choice = (IWeighted<?>) item;
            if (choice.getWeight() > 0) out.add(type.cast(choice.get(null)));
        }
    }

    static <T> T readField(Object owner, String name, Class<T> type) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(owner));
    }
}
