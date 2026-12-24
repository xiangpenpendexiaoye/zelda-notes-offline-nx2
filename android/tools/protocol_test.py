#!/usr/bin/env python3
"""End-to-end comparison of the native Kotlin server (JVM harness) against the
original Python server. Both servers are expected to be running already."""
import sys, json, struct, socket, time, http.client, uuid, msgpack
from pathlib import Path
import grpc

_ROOT = Path(__file__).resolve().parents[2]
_SERVER = _ROOT / "server"
if not _SERVER.is_dir():
    _SERVER = _ROOT / "zelda-notes" / "server"
sys.path.insert(0, str(_SERVER))
import zelda_notes_server as S  # noqa: E402

NATIVE = dict(grpc=17677, http=17678, dns=15553, conn=15580)
ORIG = dict(grpc=27677, http=27678, dns=25353, conn=25080)
TENANT = S.TENANT
USER = S.USER
FAILS = []

def check(name, cond, detail=""):
    print(("PASS " if cond else "FAIL ") + name + ((" :: " + str(detail)) if detail and not cond else ""))
    if not cond:
        FAILS.append(name)

def channel(port):
    return grpc.insecure_channel("127.0.0.1:%d" % port)

def unary(ch, path):
    return ch.unary_unary(path, request_serializer=lambda b: b, response_deserializer=lambda b: b)

def stream(ch, path, timeout=8):
    return ch.unary_stream(path, request_serializer=lambda b: b, response_deserializer=lambda b: b)(b"", timeout=timeout)

def raw_map(d):
    out = b""
    for k, v in d.items():
        out += S.f_bytes(1, S.f_bytes(1, k) + S.f_bytes(2, v))
    return out

def send_msg(kind, values, key="msgkey"):
    content = S.f_bytes(1, key) + S.f_bytes(3, S.map_value(values)) + S.f_bytes(4, kind)
    req = S.f_bytes(2, "tenants/current/users/%s/profiles/concierge" % USER) + S.f_bytes(3, content)
    return req

def send_flags(values_raw, key="flagskey"):
    content = S.f_bytes(1, key) + S.f_bytes(3, raw_map(values_raw)) + S.f_bytes(4, "update_save_data_flags")
    return S.f_bytes(2, "tenants/current/users/%s/profiles/concierge" % USER) + S.f_bytes(3, content)

def http_req(port, method, path, body=None, headers=None):
    c = http.client.HTTPConnection("127.0.0.1", port, timeout=10)
    c.request(method, path, body=body, headers=headers or {})
    r = c.getresponse()
    data = r.read()
    hs = {k.lower(): v for k, v in r.getheaders()}
    c.close()
    return r.status, data, hs

def api_full(port):
    st, b, _ = http_req(port, "GET", "/api/full")
    assert st == 200, st
    return json.loads(b)

def doc_name(path):
    return "projects/p/databases/(default)/documents/" + path

def strip_doc_ts(b):
    fs = [(f, wt, v) for f, wt, v in S.fields(b) if f not in (3, 4)]
    return fs

def test_auth():
    for label, port in (("native", NATIVE["grpc"]), ("orig", ORIG["grpc"])):
        ch = channel(port)
        req = S.f_bytes(1, "tenants/t-abc/users/0000000000000001")
        r = unary(ch, "/nn.npln.auth.v1.Auth/IssueToken")(req, timeout=8)
        check("auth." + label + ".IssueToken", S.text(S.get(r, 1), 1) == "tenants/t-abc/users/0000000000000001")
        check("auth." + label + ".token2", S.text(S.get(r, 1), 2) == "local-access-token")
        check("auth." + label + ".token3", S.text(S.get(r, 1), 3) == "local-refresh-token")
        r2 = unary(ch, "/nn.npln.auth.v1.Auth/IssuePrearrangedUserToken")(req, timeout=8)
        check("auth." + label + ".Prearranged", S.text(S.get(r2, 1), 1) == "tenants/t-abc/users/0000000000000001" and len(S.get(r2, 2)) > 20)
        rv = unary(ch, "/nn.npln.auth.v1.Auth/ValidateToken")(req, timeout=8)
        check("auth." + label + ".ValidateToken", rv == b"")
        ch.close()

