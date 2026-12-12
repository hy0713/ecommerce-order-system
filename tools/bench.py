"""Fixed sequential workload over one HTTP connection through the gateway."""
from http.client import HTTPConnection
import json
import os
from concurrent.futures import ThreadPoolExecutor
import statistics
import subprocess
import time


def measure(pids):
    conn = HTTPConnection("127.0.0.1", 8080, timeout=12)
    headers = {"Content-Type": "application/json"}

    def call(path, body=None):
        conn.request("POST" if body else "GET", "/api/"+path, json.dumps(body) if body else None, headers)
        r = conn.getresponse()
        result = json.loads(r.read())
        if result.get("code") != 200:
            raise RuntimeError((path, result.get("message")))
        return result["data"]

    session = call("auth/login", {"username": "admin", "password": os.environ.get("SHOP_ADMIN_PASSWORD","123456")})
    headers["Authorization"] = "Bearer " + session["token"]
    for path in ("category/tree", "product/page?status=1&pageNum=1&pageSize=10", "order/stats"):
        samples = []
        for i in range(120):
            start = time.perf_counter()
            call(path)
            if i >= 20:
                samples.append((time.perf_counter()-start)*1000)
            time.sleep(.025)
        print(path, "ms median/p95", round(statistics.median(samples),2), round(sorted(samples)[94],2), flush=True)
    ids = ",".join(map(str, pids))
    cmd = f"(Get-Process -Id {ids} | Measure-Object WorkingSet64 -Sum).Sum"
    rss = int(subprocess.check_output(["powershell.exe", "-NoProfile", "-Command", cmd]))
    print("Java working set MiB", round(rss/1048576,1))
    # A separate, fixed-concurrency read test, without serial pacing.
    def browse(_):
        worker = HTTPConnection("127.0.0.1", 8080, timeout=10)
        try:
            for _ in range(100):
                worker.request("GET", "/api/product/page?status=1&pageNum=1&pageSize=10")
                reply = json.loads(worker.getresponse().read())
                if reply["code"] != 200 or not reply["data"]["records"]:
                    raise RuntimeError("Product read failed")
        finally:
            worker.close()

    with ThreadPoolExecutor(max_workers=4) as pool:
        start = time.perf_counter()
        list(pool.map(browse, range(4)))
        print("Product reads/sec (4 clients)", round(400/(time.perf_counter()-start),1))
    call("auth/logout", {"logout": True})
    conn.close()
