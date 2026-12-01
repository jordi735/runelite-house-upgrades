package com.houseupgrades;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.GroundObject;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Point;
import net.runelite.api.Scene;
import net.runelite.api.ScriptEvent;
import net.runelite.api.Skill;
import net.runelite.api.Tile;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WorldChanged;
import net.runelite.api.gameval.DBTableID.Furniture;
import net.runelite.api.gameval.DBTableID.PohHotspot;
import net.runelite.api.gameval.DBTableID.PohRoom;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.ColorUtil;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class HouseSlotTest
{
    private static final int GARDEN = PohRoom.Row.POH_DUMMY_GARDEN;
    private static final int PARLOUR = PohRoom.Row.POH_DUMMY_PARLOUR;
    private static final int THRONE_ROOM = PohRoom.Row.POH_DUMMY_THRONEROOM;
    private static final int THRONE_FLOOR = PohHotspot.Row.THRONEROOM_CAGE_HOTSPOT;
    private static final int FLOOR_DECORATION = Furniture.Row.POH_THRONE_ROOM_CAGE_1;
    private static final int CENTRAL_TRAPDOOR = Furniture.Row.POH_THRONE_ROOM_CAGE_3;

    @Test
    public void aSlotSurvivesSceneTranslationFloorReindexingRotationAndNewTier()
    {
        AtomicReference<WorldView> loaded = new AtomicReference<>();
        HouseScene house = new HouseScene(client(loaded));
        FurnitureCatalog catalog = FurnitureCatalog.load();

        TestScene first = new TestScene(0, 2, 3);
        first.parlour(0, 1, 1, 0, 6752, 2, 1, 4, 2);
        loaded.set(first.view);
        assertTrue(house.synchronize(catalog));
        HouseScene.FurniturePlacement original = onlyPlacement(house, catalog);
        assertNotNull(original.slotId);

        // A quarter-turned copy keeps the template slot at (2, 1). The new
        // tier covers a smaller footprint and the ground plane moved up.
        TestScene second = new TestScene(1, 5, 6);
        second.parlour(1, 1, 1, 1, 6758, 1, 4, 2, 5);
        loaded.set(second.view);
        assertTrue(house.synchronize(catalog));
        HouseScene.FurniturePlacement reloaded = onlyPlacement(house, catalog);
        assertEquals(original.id, reloaded.id);
        assertEquals(original.slotId, reloaded.slotId);
        assertEquals(original.roomId, reloaded.roomId);
        assertEquals("Parlour", reloaded.roomName);
        assertEquals(0, reloaded.roomFloor);
        assertEquals(1, reloaded.roomX);
        assertEquals(1, reloaded.roomY);
    }

    @Test
    public void anEmptyHotspotAndAnInstalledPieceShareOnePhysicalSlot()
    {
        AtomicReference<WorldView> loaded = new AtomicReference<>();
        HouseScene house = new HouseScene(client(loaded));
        FurnitureCatalog catalog = FurnitureCatalog.load();

        TestScene empty = new TestScene(0, 2, 3);
        empty.parlour(0, 1, 1, 0, 4515, 2, 1, 2, 1);
        loaded.set(empty.view);
        assertTrue(house.synchronize(catalog));
        HouseScene.FurniturePlacement plan = onlyPlacement(house, catalog);
        assertEquals(0, plan.furniture.rowId);
        assertEquals("Chair space", plan.furniture.emptyName);

        TestScene built = new TestScene(1, 5, 6);
        built.parlour(1, 1, 1, 1, 4515, 1, 5, 1, 5);
        built.parlour(1, 1, 1, 1, 6758, 1, 4, 2, 5);
        loaded.set(built.view);
        assertTrue(house.synchronize(catalog));
        HouseScene.FurniturePlacement installed = onlyPlacement(house, catalog);
        assertTrue(installed.furniture.rowId > 0);
        assertEquals(plan.id, installed.id);
        assertEquals(plan.slotId, installed.slotId);
    }

    @Test
    public void distinctFloorsRoomsHotspotsAndRepeatedSlotsDoNotCollide()
    {
        AtomicReference<WorldView> loaded = new AtomicReference<>();
        HouseScene house = new HouseScene(client(loaded));
        FurnitureCatalog catalog = FurnitureCatalog.load();
        TestScene scene = new TestScene(1, 2, 3);
        scene.parlour(1, 1, 1, 0, 6752, 2, 1, 2, 1);
        scene.parlour(1, 1, 1, 0, 6752, 4, 1, 4, 1);
        scene.parlour(1, 2, 1, 0, 6752, 2, 1, 2, 1);
        scene.parlour(2, 1, 1, 0, 6752, 2, 1, 2, 1);
        scene.parlour(1, 1, 1, 0, 6759, 2, 1, 2, 1);
        scene.parlour(1, 1, 1, 0, 6760, 2, 2, 2, 2);
        loaded.set(scene.view);
        house.synchronize(catalog);

        List<HouseScene.FurniturePlacement> placements = house.placements(catalog);
        assertEquals(5, placements.size());
        assertTrue(placements.stream().allMatch(placement -> placement.slotId != null));
        assertEquals(5, placements.stream().map(placement -> placement.slotId).distinct().count());
        assertEquals(3, placements.stream().map(placement -> placement.roomId).distinct().count());
        assertEquals(3, placements.stream().filter(placement -> placement.roomFloor == 0
            && placement.roomX == 1 && placement.roomY == 1).count());
        assertEquals(1, placements.stream().filter(placement -> placement.roomFloor == 1).count());
        assertEquals(2, placements.stream().filter(placement -> placement.furniture.hotspotId == 6031)
            .findFirst().orElseThrow().objects.size());
    }

    @Test
    public void sharedThroneFloorObjectsUseViewerRowsOnlyInTheFourCenterTiles()
    {
        AtomicReference<WorldView> loaded = new AtomicReference<>();
        HouseScene house = new HouseScene(client(loaded));
        FurnitureCatalog catalog = FurnitureCatalog.load();
        TestScene scene = new TestScene(1, 2, 3);
        scene.throneFloor(1, 1, 1, 3, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3);
        scene.throneFloor(1, 1, 1, 3, ObjectID.POH_FLOORDECOR_RIMMINGTON, 4, 4);
        scene.throneFloor(1, 1, 1, 3, ObjectID.POH_FLOORDECOR_RIMMINGTON, 2, 3);
        scene.throneFloor(2, 1, 1, 0, ObjectID.POH_FLOORDECOR_DEATHLY, 3, 4);
        scene.parlour(1, 2, 1, 0, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3, 3, 3);
        loaded.set(scene.view);
        house.synchronize(catalog);
        assertTrue(house.placements(catalog).isEmpty());

        HouseViewerSnapshot.RoomPosition ground = new HouseViewerSnapshot.RoomPosition(3, 4, 0);
        HouseViewerSnapshot.RoomPosition upstairs = new HouseViewerSnapshot.RoomPosition(3, 4, 1);
        HouseViewerSnapshot.RoomPosition parlour = new HouseViewerSnapshot.RoomPosition(4, 4, 0);
        HouseViewerSnapshot.RoomPosition garden = new HouseViewerSnapshot.RoomPosition(3, 3, 0);
        assertEquals(Map.of(ground, THRONE_ROOM, upstairs, THRONE_ROOM, parlour, PARLOUR, garden, GARDEN),
            house.viewerRoomLayout());
        Map<HouseViewerSnapshot.RoomPosition, Integer> floors = Map.of(ground, FLOOR_DECORATION,
            upstairs, CENTRAL_TRAPDOOR, parlour, FLOOR_DECORATION);
        assertTrue(house.setViewerThroneFloors(floors));
        assertFalse(house.setViewerThroneFloors(floors));

        List<HouseScene.FurniturePlacement> placements = house.placements(catalog);
        assertEquals(2, placements.size());
        assertTrue(placements.stream().allMatch(placement -> placement.furniture.hotspotId == THRONE_FLOOR));
        assertEquals(2, placements.stream().filter(placement -> placement.roomFloor == 0
            && placement.furniture.rowId == FLOOR_DECORATION).findFirst().orElseThrow().objects.size());
        assertEquals(1, placements.stream().filter(placement -> placement.roomFloor == 1
            && placement.furniture.rowId == CENTRAL_TRAPDOOR).findFirst().orElseThrow().objects.size());
        assertSame(placements.stream().filter(placement -> placement.roomFloor == 0).findFirst().orElseThrow().furniture,
            house.placements(catalog).stream().filter(placement -> placement.roomFloor == 0).findFirst().orElseThrow().furniture);
    }

    @Test
    public void anEmptyFloorOrRecognizedCageTakesPriorityOverTheViewerFallback()
    {
        AtomicReference<WorldView> loaded = new AtomicReference<>();
        HouseScene house = new HouseScene(client(loaded));
        FurnitureCatalog catalog = FurnitureCatalog.load();
        TestScene scene = new TestScene(1, 2, 3);
        scene.throneFloor(1, 1, 1, 0, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3);
        scene.throneFloor(1, 1, 1, 0, ObjectID.POH_THRONE_ROOM_3_RIMMINGTON, 4, 4);
        scene.throneFloor(1, 2, 1, 0, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3);
        scene.throneFloor(1, 2, 1, 0, ObjectID.POH_CAGE_THRONEROOM, 4, 4);
        loaded.set(scene.view);
        house.synchronize(catalog);
        house.setViewerThroneFloors(Map.of(new HouseViewerSnapshot.RoomPosition(3, 4, 0), CENTRAL_TRAPDOOR,
            new HouseViewerSnapshot.RoomPosition(4, 4, 0), FLOOR_DECORATION));

        List<HouseScene.FurniturePlacement> placements = house.placements(catalog);
        assertEquals(2, placements.size());
        assertTrue(placements.stream().allMatch(placement -> placement.objects.size() == 1));
        assertEquals(0, placements.stream().filter(placement -> placement.roomX == 1)
            .findFirst().orElseThrow().furniture.rowId);
        assertEquals(Furniture.Row.POH_THRONE_ROOM_CAGE_2, placements.stream().filter(placement -> placement.roomX == 2)
            .findFirst().orElseThrow().furniture.rowId);
    }

    @Test
    public void centerTileChangesInvalidateOnlyTheAffectedViewerFloorAndSceneReloadClearsTheRest()
    {
        AtomicReference<WorldView> loaded = new AtomicReference<>();
        HouseScene house = new HouseScene(client(loaded));
        FurnitureCatalog catalog = FurnitureCatalog.load();
        TestScene scene = new TestScene(1, 2, 3);
        scene.throneFloor(1, 1, 1, 0, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3);
        scene.throneFloor(1, 2, 1, 0, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3);
        loaded.set(scene.view);
        house.synchronize(catalog);
        Map<HouseViewerSnapshot.RoomPosition, Integer> floors = Map.of(
            new HouseViewerSnapshot.RoomPosition(3, 4, 0), FLOOR_DECORATION,
            new HouseViewerSnapshot.RoomPosition(4, 4, 0), CENTRAL_TRAPDOOR);
        house.setViewerThroneFloors(floors);

        GroundObject offCenter = scene.throneFloor(1, 1, 1, 0, ObjectID.POH_FLOORDECOR_DEADMAN, 2, 3);
        assertFalse(house.add(catalog, offCenter));
        assertEquals(2, house.placements(catalog).size());
        GroundObject changed = scene.throneFloor(1, 1, 1, 0, ObjectID.POH_FLOORDECOR_DEADMAN, 4, 4);
        assertTrue(house.add(catalog, changed));
        assertEquals(CENTRAL_TRAPDOOR, onlyPlacement(house, catalog).furniture.rowId);
        house.setViewerThroneFloors(floors);
        assertTrue(house.remove(changed));
        assertEquals(CENTRAL_TRAPDOOR, onlyPlacement(house, catalog).furniture.rowId);

        TestScene reloaded = new TestScene(1, 2, 3);
        reloaded.throneFloor(1, 2, 1, 0, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3);
        loaded.set(reloaded.view);
        assertTrue(house.viewerRoomLayout().isEmpty());
        house.synchronize(catalog);
        assertTrue(house.placements(catalog).isEmpty());
    }

    @Test
    public void onlyACompletedVisibleViewerBatchAddsFloorHighlights() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        TestScene scene = new TestScene(0, 2, 3);
        scene.throneFloor(0, 2, 0, 0, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3);
        fixture.loaded.set(scene.view);
        Widget visibleMap = proxy(Widget.class, (self, method, args) -> false);
        fixture.viewerMap = visibleMap;
        int cageRow = Furniture.Row.POH_THRONE_ROOM_CAGE_2;
        UpgradeEngine.Recipe mat = new UpgradeEngine.Recipe(FLOOR_DECORATION, "Floor decoration",
            Map.of(Skill.CONSTRUCTION, 1), Map.of(), -1, List.of(), false);
        UpgradeEngine.Recipe cage = new UpgradeEngine.Recipe(cageRow, "Steel cage",
            Map.of(Skill.CONSTRUCTION, 2), Map.of(), -1, List.of(), false);
        RuntimeFixture.pluginField("engine").set(fixture.plugin,
            new UpgradeEngine(Map.of(THRONE_FLOOR, List.of(FLOOR_DECORATION, cageRow)), List.of(mat, cage),
                List.of(new FurnitureCatalog.Rule(THRONE_FLOOR, FLOOR_DECORATION, "default", true, true, false,
                    FLOOR_DECORATION), new FurnitureCatalog.Rule(THRONE_FLOOR, cageRow, "default", true, true, false,
                    cageRow))));
        ScriptPreFired garden = nativeViewerScript(HouseViewerSnapshot.SET_ROOM_SCRIPT, 1, GARDEN, 0,
            2 | (2 << 3) | (1 << 6) | (2 << 10), 0, 0);
        ScriptPreFired throne = nativeViewerScript(HouseViewerSnapshot.SET_ROOM_SCRIPT, 2, THRONE_ROOM, 0,
            3 | (2 << 3) | (1 << 6) | (15 << 10) | (1 << 18), 0, 0);
        int initialize = HouseViewerSnapshot.INITIALIZE_SCRIPT;
        ScriptPreFired finishing = nativeViewerScript(initialize, 2, 0, 0, 0);
        ScriptPostFired finished = new ScriptPostFired(initialize);
        WidgetClosed closed = new WidgetClosed(InterfaceID.POH_VIEWER, 0, true);

        fixture.tick();
        fixture.plugin.onScriptPreFired(garden);
        fixture.plugin.onScriptPreFired(throne);
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());

        fixture.plugin.onWidgetClosed(new WidgetClosed(InterfaceID.POH_VIEWER, 0, false));
        fixture.plugin.onScriptPreFired(finishing);
        fixture.plugin.onScriptPostFired(finished);
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());

        for (Widget unavailableMap : new Widget[]{null, proxy(Widget.class, (self, method, args) -> true)})
        {
            fixture.viewerMap = unavailableMap;
            fixture.plugin.onScriptPreFired(garden);
            fixture.plugin.onScriptPreFired(throne);
            fixture.plugin.onScriptPreFired(finishing);
            fixture.plugin.onScriptPostFired(finished);
            fixture.tick();
            assertTrue(fixture.plugin.getHighlights().isEmpty());
        }

        fixture.viewerMap = visibleMap;
        fixture.plugin.onScriptPreFired(garden);
        fixture.plugin.onScriptPreFired(throne);
        fixture.plugin.onScriptPreFired(new ScriptPreFired(initialize));
        fixture.plugin.onScriptPostFired(finished);
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());

        fixture.plugin.onScriptPreFired(finishing);
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());

        fixture.plugin.onScriptPostFired(finished);
        fixture.tick();
        List<HouseUpgradesPlugin.Highlight> highlights = fixture.plugin.getHighlights();
        assertEquals(1, highlights.size());
        assertEquals("Floor decoration", highlights.get(0).options.get(0).currentName);
        assertEquals("Steel cage", highlights.get(0).options.get(0).targetName);

        fixture.plugin.onWidgetClosed(closed);
        fixture.tick();
        assertEquals(highlights, fixture.plugin.getHighlights());

        fixture.plugin.onScriptPreFired(garden);
        fixture.plugin.onScriptPreFired(throne);
        fixture.plugin.onScriptPreFired(finishing);
        TestScene nextScene = new TestScene(0, 2, 3);
        nextScene.throneFloor(0, 2, 0, 0, ObjectID.POH_FLOORDECOR_RIMMINGTON, 3, 3);
        fixture.loaded.set(nextScene.view);
        fixture.plugin.onScriptPostFired(finished);
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static ScriptPreFired nativeViewerScript(Object... arguments)
    {
        ScriptPreFired event = new ScriptPreFired((int) arguments[0]);
        event.setScriptEvent(proxy(ScriptEvent.class, (self, method, args) -> arguments));
        return event;
    }

    @Test
    public void runtimeRefreshReadsOnlyChangedGeometryAndEligibility() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.tick();
        assertFalse(fixture.plugin.getHighlights().isEmpty());
        int initialLookups = fixture.objectLookups;
        assertTrue(initialLookups > 0);
        assertEquals(1, fixture.constructionReads);

        for (int tick = 0; tick < 100; tick++)
        {
            fixture.varbit(8);
            fixture.plugin.onStatChanged(new StatChanged(Skill.FISHING, 30000 + tick, 50, 50));
            fixture.plugin.onStatChanged(new StatChanged(Skill.CONSTRUCTION, 1000 + tick, 20, 23));
            fixture.tick();
        }
        assertEquals(initialLookups, fixture.objectLookups);
        assertEquals(1, fixture.constructionReads);

        fixture.construction = 21;
        fixture.plugin.onStatChanged(new StatChanged(Skill.CONSTRUCTION, 6000, 21, 21));
        fixture.tick();
        assertEquals(initialLookups, fixture.objectLookups);
        assertEquals(2, fixture.constructionReads);

        fixture.crafting = 10;
        fixture.plugin.onStatChanged(new StatChanged(Skill.CRAFTING, 350, 20, 10));
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());
        assertEquals(initialLookups, fixture.objectLookups);
        assertEquals(3, fixture.constructionReads);

        fixture.installedObject = 6758;
        fixture.varbit(RuntimeFixture.TRANSFORM_VARBIT);
        fixture.tick();
        assertEquals(initialLookups + 1, fixture.objectLookups);
        assertEquals(4, fixture.constructionReads);
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void retainedScanSurvivesAWorldHopAndClearsForAnotherRuneScapeProfile() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.tick();
        assertTrue(fixture.plan().active);
        assertFalse(fixture.plan().placements.isEmpty());

        fixture.loaded.set(null);
        fixture.plugin.onWorldChanged(new WorldChanged());
        fixture.tick();
        assertFalse(fixture.plan().active);
        assertFalse(fixture.plan().placements.isEmpty());

        fixture.worldType = EnumSet.of(WorldType.BETA_WORLD);
        fixture.plugin.onWorldChanged(new WorldChanged());
        fixture.tick();
        assertTrue(fixture.plan().placements.isEmpty());
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void aSceneRefreshReusesIdenticalRoutesAndChecksCurrentEligibility() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.tick();
        UpgradeOption first = fixture.plugin.getHighlights().get(0).options.get(0);

        fixture.installedObject = 6758;
        fixture.varbit(RuntimeFixture.TRANSFORM_VARBIT);
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());

        fixture.installedObject = 6752;
        fixture.varbit(RuntimeFixture.TRANSFORM_VARBIT);
        fixture.tick();
        assertSame(first, fixture.plugin.getHighlights().get(0).options.get(0));

        // Geometry can refresh before the queued skill or config notification.
        fixture.crafting = 10;
        fixture.varbit(RuntimeFixture.TRANSFORM_VARBIT);
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());

        fixture.crafting = 19;
        fixture.construction = 19;
        fixture.varbit(RuntimeFixture.TRANSFORM_VARBIT);
        fixture.tick();
        assertTrue(fixture.plugin.getHighlights().isEmpty());

        fixture.stewBoost = 1;
        fixture.varbit(RuntimeFixture.TRANSFORM_VARBIT);
        fixture.tick();
        assertFalse(fixture.plugin.getHighlights().isEmpty());
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void displayFiltersShareTheSameChoicesAcrossThePlanAndHighlights() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        HouseUpgradesPlugin.Highlight installed = fixture.plugin.getHighlights().stream()
            .filter(highlight -> !highlight.empty).findFirst().orElseThrow();
        assertEquals(2, installed.options.size());
        UpgradeOption originalUpgrade = installed.options.get(0);
        int initialLookups = fixture.objectLookups;

        for (int flags = 0; flags < 8; flags++)
        {
            fixture.changeFilters(flags);
            List<Integer> targets = new ArrayList<>();
            if ((flags & 1) != 0)
            {
                targets.add(5518);
            }
            if ((flags & 2) != 0)
            {
                targets.add(5519);
            }

            List<HouseUpgradesPlugin.Highlight> highlights = fixture.plugin.getHighlights();
            assertEquals((targets.isEmpty() ? 0 : 1) + ((flags & 4) == 0 ? 0 : 1), highlights.size());
            assertEquals(highlights.size(), fixture.plan().placements.size());
            if (!targets.isEmpty())
            {
                HouseUpgradesPlugin.Highlight filtered = highlights.stream()
                    .filter(highlight -> !highlight.empty).findFirst().orElseThrow();
                assertEquals(targets, filtered.options.stream().map(option -> option.targetRowId)
                    .collect(Collectors.toList()));
                assertEquals((flags & 1) != 0, filtered.hasUpgrade);
                if ((flags & 1) != 0)
                {
                    assertSame(originalUpgrade, filtered.options.get(0));
                }
            }
            for (HouseUpgradesPlugin.Highlight highlight : highlights)
            {
                ShoppingList.Entry row = fixture.plan().placements.stream()
                    .filter(entry -> highlight.slotId.equals(entry.slotId)).findFirst().orElseThrow();
                assertEquals(highlight.options.stream().map(option -> option.targetRowId).collect(Collectors.toSet()),
                    row.options.stream().map(option -> option.targetRowId).collect(Collectors.toSet()));
            }
            assertEquals(initialLookups, fixture.objectLookups);
        }
    }

    @Test
    public void aHiddenReplacementPausesItsMaterialsAndReturnsWithItsExactTarget() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        fixture.queueSelection(5519);
        fixture.runClientTasks();
        List<ShoppingList.Material> original = fixture.plan().totals;
        assertFalse(original.isEmpty());

        fixture.changeFilters(5);
        assertTrue(fixture.plan().totals.isEmpty());
        assertNull(fixture.installedChair().selectedTargetRowId);
        fixture.changeFilters(7);
        assertEquals(Integer.valueOf(5519), fixture.installedChair().selectedTargetRowId);
        assertEquals(original, fixture.plan().totals);
    }

    @Test
    public void aSettingsBurstUpdatesTheLatestFiltersOnceAndSkipsUnchangedOptions() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        assertEquals(1, fixture.constructionReads);

        SwingUtilities.invokeAndWait(() ->
        {
            for (int mask = 0; mask <= 5; mask++)
            {
                fixture.queueFilters(mask);
            }
            fixture.plugin.onProfileChanged(new ProfileChanged());
        });
        assertEquals(1, fixture.clientTasks.size());
        fixture.runClientTasks();
        SwingUtilities.invokeAndWait(() -> { });
        assertEquals(1, fixture.filterControlReads);
        assertEquals(2, fixture.constructionReads);
        assertEquals(1, fixture.installedChair().options.size());

        fixture.changeFilters(5);
        assertEquals(2, fixture.constructionReads);
    }

    @Test
    public void aSettingsChangeDuringTheRefreshSchedulesAFollowUp() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();

        fixture.queueFilters(7);
        fixture.afterReadingUpgradeFilter = () -> fixture.queueFilters(6);
        fixture.clientTasks.remove().run();
        assertEquals(1, fixture.clientTasks.size());
        assertEquals(2, fixture.installedChair().options.size());

        fixture.runClientTasks();
        assertEquals(1, fixture.installedChair().options.size());
        assertFalse(fixture.plugin.getHighlights().stream().filter(highlight -> !highlight.empty)
            .findFirst().orElseThrow().hasUpgrade);
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void settingsRefreshKeepsItsQueueOrderWithSidebarAndMenuSelections() throws Exception
    {
        for (boolean selectFirst : new boolean[]{true, false})
        {
            RuntimeFixture fixture = new RuntimeFixture();
            fixture.addMixedFurniture();
            fixture.tick();
            if (selectFirst)
            {
                fixture.queueSelection(5519);
            }
            fixture.queueFilters(5);
            if (!selectFirst)
            {
                fixture.queueSelection(5519);
            }

            fixture.tick();
            assertEquals(2, fixture.installedChair().options.size());
            fixture.runClientTasks();
            assertTrue(fixture.plan().totals.isEmpty());
            fixture.changeFilters(7);
            assertEquals(selectFirst ? Integer.valueOf(5519) : null, fixture.installedChair().selectedTargetRowId);

            fixture.queueSelection(null);
            fixture.runClientTasks();
            ShoppingList.Entry requested = fixture.installedChair();
            if (selectFirst)
            {
                fixture.queuePlanTargetFromMenu(requested, 5519);
            }
            fixture.queueFilters(5);
            if (!selectFirst)
            {
                fixture.queuePlanTargetFromMenu(requested, 5519);
            }

            fixture.runClientTasks();
            assertEquals(1, fixture.installedChair().options.size());
            assertTrue(fixture.plan().totals.isEmpty());
            fixture.changeFilters(7);
            assertEquals(selectFirst ? Integer.valueOf(5519) : null, fixture.installedChair().selectedTargetRowId);
        }
    }

    @Test
    public void menuAndSidebarTargetsApplyInQueueOrder() throws Exception
    {
        for (boolean menuFirst : new boolean[]{true, false})
        {
            RuntimeFixture fixture = new RuntimeFixture();
            fixture.addMixedFurniture();
            fixture.tick();
            ShoppingList.Entry requested = fixture.installedChair();
            if (menuFirst)
            {
                fixture.queuePlanTargetFromMenu(requested, 5519);
            }
            fixture.queueSelection(5518);
            if (!menuFirst)
            {
                fixture.queuePlanTargetFromMenu(requested, 5519);
            }

            fixture.runClientTasks();
            assertEquals(Integer.valueOf(menuFirst ? 5518 : 5519), fixture.installedChair().selectedTargetRowId);
            SwingUtilities.invokeAndWait(() -> { });
        }
    }

    @Test
    public void queuedWorkFromAnOldActivationCannotRefreshOrSelectInTheNewActivation() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        fixture.queueFilters(5);
        fixture.queueSelection(5519);
        fixture.queuePlanTargetFromMenu(fixture.installedChair(), 5518);

        fixture.replaceActivation();
        fixture.runClientTasks();
        assertSame(ShoppingList.Snapshot.EMPTY, fixture.plan());
        assertTrue(fixture.plugin.getHighlights().isEmpty());
        assertEquals(1, fixture.constructionReads);

        // A tick can initialize the new owner before its queued startup refresh.
        fixture.loaded.set(null);
        fixture.tick();
        assertSame(fixture.activation(), RuntimeFixture.pluginField("clientActivation").get(fixture.plugin));
        assertTrue(fixture.plan().placements.isEmpty());

        fixture.queueFilters(7);
        assertEquals(1, fixture.clientTasks.size());
        fixture.runClientTasks();
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void anInterruptedStructuralRefreshRetriesThePendingInventoryUpdate() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.tick();
        assertEquals(1, fixture.inventoryReads);

        fixture.plugin.onItemContainerChanged(new ItemContainerChanged(InventoryID.INV, null));
        fixture.varbit(RuntimeFixture.TRANSFORM_VARBIT);
        fixture.failObjectLookup = true;
        assertThrows(IllegalStateException.class, fixture::tick);
        assertEquals(2, fixture.inventoryReads);

        fixture.failObjectLookup = false;
        fixture.tick();
        assertEquals(3, fixture.inventoryReads);
        assertEquals(1, fixture.plugin.getHighlights().size());
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void anInterruptedInventoryReadDoesNotLoseAQueuedSettingsChange() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        assertEquals(2, fixture.installedChair().options.size());

        fixture.plugin.onItemContainerChanged(new ItemContainerChanged(InventoryID.INV, null));
        fixture.queueFilters(5);
        fixture.failInventoryRead = true;
        assertThrows(IllegalStateException.class, fixture::runClientTasks);

        fixture.failInventoryRead = false;
        fixture.tick();
        assertEquals(1, fixture.installedChair().options.size());
        assertEquals(3, fixture.inventoryReads);
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void menuTargetsReplaceOneSlotAndCountAllRemainingBuildSteps() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        fixture.queuePlanTargetFromMenu(fixture.installedChair(), 5519);
        fixture.runClientTasks();
        assertEquals(Integer.valueOf(5519), fixture.installedChair().selectedTargetRowId);
        assertEquals(Map.of(ItemID.ANY_NAILS, 3L), fixture.materialTotals());

        fixture.queuePlanTargetFromMenu(fixture.installedChair(), 5518);
        fixture.runClientTasks();
        assertEquals(Integer.valueOf(5518), fixture.installedChair().selectedTargetRowId);
        assertEquals(Map.of(ItemID.ANY_NAILS, 2L), fixture.materialTotals());

        fixture.queuePlanTargetFromMenu(fixture.chairSlot(true), 5518);
        fixture.runClientTasks();
        assertEquals(Integer.valueOf(5518), fixture.chairSlot(true).selectedTargetRowId);
        assertEquals(Map.of(ItemID.ANY_NAILS, 5L), fixture.materialTotals());

        fixture.queuePlanTargetFromMenu(fixture.chairSlot(true), 5517);
        fixture.queuePlanTargetFromMenu(fixture.installedChair(), null);
        fixture.runClientTasks();
        assertEquals(Integer.valueOf(5517), fixture.chairSlot(true).selectedTargetRowId);
        assertNull(fixture.installedChair().selectedTargetRowId);
        assertEquals(Map.of(ItemID.ANY_NAILS, 1L), fixture.materialTotals());
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void staleMenuRemovalKeepsTheNewTarget() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        fixture.queuePlanTargetFromMenu(fixture.installedChair(), 5518);
        fixture.runClientTasks();
        ShoppingList.Entry requested = fixture.installedChair();

        fixture.queueSelection(5519);
        fixture.queuePlanTargetFromMenu(requested, null);
        fixture.runClientTasks();
        assertEquals(Integer.valueOf(5519), fixture.installedChair().selectedTargetRowId);
        assertEquals(Map.of(ItemID.ANY_NAILS, 3L), fixture.materialTotals());
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void aQueuedMenuTargetIsRejectedAfterTheSceneChanges() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        fixture.queuePlanTargetFromMenu(fixture.installedChair(), 5518);
        fixture.loaded.set(new TestScene(0, 1, 1).view);
        ShoppingList.Snapshot before = fixture.plan();
        fixture.runClientTasks();
        assertSame(before, fixture.plan());
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    public void planMenuOffersOrderedTargetsAndPreservesNativeDefaults() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.addMixedFurniture();
        fixture.tick();
        HouseUpgradesPlugin.Highlight highlighted = fixture.plugin.getHighlights().stream()
            .filter(highlight -> highlight.empty).findFirst().orElseThrow();
        GameObject chair = (GameObject) highlighted.objects.get(0);
        Point anchor = chair.getSceneMinLocation();

        TestMenuEntry cancel = new TestMenuEntry(MenuAction.CANCEL, -1, 0, 0, -1);
        TestMenuEntry build = new TestMenuEntry(MenuAction.GAME_OBJECT_FIRST_OPTION,
            chair.getId(), anchor.getX(), anchor.getY(), -1);
        TestMenuEntry wrongTile = new TestMenuEntry(MenuAction.GAME_OBJECT_FIRST_OPTION,
            chair.getId(), anchor.getX() + 1, anchor.getY(), -1);
        TestMenuEntry wrongId = new TestMenuEntry(MenuAction.GAME_OBJECT_FIRST_OPTION,
            chair.getId() + 1, anchor.getX(), anchor.getY(), -1);
        TestMenuEntry wrongView = new TestMenuEntry(MenuAction.GAME_OBJECT_FIRST_OPTION,
            chair.getId(), anchor.getX(), anchor.getY(), 1);
        TestMenuEntry wrongAction = new TestMenuEntry(MenuAction.WALK,
            chair.getId(), anchor.getX(), anchor.getY(), -1);
        TestMenu menu = new TestMenu();
        AtomicReference<Boolean> buildingMode = new AtomicReference<>(true);
        Client client = proxy(Client.class, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getGameState":
                    return GameState.LOGGED_IN;
                case "getVarbitValue":
                    return buildingMode.get() ? 1 : 0;
                case "getTopLevelWorldView":
                    return fixture.loaded.get();
                case "getWorldView":
                    return (int) args[0] == -1 ? fixture.loaded.get() : null;
                case "getMenu":
                    return menu.menu;
                default:
                    return null;
            }
        });
        HouseUpgradesMenu adapter = new HouseUpgradesMenu(client);
        List<Integer> targets = new ArrayList<>();
        List<String> lookedUpSlots = new ArrayList<>();
        ShoppingList.Entry unselected = fixture.plan().placements.stream()
            .filter(entry -> highlighted.slotId.equals(entry.slotId)).findFirst().orElseThrow();
        assertEquals("Parlour · Ground floor", unselected.location);
        ShoppingList.Entry otherSlot = fixture.installedChair();
        AtomicReference<ShoppingList.Entry> plan = new AtomicReference<>(unselected);
        AtomicReference<HouseUpgradesPlugin.Highlight> menuHighlight = new AtomicReference<>(highlighted);
        Consumer<List<MenuEntry>> open = nativeEntries ->
        {
            menu.entries.clear();
            menu.entries.addAll(nativeEntries);
            menu.added.clear();
            MenuOpened opened = new MenuOpened();
            opened.setMenuEntries(menu.menu.getMenuEntries());
            adapter.onMenuOpened(opened, List.of(menuHighlight.get()), id ->
            {
                lookedUpSlots.add(id);
                return plan.get();
            }, (entry, target) ->
            {
                assertSame(plan.get(), entry);
                targets.add(target);
            });
        };
        open.accept(List.of(cancel.entry, wrongTile.entry, wrongId.entry, wrongView.entry, wrongAction.entry));
        assertEquals(5, menu.entries.size());
        assertTrue(lookedUpSlots.isEmpty());

        plan.set(otherSlot);
        open.accept(List.of(cancel.entry, build.entry));
        assertEquals(List.of(cancel.entry, build.entry), menu.entries);
        lookedUpSlots.clear();

        plan.set(unselected);
        open.accept(List.of(cancel.entry, build.entry));
        assertEquals(List.of(highlighted.slotId), lookedUpSlots);
        TestMenuEntry best = menu.added.get(0);
        assertEquals(List.of(cancel.entry, best.entry, build.entry), menu.entries);
        assertPlanMenuEntry(best, "[House Upgrades] Plan best option", "Chair space");
        TestMenu choices = best.subMenu;
        TestMenuEntry lowest = choices.added.get(0);
        TestMenuEntry midway = choices.added.get(1);
        TestMenuEntry highest = choices.added.get(2);
        assertEquals(List.of(lowest.entry, midway.entry, highest.entry), choices.entries);
        assertPlanMenuEntry(lowest, "Build Chair (Lv. 1)", "");
        assertPlanMenuEntry(midway, "Build Other chair (Lv. 19)", "");
        assertPlanMenuEntry(highest, "Build Better chair (Lv. 20)", "");
        best.action.accept(best.entry);
        midway.action.accept(midway.entry);
        highest.action.accept(highest.entry);
        assertEquals(List.of(5518, 5519, 5518), targets);

        fixture.scene.plane = 1;
        best.action.accept(best.entry);
        midway.action.accept(midway.entry);
        assertEquals(3, targets.size());
        fixture.scene.plane = 0;

        ShoppingList shopping = (ShoppingList) RuntimeFixture.pluginField("shoppingList").get(fixture.plugin);
        plan.set(shopping.select(unselected.id, 5519).placements.stream()
            .filter(entry -> entry.id.equals(unselected.id)).findFirst().orElseThrow());
        open.accept(List.of(build.entry));
        TestMenuEntry remove = menu.added.get(0);
        TestMenuEntry plannedBest = menu.added.get(1);
        assertEquals(List.of(remove.entry, plannedBest.entry, build.entry), menu.entries);
        assertPlanMenuEntry(remove, "[House Upgrades] Remove from plan", "Chair space");
        assertNull(remove.subMenu);
        assertPlanMenuEntry(plannedBest.subMenu.added.get(1), "Build Other chair (Lv. 19) · Planned", "");
        assertPlanMenuEntry(plannedBest.subMenu.added.get(2), "Build Better chair (Lv. 20)", "");
        remove.action.accept(remove.entry);
        assertEquals(Arrays.asList(5518, 5519, 5518, null), targets);

        buildingMode.set(false);
        remove.action.accept(remove.entry);
        open.accept(List.of(cancel.entry, build.entry));
        assertTrue(menu.added.isEmpty());
        assertEquals(4, targets.size());
        buildingMode.set(true);

        HouseUpgradesPlugin.Highlight installed = fixture.plugin.getHighlights().stream()
            .filter(highlight -> !highlight.empty).findFirst().orElseThrow();
        GameObject installedChair = (GameObject) installed.objects.get(0);
        Point installedAnchor = installedChair.getSceneMinLocation();
        TestMenuEntry interact = new TestMenuEntry(MenuAction.GAME_OBJECT_FIRST_OPTION, installedChair.getId(),
            installedAnchor.getX(), installedAnchor.getY(), -1);
        menuHighlight.set(installed);
        plan.set(otherSlot);
        open.accept(List.of(cancel.entry, interact.entry));
        TestMenu installedChoices = menu.added.get(0).subMenu;
        assertEquals(2, installedChoices.entries.size());
        assertPlanMenuEntry(installedChoices.added.get(0), "Replace with Other chair (Lv. 19)", "");
        assertPlanMenuEntry(installedChoices.added.get(1), "Upgrade to Better chair (Lv. 20)", "");

        fixture.changeFilters(1);
        plan.set(fixture.installedChair());
        open.accept(List.of(cancel.entry, interact.entry));
        TestMenu singleChoice = menu.added.get(0).subMenu;
        assertEquals(1, singleChoice.entries.size());
        assertPlanMenuEntry(singleChoice.added.get(0), "Upgrade to Better chair (Lv. 20)", "");

        fixture.loaded.set(new TestScene(0, 2, 3).view);
        remove.action.accept(remove.entry);
        assertEquals(4, targets.size());
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static void assertPlanMenuEntry(TestMenuEntry entry, String option, String target)
    {
        assertEquals(ColorUtil.wrapWithColorTag(option, ColorScheme.BRAND_ORANGE), entry.option);
        assertEquals(target, entry.target);
        assertEquals(MenuAction.RUNELITE_LOW_PRIORITY, entry.type);
        assertFalse(entry.forceLeftClick);
    }

    private static HouseScene.FurniturePlacement onlyPlacement(HouseScene house, FurnitureCatalog catalog)
    {
        List<HouseScene.FurniturePlacement> placements = house.placements(catalog);
        assertEquals(1, placements.size());
        return placements.get(0);
    }

    private static Client client(AtomicReference<WorldView> loaded)
    {
        return client(loaded, (self, method, args) -> null);
    }

    private static Client client(AtomicReference<WorldView> loaded, InvocationHandler fallback)
    {
        return proxy(Client.class, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getGameState":
                    return GameState.LOGGED_IN;
                case "getVarbitValue":
                    return 1;
                case "getTopLevelWorldView":
                    return loaded.get();
                case "getDBTableRows":
                    return List.of(GARDEN, PARLOUR, THRONE_ROOM);
                case "getDBTableField":
                    int room = (int) args[0];
                    boolean garden = (int) args[0] == GARDEN;
                    int column = (int) args[1];
                    if (room == THRONE_FLOOR)
                    {
                        return new Object[]{FLOOR_DECORATION, Furniture.Row.POH_THRONE_ROOM_CAGE_2,
                            CENTRAL_TRAPDOOR, Furniture.Row.POH_THRONE_ROOM_CAGE_4,
                            Furniture.Row.POH_THRONE_ROOM_CAGE_5};
                    }
                    if (room == THRONE_ROOM)
                    {
                        if (column == PohRoom.COL_SOURCE_OFFSET)
                        {
                            return new Object[]{(int) args[2] == 0 ? 48 : 40};
                        }
                        if (column == PohRoom.COL_NAME)
                        {
                            return new Object[]{"throne room"};
                        }
                        if (column == PohRoom.COL_ROOM_TYPE)
                        {
                            return new Object[]{15};
                        }
                        return new Object[]{PohHotspot.Row.THRONE_HOTSPOT, THRONE_FLOOR};
                    }
                    if (column == PohRoom.COL_SOURCE_OFFSET)
                    {
                        return new Object[]{(int) args[2] == 0 ? 0 : garden ? 8 : 56};
                    }
                    if (column == PohRoom.COL_NAME)
                    {
                        return new Object[]{garden ? "garden" : "parlour"};
                    }
                    if (column == PohRoom.COL_ROOM_TYPE)
                    {
                        return new Object[]{garden ? 2 : 1};
                    }
                    return garden ? new Object[]{6107} : new Object[]{6030, 6030, 6030, 6031};
                default:
                    return fallback.invoke(self, method, args);
            }
        });
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler)
    {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static final class RuntimeFixture
    {
        private static final int CHAIR_SPACE = 4515;
        private static final int TRANSFORMING_CHAIR = 90000;
        private static final int TRANSFORM_VARBIT = 9000;

        private final HouseUpgradesPlugin plugin = new HouseUpgradesPlugin();
        private final AtomicReference<WorldView> loaded = new AtomicReference<>();
        private final TestScene scene = new TestScene(0, 2, 3);
        private final Queue<Runnable> clientTasks = new ConcurrentLinkedQueue<>();
        private int objectLookups;
        private int constructionReads;
        private int inventoryReads;
        private boolean failInventoryRead;
        private boolean failObjectLookup;
        private EnumSet<WorldType> worldType = EnumSet.noneOf(WorldType.class);
        private int construction = 20;
        private int crafting = 19;
        private int stewBoost;
        private int displayFilters = 7;
        private int filterControlReads;
        private Runnable afterReadingUpgradeFilter;
        private int installedObject = 6752;
        private Widget viewerMap;

        private RuntimeFixture() throws Exception
        {
            scene.parlour(0, 1, 1, 0, TRANSFORMING_CHAIR, 2, 1, 2, 1);
            loaded.set(scene.view);
            Client client = client(loaded, (self, method, args) ->
            {
                switch (method.getName())
                {
                    case "getAccountHash":
                        return 12345L;
                    case "getWorldType":
                        return worldType;
                    case "getRealSkillLevel":
                        constructionReads++;
                        return construction;
                    case "getBoostedSkillLevel":
                        return crafting;
                    case "getItemContainer":
                        inventoryReads++;
                        if (failInventoryRead)
                        {
                            throw new IllegalStateException("Inventory read failed");
                        }
                        return null;
                    case "getWidget":
                        return args.length == 1 && Integer.valueOf(InterfaceID.PohViewer.MAP).equals(args[0])
                            ? viewerMap : null;
                    case "getObjectDefinition":
                        if (failObjectLookup)
                        {
                            throw new IllegalStateException("Object lookup failed");
                        }
                        objectLookups++;
                        if (Integer.valueOf(CHAIR_SPACE).equals(args[0]))
                        {
                            return null;
                        }
                        assertEquals(TRANSFORMING_CHAIR, args[0]);
                        return chairDefinition();
                    default:
                        return null;
                }
            });
            pluginField("client").set(plugin, client);
            pluginField("clientThread").set(plugin, new ClientThread()
            {
                @Override
                public void invokeLater(Runnable runnable)
                {
                    clientTasks.add(runnable);
                }
            });
            pluginField("houseScene").set(plugin, new HouseScene(client));
            replaceActivation();
            pluginField("clientActivation").set(plugin, activation());
            pluginField("config").set(plugin, new HouseUpgradesConfig()
            {
                @Override
                public int stewBoost()
                {
                    return stewBoost;
                }

                @Override
                public boolean showUpgrades()
                {
                    boolean enabled = (displayFilters & 1) != 0;
                    if (SwingUtilities.isEventDispatchThread())
                    {
                        filterControlReads++;
                    }
                    else if (afterReadingUpgradeFilter != null)
                    {
                        Runnable work = afterReadingUpgradeFilter;
                        afterReadingUpgradeFilter = null;
                        work.run();
                    }
                    return enabled;
                }

                @Override
                public boolean showReplacements()
                {
                    return (displayFilters & 2) != 0;
                }

                @Override
                public boolean showEmptyHotspots()
                {
                    return (displayFilters & 4) != 0;
                }
            });
            UpgradeEngine.Recipe base = new UpgradeEngine.Recipe(5517, "Chair",
                Map.of(Skill.CONSTRUCTION, 1), Map.of(), -1, List.of(), false);
            UpgradeEngine.Recipe upgrade = new UpgradeEngine.Recipe(5518, "Better chair",
                Map.of(Skill.CONSTRUCTION, 20, Skill.CRAFTING, 19), Map.of(), 1, List.of(), false);
            List<FurnitureCatalog.Rule> rules = List.of(
                new FurnitureCatalog.Rule(6030, 5517, "default", true, true, false, 5517),
                new FurnitureCatalog.Rule(6030, 5518, "default", true, true, false, 5518)
            );
            pluginField("engine").set(plugin, new UpgradeEngine(Map.of(6030, List.of(5517, 5518)),
                List.of(base, upgrade), rules));
            AtomicReference<HouseUpgradesPanel> panel = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> panel.set(new HouseUpgradesPanel(ignored -> null)));
            pluginField("panel").set(plugin, panel.get());
        }

        private void addMixedFurniture() throws ReflectiveOperationException
        {
            scene.parlour(0, 1, 1, 0, CHAIR_SPACE, 4, 1, 4, 1);
            UpgradeEngine.Recipe base = new UpgradeEngine.Recipe(5517, "Chair",
                Map.of(Skill.CONSTRUCTION, 1), Map.of(ItemID.ANY_NAILS, 1), -1, List.of(0), false);
            UpgradeEngine.Recipe upgrade = new UpgradeEngine.Recipe(5518, "Better chair",
                Map.of(Skill.CONSTRUCTION, 20), Map.of(ItemID.ANY_NAILS, 2), 1, List.of(), false);
            UpgradeEngine.Recipe replacement = new UpgradeEngine.Recipe(5519, "Other chair",
                Map.of(Skill.CONSTRUCTION, 19), Map.of(ItemID.ANY_NAILS, 3), -1, List.of(0), false);
            List<FurnitureCatalog.Rule> rules = List.of(
                new FurnitureCatalog.Rule(6030, 5517, "default", true, true, false, 5517),
                new FurnitureCatalog.Rule(6030, 5518, "default", true, true, false, 5518),
                new FurnitureCatalog.Rule(6030, 5519, "default", true, true, false, 5519)
            );
            pluginField("engine").set(plugin, new UpgradeEngine(Map.of(6030, List.of(5517, 5518, 5519)),
                List.of(base, upgrade, replacement), rules));
        }

        private void changeFilters(int next) throws Exception
        {
            queueFilters(next);
            runClientTasks();
            SwingUtilities.invokeAndWait(() -> { });
        }

        private void queueFilters(int next)
        {
            displayFilters = next;
            ConfigChanged event = new ConfigChanged();
            event.setGroup(HouseUpgradesConfig.GROUP);
            event.setKey(HouseUpgradesConfig.SHOW_UPGRADES);
            plugin.onConfigChanged(event);
        }

        private void queueSelection(Integer target) throws ReflectiveOperationException
        {
            var select = HouseUpgradesPlugin.class.getDeclaredMethod("selectShoppingTarget",
                String.class, Integer.class, long.class);
            select.setAccessible(true);
            select.invoke(plugin, installedChair().id, target, 1L);
        }

        private void queuePlanTargetFromMenu(ShoppingList.Entry entry, Integer target) throws ReflectiveOperationException
        {
            Object owner = activation();
            var method = HouseUpgradesPlugin.class.getDeclaredMethod("setPlanTargetFromMenu", owner.getClass(),
                ShoppingList.Entry.class, Integer.class);
            method.setAccessible(true);
            method.invoke(plugin, owner, entry, target);
        }

        private ShoppingList.Entry installedChair() throws ReflectiveOperationException
        {
            return chairSlot(false);
        }

        private ShoppingList.Entry chairSlot(boolean empty) throws ReflectiveOperationException
        {
            String slotId = plugin.getHighlights().stream().filter(highlight -> highlight.empty == empty)
                .findFirst().orElseThrow().slotId;
            return plan().placements.stream().filter(entry -> slotId.equals(entry.slotId)).findFirst().orElseThrow();
        }

        private Map<Integer, Long> materialTotals() throws ReflectiveOperationException
        {
            return plan().totals.stream().collect(Collectors.toMap(material -> material.itemId,
                material -> material.quantity));
        }

        private void runClientTasks()
        {
            Runnable task;
            while ((task = clientTasks.poll()) != null)
            {
                task.run();
            }
        }

        private ObjectComposition chairDefinition()
        {
            return proxy(ObjectComposition.class, (object, method, args) ->
            {
                switch (method.getName())
                {
                    case "getImpostorIds":
                        return new int[]{6752, 6758};
                    case "getVarbitId":
                        return TRANSFORM_VARBIT;
                    case "getVarPlayerId":
                        return -1;
                    case "getImpostor":
                        return proxy(ObjectComposition.class, (active, getter, parameters) -> installedObject);
                    default:
                        return null;
                }
            });
        }

        private void tick()
        {
            plugin.onGameTick(new GameTick());
        }

        private void varbit(int id)
        {
            VarbitChanged event = new VarbitChanged();
            event.setVarbitId(id);
            plugin.onVarbitChanged(event);
        }

        private ShoppingList.Snapshot plan() throws ReflectiveOperationException
        {
            Object owner = activation();
            Field plan = owner.getClass().getDeclaredField("publishedPlan");
            plan.setAccessible(true);
            Object publication = plan.get(owner);
            Field snapshot = publication.getClass().getDeclaredField("snapshot");
            snapshot.setAccessible(true);
            return (ShoppingList.Snapshot) snapshot.get(publication);
        }

        private Object activation() throws ReflectiveOperationException
        {
            return pluginField("activation").get(plugin);
        }

        private void replaceActivation() throws ReflectiveOperationException
        {
            Field field = pluginField("activation");
            var constructor = field.getType().getDeclaredConstructor(FurnitureCatalog.class);
            constructor.setAccessible(true);
            field.set(plugin, constructor.newInstance(FurnitureCatalog.load()));
        }

        private static Field pluginField(String fieldName) throws NoSuchFieldException
        {
            Field field = HouseUpgradesPlugin.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field;
        }
    }

    private static final class TestMenu
    {
        private final List<MenuEntry> entries = new ArrayList<>();
        private final List<TestMenuEntry> added = new ArrayList<>();
        private final Menu menu = proxy(Menu.class, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getMenuEntries":
                    return entries.toArray(new MenuEntry[0]);
                case "createMenuEntry":
                    int index = (int) args[0];
                    if (index < 0)
                    {
                        index += entries.size() + 1;
                    }
                    TestMenuEntry created = new TestMenuEntry(MenuAction.UNKNOWN, -1, 0, 0, -1);
                    entries.add(index, created.entry);
                    added.add(created);
                    return created.entry;
                default:
                    throw new AssertionError(method.getName());
            }
        });
    }

    private static final class TestMenuEntry
    {
        private final MenuEntry entry;
        private MenuAction type;
        private String option;
        private String target;
        private boolean forceLeftClick = true;
        private Consumer<MenuEntry> action;
        private TestMenu subMenu;

        @SuppressWarnings("unchecked")
        private TestMenuEntry(MenuAction type, int identifier, int x, int y, int view)
        {
            this.type = type;
            entry = proxy(MenuEntry.class, (self, method, args) ->
            {
                switch (method.getName())
                {
                    case "equals":
                        return self == args[0];
                    case "hashCode":
                        return System.identityHashCode(self);
                    case "toString":
                        return option == null ? this.type.name() : option;
                    case "getType":
                        return this.type;
                    case "getIdentifier":
                        return identifier;
                    case "getParam0":
                        return x;
                    case "getParam1":
                        return y;
                    case "getWorldViewId":
                        return view;
                    case "setType":
                        this.type = (MenuAction) args[0];
                        return self;
                    case "setOption":
                        option = (String) args[0];
                        return self;
                    case "setTarget":
                        target = (String) args[0];
                        return self;
                    case "setForceLeftClick":
                        forceLeftClick = (boolean) args[0];
                        return self;
                    case "onClick":
                        action = (Consumer<MenuEntry>) args[0];
                        return self;
                    case "createSubMenu":
                        subMenu = new TestMenu();
                        return subMenu.menu;
                    default:
                        throw new AssertionError(method.getName());
                }
            });
        }
    }

    private static final class TestScene
    {
        private final int[][][] chunks = new int[4][13][13];
        private final Tile[][][] tiles = new Tile[4][104][104];
        private final WorldView view;
        private final int originX;
        private final int originY;
        private int plane;

        private TestScene(int ground, int originX, int originY)
        {
            this.originX = originX;
            this.originY = originY;
            plane = ground;
            for (int[][] plane : chunks)
            {
                for (int[] row : plane)
                {
                    Arrays.fill(row, -1);
                }
            }
            chunks[ground][originX][originY] = template(0, 0);
            chunks[ground][originX + 1][originY] = template(1, 0);
            Scene scene = proxy(Scene.class, (self, method, args) -> tiles);
            view = proxy(WorldView.class, (self, method, args) ->
            {
                switch (method.getName())
                {
                    case "isInstance":
                        return true;
                    case "getScene":
                        return scene;
                    case "getInstanceTemplateChunks":
                        return chunks;
                    case "getId":
                        return 0;
                    case "getPlane":
                        return plane;
                    default:
                        return null;
                }
            });
        }

        private void parlour(int plane, int roomX, int roomY, int rotation, int objectId,
            int minX, int minY, int maxX, int maxY)
        {
            int chunkX = originX + roomX;
            int chunkY = originY + roomY;
            chunks[plane][chunkX][chunkY] = template(7, rotation);
            Point min = new Point(chunkX * 8 + minX, chunkY * 8 + minY);
            Point max = new Point(chunkX * 8 + maxX, chunkY * 8 + maxY);
            GameObject object = proxy(GameObject.class, (self, method, args) ->
            {
                switch (method.getName())
                {
                    case "getWorldView":
                        return view;
                    case "getId":
                        return objectId;
                    case "getPlane":
                        return plane;
                    case "getSceneMinLocation":
                        return min;
                    case "getSceneMaxLocation":
                        return max;
                    default:
                        return null;
                }
            });

            Tile existing = tiles[plane][min.getX()][min.getY()];
            GameObject[] before = existing == null ? new GameObject[0] : existing.getGameObjects();
            GameObject[] objects = Arrays.copyOf(before, before.length + 1);
            objects[before.length] = object;
            tiles[plane][min.getX()][min.getY()] = proxy(Tile.class, (self, method, args) ->
                method.getName().equals("getGameObjects") ? objects : null);
        }

        private GroundObject throneFloor(int plane, int roomX, int roomY, int rotation, int objectId, int x, int y)
        {
            int chunkX = originX + roomX;
            int chunkY = originY + roomY;
            chunks[plane][chunkX][chunkY] = (238 << 14) | (885 << 3) | (rotation << 1);
            int sceneX = chunkX * 8 + x;
            int sceneY = chunkY * 8 + y;
            GroundObject floor = proxy(GroundObject.class, (self, method, args) ->
            {
                switch (method.getName())
                {
                    case "getWorldView":
                        return view;
                    case "getId":
                        return objectId;
                    case "getPlane":
                        return plane;
                    case "getLocalLocation":
                        return LocalPoint.fromScene(sceneX, sceneY, view);
                    default:
                        return null;
                }
            });
            tiles[plane][sceneX][sceneY] = proxy(Tile.class, (self, method, args) ->
            {
                switch (method.getName())
                {
                    case "getGroundObject":
                        return floor;
                    case "getGameObjects":
                        return new GameObject[0];
                    default:
                        return null;
                }
            });
            return floor;
        }

        private static int template(int atlasY, int rotation)
        {
            return (232 << 14) | ((880 + atlasY) << 3) | (rotation << 1);
        }
    }
}
