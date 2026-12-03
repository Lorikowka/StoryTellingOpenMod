import contextlib
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest

from fetch_forge_dependencies import dependencies, populate, safe_url


class ForgeDependencyPreparationTest(unittest.TestCase):
    def test_only_verified_bytes_replace_the_target(self):
        with tempfile.TemporaryDirectory() as path:
            root = Path(path)
            source, dest = root / "source", root / "dest"
            source.mkdir()
            dest.mkdir()
            (source / "dependency.jar").write_bytes(b"bad")
            target = dest / "dependency.jar"
            target.write_bytes(b"existing")
            digest = hashlib.sha256(b"official").hexdigest()
            entries = [("dependency.jar", digest, "https://cdn.modrinth.com/fixture")]
            with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
                populate(dest, entries, source)
            self.assertEqual(list(dest.iterdir()), [target])
            self.assertEqual(target.read_bytes(), b"existing")
            (source / "dependency.jar").write_bytes(b"official")
            with contextlib.redirect_stdout(io.StringIO()):
                populate(dest, entries, source)
                populate(dest, entries, root / "offline-source-unavailable")
            self.assertEqual(target.read_bytes(), b"official")

    def test_invalid_filenames_and_hosts_are_rejected(self):
        self.assertFalse(safe_url("http://github.com/test"))
        self.assertFalse(safe_url("https://github.com.example.net/test"))
        self.assertFalse(safe_url("https://example.net@github.com/test"))
        with tempfile.TemporaryDirectory() as path:
            lock = Path(path) / "lock.json"
            lock.write_text(json.dumps([{"file": "../escape.jar", "url": "https://github.com/test",
                                         "sha256": "a" * 64}]))
            with self.assertRaisesRegex(ValueError, "Invalid lock entry"):
                list(dependencies(lock))
