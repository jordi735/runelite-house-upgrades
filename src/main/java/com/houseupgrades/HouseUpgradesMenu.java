package com.houseupgrades;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;

final class HouseUpgradesMenu
{
    private static final String MENU_PREFIX = "[House Upgrades] ";
    private static final String PLAN_BEST_OPTION = MENU_PREFIX + "Plan best option";
    private static final String REMOVE_FROM_PLAN = MENU_PREFIX + "Remove from plan";
    private static final Set<MenuAction> NATIVE_OBJECT_OPTIONS = EnumSet.of(
        MenuAction.GAME_OBJECT_FIRST_OPTION,
        MenuAction.GAME_OBJECT_SECOND_OPTION,
        MenuAction.GAME_OBJECT_THIRD_OPTION,
        MenuAction.GAME_OBJECT_FOURTH_OPTION,
        MenuAction.GAME_OBJECT_FIFTH_OPTION,
        MenuAction.EXAMINE_OBJECT
    );

    private final Client client;

    @Inject
    HouseUpgradesMenu(Client client)
    {
        this.client = client;
    }

    void onMenuOpened(MenuOpened event, List<HouseUpgradesPlugin.Highlight> highlights,
        Function<String, ShoppingList.Entry> planEntry, BiConsumer<ShoppingList.Entry, Integer> setTarget)
    {
        if (highlights.isEmpty() || !inBuildingMode())
        {
            return;
        }

        WorldView view = client.getTopLevelWorldView();
        Scene scene = view == null ? null : view.getScene();
        if (scene == null)
        {
            return;
        }
        int plane = view.getPlane();

        Map<TileObject, HouseUpgradesPlugin.Highlight> byObject = new IdentityHashMap<>();
        for (HouseUpgradesPlugin.Highlight highlight : highlights)
        {
            if (highlight.slotId == null || highlight.slotId.isBlank())
            {
                continue;
            }
            for (TileObject object : highlight.objects)
            {
                HouseUpgradesPlugin.Highlight previous = byObject.put(object, highlight);
                if (previous != null && !previous.slotId.equals(highlight.slotId))
                {
                    return;
                }
            }
        }

        HouseUpgradesPlugin.Highlight selected = null;
        for (MenuEntry entry : event.getMenuEntries())
        {
            if (!NATIVE_OBJECT_OPTIONS.contains(entry.getType())
                || client.getWorldView(entry.getWorldViewId()) != view)
            {
                continue;
            }
            Tile tile = findTile(scene, plane, entry.getParam0(), entry.getParam1());
            if (tile == null)
            {
                continue;
            }

            TileObject object = resolveObject(tile, view, plane, entry);
            HouseUpgradesPlugin.Highlight matched = byObject.get(object);
            if (matched == null)
            {
                continue;
            }
            if (selected != null && !selected.slotId.equals(matched.slotId))
            {
                return;
            }
            selected = matched;
        }

        if (selected == null)
        {
            return;
        }

        String slotId = selected.slotId;
        ShoppingList.Entry entry = planEntry.apply(slotId);
        if (entry == null || !slotId.equals(entry.slotId) || entry.options.isEmpty())
        {
            return;
        }

        Consumer<Integer> selectTarget = targetRowId ->
        {
            if (inBuildingMode() && client.getTopLevelWorldView() == view && view.getScene() == scene
                && view.getPlane() == plane)
            {
                setTarget.accept(entry, targetRowId);
            }
        };
        addPlanActions(client.getMenu(), entry, selectTarget);
    }

    private static void addPlanActions(Menu menu, ShoppingList.Entry entry, Consumer<Integer> selectTarget)
    {
        // The opened menu is ordered bottom-first. Leave Cancel at the bottom
        // and leave the default action at the top.
        MenuEntry[] entries = menu.getMenuEntries();
        if (entries.length == 0 || entries.length == 1 && entries[0].getType() == MenuAction.CANCEL)
        {
            return;
        }
        int index = entries[0].getType() == MenuAction.CANCEL ? 1 : 0;
        String slotName = Text.escapeJagex(entry.title);
        if (entry.selectedTargetRowId != null)
        {
            planAction(menu, index++, REMOVE_FROM_PLAN, slotName).onClick(ignored -> selectTarget.accept(null));
        }

        int bestTarget = entry.options.get(0).targetRowId;
        Menu choices = planAction(menu, index, PLAN_BEST_OPTION, slotName)
            .onClick(ignored -> selectTarget.accept(bestTarget))
            .createSubMenu();
        // Submenus also render bottom-first, so append the options in reverse display order.
        for (int i = entry.options.size() - 1; i >= 0; i--)
        {
            ShoppingList.Option option = entry.options.get(i);
            planAction(choices, -1, targetLabel(option, entry.selectedTargetRowId), "")
                .onClick(ignored -> selectTarget.accept(option.targetRowId));
        }
    }

    private static MenuEntry planAction(Menu menu, int index, String option, String target)
    {
        return menu.createMenuEntry(index)
            .setOption(ColorUtil.wrapWithColorTag(option, ColorScheme.BRAND_ORANGE))
            .setTarget(target)
            .setType(MenuAction.RUNELITE_LOW_PRIORITY)
            .setForceLeftClick(false);
    }

    private static String targetLabel(ShoppingList.Option option, Integer selectedTarget)
    {
        String action = option.empty ? "Build " : option.replacement ? "Replace with " : "Upgrade to ";
        String planned = selectedTarget != null && selectedTarget == option.targetRowId ? " · Planned" : "";
        return action + Text.escapeJagex(option.title) + " (Lv. " + option.requiredConstruction + ")" + planned;
    }

    private boolean inBuildingMode()
    {
        return client.getGameState() == GameState.LOGGED_IN
            && client.getVarbitValue(VarbitID.POH_BUILDING_MODE) == 1;
    }

    private static Tile findTile(Scene scene, int plane, int x, int y)
    {
        Tile[][][] tiles = scene.getTiles();
        if (plane < 0 || plane >= tiles.length || x < 0 || x >= tiles[plane].length
            || y < 0 || y >= tiles[plane][x].length)
        {
            return null;
        }
        return tiles[plane][x][y];
    }

    private TileObject resolveObject(Tile tile, WorldView view, int plane, MenuEntry entry)
    {
        List<TileObject> occupants = new ArrayList<>();
        occupants.add(tile.getGroundObject());
        occupants.add(tile.getDecorativeObject());
        occupants.add(tile.getWallObject());
        Collections.addAll(occupants, tile.getGameObjects());

        TileObject match = null;
        for (TileObject object : occupants)
        {
            if (object == null || object.getWorldView() != view || object.getPlane() != plane
                || !matchesMenuId(object, entry))
            {
                continue;
            }
            if (match != null && match != object)
            {
                return null;
            }
            match = object;
        }
        return match;
    }

    private boolean matchesMenuId(TileObject object, MenuEntry entry)
    {
        int objectId = object.getId();
        // Normal object options use the base ID. Examine uses the active transformed ID.
        if (entry.getType() == MenuAction.EXAMINE_OBJECT)
        {
            ObjectComposition definition = client.getObjectDefinition(objectId);
            if (definition != null && definition.getImpostorIds() != null)
            {
                ObjectComposition active = definition.getImpostor();
                return active != null && active.getId() == entry.getIdentifier();
            }
        }
        return objectId == entry.getIdentifier();
    }
}
