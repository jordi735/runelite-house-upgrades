package com.houseupgrades;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

final class ShoppingList
{
    private static final Comparator<Material> MATERIAL_ORDER = Comparator.comparing(
        (Material material) -> material.name, String.CASE_INSENSITIVE_ORDER)
        .thenComparingInt(material -> material.itemId);
    private static final Comparator<Option> TARGET_ORDER = Comparator
        .comparingInt((Option option) -> option.requiredConstruction).reversed()
        .thenComparing(Comparator.comparingInt((Option option) -> option.secondarySkillLevel).reversed())
        .thenComparing(option -> option.replacement)
        .thenComparingInt(option -> option.steps.size())
        .thenComparing(option -> option.title, String.CASE_INSENSITIVE_ORDER)
        .thenComparingInt(option -> option.targetRowId);
    private static final Comparator<Room> ROOM_ORDER = Comparator.comparing((Room room) -> room.floor < 0)
        .thenComparingInt(room -> Math.abs(room.floor))
        .thenComparing(room -> room.name, String.CASE_INSENSITIVE_ORDER)
        .thenComparingInt(room -> room.x)
        .thenComparingInt(room -> room.y)
        .thenComparing(room -> room.id);
    private static final Comparator<Placement> PLACEMENT_ORDER = Comparator
        .comparing((Placement placement) -> placement.room, ROOM_ORDER)
        .thenComparingInt(placement -> placement.priority)
        .thenComparing(placement -> placement.options.isEmpty() ? "" : placement.options.get(0).currentName,
            String.CASE_INSENSITIVE_ORDER)
        .thenComparing(placement -> placement.id);

    private final Map<String, Selection> selected = new HashMap<>();
    private Map<String, PlannedSlot> slots = Map.of();
    private Map<Integer, String> itemNames = Map.of();
    private List<Placement> placements = List.of();
    private Map<Integer, Long> inventory = Map.of();
    private long generation;
    private boolean active;
    private Snapshot snapshot = Snapshot.EMPTY;

    Snapshot update(long sceneGeneration, boolean live, List<Placement> nextPlacements,
        IntFunction<String> itemName)
    {
        // Leave the last scan available during a trip to gather supplies.
        List<Placement> sorted = live || !nextPlacements.isEmpty()
            ? nextPlacements.stream().sorted(PLACEMENT_ORDER).collect(Collectors.toList())
            : placements;
        boolean changed = !placements.equals(sorted);
        long nextGeneration = live ? sceneGeneration : generation;
        if (!changed && active == live && generation == nextGeneration)
        {
            return snapshot;
        }

        if (changed)
        {
            List<Placement> next = List.copyOf(sorted);
            refreshPreviews(next, itemName);
            placements = next;
        }
        active = live;
        generation = nextGeneration;
        return buildSnapshot();
    }

    private void refreshPreviews(List<Placement> nextPlacements, IntFunction<String> itemName)
    {
        Map<String, PlannedSlot> nextSlots = new HashMap<>();
        Set<Integer> ingredients = new HashSet<>();
        for (Placement placement : nextPlacements)
        {
            PlannedSlot slot = slots.get(placement.id);
            if (slot == null || !slot.placement.options.equals(placement.options))
            {
                slot = new PlannedSlot(placement);
            }
            nextSlots.put(placement.id, slot);
            ingredients.addAll(slot.ingredients);
        }

        Map<Integer, String> nextNames = new HashMap<>();
        Set<Integer> renamed = new HashSet<>();
        for (int itemId : ingredients)
        {
            String name = itemName.apply(itemId);
            if (name == null || name.isBlank())
            {
                name = "Item " + itemId;
            }
            nextNames.put(itemId, name);
            if (!name.equals(itemNames.get(itemId)))
            {
                renamed.add(itemId);
            }
        }

        for (Placement placement : nextPlacements)
        {
            PlannedSlot slot = nextSlots.get(placement.id);
            if (!slot.placement.sameMetadata(placement))
            {
                slot.placement = placement;
            }
            if (slot.options == null || !Collections.disjoint(slot.ingredients, renamed))
            {
                slot.loadOptions(nextNames, inventory);
            }
            selected.computeIfPresent(placement.id, (id, selection) ->
                selection.advanceTo(placement, slot.options));
        }
        slots = nextSlots;
        itemNames = nextNames;
    }

