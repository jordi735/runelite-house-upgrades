"""Reviewed scene aliases and game rules missing from Furniture DB rows.

IDs refer to OSRS build 243. Source names and roles were checked against
RuneLite gamevals and the pinned Jagex cache. Keep this file small so new game
updates can be reviewed against the generated audit.
"""

import re


ALIASES = {}


def alias(row_id, *object_ids):
    for object_id in object_ids:
        if object_id in ALIASES:
            raise ValueError(f"Duplicate reviewed object {object_id}")
        ALIASES[object_id] = (row_id,)


# One floor covering occupies the room's rug or stair/rug slot.
alias(5524, 6759, 6760, 6761)
alias(5525, 6762, 6763, 6764)
alias(5526, 6765, 6766, 6767)
alias(5527, 54114, 54115, 54116)
alias(5528, 56076, 56077, 56078)
alias(6010, 41125, 41127, 41129)
alias(6011, 41126, 41128, 41130)
alias(6012, *range(41131, 41155))

# A room's curtains become wall decorations where another room blocks the
# window. Christmas decorations obscure the normal object and model.
alias(5535, 6774, 6777, 40771)
alias(5536, 6775, 6778, 40772)
alias(5537, 6776, 6779, 40773)
alias(5538, 56079, 44937)

for tier in range(5):
    alias(5977 + tier, 29237 + tier, 40844 + tier)
alias(5981, 49993)  # The fiery variant is ornate despite its internal name.

alias(6000, 29154, *range(37492, 37501), 50710)
alias(6001, 29155, *range(37501, 37520), 50711)
alias(6002, 29156, *range(37520, 37547), 50712)
alias(5802, 33408)
alias(5803, 33409)
alias(5804, 33410)
alias(5805, 56075)

alias(5991, 29147)
alias(5992, 29148)
alias(5993, 29149)
alias(5994, 29150)

alias(5534, 6784, 6785, 40776, 40777)
alias(5558, 13573)
alias(5569, 13577)
alias(5572, 37621)
alias(5579, 13299)
alias(5617, 28859)
alias(5624, 13393)
alias(5625, 13392)
alias(5626, 13394)
alias(5641, 29336)
alias(5642, 29337)
alias(5643, 9355)
alias(5709, 13523)
alias(5806, 33411, 33412, 33413, 33414, 33415, 33419)
alias(5807, 33420)
alias(5855, 13356)
alias(5856, 13357)
alias(5857, 13358)
alias(5858, 13359)
alias(5859, 13360)
alias(5869, 13374)
alias(5871, 13377)
alias(5872, 13375)
alias(5876, 4527)
alias(5877, 4528)
alias(5901, 6749)
alias(5899, 29146)
alias(5907, 5155)
alias(5988, 29272, 29273)
alias(6021, 41181)
alias(6027, 57012)
alias(6028, 57013, 57014, 57015)

