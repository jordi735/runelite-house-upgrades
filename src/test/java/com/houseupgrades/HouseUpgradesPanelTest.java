package com.houseupgrades;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;
import javax.accessibility.AccessibleValue;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import net.runelite.api.Skill;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;
import org.junit.Test;

public class HouseUpgradesPanelTest
{
    private static final int FINE = 2;
    private static final int ORNATE = 3;

    @Test
    public void openingARecipeCreatesControlsAndPreservesPreviewBeforeAcknowledgement() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(false, false);
            fixture.publish(fixture.shopping.select(fixture.snapshot.placements.get(0).id, FINE));
            fixture.toggle("Gallery");
            assertNull(find(fixture.panel, JComboBox.class, combo -> true));

            fixture.toggle("Sculpture");
            fixture.findRecipeControls();
            assertEquals(1, fixture.choices.getSelectedIndex());
            assertTrue(fixture.requests.isEmpty());
            fixture.include.doClick(0);
            fixture.toggle("Sculpture");
            fixture.toggle("Sculpture");
            assertSame(fixture.choices, find(fixture.panel, JComboBox.class, combo -> true));
            assertEquals(1, fixture.choices.getSelectedIndex());
            assertFalse(fixture.include.isSelected());
            assertEquals(1, fixture.requests.size());
        });
    }

    @Test
    public void reopenedRoomAndBothTabsReadLatestStock() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(true);
            JComponent recipeRow = materialRow(fixture.panel);
            assertEquals("Have 0 / Need 8", recipeRow.getToolTipText());
            fixture.toggle("Gallery");
            fixture.publish(fixture.shopping.updateInventory(Map.of(ItemID.GOLD_LEAF, 7L)));
            assertEquals("Have 0 / Need 8", recipeRow.getToolTipText());
            fixture.toggle("Gallery");
            assertEquals("Have 7 / Need 8", recipeRow.getToolTipText());

            MaterialTabGroup tabs = find(fixture.panel, MaterialTabGroup.class, group -> true);
            JComponent totalRow = materialRow(tabs.getTab(1).getContent());
            assertEquals("Have 0 / Need 8", totalRow.getToolTipText());
            tabs.select(tabs.getTab(1));
            assertSame(totalRow, materialRow(fixture.panel));
            assertEquals("Have 7 / Need 8", totalRow.getToolTipText());
            fixture.publish(fixture.shopping.updateInventory(Map.of(ItemID.GOLD_LEAF, 8L)));
            assertEquals("Have 8 / Need 8", totalRow.getToolTipText());
            assertEquals("Have 7 / Need 8", recipeRow.getToolTipText());
            tabs.select(tabs.getTab(0));
            assertSame(recipeRow, materialRow(fixture.panel));
            assertEquals("Have 8 / Need 8", recipeRow.getToolTipText());
            fixture.publish(fixture.shopping.select(fixture.snapshot.placements.get(0).id, null));
            assertNull(totalRow.getParent());
        });
    }

    @Test
    public void accessibleDisclosuresOpenAndCloseWithoutLosingStock() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(true, false);
            fixture.setDisclosureValue("Gallery", 1);
            assertNull(find(fixture.panel, JComboBox.class, combo -> true));

            fixture.setDisclosureValue("Sculpture", 1);
            fixture.findRecipeControls();
            JComponent row = materialRow(fixture.panel);
            fixture.publish(fixture.shopping.updateInventory(Map.of(ItemID.GOLD_LEAF, 7L)));
            assertEquals("Have 7 / Need 8", row.getToolTipText());

            fixture.setDisclosureValue("Sculpture", 0);
            fixture.publish(fixture.shopping.updateInventory(Map.of(ItemID.GOLD_LEAF, 8L)));
            assertEquals("Have 7 / Need 8", row.getToolTipText());
            fixture.setDisclosureValue("Sculpture", 1);
            assertSame(row, materialRow(fixture.panel));
            assertEquals("Have 8 / Need 8", row.getToolTipText());
            assertTrue(fixture.requests.isEmpty());
        });
    }

    @Test
    public void accessibleIncludeAndAcknowledgementsDoNotEchoSelections() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(true);
            AccessibleValue include = fixture.include.getAccessibleContext().getAccessibleValue();
            assertTrue(include.setCurrentAccessibleValue(0));
            assertFalse(fixture.include.isSelected());
            assertEquals(1, fixture.requests.size());
            fixture.choices.setSelectedIndex(1);
            assertEquals(1, fixture.requests.size());
            fixture.acknowledgeNext();
            assertTrue(fixture.requests.isEmpty());
            assertTrue(fixture.snapshot.totals.isEmpty());

            assertTrue(include.setCurrentAccessibleValue(1));
            assertTrue(fixture.include.isSelected());
            assertEquals(1, fixture.requests.size());
            fixture.acknowledgeNext();
            assertTrue(fixture.requests.isEmpty());
            assertEquals(Integer.valueOf(FINE), fixture.snapshot.placements.get(0).selectedTargetRowId);
        });
    }

    @Test
    public void stockRefreshPreservesPendingIncludeAndNextTarget() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(false);
            fixture.include.doClick(0);
            fixture.publish(fixture.shopping.updateInventory(Map.of(ItemID.GOLD_LEAF, 3L)));
            assertTrue(fixture.include.isSelected());

            fixture.choices.setSelectedIndex(1);
            assertEquals(2, fixture.requests.size());
            fixture.acknowledgeNext();
            assertEquals(1, fixture.choices.getSelectedIndex());
            fixture.acknowledgeNext();
            assertEquals(Integer.valueOf(FINE), fixture.snapshot.placements.get(0).selectedTargetRowId);
            assertEquals(4L, fixture.snapshot.totals.get(0).quantity);
        });
    }

    @Test
    public void olderAcknowledgementDoesNotRestoreAnEarlierTarget() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(true);
            fixture.choices.setSelectedIndex(1);
            fixture.choices.setSelectedIndex(0);
            fixture.acknowledgeNext();
            assertEquals(0, fixture.choices.getSelectedIndex());
            assertTrue(fixture.include.isSelected());
            fixture.acknowledgeNext();
            assertEquals(Integer.valueOf(ORNATE), fixture.snapshot.placements.get(0).selectedTargetRowId);
        });
    }

    @Test
    public void unchangedSnapshotCanAcknowledgeASelection() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(true);
            fixture.include.doClick(0);
            String id = fixture.snapshot.placements.get(0).id;
            ShoppingList.Snapshot cleared = fixture.shopping.select(id, null);
            fixture.publish(cleared);
            fixture.acknowledgeNext();
            assertSame(cleared, fixture.snapshot);

            fixture.publish(fixture.shopping.select(id, FINE));
            assertTrue(fixture.include.isSelected());
            assertEquals(1, fixture.choices.getSelectedIndex());
        });
    }

    @Test
    public void aPlannedTargetTakesPrecedenceOverAnUnselectedSidebarPreview() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(false);
            fixture.choices.setSelectedIndex(1);
            assertEquals("Have 0 / Need 4", materialRow(fixture.panel).getToolTipText());

            String id = fixture.snapshot.placements.get(0).id;
            fixture.publish(fixture.shopping.select(id, ORNATE));
            assertTrue(fixture.include.isSelected());
            assertEquals(0, fixture.choices.getSelectedIndex());
            assertEquals("Have 0 / Need 8", materialRow(fixture.panel).getToolTipText());
            assertTrue(fixture.requests.isEmpty());
        });
    }

    @Test
    public void roomGenerationChangeDropsPendingSelectionForReusedSlot() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(false);
            fixture.include.doClick(0);
            fixture.publish(fixture.scan(2, List.of(fixture.placement)));
            assertFalse(fixture.include.isSelected());
            fixture.acknowledgeNext();
            assertTrue(fixture.snapshot.totals.isEmpty());
        });
    }

    @Test
    public void slotRemovalDropsPendingSelectionBeforeTheSlotReappears() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(false);
            fixture.include.doClick(0);
            fixture.publish(fixture.scan(1, List.of()));
            fixture.publish(fixture.scan(1, List.of(fixture.placement)));
            fixture.openRecipe();
            assertFalse(fixture.include.isSelected());
        });
    }

    @Test
    public void sameNameTargetsShowTheirConstructionLevels() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(false);
            UpgradeOption mahogany = option(FINE, "Basilisk head", 58, 0);
            UpgradeOption gilded = option(ORNATE, "Basilisk head", 78, 2);
            fixture.publishOptions(List.of(mahogany, gilded));

            assertEquals("Lv. 78 · Basilisk head", fixture.choices.getItemAt(0).toString());
            assertEquals("Lv. 58 · Basilisk head", fixture.choices.getItemAt(1).toString());
            assertEquals("Lv. 78 · Basilisk head", fixture.choices.getToolTipText());

            fixture.choices.setSelectedIndex(1);
            assertEquals("Lv. 58 · Basilisk head", fixture.choices.getToolTipText());
            fixture.publishOptions(List.of(mahogany));

            assertEquals("Basilisk head", fixture.choices.getItemAt(0).toString());
            assertEquals("Basilisk head", fixture.choices.getToolTipText());
        });
    }

    @Test
    public void sharedFiltersApplyWithoutWritingBackAndReportUserChanges() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            HouseUpgradesPanel panel = new HouseUpgradesPanel(itemId -> null);
            List<Map.Entry<String, Boolean>> changes = new ArrayList<>();
            panel.setFilterListener((key, enabled) -> changes.add(Map.entry(key, enabled)));
            JCheckBox upgrades = find(panel, JCheckBox.class, control -> "Show upgrades".equals(control.getText()));
            JCheckBox replacements = find(panel, JCheckBox.class, control -> "Show replacements".equals(control.getText()));
            JCheckBox empty = find(panel, JCheckBox.class, control -> "Show empty slots".equals(control.getText()));
            assertNotNull(upgrades);
            assertNotNull(replacements);
            assertNotNull(empty);

            panel.updateFilters(false, true, false);
            assertTrue(changes.isEmpty());
            assertFalse(upgrades.isSelected());
            assertTrue(replacements.isSelected());
            assertFalse(empty.isSelected());

            upgrades.doClick(0);
            replacements.doClick(0);
            empty.doClick(0);
            assertEquals(List.of(Map.entry(HouseUpgradesConfig.SHOW_UPGRADES, true),
                Map.entry(HouseUpgradesConfig.SHOW_REPLACEMENTS, false),
                Map.entry(HouseUpgradesConfig.SHOW_EMPTY_SLOTS, true)), changes);
        });
    }

    @Test
    public void roomActionUsesVisibleSlotsAndKeepsChosenTargets() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(false);
            ShoppingList.Placement chosen = fixture.inRoom("chosen", fixture.placement.room, fixture.placement.options);
            ShoppingList.Placement unchosen = fixture.inRoom("unchosen", fixture.placement.room, fixture.placement.options);
            ShoppingList.Placement hidden = fixture.inRoom("hidden", fixture.placement.room, List.of());
            ShoppingList.Room kitchen = new ShoppingList.Room("kitchen", "Kitchen", 0, 2, 1);
            ShoppingList.Placement elsewhere = fixture.inRoom("elsewhere", kitchen, fixture.placement.options);
            fixture.publish(fixture.scan(1, List.of(fixture.placement, chosen, unchosen, hidden, elsewhere)));
            fixture.publish(fixture.shopping.select("1/chosen", FINE));
            fixture.publish(fixture.shopping.select("1/elsewhere", ORNATE));
            fixture.choices.setSelectedIndex(1);

            JButton bulk = fixture.bulkButton();
            assertEquals("Include all", bulk.getText());
            bulk.doClick(0);
            assertEquals(List.of(Map.of("1/slot", FINE, "1/unchosen", ORNATE)), fixture.batches);
            assertEquals("Clear all", bulk.getText());
            fixture.acknowledgeNext();
            assertEquals(Integer.valueOf(FINE), fixture.selectedTarget("1/chosen"));
            assertEquals(Integer.valueOf(ORNATE), fixture.selectedTarget("1/elsewhere"));

            bulk.doClick(0);
            Map<String, Integer> cleared = fixture.batches.get(1);
            assertEquals(Set.of("1/slot", "1/chosen", "1/unchosen"), cleared.keySet());
            assertTrue(cleared.values().stream().allMatch(row -> row == null));
            assertEquals("Include all", bulk.getText());
            fixture.acknowledgeNext();
            assertEquals(Integer.valueOf(ORNATE), fixture.selectedTarget("1/elsewhere"));
        });
    }

    @Test
    public void roomClearStaysPendingWhenEarlierRoomIncludeIsAcknowledged() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            Fixture fixture = new Fixture(false);
            JButton bulk = fixture.bulkButton();
            bulk.doClick(0);
            assertTrue(fixture.include.isSelected());
            bulk.doClick(0);
            assertFalse(fixture.include.isSelected());
            fixture.acknowledgeNext();
            assertEquals("Include all", bulk.getText());
            assertFalse(fixture.include.isSelected());
            fixture.acknowledgeNext();
            assertTrue(fixture.snapshot.totals.isEmpty());
        });
    }

    private static UpgradeOption option(int row, String title, int level, int leaves)
    {
        UpgradeEngine.Recipe recipe = new UpgradeEngine.Recipe(row, title, Map.of(Skill.CONSTRUCTION, level),
            Map.of(), -1, List.of(), false);
        return new UpgradeOption("Sculpture", recipe, false, false, false, "",
            List.of(new UpgradeOption.Step(row, title, level, false)), Map.of(ItemID.GOLD_LEAF, leaves));
    }

    private static <T extends Component> T find(Container parent, Class<T> type, Predicate<T> match)
    {
        for (Component child : parent.getComponents())
        {
            if (type.isInstance(child) && match.test(type.cast(child)))
            {
                return type.cast(child);
            }
            if (child instanceof Container)
            {
                T result = find((Container) child, type, match);
                if (result != null)
                {
                    return result;
                }
            }
        }
        return null;
    }

    private static JComponent materialRow(Container panel)
    {
        MaterialListPanel materials = find(panel, MaterialListPanel.class, list -> list.getComponentCount() != 0);
        assertNotNull(materials);
        return (JComponent) materials.getComponent(0);
    }

    private static final class Fixture
    {
        private final ShoppingList shopping = new ShoppingList();
        private final HouseUpgradesPanel panel = new HouseUpgradesPanel(itemId -> null);
        private final Queue<Runnable> requests = new ArrayDeque<>();
        private final List<Map<String, Integer>> batches = new ArrayList<>();
        private final ShoppingList.Placement placement;
        private ShoppingList.Snapshot snapshot;
        private long acknowledged;
        private JComboBox<?> choices;
        private JCheckBox include;

        private Fixture(boolean initiallyIncluded)
        {
            this(initiallyIncluded, true);
        }

        private Fixture(boolean initiallyIncluded, boolean openRecipe)
        {
            ShoppingList.Room room = new ShoppingList.Room("gallery", "Gallery", 0, 1, 1);
            placement = new ShoppingList.Placement("slot", 1, "Gallery · Ground floor",
                List.of(option(FINE, "Fine sculpture", 69, 4), option(ORNATE, "Ornate sculpture", 71, 8)),
                "stable-slot", room);
            ShoppingList.Snapshot initial = scan(1, List.of(placement));
            publish(initiallyIncluded ? shopping.select(initial.placements.get(0).id, ORNATE) : initial);
            panel.setSelectionListener((id, row, sequence) -> requests.add(() ->
            {
                acknowledged = sequence;
                publish(shopping.select(id, row));
            }));
            panel.setBatchSelectionListener((targets, sequence) ->
            {
                batches.add(targets);
                requests.add(() ->
                {
                    acknowledged = sequence;
                    ShoppingList.Snapshot next = snapshot;
                    for (Map.Entry<String, Integer> request : targets.entrySet())
                    {
                        next = shopping.select(request.getKey(), request.getValue());
                    }
                    publish(next);
                });
            });
            if (openRecipe)
            {
                openRecipe();
            }
        }

        private ShoppingList.Snapshot scan(long generation, List<ShoppingList.Placement> placements)
        {
            return shopping.update(generation, true, placements, itemId -> "Gold leaf");
        }

        private void openRecipe()
        {
            toggle("Gallery");
            toggle("Sculpture");
            findRecipeControls();
        }

        private void findRecipeControls()
        {
            choices = find(panel, JComboBox.class, combo -> true);
            include = find(panel, JCheckBox.class, check -> "Include in totals".equals(check.getText()));
            assertNotNull(choices);
            assertNotNull(include);
        }

        private void toggle(String title)
        {
            disclosure(title).doClick(0);
        }

        private void setDisclosureValue(String title, int value)
        {
            assertTrue(disclosure(title).getAccessibleContext().getAccessibleValue().setCurrentAccessibleValue(value));
        }

        private JToggleButton disclosure(String title)
        {
            JToggleButton button = find(panel, JToggleButton.class,
                control -> control.getAccessibleContext().getAccessibleName().startsWith(title));
            assertNotNull(button);
            return button;
        }

        private void publish(ShoppingList.Snapshot next)
        {
            snapshot = next;
            panel.update(next, acknowledged);
        }

        private void publishOptions(List<UpgradeOption> options)
        {
            ShoppingList.Placement updated = new ShoppingList.Placement(placement.id, placement.installedRowId,
                placement.location, options, placement.slotId, placement.room);
            publish(scan(1, List.of(updated)));
        }

        private void acknowledgeNext()
        {
            requests.remove().run();
        }

        private ShoppingList.Placement inRoom(String id, ShoppingList.Room room, List<UpgradeOption> options)
        {
            return new ShoppingList.Placement(id, 1, room.name + " · Ground floor", options, id, room);
        }

        private JButton bulkButton()
        {
            JButton button = find(panel, JButton.class, control -> control.getToolTipText() != null
                && control.getToolTipText().endsWith("visible slots in Gallery"));
            assertNotNull(button);
            return button;
        }

        private Integer selectedTarget(String id)
        {
            return snapshot.placements.stream().filter(entry -> entry.id.equals(id))
                .findFirst().orElseThrow().selectedTargetRowId;
        }
    }
}
