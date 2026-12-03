"""Write a local tar snapshot of explicitly reviewed Git blobs, without Git history."""
import argparse
import io
from pathlib import Path
import subprocess
import sys
import tarfile

from audit_beta_source import exclusion, load_approvals, snapshot


def reviewed_entries(paths, approvals):
    if not approvals:
        raise ValueError("No explicitly reviewed files")
    files = set()
    spellings = {}
    for path, (mode, oid, _) in sorted(approvals.items()):
        if exclusion(path, mode):
            raise ValueError(f"Forbidden path: {path}")
        parts = path.split("/")
        if any(part.casefold() == ".git" or part.endswith((".", " ")) for part in parts):
            raise ValueError(f"Unsafe export path: {path}")
        for i in range(1, len(parts) + 1):
            prefix = "/".join(parts[:i])
            if spellings.setdefault(prefix.casefold(), prefix) != prefix:
                raise ValueError(f"Case-insensitive path collision: {path}")
        files.add(path)
        if paths.get(path) != (mode, oid):
            raise ValueError(f"Approval does not match the candidate blob and mode: {path}")
    for path in files:
        parent = path.rpartition("/")[0]
        while parent:
            if parent in files:
                raise ValueError(f"File/directory collision: {path}")
            parent = parent.rpartition("/")[0]
    return sorted(approvals.items())


def write_snapshot(repo, ref, approval_csv, output):
    commit, paths = snapshot(repo, ref)
    selected = reviewed_entries(paths, load_approvals(approval_csv))
    # Exclusive creation prevents overwriting an earlier snapshot and symlink following.
    stream = output.open("xb")
    try:
        with stream, tarfile.open(fileobj=stream, mode="w") as archive:
            for path, (mode, oid, _) in selected:
                # Do not use the working tree or Git export attributes/filters.
                blob = subprocess.check_output(["git", "-C", str(repo), "cat-file", "blob", oid])
                item = tarfile.TarInfo(path)
                item.mode = int(mode, 8) & 0o777
                item.size = len(blob)
                archive.addfile(item, io.BytesIO(blob))
    except BaseException:
        output.unlink()
        raise
    return commit, len(selected)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("repo", type=Path)
    cli.add_argument("ref")
    cli.add_argument("approvals", type=Path)
    cli.add_argument("output", type=Path, help="Local output tar; must not exist")
    opt = cli.parse_args()
    try:
        commit, count = write_snapshot(opt.repo, opt.ref, opt.approvals, opt.output)
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        cli.exit(2, f"{exc}\n")
    print(f"Exported {count} reviewed files from {commit}; not a release approval", file=sys.stderr)


if __name__ == "__main__":
    main()
