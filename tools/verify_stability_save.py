"""Read-only verification of the synthetic 900255 world migration fixture."""
import argparse
from pathlib import Path

from audit_registry_usage import anvil_chunks, compressed_nbt

NPC_ID = "tellingengine:script_npc"
NPC_KEY = "lua_900255_stability_guide"


def read_nbt(path):
    with path.open("rb") as stream:
        return compressed_nbt(stream, 1)


def inspect(world):
    scripts = world / ".storytelling" / "scripts"
    state = read_nbt(scripts / "lua-variables.dat")
    quest = next(q for q in state.get("quests", {}).get("quests", []) if q["id"] == "beta_stability")
    player_id, player = next(
        (key, value) for key, value in state["players"].items() if "beta_stability_player" in value
    )
    player_data = read_nbt(world / "playerdata" / (player_id + ".dat"))
    inventory = sum(
        item["Count"] for item in player_data.get("Inventory", []) if item.get("id") == "minecraft:emerald"
    )
    npc_count = sum(
        entity.get("id") == NPC_ID and entity.get("StoryModel") == "engine_smoke.gltf"
        for region in (world / "entities").glob("*.mca")
        for chunk in anvil_chunks(region)
        for entity in chunk.get("Entities", [])
    )
    # Script NPCs are managed by the engine's repository rather than vanilla
    # entity-region persistence, but an extra vanilla save would be a duplicate.
    repository = read_nbt(world / ".storytelling" / "entity_repository.dat")
    stored_npc = repository.get("Entities", {}).get(NPC_KEY)
    npc_count += int(stored_npc is not None and stored_npc.get("EntityType") == NPC_ID)
    checkpoint = scripts / "900255" / "+.dat"
    return {
        "world": state["world"].get("beta_stability_world"),
        "player": player.get("beta_stability_player"),
        "npc": state["npcs"].get(NPC_KEY, {}).get("beta_stability_npc"),
        "quest": quest["status"],
        "task": next(t["done"] for t in quest["tasks"] if t["id"] == "choose"),
        "route": state["world"].get("beta_stability_route"),
        "emeralds": inventory,
        "npcs": npc_count,
        "checkpoint_hash": read_nbt(checkpoint).get("luaDefinitionHash") if checkpoint.is_file() else None,
    }


def verify(before, after):
    for phase, actual in (("before", before), ("after", after)):
        expected = {"world": "checkpoint", "player": "42", "npc": "true", "emeralds": 1}
        if phase == "before":
            expected.update(quest="ACTIVE", task=0, route=None, npcs=1)
            if not actual["checkpoint_hash"]:
                raise ValueError("before: no active Lua checkpoint")
        else:
            expected.update(quest="COMPLETED", task=1, route="B", npcs=0, checkpoint_hash=None)
        for key, value in expected.items():
            if actual[key] != value:
                raise ValueError(f"{phase}: expected {key}={value!r}, got {actual[key]!r}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("before", type=Path, help="Closed beta.2 copy saved at the choice")
    parser.add_argument("after", type=Path, help="Closed migrated copy after taking path B")
    args = parser.parse_args()
    prior, migrated = inspect(args.before), inspect(args.after)
    verify(prior, migrated)
    print("Migrated 900255: choice B, quest completed, all 3 variable scopes, one emerald, NPC removed.")
