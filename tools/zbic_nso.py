#!/usr/bin/env python3
"""Switch 2 NSO0 (ZBIC-compressed segments) reader / patcher for OoT 1.1.1.

The 1.1.1 exefs/main is an NSO0 whose segments are compressed with Switch 22.0+'s
ZBIC variant of zstd (magic 'ZBIC').  The installed `zbic` package
(https://pypi.org/project/zbic/) decompresses and compresses it.

  python zbic_nso.py info  main.nso
  python zbic_nso.py patch main.nso spec.json -o main.patched.nso

spec.json:
{
  "patches": [
    {"type": "data_byte", "offset": "0x4E5761", "expect": "0x01", "value": "0x00"},
    {"type": "ro_string", "offset": "0x10DBED",
     "expect": "%s.%s%s.t.npln.srv.nintendo.net:443",
     "replace": "192.168.0.105:6677"}
  ]
}

The rebuild keeps everything the same size or smaller: each segment is
recompressed (level 3, then 9..22 until it fits the original compressed length),
file offsets in the header are recomputed and the three segment SHA-256 fields
are rewritten.  Use tools/nup_tool.py to put the result into the .nup.
"""
import hashlib
import json
import struct
import sys

import zbic

SEGMENTS = ("text", "ro", "data")


def u32(b, o):
    return struct.unpack_from("<I", b, o)[0]


class Nso:
    def __init__(self, path):
        self.path = path
        self.d = open(path, "rb").read()
        if self.d[:4] != b"NSO0":
            raise SystemExit("not an NSO0 file: %s" % path)
        self.flags = u32(self.d, 0x0C)
        self.off = {"text": u32(self.d, 0x10), "ro": u32(self.d, 0x20), "data": u32(self.d, 0x30)}
        self.mem = {"text": u32(self.d, 0x14), "ro": u32(self.d, 0x24), "data": u32(self.d, 0x34)}
        self.size = {"text": u32(self.d, 0x18), "ro": u32(self.d, 0x28), "data": u32(self.d, 0x38)}
        self.bss = u32(self.d, 0x3C)
        self.comp = {"text": u32(self.d, 0x60), "ro": u32(self.d, 0x64), "data": u32(self.d, 0x68)}
        self.sha = {"text": self.d[0xA0:0xC0], "ro": self.d[0xC0:0xE0], "data": self.d[0xE0:0x100]}
        self.module_id = self.d[0x40:0x60].hex()
        self.raw = {}
        for name in SEGMENTS:
            blob = self.d[self.off[name]:self.off[name] + self.comp[name]]
            out = zbic.decompress(blob)
            if len(out) != self.size[name]:
                raise SystemExit("%s segment: decompressed %d != header %d" % (name, len(out), self.size[name]))
            if hashlib.sha256(out).digest() != self.sha[name]:
                raise SystemExit("%s segment: header sha256 mismatch" % name)
            self.raw[name] = out


def info(path):
    n = Nso(path)
    print("file      : %s  (%d bytes)" % (path, len(n.d)))
    print("flags     : 0x%X  (bit 7 = ZBIC: %s)" % (n.flags, bool(n.flags & 0x80)))
    print("module id : %s" % n.module_id)
    for name in SEGMENTS:
        print("  %-4s file @0x%X comp %d  mem @0x%X size %d" %
              (name, n.off[name], n.comp[name], n.mem[name], n.size[name]))
    print("  bss size %d" % n.bss)
    return n


def parse_int(v):
    return int(v, 16) if isinstance(v, str) and v.lower().startswith("0x") else int(v)


