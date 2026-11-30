package com.houseupgrades;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import net.runelite.api.Skill;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ShoppingListTest
{
    private static final int RUG = 5525;
    private static final int OPULENT = 5526;
    private static final int ECHOES = 5528;
    private static final IntFunction<String> ITEM_NAME = itemId ->
    {
        if (itemId == ItemID.CLOTH)
        {
            return "Bolt of cloth";
        }
        if (itemId == ItemID.GOLD_LEAF)
        {
            return "Gold leaf";
        }
        return "Raging Echoes rug";
    };

    private static final UpgradeOption OPULENT_RUG = option(OPULENT, "Opulent rug", 65,
        Map.of(ItemID.CLOTH, 4, ItemID.GOLD_LEAF, 1), true, false, "Construction 65");
    private static final UpgradeOption ECHOES_RUG = option(ECHOES, "Raging Echoes rug", 73,
        Map.of(ItemID.CLOTH, 4, ItemID.LEAGUE_5_RUG, 1), true, false, "Construction 73");

    @Test
    public void totalsCombineOnlySelectedTargetsAcrossSeparatePlacements()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Snapshot initial = shoppingList.update(1, true, List.of(
            rug("west", "West bedroom", OPULENT_RUG, ECHOES_RUG),
            rug("east", "East bedroom", OPULENT_RUG, ECHOES_RUG)), ITEM_NAME);
        ShoppingList.Entry west = at(initial, "West bedroom");
        ShoppingList.Entry east = at(initial, "East bedroom");
        assertTrue(initial.active);
        assertEquals("Rug", west.title);
        assertNull(west.selectedTargetRowId);
        assertNull(east.selectedTargetRowId);
        assertTrue(initial.totals.isEmpty());

        ShoppingList.Snapshot one = shoppingList.select(west.id, OPULENT);
        assertEquals(Map.of(ItemID.CLOTH, 4L, ItemID.GOLD_LEAF, 1L), quantities(one.totals));
        assertNull(at(one, "East bedroom").selectedTargetRowId);

        ShoppingList.Snapshot both = shoppingList.select(east.id, OPULENT);
        assertEquals(Map.of(ItemID.CLOTH, 8L, ItemID.GOLD_LEAF, 2L), quantities(both.totals));
        assertEquals("Gold leaf", both.totals.stream()
            .filter(material -> material.itemId == ItemID.GOLD_LEAF).findFirst().orElseThrow().name);

        ShoppingList.Snapshot switched = shoppingList.select(west.id, ECHOES);
        assertEquals(Integer.valueOf(ECHOES), at(switched, "West bedroom").selectedTargetRowId);
        assertEquals(Integer.valueOf(OPULENT), at(switched, "East bedroom").selectedTargetRowId);
        assertEquals(Map.of(ItemID.CLOTH, 8L, ItemID.GOLD_LEAF, 1L, ItemID.LEAGUE_5_RUG, 1L),
            quantities(switched.totals));

        ShoppingList.Snapshot deselected = shoppingList.select(east.id, null);
        assertNull(at(deselected, "East bedroom").selectedTargetRowId);
        assertEquals(Map.of(ItemID.CLOTH, 4L, ItemID.LEAGUE_5_RUG, 1L), quantities(deselected.totals));
        assertTrue(shoppingList.select(west.id, null).totals.isEmpty());
        assertTrue(initial.totals.isEmpty());
    }

    @Test
    public void selectingALargeRoomAtOnceMatchesIndividualSelections()
    {
        List<ShoppingList.Placement> placements = new ArrayList<>();
        for (int i = 0; i < 64; i++)
        {
            placements.add(rug("slot" + i, "Garden", OPULENT_RUG, ECHOES_RUG));
        }
        ShoppingList batched = new ShoppingList();
        ShoppingList individually = new ShoppingList();
        ShoppingList.Snapshot initial = batched.update(1, true, placements, ITEM_NAME);
        ShoppingList.Snapshot expected = individually.update(1, true, placements, ITEM_NAME);
        Map<String, Integer> targets = new LinkedHashMap<>();
        for (int i = 0; i < initial.placements.size(); i++)
        {
            String id = initial.placements.get(i).id;
            int target = i % 2 == 0 ? OPULENT : ECHOES;
            targets.put(id, target);
            expected = individually.select(id, target);
        }

        ShoppingList.Snapshot selected = batched.selectAll(targets);
        assertEquals(expected.placements, selected.placements);
        assertEquals(expected.totals, selected.totals);
        assertEquals(Map.of(ItemID.CLOTH, 256L, ItemID.GOLD_LEAF, 32L, ItemID.LEAGUE_5_RUG, 32L),
            quantities(selected.totals));
        assertSame(selected, batched.selectAll(targets));
    }

    @Test
    public void clearingAFilteredRoomPreservesHiddenSelectionsAndRejectsStaleRequests()
    {
        ShoppingList shopping = new ShoppingList();
        ShoppingList.Placement first = rug("first", "Garden", OPULENT_RUG, ECHOES_RUG);
        ShoppingList.Placement second = rug("second", "Garden", OPULENT_RUG);
        ShoppingList.Snapshot full = shopping.update(2, true, List.of(first, second), ITEM_NAME);
        shopping.selectAll(Map.of(full.placements.get(0).id, ECHOES, full.placements.get(1).id, OPULENT));

        ShoppingList.Snapshot filtered = shopping.update(3, true,
            List.of(rug("first", "Garden", OPULENT_RUG), second), ITEM_NAME);
        assertEquals(Map.of(ItemID.CLOTH, 4L, ItemID.GOLD_LEAF, 1L), quantities(filtered.totals));
        Map<String, Integer> stale = new LinkedHashMap<>();
        stale.put(full.placements.get(0).id, OPULENT);
        stale.put(full.placements.get(1).id, null);
        assertSame(filtered, shopping.selectAll(stale));

        Map<String, Integer> clear = new LinkedHashMap<>();
        clear.put(filtered.placements.get(0).id, null);
        clear.put(filtered.placements.get(1).id, null);
        assertTrue(shopping.selectAll(clear).totals.isEmpty());

        ShoppingList.Snapshot restored = shopping.update(3, true, List.of(first, second), ITEM_NAME);
        assertEquals(Integer.valueOf(ECHOES), restored.placements.get(0).selectedTargetRowId);
        assertNull(restored.placements.get(1).selectedTargetRowId);
        assertEquals(Map.of(ItemID.CLOTH, 4L, ItemID.LEAGUE_5_RUG, 1L), quantities(restored.totals));
    }

    @Test
    public void aRoomBatchKeepsTargetsAlreadyChosenOnTheClient()
    {
        ShoppingList shopping = new ShoppingList();
        ShoppingList.Snapshot initial = shopping.update(1, true,
            List.of(rug("first", "Garden", OPULENT_RUG, ECHOES_RUG), rug("second", "Garden", OPULENT_RUG)),
            ITEM_NAME);
        String first = initial.placements.get(0).id;
        String second = initial.placements.get(1).id;

        shopping.select(first, ECHOES);
        ShoppingList.Snapshot batch = shopping.selectAll(Map.of(first, OPULENT, second, OPULENT));
        assertEquals(Integer.valueOf(ECHOES), batch.placements.get(0).selectedTargetRowId);
        assertEquals(Integer.valueOf(OPULENT), batch.placements.get(1).selectedTargetRowId);
        assertEquals(Integer.valueOf(OPULENT), shopping.select(first, OPULENT).placements.get(0).selectedTargetRowId);
    }

    @Test
    public void sidebarOffersTheHighestTierFirstWithoutSelectingItForTotals()
    {
        UpgradeOption lowerDirect = option(8000, "Intermediate", 70, Map.of(), false, false, "");
        UpgradeOption highestReplacement = option(8001, "Highest replacement", 90, Map.of(), true, false, "");
        UpgradeOption highestDirect = option(8002, "Highest direct upgrade", 90, Map.of(), false, false, "");
        ShoppingList.Snapshot snapshot = new ShoppingList().update(2, true, List.of(
            rug("first", "Parlour", lowerDirect, highestReplacement, highestDirect)), ITEM_NAME);
        ShoppingList.Entry entry = at(snapshot, "Parlour");

        assertEquals(List.of(8002, 8001, 8000), entry.options.stream()
            .map(option -> option.targetRowId).collect(Collectors.toList()));
        assertNull(entry.selectedTargetRowId);
        assertTrue(snapshot.totals.isEmpty());
    }

    @Test
    public void optionsKeepTheirRequirementsAndCosts()
    {
        UpgradeOption ornament = option(OPULENT, "Opulent rug", 65, Map.of(ItemID.CLOTH, 4),
            true, true, "Construction 65 (boosted)");
        ShoppingList.Snapshot snapshot = new ShoppingList().update(2, true, List.of(
            rug("curtain-room", "Parlour", ornament)), ITEM_NAME);
        ShoppingList.Option displayed = at(snapshot, "Parlour").options.get(0);

        assertEquals(OPULENT, displayed.targetRowId);
        assertEquals("Opulent rug", displayed.title);
        assertEquals(65, displayed.requiredConstruction);
        assertEquals("Construction 65 (boosted)", displayed.requirements);
        assertTrue(displayed.replacement);
        assertTrue(displayed.removeDecoration);
        assertEquals(Map.of(ItemID.CLOTH, 4L), quantities(displayed.materials));
    }

    @Test
    public void sidebarPrefersTheHigherSecondarySkillTierWhenConstructionIsTied()
    {
        UpgradeEngine.Recipe adamantite = new UpgradeEngine.Recipe(5691, "Adamantite armour",
            Map.of(Skill.CONSTRUCTION, 28, Skill.SMITHING, 88), Map.of(), -1, List.of(), false);
        UpgradeEngine.Recipe runite = new UpgradeEngine.Recipe(5692, "Runite armour",
            Map.of(Skill.CONSTRUCTION, 28, Skill.SMITHING, 99), Map.of(), -1, List.of(), false);
        UpgradeOption adamantiteReplacement = new UpgradeOption("Mithril armour", adamantite, true, false, false,
            "88 Smithing", List.of(new UpgradeOption.Step(5691, adamantite.name, 28, true)), Map.of());
        UpgradeOption runiteReplacement = new UpgradeOption("Mithril armour", runite, true, false, false,
            "99 Smithing", List.of(new UpgradeOption.Step(5692, runite.name, 28, true)), Map.of());
        ShoppingList.Room skillHall = room("Skill hall");
        ShoppingList.Placement stand = new ShoppingList.Placement("armour", 5690, skillHall.name,
            List.of(adamantiteReplacement, runiteReplacement), "slot:armour", false, skillHall);
        ShoppingList.Snapshot snapshot = new ShoppingList().update(1, true, List.of(stand), ITEM_NAME);
        assertEquals(List.of(5692, 5691), at(snapshot, skillHall.name).options.stream()
            .map(option -> option.targetRowId).collect(Collectors.toList()));
    }

    @Test
    public void hiddenSelectionStopsCountingUntilItsOptionReturns()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Placement full = rug("first", "Parlour", OPULENT_RUG, ECHOES_RUG);
        ShoppingList.Entry entry = at(shoppingList.update(3, true, List.of(full), ITEM_NAME), "Parlour");
        shoppingList.select(entry.id, ECHOES);

        ShoppingList.Snapshot hidden = shoppingList.update(3, true,
            List.of(rug("first", "Parlour", OPULENT_RUG)), ITEM_NAME);
        assertNull(at(hidden, "Parlour").selectedTargetRowId);
        assertTrue(hidden.totals.isEmpty());
        assertTrue(shoppingList.select(entry.id, ECHOES).totals.isEmpty());

        ShoppingList.Snapshot returned = shoppingList.update(3, true, List.of(full), ITEM_NAME);
        assertEquals(Integer.valueOf(ECHOES), at(returned, "Parlour").selectedTargetRowId);
        assertEquals(Map.of(ItemID.CLOTH, 4L, ItemID.LEAGUE_5_RUG, 1L), quantities(returned.totals));
    }

    @Test
    public void selectionsFollowPlacementIdsWhenLocationLabelsAndOrderChange()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Snapshot initial = shoppingList.update(4, true, List.of(
            rug("first", "Bedroom 1", OPULENT_RUG), rug("second", "Bedroom 2", OPULENT_RUG)), ITEM_NAME);
        shoppingList.select(at(initial, "Bedroom 1").id, OPULENT);

        ShoppingList.Snapshot reordered = shoppingList.update(4, true, List.of(
            rug("second", "Bedroom 1", OPULENT_RUG), rug("first", "Bedroom 2", OPULENT_RUG)), ITEM_NAME);
        assertNull(at(reordered, "Bedroom 1").selectedTargetRowId);
        assertEquals(Integer.valueOf(OPULENT), at(reordered, "Bedroom 2").selectedTargetRowId);
        assertEquals(Map.of(ItemID.CLOTH, 4L, ItemID.GOLD_LEAF, 1L), quantities(reordered.totals));
    }

    @Test
    public void inactiveEmptyUpdateRetainsTheLastPlanAndClearDiscardsIt()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Placement placement = rug("first", "Parlour", OPULENT_RUG);
        ShoppingList.Entry entry = at(shoppingList.update(5, true, List.of(placement), ITEM_NAME), "Parlour");
        shoppingList.select(entry.id, OPULENT);

        ShoppingList.Snapshot inactive = shoppingList.update(6, false, List.of(), ITEM_NAME);
        assertFalse(inactive.active);
        assertEquals(Integer.valueOf(OPULENT), at(inactive, "Parlour").selectedTargetRowId);
        assertEquals(Map.of(ItemID.CLOTH, 4L, ItemID.GOLD_LEAF, 1L), quantities(inactive.totals));

        shoppingList.clear();
        ShoppingList.Snapshot cleared = shoppingList.update(5, false, List.of(), ITEM_NAME);
        assertFalse(cleared.active);
        assertTrue(cleared.placements.isEmpty());
        assertTrue(cleared.totals.isEmpty());
        assertNull(at(shoppingList.update(5, true, List.of(placement), ITEM_NAME), "Parlour").selectedTargetRowId);
    }

    @Test
    public void changedInstalledFurnitureInvalidatesTheSelection()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Entry installed = at(shoppingList.update(6, true,
            List.of(rug("first", "Parlour", OPULENT_RUG)), ITEM_NAME), "Parlour");
        shoppingList.select(installed.id, OPULENT);

        ShoppingList.Placement newlyInstalled = new ShoppingList.Placement("first", 5524, "Parlour",
            List.of(OPULENT_RUG), "slot:first", false, room("Parlour"));
        ShoppingList.Snapshot changed = shoppingList.update(6, true, List.of(newlyInstalled), ITEM_NAME);
        assertNull(at(changed, "Parlour").selectedTargetRowId);
        assertTrue(changed.totals.isEmpty());
    }

    @Test
    public void reloadRetainsExactPlacementsAndRejectsStaleAndUnknownActions()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Placement reusedPlacement = rug("same-coordinates", "Parlour", OPULENT_RUG);
        ShoppingList.Entry first = at(shoppingList.update(7, true, List.of(reusedPlacement), ITEM_NAME), "Parlour");
        shoppingList.select(first.id, OPULENT);

        ShoppingList.Snapshot reloaded = shoppingList.update(8, true, List.of(reusedPlacement), ITEM_NAME);
        ShoppingList.Entry current = at(reloaded, "Parlour");
        assertNotEquals(first.id, current.id);
        assertEquals(Integer.valueOf(OPULENT), current.selectedTargetRowId);
        Map<Integer, Long> selectedMaterials = Map.of(ItemID.CLOTH, 4L, ItemID.GOLD_LEAF, 1L);
        assertEquals(selectedMaterials, quantities(reloaded.totals));
        assertEquals(selectedMaterials, quantities(shoppingList.select(first.id, null).totals));
        assertEquals(selectedMaterials, quantities(shoppingList.select("unknown-placement", OPULENT).totals));
        assertEquals(selectedMaterials, quantities(shoppingList.select(current.id, Integer.MAX_VALUE).totals));

        assertTrue(shoppingList.select(current.id, null).totals.isEmpty());
        assertTrue(shoppingList.select(first.id, OPULENT).totals.isEmpty());
        shoppingList.select(current.id, OPULENT);

        ShoppingList.Snapshot differentPlacement = shoppingList.update(9, true,
            List.of(rug("different-coordinates", "Parlour", OPULENT_RUG)), ITEM_NAME);
        assertNull(at(differentPlacement, "Parlour").selectedTargetRowId);
        assertTrue(differentPlacement.totals.isEmpty());
    }

    @Test
    public void excludingAHighlightRetainsItsRecipeAndSelectedMaterials()
    {
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Entry entry = at(shoppingList.update(6, true,
            List.of(rug("first", "Parlour", OPULENT_RUG)), ITEM_NAME), "Parlour");
        shoppingList.select(entry.id, OPULENT);

        ShoppingList.Placement excluded = new ShoppingList.Placement("first", RUG, "Parlour",
            List.of(OPULENT_RUG), "slot:first", true, room("Parlour"));
        ShoppingList.Snapshot snapshot = shoppingList.update(6, true, List.of(excluded), ITEM_NAME);
        ShoppingList.Entry updated = at(snapshot, "Parlour");
        assertTrue(updated.excluded);
        assertEquals(entry.slotId, updated.slotId);
        assertEquals(Integer.valueOf(OPULENT), updated.selectedTargetRowId);
        assertEquals(Map.of(ItemID.CLOTH, 4L, ItemID.GOLD_LEAF, 1L), quantities(snapshot.totals));
    }

    @Test
    public void selectedChainOnlyCountsTheRemainingTiersAfterBuildingItsBase()
    {
        ShoppingList shoppingList = new ShoppingList();
        int base = 8000;
        int finalTier = 8001;
        UpgradeEngine.Recipe recipe = new UpgradeEngine.Recipe(finalTier, "Final tier",
            Map.of(Skill.CONSTRUCTION, 55), Map.of(ItemID.GOLD_LEAF, 2), 1, List.of(), false);
        UpgradeOption.Step build = new UpgradeOption.Step(base, "Base tier", 40, true);
        UpgradeOption.Step upgrade = new UpgradeOption.Step(finalTier, "Final tier", 55, false);
        UpgradeOption full = new UpgradeOption("Pool space", recipe, false, false, true, "",
            List.of(build, upgrade), Map.of(ItemID.PLANK_OAK, 5, ItemID.GOLD_LEAF, 2));

        ShoppingList.Placement empty = new ShoppingList.Placement("first", 0, "Garden", List.of(full),
            "slot:first", false, room("Garden"));
        ShoppingList.Entry entry = at(shoppingList.update(6, true, List.of(empty), ITEM_NAME), "Garden");
        assertEquals(Map.of(ItemID.PLANK_OAK, 5L, ItemID.GOLD_LEAF, 2L),
            quantities(shoppingList.select(entry.id, finalTier).totals));

        UpgradeOption remaining = new UpgradeOption("Base tier", recipe, false, false, false, "",
            List.of(upgrade), recipe.materials);
        ShoppingList.Placement installed = new ShoppingList.Placement("first", base, "Garden", List.of(remaining),
            "slot:first", false, room("Garden"));
        ShoppingList.Snapshot afterBuild = shoppingList.update(6, true, List.of(installed), ITEM_NAME);
        assertEquals(Integer.valueOf(finalTier), at(afterBuild, "Garden").selectedTargetRowId);
        assertEquals(Map.of(ItemID.GOLD_LEAF, 2L), quantities(afterBuild.totals));
    }

    @Test
    public void completingAnIntermediateTierRetainsAFilteredTarget()
    {
        int base = 8000;
        int finalTier = 8001;
        UpgradeEngine.Recipe recipe = new UpgradeEngine.Recipe(finalTier, "Final tier",
            Map.of(Skill.CONSTRUCTION, 55), Map.of(ItemID.GOLD_LEAF, 2), 1, List.of(), false);
        UpgradeOption.Step build = new UpgradeOption.Step(base, "Base tier", 40, true);
        UpgradeOption.Step upgrade = new UpgradeOption.Step(finalTier, "Final tier", 55, false);
        UpgradeOption full = new UpgradeOption("Pool space", recipe, false, false, true, "",
            List.of(build, upgrade), Map.of(ItemID.PLANK_OAK, 5, ItemID.GOLD_LEAF, 2));
        UpgradeOption remaining = new UpgradeOption("Base tier", recipe, false, false, false, "",
            List.of(upgrade), recipe.materials);
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Room garden = room("Garden");
        ShoppingList.Placement empty = new ShoppingList.Placement("first", 0, "Garden", List.of(full),
            "slot:first", false, garden);
        ShoppingList.Entry entry = at(shoppingList.update(6, true, List.of(empty), ITEM_NAME), "Garden");
        shoppingList.select(entry.id, finalTier);

        ShoppingList.Placement filtered = new ShoppingList.Placement("first", base, "Garden", List.of(),
            "slot:first", false, garden);
        assertTrue(shoppingList.update(6, true, List.of(filtered), ITEM_NAME).totals.isEmpty());

        ShoppingList.Placement visible = new ShoppingList.Placement("first", base, "Garden", List.of(remaining),
            "slot:first", false, garden);
        ShoppingList.Snapshot restored = shoppingList.update(6, true, List.of(visible), ITEM_NAME);
        assertEquals(Integer.valueOf(finalTier), at(restored, "Garden").selectedTargetRowId);
        assertEquals(Map.of(ItemID.GOLD_LEAF, 2L), quantities(restored.totals));
    }

    @Test
    public void aSameTierDecorationPreservesAnOrdinaryPlanEvenWhileFiltered()
    {
        int normal = 5970;
        int styled = 5975;
        int target = 5972;
        UpgradeOption treeAndRing = treeOption(target, target, "Tree & fairy ring", 95, true);
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Entry before = shoppingList.update(1, true, List.of(tree(normal, normal, treeAndRing)),
            ITEM_NAME).placements.get(0);
        shoppingList.select(before.id, target);

        assertTrue(shoppingList.update(1, true, List.of(tree(styled, normal)), ITEM_NAME).totals.isEmpty());
        ShoppingList.Snapshot restored = shoppingList.update(1, true,
            List.of(tree(styled, normal, treeAndRing)), ITEM_NAME);
        assertEquals(Integer.valueOf(target), restored.placements.get(0).selectedTargetRowId);
        assertEquals(Map.of(ItemID.GOLD_LEAF, 1L), quantities(restored.totals));
    }

    @Test
    public void applyingTheSelectedDecorationCompletesItsPlan()
    {
        int normal = 5970;
        int styled = 5975;
        UpgradeOption style = treeOption(styled, normal, "Raging Echoes spirit tree", 1, false);
        ShoppingList shoppingList = new ShoppingList();
        ShoppingList.Placement original = tree(normal, normal, style);
        ShoppingList.Entry before = shoppingList.update(1, true, List.of(original), ITEM_NAME).placements.get(0);
        shoppingList.select(before.id, styled);

        assertTrue(shoppingList.update(1, true, List.of(tree(styled, normal)), ITEM_NAME).totals.isEmpty());
        ShoppingList.Snapshot removedAgain = shoppingList.update(1, true, List.of(original), ITEM_NAME);
        assertNull(removedAgain.placements.get(0).selectedTargetRowId);
        assertTrue(removedAgain.totals.isEmpty());
    }

    private static ShoppingList.Placement tree(int installed, int tier, UpgradeOption... options)
    {
        ShoppingList.Room garden = room("Superior Garden");
        return new ShoppingList.Placement("tree", installed, tier, garden.name, List.of(options),
            "slot:tree", false, garden);
    }

    private static UpgradeOption treeOption(int row, int tier, String name, int level, boolean replacement)
    {
        Map<Integer, Integer> materials = Map.of(ItemID.GOLD_LEAF, 1);
        UpgradeEngine.Recipe recipe = new UpgradeEngine.Recipe(row, name, Map.of(Skill.CONSTRUCTION, level),
            materials, -1, List.of(), false);
        return new UpgradeOption("Spirit tree", recipe, replacement, false, false, "",
            List.of(new UpgradeOption.Step(tier, name, level, replacement)), materials);
    }

    private static UpgradeOption option(int row, String name, int level, Map<Integer, Integer> materials,
        boolean replacement, boolean removeDecoration, String requirements)
    {
        UpgradeEngine.Recipe recipe = new UpgradeEngine.Recipe(row, name, Map.of(Skill.CONSTRUCTION, level),
            materials, -1, List.of(), false);
        return new UpgradeOption("Rug", recipe, replacement, removeDecoration, false, requirements,
            List.of(new UpgradeOption.Step(row, name, level, replacement)), materials);
    }

    private static ShoppingList.Placement rug(String id, String location, UpgradeOption... options)
    {
        return new ShoppingList.Placement(id, RUG, location, List.of(options), "slot:" + id, false, room(location));
    }

    private static ShoppingList.Room room(String name)
    {
        return new ShoppingList.Room(name, name, 0, 0, 0);
    }

    private static ShoppingList.Entry at(ShoppingList.Snapshot snapshot, String location)
    {
        return snapshot.placements.stream().filter(placement -> placement.location.equals(location))
            .findFirst().orElseThrow();
    }

    private static Map<Integer, Long> quantities(List<ShoppingList.Material> materials)
    {
        return materials.stream().collect(Collectors.toMap(material -> material.itemId, material -> material.quantity));
    }
}
