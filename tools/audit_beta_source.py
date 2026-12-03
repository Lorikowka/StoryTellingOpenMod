"""Inventory an exact Git source snapshot before copying it into the public beta repo."""
import argparse
import csv
from pathlib import Path, PurePosixPath
import re
import subprocess
import sys


FIELDS = ("path", "mode", "blob_id", "evidence")
# These are not distributable inputs of this mod. The Gradle wrapper is the one
# expected repository JAR; dependency archives need separate redistribution review.
FORBIDDEN_DIRS = {"dist", "build", "run", "saves", "logs", "crash-reports", ".gradle", ".idea"}
ALLOWED_MODES = {"100644", "100755"}
ARCHIVES = {".jar", ".zip", ".7z", ".rar", ".bundle", ".mcworld", ".mca", ".class"}
WRAPPER = "gradle/wrapper/gradle-wrapper.jar"


def snapshot(repo, ref):
    command = ["git", "-C", str(repo)]
    commit = subprocess.check_output(command + ["rev-parse", "--verify", "--end-of-options", ref + "^{commit}"],
                                     text=True).strip()
    raw = subprocess.check_output(command + ["ls-tree", "-r", "-z", "--full-tree", commit])
    paths = {}
    for entry in raw.split(b"\0"):
        if not entry:
            continue
        metadata, name = entry.split(b"\t", 1)
        mode, _, oid = metadata.decode("ascii").split()
        paths[name.decode("utf-8")] = mode, oid
    return commit, paths


def load_approvals(path):
    if path is None:
        return {}
    with path.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if tuple(reader.fieldnames or ()) != FIELDS:
            raise ValueError(f"Expected CSV columns: {','.join(FIELDS)}")
        rows = {}
        for row in reader:
            name, mode, oid, evidence = (row.get(field) or "" for field in FIELDS)
            if (None in row or not name or name in rows or mode not in ALLOWED_MODES
                    or not re.fullmatch(r"[a-f0-9]{40}|[a-f0-9]{64}", oid) or not evidence.strip()):
                raise ValueError(f"Invalid approval at line {reader.line_num}")
            rows[name] = (mode, oid, evidence.strip())
        return rows


def exclusion(name, mode):
    parts = name.split("/")
    if any(part in ("", ".", "..") or "\\" in part or ":" in part for part in parts) or any(
        ord(char) < 32 or ord(char) == 127 for char in name
    ):
        return "unsafe-path"
    if mode not in ALLOWED_MODES:
        return "unsupported-mode"
    if any(part.lower() in FORBIDDEN_DIRS for part in parts[:-1]):
        return "local-or-distribution-output"
    if PurePosixPath(name).suffix.lower() in ARCHIVES and name != WRAPPER:
        return "archive-or-game-binary"
    return ""


def inventory(paths, baseline, approvals):
    baseline_blobs = {oid for mode, oid in baseline.values() if mode in ALLOWED_MODES}
    rows = []
    issues = [f"Approval does not match a tracked path: {name}" for name in sorted(approvals.keys() - paths.keys())]
    for name, (mode, oid) in sorted(paths.items()):
        reason = exclusion(name, mode)
        inherited = ("same-path" if baseline.get(name) == (mode, oid) else
                     "same-blob" if oid in baseline_blobs else "not-identical")
        approval = approvals.get(name)
        status = ("excluded" if reason else "approved" if approval and approval[:2] == (mode, oid)
                  else "changed" if approval else "unreviewed")
        rows.append((name, mode, oid, inherited, status, reason, approval[2] if status == "approved" else ""))
    return rows, issues


def main(args=None):
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("repo", type=Path)
    cli.add_argument("ref", help="Exact candidate Git ref or commit (untracked files excluded)")
    cli.add_argument("--baseline", required=True, help="Older Git ref to compare by path and by blob")
    cli.add_argument("--approvals", type=Path)
    cli.add_argument("--require-approved", action="store_true", help="Reject every excluded or unapproved path")
    opt = cli.parse_args(args)
    try:
        commit, paths = snapshot(opt.repo, opt.ref)
        baseline, old = snapshot(opt.repo, opt.baseline)
        rows, issues = inventory(paths, old, load_approvals(opt.approvals))
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        cli.exit(2, f"{exc}\n")
    writer = csv.writer(sys.stdout, lineterminator="\n")
    writer.writerow(("path", "mode", "blob_id", "baseline", "status", "reason", "evidence"))
    writer.writerows(rows)
    unknown = sum(row[4] != "approved" for row in rows)
    print(f"Snapshot {commit}; baseline {baseline}; files: {len(rows)}; not approved: {unknown}", file=sys.stderr)
    for issue in issues:
        print(issue, file=sys.stderr)
    return int(bool(issues) or opt.require_approved and (bool(unknown) or not rows))


if __name__ == "__main__":
    sys.exit(main())
