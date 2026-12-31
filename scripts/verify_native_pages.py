#!/usr/bin/env python3
"""Inspect packaged ELF PT_LOAD, GNU_RELRO, ZIP alignment and ABI metadata.

Static artifact inspection only; does NOT build, sign or execute an app.
Distinguish four separate requirements (Android 16 KB page-size guidance):
  1. ELF PT_LOAD p_align >= 16384 and file/vaddr congruence (64-bit libs).
  2. GNU_RELRO 16 KB page-boundary compliance (even when PT_LOAD is aligned).
  3. ZIP alignment of uncompressed .so entries (zipalign -c -P 16 4)
     and correct ELF class/machine for the declared lib/<abi>/ directory.
  4. Runtime loading on a real 16 KB page-size Android device/emulator
     (NEVER verified by this script; always reported as NOT_VERIFIED).

Pair this with `zipalign -c -P 16 4 APK`, `bundletool dump config --bundle=AAB`
(PAGE_ALIGNMENT_16K) and a 16 KB Android device/emulator run.
No native entries is reported explicitly, not inferred from a dependency version.
"""
import hashlib
import json
import struct
import sys
import zipfile

PAGE = 16384
PT_LOAD = 1
PT_DYNAMIC = 2
PT_NOTE = 4
PT_GNU_RELRO = 0x6474E552
DT_NULL = 0
DT_NEEDED = 1
DT_STRTAB = 5
DT_STRSZ = 10
DT_SONAME = 14
NT_GNU_BUILD_ID = 3
MAX_DYNAMIC = 4096
MAX_STRINGS = 1024
MAX_NOTES = 256

# (ELF class, e_machine) expected for each declared lib/<abi>/ directory.
ABI_ELF = {
    "armeabi-v7a": (1, 40),
    "arm64-v8a": (2, 183),
    "x86": (1, 3),
    "x86_64": (2, 62),
    "riscv64": (2, 243),
}
MACHINE_NAMES = {3: "EM_386", 40: "EM_ARM", 62: "EM_X86_64", 183: "EM_AARCH64", 243: "EM_RISCV"}
ELF64_ABIS = ("arm64-v8a", "x86_64")


def _header(data):
    """Return (elf_class, endian, machine, phoff, phentsize, phnum) or None."""
    if len(data) < 20 or data[:4] != b"\x7fELF":
        return None
    elf_class, endian = data[4], data[5]
    if elf_class not in (1, 2) or endian not in (1, 2):
        return None
    prefix = "<" if endian == 1 else ">"
    machine = struct.unpack_from(prefix + "H", data, 18)[0]
    if elf_class == 2:
        if len(data) < 64:
            return None
        phoff = struct.unpack_from(prefix + "Q", data, 32)[0]
        phentsize, phnum = struct.unpack_from(prefix + "HH", data, 54)
        minimum = 56
    else:
        if len(data) < 52:
            return None
        phoff = struct.unpack_from(prefix + "I", data, 28)[0]
        phentsize, phnum = struct.unpack_from(prefix + "HH", data, 42)
        minimum = 32
    if phentsize < minimum or phnum == 0 or phoff + phentsize * phnum > len(data):
        return None
    return elf_class, endian, machine, phoff, phentsize, phnum, prefix


def _program_headers(data, header):
    _cls, _endian, _machine, phoff, phentsize, phnum, prefix = header
    entries = []
    for index in range(phnum):
        offset = phoff + index * phentsize
        kind = struct.unpack_from(prefix + "I", data, offset)[0]
        if header[0] == 2:
            fields = struct.unpack_from(prefix + "IIQQQQQQ", data, offset)
            # type, flags, offset, vaddr, paddr, filesz, memsz, align
            entry = {"type": fields[0], "offset": fields[2], "vaddr": fields[3],
                     "paddr": fields[4], "filesz": fields[5], "memsz": fields[6],
                     "align": fields[7]}
        else:
            fields = struct.unpack_from(prefix + "IIIIIIII", data, offset)
            # type, offset, vaddr, paddr, filesz, memsz, flags, align
            entry = {"type": fields[0], "offset": fields[1], "vaddr": fields[2],
                     "paddr": fields[3], "filesz": fields[4], "memsz": fields[5],
                     "align": fields[7]}
        entries.append(entry)
    return entries


