package com.houseupgrades;

import com.houseupgrades.HouseViewerSnapshot.RoomPosition;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.runelite.api.gameval.DBTableID.Furniture;
import net.runelite.api.gameval.DBTableID.PohRoom;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HouseViewerSnapshotTest
{
    private static final int GARDEN = PohRoom.Row.POH_DUMMY_GARDEN;
    private static final int PARLOUR = PohRoom.Row.POH_DUMMY_PARLOUR;
    private static final int THRONE = PohRoom.Row.POH_DUMMY_THRONEROOM;
    private static final Map<Integer, Integer> NATIVE_TYPES = Map.of(GARDEN, 2, PARLOUR, 1, THRONE, 15);
    private static final List<Integer> FLOOR_ROWS = List.of(
        Furniture.Row.POH_THRONE_ROOM_CAGE_1,
        Furniture.Row.POH_THRONE_ROOM_CAGE_2,
        Furniture.Row.POH_THRONE_ROOM_CAGE_3,
        Furniture.Row.POH_THRONE_ROOM_CAGE_4,
        Furniture.Row.POH_THRONE_ROOM_CAGE_5);
    private static final RoomPosition THRONE_POSITION = new RoomPosition(4, 5, 0);
    private static final Map<RoomPosition, Integer> SCENE_ROOMS = Map.of(
        new RoomPosition(3, 5, 0), GARDEN, THRONE_POSITION, THRONE);

    @Test
    public void readsAllFiveInstalledFloorRecipesAndIgnoresAnEmptyFloor()
    {
        HouseViewerSnapshot snapshot = new HouseViewerSnapshot();
        addGardenAndThrone(snapshot, 0);
        assertTrue(finish(snapshot).isEmpty());

        for (int index = 0; index < FLOOR_ROWS.size(); index++)
        {
            int ordinal = index + 1;
            addGardenAndThrone(snapshot, ordinal);
            assertEquals("Floor ordinal " + ordinal, Map.of(THRONE_POSITION, FLOOR_ROWS.get(index)), finish(snapshot));
        }
    }

    @Test
    public void alignsIdenticalRoomsByPositionAndRelativeFloor()
    {
        HouseViewerSnapshot snapshot = new HouseViewerSnapshot();
        RoomPosition groundThrone = new RoomPosition(6, 3, 0);
        RoomPosition upstairsThrone = new RoomPosition(6, 3, 1);
        Map<RoomPosition, Integer> scene = Map.of(
            new RoomPosition(5, 2, 0), GARDEN,
            new RoomPosition(6, 2, 0), PARLOUR,
            groundThrone, THRONE,
            upstairsThrone, THRONE);
        Object[] initialize = initialize(4, 2, 3, 1, 3, 4, 2);

        addRepeatedRooms(snapshot, 1);
        assertEquals(Map.of(groundThrone, Furniture.Row.POH_THRONE_ROOM_CAGE_1,
            upstairsThrone, Furniture.Row.POH_THRONE_ROOM_CAGE_3),
            snapshot.finish(initialize, scene, HouseViewerSnapshotTest::nativeType, FLOOR_ROWS));

        addRepeatedRooms(snapshot, 0);
        assertEquals(Map.of(upstairsThrone, Furniture.Row.POH_THRONE_ROOM_CAGE_3),
            snapshot.finish(initialize, scene, HouseViewerSnapshotTest::nativeType, FLOOR_ROWS));
    }

    @Test
    public void rejectsMalformedOrUnsupportedRoomArguments()
    {
        Object[] wrongScript = room(2, THRONE, 3, 2, 1, 1);
        wrongScript[0] = 1377;
        Object[] wrongType = room(2, THRONE, 3, 2, 1, 1);
        wrongType[3] = "0";
        Object[] wrongNativeType = room(2, THRONE, 3, 2, 1, 1);
        wrongNativeType[4] = (int) wrongNativeType[4] ^ (1 << 10);
        List<Object[]> invalid = List.of(
            wrongScript, wrongType, wrongNativeType,
            new Object[]{HouseViewerSnapshot.SET_ROOM_SCRIPT, 2, THRONE},
            room(0, THRONE, 3, 2, 1, 1),
            room(39, THRONE, 3, 2, 1, 1),
            room(2, THRONE, 3, 2, 3, 1),
            room(2, THRONE, 3, 2, 1, 6),
            room(2, THRONE, 3, 2, 1, 8),
            room(2, THRONE, 3, 2, 1, 32));

        for (Object[] args : invalid)
        {
            HouseViewerSnapshot snapshot = new HouseViewerSnapshot();
            snapshot.addRoom(room(1, GARDEN, 2, 2, 1, 0));
            snapshot.addRoom(args);
            assertTrue(Arrays.toString(args), finish(snapshot).isEmpty());
        }
    }

    @Test
    public void rejectsIncompleteAndDuplicateRoomBatches()
    {
        HouseViewerSnapshot snapshot = new HouseViewerSnapshot();
        snapshot.addRoom(room(2, THRONE, 3, 2, 1, 1));
        assertTrue(finish(snapshot).isEmpty());

        snapshot.addRoom(room(1, GARDEN, 2, 2, 1, 0));
        snapshot.addRoom(room(3, THRONE, 3, 2, 1, 1));
        assertTrue(finish(snapshot).isEmpty());

        addGardenAndThrone(snapshot, 1);
        snapshot.addRoom(room(2, THRONE, 3, 2, 1, 3));
        assertTrue(finish(snapshot).isEmpty());

        addGardenAndThrone(snapshot, 1);
        snapshot.addRoom(room(3, THRONE, 3, 2, 1, 3));
        Map<RoomPosition, Integer> scene = Map.of(new RoomPosition(3, 5, 0), GARDEN,
            THRONE_POSITION, THRONE, new RoomPosition(4, 5, 1), THRONE);
        assertTrue(snapshot.finish(initialize(3, 2, 2, 1, 3, 2, 2),
            scene, HouseViewerSnapshotTest::nativeType, FLOOR_ROWS).isEmpty());
    }

    @Test
    public void rejectsAViewerLayoutThatDoesNotMatchTheScene()
    {
        Map<RoomPosition, Integer> displacedRoom = Map.of(
            new RoomPosition(3, 5, 0), GARDEN, new RoomPosition(5, 5, 0), THRONE);
        Map<RoomPosition, Integer> wrongFloor = Map.of(
            new RoomPosition(3, 5, 0), GARDEN, new RoomPosition(4, 5, 1), THRONE);
        Map<RoomPosition, Integer> wrongRoom = Map.of(
            new RoomPosition(3, 5, 0), PARLOUR, THRONE_POSITION, THRONE);
        Map<RoomPosition, Integer> missingRoom = Map.of(THRONE_POSITION, THRONE);

        for (Map<RoomPosition, Integer> wrongScene : List.of(displacedRoom, wrongFloor, wrongRoom, missingRoom))
        {
            HouseViewerSnapshot snapshot = new HouseViewerSnapshot();
            addGardenAndThrone(snapshot, 1);
            assertTrue(snapshot.finish(twoRooms(), wrongScene, HouseViewerSnapshotTest::nativeType, FLOOR_ROWS)
                .isEmpty());
        }
    }

    @Test
    public void rejectsWrongRecipeOrderAndConsumesTheBatch()
    {
        HouseViewerSnapshot snapshot = new HouseViewerSnapshot();
        addGardenAndThrone(snapshot, 1);
        List<Integer> reorderedRows = List.of(
            FLOOR_ROWS.get(2), FLOOR_ROWS.get(1), FLOOR_ROWS.get(0), FLOOR_ROWS.get(3), FLOOR_ROWS.get(4));

        assertTrue(snapshot.finish(twoRooms(), SCENE_ROOMS, HouseViewerSnapshotTest::nativeType, reorderedRows)
            .isEmpty());
        assertTrue(finish(snapshot).isEmpty());
    }

    @Test
    public void onlyUsesTheCurrentBatchAfterClearAndInvalidInitialize()
    {
        HouseViewerSnapshot snapshot = new HouseViewerSnapshot();
        addGardenAndThrone(snapshot, 1);
        snapshot.clear();
        assertTrue(finish(snapshot).isEmpty());

        addGardenAndThrone(snapshot, 1);
        Object[] wrongInitialize = twoRooms();
        wrongInitialize[2] = null;
        assertTrue(snapshot.finish(wrongInitialize, SCENE_ROOMS, HouseViewerSnapshotTest::nativeType, FLOOR_ROWS)
            .isEmpty());
        assertTrue(finish(snapshot).isEmpty());

        addGardenAndThrone(snapshot, 3);
        assertEquals(Map.of(THRONE_POSITION, Furniture.Row.POH_THRONE_ROOM_CAGE_3), finish(snapshot));
        assertTrue(finish(snapshot).isEmpty());
    }

    private static void addGardenAndThrone(HouseViewerSnapshot snapshot, int ordinal)
    {
        snapshot.addRoom(room(1, GARDEN, 2, 2, 1, 0));
        snapshot.addRoom(room(2, THRONE, 3, 2, 1, ordinal));
    }

    private static void addRepeatedRooms(HouseViewerSnapshot snapshot, int groundFloorOrdinal)
    {
        snapshot.addRoom(room(3, THRONE, 3, 4, 1, groundFloorOrdinal));
        snapshot.addRoom(room(4, THRONE, 3, 4, 2, 3));
        snapshot.addRoom(room(1, GARDEN, 2, 3, 1, 0));
        snapshot.addRoom(room(2, PARLOUR, 3, 3, 1, 0));
    }

    private static Map<RoomPosition, Integer> finish(HouseViewerSnapshot snapshot)
    {
        return snapshot.finish(twoRooms(), SCENE_ROOMS, HouseViewerSnapshotTest::nativeType, FLOOR_ROWS);
    }

    private static Object[] twoRooms()
    {
        return initialize(2, 2, 2, 1, 3, 2, 1);
    }

    private static Object[] initialize(int count, int minX, int minY, int minFloor, int maxX, int maxY, int maxFloor)
    {
        return new Object[]{HouseViewerSnapshot.INITIALIZE_SCRIPT, count, coord(minX, minY, minFloor),
            coord(maxX, maxY, maxFloor), 1};
    }

    private static int coord(int x, int y, int floor)
    {
        return floor << 28 | x << 14 | y;
    }

    private static Object[] room(int index, int row, int x, int y, int floor, int ordinal)
    {
        int a = x | y << 3 | floor << 6 | nativeType(row) << 10 | 1 << 15 | (ordinal & 7) << 18;
        int b = 1 << 30 | ((ordinal >>> 3) & 3) << 2;
        int c = ((ordinal >>> 5) & 7) << 3;
        return new Object[]{HouseViewerSnapshot.SET_ROOM_SCRIPT, index, row, 0, a, b, c};
    }

    private static int nativeType(int row)
    {
        return NATIVE_TYPES.getOrDefault(row, -1);
    }
}
