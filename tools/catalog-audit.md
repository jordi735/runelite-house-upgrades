# POH furniture catalog audit

`tools/generate_catalog.py` generates the scene mappings and this audit. The coverage counts describe archived data. [Jagex cache revision 243](https://archive.openrs2.org/caches/runescape/2777) · [Pinned RuneLite gameval definitions](https://github.com/runelite/runelite/tree/02c63a4b92ed1d574d604478aa30bc9ad8eaa5ae/runelite-api/src/main/java/net/runelite/api/gameval)

At runtime, `FurnitureRecipeReader` reads recipe requirements and material costs from the active RuneLite client's game database. Offline tests replay an archived subset through the same reader.

- 30 room records, 123 hotspot records, 525 furniture records.
- 1779 scene aliases across 1511 object IDs.
- 543 of 562 hotspot and furniture pairs have direct scene mappings.
- 17 additional pairs are alternative recipes or skins of already-mapped furniture.
- 2 pairs have recipes but no unambiguous installed scene object.
- Recipe rows without an assigned hotspot: 1.
- 0 scene definitions have competing recipe candidates.
- 32 object/room combinations need slot-level disambiguation.

## Empty furnishing hotspots

The empty catalog covers 237 scene aliases for all 122 buildable native furnishing hotspots. The atlas verifies 169 distinct room and hotspot combinations. 11 supplementary loc IDs use explicit gameval room and slot names.

Room creation doorways are a separate object category. The native stair and rug marker families share the Rug or staircase space hotspot. This catalog identifies the slot. The exact build menu can depend on the surrounding house layout.

| Skipped object | Gameval name | Reason |
| --- | --- | --- |
| 15357 | POH_OUBLIETTE_6_L | Unused Oubliette door. The native room declares no furnishing door slot. |
| 15358 | POH_OUBLIETTE_6_R | Unused Oubliette door. The native room declares no furnishing door slot. |
| 15359 | POH_OUBLIETTE_7_L | Unused Oubliette door. The native room declares no furnishing door slot. |
| 15360 | POH_OUBLIETTE_7_R | Unused Oubliette door. The native room declares no furnishing door slot. |
| 15440 | POH_WORKSHOP_1_STOOL | Auxiliary Workshop stool with the game name Nothing. |
| 15442 | POH_WORKSHOP_2_STOOL | Auxiliary Workshop stool with the game name Nothing. |
| 15449 | POH_WORKSHOP_4_STOOL | Auxiliary Workshop stool with the game name Nothing. |

## Mounted trophy upgrades

Mounted trophy variants share a progression with the same creature. The planner corrects the published source ordinals for gilded Basilisk and mahogany Swordfish. Their same-species source objects have an Upgrade action, consistent with [Jagex's description of trophy upgrades](https://secure.runescape.com/m=news/game-jam-poh-improvements?oldschool=1). Mod Ash's [trophy rework proposal](https://secure.runescape.com/m=news/game-jam-vi---october-2024?oldschool=1) specifically describes upgrading a display with a Basilisk mounted and extending that behavior to fish. Offline tests replay both routes with the pinned recipe data. The exact server interactions remain unobserved.

## Crystal saw boosts

Zen, Otherworldly, and Volcanic themes use the watering can and do not receive the crystal saw boost. [Construction Expansion release](https://secure.runescape.com/m=news/the-construction-expansion?oldschool=1)

The Boss lair display uses a saw. The planner includes the crystal saw boost for the display. A live build with the boost still needs verification. [Boss lair display](https://oldschool.runescape.wiki/w/Boss_lair_display)

The planner uses your base Construction level and configured **Spicy stew boost** to check Menagerie habitats and the Oubliette's Rocnar. [Menagerie habitats](https://oldschool.runescape.wiki/w/Menagerie#Habitat) · [Construction experience table](https://oldschool.runescape.wiki/w/Construction/Experience_table)

## Recipes requiring an event reward

The planner hides routes that consume a listed event reward by default. Enable **Show event-reward upgrades** to see them. Installed skins retain their ordinary tier where applicable. The Raging Echoes scrying pool shares the game label of the ordinary pool. The planner names the styled version separately and describes how to apply its scroll. Regular League Hall furniture, quest items, boss drops, Forestry beehive parts, and crafted Greenman pieces use ordinary progression. Item-use placements and decorations outside the furniture table include the Wintumber tree, Goblin decorations, and Grid Master window skins, so they have no destination rows.

The catalog tracks the applied scroll separately for Raging Echoes portals, the nexus, the scrying pool, spirit trees, spirit tree and fairy ring combinations, Grid Master burners, and the Demonic Pacts throne. Their recipe rules use the underlying furniture tier to compare replacements. [Raging Echoes rewards](https://secure.runescape.com/m=news/leagues-v-raging-echos-rewards-are-here?oldschool=1) · [Grid Master torch scroll](https://secure.runescape.com/m=itemdb_oldschool/Grid+master+torch+scroll/viewitem?obj=31208) · [Demonic Pacts throne scroll](https://secure.runescape.com/m=itemdb_oldschool/Demonic+pacts+throne+scroll/viewitem?obj=33362)

| Recipe row | Furniture | Event reward ingredient |
| --- | --- | --- |
| 5527 | Deadman rug | Armageddon rug (29619) |
| 5528 | Raging Echoes rug | Raging Echoes rug (30554) |
| 5538 | Raging Echoes curtains | Raging Echoes curtains (30557) |
| 5725 | Gnome Child icon | Gnome child icon (anniversary) (25338) |
| 5797 | Raging Echoes Portal | Raging Echoes portal scroll (30461) |
| 5801 | Scrying pool | Raging Echoes scrying pool scroll (30560) |
| 5805 | Raging Echoes portal nexus | Raging Echoes nexus scroll (30459) |
| 5974 | Raging Echoes Spirit tree & fairy ring | Raging Echoes spirit tree scroll (30563) |
| 5975 | Raging Echoes Spirit tree | Raging Echoes spirit tree scroll (30563) |
| 6012 | Trailblazer rug | Trailblazer rug (25096) |
| 6021 | Trailblazer globe | Trailblazer globe (25093) |
| 6023 | Pumpkin | Magical pumpkin (Halloween) (24977) |
| 7024 | Grid Master Icon | Grid Master icon scroll (31205) |
| 7025 | Flames of Lloigh-enn | Grid Master torch scroll (31208) |
| 9654 | Exit portal (Annihilation unlock) | Annihilation exit portal blueprints (33122) |
| 16324 | Demonic contractor throne | Demonic Pacts throne reward (33362) |

## Scene mapping evidence

- inventory model and display name: 9
- reviewed alias: 803
- same gameval symbol: 203
- unique interactive display name: 51
- unique inventory model: 445

## Recipe pairs without a direct installed object mapping

Open the in-game House Viewer in Building Mode to identify a Throne Room centre floor with a shared scene model. The plugin checks the complete viewer layout against the active house and validates the floor recipe IDs. Direct scene placements take priority, and conflicting placements leave the slot unresolved. Reopen the viewer after changing the floor or re-entering the house. Offline tests cover this fallback. Live verification is still pending. [House Viewer room script](https://github.com/runelite/cs2-scripts/blob/a0cda81c8673a8a7a894241f94497fbed00d2eab/scripts/%5Bclientscript%2Cpoh_viewer_setroom%5D.cs2)

| Hotspot | Recipe row | Furniture | Reason |
| --- | --- | --- | --- |
| 6094 | 5815 | Floor decoration | Shares its inactive floor decoration appearance with the Throne Room floor trapdoor. |
| 6094 | 5817 | Trapdoor | Shares the inactive floor appearance with ordinary floor decoration. Active pieces reuse generic locations. |

## Distinct recipes with an already-mapped installed appearance

| Hotspot | Alternative row | Canonical installed row | Furniture |
| --- | --- | --- | --- |
| 6048 | 5823 | 5822 | Kite shield |
| 6062 | 5645 | 5644 | Oak staircase |
| 6062 | 5646 | 5644 | Oak staircase |
| 6062 | 5648 | 5647 | Teak staircase |
| 6062 | 5649 | 5647 | Teak staircase |
| 6062 | 5652 | 5651 | Marble staircase |
| 6062 | 5653 | 5651 | Marble staircase |
| 6063 | 5657 | 5656 | Mahogany display |
| 6063 | 5659 | 5658 | Gilded display |
| 6064 | 5679 | 5678 | Teak display |
| 6064 | 5681 | 5680 | Mahogany display |
| 6107 | 5879 | 5878 | Dungeon entrance |
| 6107 | 9654 | 5874 | Exit portal (Annihilation unlock) |
| 6108 | 5879 | 5878 | Dungeon entrance |
| 6108 | 9654 | 5874 | Exit portal (Annihilation unlock) |
| 6139 | 5995 | 5994 | Occult altar |
| 6139 | 5996 | 5994 | Occult altar |

## Contextual object aliases requiring anchor-level disambiguation

The scene adapter resolves Garden placements with the unrotated template tile. For ordinary Formal Garden flowers, the no-extras hotspot has the same plant recipes. Seasonal garden rewards use their own progression so they do not appear as higher-tier plants.

| Object ID | Instance room row | Candidate hotspots and rows |
| --- | --- | --- |
| 5140 | 4186 | 6118/5921, 6120/5921 |
| 5141 | 4186 | 6118/5922, 6120/5922 |
| 5142 | 4186 | 6118/5923, 6120/5923 |
| 5143 | 4186 | 6118/5921, 6120/5921 |
| 5144 | 4186 | 6118/5922, 6120/5922 |
| 5145 | 4186 | 6118/5923, 6120/5923 |
| 5146 | 4186 | 6117/5918, 6119/5918 |
| 5147 | 4186 | 6117/5919, 6119/5919 |
| 5148 | 4186 | 6117/5920, 6119/5920 |
| 5150 | 4186 | 6117/5919, 6119/5919 |
| 5151 | 4186 | 6117/5920, 6119/5920 |
| 25419 | 4186 | 6118/5923, 6120/5923 |
| 25420 | 4186 | 6117/5918, 6119/5918 |
| 40383 | 4167 | 6110/6023, 6111/6023 |
| 40383 | 4186 | 6117/6023, 6118/6023 |
| 40384 | 4167 | 6110/6023, 6111/6023 |
| 40384 | 4186 | 6117/6023, 6118/6023 |
| 47481 | 4167 | 6110/6024, 6111/6024 |
| 47481 | 4186 | 6117/6024, 6118/6024 |
| 49938 | 4167 | 6110/6024, 6111/6024 |
| 49938 | 4186 | 6117/6024, 6118/6024 |
| 49939 | 4167 | 6110/6025, 6111/6025 |
| 49939 | 4186 | 6117/6025, 6118/6025 |
| 49940 | 4167 | 6110/6025, 6111/6025 |
| 49940 | 4186 | 6117/6025, 6118/6025 |
| 49941 | 4167 | 6110/6024, 6111/6024 |
| 49941 | 4186 | 6117/6024, 6118/6024 |
| 49942 | 4167 | 6110/6025, 6111/6025 |
| 49942 | 4186 | 6117/6025, 6118/6025 |
| 57013 | 4167 | 6107/6028, 6110/6028, 6111/6028 |
| 57014 | 4167 | 6107/6028, 6110/6028, 6111/6028 |
| 57015 | 4167 | 6107/6028, 6110/6028, 6111/6028 |

## Rows without a hotspot

- 6026 Old man's coffin. Quest-specific coffin without a Player-owned House room hotspot.

## Scene IDs with competing recipe candidates

| Object ID | Gameval name | Recipe rows |
| --- | --- | --- |

## Object definitions skipped by the archive reader

- 29462 BGSOUND_SAILING_RED_REEF_OCEAN_WATER_LOOP_01: Unsupported location opcode 20
- 58526 BGSOUND_SAILING_OCEAN_WATER_LOOP_01: Unsupported location opcode 20
- 58529 BGSOUND_SAILING_NORTHERN_OCEAN_WIND_LOOP: Unsupported location opcode 10
- 60531 BGSOUND_SAILING_STOMRY_SEAS_WATER_WIND_LOOP_01: Unsupported location opcode 20
- 60532 BGSOUND_SAILING_UNQUIET_OCEAN_WATER_WIND_LOOP: Unsupported location opcode 20
- 60533 BGSOUND_SAILING_PROFANE_WATERS_WATER_WIND_LOOP: Unsupported location opcode 20
- 60534 BGSOUND_SAILING_FETID_WATERS_WATER_WIND_LOOP: Unsupported location opcode 20
- 60535 BGSOUND_SAILING_FETID_SWAMP_GAS: Unsupported location opcode 20
- 60536 BGSOUND_SAILING_TANGLED_KELP_WATER_WIND_LOOP: Unsupported location opcode 20
- 60537 BGSOUND_SAILING_SUNSET_OCEAN_WATER_WIND_LOOP: Unsupported location opcode 20
- 60538 BGSOUND_SAILING_SUNBAKED_SEAS_WATER_WIND_LOOP: Unsupported location opcode 20
- 62219 WYRMSCRAIG_CAVE_ENTRANCE: Unsupported location opcode 10
- 62222 WYRMSCRAIG_CAVE_WATERFALL: Unsupported location opcode 10
