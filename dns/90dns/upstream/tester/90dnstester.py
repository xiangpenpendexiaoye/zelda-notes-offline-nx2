#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.8"
# dependencies = ["dnspython>=2.0"]
# ///
import json
import sys
import urllib.request
from typing import List

try:
    from dns import resolver  # dnspython
except ModuleNotFoundError:
    print("You need dnspython to use this script.")
    print("Run it with 'uv run 90dnstester.py' to have it installed automatically,")
    print("or run 'pip install dnspython' to install it.")
    sys.exit(1)

print("90DNS Tester by aveao/AveSatanas, released under GPLv2.")

dns_servers = ["163.172.141.219", "207.246.121.77"]

# Initialize resolver, set up the DNS servers
dns_resolver = resolver.Resolver()

# Define a basic dataset, with a list of the most important domains
test_dataset = {
    # Nintendo
    "nintendo.net": ["127.0.0.1"],
    "sun.hac.lp1.d4c.nintendo.net": ["127.0.0.1"],
    "nintendo.com": ["127.0.0.1"],
    "ctest.cdn.nintendo.net": ["207.246.121.77", "95.216.149.205", "163.172.141.219"],
    "conntest.nintendowifi.net": ["207.246.121.77", "95.216.149.205", "163.172.141.219"],
    # PS4
    "gs2.sonycoment.loris-e.llnwd.net": ["127.0.0.1"],
    "gs2.ww.prod.dl.playstation.net.edgesuite.net": ["127.0.0.1"],
    "heu01.ps4.update.playstation.net": ["127.0.0.1"],
    "sie-rd.com": ["127.0.0.1"],
    "sonyentertainmentnetwork.com": ["127.0.0.1"],
    "scea.com": ["127.0.0.1"],
    "playstation.com": ["127.0.0.1"],
    "get.net.playstation.net": ["127.0.0.1"],
    "post.net.playstation.net": ["127.0.0.1"],
    "ena.net.playstation.net": ["127.0.0.1"],
    "update.net.playstation.net": ["127.0.0.1"],
    "manuals.playstation.net": ["127.0.0.1"],
    # Test domain
    "90dns.test": ["207.246.121.77", "95.216.149.205", "163.172.141.219"],
    # testing
    "whatever.cdn.nintendo.net": ["127.0.0.1"],
    # Switch 2
    "api-ipv6.p01.lp1.ctest.srv.nintendo.net": ["207.246.121.77", "95.216.149.205", "163.172.141.219"],
    "api.p01.lp1.ctest.srv.nintendo.net": ["207.246.121.77", "95.216.149.205", "163.172.141.219"],
    "ctest-dl.p01.lp1.ctest.srv.nintendo.net": ["207.246.121.77", "95.216.149.205", "163.172.141.219"],
    "ctest-ul.p01.lp1.ctest.srv.nintendo.net": ["207.246.121.77", "95.216.149.205", "163.172.141.219"],
    "ctest.p01.ctest.srv.nintendo.net": ["207.246.121.77", "95.216.149.205", "163.172.141.219"],
    "accounts.nintendo.com": ["127.0.0.1"],
    "api.p01.lp1.nega.srv.nintendo.net": ["127.0.0.1"],
    "app.lp1.five.nintendo.net": ["127.0.0.1"],
    "aqua.p01.lp1.d4c.srv.nintendo.net": ["127.0.0.1"],
    "atum.p01.lp1.d4c.srv.nintendo.net": ["127.0.0.1"],
    "c-lp1.accounts.nintendo.com": ["127.0.0.1"],
    "capi.lp1.op2.nintendo.net": ["127.0.0.1"],
    "cdn-image-e0d67c509fb203858ebcb2fe3f88c2aa.baas.nintendo.com": ["127.0.0.1"],
    "cdn.accounts.nintendo.com": ["127.0.0.1"],
    "data.p01.lp1.bcat.srv.nintendo.net": ["127.0.0.1"],
    "dragons.p01.lp1.dragons.nintendo.net": ["127.0.0.1"],
    "dragonst.p01.lp1.dragons.nintendo.net": ["127.0.0.1"],
    "e0d67c509fb203858ebcb2fe3f88c2aa.baas.nintendo.com": ["127.0.0.1"],
    "enishi.p01.lp1.idobata.srv.nintendo.net": ["127.0.0.1"],
    "fro-2.p01.lp1.penne.srv.nintendo.net": ["127.0.0.1"],
    "ginmaku-3-67-221-22.p01.lp1.idobata.srv.nintendo.net": ["127.0.0.1"],
    "gw.p01.lp1.vermillion.srv.nintendo.net": ["127.0.0.1"],
    "list.p01.lp1.bcat.srv.nintendo.net": ["127.0.0.1"],
    "lp1.nso.nintendo.net": ["127.0.0.1"],
    "nega-lp1-upload.s3.us-east-1.amazonaws.com": ["127.0.0.1"],
    "nemof.p01.lp1.nemo.srv.nintendo.net": ["127.0.0.1"],
    "nncs1.p01.lp1.n.n.srv.nintendo.net": ["127.0.0.1"],
    "nncs2.p01.lp1.n.n.srv.nintendo.net": ["127.0.0.1"],
    "p01.lp1.savanna.srv.nintendo.net": ["127.0.0.1"],
    "p01.lp1.znma.srv.nintendo.net": ["127.0.0.1"],
    "pushmo.p01.lp1.eshop.nintendo.net": ["127.0.0.1"],
    "receive.p01.lp1.dg.srv.nintendo.net": ["127.0.0.1"],
    "receive.p01.lp1.er.srv.nintendo.net": ["127.0.0.1"],
    "scsi-upload-lp1.s3.us-west-2.amazonaws.com": ["127.0.0.1"],
    "storage.p01.lp1.scsi.srv.nintendo.net": ["127.0.0.1"],
    "sun.p01.lp1.d4c.srv.nintendo.net": ["127.0.0.1"],
    "superfly.p01.lp1.d4c.srv.nintendo.net": ["127.0.0.1"],
    "t-dce9377b-lp1.lp1.t.npln.srv.nintendo.net": ["127.0.0.1"],
    "tigers.p01.lp1.dragons.nintendo.net": ["127.0.0.1"],
    "val.p01.lp1.penne.srv.nintendo.net": ["127.0.0.1"],
    "veer.p01.lp1.d4c.srv.nintendo.net": ["127.0.0.1"]
}

