package com.houseupgrades;

import static com.houseupgrades.SidebarText.LABEL_SIZE;
import static com.houseupgrades.SidebarText.label;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import javax.accessibility.AccessibleAction;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.accessibility.AccessibleState;
import javax.accessibility.AccessibleStateSet;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;

final class SidebarControls
{
    static final Color DIVIDER_COLOR = new Color(0x3f3f3f);
    static final FocusAdapter REVEAL_ON_FOCUS = new FocusAdapter()
    {
        @Override
        public void focusGained(FocusEvent event)
        {
            if (!event.isTemporary())
            {
                JComponent component = (JComponent) event.getComponent();
                component.scrollRectToVisible(new Rectangle(0, 0, component.getWidth(), component.getHeight()));
            }
        }
    };

    private SidebarControls()
    {
    }

    static void paintKeyboardFocus(JComponent component, Graphics graphics)
    {
        if (component.isFocusOwner())
        {
            graphics.setColor(ColorScheme.BRAND_ORANGE);
            graphics.drawRect(1, 1, component.getWidth() - 3, component.getHeight() - 3);
        }
    }

    static final class DisclosureButton extends JToggleButton
    {
        private final JLabel title = label(true, ColorScheme.TEXT_COLOR);
        private final JLabel summary = label(false, ColorScheme.LIGHT_GRAY_COLOR);
        private final JLabel arrow = new JLabel(ChevronIcon.CLOSED);

        DisclosureButton()
        {
            setLayout(new BorderLayout(5, 0));
            setOpaque(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder(7, 7, 7, 2));
            addFocusListener(REVEAL_ON_FOCUS);

            title.putClientProperty("html.disable", true);
            summary.putClientProperty("html.disable", true);
            summary.setFont(summary.getFont().deriveFont(12f));
            JPanel caption = new JPanel(new BorderLayout());
            caption.setOpaque(false);
            caption.add(title, BorderLayout.NORTH);
            caption.add(summary, BorderLayout.CENTER);
            add(arrow, BorderLayout.WEST);
            add(caption, BorderLayout.CENTER);
            addItemListener(event -> arrow.setIcon(isSelected() ? ChevronIcon.OPEN : ChevronIcon.CLOSED));
        }

        void setCaption(String name, String detail)
        {
            if (!name.equals(title.getText()) || !detail.equals(summary.getText()))
            {
                title.setText(name);
                summary.setText(detail);
                summary.setVisible(!detail.isBlank());
                getAccessibleContext().setAccessibleName(detail.isBlank() ? name : name + ", " + detail);
            }
        }

        @Override
        protected void paintComponent(Graphics graphics)
        {
            if (getModel().isRollover())
            {
                graphics.setColor(ColorScheme.DARKER_GRAY_HOVER_COLOR);
                graphics.fillRect(0, 0, getWidth(), getHeight());
            }
            super.paintComponent(graphics);
            paintKeyboardFocus(this, graphics);
        }
    }

    private enum ChevronIcon implements Icon
    {
        CLOSED(new int[]{3, 7, 3}, new int[]{3, 6, 9}, ColorScheme.LIGHT_GRAY_COLOR),
        OPEN(new int[]{2, 5, 8}, new int[]{4, 8, 4}, ColorScheme.BRAND_ORANGE);

        private static final int SIZE = 12;
        private static final BasicStroke STROKE = new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        private final int[] pointsX;
        private final int[] pointsY;
        private final Color color;

