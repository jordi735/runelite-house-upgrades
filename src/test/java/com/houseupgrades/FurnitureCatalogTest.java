package com.houseupgrades;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import net.runelite.api.coords.WorldPoint;
import org.junit.BeforeClass;
import org.junit.Test;

public class FurnitureCatalogTest
{
    private static FurnitureCatalog catalog;

    @BeforeClass
    public static void loadCatalog()
    {
        catalog = FurnitureCatalog.load();
    }

    @Test
    public void recognizesEachPartOfARegularRug()
    {
        for (int objectId : new int[]{6762, 6763, 6764})
        {
            assertTrue(catalog.matches(objectId).stream()
                .anyMatch(match -> match.hotspotId == 6031 && match.rowId == 5525 && match.groupByRoom));
            assertTrue(catalog.matches(objectId).stream()
                .anyMatch(match -> match.hotspotId == 6062 && match.rowId == 5525 && match.roomId > 0));
        }
    }

    @Test
    public void roomMatchDistinguishesARugFromItsStairHallCounterpart()
    {
        List<FurnitureCatalog.Placement> matches = catalog.matches(6762);

        assertEquals(6062, HouseScene.chooseMatch(matches, 4172, null).hotspotId);
        assertEquals(6031, HouseScene.chooseMatch(matches, 4166, null).hotspotId);
        assertEquals(6031, HouseScene.chooseMatch(matches, 0, null).hotspotId);

        FurnitureCatalog.Placement conflictingTier =
            new FurnitureCatalog.Placement(6062, 5526, true, false, 4172);
        assertNull(HouseScene.chooseMatch(List.of(HouseScene.chooseMatch(matches, 4172, null), conflictingTier), 4172, null));
    }

    @Test
    public void sharedRugAndStaircaseGhostsHaveTheSameSlotLabel()
    {
        for (int objectId : new int[]{15332, 15377, 15380, 15390, 15391})
        {
            FurnitureCatalog.Placement marker = find(objectId, 6062);
            assertEquals(0, marker.rowId);
            assertEquals("Rug or staircase space", marker.emptyName);
            assertTrue(marker.groupByRoom);
        }
        assertEquals("Rug space", find(4518, 6031).emptyName);
    }

    @Test
    public void sharedGardenObjectsUseTheSlotAtTheirTemplatePosition()
    {
        List<FurnitureCatalog.Placement> statues = catalog.matches(57013);
        assertEquals(6110, HouseScene.chooseMatch(statues, 4167, new WorldPoint(1862, 7048, 0)).hotspotId);
        assertEquals(6111, HouseScene.chooseMatch(statues, 4167, new WorldPoint(1856, 7048, 0)).hotspotId);
        assertEquals(6107, HouseScene.chooseMatch(statues, 4167, new WorldPoint(1859, 7051, 0)).hotspotId);
        assertNull(HouseScene.chooseMatch(statues, 4167, new WorldPoint(1856, 7054, 0)));

        List<FurnitureCatalog.Placement> pumpkins = catalog.matches(40383);
        assertEquals(6117, HouseScene.chooseMatch(pumpkins, 4186, new WorldPoint(1873, 7053, 0)).hotspotId);
        assertEquals(6118, HouseScene.chooseMatch(pumpkins, 4186, new WorldPoint(1878, 7053, 0)).hotspotId);
    }

    @Test
    public void ordinaryFormalGardenFlowersUseEquivalentStandardRecipes()
    {
        assertEquals(6119, HouseScene.chooseMatch(catalog.matches(5146), 4186, null).hotspotId);
        assertEquals(6120, HouseScene.chooseMatch(catalog.matches(5140), 4186, null).hotspotId);

        // At these template anchors, the currently built mesh belongs to the
        // larger slot and must not replace the card for its empty neighbor.
        assertEquals(6117, HouseScene.chooseMatch(catalog.matches(5146), 4186, new WorldPoint(1873, 7054, 0)).hotspotId);
        assertEquals(6118, HouseScene.chooseMatch(catalog.matches(5140), 4186, new WorldPoint(1873, 7049, 0)).hotspotId);
        assertEquals(6119, HouseScene.chooseMatch(catalog.matches(5146), 4186, new WorldPoint(1873, 7053, 0)).hotspotId);
        assertEquals(6120, HouseScene.chooseMatch(catalog.matches(5140), 4186, new WorldPoint(1873, 7050, 0)).hotspotId);
    }