test_dataset_ipv6 = {
    # Nintendo
    "nintendo.net": ["::"],
    "sun.hac.lp1.d4c.nintendo.net": ["::"],
    "nintendo.com": ["::"],
    # PS4
    "gs2.sonycoment.loris-e.llnwd.net": ["::"],
    "gs2.ww.prod.dl.playstation.net.edgesuite.net": ["::"],
    "heu01.ps4.update.playstation.net": ["::"],
    "sie-rd.com": ["::"],
    "sonyentertainmentnetwork.com": ["::"],
    "scea.com": ["::"],
    "playstation.com": ["::"],
    "get.net.playstation.net": ["::"],
    "post.net.playstation.net": ["::"],
    "ena.net.playstation.net": ["::"],
    "update.net.playstation.net": ["::"],
    "manuals.playstation.net": ["::"],
    # Test domain
    "90dns.test": ["2a01:4f9:c010:dcb::1", "2001:19f0:5:2328:5400:2ff:fe30:3d53"],
    # testing
    "whatever.cdn.nintendo.net": ["::"],
    # Switch 2
    "api-ipv6.p01.lp1.ctest.srv.nintendo.net": ["2a01:4f9:c010:dcb::1", "2001:19f0:5:2328:5400:2ff:fe30:3d53"],
    "api.p01.lp1.ctest.srv.nintendo.net": ["2a01:4f9:c010:dcb::1", "2001:19f0:5:2328:5400:2ff:fe30:3d53"],
    "ctest-dl.p01.lp1.ctest.srv.nintendo.net": ["2a01:4f9:c010:dcb::1", "2001:19f0:5:2328:5400:2ff:fe30:3d53"],
    "ctest-ul.p01.lp1.ctest.srv.nintendo.net": ["2a01:4f9:c010:dcb::1", "2001:19f0:5:2328:5400:2ff:fe30:3d53"],
    "ctest.p01.ctest.srv.nintendo.net": ["2a01:4f9:c010:dcb::1", "2001:19f0:5:2328:5400:2ff:fe30:3d53"],
    "accounts.nintendo.com": ["::"],
    "api.p01.lp1.nega.srv.nintendo.net": ["::"],
    "app.lp1.five.nintendo.net": ["::"],
    "aqua.p01.lp1.d4c.srv.nintendo.net": ["::"],
    "atum.p01.lp1.d4c.srv.nintendo.net": ["::"],
    "c-lp1.accounts.nintendo.com": ["::"],
    "capi.lp1.op2.nintendo.net": ["::"],
    "cdn-image-e0d67c509fb203858ebcb2fe3f88c2aa.baas.nintendo.com": ["::"],
    "cdn.accounts.nintendo.com": ["::"],
    "data.p01.lp1.bcat.srv.nintendo.net": ["::"],
    "dragons.p01.lp1.dragons.nintendo.net": ["::"],
    "dragonst.p01.lp1.dragons.nintendo.net": ["::"],
    "e0d67c509fb203858ebcb2fe3f88c2aa.baas.nintendo.com": ["::"],
    "enishi.p01.lp1.idobata.srv.nintendo.net": ["::"],
    "fro-2.p01.lp1.penne.srv.nintendo.net": ["::"],
    "ginmaku-3-67-221-22.p01.lp1.idobata.srv.nintendo.net": ["::"],
    "gw.p01.lp1.vermillion.srv.nintendo.net": ["::"],
    "list.p01.lp1.bcat.srv.nintendo.net": ["::"],
    "lp1.nso.nintendo.net": ["::"],
    "nega-lp1-upload.s3.us-east-1.amazonaws.com": ["::"],
    "nemof.p01.lp1.nemo.srv.nintendo.net": ["::"],
    "nncs1.p01.lp1.n.n.srv.nintendo.net": ["::"],
    "nncs2.p01.lp1.n.n.srv.nintendo.net": ["::"],
    "p01.lp1.savanna.srv.nintendo.net": ["::"],
    "p01.lp1.znma.srv.nintendo.net": ["::"],
    "pushmo.p01.lp1.eshop.nintendo.net": ["::"],
    "receive.p01.lp1.dg.srv.nintendo.net": ["::"],
    "receive.p01.lp1.er.srv.nintendo.net": ["::"],
    "scsi-upload-lp1.s3.us-west-2.amazonaws.com": ["::"],
    "storage.p01.lp1.scsi.srv.nintendo.net": ["::"],
    "sun.p01.lp1.d4c.srv.nintendo.net": ["::"],
    "superfly.p01.lp1.d4c.srv.nintendo.net": ["::"],
    "t-dce9377b-lp1.lp1.t.npln.srv.nintendo.net": ["::"],
    "tigers.p01.lp1.dragons.nintendo.net": ["::"],
    "val.p01.lp1.penne.srv.nintendo.net": ["::"],
    "veer.p01.lp1.d4c.srv.nintendo.net": ["::"]
}


