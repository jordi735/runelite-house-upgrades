#!/usr/bin/env python3
"""Generate the POH catalog for development from a pinned Jagex cache.

The plugin reads recipes through RuneLite. This tool builds the missing scene-ID
joins and records gaps. It fetches the pinned inputs from OpenRS2 and RuneLite
and uses no account, game client or external packages.
"""

import argparse
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass
import bz2
import gzip
import json
from pathlib import Path
import re
from urllib.request import urlopen

from catalog_overrides import (
    aliases, context_preference, decoration_removal, excluded_object, extra_recipe_hotspots, no_saw, progression,
    room_group, source_only, EMPTY_EXCLUSIONS, EMPTY_HOTSPOTS, EMPTY_LABELS,
    EMPTY_ROOM_GROUPS, EMPTY_SUPPLEMENTAL, EVENT_REWARD_INGREDIENTS, SAME_INSTALLED_AS,
    UNMAPPED_REASONS,
)


CACHE_ID = 2777  # Jagex OSRS build 243, 2026-11-25
RUNELITE_COMMIT = "02c63a4b92ed1d574d604478aa30bc9ad8eaa5ae"
ARCHIVE = f"https://archive.openrs2.org/caches/runescape/{CACHE_ID}/archives"
GAMEVAL = (
    f"https://raw.githubusercontent.com/runelite/runelite/{RUNELITE_COMMIT}"
    "/runelite-api/src/main/java/net/runelite/api/gameval"
)
ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / "src/main/resources"
SYMBOLS = re.compile(r"public static final int (\w+) = (\d+);")
POH_ATLAS_REGIONS = (7534, 7535, 7790, 7791, 8046, 8047, 8302, 8303)
TEST_HOTSPOTS = (
    6063, 6064,  # Skill Hall trophies
    6094, 6097,  # Throne Room floor and Oubliette floor
    6132, 6142,  # Menagerie habitats and Boss lair display
)


def fetch(url):
    with urlopen(url, timeout=30) as response:
        return response.read()


def archive(index, group):
    data = fetch(f"{ARCHIVE}/{index}/groups/{group}.dat")
    compression = data[0]
    if compression == 0:
        return data[5:]
    if compression == 1:
        return bz2.decompress(b"BZh1" + data[9:])
    if compression == 2:
        return gzip.decompress(data[9:])
    raise ValueError(f"Unsupported JS5 compression: {compression}")


class Reader:
    def __init__(self, data):
        self.data = data
        self.offset = 0

    def read(self, length):
        end = self.offset + length
        if end > len(self.data):
            raise EOFError("Unexpected end of cache file")
        result = self.data[self.offset:end]
        self.offset = end
        return result

    def unsigned(self, length=1):
        return int.from_bytes(self.read(length), "big")

    def signed(self):
        return int.from_bytes(self.read(4), "big", signed=True)

    def big_smart(self):
        if self.data[self.offset] >= 128:
            return self.unsigned(4) & 0x7FFFFFFF
        return self.unsigned(2)

    def short_smart(self):
        if self.data[self.offset] >= 128:
            return self.unsigned(2) - 32768
        return self.unsigned()

    def varint(self):
        result = 0
        for shift in range(0, 35, 7):
            part = self.unsigned()
            result |= (part & 127) << shift
            if part < 128:
                return result
        raise ValueError("Invalid variable-length cache integer")

    def string(self):
        length = self.data.index(0, self.offset) - self.offset
        return self.read(length + 1)[:-1].decode("cp1252", errors="replace")


def delta_ids(reader, count):
    total = 0
    result = []
    for _ in range(count):
        total += reader.big_smart()
        result.append(total)
    return result


def load_config_index():
    reader = Reader(archive(255, 2))
    version = reader.unsigned()
    reader.read(4)
    flags = reader.unsigned()
    if version != 7 or flags != 4:
        raise ValueError(f"Expected sized JS5 protocol 7 config index, got {version}/{flags}")
    group_count = reader.big_smart()
    groups = delta_ids(reader, group_count)
    reader.read(16 * group_count)  # CRC, sizes, revision
    counts = [reader.big_smart() for _ in groups]
    return {group: delta_ids(reader, count) for group, count in zip(groups, counts)}


def config_group(group, ids, include=None):
    return extract_group(archive(2, group), ids, include)


