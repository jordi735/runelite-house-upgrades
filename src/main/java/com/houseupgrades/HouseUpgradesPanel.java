package com.houseupgrades;

import static com.houseupgrades.SidebarControls.DIVIDER_COLOR;
import static com.houseupgrades.SidebarControls.REVEAL_ON_FOCUS;
import static com.houseupgrades.SidebarControls.paintKeyboardFocus;
import static com.houseupgrades.SidebarText.LABEL_SIZE;
import static com.houseupgrades.SidebarText.label;
import static com.houseupgrades.SidebarText.setWrappedText;

import com.houseupgrades.SidebarControls.DisclosureButton;
import com.houseupgrades.SidebarControls.KeyboardTab;
import com.houseupgrades.SidebarControls.SidebarCheckBox;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.event.ItemEvent;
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
import java.util.function.IntFunction;
import javax.inject.Inject;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;
import net.runelite.client.util.AsyncBufferedImage;

final class HouseUpgradesPanel extends PluginPanel
{
    private static final String ENTER_HOUSE = "Enter your POH in Building Mode to see available furniture.";
    private static final int CARD_TEXT_WIDTH = 166;
    private final IntFunction<AsyncBufferedImage> itemImages;
    private final Column upgrades = new Column();
    private final Column totals = new Column();
    private final MaterialListPanel totalMaterials;
    private final JPanel materialsHeader = materialsHeader();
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
        tabs.setLayout(new GridLayout(1, 2, 3, 0));
        tabs.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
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
        totalMaterials = new MaterialListPanel(itemImages, 182, true);
        materialsHeader.setVisible(false);
        totalMaterials.setVisible(false);
        totals.add(totalsHint);
        totals.add(materialsHeader);
        totals.add(totalMaterials);
        upgradeTab.setOnSelectEvent(() ->
        {
            if (current != null)
            {
                updateRoomInventory(current.inventory);
            }
            return true;
        });
        materialsTab.setOnSelectEvent(() ->
        {
            if (current != null)
            {
                totalMaterials.updateInventory(current.inventory);
            }
            return true;
        });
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
        ShoppingList.Snapshot previous = current;
        current = snapshot;
        if (previous != null && acknowledged == acknowledgedSelection
            && previous.active == snapshot.active && previous.placements == snapshot.placements
            && previous.rooms == snapshot.rooms && previous.totals == snapshot.totals)
        {
            if (previous.inventory != snapshot.inventory)
            {
                if (materialsTab.isSelected())
                {
                    totalMaterials.updateInventory(snapshot.inventory);
                }
                else
                {
                    updateRoomInventory(snapshot.inventory);
                }
            }
            return;
        }

        List<ShoppingList.Entry> placements = snapshot.placements;
        reconcileSelections(placements, acknowledged);
        acknowledgedSelection = acknowledged;
        scanStatus.setVisible(!snapshot.active && (!placements.isEmpty() || !snapshot.totals.isEmpty()));
        int selected = (int) placements.stream().filter(placement -> placement.selectedTargetRowId != null).count();
        boolean activeChanged = previous == null || previous.active != snapshot.active;
        String emptyUpgrades = snapshot.active ? "No furniture matches your filters." : ENTER_HOUSE;
        updateRooms(snapshot.rooms, emptyUpgrades, activeChanged);

