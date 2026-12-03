import contextlib
import io
from pathlib import Path
import subprocess
import tempfile
import unittest

from audit_beta_source import inventory, load_approvals, main, snapshot


class AuditBetaSourceTest(unittest.TestCase):
    def test_inventory_distinguishes_rename_from_review_and_rejects_output(self):
        old = {"old.java": ("100644", "a" * 40)}
        paths = {
            "new.java": ("100644", "a" * 40),
            "dist/mod.jar": ("100644", "b" * 40),
            "gradle/wrapper/gradle-wrapper.jar": ("100644", "c" * 40),
            "alias": ("120000", "d" * 40),
            "world/saves/map.dat": ("100644", "e" * 40),
        }
        approvals = {
            "new.java": ("100644", "f" * 40, "Different bytes"),
            "dist/mod.jar": ("100644", "b" * 40, "Must still be excluded"),
            "gradle/wrapper/gradle-wrapper.jar": ("100644", "c" * 40, "Reviewed wrapper"),
            "no-longer-present": ("100644", "a" * 40, "Stale"),
        }
        rows, issues = inventory(paths, old, approvals)
        rows = {r[0]: r[3:6] for r in rows}
        self.assertEqual(rows["new.java"], ("same-blob", "changed", ""))
        self.assertEqual(rows["dist/mod.jar"], ("not-identical", "excluded", "local-or-distribution-output"))
        self.assertEqual(rows["gradle/wrapper/gradle-wrapper.jar"], ("not-identical", "approved", ""))
        self.assertEqual(rows["alias"][1:], ("excluded", "unsupported-mode"))
        self.assertEqual(rows["world/saves/map.dat"][1:], ("excluded", "local-or-distribution-output"))
        self.assertEqual(issues, ["Approval does not match a tracked path: no-longer-present"])

    def test_committed_tree_not_working_copy_and_strict_gate(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            def git(*args):
                subprocess.run(["git", "-C", tmp, *args], check=True, stdout=subprocess.DEVNULL,
                               stderr=subprocess.DEVNULL)

            git("init")
            file = root / "README.md"
            file.write_text("verified\n")
            git("add", "README.md")
            git("-c", "user.email=fixture@example.invalid", "-c", "user.name=Fixture",
                "commit", "-m", "committed fixture")
            file.write_text("dirty\n")
            (root / "untracked").touch()
            _, paths = snapshot(root, "HEAD")
            self.assertEqual(set(paths), {"README.md"})
            mode, oid = paths["README.md"]
            approvals = root / "approvals.csv"
            approvals.write_text(f"path,mode,blob_id,evidence\nREADME.md,{mode},{oid},Verified fixture\n")
            args = [tmp, "HEAD", "--baseline", "HEAD", "--require-approved"]
            with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(main(args), 1)
                self.assertEqual(main(args + ["--approvals", str(approvals)]), 0)

    def test_missing_evidence_and_duplicate_entries(self):
        with tempfile.TemporaryDirectory() as tmp:
            approvals = Path(tmp) / "approvals.csv"
            headers = "path,mode,blob_id,evidence\n"
            valid = f"doc.md,100644,{'a' * 40},Confirmed\n"
            for content in (valid + valid, valid.replace("Confirmed", "")):
                approvals.write_text(headers + content)
                with self.assertRaises(ValueError):
                    load_approvals(approvals)