def extract_group(data, ids, include=None):
    if len(ids) == 1:
        return {ids[0]: data}
    chunks = data[-1]
    metadata_start = len(data) - 1 - chunks * len(ids) * 4
    metadata = Reader(data[metadata_start:-1])
    output = {i: bytearray() for i in ids if include is None or include(i)}
    offset = 0
    for _ in range(chunks):
        chunk_size = 0
        for file_id in ids:
            chunk_size += metadata.signed()
            end = offset + chunk_size
            if file_id in output:
                output[file_id].extend(data[offset:end])
            offset = end
    if offset != metadata_start:
        raise ValueError("JS5 container group has an invalid chunk table")
    return output


def map_locations(data):
    reader = Reader(data)
    object_id = -1
    while True:
        object_delta = 0
        while (part := reader.short_smart()) == 32767:
            object_delta += part
        object_delta += part
        if not object_delta:
            return
        object_id += object_delta
        position = 0
        while (delta := reader.short_smart()):
            position += delta - 1
            reader.read(1)  # shape and rotation
            yield object_id, (position >> 6) & 63, position & 63


def atlas_locations(region):
    # The POH map group contains five files, with the locations in file 1.
    data = extract_group(archive(5, region), range(5), lambda file_id: file_id == 1)[1]
    return region, list(map_locations(data))


def db_row(data):
    reader = Reader(data)
    if reader.unsigned() != 4:
        raise ValueError("Expected database-row table ID")
    table = reader.varint()
    if reader.unsigned() != 3:
        raise ValueError("Expected database-row column data")
    reader.unsigned()  # field count, including absent fields
    result = {}
    while (column := reader.unsigned()) != 255:
        types = [reader.short_smart() for _ in range(reader.unsigned())]
        result[column] = [
            tuple(reader.string() if kind == 36 else reader.signed() for kind in types)
            for _ in range(reader.short_smart())
        ]
    if reader.unsigned() != 0:
        raise ValueError("Expected end of database row")
    return table, result


def column(row, index):
    return [entry[0] for entry in row.get(index, [])]


def first(row, index, default=None):
    return next(iter(column(row, index)), default)


@dataclass
class SceneObject:
    object_id: int
    symbol: str
    name: str
    models: list
    category: int | None
    actions: list
    transforms: list

    @property
    def candidate(self):
        if self.category != 206:
            return False
        return not (
            "HOTSPOT" in self.symbol or "Build" in self.actions or
            self.name.casefold().endswith(" space") or
            excluded_object(self.symbol)
        )


def object_definition(object_id, data, symbol):
    # Field widths mirror RuneLite cache's ObjectLoader and EntityOpsLoader.
    reader = Reader(data)
    name, models, category, actions, transforms = "", [], None, [], []
    while (opcode := reader.unsigned()) != 0:
        if opcode in (1, 5, 6, 7):
            for _ in range(reader.unsigned()):
                models.append(reader.unsigned(4 if opcode in (6, 7) else 2))
                if opcode in (1, 6):
                    reader.read(1)
        elif opcode == 2:
            name = reader.string()
        elif opcode in (14, 15, 19, 28, 29, 39, 69, 75, 81, 91, 95, 96):
            reader.read(1)
        elif opcode in (24, 42, 65, 66, 67, 68, 70, 71, 72, 82):
            reader.read(2)
        elif opcode == 61:
            category = reader.unsigned(2)
        elif opcode in (17, 18, 21, 22, 23, 27, 62, 64, 73, 74, 89, 90, 94):
            continue
        elif 30 <= opcode <= 34:
            actions.append(reader.string())
        elif opcode in (40, 41):
            reader.read(4 * reader.unsigned())
        elif opcode == 78:
            reader.read(4)
        elif opcode == 79:
            reader.read(6)
            reader.read(2 * reader.unsigned())
        elif opcode in (77, 92, 97, 98):
            reader.read(4)
            width = 2 if opcode in (77, 92) else 3
            default = reader.unsigned(width) if opcode in (92, 98) else -1
            transforms = [reader.unsigned(width) for _ in range(reader.unsigned() + 1)]
            if default >= 0:
                transforms.append(default)
            transforms = sorted(set(i for i in transforms if 0 < i < (1 << (width * 8)) - 1))
        elif opcode == 93:
            reader.read(5)
        elif opcode in (100, 101, 102):
            reader.read({100: 2, 101: 13, 102: 15}[opcode])
            actions.append(reader.string())
        elif opcode == 249:
            for _ in range(reader.unsigned()):
                is_string = reader.unsigned()
                reader.read(3)
                if is_string:
                    reader.string()
                else:
                    reader.read(4)
        else:
            raise ValueError(f"Unsupported location opcode {opcode}")
    return SceneObject(object_id, symbol, name, models, category, actions, transforms)