    @Test
    public void curtainAndBlockedWindowShareTheSameTier()
    {
        FurnitureCatalog.Placement curtains = find(6776, 6034);
        FurnitureCatalog.Placement blockedWindow = find(6779, 6034);
        FurnitureCatalog.Placement christmasCurtains = find(40773, 6034);

        assertTrue(curtains.groupByRoom);
        assertTrue(blockedWindow.groupByRoom);
        assertEquals(curtains.rowId, blockedWindow.rowId);
        assertEquals(curtains.rowId, christmasCurtains.rowId);
        assertFalse(curtains.removeDecoration);
        assertTrue(christmasCurtains.removeDecoration);
    }

    @Test
    public void transformedAndDecoratedUtilitiesRetainTheirRealTiers()
    {
        assertEquals(find(29154, 6141).rowId, find(50710, 6141).rowId);
        assertEquals(find(29227, 6133).rowId, find(40778, 6133).rowId);
        assertEquals(find(29241, 6135).rowId, find(49993, 6135).rowId);
        assertTrue(catalog.matches(-1).isEmpty());
    }

    @Test
    public void installedScrollFinishesUseTheStyledRows()
    {
        assertEquals(5800, find(13639, 6090).rowId);
        assertEquals(5801, find(55907, 6090).rowId);
        assertEquals(5796, find(13638, 6089).rowId);
        assertEquals(5797, find(56037, 6089).rowId);
        assertEquals(5797, find(56074, 6089).rowId);
        assertEquals(5797, find(60783, 6089).rowId);
        assertEquals(5804, find(33410, 6091).rowId);
        assertEquals(5805, find(56075, 6091).rowId);
        assertEquals(5975, find(44936, 6133).rowId);
        assertEquals(5974, find(27097, 6133).rowId);
        assertEquals(5739, find(13212, 6075).rowId);
        assertEquals(7025, find(57734, 6075).rowId);
        assertEquals(7025, find(57735, 6075).rowId);
        assertEquals(5814, find(13671, 6093).rowId);
        assertEquals(16324, find(29459, 6093).rowId);
    }

    @Test
    public void superiorGardenBenchHalvesShareOneIdPerBench()
    {
        WorldPoint firstLeft = new WorldPoint(1896, 7041, 0);
        WorldPoint firstRight = new WorldPoint(1896, 7042, 0);
        WorldPoint secondLeft = new WorldPoint(1898, 7040, 0);
        WorldPoint secondRight = new WorldPoint(1897, 7040, 0);
        int firstSlot = HouseScene.benchSlot(firstLeft);
        int secondSlot = HouseScene.benchSlot(secondLeft);

        assertEquals(1, firstSlot);
        assertEquals(firstSlot, HouseScene.benchSlot(firstRight));
        assertEquals(2, secondSlot);
        assertEquals(secondSlot, HouseScene.benchSlot(secondRight));
        assertEquals(0, HouseScene.benchSlot(new WorldPoint(1896, 7040, 0)));

        // The scene locations below are rotated from the canonical template.
        String first = HouseScene.placementId(1, 17, 23, 6138, false, firstSlot);
        String second = HouseScene.placementId(1, 16, 21, 6138, false, secondSlot);
        assertEquals(first, HouseScene.placementId(1, 18, 23, 6138, false, firstSlot));
        assertEquals(second, HouseScene.placementId(1, 16, 22, 6138, false, secondSlot));
        assertNotEquals(first, second);
        assertNotEquals(first, HouseScene.placementId(1, 25, 23, 6138, false, firstSlot));
        assertNotEquals(first, HouseScene.placementId(2, 17, 23, 6138, false, firstSlot));
    }

    @Test
    public void multipartSeatingDoorsAndTrapsUseOneSlotPerSide()
    {
        assertEquals(1, HouseScene.multipartSlot(6044, new WorldPoint(2, 5, 0)));
        assertEquals(1, HouseScene.multipartSlot(6044, new WorldPoint(5, 5, 0)));
        assertEquals(2, HouseScene.multipartSlot(6044, new WorldPoint(2, 2, 0)));
        assertEquals(1, HouseScene.multipartSlot(6045, new WorldPoint(0, 5, 0)));
        assertEquals(2, HouseScene.multipartSlot(6045, new WorldPoint(7, 5, 0)));
        assertEquals(1, HouseScene.multipartSlot(6104, new WorldPoint(3, 5, 0)));
        assertEquals(1, HouseScene.multipartSlot(6105, new WorldPoint(3, 6, 0)));
        assertEquals(1, HouseScene.multipartSlot(6105, new WorldPoint(4, 6, 0)));
        assertEquals(2, HouseScene.multipartSlot(6105, new WorldPoint(4, 1, 0)));
    }

    private static FurnitureCatalog.Placement find(int objectId, int hotspotId)
    {
        List<FurnitureCatalog.Placement> matches = catalog.matches(objectId);
        return matches.stream().filter(match -> match.hotspotId == hotspotId).findFirst().orElseThrow();
    }
}
