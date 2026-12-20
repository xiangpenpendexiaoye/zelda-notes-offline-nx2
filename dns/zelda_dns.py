#!/usr/bin/env python3
"""Local strict 90DNS + connectivity-test HTTP server for the Zelda Notes setup.

Integrates the 90dns resource shipped with Switch2-Toolbox (../90dns: settings.json and
upstream/BIND9/named.conf.options) and uses the same "strict" policy as the toolbox:

  strict = every DNS name is refused (NXDOMAIN) EXCEPT
             - the console's connectivity-check names from settings.json test_domains
               (answered with this PC's address, and a tiny HTTP server on port 80
               answers the check), and
             - our Zelda Notes host (--notes-host, default porter.local) -> this PC.

  A    -> --address (default: this PC's LAN IPv4)
  AAAA -> ::

Nothing is ever forwarded to an upstream resolver.  Usage:

  python zelda_dns.py [--address 192.168.0.105] [--notes-host porter.local]
                      [--dns-port 53] [--http-port 80]

On the console: manual DNS = this PC, IPv6 off (or leave the secondary DNS empty).
"""
import argparse
import http.server
import os
import re
import socket
import struct
import threading
import time

HERE = os.path.dirname(os.path.abspath(__file__))
RULE_DIR = os.path.join(HERE, "90dns")

CONNTEST = ('<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN" '
            '"http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd"><html><head><title>HTML Page'
            '</title></head><body bgcolor="#FFFFFF">This is test.html page</body></html>')


def domain_name(name):
    return str(name).strip().lower().rstrip(".")


def within(name, roots):
    return any(name == r or name.endswith("." + r) for r in roots)


def load_rules():
    conf = open(os.path.join(RULE_DIR, "upstream", "BIND9", "named.conf.options"), encoding="utf-8").read()
    conf = re.sub(r"//[^\n]*", "", conf)
    conf = re.sub(r"/\*[\s\S]*?\*/", "", conf)
    blocked = sorted({domain_name(m) for m in re.findall(r'zone\s+"([^"]+)"', conf)} - {"90dns.test"})
    import json
    tests = [domain_name(x) for x in json.load(open(os.path.join(RULE_DIR, "settings.json"), encoding="utf-8"))["test_domains"]]
    if len(blocked) < 40 or "nintendo.net" not in blocked:
        raise SystemExit("90dns rules look incomplete: %d blocked roots" % len(blocked))
    return blocked, tests


