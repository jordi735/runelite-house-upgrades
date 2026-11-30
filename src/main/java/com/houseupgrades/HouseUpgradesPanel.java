package com.houseupgrades;

import static com.houseupgrades.SidebarText.LABEL_SIZE;
import static com.houseupgrades.SidebarText.escapeHtml;
import static com.houseupgrades.SidebarText.label;
import static com.houseupgrades.SidebarText.setWrappedText;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.ItemEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.accessibility.AccessibleAction;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.accessibility.AccessibleState;
import javax.accessibility.AccessibleStateSet;
import javax.inject.Inject;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;
import net.runelite.client.util.AsyncBufferedImage;

final class HouseUpgradesPanel extends PluginPanel
{
    private static final String ENTER_HOUSE = "Enter your house in building mode to see available upgrades.";
    private static final int CARD_TEXT_WIDTH = 176;
    private static final Color HIDE_HIGHLIGHT_COLOR = new Color(0xe57373);
    private static final FocusAdapter REVEAL_ON_FOCUS = new FocusAdapter()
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

    private final IntFunction<AsyncBufferedImage> itemImages;
    private final Column upgrades = new Column();
    private final Column totals = new Column();
    private final MaterialListPanel totalMaterials;
    private final JLabel totalsHint = message(ENTER_HOUSE);
    private final MaterialTab materialsTab;
    private final JLabel scanStatus = label(false, ColorScheme.LIGHT_GRAY_COLOR);
    private final JCheckBox showUpgrades = filterCheckbox("Show upgrades", HouseUpgradesConfig.SHOW_UPGRADES);
    private final JCheckBox showReplacements = filterCheckbox("Show replacements", HouseUpgradesConfig.SHOW_REPLACEMENTS);
    private final JCheckBox showEmptySlots = filterCheckbox("Show empty slots", HouseUpgradesConfig.SHOW_EMPTY_SLOTS);
    private final Map<String, RoomSection> rooms = new HashMap<>();
    private final Map<String, PendingSelection> pendingSelections = new HashMap<>();
    private SelectionListener selectionListener = (id, rowId, sequence) -> { };
    private BatchSelectionListener batchSelectionListener = (targets, sequence) -> { };
    private BiConsumer<String, Boolean> filterListener = (key, enabled) -> { };
    private Consumer<ShoppingList.Entry> exclusionListener = entry -> { };
    private ShoppingList.Snapshot current;
    private long issuedSelection;
    private long acknowledgedSelection;
    private List<String> displayedRooms = List.of();

    @Inject
    HouseUpgradesPanel(ItemManager itemManager)
    {
        this(itemManager::getImage);
    }

    HouseUpgradesPanel(IntFunction<AsyncBufferedImage> itemImages)
    {
        super(false);
        this.itemImages = itemImages;
        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARK_GRAY_COLOR);

        scanStatus.setText("Last POH scan");
        scanStatus.setFont(FontManager.getDefaultFont().deriveFont(11f));
        scanStatus.setBorder(BorderFactory.createEmptyBorder(3, 8, 2, 8));
        scanStatus.setVisible(false);

        JPanel page = new JPanel();
        MaterialTabGroup tabs = new MaterialTabGroup(page);
        MaterialTab upgradeTab = new KeyboardTab("Upgrades", tabs, upgradesPage());
        materialsTab = new KeyboardTab("Materials", tabs, scroll(totals));
        tabs.addTab(upgradeTab);
        tabs.addTab(materialsTab);
        tabs.select(upgradeTab);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        header.add(tabs, BorderLayout.NORTH);
        header.add(scanStatus, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);
        add(page, BorderLayout.CENTER);

