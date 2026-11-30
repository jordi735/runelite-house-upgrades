package com.houseupgrades;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Point;
import net.runelite.api.Scene;
import net.runelite.api.Skill;
import net.runelite.api.Tile;
import net.runelite.api.WorldType;
import net.runelite.api.WorldView;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WorldChanged;
import net.runelite.api.gameval.DBTableID.PohRoom;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class HouseSlotTest
{
    private static final int GARDEN = PohRoom.Row.POH_DUMMY_GARDEN;
    private static final int PARLOUR = PohRoom.Row.POH_DUMMY_PARLOUR;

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
        assertNotNull(original.exclusionId);

        // A quarter-turned copy keeps the template slot at (2, 1). The new
        // tier covers a smaller footprint and the ground plane moved up.
        TestScene second = new TestScene(1, 5, 6);
        second.parlour(1, 1, 1, 1, 6758, 1, 4, 2, 5);
        loaded.set(second.view);
        assertTrue(house.synchronize(catalog));
        HouseScene.FurniturePlacement reloaded = onlyPlacement(house, catalog);
        assertEquals(original.id, reloaded.id);
        assertEquals(original.exclusionId, reloaded.exclusionId);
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
        assertEquals(plan.exclusionId, installed.exclusionId);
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
        assertTrue(placements.stream().allMatch(placement -> placement.exclusionId != null));
        assertEquals(5, placements.stream().map(placement -> placement.exclusionId).distinct().count());
        assertEquals(3, placements.stream().map(placement -> placement.roomId).distinct().count());
        assertEquals(3, placements.stream().filter(placement -> placement.roomFloor == 0
            && placement.roomX == 1 && placement.roomY == 1).count());
        assertEquals(1, placements.stream().filter(placement -> placement.roomFloor == 1).count());
        assertEquals(2, placements.stream().filter(placement -> placement.furniture.hotspotId == 6031)
            .findFirst().orElseThrow().objects.size());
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
    public void excludeMenuOnlyUsesMatchingNativeObjectsAndPreservesTheDefaultAction() throws Exception
    {
        RuntimeFixture fixture = new RuntimeFixture();
        fixture.tick();
        HouseUpgradesPlugin.Highlight highlighted = fixture.plugin.getHighlights().get(0);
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
        TestMenuEntry exclude = new TestMenuEntry(MenuAction.UNKNOWN, -1, 0, 0, -1);
        List<MenuEntry> menuEntries = new ArrayList<>();
        Menu menu = proxy(Menu.class, (self, method, args) ->
        {
            if (method.getName().equals("createMenuEntry"))
            {
                menuEntries.add((int) args[0], exclude.entry);
                return exclude.entry;
            }
            return menuEntries.toArray(new MenuEntry[0]);
        });
        Client client = client(fixture.loaded, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getWorldView":
                    return (int) args[0] == -1 ? fixture.loaded.get() : null;
                case "getMenu":
                    return menu;
                default:
                    return null;
            }
        });
        HouseUpgradesMenu adapter = new HouseUpgradesMenu(client);
        List<String> exclusions = new ArrayList<>();
        MenuOpened opened = new MenuOpened();
        menuEntries.addAll(List.of(cancel.entry, wrongTile.entry, wrongId.entry, wrongView.entry, wrongAction.entry));
        opened.setMenuEntries(menuEntries.toArray(new MenuEntry[0]));
        adapter.onMenuOpened(opened, List.of(highlighted), (id, label) -> exclusions.add(id));
        assertEquals(5, menuEntries.size());

        menuEntries.add(build.entry);
        opened.setMenuEntries(menuEntries.toArray(new MenuEntry[0]));
        adapter.onMenuOpened(opened, List.of(highlighted), (id, label) -> exclusions.add(id));
        assertSame(cancel.entry, menuEntries.get(0));
        assertSame(exclude.entry, menuEntries.get(1));
        assertSame(build.entry, menuEntries.get(menuEntries.size() - 1));
        assertEquals("Exclude", exclude.option);
        assertEquals(MenuAction.RUNELITE_LOW_PRIORITY, exclude.type);
        assertFalse(exclude.forceLeftClick);
        exclude.action.accept(exclude.entry);
        assertEquals(List.of(highlighted.slotId), exclusions);

        fixture.scene.plane = 1;
        exclude.action.accept(exclude.entry);
        assertEquals(1, exclusions.size());
        fixture.scene.plane = 0;

        fixture.loaded.set(new TestScene(0, 2, 3).view);
        exclude.action.accept(exclude.entry);
        assertEquals(1, exclusions.size());
        SwingUtilities.invokeAndWait(() -> { });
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
                    return List.of(GARDEN, PARLOUR);
                case "getDBTableField":
                    boolean garden = (int) args[0] == GARDEN;
                    int column = (int) args[1];
                    if (column == PohRoom.COL_SOURCE_OFFSET)
                    {
                        return new Object[]{(int) args[2] == 0 ? 0 : garden ? 8 : 56};
                    }
                    if (column == PohRoom.COL_NAME)
                    {
                        return new Object[]{garden ? "garden" : "parlour"};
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
        private static final int TRANSFORMING_CHAIR = 90000;
        private static final int TRANSFORM_VARBIT = 9000;

        private final HouseUpgradesPlugin plugin = new HouseUpgradesPlugin();
        private final AtomicReference<WorldView> loaded = new AtomicReference<>();
        private final TestScene scene = new TestScene(0, 2, 3);
        private int objectLookups;
        private int constructionReads;
        private EnumSet<WorldType> worldType = EnumSet.noneOf(WorldType.class);
        private int construction = 20;
        private int crafting = 19;
        private int stewBoost;
        private int installedObject = 6752;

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
                    case "getObjectDefinition":
                        objectLookups++;
                        assertEquals(TRANSFORMING_CHAIR, args[0]);
                        return chairDefinition();
                    default:
                        return null;
                }
            });
            pluginField("client").set(plugin, client);
            pluginField("houseScene").set(plugin, new HouseScene(client));
            pluginField("catalog").set(plugin, FurnitureCatalog.load());
            pluginField("config").set(plugin, new HouseUpgradesConfig()
            {
                @Override
                public int stewBoost()
                {
                    return stewBoost;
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
            Object publication = pluginField("publishedPlan").get(plugin);
            Field snapshot = publication.getClass().getDeclaredField("snapshot");
            snapshot.setAccessible(true);
            return (ShoppingList.Snapshot) snapshot.get(publication);
        }

        private static Field pluginField(String fieldName) throws NoSuchFieldException
        {
            Field field = HouseUpgradesPlugin.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field;
        }
    }

    private static final class TestMenuEntry
    {
        private final MenuEntry entry;
        private MenuAction type;
        private String option;
        private boolean forceLeftClick = true;
        private Consumer<MenuEntry> action;

        @SuppressWarnings("unchecked")
        private TestMenuEntry(MenuAction type, int identifier, int x, int y, int view)
        {
            this.type = type;
            entry = proxy(MenuEntry.class, (self, method, args) ->
            {
                switch (method.getName())
                {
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
                        return self;
                    case "setForceLeftClick":
                        forceLeftClick = (boolean) args[0];
                        return self;
                    case "onClick":
                        action = (Consumer<MenuEntry>) args[0];
                        return self;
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

        private static int template(int atlasY, int rotation)
        {
            return (232 << 14) | ((880 + atlasY) << 3) | (rotation << 1);
        }
    }
}
