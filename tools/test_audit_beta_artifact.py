import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
import warnings
from unittest.mock import patch
import zipfile
from contextlib import redirect_stdout, redirect_stderr

from audit_beta_artifact import (
    ENGINE_ASSETS, ENGINE_MARKER, ENGINE_MIXIN_CONFIG, UPSTREAM_MIXIN_EXTRAS, audit, load_approvals, main,
)


ASSET = "assets/example/textures/a.png"
NESTED = "META-INF/jarjar/example.jar"
SHA = hashlib.sha256(b"asset").hexdigest()


def make_jar(path, entries):
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("META-INF/mods.toml", "fixture")
        for name, body in entries:
            archive.writestr(name, body)


class AuditBetaArtifactTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.jar = self.root / "example.jar"

    def test_inventory_and_hash_pinned_approval(self):
        make_jar(self.jar, [(ASSET, b"asset"), ("data/example/tags/test.json", "{}")])
        with zipfile.ZipFile(self.jar) as archive:
            rows, issues = audit(archive, {ASSET: (SHA, "Owner inventory row 1")})
            self.assertEqual(issues, [])
            self.assertEqual(rows[0], (ASSET, "assets/example/textures", SHA, "approved", "Owner inventory row 1"))
            self.assertEqual(rows[1][3], "unreviewed")
            rows, _ = audit(archive, {ASSET: ("0" * 64, "Old bytes only")})
            self.assertEqual(rows[0][3:], ("changed", ""))

    def test_gate_requires_all_audited_entries(self):
        make_jar(self.jar, [(ASSET, b"asset")])
        approvals = self.root / "approvals.csv"
        approvals.write_text(f"path,sha256,evidence\n{ASSET},{SHA},Verified fixture\n", encoding="utf-8")
        with redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
            self.assertEqual(main([str(self.jar)]), 0)
            self.assertEqual(main([str(self.jar), "--require-approved"]), 1)
            self.assertEqual(main([str(self.jar), "--require-approved", "--approvals", str(approvals)]), 0)

    def test_compiled_project_code_can_be_made_part_of_release_gate(self):
        class_name = "com/storyteam/storytelling/Example$Inner.class"
        class_digest = hashlib.sha256(b"class").hexdigest()
        make_jar(self.jar, [(ASSET, b"asset"), (class_name, b"class")])
        approvals = self.root / "approvals.csv"
        approvals.write_text(f"path,sha256,evidence\n{ASSET},{SHA},Verified fixture\n", encoding="utf-8")
        args = [str(self.jar), "--require-approved", "--approvals", str(approvals)]
        with redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
            self.assertEqual(main(args), 0)
            self.assertEqual(main(args + ["--include-project-code"]), 1)
            with approvals.open("a", encoding="utf-8") as stream:
                stream.write(f"{class_name},{class_digest},Verified compiled fixture\n")
            self.assertEqual(main(args + ["--include-project-code"]), 0)

    def test_engine_profile_checks_resources_marker_and_legacy_startup_metadata(self):
        valid = [(ENGINE_MIXIN_CONFIG, '{"mixins":[],"client":[],"server":[]}')]
        valid += [(name, b"fixture") for name in sorted(ENGINE_ASSETS)]
        make_jar(self.jar, valid + [(ENGINE_MARKER, b"")])
        with zipfile.ZipFile(self.jar) as archive:
            _, issues = audit(archive, {}, engine_only=True)
            self.assertEqual(issues, [])
        make_jar(self.jar, valid[:-1] + [(ASSET, b"legacy"), ("META-INF/coremods/auto_names.js", b"legacy"),
                                         ("META-INF/services/io.grpc.ServerProvider", b"legacy")])
        with zipfile.ZipFile(self.jar) as archive:
            _, issues = audit(archive, {}, engine_only=True)
            self.assertIn("Engine-only profile marker is missing", issues)
            self.assertIn(f"Unexpected engine-only resource: {ASSET}", issues)
            self.assertIn("Unexpected engine-only startup metadata: META-INF/coremods/auto_names.js", issues)
            self.assertIn("Unexpected engine-only startup metadata: META-INF/services/io.grpc.ServerProvider", issues)
            self.assertTrue(any(i.startswith("Missing engine-only resource:") for i in issues))

    def test_engine_history_allows_only_the_shipped_sprites(self):
        folder = "assets/tellingengine/textures/gui/engine/chat_history/"
        entries = [(name, b"fixture") for name in ENGINE_ASSETS]
        entries += [(ENGINE_MARKER, b""), (ENGINE_MIXIN_CONFIG, '{"mixins":[],"client":[],"server":[]}')]
        history = ("panel.png", "background.png", "header.png", "footer.png", "entry.png", "avatar.png")
        self.assertEqual({name for name in ENGINE_ASSETS if name.startswith(folder)},
                         {folder + name for name in history})
        make_jar(self.jar, entries + [(folder + "unexpected.png", b"legacy")])
        with zipfile.ZipFile(self.jar) as archive:
            _, issues = audit(archive, {}, engine_only=True)
            self.assertEqual(issues, [f"Unexpected engine-only resource: {folder}unexpected.png"])

    def test_engine_profile_rejects_legacy_mixins_and_inactive_class_copies(self):
        old = "minecraft.InfestedBlockMixin"
        legacy_class = "com/storyteam/storytelling/mixins/" + old.replace(".", "/") + ".class"
        entries = [(name, b"fixture") for name in ENGINE_ASSETS] + [(ENGINE_MARKER, b"")]
        for active in (True, False):
            config = json.dumps({"mixins": [old] if active else [], "client": [], "server": []})
            make_jar(self.jar, entries + [(ENGINE_MIXIN_CONFIG, config), (legacy_class, b"legacy")])
            with zipfile.ZipFile(self.jar) as archive:
                _, issues = audit(archive, {}, engine_only=True)
                self.assertIn(f"Unexpected engine-only Mixin class: {old}", issues)
                self.assertEqual(f"Unexpected engine-only Mixin: {old}" in issues, active)

    def test_jarjar_matches_archive(self):
        metadata = ("META-INF/jarjar/metadata.json", json.dumps({"jars": [{"path": NESTED}]}))
        make_jar(self.jar, [(ASSET, b"asset"), metadata, (NESTED, b"nested")])
        with zipfile.ZipFile(self.jar) as archive:
            rows, issues = audit(archive, {})
            self.assertEqual(issues, [])
            self.assertEqual(rows[0][1], "nested-jar")
        make_jar(self.jar, [(ASSET, b"asset"), metadata, ("META-INF/jars/extra.jar", b"extra")])
        with zipfile.ZipFile(self.jar) as archive:
            _, issues = audit(archive, {})
            self.assertEqual(len(issues), 2)
            self.assertIn(f"Missing declared embedded JAR: {NESTED}", issues)

    def test_mixinextras_hash_is_checked_independently_of_metadata_and_approvals(self):
        manifest = {"jars": [{"path": UPSTREAM_MIXIN_EXTRAS}]}
        make_jar(self.jar, [(ASSET, b"asset"), ("META-INF/jarjar/metadata.json", json.dumps(manifest)),
                            (UPSTREAM_MIXIN_EXTRAS, b"different archive")])
        with zipfile.ZipFile(self.jar) as archive:
            _, issues = audit(archive, {})
            self.assertIn("Embedded MixinExtras does not match the pinned upstream binary", issues)
            fixture_hash = hashlib.sha256(b"different archive").hexdigest()
            with patch("audit_beta_artifact.UPSTREAM_MIXIN_EXTRAS_SHA256", fixture_hash):
                _, issues = audit(archive, {})
                self.assertEqual(issues, [])

    def test_duplicate_untrusted_paths_fail(self):
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", UserWarning)
            make_jar(self.jar, [(ASSET, b"asset"), (ASSET, b"shadow")])
        with zipfile.ZipFile(self.jar) as archive, self.assertRaises(ValueError):
            audit(archive, {})

    def test_empty_approval_evidence_fails(self):
        p = self.root / "approvals.csv"
        p.write_text(f"path,sha256,evidence\n{ASSET},{SHA},\n", encoding="utf-8")
        with self.assertRaises(ValueError):
            load_approvals(p)


if __name__ == "__main__":
    unittest.main()