def test_appconfig():
    outs = {}
    for label, port in (("native", NATIVE["grpc"]), ("orig", ORIG["grpc"])):
        ch = channel(port)
        for name in ("sendMessageIntervalInfo2", "virtualAmiiboNumberingIdList", "unknownThing"):
            req = S.f_bytes(2, "tenants/%s/applicationConfigs/%s" % (TENANT, name))
            r = unary(ch, "/nn.npln.appconfig.v1.Appconfig/FindApplicationConfig")(req, timeout=8)
            outs[(label, name)] = r
        ch.close()
    for name in ("sendMessageIntervalInfo2", "virtualAmiiboNumberingIdList", "unknownThing"):
        check("appconfig.%s.identical" % name, outs[("native", name)] == outs[("orig", name)], (len(outs[("native", name)]), len(outs[("orig", name)])))
    cfg = S.read_map(S.get(outs[("native", "sendMessageIntervalInfo2")], 3))
    check("appconfig.interval", cfg.get("value") == 1000, cfg)

def test_messaging():
    # Both servers get the same sequence.
    for label, port in (("native", NATIVE["grpc"]), ("orig", ORIG["grpc"])):
        ch = channel(port)
        recv = stream(ch, "/nn.npln.messaging.v1.Messaging/RecvMessage", timeout=10)
        first = next(recv)
        check("recv." + label + ".heartbeat", first == S.f_bytes(3, S.f_bytes(1, S.f_int(1, 3600))), first.hex())
        vals = {"stage_id": "HyruleField", "zone_id": "HyruleField", "player_pos": [123.45, 67.8, -9.1],
                "player_front": [0.0, 0.0, 1.0], "is_child": False, "is_indoor": False,
                "game_session_id": "sess-1", "map_id": 7}
        send = unary(ch, "/nn.npln.messaging.v1.Messaging/SendMessage")
        r = send(send_msg("map_sync_player_info", vals), timeout=8)
        check("msg." + label + ".SendMessage.empty", r == b"")
        pushed = next(recv)
        receipt = S.get(pushed, 2)
        check("recv." + label + ".receipt", S.text(S.get(receipt, 1), 1) == "msgkey" and
              S.text(receipt, 2) == "tenants/%s/users/%s/profiles/concierge" % (TENANT, USER), pushed.hex()[:200])
        recv.cancel()
        # flags snapshot 1 and 2
        gs1 = bytes([0b00000101, 0b10000000])  # bits 0,2,15
        h1 = bytes([0x01])
        r = send(send_flags({"gold_skulltula": S.f_bytes(8, gs1), "heart_pieces": S.f_bytes(8, h1)}), timeout=8)
        check("flags." + label + ".send1", r == b"")
        gs2 = bytes([0b10000101, 0b10000000, 0x00, 0x01])  # + bits 7, 24
        h2 = bytes([0x03])
        send(send_flags({"gold_skulltula": S.f_bytes(8, gs2), "heart_pieces": S.f_bytes(8, h2)}), timeout=8)
        send(send_msg("map_sync_start_ack", {"game_session_id": "sess-1"}), timeout=8)
        ch.close()
    time.sleep(0.4)
    for label, port in (("native", NATIVE["http"]), ("orig", ORIG["http"])):
        full = api_full(port)
        m = full["map"]
        check("state." + label + ".map.stage", m and m.get("stage_id") == "HyruleField", m)
        check("state." + label + ".map.pos", m and m.get("player_pos") == [123.45, 67.8, -9.1], m and m.get("player_pos"))
        tr = full["trail"][-1]
        check("state." + label + ".trail", tr.get("x") == 123.45 and tr.get("y") == 67.8 and tr.get("z") == -9.1 and tr.get("stage") == "HyruleField", tr)
        fb = full["flag_bits"]
        check("state." + label + ".flag_bits.gs", fb.get("gold_skulltula") == [0, 2, 7, 15, 24], fb.get("gold_skulltula"))
        check("state." + label + ".flag_bits.hp", fb.get("heart_pieces") == [0, 1], fb.get("heart_pieces"))
        fc = [(x["group_name"], x["bit"], x["direction"]) for x in full["flag_changes"]]
        check("state." + label + ".flag_changes", ("gold_skulltula", 7, 1) in fc and ("gold_skulltula", 24, 1) in fc and ("heart_pieces", 1, 1) in fc, fc)
        check("state." + label + ".sessions", full["sessions"] >= 1, full["sessions"])
        check("state." + label + ".stages", "HyruleField" in full["stages"], list(full["stages"]))
        check("state." + label + ".flags_history", len(full["flags_history"]) >= 2, full["flags_history"])

