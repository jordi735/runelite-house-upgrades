package com.houseupgrades;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import net.runelite.api.gameval.DBTableID.Furniture;
import net.runelite.api.gameval.DBTableID.PohRoom;

final class HouseViewerSnapshot
{
    // The native room loader and the layout script that receives the room count.
    static final int SET_ROOM_SCRIPT = 1376;
    static final int INITIALIZE_SCRIPT = 1382;

    private static final int MAX_ROOMS = 38;
    static final List<Integer> THRONE_FLOOR_ROWS = List.of(
        Furniture.Row.POH_THRONE_ROOM_CAGE_1, Furniture.Row.POH_THRONE_ROOM_CAGE_2,
        Furniture.Row.POH_THRONE_ROOM_CAGE_3, Furniture.Row.POH_THRONE_ROOM_CAGE_4,
        Furniture.Row.POH_THRONE_ROOM_CAGE_5);

    private final Map<Integer, ViewerRoom> rooms = new HashMap<>();
    private boolean invalid;

    void addRoom(Object[] arguments)
    {
        if (!hasIntegers(arguments, SET_ROOM_SCRIPT, 7))
        {
            invalid = true;
            return;
        }

        int index = (int) arguments[1];
        int row = (int) arguments[2];
        int first = (int) arguments[4];
        int second = (int) arguments[5];
        int third = (int) arguments[6];
        int level = (first >>> 6) & 3;
        if (index < 1 || index > MAX_ROOMS || row <= 0 || level == 3)
        {
            invalid = true;
            return;
        }

        RoomPosition position = new RoomPosition(first & 7, (first >>> 3) & 7, level - 1);
        int roomType = (first >>> 10) & 31;
        // The floor is the second Throne Room hotspot in the native viewer tooltip.
        int floorOrdinal = ((first >>> 18) & 7) | (((second >>> 2) & 3) << 3) | (((third >>> 3) & 7) << 5);
        if (rooms.putIfAbsent(index, new ViewerRoom(row, roomType, position, floorOrdinal)) != null)
        {
            invalid = true;
        }
    }

    Map<RoomPosition, Integer> finish(Object[] arguments, Map<RoomPosition, Integer> sceneRooms,
        IntUnaryOperator roomType, List<Integer> throneFloorRows)
    {
        try
        {
            if (invalid || !hasIntegers(arguments, INITIALIZE_SCRIPT, 5)
                || !THRONE_FLOOR_ROWS.equals(throneFloorRows))
            {
                return Map.of();
            }
            int count = (int) arguments[1];
            if (count < 1 || count > MAX_ROOMS || rooms.size() != count || sceneRooms.size() != count)
            {
                return Map.of();
            }

            // Align the occupied rooms. The viewer and the scene use different origins.
            int offsetX = sceneRooms.keySet().stream().mapToInt(position -> position.x).min().orElseThrow()
                - rooms.values().stream().mapToInt(room -> room.position.x).min().orElseThrow();
            int offsetY = sceneRooms.keySet().stream().mapToInt(position -> position.y).min().orElseThrow()
                - rooms.values().stream().mapToInt(room -> room.position.y).min().orElseThrow();
            Set<RoomPosition> viewerPositions = new HashSet<>();
            Map<RoomPosition, Integer> throneFloors = new HashMap<>();
            for (Map.Entry<Integer, ViewerRoom> entry : rooms.entrySet())
            {
                ViewerRoom room = entry.getValue();
                RoomPosition position = new RoomPosition(room.position.x + offsetX, room.position.y + offsetY,
                    room.position.floor);
                if (entry.getKey() > count || room.type != roomType.applyAsInt(room.row)
                    || !viewerPositions.add(position)
                    || !Objects.equals(sceneRooms.get(position), room.row))
                {
                    return Map.of();
                }
                if (room.row == PohRoom.Row.POH_DUMMY_THRONEROOM)
                {
                    if (room.floorOrdinal > throneFloorRows.size())
                    {
                        return Map.of();
                    }
                    if (room.floorOrdinal > 0)
                    {
                        throneFloors.put(position, throneFloorRows.get(room.floorOrdinal - 1));
                    }
                }
            }
            return Map.copyOf(throneFloors);
        }
        finally
        {
            clear();
        }
    }

    void clear()
    {
        rooms.clear();
        invalid = false;
    }

    private static boolean hasIntegers(Object[] arguments, int script, int length)
    {
        if (arguments == null || arguments.length != length || !Integer.valueOf(script).equals(arguments[0]))
        {
            return false;
        }
        for (Object argument : arguments)
        {
            if (!(argument instanceof Integer))
            {
                return false;
            }
        }
        return true;
    }

    static final class RoomPosition
    {
        final int x;
        final int y;
        final int floor;

        RoomPosition(int x, int y, int floor)
        {
            this.x = x;
            this.y = y;
            this.floor = floor;
        }

        @Override
        public boolean equals(Object object)
        {
            if (!(object instanceof RoomPosition))
            {
                return false;
            }
            RoomPosition other = (RoomPosition) object;
            return x == other.x && y == other.y && floor == other.floor;
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(x, y, floor);
        }
    }

    private static final class ViewerRoom
    {
        final int row;
        final int type;
        final RoomPosition position;
        final int floorOrdinal;

        ViewerRoom(int row, int type, RoomPosition position, int floorOrdinal)
        {
            this.row = row;
            this.type = type;
            this.position = position;
            this.floorOrdinal = floorOrdinal;
        }
    }
}
