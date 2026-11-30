package com.houseupgrades;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Point;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.DBTableID;
import net.runelite.api.gameval.DBTableID.PohHotspot;
import net.runelite.api.gameval.DBTableID.PohRoom;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarbitID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class HouseScene
{
    private static final Logger LOG = LoggerFactory.getLogger(HouseScene.class);
    private static final int CHUNKS_PER_REGION = Constants.REGION_SIZE / Constants.CHUNK_SIZE;
    private static final int TEMPLATE_ATLAS_HEIGHT = 2 * CHUNKS_PER_REGION;
    private static final int TEMPLATE_BASE_Y = 110 * CHUNKS_PER_REGION;
    private static final int THRONE_FLOOR = PohHotspot.Row.THRONEROOM_CAGE_HOTSPOT;
    private static final Set<Integer> SHARED_THRONE_FLOOR_OBJECTS = Set.of(
        ObjectID.POH_FLOORDECOR_BRIMHAVEN, ObjectID.POH_FLOORDECOR_YANILLE,
        ObjectID.POH_FLOORDECOR_LUMBRIDGE, ObjectID.POH_FLOORDECOR_POLLNIVNEACH,
        ObjectID.POH_FLOORDECOR_RELLEKKA, ObjectID.POH_FLOORDECOR_RIMMINGTON,
        ObjectID.POH_FLOORDECOR_DEATHLY);
    private static final Map<Integer, FurnitureCatalog.Placement> VIEWER_THRONE_FLOOR_PLACEMENTS =
        viewerThroneFloorPlacements();

    // The POH template regions used by RuneLite's Roof Removal plugin.
    private static final Set<Integer> POH_REGIONS = Set.of(7257, 7534, 7535, 7790, 7791, 8046, 8047, 8302, 8303);
    private static final Set<Integer> MULTIPART_SLOTS = Set.of(
        PohHotspot.Row.GARDEN_BENCH_HOTSPOT,
        PohHotspot.Row.DINING_CHAIRS_HOTSPOT,
        PohHotspot.Row.THRONEROOM_CHAIRS_HOTSPOT,
        PohHotspot.Row.DUNGEON_TRAP_HOTSPOT,
        PohHotspot.Row.DUNGEON_DOOR_HOTSPOT
    );

    private final Client client;
    private final Set<TileObject> candidates = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<Integer, Boolean> candidateIds = new HashMap<>();
    private final Set<Integer> transformVarbits = new HashSet<>();
    private final Set<Integer> transformVarps = new HashSet<>();
    private final Map<HouseViewerSnapshot.RoomPosition, Integer> viewerThroneFloors = new HashMap<>();
    private Room[][] roomsByOffset;
    private Scene scene;
    private WorldView worldView;
    private HouseGrid houseGrid;
    private boolean active;
    private long generation;

    @Inject
    HouseScene(Client client)
    {
        this.client = client;
    }

    private static Map<Integer, FurnitureCatalog.Placement> viewerThroneFloorPlacements()
    {
        Map<Integer, FurnitureCatalog.Placement> placements = new HashMap<>();
        for (int row : HouseViewerSnapshot.THRONE_FLOOR_ROWS)
        {
            placements.put(row, new FurnitureCatalog.Placement(THRONE_FLOOR, row, true, false,
                PohRoom.Row.POH_DUMMY_THRONEROOM));
        }
        return Map.copyOf(placements);
    }

    boolean synchronize(FurnitureCatalog catalog)
    {
        if (client.getGameState() != GameState.LOGGED_IN
            || client.getVarbitValue(VarbitID.POH_BUILDING_MODE) != 1)
        {
            return clear();
        }

        WorldView nextView = client.getTopLevelWorldView();
        if (nextView == null || !nextView.isInstance())
        {
            return clear();
        }

        Scene nextScene = nextView.getScene();
        if (nextScene == null)
        {
            return clear();
        }
        if (scene == nextScene && worldView == nextView)
        {
            return false;
        }

        resetTracking();
        generation++;
        worldView = nextView;
        scene = nextScene;
        active = hasHouseTemplate(nextView);
        if (!active)
        {
            return true;
        }

        if (roomsByOffset == null)
        {
            roomsByOffset = readRooms();
        }
        houseGrid = findHouseGrid(nextView.getInstanceTemplateChunks());

        for (Tile[][] plane : scene.getTiles())
        {
            for (Tile[] row : plane)
            {
                for (Tile tile : row)
                {
                    if (tile == null)
                    {
                        continue;
                    }

                    add(catalog, tile.getGroundObject());
                    add(catalog, tile.getWallObject());
                    add(catalog, tile.getDecorativeObject());
                    for (TileObject object : tile.getGameObjects())
                    {
                        add(catalog, object);
                    }
                }
            }
        }
        return true;
    }

    private static boolean hasHouseTemplate(WorldView view)
    {
        int[][][] chunks = view.getInstanceTemplateChunks();
        if (chunks == null)
        {
            return false;
        }
        for (int[][] plane : chunks)
        {
            for (int[] row : plane)
            {
                for (int chunk : row)
                {
                    if (isHouseChunk(chunk))
                    {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isHouseChunk(int packedChunk)
    {
        if (packedChunk == -1)
        {
            return false;
        }
        // Instance template coordinates are stored in 8-tile chunks.
        int regionId = ((templateChunkX(packedChunk) >> 3) << 8) | (templateChunkY(packedChunk) >> 3);
        return POH_REGIONS.contains(regionId);
    }

    boolean add(FurnitureCatalog catalog, TileObject object)
    {
        if (!active || object == null || object.getWorldView() != worldView)
        {
            return false;
        }
        LocalPoint position = anchor(object);
        int plane = object.getPlane();
        int roomChunk = templateChunkAt(position, plane);
        if (!isHouseChunk(roomChunk))
        {
            return false;
        }
        boolean invalidated = invalidateViewerFloor(position, plane, roomChunk);
        boolean added = candidateIds.computeIfAbsent(object.getId(), id -> isCandidate(catalog, id))
            && candidates.add(object);
        return invalidated || added;
    }

    private int templateChunkAt(LocalPoint position, int plane)
    {
        if (position == null)
        {
            return -1;
        }

        int chunkX = position.getSceneX() >> 3;
        int chunkY = position.getSceneY() >> 3;
        int[][][] chunks = worldView.getInstanceTemplateChunks();
        if (chunks == null || plane < 0 || plane >= chunks.length
            || chunkX < 0 || chunkX >= chunks[plane].length
            || chunkY < 0 || chunkY >= chunks[plane][chunkX].length)
        {
            return -1;
        }
        return chunks[plane][chunkX][chunkY];
    }

    private static int templateChunkX(int packedChunk)
    {
        return (packedChunk >> 14) & 0x3ff;
    }

    private static int templateChunkY(int packedChunk)
    {
        return (packedChunk >> 3) & 0x7ff;
    }

    private Room[][] readRooms()
    {
        Room[][] rooms = new Room[CHUNKS_PER_REGION][TEMPLATE_ATLAS_HEIGHT];
        List<Integer> roomRows;
        try
        {
            roomRows = client.getDBTableRows(DBTableID.PohRoom.ID);
        }
        catch (RuntimeException error)
        {
            LOG.warn("Could not read POH room template offsets", error);
            return rooms;
        }
        if (roomRows == null)
        {
            return rooms;
        }

        for (int room : roomRows)
        {
            if (room == DBTableID.PohRoom.Row.POH_DUMMY_NULL)
            {
                continue;
            }
            try
            {
                Object[] x = client.getDBTableField(room, DBTableID.PohRoom.COL_SOURCE_OFFSET, 0);
                Object[] y = client.getDBTableField(room, DBTableID.PohRoom.COL_SOURCE_OFFSET, 1);
                if (x.length > 0 && y.length > 0 && x[0] instanceof Integer && y[0] instanceof Integer)
                {
                    int offsetX = (int) x[0];
                    int offsetY = (int) y[0];
                    if (offsetX < 0 || offsetX >= Constants.REGION_SIZE
                        || offsetY < 0 || offsetY >= TEMPLATE_ATLAS_HEIGHT * Constants.CHUNK_SIZE
                        || offsetX % Constants.CHUNK_SIZE != 0 || offsetY % Constants.CHUNK_SIZE != 0)
                    {
                        continue;
                    }
                    Object[] names = client.getDBTableField(room, PohRoom.COL_NAME, 0);
                    String name = names.length > 0 && names[0] instanceof String ? ((String) names[0]).strip() : "";
                    rooms[offsetX / Constants.CHUNK_SIZE][offsetY / Constants.CHUNK_SIZE] =
                        new Room(room, name, readSingleHotspots(room));
                }
            }
            catch (RuntimeException error)
            {
                LOG.debug("Could not read POH template offset for room {}", room, error);
            }
        }
        return rooms;
    }

    private Set<Integer> readSingleHotspots(int room)
    {
        Object[] hotspots;
        try
        {
            hotspots = client.getDBTableField(room, PohRoom.COL_HOTSPOT, 0);
        }
        catch (RuntimeException error)
        {
            LOG.debug("Could not read POH hotspots for room {}", room, error);
            return Set.of();
        }
        if (hotspots == null)
        {
            return Set.of();
        }

        Set<Integer> singles = new HashSet<>();
        Set<Integer> repeats = new HashSet<>();
        for (Object hotspot : hotspots)
        {
            if (hotspot instanceof Integer && !singles.add((Integer) hotspot))
            {
                repeats.add((Integer) hotspot);
            }
        }
        singles.removeAll(repeats);
        return singles;
    }

    private Room roomAt(int chunk)
    {
        if (chunk == -1)
        {
            return null;
        }

        // Each POH style uses the same room offsets in a 64x128 template atlas.
        // Style changes the source region column or source plane.
        int chunkX = templateChunkX(chunk);
        int chunkY = templateChunkY(chunk);
        if (chunkX < 29 * CHUNKS_PER_REGION || chunkX >= 33 * CHUNKS_PER_REGION
            || chunkY < TEMPLATE_BASE_Y || chunkY >= TEMPLATE_BASE_Y + TEMPLATE_ATLAS_HEIGHT)
        {
            return null;
        }
        return roomsByOffset[chunkX % CHUNKS_PER_REGION][chunkY - TEMPLATE_BASE_Y];
    }

    private HouseGrid findHouseGrid(int[][][] chunks)
    {
        if (chunks == null)
        {
            return null;
        }

        // An entrance garden lives on the ground floor. A dungeon can shift
        // the ground and upstairs to different scene planes in a new instance.
        HouseGrid grid = null;
        for (int plane = 0; plane < chunks.length; plane++)
        {
            int originX = Integer.MAX_VALUE;
            int originY = Integer.MAX_VALUE;
            boolean hasGarden = false;
            for (int x = 0; x < chunks[plane].length; x++)
            {
                for (int y = 0; y < chunks[plane][x].length; y++)
                {
                    int chunk = chunks[plane][x][y];
                    if (!isHouseChunk(chunk))
                    {
                        continue;
                    }

                    // Include the template yard when establishing the house
                    // origin so empty rooms do not shift existing slot keys.
                    originX = Math.min(originX, x);
                    originY = Math.min(originY, y);
                    Room room = roomAt(chunk);
                    hasGarden |= room != null && (room.id == PohRoom.Row.POH_DUMMY_GARDEN
                        || room.id == PohRoom.Row.POH_DUMMY_FORMAL_GARDEN);
                }
            }
            if (hasGarden)
            {
                if (grid != null)
                {
                    return null;
                }
                grid = new HouseGrid(originX, originY, plane);
            }
        }
        return grid;
    }

    private boolean isCandidate(FurnitureCatalog catalog, int id)
    {
        if (SHARED_THRONE_FLOOR_OBJECTS.contains(id) || !catalog.matches(id).isEmpty())
        {
            return true;
        }

        ObjectComposition definition = client.getObjectDefinition(id);
        int[] transforms = definition == null ? null : definition.getImpostorIds();
        if (transforms != null)
        {
            for (int transformedId : transforms)
            {
                if (!catalog.matches(transformedId).isEmpty())
                {
                    return true;
                }
            }
        }
        return false;
    }

    boolean remove(TileObject object)
    {
        boolean removed = candidates.remove(object);
        if (viewerThroneFloors.isEmpty() || object == null || object.getWorldView() != worldView)
        {
            return removed;
        }
        LocalPoint position = anchor(object);
        int plane = object.getPlane();
        return invalidateViewerFloor(position, plane, templateChunkAt(position, plane)) || removed;
    }

    boolean clear()
    {
        if (scene == null)
        {
            return false;
        }
        resetTracking();
        generation++;
        return true;
    }

    boolean isActive()
    {
        return active;
    }

    long generation()
    {
        return generation;
    }

    Map<HouseViewerSnapshot.RoomPosition, Integer> viewerRoomLayout()
    {
        if (!hasCurrentViewerScene())
        {
            return Map.of();
        }
        int[][][] chunks = worldView.getInstanceTemplateChunks();
        if (chunks == null)
        {
            return Map.of();
        }
        Map<HouseViewerSnapshot.RoomPosition, Integer> layout = new HashMap<>();
        for (int plane = 0; plane < chunks.length; plane++)
        {
            for (int x = 0; x < chunks[plane].length; x++)
            {
                for (int y = 0; y < chunks[plane][x].length; y++)
                {
                    Room room = roomAt(chunks[plane][x][y]);
                    if (room != null)
                    {
                        layout.put(new HouseViewerSnapshot.RoomPosition(x, y, plane - houseGrid.groundPlane),
                            room.id);
                    }
                }
            }
        }
        return layout;
    }

    boolean setViewerThroneFloors(Map<HouseViewerSnapshot.RoomPosition, Integer> floors)
    {
        Map<HouseViewerSnapshot.RoomPosition, Integer> current = hasCurrentViewerScene() ? floors : Map.of();
        if (viewerThroneFloors.equals(current))
        {
            return false;
        }
        viewerThroneFloors.clear();
        viewerThroneFloors.putAll(current);
        return true;
    }

    private boolean hasCurrentViewerScene()
    {
        return active && houseGrid != null
            && client.getGameState() == GameState.LOGGED_IN
            && client.getVarbitValue(VarbitID.POH_BUILDING_MODE) == 1
            && client.getTopLevelWorldView() == worldView && worldView.getScene() == scene;
    }

    private boolean invalidateViewerFloor(LocalPoint position, int plane, int roomChunk)
    {
        return !viewerThroneFloors.isEmpty()
            && viewerThroneFloors.remove(sharedThroneFloorPosition(position, plane, roomAt(roomChunk))) != null;
    }

    private HouseViewerSnapshot.RoomPosition sharedThroneFloorPosition(LocalPoint position, int plane, Room room)
    {
        if (position == null || houseGrid == null || room == null || room.id != PohRoom.Row.POH_DUMMY_THRONEROOM)
        {
            return null;
        }
        int x = position.getSceneX();
        int y = position.getSceneY();
        int tileX = x & 7;
        int tileY = y & 7;
        // The central 2-by-2 floor uses the same four tiles in every rotation.
        return tileX >= 3 && tileX <= 4 && tileY >= 3 && tileY <= 4
            ? new HouseViewerSnapshot.RoomPosition(x >> 3, y >> 3, plane - houseGrid.groundPlane) : null;
    }

    boolean usesTransformVariable(int varbitId, int varpId)
    {
        return transformVarbits.contains(varbitId) || transformVarps.contains(varpId);
    }

    private void resetTracking()
    {
        active = false;
        scene = null;
        worldView = null;
        houseGrid = null;
        candidates.clear();
        candidateIds.clear();
        transformVarbits.clear();
        transformVarps.clear();
        viewerThroneFloors.clear();
    }

    List<FurniturePlacement> placements(FurnitureCatalog catalog)
    {
        transformVarbits.clear();
        transformVarps.clear();
        Map<Integer, List<FurnitureCatalog.Placement>> matchesById = new HashMap<>();
        Map<String, FurniturePlacement> placements = new HashMap<>();
        Map<String, FurniturePlacement> viewerPlacements = new HashMap<>();
        Set<String> conflictingSlots = new HashSet<>();
        for (TileObject object : candidates)
        {
            LocalPoint position = anchor(object);
            if (position == null)
            {
                continue;
            }
            int plane = object.getPlane();
            int roomChunk = templateChunkAt(position, plane);
            Room room = roomAt(roomChunk);
            if (SHARED_THRONE_FLOOR_OBJECTS.contains(object.getId()))
            {
                HouseViewerSnapshot.RoomPosition floor = sharedThroneFloorPosition(position, plane, room);
                Integer row = floor == null ? null : viewerThroneFloors.get(floor);
                FurnitureCatalog.Placement match = row == null ? null : VIEWER_THRONE_FLOOR_PLACEMENTS.get(row);
                if (match != null)
                {
                    String id = exclusionId(object, position, room, roomChunk, THRONE_FLOOR, true, 0);
                    FurniturePlacement placement = viewerPlacements.computeIfAbsent(id, key ->
                        new FurniturePlacement(key, key, room, houseGrid, position, plane, 0, match));
                    placement.add(object, match);
                }
                continue;
            }

            List<FurnitureCatalog.Placement> matches = matchesById.computeIfAbsent(object.getId(),
                id -> activeMatches(catalog, id));
            WorldPoint template = matches.size() > 1 ? WorldPoint.fromLocalInstance(scene, position, plane) : null;
            FurnitureCatalog.Placement match = chooseMatch(matches, room == null ? 0 : room.id, template);
            if (match == null)
            {
                continue;
            }

            int hotspot = match.hotspotId;
            boolean singleHotspot = room != null && room.singleHotspots.contains(hotspot);
            int part = 0;
            if (!singleHotspot && MULTIPART_SLOTS.contains(hotspot))
            {
                if (template == null)
                {
                    template = WorldPoint.fromLocalInstance(scene, position, plane);
                }
                part = multipartSlot(hotspot, template);
            }
            boolean groupByRoom = match.groupByRoom || singleHotspot || hotspot == THRONE_FLOOR;
            String exclusionId = exclusionId(object, position, room, roomChunk, hotspot, groupByRoom, part);
            String id = exclusionId != null ? exclusionId
                : placementId(plane, position.getSceneX(), position.getSceneY(), hotspot, groupByRoom, part);
            if (conflictingSlots.contains(id))
            {
                continue;
            }

            FurniturePlacement placement = placements.get(id);
            if (placement != null && placement.furniture.rowId != match.rowId)
            {
                if (match.rowId == 0)
                {
                    // An old ghost can remain briefly when a piece has just been built.
                    continue;
                }
                if (placement.furniture.rowId != 0)
                {
                    // Two installed objects at one slot make its current tier ambiguous.
                    placements.remove(id);
                    conflictingSlots.add(id);
                    continue;
                }
                placement = null;
            }
            if (placement == null)
            {
                placement = new FurniturePlacement(id, exclusionId, room, houseGrid, position, plane, part, match);
                placements.put(id, placement);
            }
            placement.add(object, match);
            int oldHotspot = legacyHotspot(hotspot);
            boolean oldFlowerMapping = oldHotspot != hotspot && (match.rowId == 0
                || matches.stream().anyMatch(candidate -> candidate.hotspotId == oldHotspot
                    && candidate.rowId == match.rowId && candidate.roomId == match.roomId));
            if (oldFlowerMapping || part > 0 && hotspot != PohHotspot.Row.GARDEN_BENCH_HOTSPOT)
            {
                int legacyHotspot = oldFlowerMapping ? oldHotspot : hotspot;
                boolean oldRoomScope = oldFlowerMapping && room != null && room.singleHotspots.contains(legacyHotspot);
                String legacyId = exclusionId(object, position, room, roomChunk, legacyHotspot, oldRoomScope, 0);
                if (legacyId != null && !legacyId.equals(exclusionId))
                {
                    placement.legacyExclusionIds.add(legacyId);
                }
            }
        }

        // Native placements take priority, including an empty floor or two conflicting native objects.
        for (Map.Entry<String, FurniturePlacement> entry : viewerPlacements.entrySet())
        {
            if (!conflictingSlots.contains(entry.getKey()))
            {
                placements.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
        return new ArrayList<>(placements.values());
    }

    private LocalPoint anchor(TileObject object)
    {
        if (object instanceof GameObject)
        {
            Point corner = ((GameObject) object).getSceneMinLocation();
            if (corner != null)
            {
                return LocalPoint.fromScene(corner.getX(), corner.getY(), worldView);
            }
        }
        return object.getLocalLocation();
    }

    static int benchSlot(WorldPoint template)
    {
        int x = template.getX() & 7;
        int y = template.getY() & 7;
        // Both halves of each Superior Garden bench share native hotspot 6138.
        if (x == 0 && (y == 1 || y == 2))
        {
            return 1;
        }
        if (y == 0 && (x == 1 || x == 2))
        {
            return 2;
        }
        return 0;
    }

    static int multipartSlot(int hotspot, WorldPoint template)
    {
        switch (hotspot)
        {
            case PohHotspot.Row.GARDEN_BENCH_HOTSPOT:
                return benchSlot(template);
            case PohHotspot.Row.THRONEROOM_CHAIRS_HOTSPOT:
                return (template.getX() & 7) < 4 ? 1 : 2;
            // The dining benches and the dungeon traps and doors have separate north and south slots.
            case PohHotspot.Row.DINING_CHAIRS_HOTSPOT:
            case PohHotspot.Row.DUNGEON_TRAP_HOTSPOT:
            case PohHotspot.Row.DUNGEON_DOOR_HOTSPOT:
                return (template.getY() & 7) >= 4 ? 1 : 2;
            default:
                return 0;
        }
    }

    private static int legacyHotspot(int hotspot)
    {
        if (hotspot == PohHotspot.Row.FLOWER_1_HOTSPOT)
        {
            return PohHotspot.Row.FLOWER_1_NOEXTRAS_HOTSPOT;
        }
        if (hotspot == PohHotspot.Row.FLOWER_2_HOTSPOT)
        {
            return PohHotspot.Row.FLOWER_2_NOEXTRAS_HOTSPOT;
        }
        return hotspot;
    }

    static String placementId(int plane, int x, int y, int hotspot, boolean groupByRoom, int part)
    {
        if (groupByRoom || part > 0)
        {
            return "room:" + plane + ":" + (x >> 3) + ":" + (y >> 3) + ":" + hotspot + ":" + part;
        }
        return "tile:" + plane + ":" + x + ":" + y + ":" + hotspot;
    }

    private String exclusionId(TileObject object, LocalPoint anchor, Room room, int chunk,
        int hotspot, boolean groupByRoom, int part)
    {
        if (houseGrid == null || room == null)
        {
            return null;
        }
        int x = (anchor.getSceneX() >> 3) - houseGrid.originX;
        int y = (anchor.getSceneY() >> 3) - houseGrid.originY;
        int layer = object.getPlane() - houseGrid.groundPlane;
        String roomSlot = "slot1:" + layer + ":" + x + ":" + y + ":" + room.id + ":" + hotspot;
        if (part > 0)
        {
            return roomSlot + ":part:" + part;
        }
        if (groupByRoom)
        {
            return roomSlot;
        }

        // Repeated hotspots use the corner of the unrotated template footprint.
        Point max = object instanceof GameObject ? ((GameObject) object).getSceneMaxLocation() : null;
        Point slot = templateSlot(anchor.getSceneX(), anchor.getSceneY(),
            max == null ? anchor.getSceneX() : max.getX(),
            max == null ? anchor.getSceneY() : max.getY(), (chunk >> 1) & 3);
        return slot == null ? null : roomSlot + ":tile:" + slot.getX() + ":" + slot.getY();
    }

    private static Point templateSlot(int minX, int minY, int maxX, int maxY, int rotation)
    {
        int x = minX & 7;
        int y = minY & 7;
        int right = x + maxX - minX;
        int top = y + maxY - minY;
        if (right < x || right > 7 || top < y || top > 7)
        {
            return null;
        }
        switch (rotation)
        {
            case 1:
                return new Point(7 - top, x);
            case 2:
                return new Point(7 - right, 7 - top);
            case 3:
                return new Point(y, 7 - right);
            default:
                return new Point(x, y);
        }
    }

    private static String location(Room room, int plane, int hotspot, int part)
    {
        String floor;
        switch (plane)
        {
            case 0:
                floor = "Dungeon";
                break;
            case 1:
                floor = "Ground floor";
                break;
            case 2:
                floor = "Upstairs";
                break;
            default:
                floor = "Floor " + plane;
        }
        String location = room == null || room.name.isEmpty() ? floor : room.name + " · " + floor;
        if (part == 0)
        {
            return location;
        }
        String kind;
        switch (hotspot)
        {
            case PohHotspot.Row.DUNGEON_DOOR_HOTSPOT:
                kind = "Door";
                break;
            case PohHotspot.Row.DUNGEON_TRAP_HOTSPOT:
                kind = "Trap";
                break;
            case PohHotspot.Row.GARDEN_BENCH_HOTSPOT:
                kind = "Bench";
                break;
            default:
                kind = "Seat";
        }
        return location + " · " + kind + " " + part;
    }

    static FurnitureCatalog.Placement chooseMatch(List<FurnitureCatalog.Placement> matches, int room, WorldPoint template)
    {
        FurnitureCatalog.Placement wildcard = null;
        List<FurnitureCatalog.Placement> exact = new ArrayList<>();
        boolean ambiguousWildcard = false;
        for (FurnitureCatalog.Placement match : matches)
        {
            if (match.roomId == 0)
            {
                ambiguousWildcard |= wildcard != null;
                wildcard = match;
            }
            else if (match.roomId == room)
            {
                exact.add(match);
            }
        }
        if (exact.size() == 1)
        {
            return exact.get(0);
        }
        if (!exact.isEmpty())
        {
            return chooseGardenSlot(exact, room, template);
        }
        return ambiguousWildcard ? null : wildcard;
    }

    private static FurnitureCatalog.Placement chooseGardenSlot(List<FurnitureCatalog.Placement> matches,
        int room, WorldPoint template)
    {
        if (room != PohRoom.Row.POH_DUMMY_GARDEN && room != PohRoom.Row.POH_DUMMY_FORMAL_GARDEN)
        {
            return null;
        }

        // These aliases share the furniture row but occupy different slots of the same room.
        Map<Integer, FurnitureCatalog.Placement> slots = new HashMap<>();
        int row = matches.get(0).rowId;
        for (FurnitureCatalog.Placement match : matches)
        {
            if (match.rowId != row || slots.put(match.hotspotId, match) != null)
            {
                return null;
            }
        }

        if (room == PohRoom.Row.POH_DUMMY_FORMAL_GARDEN)
        {
            // The ordinary plant meshes are reused by both varieties. Resolve
            // the physical native hotspot from the unrotated template anchor.
            int x = template == null ? -1 : template.getX() & 7;
            int y = template == null ? -1 : template.getY() & 7;
            if (slots.keySet().equals(Set.of(PohHotspot.Row.FLOWER_1_HOTSPOT,
                PohHotspot.Row.FLOWER_1_NOEXTRAS_HOTSPOT)))
            {
                boolean allowsExtras = (x == 1 && y == 6) || (x == 6 && y == 1);
                return slots.get(allowsExtras ? PohHotspot.Row.FLOWER_1_HOTSPOT : PohHotspot.Row.FLOWER_1_NOEXTRAS_HOTSPOT);
            }
            if (slots.keySet().equals(Set.of(PohHotspot.Row.FLOWER_2_HOTSPOT,
                PohHotspot.Row.FLOWER_2_NOEXTRAS_HOTSPOT)))
            {
                boolean allowsExtras = (x == 1 && y == 1) || (x == 6 && y == 6);
                return slots.get(allowsExtras ? PohHotspot.Row.FLOWER_2_HOTSPOT : PohHotspot.Row.FLOWER_2_NOEXTRAS_HOTSPOT);
            }
        }

        if (template == null)
        {
            return null;
        }

        // Template coordinates preserve the hotspots' layout across room rotations.
        int x = template.getX() & 7;
        int y = template.getY() & 7;
        if (room == PohRoom.Row.POH_DUMMY_GARDEN)
        {
            // The two large plant hotspots sit at the south corners, at (6,0) and (0,0).
            if (y < 3)
            {
                return slots.get(x < 4 ? PohHotspot.Row.PLANT_BIG_2_HOTSPOT : PohHotspot.Row.PLANT_BIG_1_HOTSPOT);
            }
            // The centrepiece hotspot starts at (3,3).
            if (x >= 3 && x <= 4 && y <= 4)
            {
                return slots.get(PohHotspot.Row.GARDEN_CENTERPIECE_HOTSPOT);
            }
            return null;
        }

        // The formal garden's two flower types occupy opposite pairs of quadrants.
        boolean flowerOne = (x < 4) != (y < 4);
        return slots.get(flowerOne ? PohHotspot.Row.FLOWER_1_HOTSPOT : PohHotspot.Row.FLOWER_2_HOTSPOT);
    }

    private List<FurnitureCatalog.Placement> activeMatches(FurnitureCatalog catalog, int id)
    {
        ObjectComposition definition = client.getObjectDefinition(id);
        if (definition != null && definition.getImpostorIds() != null)
        {
            int varbitId = definition.getVarbitId();
            int varpId = definition.getVarPlayerId();
            if (varbitId >= 0)
            {
                transformVarbits.add(varbitId);
            }
            else if (varpId >= 0)
            {
                transformVarps.add(varpId);
            }
            ObjectComposition active = definition.getImpostor();
            if (active == null)
            {
                return List.of();
            }

            List<FurnitureCatalog.Placement> matches = catalog.matches(active.getId());
            if (!matches.isEmpty())
            {
                return matches;
            }
        }
        return catalog.matches(id);
    }

    private static final class HouseGrid
    {
        private final int originX;
        private final int originY;
        private final int groundPlane;

        private HouseGrid(int originX, int originY, int groundPlane)
        {
            this.originX = originX;
            this.originY = originY;
            this.groundPlane = groundPlane;
        }
    }

    private static final class Room
    {
        private final int id;
        private final String name;
        private final Set<Integer> singleHotspots;

        private Room(int id, String name, Set<Integer> singleHotspots)
        {
            this.id = id;
            this.name = name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
            this.singleHotspots = Set.copyOf(singleHotspots);
        }
    }

    static final class FurniturePlacement
    {
        final String id;
        final String exclusionId;
        final String location;
        final String roomId;
        final String roomName;
        final int roomFloor;
        final int roomX;
        final int roomY;
        final Set<String> legacyExclusionIds = new HashSet<>();
        FurnitureCatalog.Placement furniture;
        final List<TileObject> objects = new ArrayList<>();

        private FurniturePlacement(String id, String exclusionId, Room room, HouseGrid grid, LocalPoint position,
            int plane, int part, FurnitureCatalog.Placement furniture)
        {
            this.id = id;
            this.exclusionId = exclusionId;
            this.furniture = furniture;

            roomX = (position.getSceneX() >> 3) - (grid == null ? 0 : grid.originX);
            roomY = (position.getSceneY() >> 3) - (grid == null ? 0 : grid.originY);
            roomFloor = plane - (grid == null ? 1 : grid.groundPlane);
            roomId = (grid == null ? "scene-room:" : "house-room:") + roomFloor + ":" + roomX + ":" + roomY;
            roomName = room == null || room.name.isEmpty() ? "Room" : room.name;
            location = location(room, roomFloor + 1, furniture.hotspotId, part);
        }

        private void add(TileObject object, FurnitureCatalog.Placement match)
        {
            if (match.removeDecoration)
            {
                furniture = match;
            }
            objects.add(object);
        }
    }
}
