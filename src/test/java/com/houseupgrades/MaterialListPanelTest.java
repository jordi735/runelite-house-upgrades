package com.houseupgrades;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicHTML;
import net.runelite.api.Skill;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class MaterialListPanelTest
{
    @Test
    public void changingRequirementsRetainsMatchingItemsInTheNewOrder() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            verifyRowReuse(false);
            verifyRowReuse(true);
        });
    }

    @Test
    public void growingQuantityReflowsNameAndUpdatesStockOnTheSameRow() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            List<Integer> spritesRequested = new ArrayList<>();
            MaterialListPanel panel = new MaterialListPanel(itemId ->
            {
                spritesRequested.add(itemId);
                return null;
            }, 182, true);
            panel.setSize(159, 180);
            Map<Integer, String> names = Map.of(100, "Amulet of glory (4)");
            panel.update(materials(Map.of(100, 999), names), Map.of(100, 999L));
            panel.doLayout();
            JPanel row = (JPanel) panel.getComponent(0);
            JLabel name = (JLabel) row.getComponent(1);
            var view = name.getClientProperty(BasicHTML.propertyKey);
            int beforeWidth = name.getPreferredSize().width;
            JPanel amount = (JPanel) row.getComponent(2);
            JLabel status = (JLabel) amount.getComponent(1);
            assertEquals("Enough in inventory", status.getAccessibleContext().getAccessibleName());

            panel.update(materials(Map.of(100, 1000), names), Map.of(100, 999L));
            assertSame(row, panel.getComponent(0));
            assertSame(view, name.getClientProperty(BasicHTML.propertyKey));
            assertTrue(name.getPreferredSize().width < beforeWidth);
            NumberFormat format = NumberFormat.getIntegerInstance();
            assertEquals("Have " + format.format(999) + " / Need " + format.format(1000), row.getToolTipText());
            assertEquals("Still needed", status.getAccessibleContext().getAccessibleName());

            panel.updateInventory(Map.of(100, 1000L));
            assertEquals("Enough in inventory", status.getAccessibleContext().getAccessibleName());
            assertEquals(List.of(100), spritesRequested);
        });
    }

    @Test
    public void changingMaterialNameFontReflowsTheReplacementViewAtTheSameWidth() throws Exception
    {
        SwingUtilities.invokeAndWait(() ->
        {
            MaterialListPanel panel = new MaterialListPanel(itemId -> null, 182, true);
            panel.setSize(159, 180);
            panel.update(materials(Map.of(100, 8), Map.of(100, "Amulet of glory from the edge of a crowded workshop")),
                Map.of());
            panel.doLayout();
            JPanel row = (JPanel) panel.getComponent(0);
            JLabel name = (JLabel) row.getComponent(1);
            int wrappedWidth = name.getPreferredSize().width;
            Object initialView = name.getClientProperty(BasicHTML.propertyKey);

            name.setFont(name.getFont().deriveFont(name.getFont().getSize2D() + 2));
            assertNotSame(initialView, name.getClientProperty(BasicHTML.propertyKey));
            assertEquals(wrappedWidth, name.getPreferredSize().width);
            assertTrue(name.getPreferredSize().height > name.getFontMetrics(name.getFont()).getHeight());

            Object largerFontView = name.getClientProperty(BasicHTML.propertyKey);
            name.updateUI();
            assertNotSame(largerFontView, name.getClientProperty(BasicHTML.propertyKey));
            assertEquals(wrappedWidth, name.getPreferredSize().width);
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
        panel.update(materials(initial, names), Map.of(101, 1L));
        JComponent cloth = (JComponent) panel.getComponent(0);
        JComponent limestone = (JComponent) panel.getComponent(1);
        JComponent plank = (JComponent) panel.getComponent(2);
        assertEquals(List.of(100, 101, 102), spritesRequested);
        assertEquals("Have 1 / Need 2", limestone.getToolTipText());

        panel.updateInventory(Map.of(101, 2L));
        assertSame(limestone, panel.getComponent(1));
        assertEquals("Have 2 / Need 2", limestone.getToolTipText());
        assertEquals(List.of(100, 101, 102), spritesRequested);

        panel.update(materials(Map.of(101, 2, 102, 4, 103, 1), names), Map.of(101, 3L, 102, 1L));
        assertSame(limestone, panel.getComponent(0));
        assertEquals("Have 3 / Need 2", limestone.getToolTipText());
        assertEquals("Have 3 / Need 2", limestone.getAccessibleContext().getAccessibleDescription());
        assertEquals("Nails", panel.getComponent(1).getAccessibleContext().getAccessibleName());
        JComponent morePlanks = (JComponent) panel.getComponent(2);
        assertSame(plank, morePlanks);
        assertEquals("Have 1 / Need 4", morePlanks.getToolTipText());
        assertNull(cloth.getParent());
        assertEquals(List.of(100, 101, 102, 103), spritesRequested);

        panel.update(materials(Map.of(101, 2, 102, 4, 103, 1),
            Map.of(101, "Limestone", 102, "Plank", 103, "Iron nails")), Map.of());
        assertSame(limestone, panel.getComponent(1));
        assertSame(morePlanks, panel.getComponent(2));
        assertEquals("Iron nails", panel.getComponent(0).getAccessibleContext().getAccessibleName());
        assertEquals(List.of(100, 101, 102, 103, 103), spritesRequested);
        panel.update(List.of(), Map.of());
        assertEquals(0, panel.getComponentCount());
        assertNull(limestone.getParent());
        assertNull(morePlanks.getParent());
    }

    private static List<ShoppingList.Material> materials(Map<Integer, Integer> requirements, Map<Integer, String> names)
    {
        UpgradeEngine.Recipe recipe = new UpgradeEngine.Recipe(1, "Chair", Map.of(Skill.CONSTRUCTION, 1),
            requirements, -1, List.of(), false);
        UpgradeOption option = new UpgradeOption("Chair space", recipe, false, false, true, "",
            List.of(new UpgradeOption.Step(1, "Chair", 1, true)), requirements);
        ShoppingList.Room room = new ShoppingList.Room("room", "Room", 0, 0, 0);
        ShoppingList.Placement placement = new ShoppingList.Placement("slot", 0, "Room", List.of(option),
            "slot", room);
        ShoppingList shopping = new ShoppingList();
        ShoppingList.Snapshot snapshot = shopping.update(1, true, List.of(placement), names::get);
        return shopping.select(snapshot.placements.get(0).id, 1).totals;
    }
}
