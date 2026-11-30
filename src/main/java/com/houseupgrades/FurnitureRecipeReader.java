package com.houseupgrades;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.runelite.api.Client;
import net.runelite.api.Skill;
import net.runelite.api.gameval.DBTableID.Furniture;
import net.runelite.api.gameval.DBTableID.PohHotspot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class FurnitureRecipeReader
{
    private static final Logger LOG = LoggerFactory.getLogger(FurnitureRecipeReader.class);
    private static final Skill[] SKILLS = Skill.values();

    private FurnitureRecipeReader()
    {
    }

    static UpgradeEngine read(Client client, List<FurnitureCatalog.Rule> rules)
    {
        Map<Integer, List<Integer>> hotspotRows = new HashMap<>();
        List<UpgradeEngine.Recipe> recipes = new ArrayList<>();
        Set<Integer> hotspotIds = new TreeSet<>();
        Set<Integer> furnitureRows = new TreeSet<>();
        for (FurnitureCatalog.Rule rule : rules)
        {
            hotspotIds.add(rule.hotspotId);
            furnitureRows.add(rule.rowId);
        }
        for (int hotspot : hotspotIds)
        {
            try
            {
                if (client.getDBRowConfig(hotspot).getTableID() == PohHotspot.ID)
                {
                    hotspotRows.put(hotspot, integers(client, hotspot, PohHotspot.COL_BUILDDATA, 0));
                }
            }
            catch (RuntimeException error)
            {
                LOG.debug("Could not read POH hotspot {}", hotspot, error);
            }
        }
        for (int row : furnitureRows)
        {
            try
            {
                UpgradeEngine.Recipe recipe = readRecipe(client, row);
                if (recipe != null)
                {
                    recipes.add(recipe);
                }
            }
            catch (RuntimeException error)
            {
                LOG.debug("Could not read furniture recipe {}", row, error);
            }
        }
        if (recipes.size() != furnitureRows.size() || hotspotRows.size() != hotspotIds.size())
        {
            LOG.warn("POH data read {} of {} furniture rows and {} of {} hotspots",
                recipes.size(), furnitureRows.size(), hotspotRows.size(), hotspotIds.size());
        }
        return new UpgradeEngine(hotspotRows, recipes, rules);
    }

    private static UpgradeEngine.Recipe readRecipe(Client client, int row)
    {
        if (client.getDBRowConfig(row).getTableID() != Furniture.ID)
        {
            return null;
        }

        Object[] names = client.getDBTableField(row, Furniture.COL_NAME, 0);
        if (names == null || names.length == 0 || !(names[0] instanceof String)
            || ((String) names[0]).isBlank())
        {
            return null;
        }

        List<Integer> stats = integers(client, row, Furniture.COL_LEVEL_REQUIREMENT, 0);
        List<Integer> required = integers(client, row, Furniture.COL_LEVEL_REQUIREMENT, 1);
        List<Integer> items = integers(client, row, Furniture.COL_MATERIAL_COST, 0);
        List<Integer> quantities = integers(client, row, Furniture.COL_MATERIAL_COST, 1);
        if (stats.size() != required.size() || items.size() != quantities.size())
        {
            return null;
        }
        Map<Skill, Integer> levels = new EnumMap<>(Skill.class);
        for (int i = 0; i < stats.size(); i++)
        {
            int stat = stats.get(i);
            if (stat >= 0 && stat < SKILLS.length && required.get(i) > 0)
            {
                // The scrying pool scroll retains its old level before the hotfixed one.
                levels.put(SKILLS[stat], required.get(i));
            }
            else if (required.get(i) > 0)
            {
                return null;
            }
        }

        Map<Integer, Integer> materials = new LinkedHashMap<>();
        for (int i = 0; i < items.size(); i++)
        {
            if (items.get(i) >= 0 && quantities.get(i) > 0)
            {
                materials.merge(items.get(i), quantities.get(i), Integer::sum);
            }
        }

        int relative = firstInteger(client, row, Furniture.COL_UPGRADE_SOURCE_RELATIVE, -1);
        List<Integer> absolute = new ArrayList<>();
        for (int source : integers(client, row, Furniture.COL_UPGRADE_SOURCE_ABSOLUTE, 0))
        {
            if (source >= 0)
            {
                absolute.add(source);
            }
        }
        boolean hidden = firstInteger(client, row, Furniture.COL_HIDDEN_IN_BUILD_MENU, 0) == 1;
        return new UpgradeEngine.Recipe(row, (String) names[0], levels, materials, relative, absolute, hidden);
    }

    private static List<Integer> integers(Client client, int row, int column, int tupleIndex)
    {
        Object[] values = client.getDBTableField(row, column, tupleIndex);
        if (values == null || values.length == 0)
        {
            return List.of();
        }
        List<Integer> numbers = new ArrayList<>(values.length);
        for (Object value : values)
        {
            numbers.add((Integer) value);
        }
        return numbers;
    }

    private static int firstInteger(Client client, int row, int column, int fallback)
    {
        // Apply the same type check to the entire column, even when only the first value is used.
        List<Integer> values = integers(client, row, column, 0);
        return values.isEmpty() ? fallback : values.get(0);
    }
}
