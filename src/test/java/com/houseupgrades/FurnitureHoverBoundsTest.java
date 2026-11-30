package com.houseupgrades;

import java.awt.Shape;
import java.lang.reflect.Proxy;
import java.util.Map;
import net.runelite.api.AABB;
import net.runelite.api.Client;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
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
        Client client = client(1674, 1100, 21, 779);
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
        FurnitureHoverBounds clipped = new FurnitureHoverBounds(client(LOCAL_Y - 50, 0, 0, 779));
        FurnitureHoverBounds veryLarge = new FurnitureHoverBounds(client(1674, 1100, 21, 50_000));
        assertFalse(clipped.misses(object, view, mouse));
        assertFalse(veryLarge.misses(object, view, mouse));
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

    private static Client client(int cameraY, int pitch, int yaw, int scale)
    {
        return proxy(Client.class, Map.ofEntries(entry("isGpu", true), entry("getCameraFpX", 2465f),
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
