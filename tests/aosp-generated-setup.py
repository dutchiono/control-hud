#!/usr/bin/env python3
"""Public Control HUD native setup smoke; all endpoints and credentials synthetic."""
from datetime import datetime, timezone
from http.client import HTTPConnection
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from contextlib import contextmanager
from pathlib import Path
import json
import re
import ssl
import subprocess
import sys
from threading import Thread
import time
from xml.etree import ElementTree as ET

PORT = 18444
NODE_PORT = 18765
ORIGIN = "https://10.0.2.2:" + str(PORT)
TOKEN = ""
BAD = "b" * 64
PACKAGE = "app.controlhud.android"
APK, ROOT, DEVICE = sys.argv[1:]
ROOT = Path(ROOT)
RESULTS = []
NAME = "Synthetic AOSP task"
REQUEST_PATH = "/control-feed/tasks.json"

class Fixture(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def do_GET(self):
        if self.path != REQUEST_PATH:
            RESULTS.append("wrong-route")
            self.send_error(404)
            return
        node = HTTPConnection("127.0.0.1", NODE_PORT, timeout=4)
        try:
            token = self.headers.get("Authorization")
            node.request("GET", self.path, headers={"Authorization": token} if token is not None else {})
            response = node.getresponse()
            status = response.status
            body = response.read()
        finally:
            node.close()
        RESULTS.append({200:"accepted",401:"denied"}.get(status,"unexpected-node-status"))
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        RESULTS.append("unexpected-post")
        self.send_error(405)

def adb(*args, allow_error=False):
    result = subprocess.run(["adb", "-s", DEVICE, *args], text=True,
                            capture_output=True, timeout=35)
    if result.returncode and not allow_error:
        raise RuntimeError(f"ADB command failed: {args[0]} {args[1:2]}: {result.stderr.strip()}")
    return result.stdout

def screen():
    adb("shell", "uiautomator", "dump", "/sdcard/hud-synthetic-ui.xml", allow_error=True)
    xml = adb("exec-out", "cat", "/sdcard/hud-synthetic-ui.xml", allow_error=True)
    try:
        return list(ET.fromstring(xml).iter("node"))
    except ET.ParseError:
        return []

def visible(node, options):
    expected = {name.casefold() for name in options}
    return any(node.get(key, "").casefold() in expected for key in ("text", "content-desc"))

def wait_screen(*options, timeout=30):
    until = time.monotonic() + timeout
    while time.monotonic() < until:
        nodes = screen()
        for node in nodes:
            if visible(node, options):
                return node, nodes
        time.sleep(.15)
    names = {n.get("text", "") for n in screen() if n.get("text") not in (None, "", TOKEN, BAD)}
    raise AssertionError(f"Missing native control {options}: visible labels {sorted(names)}")

def tap(*options):
    node, _ = wait_screen(*options)
    points = [int(x) for x in re.findall(r"\d+", node.get("bounds", ""))]
    assert len(points) == 4 and points[0] < points[2] and points[1] < points[3], options
    adb("shell", "input", "tap", str((points[0]+points[2])//2), str((points[1]+points[3])//2))

def show_file(filename):
    tap("Import setup file (fastest)")
    nodes = screen()
    if not any(visible(n, (filename,)) for n in nodes):
        tap("Show roots", "Open navigation drawer")
        tap("Downloads", "Download")
    tap(filename)
    _, nodes = wait_screen("Review connection")
    assert any(ORIGIN in n.get("text", "") for n in nodes), "review omits test origin"
    assert all(TOKEN not in n.get("text", "") and BAD not in n.get("text", "") for n in nodes)
    tap("Connect")

@contextmanager
def generated_setup():
    global TOKEN
    folder=ROOT / "generated"
    subprocess.run(["node","server/setup.mjs",ORIGIN,"--dir",str(folder),"--port",str(NODE_PORT)],
                   check=True,capture_output=True,timeout=15)
    valid=folder / "control-hud-phone.json"
    payload=json.loads(valid.read_text())
    assert payload["version"]==1 and payload["feedOrigin"]==ORIGIN
    TOKEN=payload["feedToken"]
    assert re.fullmatch(r"[a-f0-9]{64}",TOKEN) and TOKEN!=BAD
    assert valid.stat().st_mode & 0o777 == 0o600
    tasks=folder / "tasks.json"
    original=json.loads(tasks.read_text())
    assert original["tasks"]==[]
    tasks.write_text(json.dumps({
        "version":1,"generatedAt":GENERATED_AT,
        "tasks":[{"id":"synthetic-generated-setup","title":NAME,"status":"done"}],
    }))
    invalid=folder / "wrong-token.json"
    invalid.write_text(json.dumps({**payload,"feedToken":BAD}))
    invalid.chmod(0o600)
    child=subprocess.Popen(["node","--env-file="+str(folder/"feed.env"),"server/feed.mjs"],
                           stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    try:
        for _ in range(30):
            conn=HTTPConnection("127.0.0.1",NODE_PORT,timeout=.5)
            try:
                conn.request("GET",REQUEST_PATH)
                if conn.getresponse().status==401:
                    break
            except OSError:
                pass
            finally:
                conn.close()
            assert child.poll() is None, "fixture feed exited"
            time.sleep(.1)
        else:
            raise AssertionError("fixture feed was not ready")
        yield valid, invalid
    finally:
        child.terminate()
        child.wait(timeout=8)

GENERATED_AT = datetime.fromtimestamp(int(adb("shell", "date", "+%s").strip()),
                                     timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
with generated_setup() as (valid, invalid), ThreadingHTTPServer(("127.0.0.1", PORT), Fixture) as server:
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(ROOT / "leaf.pem", ROOT / "leaf.key")
    server.socket = context.wrap_socket(server.socket, server_side=True)
    Thread(target=server.serve_forever, daemon=True).start()
    adb("install", "-t", APK)
    assert "Success" in adb("shell", "pm", "clear", PACKAGE)
    for filename, path in [("hud-fixture-valid.json", valid), ("hud-fixture-reject.json", invalid)]:
        adb("push", str(path), "/sdcard/Download/" + filename)
    adb("shell", "am", "start", "-n", PACKAGE + "/.MainActivity")
    tap("Settings")
    wait_screen("Server not connected")
    assert not RESULTS, "clean launch attempted a feed request"
    print("AOSP fresh install: no feed configured or contacted", flush=True)
    tap("Connect")
    show_file("hud-fixture-reject.json")
    _, reject_nodes = wait_screen("OK")
    assert any("did not accept" in n.get("text", "") for n in reject_nodes)
    assert RESULTS == ["denied"], RESULTS
    tap("OK")
    wait_screen("Server not connected")
    print("Native import displayed HTTPS destination, rejected fixture token with HTTP 401, did not save it", flush=True)
    tap("Connect")
    show_file("hud-fixture-valid.json")
    wait_screen("Server · Connected", "Server · Set up")
    assert "accepted" in RESULTS, RESULTS
    tap("Work")
    wait_screen(NAME)
    assert all(x in {"accepted", "denied"} for x in RESULTS), RESULTS
    print("Native import accepted the original CLI-generated file, connected to real local Node feed, and rendered the synthetic Work row", flush=True)
