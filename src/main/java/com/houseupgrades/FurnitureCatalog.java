package com.houseupgrades;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.runelite.api.Client;
import net.runelite.api.gameval.DBTableID.Furniture;

final class FurnitureCatalog
{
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
        return FurnitureRecipeReader.read(client, rules);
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
