"""Cross-check a Forge CSV against Lua literals and on-disk Minecraft 1.20.1 world data."""
import argparse
import csv
import gzip
import io
import re
import struct
import sys
import zlib
from pathlib import Path

BLOCK, ITEM, ENTITY, BLOCK_ENTITY = (
    "minecraft:block", "minecraft:item", "minecraft:entity_type", "minecraft:block_entity_type"
)
ID_LITERAL = re.compile(r"(?<![A-Za-z0-9_./:-])[a-z0-9_.-]+:[a-z0-9_./-]+(?![A-Za-z0-9_./:-])")
MAX_NBT = 32 * 1024 * 1024


class NbtReader:
    def __init__(self, data):
        self.data = io.BytesIO(data)

    def read(self, size):
        if not 0 <= size <= MAX_NBT:
            raise ValueError(f"Invalid NBT data size {size}")
        data = self.data.read(size)
        if len(data) != size:
            raise ValueError("Truncated NBT data")
        return data

    def number(self, kind):
        return struct.unpack(">" + kind, self.read(struct.calcsize(">" + kind)))[0]

    def string(self):
        # Resource IDs are ASCII. Replace other malformed or Java modified UTF-8 strings.
        return self.read(self.number("H")).decode("utf-8", "replace")

    def payload(self, kind, depth=0):
        if depth > 64:
            raise ValueError("NBT nesting limit exceeded")
        if 1 <= kind <= 6:
            return self.number(" bhiqfd"[kind])
        if kind == 8:
            return self.string()
        if kind in (7, 11, 12):
            self.read(self.number("i") * {7: 1, 11: 4, 12: 8}[kind])
            return None
        if kind == 9:
            child, length = self.number("B"), self.number("i")
            if not 0 <= length <= 1_000_000 or (length and child == 0):
                raise ValueError("Invalid NBT list")
            return [self.payload(child, depth + 1) for _ in range(length)]
        if kind == 10:
            result = {}
            while child := self.number("B"):
                name = self.string()
                result[name] = self.payload(child, depth + 1)
            return result
        raise ValueError(f"Unsupported NBT tag {kind}")

    def root(self):
        if self.number("B") != 10:
            raise ValueError("Expected NBT compound root")
        self.string()
        result = self.payload(10)
        if self.data.read(1):
            raise ValueError("Unexpected trailing data after NBT root")
        return result


def compressed_nbt(stream, kind):
    if kind == 1:
        with gzip.GzipFile(fileobj=stream) as data:
            unpacked = data.read(MAX_NBT + 1)
    elif kind == 2:
        decoder = zlib.decompressobj()
        packed = stream.read(MAX_NBT + 1)
        if len(packed) > MAX_NBT:
            raise ValueError("Compressed NBT exceeds size limit")
        unpacked = decoder.decompress(packed, MAX_NBT + 1)
        if not decoder.eof:
            raise ValueError("Truncated or oversized zlib chunk")
    elif kind == 3:
        unpacked = stream.read(MAX_NBT + 1)
    else:
        raise ValueError(f"Unsupported Anvil chunk compression {kind}")
    if len(unpacked) > MAX_NBT:
        raise ValueError("NBT exceeds size limit")
    return NbtReader(unpacked).root()


def anvil_chunks(path):
    with path.open("rb") as file:
        header = file.read(8192)
        if not header:
            return  # Minecraft can leave a zero-byte region file with no allocated chunks.
        if len(header) != 8192:
            raise ValueError(f"{path}: truncated region header")
        offsets = header[:4096]
        for slot in range(1024):
            address = int.from_bytes(offsets[slot * 4:slot * 4 + 4], "big")
            if not address:
                continue
            try:
                offset, sectors = address >> 8, address & 255
                if offset < 2 or not sectors:
                    raise ValueError("Invalid region offset")
                file.seek(offset * 4096)
                length = int.from_bytes(file.read(4), "big")
                if not 2 <= length <= sectors * 4096 - 4:
                    raise ValueError("Invalid chunk length")
                payload = file.read(length)
                if len(payload) != length:
                    raise ValueError("Truncated chunk")
                yield compressed_nbt(io.BytesIO(payload[1:]), payload[0])
            except (OSError, ValueError, zlib.error, EOFError) as error:
                raise ValueError(f"{path}, slot {slot}: {error}") from error