    Snapshot updateInventory(Map<Integer, Long> counts)
    {
        if (inventory.equals(counts))
        {
            return snapshot;
        }

        Map<Integer, Long> previousCounts = inventory;
        inventory = Map.copyOf(counts);
        Set<Integer> changedIngredients = null;
        for (int itemId : itemNames.keySet())
        {
            if (!Objects.equals(previousCounts.get(itemId), inventory.get(itemId)))
            {
                if (changedIngredients == null)
                {
                    changedIngredients = new HashSet<>();
                }
                changedIngredients.add(itemId);
            }
        }
        if (changedIngredients == null)
        {
            return snapshot;
        }
        boolean changed = false;
        for (PlannedSlot slot : slots.values())
        {
            if (!Collections.disjoint(slot.ingredients, changedIngredients))
            {
                changed |= slot.refreshInventory(inventory);
            }
        }
        return changed ? buildSnapshot() : snapshot;
    }

    Snapshot select(String placementId, Integer targetRowId)
    {
        return applySelection(generation + "/", placementId, targetRowId, false) ? buildSnapshot() : snapshot;
    }

    Snapshot selectAll(Map<String, Integer> targets)
    {
        String prefix = generation + "/";
        boolean changed = false;
        for (Map.Entry<String, Integer> target : targets.entrySet())
        {
            changed |= applySelection(prefix, target.getKey(), target.getValue(), true);
        }
        return changed ? buildSnapshot() : snapshot;
    }

    private boolean applySelection(String prefix, String placementId, Integer targetRowId, boolean keepIncluded)
    {
        if (placementId == null || !placementId.startsWith(prefix))
        {
            return false;
        }
        String id = placementId.substring(prefix.length());
        PlannedSlot slot = slots.get(id);
        if (slot == null)
        {
            return false;
        }
        Selection old = selected.get(id);
        if (targetRowId == null)
        {
            // The remembered target may be temporarily hidden by the current filters.
            return old != null && visibleOption(slot, old.targetRowId) != null && selected.remove(id) != null;
        }
        if (old != null && (old.targetRowId == targetRowId
            || keepIncluded && visibleOption(slot, old.targetRowId) != null))
        {
            return false;
        }
        Option option = visibleOption(slot, targetRowId);
        if (option == null)
        {
            return false;
        }
        selected.put(id, new Selection(slot.placement, option));
        return true;
    }

    private static Option visibleOption(PlannedSlot slot, int rowId)
    {
        for (Option option : slot.options)
        {
            if (option.targetRowId == rowId)
            {
                return option;
            }
        }
        return null;
    }

    void clear()
    {
        selected.clear();
        slots = Map.of();
        itemNames = Map.of();
        placements = List.of();
        inventory = Map.of();
        generation++;
        active = false;
        snapshot = Snapshot.EMPTY;
    }

    private Snapshot buildSnapshot()
    {
        List<Entry> entries = new ArrayList<>(placements.size());
        Map<String, Room> rooms = new LinkedHashMap<>();
        Map<String, List<Entry>> roomEntries = new HashMap<>();
        Map<Integer, Long> totals = new HashMap<>();
        for (Placement placement : placements)
        {
            rooms.putIfAbsent(placement.room.id, placement.room);
            PlannedSlot slot = slots.get(placement.id);
            List<Option> options = slot.options;
            if (options.isEmpty())
            {
                continue;
            }

            Integer selectedTargetRowId = null;
            Selection selection = selected.get(placement.id);
            if (selection != null)
            {
                for (Option option : options)
                {
                    if (option.targetRowId != selection.targetRowId)
                    {
                        continue;
                    }
                    selectedTargetRowId = option.targetRowId;
                    for (Material material : option.materials)
                    {
                        totals.merge(material.itemId, material.quantity, Long::sum);
                    }
                    break;
                }
            }
            Entry entry = slot.entry(generation, selectedTargetRowId);
            entries.add(entry);
            roomEntries.computeIfAbsent(placement.room.id, ignored -> new ArrayList<>()).add(entry);
        }
        List<Material> sortedTotals = new ArrayList<>(totals.size());
        totals.forEach((id, quantity) -> sortedTotals.add(new Material(id, itemNames.get(id), quantity,
            inventory.getOrDefault(id, 0L))));
        sortedTotals.sort(MATERIAL_ORDER);
        snapshot = new Snapshot(active, entries, sortedTotals, groupRooms(rooms, roomEntries));
        return snapshot;
    }