        ChevronIcon(int[] pointsX, int[] pointsY, Color color)
        {
            this.pointsX = pointsX;
            this.pointsY = pointsY;
            this.color = color;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y)
        {
            Graphics2D line = (Graphics2D) graphics.create();
            line.translate(x, y);
            line.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            line.setStroke(STROKE);
            line.setColor(color);
            line.drawPolyline(pointsX, pointsY, pointsX.length);
            line.dispose();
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

    static final class SidebarCheckBox extends JCheckBox
    {
        SidebarCheckBox(String name, boolean selected)
        {
            super(name, selected);
            setOpaque(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setHorizontalAlignment(SwingConstants.LEADING);
            setForeground(ColorScheme.TEXT_COLOR);
            setFont(FontManager.getDefaultFont().deriveFont(LABEL_SIZE));
            setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
            setIconTextGap(7);
            setIcon(CheckIcon.OFF);
            setDisabledIcon(CheckIcon.OFF);
            setSelectedIcon(CheckIcon.ON);
            setDisabledSelectedIcon(CheckIcon.ON);
            addFocusListener(REVEAL_ON_FOCUS);
        }

        @Override
        public Dimension getMaximumSize()
        {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics graphics)
        {
            if (getModel().isRollover() && isEnabled())
            {
                graphics.setColor(ColorScheme.DARKER_GRAY_HOVER_COLOR);
                graphics.fillRect(0, 0, getWidth(), getHeight());
            }
            super.paintComponent(graphics);
            paintKeyboardFocus(this, graphics);
        }
    }

    private enum CheckIcon implements Icon
    {
        OFF, ON;

        private static final int SIZE = 18;
        private static final Color OUTLINE = new Color(0x939393);
        private static final Color DISABLED_CHECK = new Color(0x777777);
        private static final BasicStroke STROKE = new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        private static final int[] TICK_X = {4, 7, 13};
        private static final int[] TICK_Y = {9, 12, 6};

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y)
        {
            Graphics2D check = (Graphics2D) graphics.create();
            check.translate(x, y);
            check.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (this == ON)
            {
                check.setColor(component.isEnabled() ? ColorScheme.BRAND_ORANGE : DISABLED_CHECK);
                check.fillRoundRect(1, 1, 16, 16, 4, 4);
                check.setColor(ColorScheme.DARKER_GRAY_COLOR);
                check.setStroke(STROKE);
                check.drawPolyline(TICK_X, TICK_Y, TICK_X.length);
            }
            else
            {
                check.setColor(component.isEnabled() ? OUTLINE : DIVIDER_COLOR);
                check.drawRoundRect(1, 1, 15, 15, 4, 4);
            }
            check.dispose();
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

    static final class KeyboardTab extends MaterialTab
    {
        private static final Border ACTIVE_BORDER = tabBorder(ColorScheme.BRAND_ORANGE);
        private static final Border INACTIVE_BORDER = tabBorder(DIVIDER_COLOR);
        private final MaterialTabGroup tabs;

        KeyboardTab(String name, MaterialTabGroup tabs, JComponent content)
        {
            super(name, tabs, content);
            this.tabs = tabs;
            setFont(FontManager.getDefaultBoldFont().deriveFont(LABEL_SIZE));
            setHorizontalAlignment(SwingConstants.CENTER);
            setFocusable(true);
            addFocusListener(new FocusAdapter()
            {
                @Override
                public void focusGained(FocusEvent event)
                {
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent event)
                {
                    repaint();
                }
            });
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "selectTab");
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "selectTab");
            getActionMap().put("selectTab", new AbstractAction()
            {
                @Override
                public void actionPerformed(ActionEvent event)
                {
                    tabs.select(KeyboardTab.this);
                }
            });
        }

        @Override
        public void setForeground(Color color)
        {
            super.setForeground(Color.GRAY.equals(color) ? ColorScheme.LIGHT_GRAY_COLOR : color);
        }

        @Override
        public boolean select()
        {
            boolean wasSelected = isSelected();
            boolean selected = super.select();
            if (selected)
            {
                setBorder(ACTIVE_BORDER);
            }
            if (selected && !wasSelected && accessibleContext != null)
            {
                accessibleContext.firePropertyChange(AccessibleContext.ACCESSIBLE_STATE_PROPERTY, null,
                    AccessibleState.SELECTED);
            }
            return selected;
        }

        @Override
        public void unselect()
        {
            boolean wasSelected = isSelected();
            super.unselect();
            setBorder(INACTIVE_BORDER);
            if (wasSelected && accessibleContext != null)
            {
                accessibleContext.firePropertyChange(AccessibleContext.ACCESSIBLE_STATE_PROPERTY, AccessibleState.SELECTED,
                    null);
            }
        }

        private static Border tabBorder(Color line)
        {
            return BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, line),
                BorderFactory.createEmptyBorder(6, 3, 6, 3));
        }

        @Override
        public AccessibleContext getAccessibleContext()
        {
            if (accessibleContext == null)
            {
                accessibleContext = new AccessibleTab();
            }
            return accessibleContext;
        }

        @Override
        protected void paintComponent(Graphics graphics)
        {
            super.paintComponent(graphics);
            paintKeyboardFocus(this, graphics);
        }

        private final class AccessibleTab extends AccessibleJLabel implements AccessibleAction
        {
            @Override
            public AccessibleRole getAccessibleRole()
            {
                return AccessibleRole.PAGE_TAB;
            }

            @Override
            public AccessibleStateSet getAccessibleStateSet()
            {
                AccessibleStateSet states = super.getAccessibleStateSet();
                states.add(AccessibleState.SELECTABLE);
                if (isSelected())
                {
                    states.add(AccessibleState.SELECTED);
                }
                return states;
            }

            @Override
            public AccessibleAction getAccessibleAction()
            {
                return this;
            }

            @Override
            public int getAccessibleActionCount()
            {
                return 1;
            }

            @Override
            public String getAccessibleActionDescription(int index)
            {
                return index == 0 ? AccessibleAction.CLICK : null;
            }

            @Override
            public boolean doAccessibleAction(int index)
            {
                if (index != 0)
                {
                    return false;
                }
                SwingUtilities.invokeLater(() -> tabs.select(KeyboardTab.this));
                return true;
            }
        }
    }
}
