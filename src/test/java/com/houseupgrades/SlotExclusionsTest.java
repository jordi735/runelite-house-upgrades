package com.houseupgrades;

import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SlotExclusionsTest
{
    private static final String FIRST = "STANDARD:p3:g0:2:3:4166:6031";
    private static final String SECOND = "STANDARD:p3:g0:2:4:4166:6031";

    @Test
    public void addCreatesReadableEntriesForIndividualSlots()
    {
        String first = SlotExclusions.add("", FIRST, "Rug · Parlour · Ground floor");
        String both = SlotExclusions.add(first, SECOND, "Rug · Parlour · Ground floor");

        assertEquals("Rug · Parlour · Ground floor [" + FIRST + "]", first);
        assertEquals(Set.of(FIRST, SECOND), SlotExclusions.read(both));
        assertEquals(both, SlotExclusions.add(both, FIRST, "Opulent rug"));
        assertEquals(Set.of(SECOND), SlotExclusions.read(both.substring(both.indexOf('\n') + 1)));
    }

    @Test
    public void readUsesTheSlotKeyAndLetsTheLabelBeEdited()
    {
        String custom = "Keep this note\nMy [left] rug [" + FIRST + "]\r\n" + SECOND + "\n[broken";
        assertEquals(Set.of(FIRST, SECOND), SlotExclusions.read(custom));
        assertEquals(custom, SlotExclusions.add(custom, "invalid slot", "Ignored"));
        assertFalse(SlotExclusions.read(custom).contains(FIRST.replace("STANDARD:p3", "STANDARD:other")));
        assertTrue(SlotExclusions.read(null).isEmpty());
    }

    @Test
    public void exclusionsAreEmptyByDefault()
    {
        assertEquals("", new HouseUpgradesConfig() { }.excludedSlots());
    }
}