        String materialTabTitle = selected == 0 ? "Materials" : "Materials (" + selected + ")";
        if (!materialTabTitle.equals(materialsTab.getText()))
        {
            materialsTab.setText(materialTabTitle);
        }
        boolean hasTotals = !snapshot.totals.isEmpty();
        boolean guidanceChanged = activeChanged || previous.placements.isEmpty() != placements.isEmpty();
        if (!hasTotals && (guidanceChanged || !totalsHint.isVisible()))
        {
            String hint = placements.isEmpty() ? emptyUpgrades : "Include furniture in your plan to see materials here.";
            setWrappedText(totalsHint, hint, CARD_TEXT_WIDTH);
        }
        totalsHint.setVisible(!hasTotals);
        materialsHeader.setVisible(hasTotals);
        totalMaterials.setVisible(hasTotals);
        if (materialsTab.isSelected())
        {
            totalMaterials.update(snapshot.totals, snapshot.inventory);
        }
        else
        {
            totalMaterials.updateRequirements(snapshot.totals);
        }
    }

    private void updateRoomInventory(Map<Integer, Long> inventory)
    {
        for (RoomSection room : rooms.values())
        {
            room.updateInventory(inventory);
        }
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
                JLabel floor = sectionLabel(group.floor);
                int topSpacing = lastFloor == null ? 0 : 9;
                floor.setBorder(BorderFactory.createEmptyBorder(topSpacing, 2, 5, 2));
                children.add(floor);
                lastFloor = group.floor;
            }
            children.add(rooms.get(group.id));
            children.add(Box.createVerticalStrut(5));
        }
        showChildren(upgrades, children);
    }

    private static JLabel sectionLabel(String text)
    {
        JLabel section = label(true, ColorScheme.LIGHT_GRAY_COLOR);
        section.setText(text);
        section.setFont(section.getFont().deriveFont(12f));
        return section;
    }

    private static JPanel materialsHeader()
    {
        JPanel header = new JPanel(new BorderLayout());
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(1, 7, 5, 29));
        header.add(sectionLabel("Material"), BorderLayout.CENTER);
        header.add(sectionLabel("Need"), BorderLayout.EAST);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, header.getPreferredSize().height));
        return header;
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
        filters.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, DIVIDER_COLOR),
            BorderFactory.createEmptyBorder(7, 9, 7, 9)));
        JLabel visibility = sectionLabel("Visibility");
        visibility.setBorder(BorderFactory.createEmptyBorder(0, 4, 2, 0));
        filters.add(visibility);
        filters.add(showUpgrades);
        filters.add(showReplacements);
        filters.add(showEmptySlots);
        page.add(filters, BorderLayout.NORTH);
        page.add(scroll(upgrades), BorderLayout.CENTER);
        return page;
    }

    private JCheckBox filterCheckbox(String text, String key)
    {
        JCheckBox checkbox = new SidebarCheckBox(text, true);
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
        private final DisclosureButton toggle = new DisclosureButton();
        private final JLabel roomSummary = label(false, ColorScheme.LIGHT_GRAY_COLOR);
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
            content.setBorder(BorderFactory.createEmptyBorder(0, 7, 0, 0));
            content.setVisible(false);
            toggle.setBorder(BorderFactory.createEmptyBorder(6, 7, 1, 7));
            toggle.addItemListener(event ->
            {
                content.setVisible(toggle.isSelected());
                update(group);
                refresh(this);
            });
            selectAll.setFont(FontManager.getDefaultBoldFont().deriveFont(12f));
            selectAll.setBackground(ColorScheme.DARK_GRAY_COLOR);
            selectAll.setForeground(ColorScheme.TEXT_COLOR);
            selectAll.setFocusPainted(false);
            selectAll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(DIVIDER_COLOR, 1, true),
                BorderFactory.createEmptyBorder(2, 6, 2, 6)));
            selectAll.setText("Include all");
            selectAll.setPreferredSize(selectAll.getPreferredSize());
            selectAll.addFocusListener(REVEAL_ON_FOCUS);
            selectAll.addActionListener(event -> selectVisibleSlots());
            JPanel action = new JPanel(new GridBagLayout());
            action.setOpaque(false);
            action.add(selectAll);
            roomSummary.setFont(roomSummary.getFont().deriveFont(12f));
            roomSummary.setVerticalAlignment(SwingConstants.CENTER);
            JPanel metadata = new JPanel(new BorderLayout(4, 0));
            metadata.setOpaque(false);
            metadata.setBorder(BorderFactory.createEmptyBorder(0, 24, 5, 6));
            metadata.add(roomSummary, BorderLayout.CENTER);
            metadata.add(action, BorderLayout.EAST);
            JPanel header = new JPanel(new BorderLayout());
            header.setBackground(ColorScheme.DARKER_GRAY_COLOR);
            header.add(toggle, BorderLayout.NORTH);
            header.add(metadata, BorderLayout.CENTER);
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

        private void updateInventory(Map<Integer, Long> inventory)
        {
            if (toggle.isSelected())
            {
                for (PlacementCard slot : slots.values())
                {
                    slot.updateInventory(inventory);
                }
            }
        }

        private void updateHeader()
        {
            int count = group.placements.size();
            int selected = includedCount();
            String summary = selected > 0 ? selected + " of " + count + " planned"
                : count + (count == 1 ? " slot" : " slots");
            toggle.setCaption(group.title, "");
            if (!summary.equals(roomSummary.getText()))
            {
                roomSummary.setText(summary);
                toggle.getAccessibleContext().setAccessibleDescription(summary);
            }
            if (!group.title.equals(toggle.getToolTipText()))
            {
                toggle.setToolTipText(group.title);
            }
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
        private final DisclosureButton toggle = new DisclosureButton();
        private ShoppingList.Entry entry;
        private String slotLocation = "";
        private Integer manualPreviewRowId;
        private PendingSelection shownPending;
        private int previewIndex = -1;
        private boolean included;
        private RecipeDetails details;

        private PlacementCard(RoomSection room)
        {
            this.room = room;
            setLayout(new BorderLayout());
            setBackground(ColorScheme.DARKER_GRAY_COLOR);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setBorder(BorderFactory.createLineBorder(DIVIDER_COLOR));
            toggle.addItemListener(event -> toggleDetails());
            add(toggle, BorderLayout.NORTH);
        }

        private void toggleDetails()
        {
            if (toggle.isSelected())
            {
                if (details == null)
                {
                    details = new RecipeDetails();
                    add(details, BorderLayout.CENTER);
                }
                details.update();
                details.setVisible(true);
            }
            else
            {
                details.setVisible(false);
            }
            updateCaption();
            refresh(this);
        }

        private void update(ShoppingList.Entry next, String floor)
        {
            PendingSelection pending = pendingSelections.get(next.id);
            if (next.equals(entry) && pending == shownPending)
            {
                updateInventory(current.inventory);
                return;
            }

            String floorSuffix = " · " + floor + " · ";
            int slotStart = next.location.indexOf(floorSuffix);
            slotLocation = slotStart >= 0 ? next.location.substring(slotStart + floorSuffix.length()) : "";

            Integer selectedRow = pending == null ? next.selectedTargetRowId : pending.targetRowId;
            int selectedIndex = optionIndex(next.options, selectedRow);
            int manualIndex = optionIndex(next.options, manualPreviewRowId);
            if (manualIndex < 0)
            {
                manualPreviewRowId = null;
            }
            included = selectedIndex >= 0;
            previewIndex = included ? selectedIndex : manualIndex;
            if (previewIndex < 0 && !next.options.isEmpty())
            {
                previewIndex = 0;
            }

            entry = next;
            shownPending = pending;
            updateCaption();
            if (toggle.isSelected())
            {
                details.update();
            }
        }

        private void updateInventory(Map<Integer, Long> inventory)
        {
            if (toggle.isSelected())
            {
                details.recipeMaterials.updateInventory(inventory);
            }
        }

        private void updateCaption()
        {
            String caption = slotLocation;
            String tooltip = entry.location;
            if (!toggle.isSelected() && included)
            {
                ShoppingList.Option target = previewedOption();
                String planned = target == null ? "Planned" : "Planned " + targetTitle(target);
                caption = slotLocation.isBlank() ? planned : planned + " · " + slotLocation;
                tooltip += " · " + planned;
            }
            toggle.setCaption(entry.title, caption);
            if (!tooltip.equals(toggle.getToolTipText()))
            {
                toggle.setToolTipText(tooltip);
            }
        }

        private String targetTitle(ShoppingList.Option option)
        {
            for (ShoppingList.Option other : entry.options)
            {
                if (other != option && other.title.equals(option.title))
                {
                    return TargetChoice.title(option, true);
                }
            }
            return option.title;
        }

        private ShoppingList.Option previewedOption()
        {
            return previewIndex < 0 ? null : entry.options.get(previewIndex);
        }

        private void notifySelection()
        {
            ShoppingList.Option option = previewedOption();
            Integer target = included && option != null ? option.targetRowId : null;
            PendingSelection pending = new PendingSelection(++issuedSelection, target);
            pendingSelections.put(entry.id, pending);
            shownPending = pending;
            room.updateHeader();
            selectionListener.select(entry.id, target, pending.sequence);
        }

        @Override
        public Dimension getMaximumSize()
        {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        private final class RecipeDetails extends JPanel
        {
            private final JComboBox<TargetChoice> choices = new JComboBox<>();
            private final JCheckBox include = new SidebarCheckBox("Include in totals", false);
            private final JLabel requirements = label(false, ColorScheme.LIGHT_GRAY_COLOR);
            private final JLabel recipeHeading = sectionLabel("Required materials");
            private final JLabel recipeEmpty = label(false, ColorScheme.LIGHT_GRAY_COLOR);
            private final MaterialListPanel recipeMaterials = new MaterialListPanel(itemImages, CARD_TEXT_WIDTH, false);
            private List<ShoppingList.Option> shownChoices = List.of();
            private ShoppingList.Option shownOption;
            private String shownTitle;
            private String shownDescription;
            private boolean updatingControls;

            private RecipeDetails()
            {
                super(new BorderLayout(0, 6));
                choices.setFont(FontManager.getDefaultFont().deriveFont(LABEL_SIZE));
                choices.setMinimumSize(new Dimension(0, choices.getMinimumSize().height));
                choices.addFocusListener(REVEAL_ON_FOCUS);
                choices.addItemListener(event ->
                {
                    if (!updatingControls && event.getStateChange() == ItemEvent.SELECTED)
                    {
                        manualPreviewRowId = ((TargetChoice) event.getItem()).rowId;
                        previewIndex = choices.getSelectedIndex();
                        updatePreview();
                        if (included)
                        {
                            notifySelection();
                        }
                    }
                });

                JLabel targetLabel = sectionLabel("Target");
                targetLabel.setLabelFor(choices);
                include.addItemListener(event ->
                {
                    if (!updatingControls)
                    {
                        included = include.isSelected();
                        notifySelection();
                    }
                });
                JPanel target = new JPanel(new BorderLayout(0, 4));
                target.setOpaque(false);
                target.add(targetLabel, BorderLayout.NORTH);
                target.add(choices, BorderLayout.CENTER);
                target.add(include, BorderLayout.SOUTH);

                JPanel detailsBody = new JPanel(new BorderLayout(0, 4));
                detailsBody.setOpaque(false);
                detailsBody.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, DIVIDER_COLOR),
                    BorderFactory.createEmptyBorder(6, 0, 0, 0)));
                detailsBody.add(requirements, BorderLayout.NORTH);
                JPanel ingredients = new JPanel();
                ingredients.setOpaque(false);
                ingredients.setLayout(new BoxLayout(ingredients, BoxLayout.Y_AXIS));
                recipeHeading.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
                recipeHeading.setVisible(false);
                recipeEmpty.setText("No materials required.");
                recipeEmpty.setVisible(false);
                ingredients.add(recipeHeading);
                ingredients.add(recipeEmpty);
                ingredients.add(recipeMaterials);
                detailsBody.add(ingredients, BorderLayout.CENTER);
                setOpaque(false);
                setBorder(BorderFactory.createEmptyBorder(2, 9, 8, 9));
                add(target, BorderLayout.NORTH);
                add(detailsBody, BorderLayout.CENTER);
            }

            private void update()
            {
                if (!entry.title.equals(shownTitle))
                {
                    shownTitle = entry.title;
                    choices.getAccessibleContext().setAccessibleName("Available upgrades for " + shownTitle);
                    include.getAccessibleContext().setAccessibleName("Include upgrade for " + shownTitle + " in totals");
                }
                updatingControls = true;
                try
                {
                    if (!sameChoices(shownChoices, entry.options))
                    {
                        choices.setModel(new DefaultComboBoxModel<>(targetChoices(entry.options)));
                    }
                    shownChoices = entry.options;
                    if (choices.getSelectedIndex() != previewIndex)
                    {
                        choices.setSelectedIndex(previewIndex);
                    }
                    include.setSelected(included);
                }
                finally
                {
                    updatingControls = false;
                }
                include.setEnabled(!entry.options.isEmpty());
                updatePreview();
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
                    recipeMaterials.updateInventory(current.inventory);
                    return;
                }
                shownOption = option;
                String description = option == null ? "" : describeRecipe(option);
                if (!description.equals(shownDescription))
                {
                    shownDescription = description;
                    if (option == null)
                    {
                        requirements.setText("");
                    }
                    else
                    {
                        setWrappedText(requirements, description, CARD_TEXT_WIDTH);
                    }
                }

                List<ShoppingList.Material> ingredients = option == null ? List.of() : option.materials;
                recipeHeading.setVisible(!ingredients.isEmpty());
                if (option != null && !ingredients.isEmpty())
                {
                    recipeHeading.setText(option.steps.size() > 1 ? "Materials for all steps" : "Required materials");
                }
                recipeEmpty.setVisible(option != null && ingredients.isEmpty());
                recipeMaterials.update(ingredients, current.inventory);
            }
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
            title = title(option, repeatedTitle);
        }

        private static String title(ShoppingList.Option option, boolean repeatedTitle)
        {
            return repeatedTitle ? "Lv. " + option.requiredConstruction + " · " + option.title : option.title;
        }

        @Override
        public String toString()
        {
            return title;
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
