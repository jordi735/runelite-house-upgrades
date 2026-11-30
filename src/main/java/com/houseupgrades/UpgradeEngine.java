package com.houseupgrades;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.ToIntFunction;
import net.runelite.api.Skill;
import net.runelite.api.gameval.DBTableID.Furniture;

final class UpgradeEngine
{
    private static final int RAGING_ECHOES_SCRYING_POOL = Furniture.Row.POH_TELEPORT_CENTREPIECE_LEAGUE5;
    private static final Set<Integer> SCROLL_FINISHES = Set.of(
        Furniture.Row.POH_PORTAL_FRAME_LEAGUE_5, RAGING_ECHOES_SCRYING_POOL,
        Furniture.Row.POH_PORTAL_NEXUS_LEAGUE_5, Furniture.Row.LEAGUE_5_POH_SUPERIOR_GARDEN_TELEPORT_TREERING,
        Furniture.Row.LEAGUE_5_POH_SUPERIOR_GARDEN_TELEPORT_TREE, Furniture.Row.POH_INCENSE_BURNER_BINGO,
        Furniture.Row.POH_THRONE_8);

    private final Map<Integer, Map<Integer, Integer>> ordinals = new HashMap<>();
    private final Map<Integer, Recipe> recipes = new HashMap<>();
    private final Map<Integer, Map<Integer, FurnitureCatalog.Rule>> rules = new HashMap<>();

    UpgradeEngine(Map<Integer, List<Integer>> hotspotRows, Collection<Recipe> recipes,
        Collection<FurnitureCatalog.Rule> rules)
    {
        for (Map.Entry<Integer, List<Integer>> hotspot : hotspotRows.entrySet())
        {
            Map<Integer, Integer> positions = new HashMap<>();
            List<Integer> rows = hotspot.getValue();
            for (int i = 0; i < rows.size(); i++)
            {
                positions.putIfAbsent(rows.get(i), i + 1);
            }
            ordinals.put(hotspot.getKey(), positions);
        }
        for (Recipe recipe : recipes)
        {
            this.recipes.put(recipe.rowId, recipe);
        }
        for (FurnitureCatalog.Rule rule : rules)
        {
            this.rules.computeIfAbsent(rule.hotspotId, ignored -> new LinkedHashMap<>())
                .put(rule.rowId, rule);
        }
    }

    int installedTier(FurnitureCatalog.Placement placement)
    {
        FurnitureCatalog.Rule rule = rules.getOrDefault(placement.hotspotId, Map.of()).get(placement.rowId);
        return rule == null ? placement.rowId : rule.installedRowId;
    }

    List<UpgradeOption> options(FurnitureCatalog.Placement placement, int baseConstruction,
        ToIntFunction<Skill> otherLevels, boolean crystalSaw, int stewBoost, boolean showReplacements,
        Set<Integer> excludedMaterials, boolean showEventRewards)
    {
        Map<Integer, FurnitureCatalog.Rule> hotspotRules = rules.get(placement.hotspotId);
        boolean empty = placement.rowId == 0;
        Recipe current = recipes.get(placement.rowId);
        FurnitureCatalog.Rule currentRule = hotspotRules == null ? null : hotspotRules.get(placement.rowId);
        if (hotspotRules == null || (!empty && (current == null || currentRule == null)))
        {
            return List.of();
        }

        Map<Integer, Integer> positions = ordinals.getOrDefault(placement.hotspotId, Map.of());
        List<Candidate> candidates = new ArrayList<>();
        int boostedConstruction = baseConstruction + stewBoost;
        for (FurnitureCatalog.Rule rule : hotspotRules.values())
        {
            Recipe recipe = recipes.get(rule.rowId);
            if (recipe == null || (!empty && !rule.progression.equals(currentRule.progression))
                || (!showEventRewards && rule.eventRewardRequired)
                || usesAnyExcludedMaterial(recipe.materials, excludedMaterials))
            {
                continue;
            }

            int construction = boostedConstruction + (crystalSaw && rule.sawEligible ? 3 : 0);
            if (recipe.constructionLevel() <= construction
                && recipe.meetsOtherRequirements(otherLevels))
            {
                candidates.add(new Candidate(rule, recipe, positions.getOrDefault(rule.rowId, -1)));
            }
        }
        if (candidates.isEmpty())
        {
            return List.of();
        }

        Map<String, UpgradeOption> options = new LinkedHashMap<>();
        String currentName = empty ? placement.emptyName : current.name;
        for (List<Candidate> path : pathsFrom(placement.rowId, candidates, positions).values())
        {
            addOption(options, currentName, placement.removeDecoration, empty, false, path);
        }
        if (!empty && showReplacements)
        {
            Recipe installedTier = recipes.getOrDefault(currentRule.installedRowId, current);
            for (List<Candidate> path : pathsFrom(0, candidates, positions).values())
            {
                Candidate target = path.get(path.size() - 1);
                Recipe destinationTier = recipes.getOrDefault(target.rule.installedRowId, target.recipe);
                if (isHigherTier(destinationTier, installedTier)
                    && (path.size() > 1 || target.rule.offerReplacement || target.recipe.accepts(0, target.position)))
                {
                    addOption(options, currentName, placement.removeDecoration, false, true, path);
                }
            }
        }

        List<UpgradeOption> result = new ArrayList<>(options.values());
        result.sort(Comparator.comparing((UpgradeOption option) -> option.replacement)
            .thenComparingInt(option -> option.requiredConstruction)
            .thenComparingInt(option -> option.secondarySkillLevel)
            .thenComparing(option -> option.targetName)
            .thenComparingInt(option -> option.targetRowId));
        return List.copyOf(result);
    }

