#!/usr/bin/env python3
"""Patch OoT 1.1.1's exefs/sdk (Switch 2 shared SDK module, LZ4 NSO0) so the
game's account checks succeed without a linked Nintendo Account.

Background: the game's Zelda Notes flow calls nn::account's network-service-account
API (the same calls Longshot's PR #2543 HLEs).  On the console the real SDK
implementation asks the account service, which fails when no Nintendo Account is
linked -> the game says a Nintendo Account login is required.

This rewrites a handful of nn::account wrapper functions in the sdk module:

  0x1AF1C0  EnsureNetworkServiceAccountAvailable(UserHandle const&)            -> 0
  0x1AF320  EnsureNetworkServiceAccountIdTokenCacheAsync(AsyncContext*, ...)   -> 0
  0x1AD180  AsyncContext::GetResult() const                                    -> 0
  0x1AD190  AsyncContext::GetResult()                                          -> 0
  0x1AD0B0  AsyncContext::GetSystemEvent(os::SystemEvent*)  -> creates + signals an event
  0x1AF290  IsNetworkServiceAccountAvailable(bool*, UserHandle const&)         -> *out=1, 0
  0x1AF300  GetNetworkServiceAccountId(NetworkServiceAccountId*, ...)          -> *out=0xABCD0001, 0
  0x1AF3F0  LoadNetworkServiceAccountIdTokenCache(u64*, char*, u64, ...)       -> writes a token, 0

usage:  python sdk_account_patch.py <sdk.nso> -o <sdk.patched.nso>
needs:  pip install keystone-engine   (capstone optional, for the listing)
"""
import hashlib
import os
import struct
import sys

from keystone import Ks, KS_ARCH_ARM64, KS_MODE_LITTLE_ENDIAN

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
for cand in (r"C:\Users\xiaoye\.dsh\skills\switch-nup-repair\scripts",):
    if os.path.isdir(cand) and cand not in sys.path:
        sys.path.insert(0, cand)
from nso_symtab import load_nso, segments
from lz4blk import compress

TOKEN = b"local-zn-token-0001"          # 19 chars + NUL = 20


def asm(code, addr):
    ks = Ks(KS_ARCH_ARM64, KS_MODE_LITTLE_ENDIAN)
    enc, count = ks.asm(code, addr=addr)
    return bytes(enc)


def build_patches():
    """[(addr, size_limit, bytes, label)]"""
    out = []
    simple0 = "mov w0, #0\nret\n"
    out.append((0x1AF1C0, 196, asm(simple0, 0x1AF1C0), "EnsureNetworkServiceAccountAvailable -> 0"))
    out.append((0x1AF320, 204, asm(simple0, 0x1AF320), "EnsureNetworkServiceAccountIdTokenCacheAsync -> 0"))
    out.append((0x1AD180, 16, asm(simple0, 0x1AD180), "AsyncContext::GetResult() const -> 0"))
    out.append((0x1AD190, 16, asm(simple0, 0x1AD190), "AsyncContext::GetResult() -> 0"))
    out.append((0x1AF290, 100, asm("mov w8, #1\nstrb w8, [x0]\nmov w0, #0\nret\n", 0x1AF290),
                "IsNetworkServiceAccountAvailable -> true"))
    out.append((0x1AF300, 24, asm(
        "movz w1, #0x0001\nmovk w1, #0xABCD, lsl #16\nstr x1, [x0]\nmov w0, #0\nret\n", 0x1AF300),
        "GetNetworkServiceAccountId -> 0xABCD0001"))
    out.append((0x1AD0B0, 156, asm(
        "stp x29, x30, [sp, #-0x20]!\n"
        "str x19, [sp, #0x10]\n"
        "mov x19, x1\n"
        "mov x0, x19\n"
        "mov w1, #0\n"
        "mov w2, #0\n"
        "bl 0x1620F0\n"          # nn::os::CreateSystemEvent(out, EventClearMode 0, false)
        "mov x0, x19\n"
        "bl 0x1622F0\n"          # nn::os::SignalSystemEvent(out)
        "ldr x19, [sp, #0x10]\n"
        "ldp x29, x30, [sp], #0x20\n"
        "mov w0, #0\nret\n", 0x1AD0B0),
        "AsyncContext::GetSystemEvent -> signaled event"))

    # LoadNetworkServiceAccountIdTokenCache: copy a fixed token, set *size, return 0
    pad = TOKEN + b"\0" * (24 - len(TOKEN))
    chunks = [int.from_bytes(pad[i:i + 8], "little") for i in (0, 8, 16)]
    lines = ["cmp x2, #20", "b.hs ok", "mov w0, #0x7C7C", "ret", "ok:"]
    for i, c in enumerate(chunks):
        for k in range(4):
            part = (c >> (16 * k)) & 0xFFFF
            lines.append("movz x8, #0x%X" % part if k == 0 else "movk x8, #0x%X, lsl #%d" % (part, 16 * k))
        lines.append("str x8, [x1, #%d]" % (8 * i))
    lines += ["mov w9, #%d" % len(TOKEN), "str x9, [x0]", "mov w0, #0", "ret"]
    code = asm("\n".join(lines) + "\n", 0x1AF3F0)
    out.append((0x1AF3F0, 100, code, "LoadNetworkServiceAccountIdTokenCache -> fixed token"))
    return out


def main(argv):
    if len(argv) < 2:
        raise SystemExit(__doc__)
    src = argv[0]
    dst = argv[argv.index("-o") + 1] if "-o" in argv else src + ".acct.nso"
    h = load_nso(src)
    text, ro, data = segments(h)
    nt = bytearray(text)
    for addr, limit, blob, label in build_patches():
        if addr + len(blob) > len(nt):
            raise SystemExit("patch out of range: " + label)
        if len(blob) > limit:
            raise SystemExit("patch %r is %d bytes > function size %d" % (label, len(blob), limit))
        nt[addr:addr + len(blob)] = blob
        print("  %-58s @0x%X %2d/%3d bytes" % (label, addr, len(blob), limit))
    nt = bytes(nt)
    comp = compress(nt, 6)
    if len(comp) > h["text_comp"]:
        # try harder
        comp = compress(nt, 9)
    print("  text recompressed: %d (slot %d)" % (len(comp), h["text_comp"]))
    if len(comp) > h["text_comp"]:
        raise SystemExit("recompressed text does not fit the original slot")
    out = bytearray(h["d"])
    struct.pack_into("<I", out, 0x60, len(comp))
    out[0xA0:0xC0] = hashlib.sha256(nt).digest()
    out[h["text_off"]:h["text_off"] + len(comp)] = comp
    out[h["text_off"] + len(comp):h["ro_off"]] = b"\0" * (h["ro_off"] - h["text_off"] - len(comp))
    assert len(out) == len(h["d"]), "file size changed"
    open(dst, "wb").write(out)

    # verify re-read
    h2 = load_nso(dst)
    t2, r2, d2 = segments(h2)
    assert t2 == nt and r2 == ro and d2 == data
    print("  verify: re-read text equals patched text, segment sha ok, size unchanged (%d)" % len(out))
    print("  wrote %s" % dst)


if __name__ == "__main__":
    main(sys.argv[1:])