def inventory_model(data):
    # All furniture icons in this cache with a model set begin with one of
    # these opcodes. An icon without a known model needs a separate join.
    if data[0] == 1:
        return int.from_bytes(data[1:3], "big")
    if data[0] == 44:
        return int.from_bytes(data[1:5], "big")
    return None


def gameval_symbols(file):
    source = fetch(f"{GAMEVAL}/{file}.java").decode()
    if file == "DBTableID":
        source = source.split("public static final class Furniture")[1]
        source = source.split("public static final class PohRoom")[0]
        source = source.split("public static final class Row")[1]
    return {int(index): name for name, index in SYMBOLS.findall(source)}


def simplify(value):
    return "".join(c for c in value.casefold() if c.isalnum())


def display_label(value):
    return simplify(re.sub(r"<[^>]+>", "", value))


def assign_objects(objects, furniture, item_models, furniture_symbols):
    # Match installed locs, never a visual asset which is only an empty
    # hotspot. Reviewed aliases also support locs outside the common category.
    by_symbol = defaultdict(set)
    by_model = defaultdict(set)
    by_name = defaultdict(set)
    for row_id, row in furniture.items():
        display = display_label(first(row, 1, ""))
        if display:
            by_name[display].add(row_id)
        symbol = furniture_symbols.get(row_id, "")
        if symbol:
            by_symbol[simplify(symbol)].add(row_id)
        model = item_models.get(first(row, 0))
        if model:
            by_model[model].add(row_id)

    mapped = {}
    inconclusive = {}
    reason = {}
    for obj in objects.values():
        supplied = aliases(obj.object_id, obj.symbol)
        if supplied:
            if "Build" in obj.actions or "HOTSPOT" in obj.symbol or obj.name.casefold().endswith(" space"):
                raise ValueError(f"Reviewed alias points to an unoccupied hotspot: {obj.object_id} {obj.symbol}")
            mapped[obj.object_id] = set(supplied)
            reason[obj.object_id] = "reviewed alias"
            continue
        if not obj.candidate:
            continue
        symbol = re.sub(r"^XMAS20_", "", obj.symbol)
        exact = by_symbol[simplify(symbol)]
        if len(exact) == 1:
            mapped[obj.object_id] = exact.copy()
            reason[obj.object_id] = "same gameval symbol"
            continue

        model_rows = {row for model in obj.models for row in by_model.get(model, ())}
        names = by_name[display_label(obj.name)]
        if len(model_rows) == 1 and (not names or model_rows & names):
            mapped[obj.object_id] = model_rows
            reason[obj.object_id] = "unique inventory model"
            continue
        model_and_name = model_rows & names
        if len(model_and_name) == 1:
            mapped[obj.object_id] = model_and_name
            reason[obj.object_id] = "inventory model and display name"
            continue
        if len(names) == 1 and (not model_rows or names & model_rows):
            # Require an installed interaction; empty/cosmetic-only scenery can
            # share the name of a recipe without representing the built item.
            if any(action in obj.actions for action in ("Remove", "Upgrade", "Remove-decorations")):
                mapped[obj.object_id] = names.copy()
                reason[obj.object_id] = "unique interactive display name"
                continue
        if model_rows or names:
            inconclusive[obj.object_id] = sorted(model_rows | names)

    # A multiloc and its direct menu-state variants share the furniture tier
    # only when all known variants agree on that tier.
    for obj in objects.values():
        if not obj.candidate or not obj.transforms:
            continue
        expected = mapped.get(obj.object_id)
        known = {frozenset(mapped[i]) for i in obj.transforms if i in mapped}
        if not expected and len(known) == 1:
            expected = set(next(iter(known)))
            mapped[obj.object_id] = expected
            reason[obj.object_id] = "consistent object transforms"
        if not expected or (known and known != {frozenset(expected)}):
            continue
        for child in obj.transforms:
            if child in objects and child not in mapped and objects[child].candidate:
                mapped[child] = expected.copy()
                reason[child] = "consistent object transforms"

    return mapped, inconclusive, reason


