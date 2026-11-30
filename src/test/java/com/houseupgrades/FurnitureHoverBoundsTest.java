package com.houseupgrades;

import java.awt.Rectangle;
import java.awt.Shape;
import java.lang.reflect.Proxy;
import java.util.Map;
import net.runelite.api.AABB;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import org.junit.Test;

import static java.util.Map.entry;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FurnitureHoverBoundsTest
{
    private static final int LOCAL_X = 2625;
    private static final int LOCAL_Y = 1998;
    private final WorldView view = proxy(WorldView.class, Map.of("isTopLevel", true));

    @Test
    public void integerClippingCanKeepAHoverPixelOutsideTheProjectedHull()
    {
        Client client = client(true, 1674, 1100, 21, 779);
        Model model = mesh(false);
        GroundObject object = object(model);
        Point mouse = new Point(566, 581);
        // The face rectangle union retains a pixel left of the hull after integer clipping.
        Shape hull = Perspective.getClickbox(client, view, mesh(true), 0, LOCAL_X, LOCAL_Y, 0);
        Shape clickbox = Perspective.getClickbox(client, view, model, 0, LOCAL_X, LOCAL_Y, 0);
        assertTrue(mouse.getX() < hull.getBounds().x);
        assertTrue(clickbox.contains(mouse.getX(), mouse.getY()));

        FurnitureHoverBounds bounds = new FurnitureHoverBounds(client);
        assertFalse(bounds.misses(object, view, mouse));
        assertTrue(bounds.misses(object, view, new Point(500, 581)));
    }

    @Test
    public void clippedAndVeryLargeProjectionsDeferToRuneLite()
    {
        GroundObject object = object(mesh(false));
        Point mouse = new Point(10, 10);
        FurnitureHoverBounds clipped = new FurnitureHoverBounds(client(true, LOCAL_Y - 50, 0, 0, 779));
        FurnitureHoverBounds veryLarge = new FurnitureHoverBounds(client(true, 1674, 1100, 21, 50_000));
        assertFalse(clipped.misses(object, view, mouse));
        assertFalse(veryLarge.misses(object, view, mouse));
    }

    @Test
    public void aSingleWallModelUsesTheNativeClickboxPose()
    {
        Client client = client(true, 1674, 1100, 21, 779);
        Model model = mesh(false);
        WallObject wall = proxy(WallObject.class, Map.of("getRenderable1", model,
            "getX", LOCAL_X, "getY", LOCAL_Y, "getZ", 0));
        Point mouse = new Point(566, 581);
        Shape clickbox = Perspective.getClickbox(client, view, model, 0, LOCAL_X, LOCAL_Y, 0);
        assertTrue(clickbox.contains(mouse.getX(), mouse.getY()));

        FurnitureHoverBounds bounds = new FurnitureHoverBounds(client);
        assertFalse(bounds.misses(wall, view, mouse));
        assertTrue(bounds.misses(wall, view, new Point(500, 581)));
    }

    @Test
    public void aSingleDecorativeModelUsesBothPrimaryOffsets()
    {
        Model model = mesh(false);
        int offsetX = 110;
        int offsetY = -175;
        DecorativeObject decoration = proxy(DecorativeObject.class, Map.of("getRenderable", model,
            "getX", LOCAL_X - offsetX, "getY", LOCAL_Y - offsetY, "getZ", 0,
            "getXOffset", offsetX, "getYOffset", offsetY));
        for (boolean gpu : new boolean[]{false, true})
        {
            Client client = client(gpu, 1674, 1100, 21, 779);
            Point mouse = new Point(gpu ? 566 : 565, 581);
            Shape clickbox = Perspective.getClickbox(client, view, model, 0, LOCAL_X, LOCAL_Y, 0);
            assertTrue(clickbox.contains(mouse.getX(), mouse.getY()));

            FurnitureHoverBounds bounds = new FurnitureHoverBounds(client);
            assertFalse(bounds.misses(decoration, view, mouse));
            assertTrue(bounds.misses(decoration, view, new Point(500, 581)));
        }
    }

    @Test
    public void theNativeClickboxCanContainTheLeftEdgeOfTheProjectedBounds()
    {
        Client client = proxy(Client.class, Map.ofEntries(entry("isGpu", false),
            entry("getCameraX", 0), entry("getCameraY", 0), entry("getCameraZ", 0),
            entry("getCameraPitch", 0), entry("getCameraYaw", 0), entry("getScale", 512),
            entry("getViewportXOffset", 0), entry("getViewportYOffset", 0),
            entry("getViewportWidth", 512), entry("getViewportHeight", 334)));
        AABB box = proxy(AABB.class, Map.of("getCenterX", 0, "getCenterY", 0, "getCenterZ", 0,
            "getExtremeX", 32, "getExtremeY", 32, "getExtremeZ", 32));
        Model model = proxy(Model.class, Map.of("getAABB", box, "useBoundingBox", true));
        WallObject wall = proxy(WallObject.class, Map.of("getRenderable1", model, "getX", 0, "getY", 1024, "getZ", 0));
        Shape clickbox = Perspective.getClickbox(client, view, model, 0, wall.getX(), wall.getY(), wall.getZ());
        Rectangle boxOnCanvas = clickbox.getBounds();
        Point mouse = new Point(boxOnCanvas.x, (int) boxOnCanvas.getCenterY());

        assertTrue(clickbox.contains(mouse.getX(), mouse.getY()));
        assertFalse(new FurnitureHoverBounds(client).misses(wall, view, mouse));
    }

    @Test
    public void secondPartsAndWrappedModelsDeferToRuneLite()
    {
        FurnitureHoverBounds bounds = new FurnitureHoverBounds(client(true, 1674, 1100, 21, 779));
        Point mouse = new Point(500, 581);
        Model model = mesh(false);
        Renderable wrapped = proxy(Renderable.class, Map.of("getModel", model));
        WallObject compoundWall = proxy(WallObject.class, Map.of("getRenderable1", model,
            "getRenderable2", model, "getX", LOCAL_X, "getY", LOCAL_Y, "getZ", 0));
        DecorativeObject compoundDecoration = proxy(DecorativeObject.class, Map.of("getRenderable", model,
            "getRenderable2", model, "getX", LOCAL_X, "getY", LOCAL_Y, "getZ", 0,
            "getXOffset", 0, "getYOffset", 0));
        WallObject wrappedWall = proxy(WallObject.class, Map.of("getRenderable1", wrapped,
            "getX", LOCAL_X, "getY", LOCAL_Y, "getZ", 0));
        DecorativeObject wrappedDecoration = proxy(DecorativeObject.class, Map.of("getRenderable", wrapped,
            "getX", LOCAL_X, "getY", LOCAL_Y, "getZ", 0, "getXOffset", 0, "getYOffset", 0));

        assertFalse(bounds.misses(compoundWall, view, mouse));
        assertFalse(bounds.misses(compoundDecoration, view, mouse));
        assertFalse(bounds.misses(wrappedWall, view, mouse));
        assertFalse(bounds.misses(wrappedDecoration, view, mouse));
    }

    private GroundObject object(Model model)
    {
        return proxy(GroundObject.class, Map.of("getRenderable", model, "getX", LOCAL_X, "getY", LOCAL_Y, "getZ", 0));
    }

    private static Model mesh(boolean boundingOnly)
    {
        AABB box = proxy(AABB.class, Map.of("getCenterX", 0, "getCenterY", -69, "getCenterZ", -11,
            "getExtremeX", 64, "getExtremeY", 70, "getExtremeZ", 46));
        // Three synthetic triangles plus an unused vertex to complete the bounds.
        return proxy(Model.class, Map.ofEntries(entry("getAABB", box), entry("useBoundingBox", boundingOnly),
            entry("getVerticesCount", 10), entry("getVerticesX", new float[]{-64, -1, 9, -24, -12, 38, 20, 40, -43, 64}),
            entry("getVerticesY", new float[]{1, -81, -43, -122, -99, -55, -57, -46, -6, -139}),
            entry("getVerticesZ", new float[]{35, -20, 31, -10, -13, -3, -26, -30, -15, 0}),
            entry("getFaceCount", 3), entry("getFaceIndices1", new int[]{0, 3, 6}),
            entry("getFaceIndices2", new int[]{1, 4, 7}), entry("getFaceIndices3", new int[]{2, 5, 8}),
            entry("getFaceColors3", new int[3])));
    }

    private static Client client(boolean gpu, int cameraY, int pitch, int yaw, int scale)
    {
        return proxy(Client.class, Map.ofEntries(entry("isGpu", gpu),
            entry("getCameraX", 2465), entry("getCameraY", cameraY), entry("getCameraZ", -350),
            entry("getCameraPitch", pitch), entry("getCameraYaw", yaw), entry("getCameraFpX", 2465f),
            entry("getCameraFpY", (float) cameraY), entry("getCameraFpZ", -350f),
            entry("getCameraFpPitch", (float) (pitch * Perspective.UNIT14)),
            entry("getCameraFpYaw", (float) (yaw * Perspective.UNIT14)), entry("getViewportXOffset", 19),
            entry("getViewportYOffset", 10), entry("getViewportWidth", 769), entry("getViewportHeight", 572),
            entry("getScale", scale)));
    }

    private static <T> T proxy(Class<T> type, Map<String, Object> values)
    {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
            (self, method, args) -> values.get(method.getName())));
    }
}