def test_docs_and_upload():
    for label, port, hport in (("native", NATIVE["grpc"], NATIVE["http"]), ("orig", ORIG["grpc"], ORIG["http"])):
        ch = channel(port)
        call_get = unary(ch, "/nn.npln.ugcstore.v1.Ugcstore/GetDocument")
        r = call_get(S.f_bytes(1, doc_name("games/2/user_settings/%s" % USER)), timeout=8)
        check("docs." + label + ".seed", S.text(r, 1).endswith("games/2/user_settings/" + USER) and len(S.get(r, 2)) > 0)
        try:
            call_get(S.f_bytes(1, doc_name("does/not/exist")), timeout=8)
            check("docs." + label + ".not_found", False, "no error")
        except grpc.RpcError as e:
            check("docs." + label + ".not_found", e.code() == grpc.StatusCode.NOT_FOUND, e.code())
        # CommitDocuments Write
        field_entry = S.f_bytes(1, "note") + S.f_bytes(2, S.value("hello"))
        doc = S.f_bytes(1, doc_name("test/items/one")) + S.f_bytes(2, S.f_bytes(1, field_entry))
        body = S.f_bytes(1, doc)
        req = S.f_bytes(2, S.f_bytes(1, body))
        r = unary(ch, "/nn.npln.ugcstore.v1.Ugcstore/CommitDocuments")(req, timeout=8)
        check("docs." + label + ".commit_write", len(S.get(r, 2)) > 0, r.hex())
        r = call_get(S.f_bytes(1, doc_name("test/items/one")), timeout=8)
        fields = {S.text(e, 1): S.read_value(S.get(e, 2)) for e in S.get_all(S.get(r, 2), 1)}
        check("docs." + label + ".write_roundtrip", fields.get("note") == "hello", fields)
        # BulkGet
        names = [doc_name("test/items/one"), doc_name("no/such/doc"), doc_name("games/2/user_settings/%s" % USER)]
        breq = b"".join(S.f_bytes(2, n) for n in names)
        items = list(ch.unary_stream("/nn.npln.ugcstore.v1.Ugcstore/BulkGetDocuments", request_serializer=lambda b: b,
                                    response_deserializer=lambda b: b)(breq, timeout=8))
        check("docs." + label + ".bulk_count", len(items) == 3, len(items))
        kinds = ["found" if S.get(x, 1) else "missing:" + S.text(x, 2) for x in items]
        check("docs." + label + ".bulk_kinds", kinds[0] == "found" and kinds[1] == "missing:" + names[1] and kinds[2] == "found", kinds)
        # RunQuery
        q = S.f_bytes(2, S.f_bytes(2, "items")) + S.f_bytes(5, S.f_int(1, 10))
        rq = S.f_bytes(1, "projects/p/databases/(default)/documents/test") + S.f_bytes(2, q)
        qout = list(ch.unary_stream("/nn.npln.ugcstore.v1.Ugcstore/RunQuery", request_serializer=lambda b: b,
                                    response_deserializer=lambda b: b)(rq, timeout=8))
        paths = [S.text(S.get(x, 1), 1) for x in qout if S.get(x, 1)]
        check("docs." + label + ".query", any(p.endswith("test/items/one") for p in paths), paths)
        # upload URI
        uri = unary(ch, "/nn.npln.ugcstore.v1.Ugcstore/IssueUploadUri")(S.f_bytes(1, "x"), timeout=8)
        u = S.text(uri, 1)
        check("upload." + label + ".uri", u.startswith("http://127.0.0.1:%d/upload/" % hport), u)
        uid = u.rsplit("/", 1)[-1]
        data = b"\xff\xd8\xff" + bytes(range(64)) * 3
        part1, part2 = data[:50], data[50:]
        st, b, h = http_req(hport, "PUT", "/upload/" + uid, part1, {"Content-Range": "bytes 0-%d/%d" % (len(part1) - 1, len(data))})
        check("upload." + label + ".part1", st == 308 and h.get("range", "").startswith("bytes=0-"), (st, h))
        st, b, h = http_req(hport, "PUT", "/upload/" + uid, part2, {"Content-Range": "bytes %d-%d/%d" % (len(part1), len(data) - 1, len(data))})
        check("upload." + label + ".part2", st == 200, (st, b[:100], h))
        st, got, h = http_req(hport, "GET", "/api/uploads/" + uid)
        check("upload." + label + ".get", st == 200 and got == data and h.get("content-type") == "image/jpeg", (st, len(got), h.get("content-type")))
        # CommitDocuments Attach
        abody = S.f_bytes(1, doc_name("photos/attached")) + S.f_bytes(2, "projects/p/databases/(default)/documents/uploads/" + uid)
        areq = S.f_bytes(2, S.f_bytes(5, abody))
        unary(ch, "/nn.npln.ugcstore.v1.Ugcstore/CommitDocuments")(areq, timeout=8)
        st, got2, h2 = http_req(hport, "GET", "/api/docfile/photos/attached")
        check("upload." + label + ".attach_docfile", st == 200 and got2 == data, (st, len(got2)))
        # Delete document
        dbody = S.f_bytes(1, doc_name("test/items/one"))
        unary(ch, "/nn.npln.ugcstore.v1.Ugcstore/CommitDocuments")(S.f_bytes(2, S.f_bytes(2, dbody)), timeout=8)
        try:
            call_get(S.f_bytes(1, doc_name("test/items/one")), timeout=8)
            check("docs." + label + ".delete", False)
        except grpc.RpcError as e:
            check("docs." + label + ".delete", e.code() == grpc.StatusCode.NOT_FOUND, e.code())
        ch.close()