    private static List<RoomGroup> groupRooms(Map<String, Room> rooms, Map<String, List<Entry>> entries)
    {
        Map<String, Integer> counts = new HashMap<>();
        for (Room room : rooms.values())
        {
            counts.merge(room.labelKey(), 1, Integer::sum);
        }

        List<RoomGroup> groups = new ArrayList<>();
        Map<String, Integer> roomNumbers = new HashMap<>();
        for (Room room : rooms.values())
        {
            String key = room.labelKey();
            int number = roomNumbers.merge(key, 1, Integer::sum);
            List<Entry> roomPlacements = entries.get(room.id);
            if (roomPlacements != null)
            {
                String title = counts.get(key) == 1 ? room.name : room.name + " " + number;
                groups.add(new RoomGroup(room.id, title, room.floorLabel(), roomPlacements));
            }
        }
        return groups;
    }

    private static int placementPriority(int installedRowId, List<UpgradeOption> options)
    {
        if (installedRowId == 0)
        {
            return 2;
        }
        for (UpgradeOption option : options)
        {
            if (!option.replacement)
            {
                return 0;
            }
        }
        return 1;
    }

    static final class Placement
    {
        final String id;
        final int installedRowId;
        final int installedTier;
        final String location;
        final List<UpgradeOption> options;
        final String slotId;
        final boolean excluded;
        final Room room;
        private final int priority;

        Placement(String id, int installedRowId, String location, List<UpgradeOption> options,
            String slotId, boolean excluded, Room room)
        {
            this(id, installedRowId, installedRowId, location, options, slotId, excluded, room);
        }

        Placement(String id, int installedRowId, int installedTier, String location, List<UpgradeOption> options,
            String slotId, boolean excluded, Room room)
        {
            this.id = id;
            this.installedRowId = installedRowId;
            this.installedTier = installedTier;
            this.location = location;
            this.options = List.copyOf(options);
            this.slotId = slotId;
            this.excluded = excluded;
            this.room = room;
            priority = placementPriority(installedRowId, this.options);
        }

        @Override
        public boolean equals(Object object)
        {
            if (!(object instanceof Placement))
            {
                return false;
            }
            Placement other = (Placement) object;
            return sameMetadata(other) && options.equals(other.options);
        }

        private boolean sameMetadata(Placement other)
        {
            return this == other || (installedRowId == other.installedRowId && installedTier == other.installedTier
                && excluded == other.excluded
                && id.equals(other.id) && location.equals(other.location)
                && Objects.equals(slotId, other.slotId) && room.equals(other.room));
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(id, installedRowId, installedTier, location, options, slotId, excluded, room);
        }
    }

    private static final class PlannedSlot
    {
        private final Set<Integer> ingredients;
        private Placement placement;
        private List<Option> options;
        private Placement entryPlacement;
        private long entryGeneration;
        private Entry entry;

        private PlannedSlot(Placement placement)
        {
            this.placement = placement;
            Set<Integer> ids = new HashSet<>();
            for (UpgradeOption upgrade : placement.options)
            {
                ids.addAll(upgrade.materials.keySet());
            }
            ingredients = Set.copyOf(ids);
        }

        private void loadOptions(Map<Integer, String> names, Map<Integer, Long> inventory)
        {
            List<Option> result = new ArrayList<>(placement.options.size());
            for (UpgradeOption upgrade : placement.options)
            {
                List<Material> materials = new ArrayList<>(upgrade.materials.size());
                upgrade.materials.forEach((itemId, quantity) -> materials.add(new Material(itemId,
                    names.get(itemId), quantity, inventory.getOrDefault(itemId, 0L))));
                materials.sort(MATERIAL_ORDER);
                result.add(new Option(upgrade, materials));
            }
            result.sort(TARGET_ORDER);
            options = List.copyOf(result);
        }

