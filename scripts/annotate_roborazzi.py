#!/usr/bin/env python3
"""Emit a check-run annotation per Roborazzi PNG (name, dimensions,
byte size, SHA-256) so reviewers without artifact access can still
verify what rendered. Standard library only. Usage:
annotate_roborazzi.py [roborazzi-output-dir]
Fails when the directory holds zero PNGs.
"""
import hashlib
import struct
import sys
from pathlib import Path

DEFAULT_DIR = "app/build/outputs/roborazzi"


def png_dimensions(path: Path):
    with open(path, "rb") as handle:
        header = handle.read(26)
    if len(header) < 26 or header[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    width, height = struct.unpack(">II", header[16:24])
    return width, height


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def escape(message: str) -> str:
    return message.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else DEFAULT_DIR)
    files = sorted(root.glob("*.png")) if root.is_dir() else []
    if not files:
        print(f"ERROR: no Roborazzi PNGs under {root}")
        return 1
    for path in files:
        dims = png_dimensions(path)
        size = path.stat().st_size
        dim_text = f"{dims[0]}x{dims[1]}" if dims else "unknown-dims"
        line = f"{path.name} {dim_text} {size}B sha256={sha256(path)}"
        print(f"::notice file={path}::{escape(line)}")
    print(f"screenshots: {len(files)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