def items(node):
    if isinstance(node, dict):
        if isinstance(node.get("id"), str) and isinstance(node.get("Count"), int):
            yield ITEM, node["id"]
        for value in node.values():
            yield from items(value)
    elif isinstance(node, list):
        for value in node:
            yield from items(value)


def entities(nodes):
    for node in nodes:
        if isinstance(node.get("id"), str):
            yield ENTITY, node["id"]
        yield from entities(node.get("Passengers", ()))


def chunk_ids(chunk, entity_region):
    if entity_region:
        yield from entities(chunk.get("Entities", ()))
    else:
        for section in chunk.get("sections", ()):
            for block in section.get("block_states", {}).get("palette", ()):
                if "Name" in block:
                    yield BLOCK, block["Name"]
        for block_entity in chunk.get("block_entities", ()):
            if "id" in block_entity:
                yield BLOCK_ENTITY, block_entity["id"]
    yield from items(chunk)


def world_file(path, root):
    # A copied world must not cause reads from an unrelated path through a symlink.
    try:
        path.resolve().relative_to(root)
    except ValueError as error:
        raise ValueError(f"{path}: resolves outside the selected world") from error
    return path


def world_ids(world, registered):
    world = world.resolve()
    level = world_file(world / "level.dat", world)
    seen = {}
    chunks = 0
    with level.open("rb") as stream:
        player = compressed_nbt(stream, 1).get("Data", {}).get("Player", {})
    for key in items(player):
        if key in registered:
            seen.setdefault(key, "level.dat:Data.Player")
    for path in sorted(world.rglob("*.mca")):
        if path.parent.name not in ("entities", "region"):
            continue
        label = path.relative_to(world).as_posix()
        for chunk in anvil_chunks(world_file(path, world)):
            chunks += 1
            for key in chunk_ids(chunk, path.parent.name == "entities"):
                if key in registered:
                    seen.setdefault(key, label)
    for path in sorted((world / "playerdata").glob("*.dat")):
        with world_file(path, world).open("rb") as stream:
            for key in items(compressed_nbt(stream, 1)):
                if key in registered:
                    # Do not publish a player UUID with the usage report.
                    seen.setdefault(key, "playerdata/*.dat")
    if not chunks:
        raise ValueError("No readable region/entity chunks found")
    return seen, chunks


def lua_ids(roots):
    references = {}
    for root in roots:
        if not root.is_file() and not root.is_dir():
            raise ValueError(f"Lua path does not exist: {root}")
        for path in sorted(root.rglob("*.lua")) if root.is_dir() else [root]:
            for match in ID_LITERAL.finditer(path.read_text(encoding="utf-8")):
                references.setdefault(match[0], set()).add(path.as_posix())
    return references


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("registry_csv", type=Path)
    parser.add_argument("--lua", type=Path, action="append", required=True, help="Lua file or directory; repeat as needed")
    parser.add_argument("--world", type=Path, help="Optional path to a COPY of a saved world")
    args = parser.parse_args()
    try:
        with args.registry_csv.open(newline="", encoding="utf-8") as file:
            rows = [(row["registry"], row["resource_id"]) for row in csv.DictReader(file)]
        if not rows or len(set(rows)) != len(rows):
            raise ValueError("Registry CSV is empty or has duplicate registry/ID pairs")
        lua = lua_ids(args.lua)
        world, chunks = world_ids(args.world, set(rows)) if args.world is not None else ({}, 0)
    except (OSError, ValueError, KeyError, TypeError, AttributeError, EOFError, zlib.error) as error:
        parser.exit(1, f"{error}\n")
    writer = csv.writer(sys.stdout, lineterminator="\n")
    writer.writerow(("registry", "resource_id", "lua_literal_file_count", "example_lua_path", "world_evidence", "example_world_path"))
    for registry, resource_id in rows:
        sources = sorted(lua.get(resource_id, ()))
        witness = world.get((registry, resource_id), "")
        status = "seen" if witness else "not_seen" if args.world is not None else "not_checked"
        writer.writerow((registry, resource_id, len(sources), sources[0] if sources else "", status, witness))
    print(f"Checked {len(rows)} registry entries and {chunks} region/entity chunks.", file=sys.stderr)


if __name__ == "__main__":
    main()