class Dns:
    def __init__(self, address, notes_host, blocked, tests):
        self.address = address
        self.addr4 = socket.inet_aton(address)
        self.addr6 = socket.inet_pton(socket.AF_INET6, "::")
        self.notes_host = domain_name(notes_host)
        self.blocked = set(blocked)
        self.tests = set(tests)
        self.seen = {}
        self.lock = threading.Lock()
        self.counts = {"total": 0, "connectivity": 0, "notes": 0, "nxdomain": 0}

    def log(self, text):
        print("[dns %s] %s" % (time.strftime("%H:%M:%S"), text), flush=True)

    def classify(self, name, qtype):
        if within(name, self.tests):
            return "connectivity"
        if within(name, [self.notes_host]):
            return "notes"
        return "nxdomain"

    @staticmethod
    def _read_name(data, off):
        labels = []
        while True:
            if off >= len(data):
                raise ValueError("short name")
            ln = data[off]
            if ln == 0:
                off += 1
                break
            if ln & 0xC0:
                raise ValueError("compressed qname not supported")
            labels.append(data[off + 1:off + 1 + ln].decode("ascii", "replace"))
            off += 1 + ln
        return ".".join(labels), off

    def answer(self, data):
        if len(data) < 12:
            return None
        if struct.unpack_from(">H", data, 2)[0] & 0x8000:
            return None
        qd = struct.unpack_from(">H", data, 4)[0]
        if qd != 1:
            return None
        try:
            name, off = self._read_name(data, 12)
        except ValueError:
            return None
        if off + 4 > len(data):
            return None
        qtype, qclass = struct.unpack_from(">HH", data, off)
        qend = off + 4
        name = domain_name(name)
        kind = self.classify(name, qtype)
        with self.lock:
            self.counts["total"] += 1
            self.counts[kind] += 1
            key = (name, qtype, kind)
            now = time.time()
            if now - self.seen.get(key, 0) > 60:
                self.seen[key] = now
                self.log("%s %s -> %s" % (name, "A" if qtype == 1 else "AAAA" if qtype == 28 else qtype, kind))
        flags = 0x8000 | (data[2] & 0x01) << 8 | 0x0080      # QR, RD copied, RA
        answers = []
        if kind == "nxdomain":
            flags |= 3                                        # NXDOMAIN
        elif qtype == 1:                                      # A
            answers.append((1, self.addr4))
        elif qtype == 28:                                     # AAAA
            answers.append((28, self.addr6))
        # other types for allowed names: NOERROR, empty answer
        out = bytearray(struct.pack(">HHHHHH", struct.unpack_from(">H", data, 0)[0], flags, 1, len(answers), 0, 0))
        out += data[12:qend]
        for atype, rdata in answers:
            out += struct.pack(">HHHIH", 0xC00C, atype, 1, 60, len(rdata)) + rdata
        return bytes(out)

    # ---- UDP + TCP listeners ----
    def serve_udp(self, port):
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        s.bind((self.address, port))
        self.log("UDP %s:%d" % (self.address, port))
        while True:
            try:
                data, peer = s.recvfrom(4096)
            except OSError:
                continue
            try:
                r = self.answer(data)
                if r:
                    s.sendto(r, peer)
            except Exception as exc:
                self.log("udp error: %r" % exc)

    def serve_tcp(self, port):
        s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        s.bind((self.address, port))
        s.listen(32)
        self.log("TCP %s:%d" % (self.address, port))
        while True:
            conn, _ = s.accept()
            threading.Thread(target=self._tcp_conn, args=(conn,), daemon=True).start()

    def _tcp_conn(self, conn):
        try:
            conn.settimeout(5)
            while True:
                hdr = conn.recv(2)
                if not hdr:
                    return
                while len(hdr) < 2:
                    chunk = conn.recv(2 - len(hdr))
                    if not chunk:
                        return
                    hdr += chunk
                n = struct.unpack(">H", hdr)[0]
                body = b""
                while len(body) < n:
                    chunk = conn.recv(n - len(body))
                    if not chunk:
                        return
                    body += chunk
                r = self.answer(body)
                if r:
                    conn.sendall(struct.pack(">H", len(r)) + r)
        except OSError:
            pass
        finally:
            try:
                conn.close()
            except OSError:
                pass


class CtHandler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    tests = set()

    def _serve(self, head=False):
        host = domain_name((self.headers.get("Host") or "").split(":")[0])
        if not within(host, self.tests):
            body = b"Not found"
            self.send_response(404)
            self.send_header("Content-Type", "text/plain")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Connection", "close")
            self.end_headers()
            if not head:
                self.wfile.write(body)
            return
        if host == "conntest.nintendowifi.net":
            body = CONNTEST.encode()
            ctype, org = "text/html", "Nintendo"
        elif host == "90dns.test" or host.endswith(".90dns.test"):
            body = b"You are successfully connected to local 90DNS."
            ctype, org = "text/html", "LavaTech"
        else:
            body = b"ok"
            ctype, org = "text/plain", "Nintendo"
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("X-Organization", org)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Connection", "close")
        self.end_headers()
        if not head:
            self.wfile.write(body)
        print("[http %s] %s %s -> %d" % (time.strftime("%H:%M:%S"), host, self.command, 200), flush=True)

    def do_GET(self):
        self._serve()

    def do_HEAD(self):
        self._serve(True)

    def log_message(self, *a):
        pass


def local_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("192.168.0.1", 9))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except OSError:
        return "127.0.0.1"


def main():
    p = argparse.ArgumentParser(description="strict 90DNS + connectivity-test HTTP server")
    p.add_argument("--address", default=None)
    p.add_argument("--notes-host", default="porter.local")
    p.add_argument("--dns-port", type=int, default=53)
    p.add_argument("--http-port", type=int, default=80)
    a = p.parse_args()
    addr = a.address or local_ip()
    blocked, tests = load_rules()
    dns = Dns(addr, a.notes_host, blocked, tests)
    print("strict 90DNS: address %s, notes host %s, %d blocked roots, %d test domains"
          % (addr, a.notes_host, len(blocked), len(tests)), flush=True)
    CtHandler.tests = set(tests)
    httpd = http.server.ThreadingHTTPServer((addr, a.http_port), CtHandler)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    print("[http] connectivity-test server on %s:%d" % (addr, a.http_port), flush=True)
    threading.Thread(target=dns.serve_tcp, args=(a.dns_port,), daemon=True).start()
    try:
        dns.serve_udp(a.dns_port)
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
