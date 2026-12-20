#!/usr/bin/env python3
"""Small NUP v1 helper for the G2 patch: list / extract one file / replace one file
inside a chosen package, updating the record SHA-256, the TOC SHA-256 and the superblock.

  python nup_tool.py list    <file.nup> <pkg-index> [regex]
  python nup_tool.py extract <file.nup> <pkg-index> <internal/path> <outfile>
  python nup_tool.py replace <file.nup> <pkg-index> <internal/path> <newfile> [--apply]

Only codec=0 (raw) files are supported (the OoT 1.1.1 .nup stores every file raw).
"""
import hashlib
import os
import re
import struct
import sys

NONE = 0xFFFFFFFF
ALIGN = 16


def u32(b, o):
    return struct.unpack_from("<I", b, o)[0]


def u64(b, o):
    return struct.unpack_from("<Q", b, o)[0]


class Nup:
    def __init__(self, path):
        self.path = path
        self.f = open(path, "rb")
        self.size = os.path.getsize(path)
        self.f.seek(0)
        self.sb = self.f.read(0x80)
        if self.sb[:4] != b"NUP\x01":
            raise SystemExit("%s is not a NUP v1 file" % path)
        self.toc_off = u64(self.sb, 0x08)
        self.toc_size = u64(self.sb, 0x10)
        self.file_size = u64(self.sb, 0x40)
        self.pkg_count = u32(self.sb, 0x48)
        self.f.seek(self.toc_off)
        self.toc = bytearray(self.f.read(self.toc_size))
        self.ndirs = u32(self.toc, 0x08)
        self.nfiles = u64(self.toc, 0x10)
        self.pool_off = u64(self.toc, 0x18)
        self.pool_size = u64(self.toc, 0x20)
        self.pool = bytes(self.toc[self.pool_off:self.pool_off + self.pool_size])
        self.pkg_at = 0x30
        self.dir_at = self.pkg_at + 0x40 * self.pkg_count
        self.file_at = self.dir_at + 0x18 * self.ndirs
        self.child_at = self.file_at + 0x50 * self.nfiles
        self.nchild = max(0, (self.pool_off - self.child_at) // 4)

    def pkg(self, i):
        r = self.pkg_at + 0x40 * i
        return dict(title_id=u64(self.toc, r), root=u32(self.toc, r + 0x08),
                    exefs=u32(self.toc, r + 0x0C), romfs=u32(self.toc, r + 0x10),
                    version=u32(self.toc, r + 0x14), kind=self.toc[r + 0x18], rec=r)

    def fdir(self, i):
        r = self.dir_at + 0x18 * i
        return (u32(self.toc, r), u32(self.toc, r + 4), u32(self.toc, r + 8), u32(self.toc, r + 0x0C))

    def frec(self, i):
        r = self.file_at + 0x50 * i
        return dict(name_off=u32(self.toc, r), name_len=u32(self.toc, r + 4),
                    size=u64(self.toc, r + 8), offset=u64(self.toc, r + 0x10),
                    stored=u64(self.toc, r + 0x18),
                    sha=bytes(self.toc[r + 0x20:r + 0x40]), codec=self.toc[r + 0x40], rec=r)

    def name_at(self, off, ln):
        return self.pool[off:off + ln].decode("utf-8", "replace")

    def child(self, i):
        return u32(self.toc, self.child_at + 4 * i)

    def walk(self, pkg_index):
        out = []

        def rec(node, prefix, depth=0):
            if node >= self.ndirs or depth > 64:
                return
            _no, _nl, first, count = self.fdir(node)
            for k in range(first, first + count):
                if k >= self.nchild:
                    return
                c = self.child(k)
                if c < self.ndirs:
                    nm = self.name_at(self.fdir(c)[0], self.fdir(c)[1])
                    rec(c, prefix + nm + "/", depth + 1)
                else:
                    fi = c - self.ndirs
                    if fi >= self.nfiles:
                        continue
                    fr = self.frec(fi)
                    out.append((prefix + self.name_at(fr["name_off"], fr["name_len"]), fi))
        rec(self.pkg(pkg_index)["root"], "")
        return out

    def find(self, pkg_index, path):
        hits = [fi for p, fi in self.walk(pkg_index) if p == path]
        if len(hits) != 1:
            raise SystemExit("pkg %d: %r matches %d file records" % (pkg_index, path, len(hits)))
        return hits[0]

    def read_file(self, fi):
        fr = self.frec(fi)
        if fr["codec"] != 0:
            raise SystemExit("only codec=0 supported (codec %d)" % fr["codec"])
        self.f.seek(fr["offset"])
        return self.f.read(fr["stored"])


def cmd_list(argv):
    n = Nup(argv[1])
    pkg = int(argv[2])
    pat = re.compile(argv[3]) if len(argv) > 3 else None
    for p, fi in n.walk(pkg):
        if pat is None or pat.search(p):
            fr = n.frec(fi)
            print("%-100s %d codec=%d" % (p[:100], fr["size"], fr["codec"]))


def cmd_extract(argv):
    n = Nup(argv[1])
    fi = n.find(int(argv[2]), argv[3])
    open(argv[4], "wb").write(n.read_file(fi))
    print("wrote %s (%d bytes)" % (argv[4], os.path.getsize(argv[4])))


def cmd_replace(argv):
    apply_it = "--apply" in argv
    args = [a for a in argv if not a.startswith("--")]
    nup, pkg, path, newfile = args[1], int(args[2]), args[3], args[4]
    n = Nup(nup)
    fi = n.find(pkg, path)
    fr = n.frec(fi)
    new = open(newfile, "rb").read()
    print("target: pkg %d (%016X)  idx %d  %s" % (pkg, n.pkg(pkg)["title_id"], fi, path))
    print("record: size=%d stored=%d codec=%d offset=%d" % (fr["size"], fr["stored"], fr["codec"], fr["offset"]))
    print("new   : %d bytes (sha256 %s)" % (len(new), hashlib.sha256(new).hexdigest()[:16]))
    if fr["codec"] != 0:
        raise SystemExit("only codec=0 supported")
    inplace = len(new) <= fr["stored"]
    append_at = None if inplace else (n.file_size + ALIGN - 1) // ALIGN * ALIGN
    print("write : %s" % ("in place at %d (%d B slack)" % (fr["offset"], fr["stored"] - len(new))
                          if inplace else "append at %d (+%d B)" % (append_at, len(new))))
    if not apply_it:
        print("dry run; pass --apply to write")
        return

    # rollback snapshot (head/TOC region + the record's old bytes)
    open(nup + ".replace.bak", "wb").write(n.read_file(fi))
    import json
    json.dump({"nup": nup, "pkg": pkg, "path": path, "fi": fi, "offset": fr["offset"],
               "stored": fr["stored"], "size": fr["size"], "sha": fr["sha"].hex(),
               "file_size": n.file_size}, open(nup + ".replace.json", "w", encoding="utf-8"), indent=1)

    toc = n.toc
    sb = bytearray(n.sb)
    with open(nup, "r+b") as f:
        if inplace:
            f.seek(fr["offset"])
            f.write(new)
            f.write(b"\0" * (fr["stored"] - len(new)))
            struct.pack_into("<Q", toc, fr["rec"] + 0x18, len(new))   # stored == size for codec 0
        else:
            if append_at > n.file_size:
                f.seek(n.file_size)
                f.write(b"\0" * (append_at - n.file_size))
            f.seek(append_at)
            f.write(new)
            struct.pack_into("<Q", toc, fr["rec"] + 0x10, append_at)
            struct.pack_into("<Q", toc, fr["rec"] + 0x18, len(new))
            struct.pack_into("<Q", sb, 0x40, append_at + len(new))
        struct.pack_into("<Q", toc, fr["rec"] + 0x08, len(new))      # size
        struct.pack_into("<32s", toc, fr["rec"] + 0x20, hashlib.sha256(new).digest())
        sb[0x18:0x38] = hashlib.sha256(bytes(toc)).digest()
        f.seek(n.toc_off)
        f.write(bytes(toc))
        f.seek(0)
        f.write(bytes(sb))
        f.flush()
        os.fsync(f.fileno())

    m = Nup(nup)
    fi2 = m.find(pkg, path)
    fr2 = m.frec(fi2)
    got = m.read_file(fi2)
    ok = (got == new and hashlib.sha256(got).digest() == fr2["sha"]
          and hashlib.sha256(bytes(m.toc)).digest() == bytes(m.sb[0x18:0x38])
          and m.size == m.file_size and fr2["size"] == len(new))
    print("verify: bytes=%s record_sha=%s toc_sha=%s file_size=%s size=%d"
          % (got == new, hashlib.sha256(got).digest() == fr2["sha"],
             hashlib.sha256(bytes(m.toc)).digest() == bytes(m.sb[0x18:0x38]), m.size == m.file_size, m.size))
    if not ok:
        raise SystemExit("verification failed")
    print("done")


def main(argv):
    if not argv:
        raise SystemExit(__doc__)
    if argv[0] == "list":
        cmd_list(argv)
    elif argv[0] == "extract":
        cmd_extract(argv)
    elif argv[0] == "replace":
        cmd_replace(argv)
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
