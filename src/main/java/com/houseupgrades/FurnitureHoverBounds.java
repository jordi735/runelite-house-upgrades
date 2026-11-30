package com.houseupgrades;

import net.runelite.api.AABB;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;

final class FurnitureHoverBounds
{
    // Perspective.getClickbox expands each projected triangle by five pixels.
    private static final int FACE_PADDING = 5;
    // Leave room for the clipper's signed int cross products, including face padding.
    private static final int SAFE_PROJECTION_LIMIT = 8192;

    private final Client client;
    private final float[] cornerX = new float[8];
    private final float[] cornerY = new float[8];
    private final float[] cornerZ = new float[8];
    private int[] canvasX = new int[8];
    private int[] canvasY = new int[8];

    FurnitureHoverBounds(Client client)
    {
        this.client = client;
    }

    // A false result leaves the hover decision to RuneLite.
    boolean misses(TileObject object, WorldView view, Point mouse)
    {
        Renderable renderable;
        int orientation = 0;
        int offsetX = 0;
        int offsetY = 0;
        if (object instanceof GameObject)
        {
            GameObject game = (GameObject) object;
            renderable = game.getRenderable();
            orientation = game.getModelOrientation();
        }
        else if (object instanceof GroundObject)
        {
            renderable = ((GroundObject) object).getRenderable();
        }
        else if (object instanceof WallObject)
        {
            WallObject wall = (WallObject) object;
            if (wall.getRenderable2() != null)
            {
                return false;
            }
            renderable = wall.getRenderable1();
        }
        else if (object instanceof DecorativeObject)
        {
            DecorativeObject decoration = (DecorativeObject) object;
            if (decoration.getRenderable2() != null)
            {
                return false;
            }
            renderable = decoration.getRenderable();
            // The primary clickbox is offset in the tile plane.
            offsetX = decoration.getXOffset();
            offsetY = decoration.getYOffset();
        }
        else
        {
            return false;
        }
        if (!(renderable instanceof Model) || !view.isTopLevel())
        {
            return false;
        }

        return missesModel((Model) renderable, orientation, object.getX() + offsetX, object.getY() + offsetY,
            object.getZ(), view, mouse);
    }

    private boolean missesModel(Model model, int orientation, int x, int y, int z, WorldView view, Point mouse)
    {
        AABB bounds = model.getAABB(orientation);
        if (bounds == null)
        {
            return false;
        }
        // Match the axes used by Perspective.getClickbox.
        fillCorners(cornerX, bounds.getCenterX(), bounds.getExtremeX(), 1);
        fillCorners(cornerY, bounds.getCenterZ(), bounds.getExtremeZ(), 2);
        fillCorners(cornerZ, bounds.getCenterY(), bounds.getExtremeY(), 4);
        Perspective.modelToCanvas(client, view, cornerX.length, x, y, z, 0,
            cornerX, cornerY, cornerZ, canvasX, canvasY);
        if (!missesProjection(cornerX.length, mouse, 0))
        {
            return false;
        }
        if (model.useBoundingBox())
        {
            return true;
        }

        // Native integer clipping can round outside the hull. The clipped result is
        // still within the bounds of its input face rectangles if arithmetic is safe.
        int count = model.getVerticesCount();
        if (count == 0)
        {
            return false;
        }
        if (canvasX.length < count)
        {
            canvasX = new int[count];
            canvasY = new int[count];
        }
        Perspective.modelToCanvas(client, view, count, x, y, z, orientation,
            model.getVerticesX(), model.getVerticesZ(), model.getVerticesY(), canvasX, canvasY);
        return missesProjection(count, mouse, FACE_PADDING);
    }

    private boolean missesProjection(int count, Point mouse, int padding)
    {
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int i = 0; i < count; i++)
        {
            int x = canvasX[i];
            int y = canvasY[i];
            if (x < -SAFE_PROJECTION_LIMIT || x > SAFE_PROJECTION_LIMIT
                || y < -SAFE_PROJECTION_LIMIT || y > SAFE_PROJECTION_LIMIT)
            {
                // Delegate clipped vertices and large projections to RuneLite.
                return false;
            }
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        return mouse.getX() < minX - padding || mouse.getX() > maxX + padding
            || mouse.getY() < minY - padding || mouse.getY() > maxY + padding;
    }

    private static void fillCorners(float[] axis, int center, int extent, int bit)
    {
        for (int corner = 0; corner < axis.length; corner++)
        {
            axis[corner] = (corner & bit) == 0 ? center - extent : center + extent;
        }
    }
}