        private boolean refreshInventory(Map<Integer, Long> inventory)
        {
            List<Option> updated = null;
            for (int i = 0; i < options.size(); i++)
            {
                Option previous = options.get(i);
                Option refreshed = previous.withInventory(inventory);
                if (refreshed == previous)
                {
                    continue;
                }
                if (updated == null)
                {
                    updated = new ArrayList<>(options);
                }
                updated.set(i, refreshed);
            }
            if (updated == null)
            {
                return false;
            }
            options = List.copyOf(updated);
            return true;
        }

        private Entry entry(long generation, Integer selectedTargetRowId)
        {
            if (entry == null || entryPlacement != placement || entryGeneration != generation
                || entry.options != options || !Objects.equals(entry.selectedTargetRowId, selectedTargetRowId))
            {
                entryPlacement = placement;
                entryGeneration = generation;
                entry = new Entry(generation + "/" + placement.id, placement.options.get(0).currentName,
                    placement.location, options, selectedTargetRowId, placement.slotId, placement.excluded);
            }
            return entry;
        }
    }

    static final class Room
    {
        final String id;
        final String name;
        final int floor;
        final int x;
        final int y;

        Room(String id, String name, int floor, int x, int y)
        {
            this.id = id;
            this.name = name;
            this.floor = floor;
            this.x = x;
            this.y = y;
        }

        private String labelKey()
        {
            return floor + ":" + name.toLowerCase(Locale.ROOT);
        }

        private String floorLabel()
        {
            switch (floor)
            {
                case 0:
                    return "Ground floor";
                case 1:
                    return "Upstairs";
                case -1:
                    return "Dungeon";
                default:
                    return "Floor " + floor;
            }
        }

        @Override
        public boolean equals(Object object)
        {
            if (!(object instanceof Room))
            {
                return false;
            }
            Room other = (Room) object;
            return floor == other.floor && x == other.x && y == other.y
                && id.equals(other.id) && name.equals(other.name);
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(id, name, floor, x, y);
        }
    }

    static final class Snapshot
    {
        static final Snapshot EMPTY = new Snapshot(false, List.of(), List.of(), List.of());

        final boolean active;
        final List<Entry> placements;
        final List<Material> totals;
        final List<RoomGroup> rooms;

        private Snapshot(boolean active, List<Entry> placements, List<Material> totals, List<RoomGroup> rooms)
        {
            this.active = active;
            this.placements = List.copyOf(placements);
            this.totals = List.copyOf(totals);
            this.rooms = List.copyOf(rooms);
        }
    }

    static final class RoomGroup
    {
        final String id;
        final String title;
        final String floor;
        final List<Entry> placements;

        private RoomGroup(String id, String title, String floor, List<Entry> placements)
        {
            this.id = id;
            this.title = title;
            this.floor = floor;
            this.placements = List.copyOf(placements);
        }
    }

    static final class Entry
    {
        final String id;
        final String title;
        final String location;
        final List<Option> options;
        final Integer selectedTargetRowId;
        final String slotId;
        final boolean excluded;

        private Entry(String id, String title, String location, List<Option> options,
            Integer selectedTargetRowId, String slotId, boolean excluded)
        {
            this.id = id;
            this.title = title;
            this.location = location;
            this.options = options;
            this.selectedTargetRowId = selectedTargetRowId;
            this.slotId = slotId;
            this.excluded = excluded;
        }

        @Override
        public boolean equals(Object object)
        {
            if (!(object instanceof Entry))
            {
                return false;
            }
            Entry other = (Entry) object;
            return excluded == other.excluded && id.equals(other.id) && title.equals(other.title)
                && location.equals(other.location) && options.equals(other.options)
                && Objects.equals(selectedTargetRowId, other.selectedTargetRowId)
                && Objects.equals(slotId, other.slotId);
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(id, title, location, options, selectedTargetRowId, slotId, excluded);
        }
    }

    static final class Option
    {
        final int targetRowId;
        final int requiredConstruction;
        final int secondarySkillLevel;
        final String title;
        final String requirements;
        final boolean replacement;
        final boolean removeDecoration;
        final boolean empty;
        final List<UpgradeOption.Step> steps;
        final List<Material> materials;
        private final UpgradeOption upgrade;

