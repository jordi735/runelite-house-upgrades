package com.houseupgrades;

import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import net.runelite.api.Skill;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

public class ShoppingListRoomsTest
{
    private static final int RUG = 5525;
    private static final int OPULENT = 5526;
    private static final int DUNGEON = -1;
    private static final int GROUND = 0;
    private static final int UPSTAIRS = 1;
    private static final IntFunction<String> ITEM_NAME = ignored -> "Bolt of cloth";
    private static final Map<Integer, Integer> RUG_MATERIALS = Map.of(ItemID.CLOTH, 4);
    private static final UpgradeOption UPGRADE = new UpgradeOption("Rug",
        new UpgradeEngine.Recipe(OPULENT, "Opulent rug", Map.of(Skill.CONSTRUCTION, 65),
            RUG_MATERIALS, -1, List.of(), false),
        true, false, false, "", List.of(new UpgradeOption.Step(OPULENT, "Opulent rug", 65, true)),
        RUG_MATERIALS);

    @Test
    public void sortsRoomsAlphabeticallyWithinGroundUpstairsAndDungeon()
    {
        ShoppingList.Room groundBedroom = new ShoppingList.Room("ground-bedroom", "Bedroom", GROUND, 4, 4);
        ShoppingList.Room upstairsBedroom = new ShoppingList.Room("upstairs-bedroom", "Bedroom", UPSTAIRS, 4, 4);
        ShoppingList.Room groundParlour = new ShoppingList.Room("ground-parlour", "Parlour", GROUND, 1, 1);
        ShoppingList.Room upstairsHall = new ShoppingList.Room("upstairs-hall", "Skill Hall", UPSTAIRS, 2, 2);
        ShoppingList.Room dungeonCorridor = new ShoppingList.Room("dungeon-corridor", "Corridor", DUNGEON, 1, 1);
        ShoppingList.Snapshot snapshot = new ShoppingList().update(1, true, List.of(
            placement("corridor-rug", dungeonCorridor, UPGRADE),
            placement("hall-rug", upstairsHall, UPGRADE),
            placement("parlour-rug", groundParlour, UPGRADE),
            placement("upstairs-rug", upstairsBedroom, UPGRADE),
            placement("ground-rug", groundBedroom, UPGRADE),
            placement("ground-second", new ShoppingList.Room("ground-bedroom", "Bedroom", GROUND, 4, 4), UPGRADE)),
            ITEM_NAME);

        assertEquals(List.of("ground-bedroom", "ground-parlour", "upstairs-bedroom", "upstairs-hall",
            "dungeon-corridor"), roomIds(snapshot));
        assertEquals(List.of("Bedroom", "Parlour", "Bedroom", "Skill Hall", "Corridor"), roomTitles(snapshot));
        assertEquals(List.of("Ground floor", "Ground floor", "Upstairs", "Upstairs", "Dungeon"),
            snapshot.rooms.stream().map(room -> room.floor).collect(Collectors.toList()));
        assertEquals(2, snapshot.rooms.get(0).placements.size());
        assertEquals(1, snapshot.rooms.get(2).placements.size());
    }

    @Test
    public void duplicateRoomNumbersFollowPositionsEvenWhenTheFirstRoomHasNoChoices()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Room first = new ShoppingList.Room("bedroom-z", "Bedroom", GROUND, 1, 1);
        ShoppingList.Room second = new ShoppingList.Room("bedroom-a", "Bedroom", GROUND, 4, 4);
        ShoppingList.Room hidden = new ShoppingList.Room("garden", "Garden", GROUND, 6, 6);
        ShoppingList.Placement firstRug = placement("first-rug", first, UPGRADE);
        ShoppingList.Placement secondRug = placement("second-rug", second, UPGRADE);

        ShoppingList.Snapshot both = shoppingList.update(2, true,
            List.of(secondRug, placement("garden-rug", hidden), firstRug), ITEM_NAME);
        assertEquals(List.of(first.id, second.id), roomIds(both));
        assertEquals(List.of("Bedroom 1", "Bedroom 2"), roomTitles(both));
        assertEquals(1, both.rooms.get(0).placements.size());
        assertEquals(1, both.rooms.get(1).placements.size());

        ShoppingList.Snapshot filtered = shoppingList.update(2, true,
            List.of(placement("first-rug", first), secondRug, placement("garden-rug", hidden)), ITEM_NAME);
        assertEquals(List.of(second.id), roomIds(filtered));
        assertEquals(List.of("Bedroom 2"), roomTitles(filtered));

        ShoppingList.Snapshot restored = shoppingList.update(2, true, List.of(firstRug, secondRug), ITEM_NAME);
        assertEquals(roomIds(both), roomIds(restored));
        assertEquals(roomTitles(both), roomTitles(restored));
    }

    @Test
    public void inactiveSnapshotKeepsPhysicalGroupsAndTheSelectedRoom()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Room first = new ShoppingList.Room("bedroom-one", "Bedroom", GROUND, 1, 1);
        ShoppingList.Room second = new ShoppingList.Room("bedroom-two", "Bedroom", GROUND, 4, 4);
        ShoppingList.Placement firstRug = placement("first-rug", first, UPGRADE);
        ShoppingList.Placement secondRug = placement("second-rug", second, UPGRADE);
        ShoppingList.Snapshot scanned = shoppingList.update(3, true, List.of(secondRug, firstRug), ITEM_NAME);
        shoppingList.select(scanned.rooms.get(1).placements.get(0).id, OPULENT);

        ShoppingList.Snapshot retained = shoppingList.update(4, false, List.of(), ITEM_NAME);
        assertFalse(retained.active);
        assertEquals(roomIds(scanned), roomIds(retained));
        assertEquals(roomTitles(scanned), roomTitles(retained));
        assertNull(retained.rooms.get(0).placements.get(0).selectedTargetRowId);
        assertEquals(Integer.valueOf(OPULENT), retained.rooms.get(1).placements.get(0).selectedTargetRowId);
        assertEquals(1, retained.totals.size());
        assertEquals(4L, retained.totals.get(0).quantity);

        ShoppingList.Snapshot rescanned = shoppingList.update(5, true, List.of(firstRug, secondRug), ITEM_NAME);
        assertEquals(roomIds(retained), roomIds(rescanned));
        assertEquals(Integer.valueOf(OPULENT), rescanned.rooms.get(1).placements.get(0).selectedTargetRowId);
        assertEquals(retained.totals, rescanned.totals);
    }

    private static ShoppingList.Placement placement(String id, ShoppingList.Room room, UpgradeOption... options)
    {
        return new ShoppingList.Placement(id, RUG, room.name, List.of(options), "slot:" + id, false, room);
    }

    private static List<String> roomIds(ShoppingList.Snapshot snapshot)
    {
        return snapshot.rooms.stream().map(room -> room.id).collect(Collectors.toList());
    }

    private static List<String> roomTitles(ShoppingList.Snapshot snapshot)
    {
        return snapshot.rooms.stream().map(room -> room.title).collect(Collectors.toList());
    }
}