# These pieces use separate table-icon models or reuse another tier's icon.
alias(5618, 13390, 13391)
alias(5623, 13388, 13389)
alias(5627, 13395)
alias(5628, 13396)
alias(5629, 13397)
alias(5640, 13383)
alias(5644, 13497, 13498)
alias(5647, 13499, 13500)
alias(5651, 13501, 13502)
alias(5660, 56113)
alias(5663, 56116)
alias(5666, 56119)
alias(5669, 56122)
alias(5671, 56124)
alias(5674, 56127)
alias(5682, 56133)
alias(5685, 56136)
alias(5688, 56139)
alias(5691, 13492)
alias(5692, 13493)
alias(5693, 13494)
alias(5694, 13495)
alias(5695, 13496)
alias(5696, 13507)
alias(5697, 13508)
alias(5698, 13509)
alias(5725, 40871)
alias(5743, 13271, 13274, 13277, 13280)
alias(5744, 13272, 13275, 13278, 13281)
alias(5745, 13273, 13276, 13279, 13282)
alias(7024, 57733)
alias(5739, 13212, 13213)
alias(7025, 57734, 57735)
alias(5754, 6796)
alias(5755, 6797)
alias(5756, 6798)
alias(5757, 6799)
alias(5816, 13681)
alias(5827, 13675, 13678)
alias(5828, 13676, 13679)
alias(5829, 13677, 13680)
alias(5839, 13366)
alias(5836, 13319, 13320, 13321)
alias(5863, 13283, 13284)
alias(5864, 13285, 13286)
alias(5865, 13287, 13288)
alias(5866, 13289, 13290)
alias(5867, 13291, 13292)
alias(5874, 4525)
alias(5878, 4529)
alias(5917, 6745, 6746, 6747)
alias(5933, 18790, 18791)
alias(5940, 18804, 18805)
alias(5941, 18806, 18807)
alias(5942, 18808, 18809)
alias(5955, 26858)
alias(5956, 26859)
alias(5957, 26860)
alias(5987, 29270, 29271)
alias(5989, 29274, 29275)
alias(5990, 29276, 29277)
alias(5966, 26835, 26841, 26847, 26853)
alias(5970, 29227, 40778)
alias(5972, 29229, 40779)
alias(5974, 27097)
alias(5975, 44936)
alias(5994, 31858, 31859, 31860, 31861)
alias(7119, 58666)
alias(7121, 58668)
alias(7123, 58670)
# Identify applied scrolls by their installed loc while keeping their
# canonical furniture tier in the rule table.
alias(5801, 55907)
alias(16324, 29459)
alias(5874, 60789)  # Deadman: Annihilation exit portal

# Alternate recipes and scroll finishes can share a canonical functional tier.
# A known styled loc still has its own scene mapping.
SAME_INSTALLED_AS = {
    5645: 5644, 5646: 5644, 5648: 5647, 5649: 5647, 5652: 5651, 5653: 5651,
    5657: 5656, 5659: 5658, 5679: 5678, 5681: 5680,
    5797: 5796, 5801: 5800, 5805: 5804, 5823: 5822, 5879: 5878,
    5974: 5972, 5975: 5970, 5995: 5994, 5996: 5994,
    7025: 5739, 9654: 5874, 16324: 5814,
}


