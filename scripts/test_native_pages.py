#!/usr/bin/env python3
"""Synthetic parser regressions only; no app build or real-library certification."""
import struct
import tempfile
import zipfile
from pathlib import Path
import unittest
from verify_native_pages import elf_load_errors, inspect_apk, native_inventory


def elf(align=16384, file_offset=0, vaddr=0):
    data = bytearray(120)
    data[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<Q", data, 32, 64)
    struct.pack_into("<HH", data, 54, 56, 1)
    struct.pack_into("<I", data, 64, 1)
    struct.pack_into("<QQ", data, 72, file_offset, vaddr)
    struct.pack_into("<Q", data, 112, align)
    return bytes(data)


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


if __name__ == "__main__":
    unittest.main()
