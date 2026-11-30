package com.houseupgrades;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public final class HouseUpgradesLauncher
{
    private HouseUpgradesLauncher()
    {
    }

    public static void main(String[] args) throws Exception
    {
        ExternalPluginManager.loadBuiltin(HouseUpgradesPlugin.class);
        RuneLite.main(args);
    }
}