# Empty loc families joined to their native PohHotspot rows. The generator
# validates the reviewed joins against the room slots in the POH map atlas.
EMPTY_HOTSPOTS = {
    6030: (4515, 4516, 4517),
    6031: (4518, 4519, 4520, 15264, 15265, 15266, 15272, 15273, 15274, 33347, 33349, 33350),
    6032: (4521, 4522, 15397, 15425),
    6033: (4523, 15267, 15301),
    6034: (4524, 15263, 15302, 33351),
    6035: (15398,),
    6036: (15399, 15400),
    6037: (15401,),
    6038: (15402,),
    6039: (15403,),
    6040: (15404,),
    6041: (15405,),
    6042: (37620,),
    6043: (15298,),
    6044: (15299, 15300),
    6045: (15436, 15437),
    6046: (15297, 15303),
    6047: (15259,),
    6048: (15433, 15434),
    6049: (15304,),
    6050: (15260,),
    6051: (15261,),
    6052: (15262,),
    6053: (15268,),
    6054: (15342,),
    6055: (15343,),
    6056: (15344,),
    6057: (15345,),
    6058: (15346,),
    6059: tuple(range(15277, 15296)),
    6060: (15296,),
    6061: (29335,),
    6062: (*range(15332, 15336), *range(15377, 15382), *range(15387, 15392)),
    6063: (15382,),
    6064: (15383,),
    6065: (15384,),
    6066: (15385,),
    6067: (15386,),
    6068: (15392,),
    6069: (15393,),
    6070: (15394,),
    6071: (15395,),
    6072: (15396,),
    6073: (15269,),
    6074: (15270,),
    6075: (15271,),
    6076: (*range(13728, 13734), 27070, 37438, 37619, 40770, 56141, 56142, 60660),
    6077: (15275,),
    6078: (15276,),
    6079: (15439,),
    6080: (15441,),
    6081: tuple(range(15443, 15448)),
    6082: (15448,),
    6083: (15450,),
    6084: (15420,),
    6085: (15421,),
    6086: (15422,),
    6087: (15423,),
    6088: (15424,),
    6089: (15406, 15407, 15408),
    6090: (15409,),
    6091: (33346,),
    6092: (33352, 33353),
    6093: (15426,),
    6094: (*range(15427, 15433), 27071),
    6095: (15435,),
    6096: (15438,),
    6097: (15347, 15348, 15349, 15350, 15351),
    6098: (15352, 15353),
    6099: (15323, 15336, 15337, 15354),
    6100: (15257,),
    6101: (15330, 15340, 15355),
    6102: (15356,),
    6103: (15331, 15341),
    6104: (15324, 15325),
    6105: (15326, 15327, 15328, 15329, 15338, 15339),
    6106: (15256,),
    6107: (15361,),
    6108: (15368,),
    6109: (15362, 15363),
    6110: (15364,),
    6111: (15365,),
    6112: (15366,),
    6113: (15367,),
    6114: (29119,),
    6115: (15369,),
    6116: (15370, 15371, 15372),
    6117: (15373,),
    6118: (15374,),
    6119: (15375,),
    6120: (15376,),
    6121: (18810,),
    6122: (18811,),
    6123: (18812,),
    6124: (18813,),
    6125: (18814,),
    6126: (18815,),
    6127: (26296,),
    6128: (26857,),
    6129: (26861, 26865),
    6130: (26867,),
    6131: (26869,),
    6132: (26833, 26839, 26845, 26851),
    6133: (29120,),
    6134: (29121,),
    6135: (29122,),
    6136: (29130,),
    6137: (29131, 29132, 29133),
    6138: (29136, 29137, 29138, 29139),
    6139: (29140,),
    6140: (29141,),
    6141: (29142,),
    6142: (29143,),
    6143: (29144,),
    6144: (29145,),
    6145: (41024, 41025, 41026),
    6146: (41031, 41032, 41033),
    6147: (41027,),
    6148: (41028,),
    6149: (41029,),
    6150: (41030,),
    6151: (41034,),
}

# Consolidate components of one native build action. Repeated chairs, benches,
# portals, doors, and traps require separate slot identities at runtime.
EMPTY_ROOM_GROUPS = {
    6031, 6032, 6034, 6036, 6046, 6047, 6048, 6059, 6062, 6075, 6076, 6077,
    6081, 6087, 6093, 6094, 6097, 6098, 6101, 6103, 6115, 6116, 6117, 6118,
    6119, 6120, 6129, 6132, 6137, 6146,
}

# Multiple render pieces of one slot use a single label.
EMPTY_LABELS = {6062: "Rug or staircase space", 6097: "Floor space"}

# These older/supplemental fragments can be joined by their explicit room and
# slot names even though they are absent from the map atlas.
EMPTY_SUPPLEMENTAL = {
    4522: 4166, 15272: 4176, 15332: 4184, 15333: 4184, 15334: 4184,
    15335: 4184, 15338: 4184, 15339: 4184, 15340: 4184, 15341: 4184, 15433: 4180,
}

EMPTY_EXCLUSIONS = {
    15357: "Unused Oubliette door. The native room declares no furnishing door slot.",
    15358: "Unused Oubliette door. The native room declares no furnishing door slot.",
    15359: "Unused Oubliette door. The native room declares no furnishing door slot.",
    15360: "Unused Oubliette door. The native room declares no furnishing door slot.",
    15440: "Auxiliary Workshop stool with the game name Nothing.",
    15442: "Auxiliary Workshop stool with the game name Nothing.",
    15449: "Auxiliary Workshop stool with the game name Nothing.",
}


extra_recipe_hotspots = {
    5645: 6062, 5646: 6062, 5648: 6062, 5649: 6062, 5652: 6062, 5653: 6062,
    5657: 6063, 5659: 6063, 5679: 6064, 5681: 6064,
    5995: 6139, 5996: 6139,
}


