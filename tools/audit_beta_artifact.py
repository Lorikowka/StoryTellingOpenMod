"""Inventory JAR resources, embedded dependencies and optionally compiled project code."""
import argparse
from collections import Counter
import csv
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import sys
import zipfile


FIELDS = ("path", "sha256", "evidence")
BUNDLED_EXTERNAL = ("org/zeith/", "org/lytharalab/gfbs/")
PROJECT_CODE = "com/storyteam/storytelling/"
ENGINE_ASSETS = {
    "assets/tellingengine/lang/en_us.json",
    "assets/tellingengine/lang/ru_ru.json",
    "assets/tellingengine/models/item/script_reloader.json",
    *{"assets/tellingengine/textures/gui/engine/dialog/" + name + ".png"
      for name in ("dialog_shadow", "dialog_name", "answer_top", "answer_mid", "answer_bottom",
                   "answer_top_selected", "answer_mid_selected", "answer_bottom_selected")},
    *{"assets/tellingengine/textures/gui/engine/chat_history/" + name + ".png"
      for name in ("panel", "background", "header", "footer", "entry", "avatar")},
    *{"assets/tellingengine/textures/gui/engine/quests/" + name + ".png"
      for name in ("bg", "button", "quest_task_line", "quests_current", "quests_completed", "quests_failed")},
}
ENGINE_MIXIN_CONFIG = "mixins.storytelling.json"
UPSTREAM_MIXIN_EXTRAS = "META-INF/jarjar/mixinextras-forge-0.5.0-beta.5.jar"
UPSTREAM_MIXIN_EXTRAS_SHA256 = "b4aaae766c2d13afd3054874dd88906636380c8aa286a43c304d7f2b6681b719"
ENGINE_OLD_MAP_MIXINS = {
    "minecraft.BlockEntityLegacyIdMixin", "minecraft.DataPackLegacyIdMixin",
    "minecraft.InfestedBlockMixin", "minecraft.WaterlilyBlockMixin",
}
ENGINE_MARKER = "META-INF/tellingengine-engine-only"
ENGINE_SERVICES = {"META-INF/services/javax.script.ScriptEngineFactory"}



def valid_name(name):
    parts = name.split("/")
    return not any(x in ("", ".", "..") for x in parts) and "\\" not in name and ":" not in parts[0]


def digest_file(archive, name):
    with archive.open(name) as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def load_approvals(path):
    if path is None:
        return {}
    with path.open(encoding="utf-8-sig", newline="") as stream:
        rows = csv.DictReader(stream)
        if tuple(rows.fieldnames or ()) != FIELDS:
            raise ValueError("Approval file must have exactly the path,sha256,evidence columns")
        approvals = {}
        for row in rows:
            name, sha, evidence = (row.get(k) or "" for k in FIELDS)
            if None in row or not valid_name(name) or not re.fullmatch(r"[a-f0-9]{64}", sha) or not evidence.strip() or name in approvals:
                raise ValueError(f"Invalid or duplicate approval on missing or malformed row {rows.line_num}")
            approvals[name] = sha, evidence
    return approvals


def classify(name):
    if name.lower().endswith(".jar"):
        return "nested-jar"
    pos = PurePosixPath(name).parts
    if len(pos) >= 2 and pos[0] in ("assets", "data"):
        return "/".join(pos[:3])
    return None


