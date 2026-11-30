package com.houseupgrades;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.dbtable.DBRowConfig;
import net.runelite.api.gameval.DBTableID.Furniture;
import net.runelite.api.gameval.DBTableID.PohHotspot;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.ObjectID;
import org.junit.BeforeClass;
import org.junit.Test;

public class FurnitureRecipeIntegrationTest
{
    private static JsonObject pinnedRows;
    private static FurnitureCatalog catalog;
    private static UpgradeEngine engine;

    @BeforeClass
    public static void readPinnedRecipes() throws Exception
    {
        // The catalog generator captures these DB rows from the same Jagex cache as the shipped mappings.
        try (InputStreamReader reader = new InputStreamReader(Objects.requireNonNull(
            FurnitureRecipeIntegrationTest.class.getResourceAsStream("/poh-recipe-fixture.json")),
            StandardCharsets.UTF_8))
        {
            pinnedRows = new JsonParser().parse(reader).getAsJsonObject();
        }
        catalog = FurnitureCatalog.load();
        engine = catalog.readRecipes(cacheClient(pinnedRows));
    }

    @Test
    public void bossLairDisplayAcceptsTheCrystalSawAndStacksWithStew()
    {
        int spot = ObjectID.POH_ACHIEVEMENT_HOTSPOT_LAIR;
        int display = Furniture.Row.POH_ACHIEVEMENTGALLERY_BOSSLAIR_BLANK;
        assertTrue(options(spot, 84, false, 0).isEmpty());
        assertTrue(options(spot, 83, true, 0).isEmpty());
        assertTrue(options(spot, 79, true, 4).isEmpty());
        assertEquals(Set.of(display), targets(options(spot, 79, true, 5)));
        assertEquals(Set.of(display), targets(options(spot, 87, false, 0)));

        List<UpgradeOption> sawOptions = options(spot, 84, true, 0);
        assertEquals(Set.of(display), targets(sawOptions));
        assertEquals(Map.of(ItemID.PLANK_MAHOGANY, 10, ItemID.MOLTEN_GLASS, 5, ItemID.STEEL_BAR, 4),
            sawOptions.get(0).materials);
    }

    @Test
    public void scalarRecipeColumnsValidateEveryValueBeforeUsingTheFirst()
    {
        int display = Furniture.Row.POH_ACHIEVEMENTGALLERY_BOSSLAIR_BLANK;
        JsonObject rows = pinnedRows.deepCopy();
        JsonObject recipe = rows.getAsJsonArray(Integer.toString(display)).get(1).getAsJsonObject();
        String column = Integer.toString(Furniture.COL_HIDDEN_IN_BUILD_MENU);
        FurnitureCatalog.Placement lair = placement(ObjectID.POH_ACHIEVEMENT_HOTSPOT_LAIR);

        recipe.add(column, new JsonParser().parse("[[0], [null]]"));
        UpgradeEngine valid = catalog.readRecipes(cacheClient(rows));
        assertEquals(Set.of(display), targets(valid.options(lair, 99, skill -> 99, false, 0, false, Set.of(), false)));

        recipe.add(column, new JsonParser().parse("[[0], [\"invalid\"]]"));
        UpgradeEngine malformed = catalog.readRecipes(cacheClient(rows));
        assertTrue(malformed.options(lair, 99, skill -> 99, false, 0, false, Set.of(), false).isEmpty());
        FurnitureCatalog.Placement habitat = placement(ObjectID.POH_MENAGERIE_HABITAT_FEATURE);
        assertFalse(malformed.options(habitat, 99, skill -> 99, false, 0, false, Set.of(), false).isEmpty());
    }

    @Test
    public void habitatsUseVisibleBoostsOnly()
    {
        int spot = ObjectID.POH_MENAGERIE_HABITAT_FEATURE;
        Map<Integer, Integer> levels = Map.of(
            Furniture.Row.POH_MENAGERIE_HABITAT_1, 37, Furniture.Row.POH_MENAGERIE_HABITAT_2, 47,
            Furniture.Row.POH_MENAGERIE_HABITAT_3, 57, Furniture.Row.POH_MENAGERIE_HABITAT_4, 67,
            Furniture.Row.POH_MENAGERIE_HABITAT_5, 77);
        levels.forEach((row, level) ->
        {
            assertFalse(targets(options(spot, level - 3, true, 0)).contains(row));
            assertTrue(targets(options(spot, level - 3, false, 3)).contains(row));
        });
    }

