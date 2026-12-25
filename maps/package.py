#!/usr/bin/env python3
"""يضغط ملفات الحزمة ويكتب manifest.json الذي يقرأه اللانشر."""
import hashlib
import json
import sys
import zipfile
from pathlib import Path

FILES = ("map.mbtiles", "routing.tar", "search.db")


def main(pack, out, version):
    pack, out = Path(pack), Path(out)
    for name in FILES:
        if not (pack / name).is_file() or (pack / name).stat().st_size == 0:
            sys.exit(f"ملف ناقص: {name}")
    size = sum((pack / n).stat().st_size for n in FILES)
    (pack / "pack.json").write_text(json.dumps({"format": 1, "version": version, "size": size}))
    archive = out / f"iraq-maps-{version}.zip"
    with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for name in ("pack.json", *FILES):
            z.write(pack / name, name)
    digest = hashlib.sha256()
    with archive.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            digest.update(chunk)
    manifest = {"format": 1, "version": version, "file": archive.name, "size": archive.stat().st_size,
                "unpacked": size, "sha256": digest.hexdigest()}
    (out / "manifest.json").write_text(json.dumps(manifest, indent=2))
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main(*sys.argv[1:4])
