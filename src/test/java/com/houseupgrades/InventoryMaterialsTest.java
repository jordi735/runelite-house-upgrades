package com.houseupgrades;

import java.util.Map;
import net.runelite.api.Item;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class InventoryMaterialsTest
{
    @Test
    public void countsAllLooseItemsByTheirExactId()
    {
        int notedOakPlank = 8779;
        Map<Integer, Long> counts = InventoryMaterials.count(new Item[]{
            new Item(ItemID.PLANK_OAK, 1),
            new Item(ItemID.PLANK_OAK, 1),
            new Item(notedOakPlank, 27),
            new Item(ItemID.PLANK_TEAK, 0),
            new Item(-1, 0),
            null
        });

        assertEquals(Map.of(ItemID.PLANK_OAK, 2L, notedOakPlank, 27L), counts);
    }

    @Test
    public void poolsUsableNailsForAGenericRequirement()
    {
        Map<Integer, Long> counts = InventoryMaterials.count(new Item[]{
            new Item(ItemID.NAILS_BRONZE, 4),
            new Item(ItemID.NAILS, 3),
            new Item(ItemID.NAILS_DRAGON, 2),
            new Item(ItemID.ANY_NAILS, 100)
        });

        assertEquals(Map.of(ItemID.NAILS_BRONZE, 4L, ItemID.NAILS, 3L, ItemID.NAILS_DRAGON, 2L,
            ItemID.ANY_NAILS, 9L), counts);
    }

    @Test
    public void jewelleryBoxesAcceptHigherChargesButIgnoreLowerCharges()
    {
        Map<Integer, Long> counts = InventoryMaterials.count(new Item[]{
            new Item(ItemID.AMULET_OF_GLORY_4, 1),
            new Item(ItemID.AMULET_OF_GLORY_5, 2),
            new Item(ItemID.AMULET_OF_GLORY_6, 3),
            new Item(ItemID.AMULET_OF_GLORY_3, 10),
            new Item(ItemID.JEWL_BRACELET_OF_COMBAT_5, 2),
            new Item(ItemID.JEWL_BRACELET_OF_COMBAT_6, 3),
            new Item(ItemID.JEWL_NECKLACE_OF_SKILLS_5, 3),
            new Item(ItemID.JEWL_NECKLACE_OF_SKILLS_6, 2)
        });
        assertEquals(Long.valueOf(6), counts.get(ItemID.AMULET_OF_GLORY_4));
        assertEquals(Long.valueOf(5), counts.get(ItemID.JEWL_BRACELET_OF_COMBAT_4));
        assertEquals(Long.valueOf(5), counts.get(ItemID.JEWL_NECKLACE_OF_SKILLS_4));
        assertEquals(Long.valueOf(3), counts.get(ItemID.AMULET_OF_GLORY_6));
    }
}