    @Test
    public void theOublietteUsesDifferentBoostRulesForRocnarAndTheFlamePit()
    {
        int spot = ObjectID.POH_OUBLIETTE_1;
        int rocnar = Furniture.Row.POH_OUB_MONSTER1;
        assertFalse(targets(options(spot, 80, true, 0)).contains(rocnar));
        assertTrue(targets(options(spot, 80, false, 3)).contains(rocnar));
        assertTrue(targets(options(spot, 74, true, 0)).contains(Furniture.Row.POH_OUBLIETTE_FIRE));
    }

    @Test
    public void theMountedBasiliskUsesItsOwnUpgradeChain()
    {
        int teak = ObjectID.POH_TROPHY_BASILISK_TEAK;
        int mahogany = Furniture.Row.POH_TROPHY_BASILISK_MAHOGANY;
        int gilded = Furniture.Row.POH_TROPHY_BASILISK_GILDED;
        List<UpgradeOption> fromTeak = options(teak, 78, false, 0);
        assertEquals(Set.of(mahogany, gilded), targets(fromTeak));
        UpgradeOption plan = fromTeak.stream().filter(option -> option.targetRowId == gilded).findFirst().orElseThrow();
        assertEquals(List.of(mahogany, gilded),
            plan.steps.stream().map(step -> step.installedRowId).collect(Collectors.toList()));
        assertEquals(Map.of(ItemID.PLANK_MAHOGANY, 2, ItemID.GOLD_LEAF, 2), plan.materials);
        assertFalse(plan.replacement);
        assertEquals(Set.of(mahogany),
            targets(engine.options(placement(teak), 78, skill -> 99, false, 0, false, Set.of(ItemID.GOLD_LEAF), false)));

        List<UpgradeOption> fromMahogany = options(ObjectID.POH_TROPHY_BASILISK_MAHOGANY, 78, false, 0);
        assertEquals(Set.of(gilded), targets(fromMahogany));
        assertEquals(Map.of(ItemID.GOLD_LEAF, 2), fromMahogany.get(0).materials);
        assertTrue(options(ObjectID.POH_TROPHY_BASILISK_MAHOGANY, 77, false, 0).isEmpty());
        assertTrue(options(ObjectID.POH_TROPHY_BASILISK_GILDED, 99, false, 0).isEmpty());
    }

    @Test
    public void swordfishAndHarpoonfishKeepSeparateUpgradePaths()
    {
        int teakSwordfish = ObjectID.POH_TROPHY_SWORDFISH_TEAK;
        List<UpgradeOption> swordfish = options(teakSwordfish, 76, false, 0);
        assertEquals(Set.of(Furniture.Row.POH_TROPHY_SWORDFISH_MAHOGANY), targets(swordfish));
        assertEquals(Map.of(ItemID.PLANK_MAHOGANY, 2), swordfish.get(0).materials);
        assertFalse(swordfish.get(0).replacement);
        assertTrue(options(teakSwordfish, 75, false, 0).isEmpty());

        List<UpgradeOption> harpoonfish = engine.options(placement(ObjectID.POH_TROPHY_HARPOONFISH_TEAK), 76,
            skill -> 99, false, 0, true, Set.of(), false);
        assertEquals(Set.of(Furniture.Row.POH_TROPHY_HARPOONFISH_MAHOGANY), targets(harpoonfish));
        assertTrue(options(ObjectID.POH_TROPHY_SWORDFISH_MAHOGANY, 99, false, 0).isEmpty());
        assertTrue(options(ObjectID.POH_TROPHY_HARPOONFISH_MAHOGANY, 99, false, 0).isEmpty());
    }

