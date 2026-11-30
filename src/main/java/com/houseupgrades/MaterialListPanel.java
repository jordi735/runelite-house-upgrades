package com.houseupgrades;

import static com.houseupgrades.SidebarText.label;
import static com.houseupgrades.SidebarText.setWrappedText;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.AsyncBufferedImage;

final class MaterialListPanel extends JPanel
{
    private static final int SPRITE_WIDTH = 24;
    private static final int SPRITE_HEIGHT = 22;

    private final IntFunction<AsyncBufferedImage> itemImages;
    private final int textWidth;
    private final boolean aggregate;
    private final NumberFormat quantities = NumberFormat.getIntegerInstance();
    private final List<MaterialRow> rows = new ArrayList<>();
    private List<ShoppingList.Material> materials = List.of();

    MaterialListPanel(IntFunction<AsyncBufferedImage> itemImages, int textWidth, boolean aggregate)
    {
        this.itemImages = itemImages;
        this.textWidth = textWidth;
        this.aggregate = aggregate;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setAlignmentX(Component.LEFT_ALIGNMENT);
        setInheritsPopupMenu(true);
    }

    void update(List<ShoppingList.Material> next)
    {
        if (materials.equals(next))
        {
            return;
        }
        if (sameRequirements(next))
        {
            for (int i = 0; i < next.size(); i++)
            {
                ShoppingList.Material material = next.get(i);
                if (materials.get(i).inventoryQuantity != material.inventoryQuantity)
                {
                    rows.get(i).updateStock(material);
                }
            }
        }
        else
        {
            reconcileRows(next);
        }
        materials = List.copyOf(next);
    }

    private void reconcileRows(List<ShoppingList.Material> next)
    {
        Map<Integer, Integer> previousIndices = new HashMap<>();
        for (int i = 0; i < materials.size(); i++)
        {
            previousIndices.put(materials.get(i).itemId, i);
        }

        List<MaterialRow> updated = new ArrayList<>(next.size());
        for (ShoppingList.Material material : next)
        {
            Integer previousIndex = previousIndices.remove(material.itemId);
            if (previousIndex != null && sameRequirement(materials.get(previousIndex), material))
            {
                MaterialRow row = rows.get(previousIndex);
                if (materials.get(previousIndex).inventoryQuantity != material.inventoryQuantity)
                {
                    row.updateStock(material);
                }
                updated.add(row);
            }
            else
            {
                updated.add(new MaterialRow(material));
            }
        }

        Set<MaterialRow> retained = new HashSet<>(updated);
        for (MaterialRow row : rows)
        {
            if (!retained.contains(row))
            {
                remove(row);
            }
        }
        for (int i = 0; i < updated.size(); i++)
        {
            MaterialRow row = updated.get(i);
            if (row.getParent() != this)
            {
                add(row, i);
            }
            else if (getComponent(i) != row)
            {
                setComponentZOrder(row, i);
            }
        }
        rows.clear();
        rows.addAll(updated);
        revalidate();
        repaint();
    }

    private boolean sameRequirements(List<ShoppingList.Material> next)
    {
        if (materials.size() != next.size())
        {
            return false;
        }
        for (int i = 0; i < next.size(); i++)
        {
            if (!sameRequirement(materials.get(i), next.get(i)))
            {
                return false;
            }
        }
        return true;
    }

    private static boolean sameRequirement(ShoppingList.Material before, ShoppingList.Material after)
    {
        return before.itemId == after.itemId && before.quantity == after.quantity && before.name.equals(after.name);
    }

    @Override
    public Dimension getMaximumSize()
    {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    private JLabel materialSprite(int itemId)
    {
        JLabel sprite = new JLabel();
        sprite.setHorizontalAlignment(JLabel.CENTER);
        sprite.setPreferredSize(new Dimension(SPRITE_WIDTH, SPRITE_HEIGHT));
        AsyncBufferedImage image = itemImages.apply(itemId == ItemID.ANY_NAILS ? ItemID.NAILS : itemId);
        if (image != null)
        {
            sprite.setIcon(new ItemSprite(image));
            image.onLoaded(sprite::repaint);
        }
        return sprite;
    }

    private final class MaterialRow extends JPanel
    {
        private final JLabel quantity = label(true, ColorScheme.TEXT_COLOR);
        private final JLabel check = label(true, ColorScheme.PROGRESS_COMPLETE_COLOR);
        private final JLabel name = label(false, ColorScheme.TEXT_COLOR);
        private final List<JComponent> tooltipTargets;

        private MaterialRow(ShoppingList.Material material)
        {
            int gap = 5;
            setLayout(new BorderLayout(gap, 0));
            setOpaque(aggregate);
            setBackground(ColorScheme.DARKER_GRAY_COLOR);
            setBorder(aggregate ? BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.DARK_GRAY_COLOR),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)) : BorderFactory.createEmptyBorder(1, 0, 1, 0));

            quantity.setText(quantities.format(material.quantity));
            quantity.setHorizontalAlignment(JLabel.RIGHT);
            quantity.setVerticalAlignment(JLabel.CENTER);
            check.setFont(FontManager.getFallbackFont(Font.DIALOG, Font.BOLD, 13));
            check.setHorizontalAlignment(JLabel.CENTER);
            check.setVerticalAlignment(JLabel.CENTER);
            check.setPreferredSize(new Dimension(14, quantity.getPreferredSize().height));
            JPanel amount = new JPanel(new BorderLayout(3, 0));
            amount.setOpaque(false);
            amount.add(quantity, BorderLayout.CENTER);
            amount.add(check, BorderLayout.EAST);

            JLabel sprite = materialSprite(material.itemId);
            name.setVerticalAlignment(JLabel.CENTER);
            int nameWidth = textWidth - 2 * gap - SPRITE_WIDTH - amount.getPreferredSize().width;
            setWrappedText(name, material.name, Math.max(44, nameWidth));
            name.getAccessibleContext().setAccessibleName(material.name);
            getAccessibleContext().setAccessibleName(material.name);
            add(sprite, BorderLayout.WEST);
            add(name, BorderLayout.CENTER);
            add(amount, BorderLayout.EAST);
            setAlignmentX(Component.LEFT_ALIGNMENT);

            tooltipTargets = List.of(this, amount, name, quantity, check, sprite);
            for (JComponent component : tooltipTargets)
            {
                component.setInheritsPopupMenu(true);
            }
            updateStock(material);
        }

        private void updateStock(ShoppingList.Material material)
        {
            String stock = "Have " + quantities.format(material.inventoryQuantity) + " / Need " + quantity.getText();
            boolean ready = material.hasEnough();
            check.setText(ready ? "✓" : "");
            check.getAccessibleContext().setAccessibleName(ready ? "Enough in inventory" : null);
            name.getAccessibleContext().setAccessibleDescription(stock);
            getAccessibleContext().setAccessibleDescription(stock);
            for (JComponent component : tooltipTargets)
            {
                component.setToolTipText(stock);
            }
        }
    }

    private static final class ItemSprite implements Icon
    {
        private final AsyncBufferedImage image;

        private ItemSprite(AsyncBufferedImage image)
        {
            this.image = image;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y)
        {
            int height = image.getHeight() * SPRITE_WIDTH / image.getWidth();
            graphics.drawImage(image, x, y + (SPRITE_HEIGHT - height) / 2, SPRITE_WIDTH, height, component);
        }

        @Override
        public int getIconWidth()
        {
            return SPRITE_WIDTH;
        }

        @Override
        public int getIconHeight()
        {
            return SPRITE_HEIGHT;
        }
    }
}
