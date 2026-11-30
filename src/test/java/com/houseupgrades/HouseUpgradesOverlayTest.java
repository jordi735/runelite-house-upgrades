package com.houseupgrades;

import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.Shape;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.AABB;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Point;
import net.runelite.api.Skill;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HouseUpgradesOverlayTest
{
    @Test
    public void anExactModelClickboxTakesPriorityOverAnOverlappingFallbackTile() throws Exception
    {
        Client client = proxy(Client.class,
            Map.of("getMouseCanvasPosition", new Point(50, 50), "isMenuOpen", false,
                "getViewportWidth", 512, "getViewportHeight", 334,
                "getViewportXOffset", 0, "getViewportYOffset", 0));
        WorldView view = proxy(WorldView.class, Map.of("getPlane", 0));
        Polygon tile = new Polygon(new int[]{40, 60, 60, 40}, new int[]{40, 40, 60, 60}, 4);
        TileObject floor = proxy(TileObject.class, Map.of("getPlane", 0, "getWorldView", view,
            "getCanvasTilePoly", tile));
        TileObject chair = proxy(TileObject.class, Map.of("getPlane", 0, "getWorldView", view,
            "getClickbox", new Rectangle(45, 45, 10, 10)));

        Fixture fixture = new Fixture(client);
        HouseUpgradesPlugin.Highlight fallback = highlight(floor, "Floor decoration");

        fixture.render(List.of(fallback));
        assertTrue(fixture.tooltip().startsWith("Floor decoration"));

        fixture.render(List.of(fallback, highlight(chair, "Chair")));
        assertTrue(fixture.tooltip().startsWith("Chair"));
    }

    @Test
    public void visibleFurnitureDialogsSuppressOnlyTooltipsUnderTheirBounds() throws Exception
    {
        AtomicReference<Widget> dialog = new AtomicReference<>();
        Client client = proxy(Client.class, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getMouseCanvasPosition":
                    return new Point(50, 50);
                case "isMenuOpen":
                    return false;
                case "getViewportWidth":
                    return 512;
                case "getViewportHeight":
                    return 334;
                case "getViewportXOffset":
                case "getViewportYOffset":
                    return 0;
                case "getWidget":
                    return args.length == 1 && (int) args[0] == InterfaceID.PohViewer.BOUNDARY ? dialog.get() : null;
                default:
                    return null;
            }
        });
        WorldView view = proxy(WorldView.class, Map.of("getPlane", 0));
        TileObject chair = proxy(TileObject.class, Map.of("getPlane", 0, "getWorldView", view,
            "getClickbox", new Rectangle(45, 45, 10, 10)));
        Fixture fixture = new Fixture(client);
        List<HouseUpgradesPlugin.Highlight> highlights = List.of(highlight(chair, "Chair"));

        dialog.set(proxy(Widget.class, Map.of("isHidden", false, "getBounds", new Rectangle(10, 10, 100, 100))));
        fixture.render(highlights);
        assertTrue(fixture.tooltips.getTooltips().isEmpty());

        dialog.set(proxy(Widget.class, Map.of("isHidden", false, "getBounds", new Rectangle(60, 60, 100, 100))));
        fixture.render(highlights);
        assertTrue(fixture.tooltip().startsWith("Chair"));

        dialog.set(proxy(Widget.class, Map.of("isHidden", true, "getBounds", new Rectangle(10, 10, 100, 100))));
        fixture.render(highlights);
        assertTrue(fixture.tooltip().startsWith("Chair"));
    }

    @Test
    public void aMouseOutsideTheViewportSkipsFurnitureClickboxProjections() throws Exception
    {
        AtomicReference<Point> mouse = new AtomicReference<>(new Point(-1, -1));
        Client client = proxy(Client.class, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getMouseCanvasPosition":
                    return mouse.get();
                case "isMenuOpen":
                    return false;
                case "getViewportWidth":
                    return 512;
                case "getViewportHeight":
                    return 334;
                case "getViewportXOffset":
                case "getViewportYOffset":
                    return 0;
                default:
                    return null;
            }
        });
        AtomicInteger projections = new AtomicInteger();
        WorldView view = proxy(WorldView.class, Map.of("getPlane", 0));
        TileObject outlined = proxy(TileObject.class, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getPlane":
                    return 0;
                case "getWorldView":
                    return view;
                case "getClickbox":
                    projections.incrementAndGet();
                    return new Rectangle(45, 45, 10, 10);
                default:
                    return null;
            }
        });
        List<HouseUpgradesPlugin.Highlight> highlights = new ArrayList<>();
        for (int position = 0; position < 100; position++)
        {
            highlights.add(highlight(outlined, "Chair"));
        }
        Fixture fixture = new Fixture(client);

        fixture.render(highlights);
        assertEquals(0, projections.get());
        mouse.set(new Point(600, 50));
        fixture.render(highlights);
        assertEquals(0, projections.get());

        mouse.set(new Point(50, 50));
        fixture.render(highlights);
        assertEquals(1, projections.get());
        assertTrue(fixture.tooltip().startsWith("Chair"));
    }

    @Test
    public void aModelMissStillDefersToRuneLiteWhenItsFallbackTileIsUnderTheMouse() throws Exception
    {
        for (Class<? extends TileObject> type : List.of(GroundObject.class, WallObject.class, DecorativeObject.class))
        {
            assertFallbackTileIsUsedOnlyForNullClickbox(type);
        }
    }

    private static void assertFallbackTileIsUsedOnlyForNullClickbox(Class<? extends TileObject> type)
        throws Exception
    {
        Client client = proxy(Client.class, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getMouseCanvasPosition": return new Point(50, 50);
                case "isMenuOpen": case "isGpu": return false;
                case "getViewportWidth": case "getScale": return 512;
                case "getViewportHeight": return 334;
                case "getViewportXOffset": case "getViewportYOffset":
                case "getCameraPitch": case "getCameraYaw":
                case "getCameraX": case "getCameraY": case "getCameraZ": return 0;
                default: return null;
            }
        });
        WorldView view = proxy(WorldView.class, Map.of("getPlane", 0, "isTopLevel", true));
        AABB bounds = proxy(AABB.class, Map.of("getCenterX", 0, "getCenterY", 0, "getCenterZ", 0,
            "getExtremeX", 32, "getExtremeY", 32, "getExtremeZ", 32));
        Model model = proxy(Model.class, Map.of("getAABB", bounds, "useBoundingBox", true,
            "getAnimationHeightOffset", 0, "getVerticesCount", 0,
            "getVerticesX", new float[0], "getVerticesY", new float[0], "getVerticesZ", new float[0]));
        AtomicReference<Polygon> tile = new AtomicReference<>();
        AtomicReference<Shape> clickbox = new AtomicReference<>(new Rectangle(240, 150, 30, 30));
        AtomicInteger clickboxCalls = new AtomicInteger();
        TileObject object = proxy(type, (self, method, args) ->
        {
            switch (method.getName())
            {
                case "getPlane": case "getX": case "getZ": case "getXOffset": case "getYOffset": return 0;
                case "getY": return 1024;
                case "getWorldView": return view;
                case "getRenderable": case "getRenderable1": return model;
                case "getCanvasTilePoly": return tile.get();
                case "getClickbox":
                    clickboxCalls.incrementAndGet();
                    return clickbox.get();
                default: return null;
            }
        });

        Fixture fixture = new Fixture(client);
        List<HouseUpgradesPlugin.Highlight> highlights = List.of(highlight(object, "Furniture"));
        fixture.render(highlights);
        assertEquals(0, clickboxCalls.get());
        assertTrue(fixture.tooltips.getTooltips().isEmpty());

        tile.set(new Polygon(new int[]{40, 60, 60, 40}, new int[]{40, 40, 60, 60}, 4));
        fixture.render(highlights);
        assertEquals(1, clickboxCalls.get());
        assertTrue(fixture.tooltips.getTooltips().isEmpty());

        clickbox.set(null);
        fixture.render(highlights);
        assertEquals(2, clickboxCalls.get());
        assertTrue(fixture.tooltip().startsWith("Furniture"));
    }

    private static final class Fixture
    {
        final TooltipManager tooltips = new TooltipManager();
        final HouseUpgradesOverlay overlay;
        private List<HouseUpgradesPlugin.Highlight> highlights = List.of();

        Fixture(Client client) throws Exception
        {
            HouseUpgradesPlugin plugin = new HouseUpgradesPlugin()
            {
                @Override
                List<Highlight> getHighlights()
                {
                    return highlights;
                }
            };
            Constructor<ModelOutlineRenderer> renderer = ModelOutlineRenderer.class.getDeclaredConstructor(Client.class);
            renderer.setAccessible(true);
            overlay = new HouseUpgradesOverlay(client, plugin, renderer.newInstance(client), tooltips);
        }

        void render(List<HouseUpgradesPlugin.Highlight> highlights)
        {
            this.highlights = highlights;
            tooltips.clear();
            overlay.render(null);
        }

        String tooltip()
        {
            return tooltips.getTooltips().get(0).getText();
        }
    }

    private static HouseUpgradesPlugin.Highlight highlight(TileObject object, String name) throws Exception
    {
        Constructor<HouseUpgradesPlugin.Highlight> constructor = HouseUpgradesPlugin.Highlight.class
            .getDeclaredConstructor(List.class, List.class, String.class, boolean.class);
        constructor.setAccessible(true);
        UpgradeEngine.Recipe recipe = new UpgradeEngine.Recipe(1, "Upgrade", Map.of(Skill.CONSTRUCTION, 10),
            Map.of(), -1, List.of(), false);
        UpgradeOption option = new UpgradeOption(name, recipe, false, false, false, "", List.of(), Map.of());
        return constructor.newInstance(List.of(object), List.of(option), name, false);
    }

    private static <T> T proxy(Class<T> type, Map<String, Object> values)
    {
        return proxy(type, (self, method, args) -> values.get(method.getName()));
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler)
    {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
            handler));
    }
}