def compare_dns(domain_to_test: str, expected_ips: List[str], query_type: str = "A"):
    # Query a domain's A/AAAA records, convert results to strings
    # and check if it's in the list of expected IPs
    try:
        dns_results = dns_resolver.resolve(domain_to_test, query_type)
        for dns_result in dns_results:
            if str(dns_result) not in expected_ips:
                dns_results_str = [str(dns_res_raw) for dns_res_raw in list(dns_results)]
                print(f"Got results {dns_results_str} from {domain_to_test}.")
                return False
        return True
    except (resolver.NoAnswer, resolver.NXDOMAIN):
        # No answer or no domain, fail
        return ""


def lookup_isp():
    # Find the ASN (and country) this network's traffic comes from, so reports
    # of failures can be matched to ISPs. Returns e.g. "AS15943 (DE)" or None.
    request = urllib.request.Request(
        "https://ipdata.top/json", headers={"User-Agent": "90DNS-Tester", "Accept": "application/json"}
    )
    try:
        with urllib.request.urlopen(request, timeout=4) as response:
            data = json.load(response)
        asn = int(data.get("asn", 0))
    except (OSError, ValueError, TypeError, AttributeError):
        return None
    if asn <= 0:
        return None
    country = data.get("country")
    return f"AS{asn} ({country})" if country else f"AS{asn}"


isp = lookup_isp()
print(f"Your network: {isp}\n" if isp else "Your network: couldn't look up the ASN.\n")

print("Starting tests now.\n")

any_failed = False

for dns_server in dns_servers:
    print(f"Testing {dns_server}:")
    dns_resolver.nameservers = [dns_server]

    test_successes = 0
    for test_domain, expected_ips in test_dataset.items():
        if not (compare_dns(test_domain, expected_ips, "A")):
            print(f"Incorrect records detected on {test_domain} (IPv4).")
            any_failed = True
        else:
            test_successes += 1
            print(f"All good on {test_domain} (IPv4).")

    print(f"\n{test_successes}/{len(test_dataset)} IPv4 queries had the expected result.\n")

    test_successes = 0
    for test_domain, expected_ips in test_dataset_ipv6.items():
        if not (compare_dns(test_domain, expected_ips, "AAAA")):
            print(f"Incorrect records detected on {test_domain} (IPv6).")
            any_failed = True
        else:
            test_successes += 1
            print(f"All good on {test_domain} (IPv6).")

    print(f"\n{test_successes}/{len(test_dataset_ipv6)} IPv6 queries had the expected result.\n")

# If all tests succeeded, notify user of that.
if not any_failed:
    print("It should be safe to use 90DNS on this network.")
else:
    print(
        """It is NOT safe to use 90DNS on this network.
Try setting up your own 90DNS instance:
https://gitlab.com/a/90dns/blob/master/SELFHOST.md"""
    )
