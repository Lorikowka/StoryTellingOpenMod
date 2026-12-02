import unittest

from export_forge_registry import REGISTRIES, parse_dump


def table(registry, key, raw_id=42):
    return (
        f"[main/DEBUG] [ForgeRegistry/REGISTRYDUMP]: Registry Name: {registry}\n"
        "|------------------------------|\n"
        "| ID | Key | Value |\n"
        "|------------------------------|\n"
        f"| {raw_id} | {key} | value |\n"
        "| 43 | minecraft:example | value |\n"
        "|------------------------------|\n"
    )


class ExportTest(unittest.TestCase):
    def test_namespace_and_first_snapshot(self):
        log = "".join(table(name, "storytelling:example") for name in REGISTRIES)
        log += table(REGISTRIES[0], "storytelling:later", 7)
        self.assertEqual(parse_dump(log.splitlines(), "storytelling"),
                         [(name, "storytelling:example", 42) for name in REGISTRIES])

    def test_incomplete_table_is_not_silently_emitted(self):
        log = "".join(table(name, "storytelling:example") for name in REGISTRIES)
        with self.assertRaisesRegex(ValueError, "minecraft:block_entity_type"):
            parse_dump(log.splitlines()[:-1], "storytelling")


if __name__ == "__main__":
    unittest.main()