def _vaddr_to_offset(headers, vaddr):
    for entry in headers:
        if entry["type"] == PT_LOAD and entry["vaddr"] <= vaddr < entry["vaddr"] + entry["filesz"]:
            return entry["offset"] + (vaddr - entry["vaddr"])
    return None


def _string(data, table, offset, prefix):
    if offset < 0 or offset >= len(table):
        return None
    end = table.find(b"\x00", offset)
    raw = table[offset:] if end < 0 else table[offset:end]
    try:
        return raw.decode("utf-8", "replace")
    except Exception:
        return None


def elf_load_errors(data):
    """Existing ELF64 little-endian PT_LOAD gate, unchanged for backwards compatibility."""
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
        if kind != PT_LOAD:  # PT_LOAD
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


def elf_relro_errors(data):
    """GNU_RELRO 16 KB compliance per developer.android.com/guide/practices/page-sizes.

    Compliant if: no GNU_RELRO, or (VirtAddr+MemSiz)%0x4000==0, or GNU_RELRO
    occupies the entire remainder of its containing writable PT_LOAD.
    """
    header = _header(data)
    if header is None:
        return ["expected a complete ELF header with valid program headers"]
    headers = _program_headers(data, header)
    relros = [h for h in headers if h["type"] == PT_GNU_RELRO]
    if not relros:
        return []
    loads = [h for h in headers if h["type"] == PT_LOAD]
    errors = []
    for relro in relros:
        end = relro["vaddr"] + relro["memsz"]
        if end % PAGE == 0:
            continue
        containing = [h for h in loads
                      if h["vaddr"] <= relro["vaddr"] and end <= h["vaddr"] + h["memsz"]]
        if containing and any(h["vaddr"] + h["memsz"] == end for h in containing):
            continue
        errors.append(
            "GNU_RELRO end 0x%x is not 16 KB aligned and writable LOAD data follows it"
            % end
        )
    return errors


