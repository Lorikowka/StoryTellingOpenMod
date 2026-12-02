import gzip
import struct
import tempfile
import unittest
import zlib
from pathlib import Path

from audit_registry_usage import (
    BLOCK, BLOCK_ENTITY, ENTITY, ITEM, NbtReader, anvil_chunks, chunk_ids, lua_ids, world_ids
)


def string(value):
    raw = value.encode("utf-8")
    return struct.pack(">H", len(raw)) + raw


def compound(*tags):
    return b"".join(bytes([kind]) + string(name) + payload for kind, name, payload in tags) + b"\0"


def compound_list(*entries):
    return b"\x0a" + struct.pack(">i", len(entries)) + b"".join(entries)


def root(value):
    return b"\x0a\0\0" + value


def region(nbt):
    payload = b"\x02" + zlib.compress(nbt)
    return b"\0\0\x02\x01" + bytes(8188) + (struct.pack(">I", len(payload)) + payload).ljust(4096, b"\0")


class RegistryUseTest(unittest.TestCase):
    def test_java_long_does_not_swallow_following_tags(self):
        data = root(compound(
            (4, "Time", struct.pack(">q", (1 << 42) + 71)),
            (8, "Dimension", string("storytelling:white")),
        ))
        self.assertEqual(NbtReader(data).root(), {
            "Time": (1 << 42) + 71, "Dimension": "storytelling:white",
        })

    def test_trailing_nbt_bytes_are_rejected(self):
        with self.assertRaisesRegex(ValueError, "trailing data"):
            NbtReader(root(compound()) + b"\x00").root()

    def test_exact_lua_literals(self):
        with tempfile.TemporaryDirectory() as directory:
            lua = Path(directory) / "scene.lua"
            lua.write_text('npc("storytelling:script_npc")\n-- nostorytelling:script_npc\n', encoding="utf-8")
            refs = lua_ids([lua])
            self.assertEqual(refs["storytelling:script_npc"], {lua.as_posix()})
            self.assertIn("nostorytelling:script_npc", refs)

    def test_world_ignores_forge_registry_metadata(self):
        with tempfile.TemporaryDirectory() as directory:
            world = Path(directory)
            (world / "level.dat").write_bytes(gzip.compress(root(compound(
                (10, "fml", compound((8, "id", string("storytelling:not_placed")), (1, "Count", b"\x01")))
            ))))
            (world / "region").mkdir()
            (world / "region" / "empty.mca").touch()
            palette = compound_list(compound((8, "Name", string("storytelling:placed"))))
            sections = compound_list(compound((10, "block_states", compound((9, "palette", palette)))))
            block_entities = compound_list(compound(
                (8, "id", string("storytelling:block_entity")),
                (9, "Items", compound_list(compound((8, "id", string("storytelling:inventory")), (1, "Count", b"\x01"))))
            ))
            (world / "region" / "r.0.0.mca").write_bytes(region(root(compound(
                (9, "sections", sections), (9, "block_entities", block_entities)
            ))))
            (world / "entities").mkdir()
            (world / "entities" / "r.0.0.mca").write_bytes(region(root(compound(
                (9, "Entities", compound_list(compound((8, "id", string("storytelling:npc")))))
            ))))
            expected = {(BLOCK, "storytelling:placed"), (BLOCK_ENTITY, "storytelling:block_entity"),
                        (ITEM, "storytelling:inventory"), (ENTITY, "storytelling:npc")}
            seen, chunks = world_ids(world, expected | {(ITEM, "storytelling:not_placed")})
            self.assertEqual(set(seen), expected)
            self.assertEqual(chunks, 2)

    def test_truncated_region_is_not_treated_as_unused(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "r.0.0.mca"
            path.write_bytes(b"partial")
            with self.assertRaisesRegex(ValueError, "truncated region header"):
                list(anvil_chunks(path))

    def test_vehicle_passengers_are_entities(self):
        self.assertIn((ENTITY, "storytelling:passenger"), list(chunk_ids(
            {"Entities": [{"id": "minecraft:boat", "Passengers": [{"id": "storytelling:passenger"}]}]}, True
        )))


if __name__ == "__main__":
    unittest.main()