def context_choices(row_id, row_to_hotspots, hotspot_to_rooms, hotspot_rows):
    hotspots = row_to_hotspots.get(row_id, set())
    if len(hotspots) == 1:
        return [(next(iter(hotspots)), 0)]
    if len(hotspots) > 1:
        option_lists = {tuple(column(hotspot_rows[hotspot], 0)) for hotspot in hotspots}
        if len(option_lists) == 1:
            return [(min(hotspots), 0)]
        # Different option lists can produce different prices or destinations.
        # Let the instance room identify which list applies.
        return [
            (hotspot, room)
            for hotspot in sorted(hotspots)
            for room in sorted(hotspot_to_rooms[hotspot])
        ]
    # The duplicated or source-specific recipe rows are attached in overrides.
    return []


def build_empty_catalog(objects, rooms, hotspot_rows):
    candidates = {
        object_id: obj for object_id, obj in objects.items()
        if obj.category == 207 and "Build" in obj.actions
    }
    room_slots = {room_id: Counter(column(room, 7)) for room_id, room in rooms.items() if room.get(7)}
    room_offsets = {rooms[room_id][5][0]: room_id for room_id in room_slots}
    observed_rooms = defaultdict(set)
    with ThreadPoolExecutor(max_workers=len(POH_ATLAS_REGIONS)) as workers:
        for region, locations in workers.map(atlas_locations, POH_ATLAS_REGIONS):
            y_offset = ((region & 255) - 110) * 64
            for object_id, x, y in locations:
                room_id = room_offsets.get((x & ~7, y_offset + (y & ~7)))
                if room_id is not None and object_id in candidates:
                    observed_rooms[object_id].add(room_id)

    valid_hotspots = {hotspot_id for hotspot_id, row in hotspot_rows.items() if column(row, 0)}
    if set(EMPTY_HOTSPOTS) != valid_hotspots:
        raise ValueError("Empty marker rules should cover every native furnishing hotspot")
    if any(count > 1 for slots in room_slots.values()
           for hotspot_id, count in slots.items() if hotspot_id in EMPTY_ROOM_GROUPS):
        raise ValueError("A room-wide empty marker group cannot identify a repeated native slot")
    reviewed = defaultdict(set)
    for hotspot_id, object_ids in EMPTY_HOTSPOTS.items():
        for object_id in object_ids:
            reviewed[object_id].add(hotspot_id)
    exclusions = set(EMPTY_EXCLUSIONS)
    if set(reviewed) & exclusions or (set(reviewed) | exclusions) != set(candidates):
        missing = set(candidates) - set(reviewed) - exclusions
        invalid = (set(reviewed) | exclusions) - set(candidates)
        raise ValueError(f"Invalid empty marker rules: missing {sorted(missing)}, invalid {sorted(invalid)}")
    if set(reviewed) - set(observed_rooms) != set(EMPTY_SUPPLEMENTAL):
        raise ValueError("Review empty marker definitions that have no pinned atlas placement")

    catalog = []
    covered = set()
    for object_id, hotspot_ids in reviewed.items():
        contexts = observed_rooms.get(object_id) or {EMPTY_SUPPLEMENTAL[object_id]}
        matches = {}
        for room_id in sorted(contexts):
            allowed = hotspot_ids.intersection(room_slots[room_id])
            if len(allowed) != 1:
                raise ValueError(f"Empty marker {object_id} has ambiguous or invalid rules in room {room_id}")
            hotspot_id = next(iter(allowed))
            matches[room_id] = hotspot_id
            if object_id in observed_rooms:
                covered.add((room_id, hotspot_id))
        if set(matches.values()) != hotspot_ids:
            raise ValueError(f"Unused reviewed hotspot for empty marker {object_id}")
        if len(hotspot_ids) == 1:
            matches = {0: next(iter(hotspot_ids))}
        for room_id, hotspot_id in matches.items():
            name = EMPTY_LABELS.get(hotspot_id, candidates[object_id].name).strip()
            if not name or any(character in name for character in "\t\r\n"):
                raise ValueError(f"Invalid empty marker label for object {object_id}")
            catalog.append((object_id, hotspot_id, boolean(hotspot_id in EMPTY_ROOM_GROUPS), room_id, name))

    expected = {
        (room_id, hotspot_id) for room_id, slots in room_slots.items()
        for hotspot_id in valid_hotspots.intersection(slots)
    }
    if expected != covered:
        raise ValueError(f"Atlas room-slot combinations missing markers: {sorted(expected - covered)}")
    return sorted(catalog), len(covered)


