import csv
from pathlib import Path
import subprocess
import tarfile
import tempfile
import unittest

from audit_beta_source import FIELDS, snapshot
from export_reviewed_beta_source import reviewed_entries, write_snapshot


class ReviewedSourceExportTest(unittest.TestCase):
    def test_exact_reviewed_commit_without_history_or_unreviewed_files(self):
        with tempfile.TemporaryDirectory() as root:
            repo = Path(root) / "repo"
            repo.mkdir()

            def git(*args):
                subprocess.run(["git", "-C", str(repo), *args], check=True, capture_output=True)

            git("init")
            script = repo / "gradlew"
            script.write_bytes(b"approved blob\n")
            script.chmod(0o755)
            (repo / "unreviewed").write_bytes(b"must not ship")
            git("add", ".")
            git("-c", "user.name=Test", "-c", "user.email=test@example.invalid", "commit", "-m", "fixture")
            commit, paths = snapshot(repo, "HEAD")
            script.write_bytes(b"dirty worktree")
            approvals = Path(root) / "review.csv"
            with approvals.open("w", newline="") as stream:
                writer = csv.writer(stream)
                writer.writerow(FIELDS)
                writer.writerow(("gradlew", *paths["gradlew"], "test fixture"))
            output = Path(root) / "public.tar"
            self.assertEqual(write_snapshot(repo, "HEAD", approvals, output), (commit, 1))
            self.assertRaises(FileExistsError, write_snapshot, repo, "HEAD", approvals, output)
            with tarfile.open(output) as archive:
                self.assertEqual(archive.getnames(), ["gradlew"])
                self.assertEqual(archive.getmember("gradlew").mode, 0o755)
                self.assertEqual(archive.extractfile("gradlew").read(), b"approved blob\n")

    def test_rejects_empty_stale_and_unsafe_approvals(self):
        row = ("100644", "1" * 40, "fixture")
        with self.assertRaisesRegex(ValueError, "No explicitly reviewed"):
            reviewed_entries({}, {})
        with self.assertRaisesRegex(ValueError, "does not match"):
            reviewed_entries({"a": ("100755", row[1])}, {"a": row})
        for path in ("../bad", "dist/a", "other.jar", ".GIT/config", "folder./x"):
            with self.subTest(path=path), self.assertRaisesRegex(ValueError, "path"):
                reviewed_entries({path: row[:2]}, {path: row})

    def test_rejects_case_collisions(self):
        row = ("100644", "1" * 40, "fixture")
        for paths in (["Readme", "README"], ["Readme", "README/child"]):
            with self.subTest(paths=paths), self.assertRaisesRegex(ValueError, "collision"):
                reviewed_entries({path: row[:2] for path in paths}, dict.fromkeys(paths, row))
