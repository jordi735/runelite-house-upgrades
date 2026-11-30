package com.houseupgrades;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Item;
import net.runelite.api.gameval.ItemID;

final class InventoryMaterials
{
    private static final Set<Integer> NAILS = Set.of(
        ItemID.NAILS_BRONZE, ItemID.NAILS_IRON, ItemID.NAILS, ItemID.NAILS_BLACK,
        ItemID.NAILS_MITHRIL, ItemID.NAILS_ADAMANT, ItemID.NAILS_RUNE, ItemID.NAILS_DRAGON);

    // Jewellery boxes accept the listed charge count or higher for the same item.
    private static final Map<Integer, Integer> JEWELLERY_REQUIREMENTS = Map.of(
        ItemID.AMULET_OF_GLORY_5, ItemID.AMULET_OF_GLORY_4,
        ItemID.AMULET_OF_GLORY_6, ItemID.AMULET_OF_GLORY_4,
        ItemID.JEWL_BRACELET_OF_COMBAT_5, ItemID.JEWL_BRACELET_OF_COMBAT_4,
        ItemID.JEWL_BRACELET_OF_COMBAT_6, ItemID.JEWL_BRACELET_OF_COMBAT_4,
        ItemID.JEWL_NECKLACE_OF_SKILLS_5, ItemID.JEWL_NECKLACE_OF_SKILLS_4,
        ItemID.JEWL_NECKLACE_OF_SKILLS_6, ItemID.JEWL_NECKLACE_OF_SKILLS_4);

    private InventoryMaterials()
    {
    }

    static Map<Integer, Long> count(Item[] items)
    {
        Map<Integer, Long> counts = new HashMap<>();
        for (Item item : items)
        {
            if (item == null)
            {
                continue;
            }
            int itemId = item.getId();
            long quantity = item.getQuantity();
            if (itemId <= 0 || quantity <= 0 || itemId == ItemID.ANY_NAILS)
            {
                continue;
            }
            counts.merge(itemId, quantity, Long::sum);
            if (NAILS.contains(itemId))
            {
                counts.merge(ItemID.ANY_NAILS, quantity, Long::sum);
            }
            Integer jewellery = JEWELLERY_REQUIREMENTS.get(itemId);
            if (jewellery != null)
            {
                counts.merge(jewellery, quantity, Long::sum);
            }
        }
        return counts;
    }
}