        upgrades.add(message(ENTER_HOUSE));
        totalMaterials = new MaterialListPanel(itemImages, CARD_TEXT_WIDTH, true);
        totalMaterials.setVisible(false);
        totals.add(totalsHint);
        totals.add(totalMaterials);
    }

    void setSelectionListener(SelectionListener callback)
    {
        selectionListener = callback;
    }

    void setBatchSelectionListener(BatchSelectionListener callback)
    {
        batchSelectionListener = callback;
    }

    void setFilterListener(BiConsumer<String, Boolean> callback)
    {
        filterListener = callback;
    }

    void updateFilters(boolean upgradesEnabled, boolean replacementsEnabled, boolean emptySlotsEnabled)
    {
        showUpgrades.setSelected(upgradesEnabled);
        showReplacements.setSelected(replacementsEnabled);
        showEmptySlots.setSelected(emptySlotsEnabled);
    }

    void setExclusionListener(Consumer<ShoppingList.Entry> callback)
    {
        exclusionListener = callback;
    }

    Integer previewTargetFor(String entryId)
    {
        for (RoomSection room : rooms.values())
        {
            for (ShoppingList.Entry entry : room.group.placements)
            {
                if (entry.id.equals(entryId))
                {
                    return room.previewTargetFor(entry);
                }
            }
        }
        return null;
    }

    void update(ShoppingList.Snapshot snapshot, long acknowledged)
    {
        if (snapshot == current && acknowledged == acknowledgedSelection)
        {
            return;
        }

        List<ShoppingList.Entry> placements = snapshot.placements;
        reconcileSelections(placements, acknowledged);
        acknowledgedSelection = acknowledged;
        scanStatus.setVisible(!snapshot.active && (!placements.isEmpty() || !snapshot.totals.isEmpty()));
        int selected = (int) placements.stream().filter(placement -> placement.selectedTargetRowId != null).count();
        boolean activeChanged = current == null || current.active != snapshot.active;
        String emptyUpgrades = snapshot.active ? "No upgrades match your settings." : ENTER_HOUSE;
        updateRooms(snapshot.rooms, emptyUpgrades, activeChanged);

        String materialTabTitle = selected == 0 ? "Materials" : "Materials (" + selected + ")";
        if (!materialTabTitle.equals(materialsTab.getText()))
        {
            materialsTab.setText(materialTabTitle);
        }
        boolean hasTotals = !snapshot.totals.isEmpty();
        boolean guidanceChanged = activeChanged || current.placements.isEmpty() != placements.isEmpty();
        if (!hasTotals && (guidanceChanged || !totalsHint.isVisible()))
        {
            String hint = placements.isEmpty() ? emptyUpgrades : "Select upgrades to see combined materials.";
            setWrappedText(totalsHint, hint, CARD_TEXT_WIDTH);
        }
        totalsHint.setVisible(!hasTotals);
        totalMaterials.setVisible(hasTotals);
        totalMaterials.update(snapshot.totals);
        current = snapshot;
    }

    private void reconcileSelections(List<ShoppingList.Entry> placements, long acknowledged)
    {
        pendingSelections.values().removeIf(pending -> pending.sequence <= acknowledged);
        if (!pendingSelections.isEmpty())
        {
            Set<String> visiblePlacements = new HashSet<>();
            for (ShoppingList.Entry placement : placements)
            {
                visiblePlacements.add(placement.id);
            }
            pendingSelections.keySet().retainAll(visiblePlacements);
        }
    }

    private void updateRooms(List<ShoppingList.RoomGroup> groups, String emptyMessage, boolean activeChanged)
    {
        List<String> ids = new ArrayList<>(groups.size());
        for (ShoppingList.RoomGroup group : groups)
        {
            ids.add(group.id);
            rooms.computeIfAbsent(group.id, ignored -> new RoomSection()).update(group);
        }
        if (displayedRooms.equals(ids) && (!groups.isEmpty() || !activeChanged))
        {
            return;
        }

        rooms.keySet().retainAll(new HashSet<>(ids));
        displayedRooms = ids;
        if (groups.isEmpty())
        {
            showChildren(upgrades, List.of(message(emptyMessage)));
            return;
        }

        List<Component> children = new ArrayList<>();
        String lastFloor = null;
        for (ShoppingList.RoomGroup group : groups)
        {
            if (!group.floor.equals(lastFloor))
            {
                JLabel floor = label(true, ColorScheme.LIGHT_GRAY_COLOR);
                floor.setFont(floor.getFont().deriveFont(12f));
                floor.setText(group.floor);
                int topSpacing = lastFloor == null ? 2 : 8;
                floor.setBorder(BorderFactory.createEmptyBorder(topSpacing, 3, 4, 3));
                children.add(floor);
                lastFloor = group.floor;
            }
            children.add(rooms.get(group.id));
            children.add(Box.createVerticalStrut(4));
        }
        showChildren(upgrades, children);
    }

    private static JToggleButton disclosureButton(Color background)
    {
        JToggleButton button = new JToggleButton()
        {
            @Override
            protected void paintComponent(Graphics graphics)
            {
                super.paintComponent(graphics);
                paintKeyboardFocus(this, graphics);
            }
        };
        button.setFont(FontManager.getDefaultBoldFont().deriveFont(LABEL_SIZE));
        button.setHorizontalAlignment(SwingConstants.LEADING);
        button.setBackground(background);
        button.setForeground(ColorScheme.TEXT_COLOR);
        button.setBorder(BorderFactory.createEmptyBorder(4, 7, 4, 7));
        button.addFocusListener(REVEAL_ON_FOCUS);
        return button;
    }

    private static void setDisclosureText(JToggleButton button, String title, String summary, int width)
    {
        String icon = button.isSelected() ? "▾ " : "▸ ";
        String extra = summary.isBlank() ? "" : "<br><span style='color:#a5a5a5;font-size:11pt;font-weight:normal'>"
            + escapeHtml(summary) + "</span>";
        String text = "<html><div style='width: " + width + "pt'>" + icon + escapeHtml(title) + extra + "</div></html>";
        if (!text.equals(button.getText()))
        {
            button.setText(text);
            button.getAccessibleContext().setAccessibleName(summary.isBlank() ? title : title + ", " + summary);
        }
    }

    private static void paintKeyboardFocus(JComponent component, Graphics graphics)
    {
        if (component.isFocusOwner())
        {
            graphics.setColor(ColorScheme.BRAND_ORANGE);
            graphics.drawRect(1, 1, component.getWidth() - 3, component.getHeight() - 3);
        }
    }

    private static JLabel message(String text)
    {
        JLabel message = label(false, ColorScheme.LIGHT_GRAY_COLOR);
        message.setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
        setWrappedText(message, text, CARD_TEXT_WIDTH);
        return message;
    }

    private static void refresh(JPanel panel)
    {
        panel.revalidate();
        panel.repaint();
    }

    private static void showChildren(JPanel panel, List<Component> children)
    {
        Set<Component> keep = new HashSet<>(children);
        for (Component child : panel.getComponents())
        {
            if (!keep.contains(child))
            {
                panel.remove(child);
            }
        }
        for (int index = 0; index < children.size(); index++)
        {
            Component child = children.get(index);
            if (child.getParent() != panel)
            {
                panel.add(child, index);
            }
            else if (panel.getComponentZOrder(child) != index)
            {
                // Keep any focus inside an existing room or slot while its siblings change.
                panel.setComponentZOrder(child, index);
            }
        }
        refresh(panel);
    }

    private static JScrollPane scroll(Column content)
    {
        JScrollPane scroll = new JScrollPane(content);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(ColorScheme.DARK_GRAY_COLOR);
        return scroll;
    }

    private JPanel upgradesPage()
    {
        JPanel page = new JPanel(new BorderLayout());
        JPanel filters = new JPanel();
        filters.setLayout(new BoxLayout(filters, BoxLayout.Y_AXIS));
        filters.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        filters.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        filters.add(showUpgrades);
        filters.add(showReplacements);
        filters.add(showEmptySlots);
        page.add(filters, BorderLayout.NORTH);
        page.add(scroll(upgrades), BorderLayout.CENTER);
        return page;
    }

    private JCheckBox filterCheckbox(String text, String key)
    {
        JCheckBox checkbox = new JCheckBox(text, true);
        checkbox.setOpaque(false);
        checkbox.setForeground(ColorScheme.TEXT_COLOR);
        checkbox.setFont(FontManager.getDefaultFont().deriveFont(LABEL_SIZE));
        checkbox.addActionListener(event -> filterListener.accept(key, checkbox.isSelected()));
        return checkbox;
    }

    private boolean isIncluded(ShoppingList.Entry entry)
    {
        PendingSelection pending = pendingSelections.get(entry.id);
        return pending == null ? entry.selectedTargetRowId != null : optionIndex(entry.options, pending.targetRowId) >= 0;
    }

    private static int optionIndex(List<ShoppingList.Option> options, Integer rowId)
    {
        if (rowId != null)
        {
            for (int i = 0; i < options.size(); i++)
            {
                if (options.get(i).targetRowId == rowId)
                {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean sameChoices(List<ShoppingList.Option> previous, List<ShoppingList.Option> next)
    {
        if (previous == next)
        {
            return true;
        }
        if (previous.size() != next.size())
        {
            return false;
        }
        for (int i = 0; i < next.size(); i++)
        {
            ShoppingList.Option before = previous.get(i);
            ShoppingList.Option after = next.get(i);
            if (before.targetRowId != after.targetRowId || before.requiredConstruction != after.requiredConstruction
                || !before.title.equals(after.title))
            {
                return false;
            }
        }
        return true;
    }

    private static TargetChoice[] targetChoices(List<ShoppingList.Option> options)
    {
        Set<String> seen = new HashSet<>();
        Set<String> repeated = new HashSet<>();
        for (ShoppingList.Option option : options)
        {
            if (!seen.add(option.title))
            {
                repeated.add(option.title);
            }
        }
        return options.stream().map(option -> new TargetChoice(option, repeated.contains(option.title)))
            .toArray(TargetChoice[]::new);
    }

    private static String describeRecipe(ShoppingList.Option option)
    {
        StringBuilder details = new StringBuilder();
        if (option.removeDecoration)
        {
            details.append("Remove decoration first\n");
        }
        if (option.steps.size() > 1)
        {
            if (option.replacement)
            {
                details.append("Remove existing furniture\n");
            }
            for (UpgradeOption.Step step : option.steps)
            {
                details.append(step.build ? "Build " : "Upgrade to ").append(step.title)
                    .append(" · ").append(step.requiredConstruction).append(" Construction\n");
            }
            details.setLength(details.length() - 1);
        }
        else
        {
            String method = option.replacement ? "Remove and rebuild" : "Direct upgrade";
            details.append(option.empty ? "Build" : method).append("\nConstruction ")
                .append(option.requiredConstruction);
        }
        if (!option.requirements.isBlank())
        {
            details.append(option.steps.size() > 1 ? "\n" : " · ").append(option.requirements);
        }
        return details.toString();
    }

    private final class RoomSection extends JPanel
    {
        private final JToggleButton toggle = disclosureButton(ColorScheme.DARKER_GRAY_COLOR);
        private final JButton selectAll = new JButton()
        {
            @Override
            protected void paintComponent(Graphics graphics)
            {
                super.paintComponent(graphics);
                paintKeyboardFocus(this, graphics);
            }
        };
        private final JPanel content = new JPanel();
        private final Map<String, PlacementCard> slots = new HashMap<>();
        private List<String> displayedSlots = List.of();
        private ShoppingList.RoomGroup group;

        private RoomSection()
        {
            super(new BorderLayout(0, 4));
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
            content.setOpaque(false);
            content.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 0));
            content.setVisible(false);
            toggle.addActionListener(event ->
            {
                content.setVisible(toggle.isSelected());
                update(group);
                refresh(this);
            });
            selectAll.setFont(FontManager.getDefaultFont().deriveFont(LABEL_SIZE));
            selectAll.setBackground(ColorScheme.DARKER_GRAY_COLOR);
            selectAll.setForeground(ColorScheme.TEXT_COLOR);
            selectAll.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
            selectAll.addFocusListener(REVEAL_ON_FOCUS);
            selectAll.addActionListener(event -> selectVisibleSlots());
            JPanel header = new JPanel(new BorderLayout(1, 0));
            header.setOpaque(false);
            header.add(toggle, BorderLayout.CENTER);
            header.add(selectAll, BorderLayout.EAST);
            add(header, BorderLayout.NORTH);
            add(content, BorderLayout.CENTER);
        }

        private void update(ShoppingList.RoomGroup next)
        {
            group = next;
            updateHeader();
            int count = group.placements.size();
            if (!toggle.isSelected())
            {
                return;
            }

            List<String> ids = new ArrayList<>(count);
            for (ShoppingList.Entry placement : group.placements)
            {
                String id = cardId(placement);
                ids.add(id);
                slots.computeIfAbsent(id, ignored -> new PlacementCard(this)).update(placement, group.floor);
            }
            if (!displayedSlots.equals(ids))
            {
                slots.keySet().retainAll(new HashSet<>(ids));
                displayedSlots = ids;
                List<Component> children = new ArrayList<>();
                for (String id : ids)
                {
                    if (!children.isEmpty())
                    {
                        children.add(Box.createVerticalStrut(3));
                    }
                    children.add(slots.get(id));
                }
                showChildren(content, children);
            }
        }

        private void updateHeader()
        {
            int count = group.placements.size();
            int selected = includedCount();
            String summary = count + (count == 1 ? " slot" : " slots");
            if (selected > 0)
            {
                summary += " · " + selected + " selected";
            }
            setDisclosureText(toggle, group.title, summary, 112);
            String action = selected == count ? "Clear all" : "Include all";
            String actionInRoom = action + " visible slots in " + group.title;
            if (!action.equals(selectAll.getText()) || !actionInRoom.equals(selectAll.getToolTipText()))
            {
                selectAll.setText(action);
                selectAll.setToolTipText(actionInRoom);
                selectAll.getAccessibleContext().setAccessibleName(actionInRoom);
            }
            selectAll.setEnabled(count > 0);
        }

        private int includedCount()
        {
            int count = 0;
            for (ShoppingList.Entry entry : group.placements)
            {
                if (isIncluded(entry))
                {
                    count++;
                }
            }
            return count;
        }

        private void selectVisibleSlots()
        {
            boolean clear = includedCount() == group.placements.size();
            Map<String, Integer> targets = new LinkedHashMap<>();
            for (ShoppingList.Entry entry : group.placements)
            {
                if (isIncluded(entry) == clear)
                {
                    targets.put(entry.id, clear ? null : targetFor(entry));
                }
            }
            if (targets.isEmpty())
            {
                return;
            }
            long sequence = ++issuedSelection;
            targets.forEach((entryId, target) -> pendingSelections.put(entryId, new PendingSelection(sequence, target)));
            update(group);
            batchSelectionListener.select(Collections.unmodifiableMap(targets), sequence);
        }

        private Integer previewTargetFor(ShoppingList.Entry entry)
        {
            PlacementCard card = slots.get(cardId(entry));
            Integer manual = card != null && entry.id.equals(card.entry.id) ? card.manualPreviewRowId : null;
            return optionIndex(entry.options, manual) >= 0 ? manual : null;
        }

        private int targetFor(ShoppingList.Entry entry)
        {
            Integer preview = previewTargetFor(entry);
            return preview == null ? entry.options.get(0).targetRowId : preview;
        }

        private String cardId(ShoppingList.Entry entry)
        {
            return entry.slotId == null || entry.slotId.isBlank()
                ? "placement:" + entry.id : "slot:" + entry.slotId;
        }

        @Override
        public Dimension getMaximumSize()
        {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    private final class PlacementCard extends JPanel
    {
        private final RoomSection room;
        private final JToggleButton toggle = disclosureButton(ColorScheme.DARK_GRAY_COLOR);
        private final JPanel detailBody = new JPanel(new BorderLayout(0, 6));
        private final JMenuItem exclude = new JMenuItem("Hide highlight");
        private final JComboBox<TargetChoice> choices = new JComboBox<>();
        private final JCheckBox include = new JCheckBox("Include in totals");
        private final JLabel requirements = label(false, ColorScheme.LIGHT_GRAY_COLOR);
        private final JLabel recipeHeading = label(true, ColorScheme.TEXT_COLOR);
        private final JLabel recipeEmpty = label(false, ColorScheme.LIGHT_GRAY_COLOR);
        private final MaterialListPanel recipeMaterials = new MaterialListPanel(itemImages, CARD_TEXT_WIDTH, false);
        private ShoppingList.Entry entry;
        private String slotLocation = "";
        private ShoppingList.Option shownOption;
        private Integer manualPreviewRowId;
        private PendingSelection shownPending;
        private boolean updatingChoices;

        private PlacementCard(RoomSection room)
        {
            this.room = room;
            setLayout(new BorderLayout());
            setBackground(ColorScheme.DARKER_GRAY_COLOR);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setBorder(BorderFactory.createLineBorder(ColorScheme.BORDER_COLOR));
            toggle.addActionListener(event ->
            {
                detailBody.setVisible(toggle.isSelected());
                if (toggle.isSelected())
                {
                    updatePreview();
                }
                updateCaption();
                refresh(this);
            });
            add(toggle, BorderLayout.NORTH);

            choices.setFont(FontManager.getDefaultFont().deriveFont(LABEL_SIZE));
            choices.setMinimumSize(new Dimension(0, choices.getMinimumSize().height));
            choices.addFocusListener(REVEAL_ON_FOCUS);
            choices.addItemListener(event ->
            {
                if (!updatingChoices && event.getStateChange() == ItemEvent.SELECTED)
                {
                    manualPreviewRowId = ((TargetChoice) event.getItem()).rowId;
                    updatePreview();
                    if (include.isSelected())
                    {
                        notifySelection();
                    }
                }
            });

            JPanel details = new JPanel(new BorderLayout(0, 4));
            details.setOpaque(false);
            details.add(requirements, BorderLayout.NORTH);
            JPanel ingredients = new JPanel();
            ingredients.setOpaque(false);
            ingredients.setLayout(new BoxLayout(ingredients, BoxLayout.Y_AXIS));
            recipeHeading.setText("Materials for all steps");
            recipeHeading.setBorder(BorderFactory.createEmptyBorder(3, 0, 1, 0));
            recipeHeading.setVisible(false);
            recipeEmpty.setText("No materials required.");
            recipeEmpty.setVisible(false);
            ingredients.add(recipeHeading);
            ingredients.add(recipeEmpty);
            ingredients.add(recipeMaterials);
            details.add(ingredients, BorderLayout.CENTER);
            JPanel body = new JPanel(new BorderLayout(0, 5));
            body.setOpaque(false);
            body.add(choices, BorderLayout.NORTH);
            body.add(details, BorderLayout.CENTER);
            detailBody.setOpaque(false);
            detailBody.setBorder(BorderFactory.createEmptyBorder(3, 7, 6, 7));
            detailBody.add(body, BorderLayout.CENTER);
            detailBody.setVisible(false);
            add(detailBody, BorderLayout.CENTER);

            include.setOpaque(false);
            include.setForeground(ColorScheme.TEXT_COLOR);
            include.setFont(FontManager.getDefaultFont().deriveFont(LABEL_SIZE));
            include.addFocusListener(REVEAL_ON_FOCUS);
            include.addActionListener(event -> notifySelection());
            detailBody.add(include, BorderLayout.SOUTH);

            JPopupMenu popup = new JPopupMenu();
            exclude.setEnabled(false);
            exclude.setForeground(HIDE_HIGHLIGHT_COLOR);
            exclude.setToolTipText("Hide the in-game highlight for this furniture slot.");
            exclude.addActionListener(event -> exclusionListener.accept(entry));
            popup.add(exclude);
            setComponentPopupMenu(popup);
            for (Component child : getComponents())
            {
                inheritCardPopup(child);
            }
        }

        private void inheritCardPopup(Component component)
        {
            if (component == choices || !(component instanceof JComponent))
            {
                return;
            }
            JComponent swingComponent = (JComponent) component;
            swingComponent.setInheritsPopupMenu(true);
            for (Component child : swingComponent.getComponents())
            {
                inheritCardPopup(child);
            }
        }

        private void update(ShoppingList.Entry next, String floor)
        {
            PendingSelection pending = pendingSelections.get(next.id);
            if (next.equals(entry) && pending == shownPending)
            {
                return;
            }

            if (entry == null || !next.title.equals(entry.title))
            {
                choices.getAccessibleContext().setAccessibleName("Available upgrades for " + next.title);
                include.getAccessibleContext().setAccessibleName("Include upgrade for " + next.title + " in totals");
            }
            String floorSuffix = " · " + floor + " · ";
            int slotStart = next.location.indexOf(floorSuffix);
            slotLocation = slotStart >= 0 ? next.location.substring(slotStart + floorSuffix.length()) : "";
            toggle.setToolTipText(next.location);

            Integer selectedRow = pending == null ? next.selectedTargetRowId : pending.targetRowId;
            int selectedIndex = optionIndex(next.options, selectedRow);
            int manualIndex = optionIndex(next.options, manualPreviewRowId);
            if (manualIndex < 0)
            {
                manualPreviewRowId = null;
            }
            int previewIndex = selectedIndex >= 0 ? selectedIndex : manualIndex;
            if (previewIndex < 0 && !next.options.isEmpty())
            {
                previewIndex = 0;
            }

            updatingChoices = true;
            try
            {
                if (entry == null || !sameChoices(entry.options, next.options))
                {
                    choices.setModel(new DefaultComboBoxModel<>(targetChoices(next.options)));
                }
                if (choices.getSelectedIndex() != previewIndex)
                {
                    choices.setSelectedIndex(previewIndex);
                }
            }
            finally
            {
                updatingChoices = false;
            }
            include.setSelected(selectedIndex >= 0);
            include.setEnabled(!next.options.isEmpty());
            entry = next;
            shownPending = pending;
            exclude.setEnabled(!next.excluded && next.slotId != null && !next.slotId.isBlank());
            updateCaption();
            if (toggle.isSelected())
            {
                updatePreview();
            }
        }

        private void updateCaption()
        {
            List<String> notes = new ArrayList<>(3);
            if (!slotLocation.isBlank())
            {
                notes.add(slotLocation);
            }
            if (!toggle.isSelected() && include.isSelected())
            {
                Object target = choices.getSelectedItem();
                notes.add(target == null ? "Selected" : "Selected " + target);
            }
            if (entry.excluded)
            {
                notes.add("Highlight hidden");
            }
            setDisclosureText(toggle, entry.title, String.join(" · ", notes), 172);
        }

        private ShoppingList.Option previewedOption()
        {
            int index = choices.getSelectedIndex();
            return index < 0 ? null : entry.options.get(index);
        }

        private void notifySelection()
        {
            ShoppingList.Option option = previewedOption();
            Integer target = include.isSelected() && option != null ? option.targetRowId : null;
            PendingSelection pending = new PendingSelection(++issuedSelection, target);
            pendingSelections.put(entry.id, pending);
            shownPending = pending;
            room.updateHeader();
            selectionListener.select(entry.id, target, pending.sequence);
        }

        private void updatePreview()
        {
            ShoppingList.Option option = previewedOption();
            String target = Objects.toString(choices.getSelectedItem(), null);
            if (!Objects.equals(choices.getToolTipText(), target))
            {
                choices.setToolTipText(target);
            }
            if (Objects.equals(shownOption, option))
            {
                return;
            }
            ShoppingList.Option previous = shownOption;
            shownOption = option;
            if (option != null)
            {
                String description = describeRecipe(option);
                if (previous == null || !description.equals(describeRecipe(previous)))
                {
                    setWrappedText(requirements, description, CARD_TEXT_WIDTH);
                }
            }
            else
            {
                requirements.setText("");
            }
            List<ShoppingList.Material> ingredients = option == null ? List.of() : option.materials;
            recipeHeading.setVisible(option != null && !ingredients.isEmpty() && option.steps.size() > 1);
            recipeEmpty.setVisible(option != null && ingredients.isEmpty());
            recipeMaterials.update(ingredients);
        }

        @Override
        public Dimension getMaximumSize()
        {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    @FunctionalInterface
    interface SelectionListener
    {
        void select(String placementId, Integer targetRowId, long sequence);
    }

    @FunctionalInterface
    interface BatchSelectionListener
    {
        void select(Map<String, Integer> targets, long sequence);
    }

    private static final class PendingSelection
    {
        private final long sequence;
        private final Integer targetRowId;

        private PendingSelection(long sequence, Integer targetRowId)
        {
            this.sequence = sequence;
            this.targetRowId = targetRowId;
        }
    }

    private static final class TargetChoice
    {
        private final int rowId;
        private final String title;

        private TargetChoice(ShoppingList.Option option, boolean repeatedTitle)
        {
            rowId = option.targetRowId;
            title = repeatedTitle ? "Lv. " + option.requiredConstruction + " · " + option.title : option.title;
        }

        @Override
        public String toString()
        {
            return title;
        }
    }

    private static final class KeyboardTab extends MaterialTab
    {
        private final MaterialTabGroup tabs;

        private KeyboardTab(String name, MaterialTabGroup tabs, JComponent content)
        {
            super(name, tabs, content);
            this.tabs = tabs;
            setFont(FontManager.getDefaultBoldFont().deriveFont(LABEL_SIZE));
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
            if (wasSelected && accessibleContext != null)
            {
                accessibleContext.firePropertyChange(AccessibleContext.ACCESSIBLE_STATE_PROPERTY, AccessibleState.SELECTED,
                    null);
            }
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

    private static final class Column extends JPanel implements Scrollable
    {
        private Column()
        {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(ColorScheme.DARK_GRAY_COLOR);
            setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize()
        {
            return new Dimension(PANEL_WIDTH, 0);
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction)
        {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction)
        {
            return Math.max(16, visible.height - 16);
        }

        @Override
        public boolean getScrollableTracksViewportWidth()
        {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight()
        {
            return false;
        }
    }
}
