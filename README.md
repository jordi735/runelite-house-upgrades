# House Upgrades

A RuneLite plugin that highlights upgrades, replacements, and empty furniture slots in your player-owned house and helps you plan what to build.

## Why I made this

My autistic brain wants every furniture slot in my POH upgraded as far as my Construction level and budget will allow. I’d also like to have a cash stack left when I’m done.

If you get the same satisfaction from knowing every room is as good as you can make it, this is for you. Set your boosts, turn off the expensive materials you’d rather skip, and see what’s within reach. At least until your next Construction level.

## Get started

1. Open RuneLite's **Plugin Hub**, search for **House Upgrades**, and install it. [RuneLite's Plugin Hub guide](https://github.com/runelite/runelite/wiki/Information-about-the-Plugin-Hub#how-to-use-the-plugin-hub)
2. Enter your own POH in **Building Mode**. Open **House Upgrades** from the Construction icon in the sidebar.

This guide describes the version in this repository. The Plugin Hub installs the published version.

## Furniture highlights

- **Teal** marks installed furniture with an available direct upgrade, including slots that also have replacements.
- **Amber** marks installed furniture with a higher-tier replacement as its only kind of available option.
- **Blue** marks an empty furniture slot with an available build.

Hover over an outline for up to four choices and their level requirements. Open the slot in the sidebar for the full list and its ingredients. Check that you have the materials and any required unlocks before building.

Some Throne Room centre floors share the same appearance. Open the game's **House Viewer** in Building Mode to identify the installed floor. Reopen it after changing that furniture or returning to Building Mode.

![Furniture outlined in teal and amber in a player-owned house, with a tooltip listing replacements for an ornamental globe](docs/screenshots/house-highlights.png)

## Settings

The three **Visibility** checkboxes are available in RuneLite's settings and at the top of the **Upgrades** tab. They control both the outlines and the sidebar. All three are on by default.

- **Show upgrades** includes improvements to installed furniture.
- **Show replacements** includes alternatives that require removing the old furniture.
- **Show empty slots** includes places where you can build new furniture.

Under **Construction boosts**, enable **Crystal saw** to add three levels for recipes that support it. **Spicy stew boost** adds the configured zero to five levels to your base Construction level for planning. Secondary skill requirements use your current boosted levels.

Under **Materials and unlocks**, gold leaf, marble blocks, condensed gold, and magic stones are each allowed by default. Turn a material off to skip routes that require it at any step. **Show event-reward upgrades** is off by default. Enable it to see recipes that require rewards or unlocks from Leagues, Deadman, and other events.

## Materials sidebar

**Upgrades** groups eligible slots by floor and room. Open a room and then a slot to see its choices and ingredients. The sidebar previews the highest eligible target by default. Pick a target and tick **Include in totals** to add it to **Materials**.

- **Include all** adds the room's visible slots and keeps the targets you've already selected. For the other slots, it uses your preview or the default target. **Clear all** removes the room's visible selections.
- In Building Mode, right-click a highlighted slot and choose **[House Upgrades] Add to plan** or **[House Upgrades] Remove from plan**. The menu shows the slot name. Add uses your sidebar preview when it's still eligible, or the default target otherwise. Use the sidebar whenever the game's right-click menu can't identify a single slot.
- A target hidden by a filter drops out of **Materials**. It returns when you turn the filter back on, provided the target is still eligible.

Each slot contributes one selected target. If a target needs earlier tiers, the sidebar lists the steps in order and counts the ingredients for all remaining steps. As you build a planned step, the list updates to reflect what's left.

A green check means you're carrying enough of an ingredient. A dash means you still need more. Hover a row to compare **Have** and **Need**. **Materials** checks the combined requirement across your plan.

**Last POH scan** keeps the plan visible and checks your inventory while you gather supplies. Re-enter Building Mode to refresh the furniture. Logging out, switching to another character or game profile, or disabling the plugin clears the plan.

| Upgrade steps | Combined materials |
| --- | --- |
| ![Upgrades tab with the Achievement gallery open and the three steps to an ornate jewellery box](docs/screenshots/sidebar-upgrades.png) | ![Materials tab with item sprites, combined quantities, and inventory checkmarks for two planned builds](docs/screenshots/sidebar-materials.png) |

The sidebar screenshots show the same offline sample plan and inventory. [RuneLite item sprite cache](https://github.com/runelite/static.runelite.net/tree/91b01a5f882801c6f87b4f6b83b89c0bc1aeb2f1/cache/item/icon)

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

## Furniture catalog

The catalog maps POH scene objects to furniture tiers. At runtime, the recipe reader takes names, requirements, and material costs from RuneLite's local game data. The coverage audit tracks shared models, cosmetic variants, and unresolved objects. [Catalog audit](tools/catalog-audit.md)

Regenerate the catalog and audit with `python3 tools/generate_catalog.py`. Use `python3 tools/generate_catalog.py --check` to check the generated files against the pinned inputs. Both commands fetch those inputs over the network using Python's standard library.

## Manual in-game checks

1. Enter your own POH in Building Mode. Check a low-tier rug and curtains, including a blocked window or repeated room if available.
2. Toggle each visibility checkbox. Compare the outlines, hover summaries, and sidebar. Hide a planned target and turn its filter back on to check that its materials return.
3. Try the material filters, event-reward setting, and both Construction boosts. Check that eligible options respond to the settings.
4. Preview a multi-step target. Add it using the right-click menu, then use **Include all** and **Clear all** on a room. Check the combined materials and change your inventory to verify the checkmarks update.
5. If you have a Throne Room with a shared floor model, open the House Viewer and check the identified floor. Change storeys to check the outlines follow the visible floor.
6. Leave Building Mode or visit another house. Check that the outlines clear and your last plan remains available while gathering supplies.

## License

[BSD 2-Clause](LICENSE)