def test_leaderboard():
    for label, port in (("native", NATIVE["grpc"]), ("orig", ORIG["grpc"])):
        ch = channel(port)
        sh = S.f_bytes(1, "tenants/t-abc/categories/MyBoard/scores/1") + S.f_int(3, 12345) + S.f_bytes(5, S.map_value({"nickname": "Link"}))
        req = S.f_bytes(1, sh)
        r = unary(ch, "/nn.npln.leaderboard.v1.LeaderboardService/RegisterScore")(req, timeout=8)
        check("score." + label + ".echo", r == sh)
        ch.close()
    time.sleep(0.3)
    for label, port in (("native", NATIVE["http"]), ("orig", ORIG["http"])):
        full = api_full(port)
        sc = full["scores"][-1]
        check("score." + label + ".saved", sc.get("board") == "MyBoard" and sc.get("ms") == 12345 and sc.get("seconds") == 12.35 and sc.get("nickname") == "Link", sc)

def test_http_misc():
    for label, port in (("native", NATIVE["http"]), ("orig", ORIG["http"])):
        st, b, h = http_req(port, "GET", "/")
        check("http." + label + ".index", st == 200 and b"ZELDA NOTES" in b and "text/html" in h.get("content-type", ""), (st, h.get("content-type")))
        for p, kind in [("/app.js", "javascript"), ("/style.css", "text/css"), ("/atlas.json", "json"),
                        ("/atlas/hyrule-full.webp", "image/webp"), ("/atlas/maps/0565ce9e3947134f.svg", "image/svg+xml"),
                        ("/assets/zeldanotes/icons/map.png", "image/png")]:
            st, b, h = http_req(port, "GET", p)
            if p.endswith(".webp") and label == "orig":
                okct = h.get("content-type", "") in ("image/webp", "application/octet-stream")
            else:
                okct = kind in h.get("content-type", "")
            check("http." + label + ".static" + p, st == 200 and len(b) > 100 and okct, (st, len(b), h.get("content-type")))
        st, b, h = http_req(port, "HEAD", "/api/full")
        check("http." + label + ".head", st == 200 and len(b) == 0, st)
        st, b, h = http_req(port, "GET", "/api/db")
        j = json.loads(b)
        check("http." + label + ".db", st == 200 and j["counts"]["events"] > 0 and "size_bytes" in j, j)
        st, b, h = http_req(port, "GET", "/nope.txt")
        check("http." + label + ".404", st == 404, st)
        # collectible map
        body = json.dumps({"group": "soft_soil", "bit": 5, "item_id": "bean-5", "place_id": "place-a", "source": "test", "confidence": 0.9}).encode()
        st, b, h = http_req(port, "POST", "/api/collectible-map", body, {"Content-Type": "application/json"})
        check("http." + label + ".collectible", st == 200 and json.loads(b).get("ok") is True, (st, b))
        # photos
        img = b"\x89PNG\r\n\x1a\n" + b"0" * 200
        st, b, h = http_req(port, "POST", "/api/photos?name=my%20pic.png", img, {"Content-Type": "image/png"})
        pid = json.loads(b).get("id")
        check("http." + label + ".photo_upload", st == 200 and bool(pid), (st, b))
        st, b2, h = http_req(port, "GET", "/api/photos/" + pid)
        check("http." + label + ".photo_get", st == 200 and b2 == img and b"my%20pic.png" not in b2 and h.get("content-type") == "image/png", (st, len(b2)))
        # prepo msgpack
        payload = msgpack.packb({"hello": "world", "n": 3, "arr": [1, 2]}, use_bin_type=True)
        st, b, h = http_req(port, "POST", "/prepo", payload, {"X-Event-Id": "evt-001"})
        check("http." + label + ".prepo", st == 204, st)
    time.sleep(0.4)
    for label, port in (("native", NATIVE["http"]), ("orig", ORIG["http"])):
        full = api_full(port)
        cm = [x for x in full["collectible_map"] if x["group_name"] == "soft_soil" and x["bit"] == 5]
        check("http." + label + ".collectible_saved", len(cm) == 1 and cm[0]["item_id"] == "bean-5", cm)
        check("http." + label + ".photo_listed", any(p.get("name") == "my pic.png" for p in full["photos"]), full["photos"][-2:])
        rep = full["reports"][-1]
        check("http." + label + ".prepo_saved", rep.get("event_id") == "evt-001" and rep.get("decoded", {}).get("hello") == "world" and rep.get("decoded", {}).get("n") == 3, rep)

