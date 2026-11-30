package com.houseupgrades;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import net.runelite.api.Skill;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class MaterialListPanelTest
{
    @Test
    public void changingRequirementsRetainsOnlyUnchangedRowsInTheNewOrder() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            verifyRowReuse(false);
            verifyRowReuse(true);
        });
    }

    private static void verifyRowReuse(boolean aggregate)
    {
        List<Integer> spritesRequested = new ArrayList<>();
        MaterialListPanel panel = new MaterialListPanel(itemId ->
        {
            spritesRequested.add(itemId);
            return null;
        }, 176, aggregate);
        Map<Integer, String> names = Map.of(100, "Cloth", 101, "Limestone", 102, "Plank", 103, "Nails");
        Map<Integer, Integer> initial = Map.of(100, 1, 101, 2, 102, 3);
        panel.update(materials(initial, Map.of(101, 1L), names));
        JComponent cloth = (JComponent) panel.getComponent(0);
        JComponent limestone = (JComponent) panel.getComponent(1);
        JComponent plank = (JComponent) panel.getComponent(2);
        assertEquals(List.of(100, 101, 102), spritesRequested);
        assertEquals("Have 1 / Need 2", limestone.getToolTipText());

        panel.update(materials(initial, Map.of(101, 2L), names));
        assertSame(limestone, panel.getComponent(1));
        assertEquals("Have 2 / Need 2", limestone.getToolTipText());
        assertEquals(List.of(100, 101, 102), spritesRequested);

        panel.update(materials(Map.of(101, 2, 102, 4, 103, 1), Map.of(101, 3L, 102, 1L), names));
        assertSame(limestone, panel.getComponent(0));
        assertEquals("Have 3 / Need 2", limestone.getToolTipText());
        assertEquals("Have 3 / Need 2", limestone.getAccessibleContext().getAccessibleDescription());
        assertEquals("Nails", panel.getComponent(1).getAccessibleContext().getAccessibleName());
        JComponent morePlanks = (JComponent) panel.getComponent(2);
        assertNotSame(plank, morePlanks);
        assertEquals("Have 1 / Need 4", morePlanks.getToolTipText());
        assertNull(cloth.getParent());
        assertNull(plank.getParent());
        assertEquals(List.of(100, 101, 102, 103, 102), spritesRequested);

        panel.update(materials(Map.of(101, 2, 102, 4, 103, 1), Map.of(),
            Map.of(101, "Limestone", 102, "Plank", 103, "Iron nails")));
        assertSame(limestone, panel.getComponent(1));
        assertSame(morePlanks, panel.getComponent(2));
        assertEquals("Iron nails", panel.getComponent(0).getAccessibleContext().getAccessibleName());
        assertEquals(List.of(100, 101, 102, 103, 102, 103), spritesRequested);
        panel.update(List.of());
        assertEquals(0, panel.getComponentCount());
        assertNull(limestone.getParent());
        assertNull(morePlanks.getParent());
    }

    private static List<ShoppingList.Material> materials(Map<Integer, Integer> requirements, Map<Integer, Long> stock,
        Map<Integer, String> names)
    {
        UpgradeEngine.Recipe recipe = new UpgradeEngine.Recipe(1, "Chair", Map.of(Skill.CONSTRUCTION, 1),
            requirements, -1, List.of(), false);
        UpgradeOption option = new UpgradeOption("Chair space", recipe, false, false, true, "",
            List.of(new UpgradeOption.Step(1, "Chair", 1, true)), requirements);
        ShoppingList.Room room = new ShoppingList.Room("room", "Room", 0, 0, 0);
        ShoppingList.Placement placement = new ShoppingList.Placement("slot", 0, "Room", List.of(option),
            "slot", false, room);
        ShoppingList shopping = new ShoppingList();
        shopping.updateInventory(stock);
        ShoppingList.Snapshot snapshot = shopping.update(1, true, List.of(placement), names::get);
        return shopping.select(snapshot.placements.get(0).id, 1).totals;
    }
}