UNMAPPED_REASONS = {
    5815: "Shares its inactive floor decoration appearance with the Throne Room floor trapdoor.",
    5817: "Shares the inactive floor appearance with ordinary floor decoration. Active pieces reuse generic locations.",
    6026: "Quest-specific coffin without a Player-owned House room hotspot.",
}


# Consumed ingredients from limited PvP, Leagues, or seasonal events.
# The same reward may be reclaimable or tradeable outside its original event.
EVENT_REWARD_INGREDIENTS = {
    24977: "Magical pumpkin (Halloween)",
    25093: "Trailblazer globe",
    25096: "Trailblazer rug",
    25338: "Gnome child icon (anniversary)",
    29619: "Armageddon rug",
    30459: "Raging Echoes nexus scroll",
    30461: "Raging Echoes portal scroll",
    30554: "Raging Echoes rug",
    30557: "Raging Echoes curtains",
    30560: "Raging Echoes scrying pool scroll",
    30563: "Raging Echoes spirit tree scroll",
    31205: "Grid Master icon scroll",
    31208: "Grid Master torch scroll",
    33122: "Annihilation exit portal blueprints",
    33362: "Demonic Pacts throne reward",
}


RUG_ROWS = {5524, 5525, 5526, 5527, 5528, 6010, 6011, 6012}
CURTAIN_ROWS = {5535, 5536, 5537, 5538}


def aliases(object_id, symbol):
    if object_id in ALIASES:
        return ALIASES[object_id]

    # Variant ranges here are named assets, not arbitrary model similarities.
    tree = re.fullmatch(r"POH_(?:BIG|SMALL)_TREE([1-7])_[45]", symbol)
    if tree:
        return (5879 + int(tree.group(1)),)
    altar = re.fullmatch(r"POH_ALTAR_(?:SARADOMIN|GUTHIX|ZAMORAK|GNOMECHILD)_([1-7])", symbol)
    if altar:
        return (5725 + int(altar.group(1)),)
    window = re.fullmatch(
        r"POH_[A-Z0-9]+_WINDOW_(SHUTTERS|(?:BOB|GUTHIX|SARADOMIN|ZAMORAK|GNOMECHILD)2?)",
        symbol
    )
    if window:
        kind = window.group(1)
        return (5740 if kind == "SHUTTERS" else 5742 if kind.endswith("2") else 5741,)
    stand = re.fullmatch(r"POH_LEAGUEHALL_OUTFITSTAND_(OAK|MAHOGANY).*", symbol)
    if stand and "HOTSPOT" not in symbol:
        return (6017 if stand.group(1) == "OAK" else 6018,)
    trophy_case = re.fullmatch(r"POH_LEAGUEHALL_TROPHYCASE_(OAK|MAHOGANY)_OPEN", symbol)
    if trophy_case:
        return (6013 if trophy_case.group(1) == "OAK" else 6014,)
    bingo_window = re.fullmatch(r"POH_[A-Z0-9]+_WINDOW_BINGO_0([12])", symbol)
    if bingo_window:
        return (5740 + int(bingo_window.group(1)),)
    if symbol.startswith("POH_KITE_SHIELD_"):
        return (5822,)
    portal = re.match(r"POH_PORTAL_(TEAK|MAG|MARBLE|LEAGUE_5)_", symbol)
    if portal:
        return ({"TEAK": 5794, "MAG": 5795, "MARBLE": 5796, "LEAGUE_5": 5797}[portal.group(1)],)
    wooden_furniture = re.sub(r"_OPEN_", "_", symbol)
    if wooden_furniture != symbol and object_id - 1 in ALIASES:
        return ALIASES[object_id - 1]
    beehive = re.fullmatch(r"FORESTRY_POH_BEEHIVE0([12])(?:_ROT[23]|_SMALL)?", symbol)
    if beehive:
        return (6023 + int(beehive.group(1)),)
    if symbol.startswith("POH_DECOR_MAHOGANY_"):
        return (5589,)
    if symbol.startswith("POH_DECOR_TEAK_"):
        return (5588,)
    if symbol.startswith("POH_DECOR_OAK_"):
        return (5587,)
    if symbol.startswith("POH_COMBAT_DUMMY_UPGRADED_1_"):
        if symbol.endswith("_UNDEAD"):
            return (5643,)
        # A different dummy upgrade is its own native row when available.
        return ()
    return ()


