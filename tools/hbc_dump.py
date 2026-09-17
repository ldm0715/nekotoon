#!/usr/bin/env python3
"""Hermes bytecode (HBC v98) string-table extractor.

Parses the string table out of an Expo/React Native `index.android.bundle`
without needing a Hermes toolchain. Works on HBC version 98 (Expo SDK 57 /
RN 0.81 era); other versions will need the header field widths re-checked.

    For disassembly or decompilation use hermes-dec 0.1.7+ instead:
        hbc-disassembler bundle.hbc out.hasm
        hbc-decompiler   bundle.hbc out.js
    0.1.3 added HBC 97-99 disassembly, 0.1.5 added v98 decompilation. This
    script is kept only as a dependency-free way to dump the string table.
    (An earlier note here claimed no tool supported v98; that was wrong and
    cost a lot of avoidable work.)

File layout (offsets are decimal, verified against office/wnacg.apk):

    header              0 .. 128          (32 bytes each of the first 15 uint32 fields)
    function headers    128 .. 267176     12 bytes x functionCount
    string kinds        267176 .. 267188  3 x uint32
    string table        380304 .. 534804  stringCount x uint32
    overflow table      534804 .. 537460  overflowStringCount x (uint32 offset, uint32 length)
    string storage      537460 .. 1296938 stringStorageSize bytes

`SmallStringTableEntry` bit layout (matches hbctool's structure.json for
HBC 59-76, and confirmed against the overflow table here):

    isUTF16 : 1 bit   @ bit 0
    offset  : 23 bits @ bit 1
    length  : 8 bits  @ bit 24

A `length` of 255 marks an overflow string; its `offset` is then an index into
the overflow table rather than a byte offset into the storage.

Usage:
    python tools/hbc_dump.py office/work/apk/assets/index.android.bundle strings.json
"""
import json
import struct
import sys


class HbcStrings:
    def __init__(self, path):
        with open(path, "rb") as f:
            self.d = f.read()
        if len(self.d) < 128 or self.d[:8] != bytes.fromhex("c61fbc03c103191f"):
            raise ValueError("not a Hermes bytecode file (bad magic)")
        # header layout: magic(8) version(4) sourceHash(20) fileLength(4) ...
        self.version = struct.unpack_from("<I", self.d, 8)[0]
        (self.file_length, _global_code, self.function_count,
         self.string_kind_count, self.identifier_count, self.string_count,
         self.overflow_count, self.storage_size) = struct.unpack_from("<8I", self.d, 32)
        if self.file_length != len(self.d):
            raise ValueError(f"fileLength {self.file_length} != actual {len(self.d)}")
        if self.version != 98:
            print(f"warning: HBC version is {self.version}, layout was verified for 98",
                  file=sys.stderr)

        # Function headers are 12 bytes here (no trailing `flags` byte, unlike
        # the 16-byte SmallFuncHeader in HBC <= 76).
        # layout: [func headers][string kinds][identifier hashes][string table]
        #         [overflow table][storage]
        self.hashes_off = 128 + 12 * self.function_count + 4 * self.string_kind_count
        self.table_off = self.hashes_off + 4 * self.identifier_count
        self.ovf_off = self.table_off + 4 * self.string_count
        self.storage_off = self.ovf_off + 8 * self.overflow_count
        self.storage = self.d[self.storage_off:self.storage_off + self.storage_size]

        if self.storage_off + self.storage_size > len(self.d):
            raise ValueError("computed storage range runs past end of file")

    def _overflow(self, index):
        off, length = struct.unpack_from("<II", self.d, self.ovf_off + 8 * index)
        return off, length

    def strings(self):
        """Yield (index, is_utf16, text) for every string table entry."""
        for i in range(self.string_count):
            v = struct.unpack_from("<I", self.d, self.table_off + 4 * i)[0]
            is_utf16 = v & 1
            off = (v >> 1) & 0x7FFFFF
            length = (v >> 24) & 0xFF

            if length == 255 and off < self.overflow_count:
                # overflow entry: `off` is an index into the overflow table
                off, length = self._overflow(off)
            elif length == 0:
                yield i, is_utf16, ""
                continue

            # `length` is a count of code units for UTF-16 and of bytes for
            # UTF-8, so a UTF-16 entry spans twice its length in the storage.
            # Slicing `length` bytes instead silently truncates every
            # non-ASCII string to half -- and `verify()` slices it correctly,
            # so `tiling: OK` does not catch it.
            nbytes = length * 2 if is_utf16 else length
            raw = self.storage[off:off + nbytes]
            if is_utf16:
                yield i, True, raw.decode("utf-16-le", "replace")
            else:
                yield i, False, raw.decode("utf-8", "replace")

    def verify(self):
        """Sanity-check the parse against the header's own counts.

        Note: Hermes lets a string reuse the *suffix* of an earlier string in
        the storage (e.g. 'type' points inside '$$typeof'), so overlapping
        spans are expected and not an error. What must hold is that the entry
        categories add up to stringCount and that no entry points out of range.
        """
        covered = bytearray(self.storage_size)
        markers = empty = bad = 0
        for i in range(self.string_count):
            v = struct.unpack_from("<I", self.d, self.table_off + 4 * i)[0]
            is_utf16, off, length = v & 1, (v >> 1) & 0x7FFFFF, (v >> 24) & 0xFF
            if length == 255 and off < self.overflow_count:
                markers += 1
                off, length = self._overflow(off)
            elif length == 0:
                empty += 1
                continue
            nbytes = length * 2 if is_utf16 else length
            if off + nbytes > self.storage_size:
                bad += 1
                continue
            covered[off:off + nbytes] = b"\x01" * nbytes

        problems = []
        if markers != self.overflow_count:
            problems.append(f"overflow markers {markers} != {self.overflow_count}")
        if bad:
            problems.append(f"{bad} entries point past the storage")
        gaps = covered.count(0)
        # a few trailing bytes are alignment padding, not a parse failure
        if gaps > 4:
            problems.append(f"{gaps} storage bytes unreferenced")
        detail = (f"overflow={markers} empty={empty} "
                  f"literal={self.string_count - markers - empty} "
                  f"coverage={len(covered) - gaps}/{self.storage_size}")
        return (not problems), detail + ("" if not problems else " | " + "; ".join(problems))


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        return 1
    h = HbcStrings(sys.argv[1])
    ok, msg = h.verify()
    print(f"version={h.version} functions={h.function_count} "
          f"identifiers={h.identifier_count} strings={h.string_count}")
    print(f"tiling: {'OK' if ok else 'FAILED'} ({msg})")

    rows = [{"id": i, "utf16": u, "value": s} for i, u, s in h.strings()]
    with open(sys.argv[2], "w", encoding="utf-8") as f:
        json.dump(rows, f, ensure_ascii=False, indent=1)
    print(f"wrote {len(rows)} strings to {sys.argv[2]}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
