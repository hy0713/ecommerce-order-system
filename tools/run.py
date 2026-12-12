"""Run the local Java cluster. Ctrl+C shuts down only its own children."""
import argparse
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import time
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
SERVICES = {"user": 8081, "product": 8082, "order": 8083, "gateway": 8080}
COMPACT = ["-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Xss512k", "-Xms24m", "-Xmx160m"]
PROFILES = {
    "standard": ["-Xms32m", "-Xmx256m"],
    "compact": COMPACT,
    "lean": [*COMPACT, "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=25",
             "-XX:-ShrinkHeapInSteps", "-Dio.netty.allocator.maxOrder=7",
             "-Dio.netty.allocator.numDirectArenas=2", "-Dio.netty.allocator.numHeapArenas=2"],
}


def probe_port(port):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", port))
        return sock.getsockname()[1]


def web_port():
    for port in (5173, 15173):
        try:
            return probe_port(port)
        except OSError:
            print(f"网页端口 {port} 不可用，自动切换。", flush=True)
    return probe_port(0)


def wait_ready(check, url, valid, attempts, error, origin=None):
    request = Request(url, headers={"Origin": origin} if origin else {})
    for _ in range(attempts):
        check()
        try:
            with urlopen(request, timeout=3) as response:
                if valid(json.load(response)):
                    return
        except (OSError, ValueError, KeyError, TypeError):
            pass
        time.sleep(1)
    raise TimeoutError(error)