def excluded_object(symbol):
    # Empty and invisible markers can share the completed object's geometry.
    return (
        "INVISIBLE" in symbol or
        "UNBUILT" in symbol or
        "DUMMY_NULL" in symbol or
        symbol.startswith("POH_FLOORDECOR_")
    )


def context_preference(object_id, row_id):
    stack_rooms = (4172, 4173, 4174, 4175, 4184)
    if row_id in (5525, 5526, 5527):
        # Hall rug and its regular counterpart have the same next rug choices.
        return [(6031, 0)] + [(6062, room) for room in stack_rooms]
    if row_id == 5528:
        return [(6031, 0), (6146, 4194)] + [(6062, room) for room in stack_rooms]
    portal_rooms = ((6107, 4167), (6108, 4186))
    if row_id in (5874, 5878, 9654):
        return portal_rooms
    return []


def room_group(hotspot_id, row_id):
    return row_id in RUG_ROWS | CURTAIN_ROWS or hotspot_id in (6059, 6075, 6076, 6077, 6115, 6116, 6132, 6136, 6137)


def decoration_removal(symbol, actions):
    return "Remove-decorations" in actions or symbol.startswith((
        "XMAS20_POH_CURTAINS_", "XMAS20_POH_POOL_", "XMAS20_POH_SPIRIT_",
        "LEAGUE_5_POH_SPIRIT_",
    ))


def no_saw(hotspot_id, row_id, symbol):
    # Plants, habitats, garden themes, hired monsters, and corridor traps
    # do not receive the saw boost.
    if hotspot_id in {6099, 6100, 6104, 6109, 6110, 6111, 6112, 6113,
                      6116, 6117, 6118, 6119, 6120, 6132, 6134, 6136}:
        return True
    # Rocnar is a hired monster in the mixed Oubliette Floor space.
    if row_id == 5833:
        return True
    if row_id in {5970, 5971, 5972, 5974, 5975}:
        return True
    return symbol.startswith("HW20_POH_PUMPKIN")


def progression(hotspot_id, row_id, symbol):
    if row_id in RUG_ROWS:
        return "rugs"
    if hotspot_id == 6062:
        return "stairs"
    if row_id in (6023, 6024, 6025, 6028):
        return "garden-reward"
    if hotspot_id in (6063, 6064):
        if "DISPLAY" in symbol or "BLANK" in symbol:
            return "display"
        # Native plaque upgrades preserve the mounted creature.
        if symbol.startswith("POH_TROPHY_"):
            species = re.sub(r"_(?:OAK|TEAK|MAHOGANY|GILDED)$", "", symbol.removeprefix("POH_TROPHY_"))
            return f"trophy-{species.casefold()}"
        return f"trophy-{row_id}"
    if hotspot_id in (6046, 6047, 6048):
        return "shield" if row_id in {5820, 5821, 5822, 5823} else "crest"
    if hotspot_id == 6092:
        return f"amulet-{row_id}"
    if hotspot_id in (6107, 6108) and row_id in (5874, 5878, 5879, 5899, 9654):
        return f"garden-{row_id}"
    if hotspot_id == 6133:
        if row_id in {5970, 5971, 5972, 5974, 5975}:
            return "garden-teleport"
        return "obelisk"
    return "default"


def source_only(row_id, symbol):
    return row_id in {
        5645, 5646, 5648, 5649, 5652, 5653,  # Direction variants
        5679, 5681,  # Alternate upgrade recipes
        5805, 5974, 5975,  # Cosmetic kit variants
    }
