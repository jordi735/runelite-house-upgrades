# House Upgrades

A RuneLite plugin that shows what you can build in your player-owned house (POH) and helps you plan the materials for it.

## Features

- **In-game highlights** for direct upgrades (teal), slots with only replacements available (amber), and empty slots you can build in (blue).
- **Hover previews** with up to four furniture choices and their level requirements.
- **Right-click planning** to pick the best eligible option, choose a specific tier, or remove a slot from the plan.
- **Room-by-room sidebar** grouped by floor, with the highest eligible target previewed by default and bulk controls for each room.
- **Full build paths** that show every remaining tier and count its ingredients.
- **Materials checklist** with combined quantities and live inventory checks while you gather supplies.
- **Visibility toggles** for upgrades, replacements, and empty slots in the sidebar and settings.
- **Construction boosts** for the crystal saw (+3 where supported) and spicy stew (0–5 levels).
- **Budget and unlock filters** for gold leaf, marble blocks, condensed gold, magic stones, and event rewards.
- **House Viewer support** for Throne Room centre floors that look identical.

## Screenshots

### Highlights and hover previews

![Amber furniture highlights and blue empty slots in Building Mode, with a tooltip showing two replacements for the teleport focus](docs/screenshots/house-highlights.png)

### Right-click submenu

![The Plan best option submenu for a fence slot, listing Obsidian fence at level 83, Marble wall at 79, and Redwood fence at 75](docs/screenshots/right-click-submenu.png)

### Sidebar views and settings

| Upgrade steps | Materials checklist | Plugin settings |
| --- | --- | --- |
| ![Upgrades tab showing the three steps to an ornate jewellery box in the Achievement gallery](docs/screenshots/sidebar-upgrades.png) | ![Materials tab showing item sprites, combined quantities, and inventory checkmarks](docs/screenshots/sidebar-materials.png) | ![House Upgrades settings for visibility, Construction boosts, materials, and event rewards](docs/screenshots/plugin-settings.png) |

Both sidebar screenshots show the same offline sample plan and inventory. [RuneLite item sprite cache](https://github.com/runelite/static.runelite.net/tree/91b01a5f882801c6f87b4f6b83b89c0bc1aeb2f1/cache/item/icon)

## Get started

1. Install **House Upgrades** from RuneLite's **Plugin Hub**. [RuneLite's Plugin Hub guide](https://github.com/runelite/runelite/wiki/Information-about-the-Plugin-Hub#how-to-use-the-plugin-hub)
2. Enter your own POH and turn on **Building Mode**.
3. Use the highlights in your house or open **House Upgrades** from the Construction icon in the sidebar.

This README follows the code in this repository. The Plugin Hub release may be on an earlier version.

## Right-click planning

Right-click a highlighted furniture slot in Building Mode.

- **Click [House Upgrades] Plan best option** to select the highest eligible target.
- **Hover that same row** to see every eligible upgrade, replacement, or build, ordered from highest to lowest Construction level. The submenu marks your current target. Choose another option to swap it in and update **Materials**.
- **Choose [House Upgrades] Remove from plan** to clear the slot.

Use the sidebar if the right-click menu can't identify a single slot.

## Sidebar and settings

- In **Upgrades**, open a room and slot to see the choices and ingredients. Pick one and tick **Include in totals**. **Include all** uses the previews for visible slots and keeps any existing targets. **Clear all** clears visible selections for that room.
- In **Materials**, hover a row to compare **Have** and **Need**. A green check means you're carrying enough. Totals update as you build each step. **Last POH scan** keeps your plan visible while you gather supplies. Logging out, changing character or game profile, or disabling the plugin clears it.
- **Visibility** toggles control both highlights and the sidebar. All three are on by default. A filtered-out target drops out of **Materials** and returns when it's visible and eligible again.
- **Construction boosts** start with the crystal saw off and stew set to zero. Secondary skill requirements use your current boosted levels.
- Under **Materials and unlocks**, all four premium materials are allowed by default. Turn one off to hide every route that needs it. **Show event-reward upgrades** starts off. Enable it to see furniture that requires a Leagues, Deadman, or other event reward.

If your Throne Room has a shared floor model, open the game's **House Viewer** in Building Mode to identify it. Reopen the viewer after changing the floor or returning to Building Mode.

## Why I made this

My autistic brain wants every furniture slot in my POH upgraded as far as my Construction level and budget will allow. I’d also like to have a cash stack left when I’m done.

If you get the same satisfaction from knowing every room is as good as you can make it, this is for you. At least until your next Construction level.

## Local development

Use a Java 11 JDK and the checked-in Gradle wrapper. Set `JAVA_HOME` to your Java 11 installation if your shell uses another version.

```bash
./gradlew test build
```

After the Gradle wrapper and dependencies are cached, `./gradlew --offline test build` runs the same checks without network access. The test suite uses archived game rows and synthetic scenes. It covers shared Throne Room floors, tiered recipes, hover bounds, inventory updates, and settings or selection events arriving close together.

For manual in-game testing, launch the current checkout from the repository root in RuneLite's developer mode.

```bash
./gradlew run
```

For Jagex accounts, follow RuneLite's development login flow. [Using Jagex accounts in development](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts)

### Refreshes and sidebar rendering

The client thread tracks scene, settings, and inventory changes. It combines queued settings changes and publishes immutable plan snapshots to the Swing sidebar. Inventory-only changes reuse the existing recipes and totals. The sidebar creates recipe controls on first expansion and retains material rows as quantities change. Hover checks skip unnecessary native clickbox calls for supported models, while RuneLite still draws the outlines.

### Furniture catalog

The catalog maps POH scene objects to furniture tiers. At runtime, the recipe reader takes names, requirements, and material costs from RuneLite's local game data. The coverage audit tracks shared models, cosmetic variants, and unresolved objects. [Catalog audit](tools/catalog-audit.md)

Regenerate the catalog and audit with `python3 tools/generate_catalog.py`. Use `python3 tools/generate_catalog.py --check` to check the generated files against the pinned inputs. Both commands fetch those inputs over the network using Python's standard library.

### Manual in-game checks

1. Enter your own POH in Building Mode. Check a low-tier rug and curtains, including a blocked window or repeated room if available.
2. Toggle each visibility checkbox. Compare the outlines, hover summaries, and sidebar. Hide a planned target and turn its filter back on to check that its materials return.
3. Try the material filters, event-reward setting, and both Construction boosts. Check that eligible options respond to the settings.
4. Preview a lower tier in the sidebar, then click **Plan best option** and check that it picks the highest eligible target. Reopen the menu to check the order and planned marker, then choose another tier and remove it.
5. Plan a multi-step build and check its combined ingredients. Try **Include all** and **Clear all**, and verify the inventory checkmarks as you gather supplies.
6. If available, identify a shared Throne Room floor with the House Viewer and change storeys to check the outlines. Leave Building Mode or visit another house and verify that the outlines clear and the last plan stays visible.

## License

[BSD 2-Clause](LICENSE)