def dns_query(name, qtype=1):
    q = b"".join(bytes([len(p)]) + p.encode() for p in name.split(".")) + b"\0"
    return struct.pack(">HHHHHH", 0x1234, 0x0100, 1, 0, 0, 0) + q + struct.pack(">HH", qtype, 1)

def udp_dns(port, packet):
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.settimeout(3)
    s.sendto(packet, ("127.0.0.1", port))
    data, _ = s.recvfrom(4096)
    s.close()
    return data

def tcp_dns(port, packet):
    s = socket.create_connection(("127.0.0.1", port), timeout=3)
    s.sendall(struct.pack(">H", len(packet)) + packet)
    hdr = s.recv(2)
    n = struct.unpack(">H", hdr)[0]
    b = b""
    while len(b) < n:
        b += s.recv(n - len(b))
    s.close()
    return b

def test_dns():
    names = [("porter.local", 1), ("porter.local", 28), ("conntest.nintendowifi.net", 1),
             ("conntest.nintendowifi.net", 28), ("www.google.com", 1), ("nintendo.net", 1), ("90dns.test", 28),
             ("random.example.com", 1)]
    for name, qt in names:
        pkt = dns_query(name, qt)
        try:
            a = udp_dns(NATIVE["dns"], pkt)
        except Exception as e:
            a = b"ERR:" + str(e).encode()
        try:
            b = udp_dns(ORIG["dns"], pkt)
        except Exception as e:
            b = b"ERR:" + str(e).encode()
        check("dns.udp.%s.%d.identical" % (name, qt), a == b, (a.hex()[:120], b.hex()[:120]))
        try:
            ta = tcp_dns(NATIVE["dns"], pkt)
            tb = tcp_dns(ORIG["dns"], pkt)
        except Exception as e:
            ta, tb = b"ERR", str(e).encode()
        check("dns.tcp.%s.%d.identical" % (name, qt), ta == tb, (ta.hex()[:120], tb.hex()[:120]))
    for host in ["conntest.nintendowifi.net", "90dns.test", "example.com"]:
        try:
            st1, b1, h1 = http_req(NATIVE["conn"], "GET", "/", headers={"Host": host})
        except Exception as e:
            st1, b1, h1 = -1, str(e).encode(), {}
        try:
            st2, b2, h2 = http_req(ORIG["conn"], "GET", "/", headers={"Host": host})
        except Exception as e:
            st2, b2, h2 = -1, str(e).encode(), {}
        check("conntest.%s.identical" % host, st1 == st2 and b1 == b2 and h1.get("x-organization") == h2.get("x-organization"),
              (st1, st2, b1[:80], b2[:80], h1.get("x-organization"), h2.get("x-organization")))

