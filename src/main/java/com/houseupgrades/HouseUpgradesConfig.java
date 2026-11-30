package com.houseupgrades;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

@ConfigGroup(HouseUpgradesConfig.GROUP)
public interface HouseUpgradesConfig extends Config
{
    String GROUP = "houseupgrades";
    String SHOW_UPGRADES = "showUpgrades";
    String SHOW_REPLACEMENTS = "showReplacements";
    String SHOW_EMPTY_SLOTS = "showEmptyHotspots";
    String EXCLUDED_SLOTS = "excludedSlots";

    @ConfigSection(
        name = "Visibility",
        description = "Choose which furniture options appear in the house and sidebar",
        position = 0
    )
    String VISIBILITY = "visibility";

    @ConfigSection(
        name = "Construction boosts",
        description = "Set the Construction boosts available to you",
        position = 1
    )
    String CONSTRUCTION_BOOSTS = "constructionBoosts";

    @ConfigSection(
        name = "Materials and unlocks",
        description = "Choose which materials and unlocks to include in recipes",
        position = 2
    )
    String MATERIALS_AND_UNLOCKS = "materialsAndUnlocks";

    @ConfigSection(
        name = "Hidden highlights",
        description = "Manage slots hidden from the in-game highlights",
        position = 3,
        closedByDefault = true
    )
    String HIDDEN_HIGHLIGHTS = "hiddenHighlights";

    @ConfigItem(
        keyName = SHOW_UPGRADES,
        name = "Show upgrades",
        description = "Show upgrades to installed furniture in the house and sidebar",
        position = 0,
        section = VISIBILITY
    )
    default boolean showUpgrades()
    {
        return true;
    }

    @ConfigItem(
        keyName = SHOW_REPLACEMENTS,
        name = "Show replacements",
        description = "Show higher-tier furniture that can be built after removing the current piece",
        position = 1,
        section = VISIBILITY
    )
    default boolean showReplacements()
    {
        return true;
    }

    @ConfigItem(
        keyName = SHOW_EMPTY_SLOTS,
        name = "Show empty slots",
        description = "Show empty furniture slots and their build options in the house and sidebar",
        position = 2,
        section = VISIBILITY
    )
    default boolean showEmptyHotspots()
    {
        return true;
    }

    @ConfigItem(
        keyName = "crystalSaw",
        name = "Crystal saw",
        description = "Include the crystal saw's +3 boost for furniture that can use it",
        position = 0,
        section = CONSTRUCTION_BOOSTS
    )
    default boolean crystalSaw()
    {
        return false;
    }

    @Range(min = 0, max = 5)
    @ConfigItem(
        keyName = "stewBoost",
        name = "Spicy stew boost",
        description = "Plan with this Construction boost. Set to 0 to turn it off",
        position = 1,
        section = CONSTRUCTION_BOOSTS
    )
    default int stewBoost()
    {
        return 0;
    }

    @ConfigItem(
        keyName = "includeGoldLeaf",
        name = "Show builds using gold leaf",
        description = "Include upgrades and replacements whose recipe requires gold leaf",
        position = 0,
        section = MATERIALS_AND_UNLOCKS
    )
    default boolean includeGoldLeaf()
    {
        return true;
    }

    @ConfigItem(
        keyName = "includeMarbleBlock",
        name = "Show builds using marble blocks",
        description = "Include upgrades and replacements whose recipe requires marble blocks",
        position = 1,
        section = MATERIALS_AND_UNLOCKS
    )
    default boolean includeMarbleBlock()
    {
        return true;
    }

    @ConfigItem(
        keyName = "includeCondensedGold",
        name = "Show builds using condensed gold",
        description = "Include upgrades and replacements whose recipe requires condensed gold",
        position = 2,
        section = MATERIALS_AND_UNLOCKS
    )
    default boolean includeCondensedGold()
    {
        return true;
    }

    @ConfigItem(
        keyName = "includeMagicStone",
        name = "Show builds using magic stones",
        description = "Include upgrades and replacements whose recipe requires magic stones",
        position = 3,
        section = MATERIALS_AND_UNLOCKS
    )
    default boolean includeMagicStone()
    {
        return true;
    }

    @ConfigItem(
        keyName = "showEventRewards",
        name = "Show event-reward upgrades",
        description = "Include upgrades and replacements that require a Leagues, Deadman, or other event reward",
        position = 4,
        section = MATERIALS_AND_UNLOCKS
    )
    default boolean showEventRewards()
    {
        return false;
    }

    @ConfigItem(
        keyName = EXCLUDED_SLOTS,
        name = "Excluded slots",
        description = "Furniture slots excluded from POH highlights. Delete a line to restore its highlight.",
        position = 0,
        section = HIDDEN_HIGHLIGHTS
    )
    default String excludedSlots()
    {
        return "";
    }
}
