#!/usr/bin/env python3
"""Synthetic ZIP/ELF fixture regressions only; no app build or real-library certification.

Fixtures cover compressed vs uncompressed native-library ZIP data offsets,
ELF64/ELF32 PT_LOAD and GNU_RELRO checks, ABI/class/machine matching and
metadata extraction. Synthetic archives are NOT real APK/AAB validation and
never establish 16 KB runtime compatibility; real artifacts require Android
SDK zipalign/bundletool and a 16 KB Android device/emulator.
"""
import json
import struct
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path
import unittest
from verify_native_pages import (
    elf_load_errors,
    elf_metadata,
    elf_relro_errors,
    inspect_apk,
    inspect_apk_report,
    native_inventory,
)


def elf(align=16384, file_offset=0, vaddr=0):
    data = bytearray(120)
    data[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<Q", data, 32, 64)
    struct.pack_into("<HH", data, 54, 56, 1)
    struct.pack_into("<I", data, 64, 1)
    struct.pack_into("<QQ", data, 72, file_offset, vaddr)
    struct.pack_into("<Q", data, 112, align)
    return bytes(data)


def elf32():
    """Minimal valid ELF32 ARM shared object fixture."""
    data = bytearray(84)
    data[:6] = b"\x7fELF\x01\x01"
    struct.pack_into("<HHIIIIIHHHHHH", data, 16,
                     3, 40, 1, 0, 52, 0, 0, 52, 32, 1, 40, 0, 0)
    struct.pack_into("<IIIIIIII", data, 52, 1, 0, 0, 0, 64, 4096, 5, 4096)
    return bytes(data)


def elf64_full(relro_mode="aligned", align=16384, machine=183, elf_class=2,
               soname=b"libtest.so", needed=(b"libc.so",), build_id=b"\x01\x02\x03\x04"):
    """Build a synthetic ELF64 with PT_LOAD, GNU_RELRO, PT_DYNAMIC and PT_NOTE."""
    assert elf_class == 2
    phnum = 5
    phoff = 64
    dyn_off = 64 + phnum * 56
    # Header table region ends at dyn_off; place dynamic metadata sequentially.
    strings = bytearray(b"\x00")
    offsets = {}
    for text in (soname,) + tuple(needed):
        offsets[text] = len(strings)
        strings.extend(text + b"\x00")
    dynstr = bytes(strings)
    dyn_entries = [(5, 0), (10, len(dynstr))]  # DT_STRTAB (patched), DT_STRSZ
    if soname:
        dyn_entries.append((14, offsets[soname]))  # DT_SONAME
    for text in needed:
        dyn_entries.append((1, offsets[text]))  # DT_NEEDED
    dyn_entries.append((0, 0))
    dynstr_off = dyn_off + len(dyn_entries) * 16
    dyn_entries[0] = (5, dynstr_off + 0x10000)
    dynamic = b"".join(struct.pack("<qQ", tag, val) for tag, val in dyn_entries)
    note_off = dynstr_off + len(dynstr)
    note_name = b"GNU\x00"
    note = struct.pack("<III", len(note_name), len(build_id), 3) + note_name + build_id
    note += b"\x00" * ((4 - (len(note_name) + len(build_id)) % 4) % 4)
    rw_off = 16384
    rw_vaddr = rw_off + 0x10000  # congruent modulo 16384
    if relro_mode == "aligned":
        relro_size, rw_size = 0x4000, 0x8000
    elif relro_mode == "whole_load":
        relro_size, rw_size = 0x1500, 0x1500
    elif relro_mode == "bad":
        relro_size, rw_size = 0x1500, 0x8000
    else:
        raise ValueError(relro_mode)
    size = rw_off + max(rw_size, 0x4000)
    data = bytearray(size)
    data[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<HHIQQQIHHHHHH", data, 16,
                     3, machine, 1, 0, phoff, 0, 0, 64, 56, phnum, 64, 0, 0)
    data[dyn_off:dyn_off + len(dynamic)] = dynamic
    data[dynstr_off:dynstr_off + len(dynstr)] = dynstr
    data[note_off:note_off + len(note)] = note

    def phdr(index, kind, offset, vaddr, filesz, memsz, flags, align):
        struct.pack_into("<IIQQQQQQ", data, phoff + index * 56,
                         kind, flags, offset, vaddr, vaddr, filesz, memsz, align)

    phdr(0, 1, 0, 0x10000, rw_off, rw_off, 5, align)                   # PT_LOAD R E
    phdr(1, 1, rw_off, rw_vaddr, rw_size, rw_size, 6, align)           # PT_LOAD RW
    phdr(2, 0x6474E552, rw_off, rw_vaddr, relro_size, relro_size, 4, 1)  # GNU_RELRO
    phdr(3, 2, dyn_off, dyn_off + 0x10000, len(dynamic), len(dynamic), 6, 8)  # PT_DYNAMIC
    phdr(4, 4, note_off, note_off + 0x10000, len(note), len(note), 4, 4)      # PT_NOTE
    return bytes(data)


def aligned_zip(path, entries, align_64bit=True):
    """Write STORED lib/<abi>/... entries with controlled ZIP data offset."""
    with zipfile.ZipFile(path, "w") as archive:
        # Deliberately start the first entry at an unaligned offset so the
        # fixture actually exercises alignment via local extra fields.
        archive.writestr("pad.bin", b"x" * 3, compress_type=zipfile.ZIP_STORED)
        for entry_name, data, compress in entries:
            header_offset = archive.fp.tell()
            base = header_offset + 30 + len(entry_name)
            target = 16384 if (align_64bit and compress == zipfile.ZIP_STORED
                               and entry_name.startswith("lib/arm64-v8a/")) else 4
            extra = b"\x00" * ((-base) % target)
            info = zipfile.ZipInfo(entry_name)
            info.compress_type = compress
            info.extra = extra
            archive.writestr(info, data)
            archive.fp.flush()


def zip_with_entry_offset(path, entry_name, data, compress, modulus, remainder):
    """Write one native entry at a ZIP data offset with a chosen residue."""
    with zipfile.ZipFile(path, "w") as archive:
        # Start from a 1-mod-4 boundary so alignment is exercised by padding.
        archive.writestr("pad.bin", b"x" * 3, compress_type=zipfile.ZIP_STORED)
        base = archive.fp.tell() + 30 + len(entry_name)
        pad = (remainder - base) % modulus
        info = zipfile.ZipInfo(entry_name)
        info.compress_type = compress
        info.extra = b"\x00" * pad
        archive.writestr(info, data)
        archive.fp.flush()


class NativePages(unittest.TestCase):
    def test_exact_packaged_inventory_and_64bit_failures(self):
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "synthetic.zip"
            with zipfile.ZipFile(apk, "w") as archive:
                archive.writestr("lib/arm64-v8a/test.so", elf(align=4096))
                archive.writestr("lib/armeabi-v7a/other.so", b"fixture32")
            checked, errors = inspect_apk(apk)
            self.assertEqual(["lib/arm64-v8a/test.so"], checked)
            self.assertTrue(errors)
            inventory = native_inventory(apk)
            self.assertEqual(2, len(inventory))
            self.assertTrue(all(len(item["sha256"]) == 64 for item in inventory))
            self.assertEqual([True, False], [item["elf64_alignment_checked"] for item in inventory])

    def test_valid_16k_and_larger_alignment(self):
        self.assertEqual([], elf_load_errors(elf()))
        self.assertEqual([], elf_load_errors(elf(align=65536)))

    def test_rejects_4k_alignment(self):
        self.assertTrue(elf_load_errors(elf(align=4096)))

    def test_rejects_incongruent_offsets(self):
        self.assertTrue(elf_load_errors(elf(file_offset=4096)))

    def test_rejects_invalid_and_truncated_input(self):
        for data in (b"", b"not ELF", elf()[:-1]):
            self.assertTrue(elf_load_errors(data))

    def test_relro_compliance_rules_and_metadata(self):
        for mode in ("aligned", "whole_load"):
            data = elf64_full(relro_mode=mode)
            self.assertEqual([], elf_load_errors(data))
            self.assertEqual([], elf_relro_errors(data))
            meta = elf_metadata(data)
            self.assertEqual("ELF64", meta["elf_class"])
            self.assertEqual("EM_AARCH64", meta["machine"])
            self.assertEqual("libtest.so", meta["soname"])
            self.assertEqual(["libc.so"], meta["needed"])
            self.assertEqual("01020304", meta["build_id"])
        self.assertTrue(elf_relro_errors(elf64_full(relro_mode="bad")))
        self.assertEqual([], elf_relro_errors(elf()))  # no GNU_RELRO is compliant

    def test_zip_alignment_and_full_static_report_are_distinct(self):
        for aligned, expect_error in ((True, False), (False, True)):
            with tempfile.TemporaryDirectory() as folder:
                apk = Path(folder) / "synthetic.apk"
                aligned_zip(apk, [("lib/arm64-v8a/libtest.so", elf64_full(), zipfile.ZIP_STORED)],
                            align_64bit=aligned)
                report = inspect_apk_report(apk)
                self.assertEqual({"arm64-v8a": 1}, report["abi_inventory"])
                self.assertEqual(["lib/arm64-v8a/libtest.so"], report["elf64_checked"])
                self.assertEqual([], report["elf64_load_errors"])
                self.assertEqual([], report["elf64_relro_errors"])
                self.assertEqual(expect_error, bool(report["zip_alignment_errors"]))
                item = next(lib for lib in report["libraries"] if lib["abi"] == "arm64-v8a")
                self.assertEqual("STORED", item["compression"])
                self.assertEqual("ALIGNED_16K" if aligned else "MISALIGNED", item["zip_alignment"])
                self.assertEqual("NOT_VERIFIED_BY_STATIC_CHECK", item["runtime_16kb_test"])
                self.assertEqual("NOT_EXECUTED_BY_THIS_CHECK", report["runtime_16kb_test"])
                self.assertEqual("NOT_INSPECTED_BY_APK_CHECK", report["aab_alignment_config"])

    def test_cli_json_mode_and_abi_machine_mismatch(self):
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "synthetic.apk"
            aligned_zip(apk, [("lib/arm64-v8a/libwrong.so", elf64_full(machine=62),
                               zipfile.ZIP_STORED)], align_64bit=True)
            proc = subprocess.run(
                [sys.executable, str(Path(__file__).with_name("verify_native_pages.py")),
                 "--json", str(apk)],
                capture_output=True, text=True, check=False,
            )
            self.assertEqual(1, proc.returncode)
            report = json.loads(proc.stdout)
            self.assertIn("does not match arm64-v8a", proc.stderr)
            self.assertIn("does not match arm64-v8a", " ".join(report["errors"]))
            self.assertEqual("EM_X86_64", next(
                lib for lib in report["libraries"] if lib["abi"] == "arm64-v8a")["elf_machine"])

    def test_compressed_library_is_reported_without_false_16k_zip_claim(self):
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "synthetic.apk"
            aligned_zip(apk, [("lib/x86_64/libtest.so", elf64_full(machine=62),
                               zipfile.ZIP_DEFLATED)], align_64bit=False)
            report = inspect_apk_report(apk)
            item = next(lib for lib in report["libraries"] if lib["abi"] == "x86_64")
            self.assertEqual("COMPRESSED_NO_16K_ZIP_ALIGNMENT", item["zip_alignment"])
            self.assertEqual([], report["zip_alignment_errors"])

    def test_compressed_non_4byte_offset_is_not_rejected_for_zip_offset(self):
        """Synthetic fixture: compressed .so at a 1-mod-4 ZIP offset must pass ZIP checks."""
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "synthetic.apk"
            zip_with_entry_offset(apk, "lib/arm64-v8a/libtest.so", elf64_full(),
                                  zipfile.ZIP_DEFLATED, 4, 1)
            report = inspect_apk_report(apk)
            item = next(lib for lib in report["libraries"] if lib["abi"] == "arm64-v8a")
            self.assertEqual(1, item["zip_data_offset"] % 4)
            self.assertEqual("COMPRESSED_NO_16K_ZIP_ALIGNMENT", item["zip_alignment"])
            self.assertEqual([], item["zip_alignment_errors"])
            self.assertEqual([], report["zip_alignment_errors"])
            self.assertEqual([], report["elf64_load_errors"])
            self.assertEqual([], report["elf64_relro_errors"])
            self.assertEqual([], report["errors"])
            self.assertEqual("libtest.so", item["soname"])
            self.assertEqual("01020304", item["build_id"])
            self.assertEqual(["libc.so"], item["needed"])
            self.assertEqual("NOT_VERIFIED_BY_STATIC_CHECK", item["runtime_16kb_test"])
            proc = subprocess.run(
                [sys.executable, str(Path(__file__).with_name("verify_native_pages.py")),
                 "--json", str(apk)],
                capture_output=True, text=True, check=False,
            )
            self.assertEqual(0, proc.returncode, proc.stderr)
            self.assertEqual([], json.loads(proc.stdout)["errors"])

    def test_compressed_so_still_undergoes_elf_relro_abi_and_malformed_checks(self):
        """Synthetic fixtures: compressed entries keep all ELF/RELRO/ABI checks."""
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "bad-relro.apk"
            zip_with_entry_offset(apk, "lib/arm64-v8a/libtest.so",
                                  elf64_full(relro_mode="bad"),
                                  zipfile.ZIP_DEFLATED, 4, 1)
            report = inspect_apk_report(apk)
            item = next(lib for lib in report["libraries"] if lib["abi"] == "arm64-v8a")
            self.assertEqual(1, item["zip_data_offset"] % 4)
            self.assertEqual([], report["zip_alignment_errors"])
            self.assertTrue(report["elf64_relro_errors"])
            self.assertTrue(any("GNU_RELRO" in e for e in report["errors"]))

        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "bad-load.apk"
            zip_with_entry_offset(apk, "lib/arm64-v8a/libtest.so", elf(align=4096),
                                  zipfile.ZIP_DEFLATED, 4, 3)
            report = inspect_apk_report(apk)
            self.assertEqual([], report["zip_alignment_errors"])
            self.assertTrue(report["elf64_load_errors"])

        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "bad-abi.apk"
            zip_with_entry_offset(apk, "lib/arm64-v8a/libwrong.so",
                                  elf64_full(machine=62), zipfile.ZIP_DEFLATED, 4, 1)
            report = inspect_apk_report(apk)
            self.assertEqual([], report["zip_alignment_errors"])
            self.assertTrue(any("does not match arm64-v8a" in e for e in report["errors"]))

        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "malformed.apk"
            zip_with_entry_offset(apk, "lib/arm64-v8a/libbroken.so", b"not ELF",
                                  zipfile.ZIP_DEFLATED, 4, 1)
            report = inspect_apk_report(apk)
            self.assertEqual([], report["zip_alignment_errors"])
            self.assertTrue(report["errors"])

    def test_uncompressed_native_alignment_still_enforced(self):
        """Synthetic fixtures: misaligned uncompressed .so entries are rejected."""
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "4k-only.apk"
            zip_with_entry_offset(apk, "lib/arm64-v8a/libtest.so", elf64_full(),
                                  zipfile.ZIP_STORED, 16384, 4096)
            report = inspect_apk_report(apk)
            item = next(lib for lib in report["libraries"] if lib["abi"] == "arm64-v8a")
            self.assertEqual("STORED", item["compression"])
            self.assertEqual("MISALIGNED", item["zip_alignment"])
            self.assertEqual(1, len(report["zip_alignment_errors"]))
            self.assertIn("not 16 KB ZIP aligned", report["zip_alignment_errors"][0])
            self.assertTrue(report["errors"])

        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "32bit-unaligned.apk"
            zip_with_entry_offset(apk, "lib/armeabi-v7a/libtest.so", elf32(),
                                  zipfile.ZIP_STORED, 4, 1)
            report = inspect_apk_report(apk)
            item = next(lib for lib in report["libraries"] if lib["abi"] == "armeabi-v7a")
            self.assertEqual("MISALIGNED_4B", item["zip_alignment"])
            self.assertTrue(any("not 4-byte aligned" in e for e in report["zip_alignment_errors"]))

    def test_correctly_aligned_uncompressed_native_libraries_pass(self):
        """Synthetic fixtures: properly aligned uncompressed entries pass ZIP checks."""
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "aligned64.apk"
            zip_with_entry_offset(apk, "lib/arm64-v8a/libtest.so", elf64_full(),
                                  zipfile.ZIP_STORED, 16384, 0)
            report = inspect_apk_report(apk)
            item = next(lib for lib in report["libraries"] if lib["abi"] == "arm64-v8a")
            self.assertEqual("ALIGNED_16K", item["zip_alignment"])
            self.assertEqual([], report["zip_alignment_errors"])
            self.assertEqual([], report["errors"])

        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "aligned32.apk"
            zip_with_entry_offset(apk, "lib/armeabi-v7a/libtest.so", elf32(),
                                  zipfile.ZIP_STORED, 4, 0)
            report = inspect_apk_report(apk)
            item = next(lib for lib in report["libraries"] if lib["abi"] == "armeabi-v7a")
            self.assertEqual("ALIGNED_4B_32BIT", item["zip_alignment"])
            self.assertEqual([], report["zip_alignment_errors"])
            self.assertEqual([], report["errors"])


if __name__ == "__main__":
    unittest.main()
