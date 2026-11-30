package com.houseupgrades;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HouseUpgradesConfigTest
{
    @Test
    public void settingsSectionsGroupExistingKeys()
    {
        Map<String, String> sections = new HashMap<>();
        for (Method method : HouseUpgradesConfig.class.getDeclaredMethods())
        {
            ConfigItem item = method.getAnnotation(ConfigItem.class);
            if (item != null)
            {
                sections.put(item.keyName(), item.section());
            }
        }
        assertEquals(Map.ofEntries(
            Map.entry("showUpgrades", HouseUpgradesConfig.VISIBILITY),
            Map.entry("showReplacements", HouseUpgradesConfig.VISIBILITY),
            Map.entry("showEmptyHotspots", HouseUpgradesConfig.VISIBILITY),
            Map.entry("crystalSaw", HouseUpgradesConfig.CONSTRUCTION_BOOSTS),
            Map.entry("stewBoost", HouseUpgradesConfig.CONSTRUCTION_BOOSTS),
            Map.entry("includeGoldLeaf", HouseUpgradesConfig.MATERIALS_AND_UNLOCKS),
            Map.entry("includeMarbleBlock", HouseUpgradesConfig.MATERIALS_AND_UNLOCKS),
            Map.entry("includeCondensedGold", HouseUpgradesConfig.MATERIALS_AND_UNLOCKS),
            Map.entry("includeMagicStone", HouseUpgradesConfig.MATERIALS_AND_UNLOCKS),
            Map.entry("showEventRewards", HouseUpgradesConfig.MATERIALS_AND_UNLOCKS),
            Map.entry("excludedSlots", HouseUpgradesConfig.HIDDEN_HIGHLIGHTS)), sections);

        Map<String, Boolean> closed = new HashMap<>();
        for (Field field : HouseUpgradesConfig.class.getDeclaredFields())
        {
            ConfigSection section = field.getAnnotation(ConfigSection.class);
            if (section != null)
            {
                closed.put(section.name(), section.closedByDefault());
            }
        }
        assertEquals(Map.of("Visibility", false, "Construction boosts", false, "Materials and unlocks", false,
            "Hidden highlights", true), closed);
    }

    @Test
    public void visibilityDefaultsKeepAllFurnitureCategoriesOn()
    {
        HouseUpgradesConfig config = new HouseUpgradesConfig() {};
        assertTrue(config.showUpgrades());
        assertTrue(config.showReplacements());
        assertTrue(config.showEmptyHotspots());
        assertFalse(config.showEventRewards());
    }
}