def audit(archive, approvals, include_project_code=False, engine_only=False):
    objects = [entry.filename for entry in archive.infolist() if not entry.is_dir()]
    if any(not valid_name(x) for x in objects) or len(set(objects)) != len(objects):
        raise ValueError("Archive contains unsafe or duplicate file names")
    names = set(objects)
    issues = []
    if "META-INF/mods.toml" not in names:
        issues.append("Forge manifest META-INF/mods.toml is missing")
    if any(n.endswith(".class") and n.startswith(BUNDLED_EXTERNAL) for n in names):
        issues.append("External HammerLib/HammerAnimations/GFBS classes appear at the root of the mod JAR")

    if engine_only:
        if ENGINE_MARKER not in names:
            issues.append("Engine-only profile marker is missing")
        assets = {n for n in names if n.startswith(("assets/", "data/"))}
        issues.extend(f"Unexpected engine-only resource: {n}" for n in sorted(assets - ENGINE_ASSETS))
        issues.extend(f"Missing engine-only resource: {n}" for n in sorted(ENGINE_ASSETS - assets))
        old_metadata = {n for n in names if n == "META-INF/coremods.json" or n.startswith("META-INF/coremods/")
                        or n.startswith("META-INF/services/") and n not in ENGINE_SERVICES}
        issues.extend(f"Unexpected engine-only startup metadata: {n}" for n in sorted(old_metadata))
        if ENGINE_MIXIN_CONFIG not in names:
            issues.append("Engine-only Mixin config is missing")
        else:
            config = json.loads(archive.read(ENGINE_MIXIN_CONFIG))
            sections = ("mixins", "client", "server")
            if not isinstance(config, dict) or any(
                not isinstance(config.get(key), list) or not all(isinstance(item, str) for item in config[key])
                for key in sections
            ):
                raise ValueError("Invalid engine-only Mixin config")
            active = {item for key in sections for item in config[key]}
            for mixin in sorted(ENGINE_OLD_MAP_MIXINS):
                if mixin in active:
                    issues.append(f"Unexpected engine-only Mixin: {mixin}")
                if PROJECT_CODE + "mixins/" + mixin.replace(".", "/") + ".class" in names:
                    issues.append(f"Unexpected engine-only Mixin class: {mixin}")

    declared = set()
    metadata = "META-INF/jarjar/metadata.json"
    if metadata in names:
        manifest = json.loads(archive.read(metadata))
        entries = manifest.get("jars") if isinstance(manifest, dict) else None
        if not isinstance(entries, list):
            raise ValueError("Invalid Jar-in-Jar metadata")
        for entry in entries:
            name = entry.get("path") if isinstance(entry, dict) else None
            if not isinstance(name, str) or not valid_name(name) or classify(name) != "nested-jar" or name in declared:
                raise ValueError("Invalid, duplicate or missing Jar-in-Jar path")
            declared.add(name)
    nested = {n for n in names if classify(n) == "nested-jar"}
    issues.extend(f"Undeclared embedded JAR: {n}" for n in sorted(nested - declared))
    issues.extend(f"Missing declared embedded JAR: {n}" for n in sorted(declared - nested))
    if UPSTREAM_MIXIN_EXTRAS in nested and digest_file(archive, UPSTREAM_MIXIN_EXTRAS) != UPSTREAM_MIXIN_EXTRAS_SHA256:
        issues.append("Embedded MixinExtras does not match the pinned upstream binary")
    if engine_only and include_project_code and UPSTREAM_MIXIN_EXTRAS not in nested:
        issues.append("Engine-only mod JAR is missing the pinned MixinExtras dependency")

    rows = []
    for name in sorted(names):
        category = classify(name)
        if include_project_code and name.startswith(PROJECT_CODE) and name.endswith(".class"):
            category = "project-class"
        if category is None:
            continue
        sha = digest_file(archive, name)
        approval = approvals.get(name)
        status = "approved" if approval and approval[0] == sha else "changed" if approval else "unreviewed"
        # Stale evidence is not permission for new bytes.
        rows.append((name, category, sha, status, approval[1] if status == "approved" else ""))
    if not any(row[1].startswith(("assets/", "data/")) for row in rows):
        issues.append("No asset or data entries found; check this is the intended release artifact")
    if include_project_code and not any(row[1] == "project-class" for row in rows):
        issues.append("No compiled project classes found; check this is the intended release artifact")
    audited = {row[0] for row in rows}
    issues.extend(f"Approval does not match an audited entry: {n}" for n in sorted(set(approvals) - audited))
    return rows, issues


def main(args=None):
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("jar", type=Path)
    cli.add_argument("--approvals", type=Path, help="Reviewed CSV with path,sha256,evidence")
    cli.add_argument("--include-project-code", action="store_true", help="Also inventory and verify compiled project classes")
    cli.add_argument("--engine-only", action="store_true", help="Require the engine-only marker and resource allowlist")
    cli.add_argument("--require-approved", action="store_true", help="Fail for unreviewed or modified entries")
    opt = cli.parse_args(args)
    try:
        with zipfile.ZipFile(opt.jar) as archive:
            rows, issues = audit(archive, load_approvals(opt.approvals), opt.include_project_code, opt.engine_only)
    except (OSError, ValueError, RuntimeError, zipfile.BadZipFile) as exc:
        cli.exit(2, f"{exc}\n")
    writer = csv.writer(sys.stdout, lineterminator="\n")
    writer.writerow(("path", "category", "sha256", "status", "evidence"))
    writer.writerows(rows)
    counts = Counter(row[3] for row in rows)
    print(f"Entries: {len(rows)}; approved: {counts['approved']}; unreviewed: {counts['unreviewed']}; changed: {counts['changed']}", file=sys.stderr)
    for issue in issues:
        print(issue, file=sys.stderr)
    return 1 if issues or (opt.require_approved and counts["approved"] != len(rows)) else 0


if __name__ == "__main__":
    sys.exit(main())