def patch(src, spec_path, out_path):
    n = Nso(src)
    spec = json.load(open(spec_path, encoding="utf-8"))
    seg = {k: bytearray(v) for k, v in n.raw.items()}
    for i, p in enumerate(spec["patches"]):
        kind = p["type"]
        if kind in ("data_byte", "ro_byte", "text_byte"):
            name = kind.split("_")[0]
            off = parse_int(p["offset"])
            b = seg[name]
            if "expect" in p:
                e = p["expect"]
                want = bytes([parse_int(e)]) if isinstance(e, (int, str)) and not isinstance(e, str) or (isinstance(e, str) and e.lower().startswith("0x")) else None
                if want is None or len(want) != 1:
                    want = bytes.fromhex(e)
                if b[off:off + len(want)] != want:
                    raise SystemExit("patch %d: %s+0x%X is %s, expected %s" %
                                     (i, name, off, b[off:off + len(want)].hex(), want.hex()))
            b[off] = parse_int(p["value"]) & 0xFF
            print("  patch %d: %s+0x%X = 0x%02X" % (i, name, off, b[off]))
        elif kind in ("ro_string", "text_string", "data_string"):
            name = kind.split("_")[0]
            off = parse_int(p["offset"])
            b = seg[name]
            exp = p["expect"].encode("utf-8")
            if b[off:off + len(exp)] != exp:
                raise SystemExit("patch %d: %s+0x%X is %r, expected %r" %
                                 (i, name, off, bytes(b[off:off + len(exp)]), exp))
            # the original is a NUL-terminated C string at off; its slot runs to the first NUL
            slot = b.find(b"\0", off) - off
            new = p["replace"].encode("utf-8")
            if len(new) > slot:
                raise SystemExit("patch %d: replacement %r is %d bytes, slot is %d" %
                                 (i, p["replace"], len(new), slot))
            b[off:off + slot] = new + b"\0" * (slot - len(new))
            print("  patch %d: %s+0x%X %r -> %r (slot %d, padded %d)" %
                  (i, name, off, p["expect"], p["replace"], slot, slot - len(new)))
        else:
            raise SystemExit("patch %d: unknown type %r" % (i, kind))

    # ---- recompute: compress each segment until it fits its original slot ----
    comps = {}
    for name in SEGMENTS:
        data = bytes(seg[name])
        chosen = None
        for level in (3, 6, 9, 12, 15, 19, 22):
            c = zbic.compress(data, level)
            if len(c) > n.comp[name]:
                print("    %s: level %d gives %d > slot %d; trying more" % (name, level, len(c), n.comp[name]))
                continue
            try:
                ok = zbic.decompress(c) == data
            except Exception as exc:              # (level 3 on the 63 MB text segment is corrupt in zbic 1.0.1)
                ok = False
                print("    %s: level %d round trip raises %r; trying more" % (name, level, exc))
            if ok:
                chosen = (level, c)
                break
            print("    %s: level %d round trip differs; trying more" % (name, level))
        if chosen is None:
            raise SystemExit("%s: no level fits the original compressed slot %d" % (name, n.comp[name]))
        level, c = chosen
        comps[name] = c
        print("  %-4s recompressed level %2d: %d bytes (slot %d, saved %d)" %
              (name, level, len(c), n.comp[name], n.comp[name] - len(c)))

    # ---- rebuild the file, recomputing the segment file offsets ----
    out = bytearray(n.d[:n.off["text"]])          # header + anything before text (0x104 bytes)
    new_off = {}
    for name in SEGMENTS:
        new_off[name] = len(out)
        out += comps[name]
        struct.pack_into("<I", out, {"text": 0x10, "ro": 0x20, "data": 0x30}[name], new_off[name])
        struct.pack_into("<I", out, {"text": 0x60, "ro": 0x64, "data": 0x68}[name], len(comps[name]))
        out[{"text": 0xA0, "ro": 0xC0, "data": 0xE0}[name]:
            {"text": 0xA0, "ro": 0xC0, "data": 0xE0}[name] + 32] = hashlib.sha256(bytes(seg[name])).digest()
    # module-name area etc. between header and text was copied unchanged (it sits before text_off)
    open(out_path, "wb").write(out)

    # ---- verify by re-reading ----
    m = Nso(out_path)
    for name in SEGMENTS:
        if m.raw[name] != bytes(seg[name]):
            raise SystemExit("verify: %s segment differs after rebuild" % name)
    print("  rebuilt: %d bytes (was %d, saved %d)" % (len(out), len(n.d), len(n.d) - len(out)))
    print("  verify : segments re-read equal patched bytes, sha256 fields ok")
    return out_path


def main(argv):
    if len(argv) >= 2 and argv[0] == "info":
        info(argv[1])
    elif len(argv) >= 3 and argv[0] == "patch":
        out = argv[argv.index("-o") + 1] if "-o" in argv else argv[1] + ".patched.nso"
        patch(argv[1], argv[2], out)
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