def normalize_full(f):
    out = {}
    out["sessions"] = f["sessions"]
    out["counters"] = f["counters"]
    m = f.get("map")
    if m:
        m = {k: v for k, v in m.items() if k not in ("porter_session_id",)}
    out["map"] = m
    out["trail"] = [{k: v for k, v in x.items() if k != "t"} for x in f["trail"]]
    out["flags"] = f["flags"]
    out["flag_bits"] = f["flag_bits"]
    out["flag_changes"] = [{k: v for k, v in x.items() if k != "ts"} for x in f["flag_changes"]]
    out["collectible_map"] = sorted([{k: v for k, v in x.items() if k not in ("updated_at",)} for x in f["collectible_map"]], key=lambda x: (x["group_name"], x["bit"]))
    out["stages"] = {k: v["n"] for k, v in f["stages"].items()}
    out["stage_log"] = sorted(f["stage_log"])
    out["flags_history"] = [{k: v for k, v in x.items() if k != "ts"} for x in f["flags_history"]]
    out["photos"] = sorted([{k: v for k, v in x.items() if k not in ("ts", "id")} for x in f["photos"]], key=lambda x: (x["name"], x["size"]))
    out["docs"] = sorted([{"path": d["path"], "fields": d["fields"], "file_size": d["file_size"], "file_kind": d["file_kind"]} for d in f["docs"]], key=lambda x: x["path"])
    out["scores"] = [{k: v for k, v in x.items() if k != "ts"} for x in f["scores"]]
    out["reports"] = [{k: v for k, v in x.items() if k not in ("ts", "file")} for x in f["reports"]]
    out["uploads"] = sorted([{k: v for k, v in x.items() if k not in ("ts", "id")} for x in f["uploads"]], key=lambda x: (x["size"], x["kind"]))
    return out

def test_final_compare():
    a = normalize_full(api_full(NATIVE["http"]))
    b = normalize_full(api_full(ORIG["http"]))
    for k in a:
        if a[k] != b[k]:
            check("compare." + k, False, "native=%s orig=%s" % (json.dumps(a[k], ensure_ascii=False)[:700], json.dumps(b[k], ensure_ascii=False)[:700]))
        else:
            check("compare." + k, True)

if __name__ == "__main__":
    for fn in (test_auth, test_appconfig, test_messaging, test_docs_and_upload, test_leaderboard, test_http_misc, test_dns, test_final_compare):
        print("\n=== %s ===" % fn.__name__)
        try:
            fn()
        except Exception as e:
            import traceback; traceback.print_exc()
            FAILS.append(fn.__name__ + " EXCEPTION " + repr(e))
    print("\nFAILURES:", len(FAILS))
    for f in FAILS[:40]:
        print(" -", f)
    sys.exit(1 if FAILS else 0)
