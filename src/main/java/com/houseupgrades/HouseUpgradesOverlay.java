package com.houseupgrades;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.Text;

final class HouseUpgradesOverlay extends Overlay
{
    private static final Color EMPTY = new Color(96, 165, 250);
    private static final Color UPGRADE = new Color(45, 212, 191);
    private static final Color REPLACEMENT = new Color(251, 191, 36);
    private static final int MAX_TOOLTIP_OPTIONS = 4;
    private static final int[] FURNITURE_DIALOGS = {
        InterfaceID.PohViewer.BOUNDARY,
        InterfaceID.PohFurnitureCreation.UNIVERSE,
        InterfaceID.PohFurnitureCreationMenu.UNIVERSE
    };

    private final Client client;
    private final HouseUpgradesPlugin plugin;
    private final ModelOutlineRenderer renderer;
    private final TooltipManager tooltips;
    private final FurnitureHoverBounds hoverBounds;
    private List<UpgradeOption> tooltipOptions;
    private String tooltipText;

    @Inject
    HouseUpgradesOverlay(Client client, HouseUpgradesPlugin plugin,
        ModelOutlineRenderer renderer, TooltipManager tooltips)
    {
        this.client = client;
        this.plugin = plugin;
        this.renderer = renderer;
        this.tooltips = tooltips;
        hoverBounds = new FurnitureHoverBounds(client);
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_SCENE);
    }

    @Override
    public Dimension render(Graphics2D graphics)
    {
        List<HouseUpgradesPlugin.Highlight> highlights = plugin.getHighlights();
        if (highlights.isEmpty())
        {
            return null;
        }

        Point mouse = client.getMouseCanvasPosition();
        boolean showTooltip = insideViewport(mouse) && !client.isMenuOpen() && !dialogCovers(mouse);
        HouseUpgradesPlugin.Highlight modelHover = null;
        HouseUpgradesPlugin.Highlight tileHover = null;
        for (HouseUpgradesPlugin.Highlight highlight : highlights)
        {
            Color color = highlight.empty ? EMPTY : (highlight.hasUpgrade ? UPGRADE : REPLACEMENT);
            for (TileObject object : highlight.objects)
            {
                WorldView worldView = object.getWorldView();
                if (worldView == null || object.getPlane() != worldView.getPlane())
                {
                    continue;
                }
                renderer.drawOutline(object, 2, color, 1);
                if (showTooltip && prefers(highlight, modelHover))
                {
                    boolean canFallback = modelHover == null && prefers(highlight, tileHover);
                    boolean tileHit = false;
                    if (hoverBounds.misses(object, worldView, mouse))
                    {
                        // The tile only counts when RuneLite returns no model clickbox.
                        if (!canFallback || !contains(object.getCanvasTilePoly(), mouse))
                        {
                            continue;
                        }
                        tileHit = true;
                    }
                    Shape clickbox = object.getClickbox();
                    if (contains(clickbox, mouse))
                    {
                        modelHover = highlight;
                    }
                    else if (clickbox == null && canFallback
                        && (tileHit || contains(object.getCanvasTilePoly(), mouse)))
                    {
                        tileHover = highlight;
                    }
                }
            }
        }
        HouseUpgradesPlugin.Highlight hovered = modelHover == null ? tileHover : modelHover;
        if (hovered != null)
        {
            if (tooltipOptions != hovered.options)
            {
                tooltipOptions = hovered.options;
                tooltipText = tooltip(tooltipOptions);
            }
            tooltips.add(new Tooltip(tooltipText));
        }
        return null;
    }

    private boolean insideViewport(Point mouse)
    {
        if (mouse == null || mouse.getX() < 0 || mouse.getY() < 0)
        {
            return false;
        }
        int x = mouse.getX() - client.getViewportXOffset();
        int y = mouse.getY() - client.getViewportYOffset();
        return x >= 0 && y >= 0 && x < client.getViewportWidth() && y < client.getViewportHeight();
    }

    private boolean dialogCovers(Point mouse)
    {
        for (int widgetId : FURNITURE_DIALOGS)
        {
            Widget dialog = client.getWidget(widgetId);
            if (dialog != null && !dialog.isHidden() && contains(dialog.getBounds(), mouse))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean prefers(HouseUpgradesPlugin.Highlight candidate, HouseUpgradesPlugin.Highlight hovered)
    {
        return hovered == null || hovered.empty && !candidate.empty;
    }

    private static boolean contains(Shape shape, Point mouse)
    {
        return shape != null && shape.contains(mouse.getX(), mouse.getY());
    }

    private static String tooltip(List<UpgradeOption> options)
    {
        StringBuilder text = new StringBuilder();
        text.append(Text.escapeJagex(options.get(0).currentName));
        int shown = Math.min(MAX_TOOLTIP_OPTIONS, options.size());
        for (int i = 0; i < shown; i++)
        {
            UpgradeOption option = options.get(i);
            int steps = option.steps.size();
            text.append("<br>");
            if (option.empty)
            {
                text.append(steps > 1 ? "<col=60a5fa>Build toward " : "<col=60a5fa>Build ");
            }
            else
            {
                text.append(option.replacement ? "<col=ffbf24>Replace with " : "<col=2dd4bf>Upgrade to ");
            }
            text.append(Text.escapeJagex(option.targetName))
                .append("</col> (level ")
                .append(option.requiredConstruction);
            if (steps > 1)
            {
                text.append(", ").append(steps).append(" steps");
            }
            text.append(")");
            if (option.empty && steps > 1)
            {
                UpgradeOption.Step first = option.steps.get(0);
                text.append(first.build ? "<br>First build " : "<br>First upgrade to ")
                    .append(Text.escapeJagex(first.title))
                    .append(" (level ").append(first.requiredConstruction).append(")");
            }
            if (!option.requirements.isEmpty())
            {
                text.append("<br>").append(Text.escapeJagex(option.requirements));
            }
            if (option.removeDecoration)
            {
                text.append("<br>Remove the decoration first");
            }
        }
        if (shown < options.size())
        {
            text.append("<br>").append(options.size() - shown).append(" more in House Upgrades");
        }
        return text.toString();
    }
}
