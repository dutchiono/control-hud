#!/usr/bin/env python3
"""Public Control HUD native setup smoke; all endpoints and credentials synthetic."""
from datetime import datetime, timedelta, timezone
from http.client import HTTPConnection
from contextlib import contextmanager
from pathlib import Path
import json
import re
import ssl
import socket
from urllib.request import Request, build_opener, HTTPSHandler, ProxyHandler
from urllib.error import HTTPError
import subprocess
import sys
import time
from xml.etree import ElementTree as ET

PORT = 18444
NODE_PORT = 18765
ORIGIN = "https://10.0.2.2:" + str(PORT)
TOKEN = ""
BAD = "b" * 64
REDIRECT = "c" * 64
RECOVERED = "Synthetic refreshed task"
UPGRADED = "Synthetic post-upgrade task"
PACKAGE = "app.controlhud.android"
APK, ROOT, DEVICE, *OLD = sys.argv[1:]
PREVIOUS = OLD[0] if OLD else None
ROOT = Path(ROOT)
NAME = "Synthetic AOSP task"
REQUEST_PATH = "/control-feed/tasks.json"

@contextmanager
def deployed_proxy():
    config = ROOT / "nginx.conf"
    config.write_text(f"""
pid {ROOT}/nginx.pid;
error_log {ROOT}/nginx.log;
events {{ worker_connections 32; }}
http {{
    access_log off;
    client_body_temp_path {ROOT}/nginx-body;
    proxy_temp_path {ROOT}/nginx-proxy;
    fastcgi_temp_path {ROOT}/nginx-fastcgi;
    uwsgi_temp_path {ROOT}/nginx-uwsgi;
    scgi_temp_path {ROOT}/nginx-scgi;
    server {{
        listen 127.0.0.1:{PORT} ssl;
        ssl_certificate {ROOT}/leaf.pem;
        ssl_certificate_key {ROOT}/leaf.key;
        location = /control-feed/tasks.json {{
            if ($http_authorization = 'Bearer {REDIRECT}') {{ return 302 /fixture-redirect-target; }}
            access_log off;
            proxy_cache off;
            proxy_set_header Authorization $http_authorization;
            proxy_pass http://127.0.0.1:{NODE_PORT};
        }}
        location = /fixture-redirect-target {{ return 418; }}
        location / {{ return 404; }}
    }}
}}
""")
    command = ["nginx", "-p", str(ROOT)+"/", "-c", str(config)]
    subprocess.run([*command, "-t"], check=True, capture_output=True, timeout=10)
    child = subprocess.Popen([*command, "-g", "daemon off;"], stdout=subprocess.DEVNULL,
                             stderr=subprocess.DEVNULL)
    try:
        for _ in range(50):
            assert child.poll() is None, "Nginx fixture stopped"
            try:
                with socket.create_connection(("127.0.0.1", PORT), timeout=.3):
                    break
            except OSError:
                time.sleep(.1)
        else:
            raise AssertionError("Nginx TLS fixture did not start")
        trusted = ssl.create_default_context(cafile=str(ROOT / "root.pem"))
        client = build_opener(ProxyHandler({}), HTTPSHandler(context=trusted))
        def probe(path, bearer=None):
            headers = {"Authorization": "Bearer "+bearer} if bearer else {}
            request = Request(f"https://127.0.0.1:{PORT}"+path, headers=headers)
            try:
                with client.open(request, timeout=5) as response:
                    return response.status, response.headers, response.read()
            except HTTPError as e:
                return e.code, e.headers, b""
        assert probe(REQUEST_PATH)[0] == probe(REQUEST_PATH, BAD)[0] == 401
        assert probe("/control-hud-phone.json", TOKEN)[0] == 404
        status, headers, body = probe(REQUEST_PATH, TOKEN)
        assert status == 200 and "no-store" in headers["Cache-Control"]
        assert json.loads(body)["tasks"][0]["title"] == NAME
        print("Exact Node feed behind documented Nginx TLS passed bearer, no-store and private path checks", flush=True)
        yield
    finally:
        child.terminate()
        child.wait(timeout=8)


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
    return any(node.get(key, "").strip().rstrip("›").rstrip().casefold() in expected
               for key in ("text", "content-desc"))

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
    tap_node(node)


def tap_node(node):
    points = [int(x) for x in re.findall(r"\d+", node.get("bounds", ""))]
    assert len(points) == 4 and points[0] < points[2] and points[1] < points[3], 'missing tap bounds'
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
def launch_blank():
    assert "Success" in adb("shell", "pm", "clear", PACKAGE)
    adb("shell", "am", "start", "-n", PACKAGE + "/.MainActivity")
    tap("Settings")
    wait_screen("Server not connected")