    private static boolean usesAnyExcludedMaterial(Map<Integer, Integer> materials, Set<Integer> excluded)
    {
        for (Integer item : excluded)
        {
            if (materials.containsKey(item))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean isHigherTier(Recipe target, Recipe installed)
    {
        int construction = Integer.compare(target.constructionLevel(), installed.constructionLevel());
        if (construction != 0)
        {
            return construction > 0;
        }
        // Armour and rune cases keep the same Construction level across tiers.
        return target.levels.keySet().equals(installed.levels.keySet())
            && !target.levels.equals(installed.levels)
            && installed.levels.entrySet().stream().allMatch(requirement ->
                target.levels.get(requirement.getKey()) >= requirement.getValue());
    }

    private static Map<Integer, List<Candidate>> pathsFrom(int startRow, List<Candidate> candidates,
        Map<Integer, Integer> positions)
    {
        Map<Integer, List<Candidate>> found = new LinkedHashMap<>();
        Set<Integer> visited = new HashSet<>();
        Deque<Route> pending = new ArrayDeque<>();
        visited.add(startRow);
        pending.add(new Route(startRow, List.of()));

        while (!pending.isEmpty())
        {
            Route current = pending.removeFirst();
            int source = current.installedRow == 0 ? 0 : positions.getOrDefault(current.installedRow, -1);
            for (Candidate target : candidates)
            {
                int targetRow = target.recipe.rowId;
                if (targetRow == startRow || found.containsKey(targetRow) || !target.accepts(current.installedRow, source))
                {
                    continue;
                }

                List<Candidate> path = new ArrayList<>(current.path);
                path.add(target);
                found.put(targetRow, path);
                if (visited.add(target.rule.installedRowId))
                {
                    pending.addLast(new Route(target.rule.installedRowId, path));
                }
            }
        }
        return found;
    }

    private static void addOption(Map<String, UpgradeOption> options, String currentName, boolean removeDecoration,
        boolean empty, boolean replacement, List<Candidate> path)
    {
        Candidate target = path.get(path.size() - 1);
        // Alternate native recipes for the same visible tier can have different costs.
        // Keep the first reachable route, preferring the installed furniture when possible.
        String key = target.rule.installedRowId + ":" + target.recipe.name;
        if (options.containsKey(key))
        {
            return;
        }

        List<UpgradeOption.Step> steps = new ArrayList<>();
        Map<Integer, Integer> materials = new LinkedHashMap<>();
        Map<Skill, Integer> levels = null;
        for (Candidate candidate : path)
        {
            Recipe recipe = candidate.recipe;
            steps.add(new UpgradeOption.Step(candidate.rule.installedRowId, recipe.name, recipe.constructionLevel(),
                steps.isEmpty() && (empty || replacement)));
            recipe.materials.forEach((item, count) -> materials.merge(item, count, Math::addExact));
            if (recipe.hasOtherRequirements)
            {
                if (levels == null)
                {
                    levels = new EnumMap<>(Skill.class);
                }
                for (Map.Entry<Skill, Integer> requirement : recipe.levels.entrySet())
                {
                    if (requirement.getKey() != Skill.CONSTRUCTION)
                    {
                        levels.merge(requirement.getKey(), requirement.getValue(), Math::max);
                    }
                }
            }
        }
        boolean scrollFinish = SCROLL_FINISHES.contains(target.recipe.rowId);
        String requirements = "";
        if (levels != null || scrollFinish)
        {
            StringJoiner text = new StringJoiner(", ");
            if (levels != null)
            {
                levels.forEach((skill, level) -> text.add(level + " " + skill.getName()));
            }
            if (scrollFinish)
            {
                text.add("Use the scroll on the built furniture");
            }
            requirements = text.toString();
        }
        options.put(key, new UpgradeOption(currentName, target.recipe, replacement, removeDecoration, empty,
            requirements, steps, materials));
    }

    private static final class Candidate
    {
        final FurnitureCatalog.Rule rule;
        final Recipe recipe;
        final int position;

        private Candidate(FurnitureCatalog.Rule rule, Recipe recipe, int position)
        {
            this.rule = rule;
            this.recipe = recipe;
            this.position = position;
        }

        boolean accepts(int sourceRowId, int sourcePosition)
        {
            if (rule.sourceRowOverride != 0)
            {
                return rule.sourceRowOverride == sourceRowId;
            }
            if (sourcePosition == 0)
            {
                return position > 0 && !recipe.hidden && (recipe.accepts(sourcePosition, position)
                    || (recipe.relativeSource < 0 && recipe.absoluteSources.isEmpty()));
            }
            return sourcePosition > 0 && recipe.accepts(sourcePosition, position);
        }
    }

    private static final class Route
    {
        final int installedRow;
        final List<Candidate> path;

        private Route(int installedRow, List<Candidate> path)
        {
            this.installedRow = installedRow;
            this.path = path;
        }
    }

    static final class Recipe
    {
        final int rowId;
        final String name;
        final Map<Skill, Integer> levels;
        final int secondarySkillLevel;
        private final boolean hasOtherRequirements;
        private final int constructionLevel;
        final Map<Integer, Integer> materials;
        final int relativeSource;
        final List<Integer> absoluteSources;
        final boolean hidden;

        Recipe(int rowId, String name, Map<Skill, Integer> levels, Map<Integer, Integer> materials,
            int relativeSource, List<Integer> absoluteSources, boolean hidden)
        {
            this.rowId = rowId;
            this.name = rowId == RAGING_ECHOES_SCRYING_POOL ? "Raging Echoes scrying pool" : name;
            this.levels = Map.copyOf(levels);
            constructionLevel = this.levels.getOrDefault(Skill.CONSTRUCTION, Integer.MAX_VALUE);
            hasOtherRequirements = this.levels.size() > (this.levels.containsKey(Skill.CONSTRUCTION) ? 1 : 0);
            int maximumOtherLevel = hasOtherRequirements ? Integer.MIN_VALUE : 0;
            if (hasOtherRequirements)
            {
                for (Map.Entry<Skill, Integer> requirement : this.levels.entrySet())
                {
                    if (requirement.getKey() != Skill.CONSTRUCTION)
                    {
                        maximumOtherLevel = Math.max(maximumOtherLevel, requirement.getValue());
                    }
                }
            }
            secondarySkillLevel = maximumOtherLevel;
            this.materials = Map.copyOf(materials);
            this.relativeSource = relativeSource;
            this.absoluteSources = List.copyOf(absoluteSources);
            this.hidden = hidden;
        }

        int constructionLevel()
        {
            return constructionLevel;
        }

        private boolean meetsOtherRequirements(ToIntFunction<Skill> playerLevels)
        {
            if (!hasOtherRequirements)
            {
                return true;
            }
            for (Map.Entry<Skill, Integer> requirement : levels.entrySet())
            {
                if (requirement.getKey() != Skill.CONSTRUCTION
                    && playerLevels.applyAsInt(requirement.getKey()) < requirement.getValue())
                {
                    return false;
                }
            }
            return true;
        }

        boolean accepts(int sourcePosition, int targetPosition)
        {
            // Hotspot positions start at one. Position zero is the empty slot.
            return (relativeSource >= 0 && targetPosition > 0
                && sourcePosition == targetPosition - relativeSource)
                || absoluteSources.contains(sourcePosition);
        }
    }
}
