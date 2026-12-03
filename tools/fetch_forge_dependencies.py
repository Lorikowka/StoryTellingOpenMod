"""Populate the local Forge dependency directory from pinned upstream downloads."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import sys
import tempfile
from urllib.parse import urlparse
from urllib.request import HTTPRedirectHandler, Request, build_opener


ROOT = Path(__file__).resolve().parents[1]
DEFAULT_DIR = ROOT / ".gradle" / "tellingengine-mod-dependencies"
ALLOWED_HOSTS = {"cdn.modrinth.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"}


def safe_url(url):
    parsed = urlparse(url)
    return (parsed.scheme == "https" and parsed.hostname in ALLOWED_HOSTS
            and not parsed.username and not parsed.password)


class UpstreamRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not safe_url(newurl):
            raise ValueError(f"Unexpected download host for {urlparse(req.full_url).hostname}")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


OPENER = build_opener(UpstreamRedirect)


def dependencies(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    seen = set()
    for entry in data:
        name, digest, url = (entry[key] for key in ("file", "sha256", "url"))
        if (not re.fullmatch(r"[a-zA-Z0-9._-]+\.jar", name) or name in seen
                or not re.fullmatch(r"[a-f0-9]{64}", digest) or not safe_url(url)):
            raise ValueError(f"Invalid lock entry: {name}")
        seen.add(name)
        yield name, digest, url


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def populate(destination, entries, local=None):
    destination.mkdir(parents=True, exist_ok=True)
    for name, digest, url in entries:
        target = destination / name
        if target.is_file() and not target.is_symlink() and sha256(target) == digest:
            print(f"Verified cached {name}")
            continue
        temp_path = None
        try:
            with tempfile.NamedTemporaryFile(dir=destination, prefix=".download-", delete=False) as temp:
                temp_path = Path(temp.name)
                if local is not None:
                    stream = (local / name).open("rb")
                else:
                    request = Request(url, headers={"User-Agent": "TellingEngine-build-dependencies"})
                    stream = OPENER.open(request, timeout=30)
                with stream:
                    if local is None and not safe_url(stream.geturl()):
                        raise ValueError(f"Unexpected download host for {name}")
                    shutil.copyfileobj(stream, temp)
            if sha256(temp_path) != digest:
                raise ValueError(f"SHA-256 mismatch for {name}; kept existing files unchanged")
            temp_path.replace(target)
            print(f"Installed verified {name}")
        finally:
            if temp_path is not None:
                temp_path.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--destination", type=Path, default=DEFAULT_DIR)
    parser.add_argument("--from-directory", type=Path, help="Verify and copy official JARs already downloaded")
    args = parser.parse_args()
    try:
        populate(args.destination, dependencies(ROOT / "forge-dependencies.json"), args.from_directory)
    except (OSError, ValueError, TypeError, KeyError) as err:
        print(f"Could not prepare the Forge dependencies: {err}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
