# House Upgrades

A RuneLite plugin for surveying installed furniture in your player-owned house and planning the materials for its upgrades.

## Why I made this

My autistic brain wants every furniture slot in my POH upgraded as far as my Construction level and budget will allow. I’d also like to have a cash stack left when I’m done.

If you get the same satisfaction from knowing every room is as good as you can make it, this is for you. Set your boosts, turn off the expensive materials you’d rather skip, and see what’s within reach. At least until your next Construction level.

## Furniture highlights

Teal marks a furniture piece with an available direct upgrade. Amber marks a furniture piece with a higher-tier replacement. Blue marks an empty hotspot with an available build. Hover over a highlight to see the options and their level requirements. The highlights assume you can gather the materials and meet any unlock requirements.

In a Throne Room, several centre floors share the same appearance. Open the game's **House Viewer** in Building Mode to identify yours. Reopen it after changing the floor or re-entering the house.

![Furniture outlined in teal and amber in a player-owned house, with a tooltip listing replacements for an ornamental globe](docs/screenshots/house-highlights.png)

The three **Visibility** checkboxes are available in RuneLite's settings and at the top of the **Upgrades** tab. All three are on by default.

- **Show upgrades** includes improvements to installed furniture.
- **Show replacements** includes alternatives that require removing the old furniture.
- **Show empty slots** includes places where you can build new furniture.

Under **Construction boosts**, enable **Crystal saw** to add three levels where the recipe supports it. Set **Spicy stew boost** to add zero to five levels to your unboosted Construction level.

Under **Materials and unlocks**, **Show builds using gold leaf**, **marble blocks**, **condensed gold**, and **magic stones** control which recipes are eligible. Each is enabled by default. **Show event-reward upgrades** is off by default. Turn it on to include recipes that require rewards or unlocks from Leagues, Deadman, and other events.

## Hide a highlight

Right-click highlighted furniture in Building Mode or its card in the **Upgrades** sidebar and choose **Hide highlight**. The slot stays available for planning. To restore its outline, open **Hidden highlights** in the plugin settings, delete its line in **Excluded slots**, and leave the text field.

## Materials sidebar

Open **House Upgrades** from the Construction icon on RuneLite's sidebar. **Upgrades** groups eligible spots by floor and room. Open a room to see its installed furniture and empty spots, then open a spot to see its choices and ingredients. The highest eligible target is previewed by default. Pick a target and tick **Include in totals** to add it to **Materials**.

Click **Include all** on a room to add all its visible slots, keeping the targets you've already selected. Click **Clear all** to remove the room's visible selections. In Building Mode, right-click highlighted furniture and choose **Add to plan** or **Remove from plan** to change its selection from the game. A selection hidden by a visibility filter drops out of **Materials** and returns when its filter is back on and the target is still eligible.

Each slot contributes one selected target to the totals. When a target needs earlier tiers, the sidebar shows the build and upgrade steps in order and counts their combined ingredients. Already installed tiers are excluded from the cost. As you complete steps in the planned slot, the list updates to the remaining ingredients. The last scan and your selections stay visible while you leave the house to gather supplies. Re-enter Building Mode to refresh furniture that has changed. Choices are cleared when you log out. A green check beside an ingredient means your current inventory slots contain the required quantity. Hover an ingredient to compare the quantities you have and need. The Materials tab checks against the combined requirement.

| Upgrade steps | Combined materials |
| --- | --- |
| ![The Upgrades tab shows the steps from a basic jewellery box to an ornate jewellery box](docs/screenshots/sidebar-upgrades.png) | ![The Materials tab shows quantities for two selected upgrades and checkmarks for ingredients in the sample inventory](docs/screenshots/sidebar-materials.png) |

The sidebar screenshots use a sample inventory.

## Local development

Use a Java 11 JDK and the checked-in Gradle wrapper. Set `JAVA_HOME` to your JDK if Java 11 is outside your shell's path.

```bash
./gradlew test build
```

For manual testing, launch the development client from the repository root.

```bash
./gradlew run
```

For Jagex accounts, use RuneLite's [development login flow](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts).

## Furniture catalog

The catalog maps POH scene objects to the game's installed furniture tiers. The plugin reads recipes and material costs from the local RuneLite game data. The checked-in coverage audit tracks shared models, cosmetic variants, and unresolved objects. [Catalog audit](tools/catalog-audit.md)

Regenerate the catalog with `python3 tools/generate_catalog.py`. Use `python3 tools/generate_catalog.py --check` to verify the generated files against the pinned cache.

The Gradle tests include an offline replay of archived game rows through the shipped catalog and planner. It covers trophy upgrade paths, crystal saw thresholds, and the Throne Room floor and trapdoor slots.

## In-game check

1. Enter your own POH in Building Mode. Check a low-tier rug and curtains, including a blocked window or repeated room if available.
2. Toggle each visibility checkbox and check that the sidebar and outlines agree. Hover a mixed slot to check that its tooltip lists the visible choices.
3. Turn off each of the four material filters. Check that its recipes disappear and cheaper alternatives remain.
4. Check that event-reward options are hidden by default. Enable the setting and check an applicable recipe near its required level.
5. Try both boost settings near a Construction level requirement. Check that already maxed furniture stays unmarked and an upgrade or replacement refreshes the result.
6. In the sidebar, preview an empty spot and select a target that requires multiple tiers. Verify that every step appears. Preview another recipe and include both targets in totals. Confirm that shared ingredients add up and switching a target replaces its contribution.
7. Change floors, leave Building Mode, and visit another player's house. In Building Mode, check that highlights appear only on the visible floor. Outside it, check that the outlines clear and the shopping list stays visible.
