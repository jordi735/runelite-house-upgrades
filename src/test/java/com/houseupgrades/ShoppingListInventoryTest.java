package com.houseupgrades;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Skill;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ShoppingListInventoryTest
{
    private static final int PLANK = ItemID.PLANK_OAK;
    private static final int TARGET = 5581;
    private static final String PLANK_NAME = "Oak plank";
    private static final ShoppingList.Room ROOM = new ShoppingList.Room("room", "Dining room", 0, 0, 0);
    private static final Map<Integer, Integer> MATERIALS = Map.of(PLANK, 3);
    private static final UpgradeOption OPTION = new UpgradeOption("Bench",
        new UpgradeEngine.Recipe(TARGET, "Oak bench", Map.of(Skill.CONSTRUCTION, 22),
            MATERIALS, -1, List.of(), false),
        true, false, false, "",
        List.of(new UpgradeOption.Step(TARGET, "Oak bench", 22, true)), MATERIALS);

    @Test
    public void enoughForEachRecipeCanStillBeShortOfTheCombinedTotal()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Snapshot initial = scan(shoppingList, bench("first"), bench("second"));
        for (ShoppingList.Entry entry : initial.placements)
        {
            shoppingList.select(entry.id, TARGET);
        }

        ShoppingList.Snapshot inventory = shoppingList.updateInventory(Map.of(PLANK, 4L));
        for (ShoppingList.Entry entry : inventory.placements)
        {
            ShoppingList.Material material = recipeMaterial(entry);
            assertEquals(3L, material.quantity);
            assertEquals(4L, count(inventory, material));
            assertTrue(hasEnough(inventory, material));
        }

        ShoppingList.Material combined = inventory.totals.get(0);
        assertEquals(6L, combined.quantity);
        assertEquals(4L, count(inventory, combined));
        assertFalse(hasEnough(inventory, combined));
    }

    @Test
    public void inventoryChangesRefreshAvailabilityAndRetainTheSelection()
    {
        ShoppingList shoppingList = new ShoppingList();
        shoppingList.updateInventory(Map.of(PLANK, 3L));
        ShoppingList.Snapshot initial = scan(shoppingList, bench("first"));
        ShoppingList.Entry entry = initial.placements.get(0);
        assertEquals(3L, count(initial, recipeMaterial(entry)));
        assertTrue(hasEnough(initial, recipeMaterial(entry)));

        ShoppingList.Snapshot selected = shoppingList.select(entry.id, TARGET);
        assertTrue(hasEnough(selected, selected.totals.get(0)));

        Map<Integer, Long> counts = new HashMap<>(Map.of(PLANK, 2L));
        ShoppingList.Snapshot fewer = shoppingList.updateInventory(counts);
        counts.put(PLANK, 5L);
        assertSame(selected.placements, fewer.placements);
        assertSame(selected.rooms, fewer.rooms);
        assertSame(selected.totals, fewer.totals);
        assertEquals(entry.id, fewer.placements.get(0).id);
        assertEquals(Integer.valueOf(TARGET), fewer.placements.get(0).selectedTargetRowId);
        assertEquals(2L, count(fewer, recipeMaterial(fewer.placements.get(0))));
        assertFalse(hasEnough(fewer, recipeMaterial(fewer.placements.get(0))));
        assertEquals(2L, count(fewer, fewer.totals.get(0)));
        assertFalse(hasEnough(fewer, fewer.totals.get(0)));
        assertTrue(hasEnough(selected, selected.totals.get(0)));

        ShoppingList.Snapshot emptied = shoppingList.updateInventory(Map.of());
        assertEquals(0L, count(emptied, emptied.totals.get(0)));
        assertEquals(Integer.valueOf(TARGET), emptied.placements.get(0).selectedTargetRowId);
    }

    @Test
    public void unrelatedInventoryChangesReuseTheCurrentSnapshot()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Snapshot initial = scan(shoppingList, bench("first"));
        assertSame(initial, shoppingList.updateInventory(Map.of(PLANK, 0L)));
        shoppingList.select(initial.placements.get(0).id, TARGET);

        ShoppingList.Snapshot current = shoppingList.updateInventory(Map.of(PLANK, 2L));
        assertSame(current, shoppingList.updateInventory(Map.of(PLANK, 2L, ItemID.GOLD_LEAF, 1L)));
        assertSame(current, shoppingList.updateInventory(Map.of(PLANK, 2L, ItemID.GOLD_LEAF, 7L)));
    }

    @Test
    public void combinedScanUsesLatestInventoryForNewlyVisibleRequirements()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Placement first = bench("first");
        ShoppingList.Placement hidden = new ShoppingList.Placement(first.id, first.installedRowId,
            first.location, List.of(), first.slotId, first.room);
        ShoppingList.Snapshot empty = scan(shoppingList, hidden);
        assertSame(empty, shoppingList.updateInventory(Map.of(PLANK, 1L)));

        ShoppingList.Snapshot visible = shoppingList.update(2, true, List.of(first), itemId -> PLANK_NAME,
            Map.of(PLANK, 3L));
        assertEquals(3L, count(visible, recipeMaterial(visible.placements.get(0))));
        assertSame(visible, shoppingList.update(2, true, List.of(first), itemId -> PLANK_NAME, Map.of(PLANK, 3L)));

        ShoppingList.Snapshot hiddenAgain = shoppingList.update(2, true, List.of(hidden), itemId -> PLANK_NAME);
        assertSame(hiddenAgain, shoppingList.updateInventory(Map.of(PLANK, 8L)));
        ShoppingList.Snapshot shownAgain = shoppingList.update(2, true, List.of(first), itemId -> PLANK_NAME);
        assertEquals(8L, count(shownAgain, recipeMaterial(shownAgain.placements.get(0))));
    }

    @Test
    public void aSharedIngredientIsNamedOnceAndMissingNamesStillTrackInventory()
    {
        ShoppingList shoppingList = new ShoppingList();
        AtomicInteger lookups = new AtomicInteger();
        ShoppingList.Snapshot initial = shoppingList.update(1, true, List.of(bench("first"), bench("second")),
            itemId ->
            {
                lookups.incrementAndGet();
                return null;
            });
        assertEquals(1, lookups.get());
        assertEquals("Item " + PLANK, recipeMaterial(initial.placements.get(0)).name);

        ShoppingList.Snapshot stocked = shoppingList.updateInventory(Map.of(PLANK, 3L));
        for (ShoppingList.Entry entry : stocked.placements)
        {
            assertTrue(hasEnough(stocked, recipeMaterial(entry)));
        }
    }

    @Test
    public void aNewSlotReusesExistingRecipePreviewsAndUsesCurrentInventory()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Placement first = bench("first");
        ShoppingList.Entry entry = scan(shoppingList, first).placements.get(0);
        shoppingList.select(entry.id, TARGET);
        ShoppingList.Snapshot stocked = shoppingList.updateInventory(Map.of(PLANK, 4L));

        ShoppingList.Snapshot expanded = scan(shoppingList, bench("first"), bench("second"));
        assertSame(stocked.placements.get(0), expanded.placements.get(0));
        assertEquals(4L, count(expanded, recipeMaterial(expanded.placements.get(1))));
        assertEquals(Integer.valueOf(TARGET), expanded.placements.get(0).selectedTargetRowId);
        assertEquals(3L, expanded.totals.get(0).quantity);

        ShoppingList.Snapshot both = shoppingList.select(expanded.placements.get(1).id, TARGET);
        assertSame(expanded.placements.get(0), both.placements.get(0));
        assertEquals(6L, both.totals.get(0).quantity);
    }

    @Test
    public void aNewScanRecoversFromAnUnavailableIngredientName()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Placement first = bench("first");
        ShoppingList.Snapshot initial = shoppingList.update(1, true, List.of(first), itemId -> null);
        assertEquals("Item " + PLANK, recipeMaterial(initial.placements.get(0)).name);

        List<ShoppingList.Placement> expanded = List.of(first, bench("second"));
        assertThrows(IllegalStateException.class, () -> shoppingList.update(2, true, expanded, itemId ->
        {
            throw new IllegalStateException("Item names temporarily unavailable");
        }, Map.of(PLANK, 9L)));
        assertSame(initial, scan(shoppingList, first));

        ShoppingList.Snapshot recovered = shoppingList.update(2, true, expanded, itemId -> PLANK_NAME);
        assertEquals(2, recovered.placements.size());
        assertEquals(PLANK_NAME, recipeMaterial(recovered.placements.get(0)).name);
        assertEquals(PLANK_NAME, recipeMaterial(recovered.placements.get(1)).name);
        assertEquals(0L, count(recovered, recipeMaterial(recovered.placements.get(0))));
    }

    @Test
    public void pausedPlanTracksSuppliesAndClearResetsInventoryAndSelection()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Placement placement = bench("first");
        ShoppingList.Entry entry = scan(shoppingList, placement).placements.get(0);
        shoppingList.select(entry.id, TARGET);
        shoppingList.updateInventory(Map.of(PLANK, 1L));

        ShoppingList.Snapshot paused = shoppingList.update(2, false, List.of(), itemId -> PLANK_NAME);
        assertFalse(paused.active);
        assertFalse(hasEnough(paused, paused.totals.get(0)));

        ShoppingList.Snapshot supplied = shoppingList.updateInventory(Map.of(PLANK, 3L));
        assertFalse(supplied.active);
        assertEquals(Integer.valueOf(TARGET), supplied.placements.get(0).selectedTargetRowId);
        assertTrue(hasEnough(supplied, supplied.totals.get(0)));

        shoppingList.clear();
        ShoppingList.Snapshot fresh = scan(shoppingList, placement);
        assertTrue(fresh.totals.isEmpty());
        assertNull(fresh.placements.get(0).selectedTargetRowId);
        assertEquals(0L, count(fresh, recipeMaterial(fresh.placements.get(0))));
        assertFalse(hasEnough(fresh, recipeMaterial(fresh.placements.get(0))));
    }

    private static ShoppingList.Snapshot scan(ShoppingList shoppingList, ShoppingList.Placement... placements)
    {
        return shoppingList.update(1, true, List.of(placements), itemId -> PLANK_NAME);
    }

    private static ShoppingList.Placement bench(String id)
    {
        return new ShoppingList.Placement(id, 5580, "Dining room", List.of(OPTION), "slot:" + id, ROOM);
    }

    private static ShoppingList.Material recipeMaterial(ShoppingList.Entry entry)
    {
        return entry.options.get(0).materials.get(0);
    }

    private static long count(ShoppingList.Snapshot snapshot, ShoppingList.Material material)
    {
        return snapshot.inventory.getOrDefault(material.itemId, 0L);
    }

    private static boolean hasEnough(ShoppingList.Snapshot snapshot, ShoppingList.Material material)
    {
        return count(snapshot, material) >= material.quantity;
    }
}