        private Option(UpgradeOption upgrade, List<Material> materials)
        {
            this.upgrade = upgrade;
            targetRowId = upgrade.targetRowId;
            requiredConstruction = upgrade.requiredConstruction;
            secondarySkillLevel = upgrade.secondarySkillLevel;
            title = upgrade.targetName;
            requirements = upgrade.requirements;
            replacement = upgrade.replacement;
            removeDecoration = upgrade.removeDecoration;
            empty = upgrade.empty;
            steps = upgrade.steps;
            this.materials = List.copyOf(materials);
        }

        private Option withInventory(Map<Integer, Long> counts)
        {
            List<Material> updated = null;
            for (int i = 0; i < materials.size(); i++)
            {
                Material material = materials.get(i);
                long quantity = counts.getOrDefault(material.itemId, 0L);
                if (material.inventoryQuantity == quantity)
                {
                    continue;
                }
                if (updated == null)
                {
                    updated = new ArrayList<>(materials);
                }
                updated.set(i, new Material(material.itemId, material.name, material.quantity, quantity));
            }
            return updated == null ? this : new Option(upgrade, updated);
        }

        @Override
        public boolean equals(Object object)
        {
            if (!(object instanceof Option))
            {
                return false;
            }
            Option other = (Option) object;
            return targetRowId == other.targetRowId && requiredConstruction == other.requiredConstruction
                && secondarySkillLevel == other.secondarySkillLevel
                && replacement == other.replacement && removeDecoration == other.removeDecoration
                && empty == other.empty && title.equals(other.title) && requirements.equals(other.requirements)
                && steps.equals(other.steps) && materials.equals(other.materials);
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(targetRowId, requiredConstruction, secondarySkillLevel, title, requirements,
                replacement, removeDecoration, empty, steps, materials);
        }
    }

    static final class Material
    {
        final int itemId;
        final String name;
        final long quantity;
        final long inventoryQuantity;

        private Material(int itemId, String name, long quantity, long inventoryQuantity)
        {
            this.itemId = itemId;
            this.name = name;
            this.quantity = quantity;
            this.inventoryQuantity = inventoryQuantity;
        }

        boolean hasEnough()
        {
            return inventoryQuantity >= quantity;
        }

        @Override
        public boolean equals(Object object)
        {
            if (!(object instanceof Material))
            {
                return false;
            }
            Material other = (Material) object;
            return itemId == other.itemId && quantity == other.quantity
                && inventoryQuantity == other.inventoryQuantity && name.equals(other.name);
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(itemId, name, quantity, inventoryQuantity);
        }
    }

    private static final class Selection
    {
        final int installedRowId;
        final int installedTier;
        final int targetRowId;
        final boolean replacement;
        final List<Integer> intermediateRows;

        private Selection(Placement placement, Option option)
        {
            this(placement, option.targetRowId, option.replacement,
                option.steps.subList(0, option.steps.size() - 1).stream()
                    .map(step -> step.installedRowId).collect(Collectors.toUnmodifiableList()));
        }

        private Selection(Placement placement, int targetRowId, boolean replacement, List<Integer> intermediateRows)
        {
            installedRowId = placement.installedRowId;
            installedTier = placement.installedTier;
            this.targetRowId = targetRowId;
            this.replacement = replacement;
            this.intermediateRows = intermediateRows;
        }

        private Selection advanceTo(Placement placement, List<Option> options)
        {
            if (placement.installedRowId == installedRowId)
            {
                return this;
            }
            if (placement.installedRowId == targetRowId)
            {
                return null;
            }
            boolean sameTier = placement.installedTier == installedTier;
            int completedStep = sameTier ? -1 : intermediateRows.indexOf(placement.installedTier);
            if (!sameTier && completedStep < 0 && !(replacement && placement.installedRowId == 0))
            {
                return null;
            }
            for (Option option : options)
            {
                if (option.targetRowId == targetRowId)
                {
                    return new Selection(placement, option);
                }
            }
            // Keep the unfinished route if the target is temporarily filtered out.
            return new Selection(placement, targetRowId, sameTier && replacement,
                intermediateRows.subList(completedStep + 1, intermediateRows.size()));
        }
    }
}
