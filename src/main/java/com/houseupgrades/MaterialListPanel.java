package com.houseupgrades;

import static com.houseupgrades.SidebarText.label;
import static com.houseupgrades.SidebarText.setWrappedText;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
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
    private int layoutWidth;

    MaterialListPanel(IntFunction<AsyncBufferedImage> itemImages, int textWidth, boolean aggregate)
    {
        this.itemImages = itemImages;
        this.textWidth = textWidth;
        this.aggregate = aggregate;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setAlignmentX(Component.LEFT_ALIGNMENT);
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
    public void doLayout()
    {
        int width = getWidth();
        if (width > 0 && width != layoutWidth)
        {
            layoutWidth = width;
            for (MaterialRow row : rows)
            {
                row.wrapName(width);
            }
        }
        super.doLayout();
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
        private final JLabel status = new JLabel();
        private final JLabel name = label(false, ColorScheme.TEXT_COLOR);
        private final List<JComponent> tooltipTargets;
        private final String materialName;
        private final int fixedWidth;

        private MaterialRow(ShoppingList.Material material)
        {
            int gap = 6;
            setLayout(new BorderLayout(gap, 0));
            setOpaque(aggregate);
            setBackground(ColorScheme.DARKER_GRAY_COLOR);
            setBorder(aggregate ? BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.DARK_GRAY_HOVER_COLOR),
                BorderFactory.createEmptyBorder(3, 7, 3, 7)) : BorderFactory.createEmptyBorder(2, 0, 2, 0));

            quantity.setText(quantities.format(material.quantity));
            quantity.setFont(FontManager.getDefaultBoldFont().deriveFont(14f));
            quantity.setHorizontalAlignment(JLabel.RIGHT);
            quantity.setVerticalAlignment(JLabel.CENTER);
            status.setHorizontalAlignment(JLabel.CENTER);
            status.setVerticalAlignment(JLabel.CENTER);
            status.setPreferredSize(new Dimension(StockIcon.SIZE, StockIcon.SIZE));
            JPanel amount = new JPanel(new BorderLayout(6, 0));
            amount.setOpaque(false);
            amount.add(quantity, BorderLayout.CENTER);
            amount.add(status, BorderLayout.EAST);

            JLabel sprite = materialSprite(material.itemId);
            name.setVerticalAlignment(JLabel.CENTER);
            materialName = material.name;
            fixedWidth = getInsets().left + getInsets().right + 2 * gap + SPRITE_WIDTH + amount.getPreferredSize().width;
            wrapName(layoutWidth > 0 ? layoutWidth : textWidth);
            name.getAccessibleContext().setAccessibleName(material.name);
            getAccessibleContext().setAccessibleName(material.name);
            add(sprite, BorderLayout.WEST);
            add(name, BorderLayout.CENTER);
            add(amount, BorderLayout.EAST);
            setAlignmentX(Component.LEFT_ALIGNMENT);

            tooltipTargets = List.of(this, amount, name, quantity, status, sprite);
            updateStock(material);
        }

        private void wrapName(int width)
        {
            setWrappedText(name, materialName, Math.max(24, width - fixedWidth));
        }

        private void updateStock(ShoppingList.Material material)
        {
            String stock = "Have " + quantities.format(material.inventoryQuantity) + " / Need " + quantity.getText();
            boolean ready = material.hasEnough();
            status.setIcon(ready ? StockIcon.READY : StockIcon.SHORT);
            status.getAccessibleContext().setAccessibleName(ready ? "Enough in inventory" : "Still needed");
            name.getAccessibleContext().setAccessibleDescription(stock);
            getAccessibleContext().setAccessibleDescription(stock);
            for (JComponent component : tooltipTargets)
            {
                component.setToolTipText(stock);
            }
        }
    }

    private enum StockIcon implements Icon
    {
        READY, SHORT;

        private static final int SIZE = 16;
        private static final Color READY_BACKGROUND = new Color(0x254135);
        private static final Color READY_FOREGROUND = new Color(0x93e8b6);
        private static final BasicStroke MARK_STROKE = new BasicStroke(1.7f, BasicStroke.CAP_ROUND,
            BasicStroke.JOIN_ROUND);
        private static final int[] CHECK_X = {4, 7, 12};
        private static final int[] CHECK_Y = {8, 11, 5};

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y)
        {
            Graphics2D mark = (Graphics2D) graphics.create();
            try
            {
                mark.translate(x, y);
                mark.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                mark.setStroke(MARK_STROKE);
                if (this == READY)
                {
                    mark.setColor(READY_BACKGROUND);
                    mark.fillRoundRect(0, 0, SIZE, SIZE, 5, 5);
                    mark.setColor(READY_FOREGROUND);
                    mark.drawPolyline(CHECK_X, CHECK_Y, CHECK_X.length);
                }
                else
                {
                    mark.setColor(ColorScheme.LIGHT_GRAY_COLOR);
                    mark.drawLine(5, 8, 11, 8);
                }
            }
            finally
            {
                mark.dispose();
            }
        }

        @Override
        public int getIconWidth()
        {
            return SIZE;
        }

        @Override
        public int getIconHeight()
        {
            return SIZE;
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