def manual(bearer, existing=False, invalid_origin=False):
    tap("Change server connection" if existing else "Connect")
    tap("Enter address and token")
    deadline = time.monotonic() + 20
    while time.monotonic() < deadline:
        nodes = screen()
        edits = [n for n in nodes if n.get("class") == "android.widget.EditText"]
        if len(edits) == 2:
            break
        time.sleep(.15)
    else:
        raise AssertionError("Manual address and token fields not present")
    tap_node(edits[0])
    if not existing:
        adb("shell", "input", "text", ORIGIN)
    elif invalid_origin:
        adb("shell", "input", "keyevent", "123")  # Move to the end of the saved origin.
        adb("shell", "input", "text", "/not-an-origin")
    # Focus traversal avoids tapping a row whose bounds move with the keyboard.
    adb("shell", "input", "keyevent", "61")  # Tab to the private token field.
    def token_focused():
        return any(n.get("class") == "android.widget.EditText" and
                   n.get("password") == "true" and n.get("focused") == "true"
                   for n in screen())
    if not token_focused():
        adb("shell", "input", "keyevent", "4")  # Hide the keyboard before using bounds.
        edits = [n for n in screen() if n.get("class") == "android.widget.EditText"]
        assert len(edits) == 2, "Manual token field not present after entering address"
        tap_node(edits[1])
    assert token_focused(), "Manual token field did not receive focus"
    adb("shell", "input", "text", bearer)
    tap("Connect")


def assert_denied():
    _, nodes = wait_screen("OK")
    assert any("did not accept" in n.get("text", "") for n in nodes)
    tap("OK")
    wait_screen("Server not connected")


def assert_paired():
    wait_screen("Server · Connected", "Server · Set up")
    tap("Work")
    wait_screen(NAME)


def publish_task(file, title, task_id, timestamp):
    pending = file.with_suffix(".new.json")
    pending.write_text(json.dumps({
        "version":1,"generatedAt":timestamp,
        "tasks":[{"id":task_id,"title":title,"status":"done"}],
    }))
    pending.replace(file)


with generated_setup() as (valid, invalid), deployed_proxy():
    if PREVIOUS:
        adb("install", "-t", PREVIOUS)
        launch_blank()
        manual(TOKEN)
        assert_paired()
        adb("install", "-r", "-t", APK)
        adb("shell", "am", "start", "-n", PACKAGE + "/.MainActivity")
        tap("Settings")
        wait_screen("Server · Connected")
        tasks = valid.parent / "tasks.json"
        instant = datetime.now(timezone.utc) + timedelta(seconds=1)
        publish_task(tasks, UPGRADED, "synthetic-upgraded",
                     instant.strftime("%Y-%m-%dT%H:%M:%SZ"))
        tap("Refresh")
        tap("Work")
        wait_screen(UPGRADED)
        print("In-place 1.3 to 1.4 upgrade retained the existing feed and fetched an uncached row", flush=True)
        publish_task(tasks, NAME, "synthetic-generated-setup", GENERATED_AT)
    else:
        adb("install", "-t", APK)
    for filename, path in [("hud-fixture-valid.json", valid), ("hud-fixture-reject.json", invalid)]:
        adb("push", str(path), "/sdcard/Download/" + filename)

    launch_blank()
    tap("Connect")
    show_file("hud-fixture-reject.json")
    assert_denied()
    tap("Connect")
    show_file("hud-fixture-valid.json")
    assert_paired()
    print("Native generated-file import: wrong bearer rejected, valid bearer rendered exact Node Work row", flush=True)

    launch_blank()
    manual(BAD)
    assert_denied()
    manual(TOKEN)
    assert_paired()
    print("Native manual pairing: fresh install refused wrong bearer, valid bearer rendered same exact Node Work row", flush=True)

    tap("Settings")
    manual(BAD, existing=True)
    _, nodes = wait_screen("Server connection unchanged")
    assert any("did not accept" in n.get("text", "") for n in nodes)
    tap("OK")
    wait_screen("Server · Connected")

    manual(REDIRECT, existing=True)
    _, nodes = wait_screen("Server connection unchanged")
    assert any("The feed redirected" in n.get("text", "") for n in nodes)
    tap("OK")
    wait_screen("Server · Connected")

    manual(BAD, existing=True, invalid_origin=True)
    _, nodes = wait_screen("Cancel")
    assert any(n.get("class") == "android.widget.EditText" and
               n.get("text", "").endswith("/not-an-origin") for n in nodes)
    tap("Cancel")
    wait_screen("Server · Connected")

    tasks = valid.parent / "tasks.json"
    timestamp = datetime.now(timezone.utc) + timedelta(seconds=1)
    pending = valid.parent / "tasks.new.json"
    pending.write_text(json.dumps({
        "version":1,"generatedAt":timestamp.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "tasks":[{"id":"synthetic-recovered","title":RECOVERED,"status":"done"}],
    }))
    pending.replace(tasks)
    tap("Refresh")
    tap("Work")
    wait_screen(RECOVERED)
    print("Known-good connection survived wrong bearer, redirect and malformed origin, then fetched a new row", flush=True)
