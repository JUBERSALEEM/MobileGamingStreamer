#!/usr/bin/env python3
"""Inspect 64-bit packaged ELF PT_LOAD alignment; does not build or execute code.

Pair this with `zipalign -c -P 16 4 APK` and a 16 KB Android device test.
An ELF pass alone is not runtime/Play certification. No native entries is
reported explicitly, not inferred from a dependency's version number.
"""
import hashlib
import struct
import sys
import zipfile

PAGE = 16384


def elf_load_errors(data):
    if len(data) < 64 or data[:4] != b"\x7fELF" or data[4:6] != b"\x02\x01":
        return ["expected a complete little-endian ELF64 header"]
    phoff = struct.unpack_from("<Q", data, 32)[0]
    phentsize, phnum = struct.unpack_from("<HH", data, 54)
    if phentsize < 56 or phnum == 0 or phoff + phentsize * phnum > len(data):
        return ["invalid/truncated ELF program header table"]
    errors = []
    loads = 0
    for index in range(phnum):
        offset = phoff + index * phentsize
        kind = struct.unpack_from("<I", data, offset)[0]
        if kind != 1:  # PT_LOAD
            continue
        loads += 1
        file_offset, vaddr = struct.unpack_from("<QQ", data, offset + 8)
        align = struct.unpack_from("<Q", data, offset + 48)[0]
        if align < PAGE or align & (align - 1):
            errors.append(f"PT_LOAD[{index}] p_align={align}, expected a power of two >= {PAGE}")
        if file_offset % PAGE != vaddr % PAGE:
            errors.append(f"PT_LOAD[{index}] file/virtual offsets not congruent modulo {PAGE}")
    if not loads:
        errors.append("no PT_LOAD segments")
    return errors


def inspect_apk(path):
    checked = []
    errors = []
    with zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            parts = info.filename.split("/")
            if len(parts) != 3 or parts[0] != "lib" or not parts[2].endswith(".so"):
                continue
            if parts[1] not in ("arm64-v8a", "x86_64"):
                continue
            checked.append(info.filename)
            errors.extend(f"{info.filename}: {error}" for error in elf_load_errors(archive.read(info)))
    return checked, errors


def native_inventory(path):
    """Hash every packaged native binary, including ABIs outside the ELF64 gate."""
    inventory = []
    with zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            parts = info.filename.split("/")
            if len(parts) == 3 and parts[0] == "lib" and parts[2].endswith(".so"):
                data = archive.read(info)
                inventory.append({"path": info.filename, "abi": parts[1],
                    "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(),
                    "elf64_alignment_checked": parts[1] in ("arm64-v8a", "x86_64")})
    return sorted(inventory, key=lambda item: item["path"])


def main():
    if len(sys.argv) != 2:
        print("usage: verify_native_pages.py APK", file=sys.stderr)
        return 2
    checked, errors = inspect_apk(sys.argv[1])
    print(f"ELF 16 KB alignment: inspected {len(checked)} packaged 64-bit libraries")
    for name in checked:
        print(f"  inspected: {name}")
    for error in errors:
        print(f"ERROR: {error}", file=sys.stderr)
    return int(bool(errors))


if __name__ == "__main__":
    sys.exit(main())
