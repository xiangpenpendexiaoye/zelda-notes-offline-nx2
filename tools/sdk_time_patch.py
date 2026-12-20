#!/usr/bin/env python3
"""Patch OoT 1.1.1's exefs/sdk so nn::time's "network clock" task always succeeds.

After the account gate was fixed the game got to "connecting" and showed
2116-2007.  2116 = time services.  The game awaits
nn::time::AsyncEnsureNetworkClockAvailabilityTask (NPLN's login waits on its
finish event); with no Nintendo network the network clock is never
synchronised and that task fails -> 2116-2007.

Longshot's PR #2543 HLEs the same task (and StandardNetworkSystemClock::now)
to the host clock.  On the console we:
  - make the task's Initialize/StartTask/GetResult succeed,
  - make GetFinishEvent return a static nn::os::SystemEvent that is created and
    signalled on each call (stub placed in the gutted EnsureNetworkServiceAccountAvailable body),
  - redirect StandardNetworkSystemClock::{now, GetCurrentTime} to
    StandardUserSystemClock::{now, GetCurrentTime} (same signatures; the user
    system clock works offline).

usage: python sdk_time_patch.py <sdk.acct.nso> -o <sdk.final.nso>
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

STUB_ADDR = 0x1AF200            # inside the old EnsureNetworkServiceAccountAvailable body (we gutted it)
STATIC_EVENT = 0x107FFC0        # last 64 bytes of sdk bss (bss end = 0x1080000)
ZERO_GADGET = 0x7BD1CC          # bytes: mov w0,#0 ; ret


def asm(code, addr):
    enc, _ = Ks(KS_ARCH_ARM64, KS_MODE_LITTLE_ENDIAN).asm(code, addr=addr)
    return bytes(enc)


def build_sdk_addresses():
    # from the sdk's own dynsym (verified in sdk_time_patch's analysis)
    return dict(
        init=0x5D7390, start=0x5D73D0, result=0x5D73E0, finish=0x5D73F0,
        net_now=0x5D8490, net_get=0x5D83B0, user_now=0x5D8B30, user_get=0x5D8A90,
        create_event=0x1620F0, signal_event=0x1622F0,
    )


def main(argv):
    if len(argv) < 2:
        raise SystemExit(__doc__)
    src = argv[0]
    dst = argv[argv.index("-o") + 1] if "-o" in argv else src + ".time.nso"
    A = build_sdk_addresses()
    h = load_nso(src)
    text, ro, data = segments(h)
    nt = bytearray(text)

    def put(addr, blob, label, limit=None):
        if limit is not None and len(blob) > limit:
            raise SystemExit("%s: %d > %d" % (label, len(blob), limit))
        nt[addr:addr + len(blob)] = blob
        print("  %-52s @0x%X %d bytes" % (label, addr, len(blob)))

    put(A["init"], asm("mov w0, #0\nret\n", A["init"]), "AsyncEnsure...Task::Initialize -> 0", 60)
    put(A["start"], asm("b 0x%X\n" % ZERO_GADGET, A["start"]), "StartTask -> mov w0,#0; ret", 4)
    put(A["result"], asm("b 0x%X\n" % ZERO_GADGET, A["result"]), "GetResult -> mov w0,#0; ret", 4)
    # GetFinishEvent stub
    stub = asm(
        "stp x29, x30, [sp, #-0x10]!\n"
        "adrp x0, 0x%X\n"
        "add  x0, x0, #0x%X\n"
        "mov  w1, #0\n"
        "mov  w2, #0\n"
        "bl   0x%X\n"
        "adrp x0, 0x%X\n"
        "add  x0, x0, #0x%X\n"
        "bl   0x%X\n"
        "adrp x0, 0x%X\n"
        "add  x0, x0, #0x%X\n"
        "ldp x29, x30, [sp], #0x10\n"
        "ret\n" % (
            STATIC_EVENT & ~0xFFF, STATIC_EVENT & 0xFFF,
            A["create_event"],
            STATIC_EVENT & ~0xFFF, STATIC_EVENT & 0xFFF, A["signal_event"],
            STATIC_EVENT & ~0xFFF, STATIC_EVENT & 0xFFF),
        STUB_ADDR)
    put(STUB_ADDR, stub, "GetFinishEvent -> static signalled SystemEvent", 0x80)
    put(A["finish"], asm("b 0x%X\n" % STUB_ADDR, A["finish"]), "GetFinishEvent thunk -> stub", 4)
    put(A["net_now"], asm("b 0x%X\n" % A["user_now"], A["net_now"]), "StandardNetworkSystemClock::now -> user clock now", 96)
    put(A["net_get"], asm("b 0x%X\n" % A["user_get"], A["net_get"]), "StandardNetworkSystemClock::GetCurrentTime -> user clock", 44)

    nt = bytes(nt)
    comp = compress(nt, 6)
    if len(comp) > h["text_comp"]:
        comp = compress(nt, 9)
    print("  text recompressed: %d (slot %d)" % (len(comp), h["text_comp"]))
    if len(comp) > h["text_comp"]:
        raise SystemExit("recompressed text does not fit")
    out = bytearray(h["d"])
    struct.pack_into("<I", out, 0x60, len(comp))
    out[0xA0:0xC0] = hashlib.sha256(nt).digest()
    out[h["text_off"]:h["text_off"] + len(comp)] = comp
    out[h["text_off"] + len(comp):h["ro_off"]] = b"\0" * (h["ro_off"] - h["text_off"] - len(comp))
    assert len(out) == len(h["d"])
    open(dst, "wb").write(out)
    h2 = load_nso(dst)
    t2, r2, d2 = segments(h2)
    assert t2 == nt and r2 == ro and d2 == data
    print("  verify ok; wrote %s" % dst)


if __name__ == "__main__":
    main(sys.argv[1:])