def elf_metadata(data):
    """Best-effort static ELF metadata; never raises and never leaks raw content."""
    result = {"elf_class": None, "endian": None, "machine": None,
              "load_alignments": [], "soname": None, "build_id": None, "needed": [],
              "parse_errors": []}
    header = _header(data)
    if header is None:
        result["parse_errors"].append("invalid or truncated ELF header/program table")
        return result
    elf_class, endian, machine, _phoff, _phentsize, _phnum, prefix = header
    result["elf_class"] = "ELF64" if elf_class == 2 else "ELF32"
    result["endian"] = "little" if endian == 1 else "big"
    result["machine"] = MACHINE_NAMES.get(machine, f"EM_{machine}")
    headers = _program_headers(data, header)
    result["load_alignments"] = [h["align"] for h in headers if h["type"] == PT_LOAD]

    # PT_NOTE -> NT_GNU_BUILD_ID ("GNU", type 3)
    for note in headers:
        if note["type"] != PT_NOTE:
            continue
        pos, stop = note["offset"], note["offset"] + note["filesz"]
        if stop > len(data):
            continue
        seen = 0
        while pos + 12 <= stop and seen < MAX_NOTES:
            namesz, descsz, ntype = struct.unpack_from(prefix + "III", data, pos)
            pos += 12
            name = data[pos:pos + namesz]
            pos += (namesz + 3) & ~3
            desc = data[pos:pos + descsz]
            pos += (descsz + 3) & ~3
            seen += 1
            if name.rstrip(b"\x00") == b"GNU" and ntype == NT_GNU_BUILD_ID and desc:
                result["build_id"] = desc.hex()
                break

    # PT_DYNAMIC -> DT_SONAME / DT_NEEDED via DT_STRTAB/DT_STRSZ
    for dynamic in headers:
        if dynamic["type"] != PT_DYNAMIC:
            continue
        entries, strtab, strsz, soname_off, needed_offs = [], None, 0, None, []
        pos, stop = dynamic["offset"], dynamic["offset"] + dynamic["filesz"]
        if stop > len(data):
            continue
        step = 16 if elf_class == 2 else 8
        fmt = prefix + ("qQ" if elf_class == 2 else "iI")
        count = min((stop - pos) // step, MAX_DYNAMIC)
        for index in range(count):
            tag, val = struct.unpack_from(fmt, data, pos + index * step)
            if tag == DT_NULL:
                break
            entries.append((tag, val))
        for tag, val in entries:
            if tag == DT_STRTAB:
                strtab = val
            elif tag == DT_STRSZ:
                strsz = val
            elif tag == DT_SONAME:
                soname_off = val
            elif tag == DT_NEEDED:
                needed_offs.append(val)
        if strtab is None or not needed_offs and soname_off is None:
            continue
        file_off = _vaddr_to_offset(headers, strtab)
        if file_off is None or file_off + strsz > len(data):
            result["parse_errors"].append("DT_STRTAB not mapped by PT_LOAD")
            continue
        table = data[file_off:file_off + strsz]
        if soname_off is not None:
            result["soname"] = _string(data, table, soname_off, prefix)
        for off in needed_offs[:MAX_STRINGS]:
            name = _string(data, table, off, prefix)
            if name:
                result["needed"].append(name)
        break
    return result


def zip_entry_data_offset(archive, info):
    """Exact local-header data offset for a ZIP entry, including local extra field."""
    try:
        archive.fp.seek(info.header_offset)
        header = archive.fp.read(30)
        if len(header) < 30 or header[:4] != b"PK\x03\x04":
            return None
        name_len, extra_len = struct.unpack_from("<HH", header, 26)
        return info.header_offset + 30 + name_len + extra_len
    except (OSError, ValueError):
        return None


def zip_alignment_errors(archive, info, abi):
    """Check ZIP alignment for uncompressed lib/<abi>/<name>.so entries only.

    Official zipalign guidance (developer.android.com/tools/zipalign):
    zipalign aligns *uncompressed* archive files so they can be accessed via
    mmap(2); -P 16 aligns uncompressed .so files to a 16 KiB boundary, and the
    mandatory alignment argument aligns other uncompressed files to 4 bytes.
    Compressed entries are decompressed before use and have no ZIP data-offset
    alignment requirement, so their offset is never checked here. All entries
    (compressed or not) still undergo ELF PT_LOAD, GNU_RELRO, class, machine
    and ABI validation in _inspect_entry().
    """
    if info.compress_type != zipfile.ZIP_STORED:
        return []
    offset = zip_entry_data_offset(archive, info)
    if offset is None:
        return ["invalid local ZIP header"]
    if abi in ELF64_ABIS:
        if offset % PAGE != 0:
            return [f"uncompressed {abi} .so not 16 KB ZIP aligned (offset mod 16384 = {offset % PAGE})"]
    elif offset % 4 != 0:
        return [f"uncompressed ZIP entry not 4-byte aligned (offset mod 4 = {offset % 4})"]
    return []


def _is_native_entry(name):
    parts = name.split("/")
    return len(parts) == 3 and parts[0] == "lib" and parts[2].endswith(".so") and bool(parts[1])


def _inspect_entry(archive, info):
    parts = info.filename.split("/")
    abi = parts[1]
    data = archive.read(info)
    offset = zip_entry_data_offset(archive, info)
    meta = elf_metadata(data)
    errors = []
    expected = ABI_ELF.get(abi)
    actual_class = 2 if meta["elf_class"] == "ELF64" else (1 if meta["elf_class"] == "ELF32" else None)
    if expected is not None and actual_class is not None and actual_class != expected[0]:
        errors.append(f"{info.filename}: ELF class {meta['elf_class']} does not match {abi}")
    expected_machine = MACHINE_NAMES.get(expected[1]) if expected else None
    if expected_machine is not None and meta["machine"] not in (expected_machine, expected[1]):
        errors.append(f"{info.filename}: ELF machine {meta['machine']} does not match {abi}")
    load_errors, relro_errors = [], []
    if abi in ELF64_ABIS:
        load_errors = elf_load_errors(data)
        relro_errors = elf_relro_errors(data)
        errors.extend(f"{info.filename}: {e}" for e in load_errors)
        errors.extend(f"{info.filename}: {e}" for e in relro_errors)
    zip_errors = zip_alignment_errors(archive, info, abi)
    errors.extend(f"{info.filename}: {e}" for e in zip_errors)
    if info.compress_type == zipfile.ZIP_STORED:
        if abi in ELF64_ABIS:
            zip_status = ("ALIGNED_16K" if offset is not None and offset % PAGE == 0
                          else "MISALIGNED")
        else:
            zip_status = ("ALIGNED_4B_32BIT" if offset is not None and offset % 4 == 0
                          else "MISALIGNED_4B")
    else:
        zip_status = "COMPRESSED_NO_16K_ZIP_ALIGNMENT"
    item = {
        "path": info.filename,
        "abi": abi,
        "bytes": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
        "elf64_alignment_checked": abi in ELF64_ABIS,
        "compression": "STORED" if info.compress_type == zipfile.ZIP_STORED else "DEFLATED_OR_OTHER",
        "zip_data_offset": offset,
        "zip_data_offset_mod_16k": None if offset is None else offset % PAGE,
        "zip_alignment": zip_status,
        "elf_class": meta["elf_class"],
        "elf_machine": meta["machine"],
        "elf_load_alignments": meta["load_alignments"],
        "elf64_load_errors": load_errors,
        "elf64_relro_errors": relro_errors,
        "zip_alignment_errors": zip_errors,
        "soname": meta["soname"],
        "build_id": meta["build_id"],
        "needed": meta["needed"],
        "parse_errors": meta["parse_errors"],
        "runtime_16kb_test": "NOT_VERIFIED_BY_STATIC_CHECK",
    }
    errors.extend(f"{info.filename}: {e}" for e in meta["parse_errors"])
    return item, errors


def inspect_apk(path):
    """Legacy (checked, errors) API, now including GNU_RELRO, ZIP and ABI checks."""
    checked, errors = [], []
    with zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            if not _is_native_entry(info.filename):
                continue
            item, entry_errors = _inspect_entry(archive, info)
            if item["elf64_alignment_checked"]:
                checked.append(info.filename)
            errors.extend(entry_errors)
    return checked, errors


def native_inventory(path):
    """Hash and statically describe every packaged native binary."""
    inventory = []
    with zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            if _is_native_entry(info.filename):
                item, _ = _inspect_entry(archive, info)
                inventory.append(item)
    return sorted(inventory, key=lambda item: item["path"])


def inspect_apk_report(path):
    """Structured report separating each static requirement from runtime verification."""
    libraries = native_inventory(path)
    load_errors = [f"{item['path']}: {e}" for item in libraries for e in item["elf64_load_errors"]]
    relro_errors = [f"{item['path']}: {e}" for item in libraries for e in item["elf64_relro_errors"]]
    zip_errors = [f"{item['path']}: {e}" for item in libraries for e in item["zip_alignment_errors"]]
    abi_counts = {}
    for item in libraries:
        abi_counts[item["abi"]] = abi_counts.get(item["abi"], 0) + 1
    all_errors = []
    for item in libraries:
        prefix = item["path"] + ": "
        all_errors.extend(prefix + e for e in item["elf64_load_errors"])
        all_errors.extend(prefix + e for e in item["elf64_relro_errors"])
        all_errors.extend(prefix + e for e in item["zip_alignment_errors"])
        all_errors.extend(prefix + e for e in item["parse_errors"])
    # ABI/class/machine mismatches are produced by the shared entry inspector.
    with zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            if _is_native_entry(info.filename):
                _item, entry_errors = _inspect_entry(archive, info)
                for error in entry_errors:
                    if error not in all_errors:
                        all_errors.append(error)
    return {
        "libraries": libraries,
        "library_count": len(libraries),
        "abi_inventory": abi_counts,
        "elf64_checked": [item["path"] for item in libraries if item["elf64_alignment_checked"]],
        "elf64_load_errors": load_errors,
        "elf64_relro_errors": relro_errors,
        "zip_alignment_errors": zip_errors,
        "errors": all_errors,
        "runtime_16kb_test": "NOT_EXECUTED_BY_THIS_CHECK",
        "aab_alignment_config": "NOT_INSPECTED_BY_APK_CHECK",
    }


def main():
    args = sys.argv[1:]
    as_json = "--json" in args
    paths = [arg for arg in args if arg != "--json"]
    if len(paths) != 1:
        print("usage: verify_native_pages.py [--json] APK", file=sys.stderr)
        return 2
    if as_json:
        report = inspect_apk_report(paths[0])
        print(json.dumps(report, indent=2))
        for error in report["errors"]:
            print(f"ERROR: {error}", file=sys.stderr)
        return int(bool(report["errors"]))
    checked, errors = inspect_apk(paths[0])
    print(f"ELF 16 KB alignment: inspected {len(checked)} packaged 64-bit libraries")
    for name in checked:
        print(f"  inspected: {name}")
    for error in errors:
        print(f"ERROR: {error}", file=sys.stderr)
    return int(bool(errors))


if __name__ == "__main__":
    sys.exit(main())
