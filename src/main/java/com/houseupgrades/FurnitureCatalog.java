package com.houseupgrades;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.Skill;
import net.runelite.api.gameval.DBTableID;
import net.runelite.api.gameval.DBTableID.Furniture;
import net.runelite.api.gameval.DBTableID.PohHotspot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class FurnitureCatalog
{
    private static final Logger LOG = LoggerFactory.getLogger(FurnitureCatalog.class);

    // These cache rows point to the destination itself or to a different fish.
    // The native source objects have an Upgrade option for the same trophy.
    private static final Map<Integer, Integer> UPGRADE_SOURCE_CORRECTIONS = Map.of(
        Furniture.Row.POH_TROPHY_BASILISK_GILDED, Furniture.Row.POH_TROPHY_BASILISK_MAHOGANY,
        Furniture.Row.POH_TROPHY_SWORDFISH_MAHOGANY, Furniture.Row.POH_TROPHY_SWORDFISH);

    private final Map<Integer, List<Placement>> placements;
    private final List<Rule> rules;

    private FurnitureCatalog(Map<Integer, List<Placement>> placements, List<Rule> rules)
    {
        this.placements = placements;
        this.rules = List.copyOf(rules);
    }

    static FurnitureCatalog load()
    {
        Map<Integer, List<Placement>> placements = new HashMap<>();
        readResource("/poh-furniture-catalog.tsv", "objectId\thotspotId\trowId\tgroupByRoom\tremoveDecoration\troomId", cells ->
        {
            int objectId = Integer.parseInt(cells[0]);
            Placement placement = new Placement(Integer.parseInt(cells[1]),
                Integer.parseInt(cells[2]), parseBoolean(cells[3]), parseBoolean(cells[4]),
                Integer.parseInt(cells[5]));
            placements.computeIfAbsent(objectId, ignored -> new ArrayList<>()).add(placement);
        });
        readResource("/poh-empty-hotspots.tsv", "objectId\thotspotId\tgroupByRoom\troomId\tname", cells ->
        {
            int objectId = Integer.parseInt(cells[0]);
            Placement placement = new Placement(Integer.parseInt(cells[1]), 0,
                parseBoolean(cells[2]), false, Integer.parseInt(cells[3]), cells[4]);
            placements.computeIfAbsent(objectId, ignored -> new ArrayList<>()).add(placement);
        });
        placements.replaceAll((objectId, matches) -> List.copyOf(matches));

        List<Rule> rules = new ArrayList<>();
        readResource("/poh-furniture-rules.tsv",
            "hotspotId\trowId\tprogression\tsawEligible\tofferReplacement\teventRewardRequired\tinstalledRowId",
            cells -> rules.add(new Rule(Integer.parseInt(cells[0]), Integer.parseInt(cells[1]),
                cells[2], parseBoolean(cells[3]), parseBoolean(cells[4]), parseBoolean(cells[5]),
                Integer.parseInt(cells[6]))));
        return new FurnitureCatalog(Map.copyOf(placements), rules);
    }

    List<Placement> matches(int objectId)
    {
        return placements.getOrDefault(objectId, List.of());
    }

    UpgradeEngine readRecipes(Client client)
    {
        Map<Integer, List<Integer>> hotspotRows = new HashMap<>();
        List<UpgradeEngine.Recipe> recipes = new ArrayList<>();
        Set<Integer> hotspotIds = new TreeSet<>();
        Set<Integer> furnitureRows = new TreeSet<>();
        for (Rule rule : rules)
        {
            hotspotIds.add(rule.hotspotId);
            furnitureRows.add(rule.rowId);
        }
        for (int hotspot : hotspotIds)
        {
            try
            {
                if (client.getDBRowConfig(hotspot).getTableID() == DBTableID.PohHotspot.ID)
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
        if (client.getDBRowConfig(row).getTableID() != DBTableID.Furniture.ID)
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
        Skill[] skills = Skill.values();
        for (int i = 0; i < stats.size(); i++)
        {
            int stat = stats.get(i);
            if (stat >= 0 && stat < skills.length && required.get(i) > 0)
            {
                // The scrying pool scroll retains its old level before the hotfixed one.
                levels.put(skills[stat], required.get(i));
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
        List<Integer> absolute = integers(client, row, Furniture.COL_UPGRADE_SOURCE_ABSOLUTE, 0)
            .stream().filter(source -> source >= 0).collect(Collectors.toList());
        boolean hidden = firstInteger(client, row, Furniture.COL_HIDDEN_IN_BUILD_MENU, 0) == 1;
        return new UpgradeEngine.Recipe(row, (String) names[0], levels, materials, relative, absolute, hidden);
    }

    private static List<Integer> integers(Client client, int row, int column, int tupleIndex)
    {
        Object[] values = client.getDBTableField(row, column, tupleIndex);
        if (values == null)
        {
            return List.of();
        }
        return Arrays.stream(values).map(Integer.class::cast).collect(Collectors.toList());
    }

    private static int firstInteger(Client client, int row, int column, int fallback)
    {
        List<Integer> values = integers(client, row, column, 0);
        return values.isEmpty() ? fallback : values.get(0);
    }

    private static void readResource(String resource, String header, Consumer<String[]> consume)
    {
        InputStream stream = FurnitureCatalog.class.getResourceAsStream(resource);
        if (stream == null)
        {
            throw new IllegalStateException("Missing furniture data " + resource);
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)))
        {
            int columns = header.split("\t").length;
            boolean headerRead = false;
            int lineNumber = 0;
            for (String line; (line = reader.readLine()) != null; )
            {
                lineNumber++;
                if (line.isBlank() || line.startsWith("#"))
                {
                    continue;
                }
                if (!headerRead)
                {
                    if (!header.equals(line))
                    {
                        throw new IllegalArgumentException("Unknown catalog format in " + resource);
                    }
                    headerRead = true;
                    continue;
                }

                String[] fields = line.split("\t", -1);
                try
                {
                    if (fields.length != columns)
                    {
                        throw new IllegalArgumentException("Wrong number of columns");
                    }
                    consume.accept(fields);
                }
                catch (IllegalArgumentException error)
                {
                    throw new IllegalArgumentException(resource + " line " + lineNumber, error);
                }
            }
            if (!headerRead)
            {
                throw new IllegalArgumentException("Missing catalog header in " + resource);
            }
        }
        catch (IOException error)
        {
            throw new UncheckedIOException("Reading " + resource, error);
        }
    }

    private static boolean parseBoolean(String value)
    {
        if ("true".equals(value) || "false".equals(value))
        {
            return Boolean.parseBoolean(value);
        }
        throw new IllegalArgumentException("Unknown boolean: " + value);
    }

    static final class Placement
    {
        final int hotspotId;
        final int rowId;
        final boolean groupByRoom;
        final boolean removeDecoration;
        final int roomId;
        final String emptyName;

        Placement(int hotspotId, int rowId, boolean groupByRoom,
            boolean removeDecoration, int roomId)
        {
            this(hotspotId, rowId, groupByRoom, removeDecoration, roomId, "");
        }

        Placement(int hotspotId, int rowId, boolean groupByRoom,
            boolean removeDecoration, int roomId, String emptyName)
        {
            this.hotspotId = hotspotId;
            this.rowId = rowId;
            this.groupByRoom = groupByRoom;
            this.removeDecoration = removeDecoration;
            this.roomId = roomId;
            this.emptyName = emptyName;
        }
    }

    static final class Rule
    {
        final int hotspotId;
        final int rowId;
        final String progression;
        final boolean sawEligible;
        final boolean offerReplacement;
        final boolean eventRewardRequired;
        final int installedRowId;
        final int sourceRowOverride;

        Rule(int hotspotId, int rowId, String progression, boolean sawEligible, boolean offerReplacement,
            boolean eventRewardRequired, int installedRowId)
        {
            this.hotspotId = hotspotId;
            this.rowId = rowId;
            this.progression = progression;
            this.sawEligible = sawEligible;
            this.offerReplacement = offerReplacement;
            this.eventRewardRequired = eventRewardRequired;
            this.installedRowId = installedRowId;
            sourceRowOverride = UPGRADE_SOURCE_CORRECTIONS.getOrDefault(rowId, 0);
        }
    }
}