    @Test
    public void throneRoomUsesKnownFloorStatesAndKeepsTheTwoTrapdoorSlotsSeparate()
    {
        int floorSpace = ObjectID.POH_THRONE_ROOM_3_RIMMINGTON;
        int centreTrapdoor = Furniture.Row.POH_THRONE_ROOM_CAGE_3;
        assertEquals(PohHotspot.Row.THRONEROOM_CAGE_HOTSPOT, placement(floorSpace).hotspotId);
        assertEquals(PohHotspot.Row.TRAPDOOR_HOTSPOT, placement(ObjectID.POH_TRAPDOOR_MAG_OPEN_7).hotspotId);
        for (int floor : new int[]{ObjectID.POH_FLOORDECOR_BRIMHAVEN, ObjectID.POH_FLOORDECOR_YANILLE,
            ObjectID.POH_FLOORDECOR_LUMBRIDGE, ObjectID.POH_FLOORDECOR_POLLNIVNEACH, ObjectID.POH_FLOORDECOR_RELLEKKA,
            ObjectID.POH_FLOORDECOR_RIMMINGTON, ObjectID.POH_FLOORDECOR_DEATHLY})
        {
            assertTrue(catalog.matches(floor).isEmpty());
        }

        assertEquals(Set.of(Furniture.Row.POH_THRONE_ROOM_CAGE_1, Furniture.Row.POH_THRONE_ROOM_CAGE_2),
            targets(options(floorSpace, 73, false, 0)));
        UpgradeOption trapdoor = options(floorSpace, 74, false, 0).stream()
            .filter(option -> option.targetRowId == centreTrapdoor).findFirst().orElseThrow();
        assertEquals(Map.of(ItemID.PLANK_MAHOGANY, 5, ItemID.POH_CLOCKWORK_MECHANISM, 10), trapdoor.materials);
        assertTrue(trapdoor.empty && trapdoor.steps.get(0).build);

        List<UpgradeOption> replacements = engine.options(placement(ObjectID.POH_CAGE_THRONEROOM), 89,
            skill -> 99, false, 0, true, Set.of(ItemID.POH_MAGIC_CRYSTAL), false);
        assertEquals(Set.of(centreTrapdoor), targets(replacements));
        assertTrue(replacements.get(0).replacement);
        assertTrue(options(ObjectID.POH_CAGE_THRONEROOM, 89, false, 0).isEmpty());
    }

    private static Client cacheClient(JsonObject rows)
    {
        return (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
            (proxy, method, args) ->
            {
                JsonArray row = rows.getAsJsonArray(args[0].toString());
                if (method.getName().equals("getDBRowConfig"))
                {
                    // Other hotspots are outside this test fixture.
                    return (DBRowConfig) () -> row == null ? -1 : row.get(0).getAsInt();
                }
                if (method.getName().equals("getDBTableField"))
                {
                    JsonArray entries = row.get(1).getAsJsonObject().getAsJsonArray(args[1].toString());
                    if (entries == null)
                    {
                        return new Object[0];
                    }
                    int tupleIndex = (Integer) args[2];
                    Object[] column = new Object[entries.size()];
                    for (int i = 0; i < column.length; i++)
                    {
                        JsonElement field = entries.get(i).getAsJsonArray().get(tupleIndex);
                        if (!field.isJsonNull())
                        {
                            column[i] = field.getAsJsonPrimitive().isString() ? field.getAsString() : field.getAsInt();
                        }
                    }
                    return column;
                }
                throw new UnsupportedOperationException(method.getName());
            });
    }

    private static FurnitureCatalog.Placement placement(int objectId)
    {
        List<FurnitureCatalog.Placement> matches = catalog.matches(objectId);
        assertEquals("Expected a unique catalog match for " + objectId, 1, matches.size());
        return matches.get(0);
    }

    private static List<UpgradeOption> options(int objectId, int level, boolean saw, int stew)
    {
        return engine.options(placement(objectId), level, skill -> 99, saw, stew, false, Set.of(), false);
    }

    private static Set<Integer> targets(List<UpgradeOption> options)
    {
        return options.stream().map(option -> option.targetRowId).collect(Collectors.toSet());
    }
}
