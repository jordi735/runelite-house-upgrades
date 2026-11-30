package com.houseupgrades;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.runelite.api.Skill;

final class UpgradeOption
{
    final String currentName;
    final String targetName;
    final int targetRowId;
    final int requiredConstruction;
    final int secondarySkillLevel;
    final boolean replacement;
    final boolean removeDecoration;
    final boolean empty;
    final String requirements;
    final List<Step> steps;
    final Map<Integer, Integer> materials;

    UpgradeOption(String currentName, UpgradeEngine.Recipe target, boolean replacement, boolean removeDecoration,
        boolean empty, String requirements, List<Step> steps, Map<Integer, Integer> materials)
    {
        this.currentName = currentName;
        targetName = target.name;
        targetRowId = target.rowId;
        requiredConstruction = steps.stream().mapToInt(step -> step.requiredConstruction)
            .max().orElse(target.constructionLevel());
        secondarySkillLevel = target.levels.entrySet().stream()
            .filter(requirement -> requirement.getKey() != Skill.CONSTRUCTION)
            .mapToInt(Map.Entry::getValue)
            .max().orElse(0);
        this.replacement = replacement;
        this.removeDecoration = removeDecoration;
        this.empty = empty;
        this.requirements = requirements;
        this.steps = List.copyOf(steps);
        this.materials = Map.copyOf(materials);
    }

    @Override
    public boolean equals(Object object)
    {
        if (!(object instanceof UpgradeOption))
        {
            return false;
        }
        UpgradeOption other = (UpgradeOption) object;
        return targetRowId == other.targetRowId && requiredConstruction == other.requiredConstruction
            && secondarySkillLevel == other.secondarySkillLevel
            && replacement == other.replacement && removeDecoration == other.removeDecoration && empty == other.empty
            && currentName.equals(other.currentName) && targetName.equals(other.targetName)
            && requirements.equals(other.requirements) && steps.equals(other.steps) && materials.equals(other.materials);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(currentName, targetName, targetRowId, requiredConstruction, secondarySkillLevel, replacement,
            removeDecoration, empty, requirements, steps, materials);
    }

    static final class Step
    {
        final int installedRowId;
        final String title;
        final int requiredConstruction;
        final boolean build;

        Step(int installedRowId, String title, int requiredConstruction, boolean build)
        {
            this.installedRowId = installedRowId;
            this.title = title;
            this.requiredConstruction = requiredConstruction;
            this.build = build;
        }

        @Override
        public boolean equals(Object object)
        {
            if (!(object instanceof Step))
            {
                return false;
            }
            Step other = (Step) object;
            return installedRowId == other.installedRowId && requiredConstruction == other.requiredConstruction
                && build == other.build && title.equals(other.title);
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(installedRowId, title, requiredConstruction, build);
        }
    }
}