def local_env():
    env = os.environ.copy()
    env.update(MYSQL_HOST="127.0.0.1", MYSQL_PORT="13306",
               MYSQL_PASSWORD=env.get("SHOP_DB_PASSWORD", "local-shop-demo"),
               REDIS_HOST="127.0.0.1", REDIS_PORT="16379", RABBITMQ_PORT="15673",
               RABBITMQ_HOST="127.0.0.1", AGENT_URI="http://127.0.0.1:18000")
    env.setdefault("SHOP_ADMIN_PASSWORD", "123456")
    env.setdefault("JWT_SECRET", secrets.token_hex(32))
    env.setdefault("INTERNAL_TOKEN", secrets.token_hex(32))
    return env


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--project", default="backend")
    parser.add_argument("--nacos", action="store_true")
    parser.add_argument("--ai", action="store_true")
    parser.add_argument("--web", action="store_true")
    parser.add_argument("--desktop", action="store_true")
    parser.add_argument("--bench", action="store_true")
    profile = parser.add_mutually_exclusive_group()
    profile.add_argument("--compact", dest="profile", action="store_const", const="compact")
    profile.add_argument("--lean", dest="profile", action="store_const", const="lean")
    parser.set_defaults(profile="standard")
    parser.add_argument("--verify", action="store_true")
    args = parser.parse_args()
    env = local_env()
    if args.verify and not __debug__:
        parser.error("Verification needs Python assertions enabled")
    java = str(Path(env["JAVA_HOME"])/"bin"/"java") if env.get("JAVA_HOME") else shutil.which("java")
    logs = ROOT/".run"
    logs.mkdir(exist_ok=True)
    processes = {}

    def start(name, cmd, cwd=ROOT):
        with (logs/f"{name}.log").open("wb") as log:
            processes[name] = subprocess.Popen(cmd, env=env, cwd=cwd, stdout=log, stderr=subprocess.STDOUT)

    def check():
        if args.desktop and (logs / "stop.request").exists():
            raise KeyboardInterrupt
        for name, proc in processes.items():
            if proc.poll() is not None:
                raise RuntimeError(f"{name} stopped. Check .run/{name}.log")

    for port in [*SERVICES.values(), *([18000] if args.ai else [])]:
        try:
            probe_port(port)
        except OSError as exc:
            raise RuntimeError(f"服务端口 {port} 已被占用或被系统保留，请检查后重试。") from exc
    if args.web:
        selected = web_port()
        env["SHOP_WEB_PORT"] = str(selected)
        origin = f"http://127.0.0.1:{selected}"
    options = ["--server.address=127.0.0.1"]
    if not args.nacos:
        options += ["--spring.cloud.nacos.discovery.enabled=false"]
        options += [f"--spring.cloud.discovery.client.simple.instances.shop-{name}[0].uri=http://127.0.0.1:{port}"
                    for name, port in SERVICES.items()]
    vm = PROFILES[args.profile]
    print("JVM:", args.profile, flush=True)
    try:
        for name in SERVICES:
            target = ROOT/args.project/f"shop-{name}"/"target"
            jar, = target.glob("shop-*.jar")
            start(name, [java, f"-Dcsp.sentinel.log.dir={logs}/sentinel", f"-Duser.home={logs}", "-Dfile.encoding=UTF-8", "-Duser.timezone=Asia/Shanghai",
                         "-XX:ActiveProcessorCount=4", *vm, "-jar", str(jar), *options])
        if args.ai:
            import sys
            if args.verify:
                env["LLM_API_KEY"] = ""
                env["SHOP_VERIFY"] = "1"
            env.update(REDIS_PORT="16380", APP_PORT="18000", APP_HOST="127.0.0.1")
            start("ai", [sys.executable, "-m", "uvicorn", "app.main:app", "--port", "18000"], ROOT/"assistant")
        pending = set(SERVICES)
        for _ in range(150):
            check()
            pending = {name for name in pending if "Started Shop" not in
                       (logs/f"{name}.log").read_text(encoding="utf8", errors="replace")}
            if not pending:
                break
            time.sleep(1)
        else:
            raise TimeoutError(f"启动超时，请检查 .run/ 下的日志：{', '.join(sorted(pending))}")
        wait_ready(check, "http://127.0.0.1:8080/api/category/tree", lambda r: r["code"] == 200,
                   60, "Gateway unavailable. See .run/gateway.log")
        if args.ai:
            wait_ready(check, "http://127.0.0.1:8080/api/agent/health", lambda r: r["data"]["healthy"],
                       150, "Assistant unavailable. See .run/ai.log")
        print("Shop ready at http://127.0.0.1:8080", flush=True)
        if args.web:
            web = ROOT/"shop-web"
            vite = web/"node_modules/vite/bin/vite.js"
            if not vite.exists():
                raise RuntimeError("Install web dependencies: npm --prefix shop-web ci")
            start("web", ["node", "--dns-result-order=ipv4first", str(vite), "--host", "127.0.0.1",
                          "--port", str(selected), "--strictPort"], web)
            wait_ready(check, origin + "/api/category/tree", lambda r: r["code"] == 200,
                       30, "Web proxy unavailable. See .run/web.log and CORS_ALLOWED_ORIGINS.", origin)
            url = origin + "/"
            with urlopen(Request(url, headers={"Accept": "text/html"}), timeout=5) as page:
                if b'id="app"' not in page.read():
                    raise RuntimeError("Web entry page unavailable. See .run/web.log")
            print("Web:", url, flush=True)
            if args.desktop:
                check()
                marker = logs / "desktop.tmp"
                marker.write_text(str(selected), encoding="ascii")
                marker.replace(logs / "desktop.ready")
                print("启动成功。请保留此窗口，退出时双击「一键停止」。", flush=True)
                if not os.environ.get("SHOP_NO_BROWSER"):
                    try:
                        os.startfile(url)
                    except OSError:
                        print("未能打开浏览器，请手动访问上方地址。", flush=True)
        if args.verify:
            from verify import verify
            verify(args.ai, selected if args.web else None)
        elif args.bench:
            from bench import measure
            measure([processes[name].pid for name in SERVICES])
        else:
            while True:
                check()
                time.sleep(1)
    except KeyboardInterrupt:
        pass
    finally:
        if args.desktop:
            (logs / "desktop.ready").unlink(missing_ok=True)
        for proc in processes.values():
            if proc.poll() is None:
                proc.terminate()
        for proc in processes.values():
            proc.wait()


if __name__ == "__main__":
    main()