def boolean(value):
    return str(bool(value)).lower()


def tsv(header, lines):
    return "\t".join(header) + "\n" + "".join(
        "\t".join(str(part) for part in line) + "\n" for line in lines
    )


def add_recipe_overrides(furniture, hotspots, row_to_hotspots):
    for row_id, hotspot_id in extra_recipe_hotspots.items():
        if row_id not in furniture or hotspot_id not in hotspots:
            raise ValueError(f"Unknown extra recipe row or hotspot: {row_id} -> {hotspot_id}")
        row_to_hotspots[row_id].add(hotspot_id)

    for row_id, installed_row in SAME_INSTALLED_AS.items():
        if row_id not in furniture or installed_row not in furniture:
            raise ValueError(f"Unknown installed alias recipe row: {row_id} -> {installed_row}")
        if SAME_INSTALLED_AS.get(installed_row, installed_row) != installed_row:
            raise ValueError(f"Installed alias must point to a canonical row: {row_id} -> {installed_row}")


def recipe_test_fixture(furniture, hotspots):
    rows = {}
    for hotspot in TEST_HOTSPOTS:
        rows[hotspot] = (112, hotspots[hotspot])
        for row in column(hotspots[hotspot], 0):
            rows[row] = (110, furniture[row])
    return "{\n" + ",\n".join(f'  "{row}": {json.dumps(data)}' for row, data in sorted(rows.items())) + "\n}\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="compare generated data to checked-in files")
    args = parser.parse_args()

    ids = load_config_index()
    with ThreadPoolExecutor(max_workers=5) as workers:
        config = workers.submit(config_group, 38, ids[38])
        locs = workers.submit(config_group, 6, ids[6])
        symbols = workers.submit(gameval_symbols, "DBTableID")
        symbols_a = workers.submit(gameval_symbols, "ObjectID")
        symbols_b = workers.submit(gameval_symbols, "ObjectID1")
        tables = defaultdict(dict)
        for row_id, data in config.result().items():
            if data[:2] in (b"\x04\x6e", b"\x04\x6f", b"\x04\x70"):
                table, row = db_row(data)
                tables[table][row_id] = row
        furniture, rooms, hotspots = tables[110], tables[111], tables[112]
        wanted_items = {first(row, 0) for row in furniture.values()}
        items = workers.submit(config_group, 10, ids[10], wanted_items.__contains__)
        loc_symbols = {**symbols_a.result(), **symbols_b.result()}
        furniture_symbols = symbols.result()
        objects = {}
        unparsed = {}
        for object_id, data in locs.result().items():
            symbol = loc_symbols.get(object_id, "")
            try:
                objects[object_id] = object_definition(object_id, data, symbol)
            except (ValueError, EOFError, IndexError) as error:
                unparsed[object_id] = (symbol, str(error))
        item_models = {object_id: inventory_model(data) for object_id, data in items.result().items()}

    row_to_hotspots = defaultdict(set)
    hotspot_to_rooms = defaultdict(set)
    for room_id, room in rooms.items():
        for hotspot in column(room, 7):
            hotspot_to_rooms[hotspot].add(room_id)
    for hotspot_id, hotspot in hotspots.items():
        for row_id in column(hotspot, 0):
            row_to_hotspots[row_id].add(hotspot_id)
    add_recipe_overrides(furniture, hotspots, row_to_hotspots)

    mapped, inconclusive, reason = assign_objects(objects, furniture, item_models, furniture_symbols)
    if any(row_id not in furniture for row_ids in mapped.values() for row_id in row_ids):
        raise ValueError("Scene catalog references a missing furniture row")

    catalog = set()
    for object_id, row_ids in mapped.items():
        obj = objects[object_id]
        for row_id in row_ids:
            preferences = context_preference(object_id, row_id)
            contexts = preferences or context_choices(row_id, row_to_hotspots, hotspot_to_rooms, hotspots)
            for hotspot_id, room_id in contexts:
                if hotspot_id not in row_to_hotspots[row_id] or (room_id and room_id not in hotspot_to_rooms[hotspot_id]):
                    raise ValueError(f"Invalid mapping for object {object_id}, hotspot {hotspot_id}, row {row_id}, room {room_id}")
                catalog.add((
                    object_id, hotspot_id, row_id, boolean(room_group(hotspot_id, row_id)),
                    boolean(decoration_removal(obj.symbol, obj.actions)), room_id
                ))

    empty_catalog, atlas_slot_count = build_empty_catalog(objects, rooms, hotspots)
    if {entry[0] for entry in empty_catalog} & {entry[0] for entry in catalog}:
        raise ValueError("A scene object cannot be both an empty marker and installed furniture")

    event_rewards = {
        row_id: [(item, EVENT_REWARD_INGREDIENTS[item]) for item, _ in row.get(2, []) if item in EVENT_REWARD_INGREDIENTS]
        for row_id, row in furniture.items()
    }
    rules = []
    for row_id, hotspot_ids in row_to_hotspots.items():
        row = furniture[row_id]
        symbol = furniture_symbols.get(row_id, "")
        for hotspot in sorted(hotspot_ids):
            replacement = not first(row, 5, 0) and not first(row, 6, 0) and not first(row, 7, 0)
            replacement = replacement and not source_only(row_id, symbol)
            canonical = SAME_INSTALLED_AS.get(row_id, row_id)
            installed_row = canonical if hotspot in row_to_hotspots.get(canonical, ()) else row_id
            rules.append((
                hotspot, row_id, progression(hotspot, row_id, symbol),
                boolean(not no_saw(hotspot, row_id, symbol)),
                boolean(replacement), boolean(event_rewards[row_id]), installed_row
            ))

    rule_pairs = {(hotspot, row) for hotspot, row, *_ in rules}
    mapped_pairs = {(hotspot, row) for _, hotspot, row, *_ in catalog}
    same_installed = sorted(
        (hotspot, row, SAME_INSTALLED_AS[row])
        for hotspot, row in rule_pairs - mapped_pairs
        if row in SAME_INSTALLED_AS and (hotspot, SAME_INSTALLED_AS[row]) in mapped_pairs
    )
    missing = sorted(rule_pairs - mapped_pairs - {(hotspot, row) for hotspot, row, _ in same_installed})
    installed_cases = defaultdict(set)
    for object_id, hotspot_id, row_id, _, _, room_id in catalog:
        installed_cases[object_id, room_id].add((hotspot_id, row_id))
    contextual_ambiguities = {
        key: choices for key, choices in installed_cases.items() if len(choices) > 1
    }
    unsupported_row_ids = sorted(set(furniture) - set(row_to_hotspots))
    report = [
        "# POH furniture catalog audit\n",
        "\n`tools/generate_catalog.py` generates the scene mappings and this audit.",
        " The coverage counts describe archived data.",
        f" [Jagex cache revision 243](https://archive.openrs2.org/caches/runescape/{CACHE_ID})",
        f" · [Pinned RuneLite gameval definitions](https://github.com/runelite/runelite/tree/{RUNELITE_COMMIT}"
        "/runelite-api/src/main/java/net/runelite/api/gameval)\n",
        "\nAt runtime, `FurnitureRecipeReader` reads recipe requirements and material costs from the active RuneLite client's game database.",
        " Offline tests replay an archived subset through the same reader.\n",
        f"\n- {len(rooms)} room records, {len(hotspots)} hotspot records, {len(furniture)} furniture records.",
        f"\n- {len(catalog)} scene aliases across {len({line[0] for line in catalog})} object IDs.",
        f"\n- {len(mapped_pairs)} of {len(rule_pairs)} hotspot and furniture pairs have direct scene mappings.",
        f"\n- {len(same_installed)} additional pairs are alternative recipes or skins of already-mapped furniture.",
        f"\n- {len(missing)} pairs have recipes but no unambiguous installed scene object.",
        f"\n- Recipe rows without an assigned hotspot: {len(unsupported_row_ids)}.",
        f"\n- {len(set(inconclusive) - set(mapped))} scene definitions have competing recipe candidates.",
        f"\n- {len(contextual_ambiguities)} object/room combinations need slot-level disambiguation.\n",
        "\n## Empty furnishing hotspots\n\n",
        f"The empty catalog covers {len(empty_catalog)} scene aliases for all"
        f" {len(EMPTY_HOTSPOTS)} buildable native furnishing hotspots."
        f" The atlas verifies {atlas_slot_count} distinct room and hotspot combinations."
        f" {len(EMPTY_SUPPLEMENTAL)} supplementary loc IDs use explicit gameval room and slot names.\n\n",
        "Room creation doorways are a separate object category.",
        " The native stair and rug marker families share the Rug or staircase space hotspot.",
        " This catalog identifies the slot. The exact build menu can depend on the surrounding house layout.\n\n",
        "| Skipped object | Gameval name | Reason |\n| --- | --- | --- |\n",
        *[f"| {i} | {objects[i].symbol} | {why} |\n" for i, why in sorted(EMPTY_EXCLUSIONS.items())],
        "\n## Mounted trophy upgrades\n\n",
        "Mounted trophy variants share a progression with the same creature.",
        " The planner corrects the published source ordinals for gilded Basilisk and mahogany Swordfish.",
        " Their same-species source objects have an Upgrade action, consistent with",
        " [Jagex's description of trophy upgrades](https://secure.runescape.com/m=news/game-jam-poh-improvements?oldschool=1).",
        " Mod Ash's [trophy rework proposal](https://secure.runescape.com/m=news/game-jam-vi---october-2024?oldschool=1)",
        " specifically describes upgrading a display with a Basilisk mounted and extending that behavior to fish.",
        " Offline tests replay both routes with the pinned recipe data. The exact server interactions remain unobserved.\n",
        "\n## Crystal saw boosts\n\n",
        "Zen, Otherworldly, and Volcanic themes use the watering can and do not receive the crystal saw boost.",
        " [Construction Expansion release](https://secure.runescape.com/m=news/the-construction-expansion?oldschool=1)\n\n",
        "The Boss lair display uses a saw. The planner includes the crystal saw boost for the display.",
        " A live build with the boost still needs verification.",
        " [Boss lair display](https://oldschool.runescape.wiki/w/Boss_lair_display)\n\n",
        "The planner uses your base Construction level and configured **Spicy stew boost** to check",
        " Menagerie habitats and the Oubliette's Rocnar.",
        " [Menagerie habitats](https://oldschool.runescape.wiki/w/Menagerie#Habitat)",
        " · [Construction experience table](https://oldschool.runescape.wiki/w/Construction/Experience_table)\n",
        "\n## Recipes requiring an event reward\n\n",
        "The planner hides routes that consume a listed event reward by default.",
        " Enable **Show event-reward upgrades** to see them.",
        " Installed skins retain their ordinary tier where applicable.",
        " The Raging Echoes scrying pool shares the game label of the ordinary pool.",
        " The planner names the styled version separately and describes how to apply its scroll.",
        " Regular League Hall furniture, quest items, boss drops, Forestry beehive parts, and crafted Greenman pieces use ordinary progression.",
        " Item-use placements and decorations outside the furniture table include the Wintumber tree, Goblin decorations, and Grid Master window skins, so they have no destination rows.\n\n",
        "The catalog tracks the applied scroll separately for Raging Echoes portals, the nexus, the scrying pool,",
        " spirit trees, spirit tree and fairy ring combinations, Grid Master burners, and the Demonic Pacts throne.",
        " Their recipe rules use the underlying furniture tier to compare replacements.",
        " [Raging Echoes rewards](https://secure.runescape.com/m=news/leagues-v-raging-echos-rewards-are-here?oldschool=1)",
        " · [Grid Master torch scroll](https://secure.runescape.com/m=itemdb_oldschool/Grid+master+torch+scroll/viewitem?obj=31208)",
        " · [Demonic Pacts throne scroll](https://secure.runescape.com/m=itemdb_oldschool/Demonic+pacts+throne+scroll/viewitem?obj=33362)\n\n",
        "| Recipe row | Furniture | Event reward ingredient |\n| --- | --- | --- |\n",
        *[f"| {row} | {first(furniture[row], 1, '')} | {', '.join(f'{name} ({item})' for item, name in ingredients)} |\n"
          for row, ingredients in sorted(event_rewards.items()) if ingredients],
        "\n## Scene mapping evidence\n\n",
        *[f"- {description}: {count}\n" for description, count in sorted(Counter(reason[i] for i in {line[0] for line in catalog}).items())],
        "\n## Recipe pairs without a direct installed object mapping\n\n",
        "Open the in-game House Viewer in Building Mode to identify a Throne Room centre floor with a shared scene model.",
        " The plugin checks the complete viewer layout against the active house and validates the floor recipe IDs.",
        " Direct scene placements take priority, and conflicting placements leave the slot unresolved.",
        " Reopen the viewer after changing the floor or re-entering the house.",
        " Offline tests cover this fallback. Live verification is still pending.",
        " [House Viewer room script](https://github.com/runelite/cs2-scripts/blob/a0cda81c8673a8a7a894241f94497fbed00d2eab"
        "/scripts/%5Bclientscript%2Cpoh_viewer_setroom%5D.cs2)\n\n",
        "| Hotspot | Recipe row | Furniture | Reason |\n| --- | --- | --- | --- |\n",
        *[
            f"| {hotspot} | {row} | {first(furniture[row], 1, '')} | "
            f"{UNMAPPED_REASONS.get(row, 'Needs an installed object mapping.')} |\n"
            for hotspot, row in missing
        ],
        "\n## Distinct recipes with an already-mapped installed appearance\n\n",
        "| Hotspot | Alternative row | Canonical installed row | Furniture |\n| --- | --- | --- | --- |\n",
        *[f"| {hotspot} | {row} | {canonical} | {first(furniture[row], 1, '')} |\n" for hotspot, row, canonical in same_installed],
        "\n## Contextual object aliases requiring anchor-level disambiguation\n\n",
        "The scene adapter resolves Garden placements with the unrotated template tile.",
        " For ordinary Formal Garden flowers, the no-extras hotspot has the same plant recipes.",
        " Seasonal garden rewards use their own progression so they do not appear as higher-tier plants.\n\n",
        "| Object ID | Instance room row | Candidate hotspots and rows |\n| --- | --- | --- |\n",
        *[f"| {object_id} | {room_id} | {', '.join(f'{hotspot}/{row}' for hotspot, row in sorted(choices))} |\n"
          for (object_id, room_id), choices in sorted(contextual_ambiguities.items())],
        "\n## Rows without a hotspot\n\n",
        *[f"- {row} {first(furniture[row], 1, '')}. {UNMAPPED_REASONS.get(row, '')}\n"
          for row in unsupported_row_ids],
        "\n## Scene IDs with competing recipe candidates\n\n",
        "| Object ID | Gameval name | Recipe rows |\n| --- | --- | --- |\n",
        *[f"| {i} | {objects[i].symbol} | {', '.join(str(row) for row in rows)} |\n" for i, rows in sorted(inconclusive.items()) if i not in mapped],
        "\n## Object definitions skipped by the archive reader\n\n",
        *[f"- {i} {symbol}: {error}\n" for i, (symbol, error) in sorted(unparsed.items())],
    ]
    files = {
        RESOURCES / "poh-furniture-catalog.tsv": tsv(
            ("objectId", "hotspotId", "rowId", "groupByRoom", "removeDecoration", "roomId"), sorted(catalog)
        ),
        RESOURCES / "poh-furniture-rules.tsv": tsv(
            ("hotspotId", "rowId", "progression", "sawEligible", "offerReplacement",
             "eventRewardRequired", "installedRowId"), sorted(rules)
        ),
        RESOURCES / "poh-empty-hotspots.tsv": tsv(
            ("objectId", "hotspotId", "groupByRoom", "roomId", "name"), empty_catalog
        ),
        ROOT / "src/test/resources/poh-recipe-fixture.json": recipe_test_fixture(furniture, hotspots),
        ROOT / "tools/catalog-audit.md": "".join(report),
    }
    changed = []
    for path, content in files.items():
        if args.check:
            if not path.exists() or path.read_text() != content:
                changed.append(path.name)
        else:
            path.write_text(content)
    print(f"{len(catalog)} installed aliases, {len(empty_catalog)} empty aliases, "
          f"{len(rules)} recipe rules, {len(missing)} pairs without installed scene mappings")
    if changed:
        raise SystemExit(f"Generated files differ: {', '.join(changed)}")


if __name__ == "__main__":
    main()
