package com.houseupgrades;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

final class SlotExclusions
{
    private static final Pattern SLOT_ID = Pattern.compile("[A-Za-z0-9_.:-]+");

    private SlotExclusions()
    {
    }

    static Set<String> read(String setting)
    {
        Set<String> slots = new HashSet<>();
        Objects.toString(setting, "").lines().forEach(line ->
        {
            String entry = line.strip();
            int bracket = entry.lastIndexOf('[');
            if (bracket >= 0 && entry.endsWith("]"))
            {
                entry = entry.substring(bracket + 1, entry.length() - 1).strip();
            }
            if (isSlotId(entry))
            {
                slots.add(entry);
            }
        });
        return slots;
    }

    static String add(String setting, String slotId, String label)
    {
        String current = Objects.toString(setting, "");
        if (!isSlotId(slotId) || read(current).contains(slotId))
        {
            return current;
        }

        String name = Objects.toString(label, "").replaceAll("\\R", " ").strip();
        String entry = name.isEmpty() ? slotId : name + " [" + slotId + "]";
        if (current.isBlank())
        {
            return entry;
        }
        return current + (current.endsWith("\n") ? "" : "\n") + entry;
    }

    static String label(String furniture, String location)
    {
        return location.isBlank() ? furniture : furniture + " · " + location;
    }

    private static boolean isSlotId(String slotId)
    {
        return slotId != null && SLOT_ID.matcher(slotId).matches() && slotId.indexOf(':') > 0;
    }
}
