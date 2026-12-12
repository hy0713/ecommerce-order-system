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
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
SERVICES = {"user": 8081, "product": 8082, "order": 8083, "gateway": 8080}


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
    parser.add_argument("--compact", action="store_true", help="small local demo, not a production JVM profile")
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

    for port in [*SERVICES.values(), *([18000] if args.ai else []), *([5173] if args.web else [])]:
        with socket.socket() as s:
            s.bind(("127.0.0.1", port))
    options = ["--server.address=127.0.0.1"]
    if not args.nacos:
        options += ["--spring.cloud.nacos.discovery.enabled=false"]
        options += [f"--spring.cloud.discovery.client.simple.instances.shop-{name}[0].uri=http://127.0.0.1:{port}"
                    for name, port in SERVICES.items()]
    vm = ["-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Xss512k", "-Xms24m", "-Xmx160m"] if args.compact else ["-Xms32m", "-Xmx256m"]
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
        for _ in range(150):
            check()
            if not all("Started Shop" in (logs/f"{name}.log").read_text(encoding="utf8", errors="replace")
                       for name in SERVICES):
                time.sleep(1)
                continue
            try:
                with urlopen("http://127.0.0.1:8080/api/category/tree", timeout=3) as response:
                    if json.load(response)["code"] == 200:
                        if args.ai:
                            with urlopen("http://127.0.0.1:8080/api/agent/health", timeout=3) as health:
                                if not json.load(health)["data"]["healthy"]:
                                    time.sleep(1)
                                    continue
                        break
            except (OSError, ValueError, KeyError, TypeError):
                pass
            time.sleep(1)
        else:
            raise TimeoutError("Gateway did not become ready. See .run/")
        print("Shop ready at http://127.0.0.1:8080", flush=True)
        if args.web:
            web = ROOT/"shop-web"
            vite = web/"node_modules/vite/bin/vite.js"
            if not vite.exists():
                raise RuntimeError("Install web dependencies: npm --prefix shop-web ci")
            start("web", ["node", "--dns-result-order=ipv4first", str(vite), "--host", "127.0.0.1", "--strictPort"], web)
            for _ in range(30):
                check()
                try:
                    with urlopen("http://127.0.0.1:5173/api/category/tree", timeout=3) as response:
                        if json.load(response)["code"] == 200:
                            break
                except (OSError, ValueError):
                    pass
                time.sleep(1)
            else:
                raise TimeoutError("Web proxy unavailable. See .run/web.log")
            url = "http://127.0.0.1:5173/"
            print("Web:", url, flush=True)
            if args.desktop:
                check()
                (logs / "desktop.ready").touch()
                print("启动成功。请保留此窗口，退出时双击「一键停止」。", flush=True)
                if not os.environ.get("SHOP_NO_BROWSER"):
                    try:
                        os.startfile(url)
                    except OSError:
                        print("未能打开浏览器，请手动访问上方地址。", flush=True)
        if args.verify:
            from verify import verify
            verify(args.ai)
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
