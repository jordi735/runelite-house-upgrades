package com.houseupgrades;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

@ConfigGroup(HouseUpgradesConfig.GROUP)
public interface HouseUpgradesConfig extends Config
{
    String GROUP = "houseupgrades";
    String EXCLUDED_SLOTS = "excludedSlots";

    @ConfigItem(
        keyName = "crystalSaw",
        name = "Crystal saw",
        description = "Include the crystal saw's +3 boost for furniture that can use it",
        position = 0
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
        position = 1
    )
    default int stewBoost()
    {
        return 0;
    }

    @ConfigItem(
        keyName = "showReplacements",
        name = "Show replacements",
        description = "Highlight higher-tier furniture that can be built after removing the current piece",
        position = 2
    )
    default boolean showReplacements()
    {
        return true;
    }

    @ConfigItem(
        keyName = "showEmptyHotspots",
        name = "Show empty hotspots",
        description = "Highlight empty furniture spots and include their build options in the sidebar",
        position = 3
    )
    default boolean showEmptyHotspots()
    {
        return true;
    }

    @ConfigItem(
        keyName = "includeGoldLeaf",
        name = "Show builds using gold leaf",
        description = "Include upgrades and replacements whose recipe requires gold leaf",
        position = 4
    )
    default boolean includeGoldLeaf()
    {
        return true;
    }

    @ConfigItem(
        keyName = "includeMarbleBlock",
        name = "Show builds using marble blocks",
        description = "Include upgrades and replacements whose recipe requires marble blocks",
        position = 5
    )
    default boolean includeMarbleBlock()
    {
        return true;
    }

    @ConfigItem(
        keyName = "includeCondensedGold",
        name = "Show builds using condensed gold",
        description = "Include upgrades and replacements whose recipe requires condensed gold",
        position = 6
    )
    default boolean includeCondensedGold()
    {
        return true;
    }

    @ConfigItem(
        keyName = "includeMagicStone",
        name = "Show builds using magic stones",
        description = "Include upgrades and replacements whose recipe requires magic stones",
        position = 7
    )
    default boolean includeMagicStone()
    {
        return true;
    }

    @ConfigItem(
        keyName = "showEventRewards",
        name = "Show event-reward upgrades",
        description = "Include upgrades and replacements that require a Leagues, Deadman, or other event reward",
        position = 8
    )
    default boolean showEventRewards()
    {
        return false;
    }

    @ConfigItem(
        keyName = EXCLUDED_SLOTS,
        name = "Excluded slots",
        description = "Furniture slots excluded from POH highlights. Delete a line to restore its highlight.",
        position = 9
    )
    default String excludedSlots()
    {
        return "";
    }
}
