#!/usr/bin/env python3
"""
Runs emoshi from its first start to its update, on the system this runs on, as a person's would: the built program is packed
as two versions, signed for by a key made here, and the older one is started with a home and a server of its own.

    updates.py

1. Not set up yet, it asks no server and does not have the system start it.
2. Set up without updates, it asks no server either.
3. Set up with both, it has the system start it, brings in the newer version, restarts as that, and that one settles.

On Linux the third goes by the tray: a tray of this script's own reads the menu and presses Restart in it. Elsewhere, where
no script can press a tray's menu, emoshi restarts by itself, as release.txt can ask of it (OwnUpdates.kt).

From the repository's root, once these were built: :emoshi-app:packagingToolJars with windowsDirectory, linuxDirectory or
macosApp. On Linux in a session of its own, dbus-run-session -- xvfb-run -a /usr/bin/python3 updates.py, with python3-gi.
On Windows it writes to the registry's Run key of whoever runs it, so only where emoshi is not in use, as in CI.
"""
import hashlib, http.server, json, os, pathlib, re, shutil, subprocess, sys, tempfile, threading, time

windows, mac = sys.platform == "win32", sys.platform == "darwin"
linux = not windows and not mac
system = "windows-x64" if windows else "macos-arm64" if mac else "linux-x64"
build = pathlib.Path("emoshi-app/build")
work = pathlib.Path(tempfile.mkdtemp(prefix="emoshi-updates-")).resolve()
home = work / "home"
java = str(pathlib.Path(os.environ["JAVA_HOME"]) / "bin/java") if "JAVA_HOME" in os.environ else "java"
OLD, NEW = "1.0.0", "1.1.0"
asked, pages = [], {}


def cli(*args, **more):
    return subprocess.run([java, "-cp", str(build / "tool/*"), "toolkit.packaging.Cli", *map(str, args)], check=True, stdout=subprocess.PIPE, text=True, **more)


class GitHub(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def do_GET(self):
        asked.append(self.path)
        body = pages.get(self.path.split("?")[0])
        part = re.fullmatch(r"bytes=(\d+)-(\d+)", self.headers.get("Range") or "")
        status = 404 if body is None else 200
        if body is not None and part:
            status, body = 206, body[int(part[1]):int(part[2]) + 1]
        self.send_response(status)
        self.send_header("Content-Length", str(len(body or b"")))
        self.end_headers()
        self.wfile.write(body or b"")

    def log_message(self, *args):
        pass


server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), GitHub)
threading.Thread(target=server.serve_forever, daemon=True).start()
address = f"http://127.0.0.1:{server.server_port}"
made = cli("release-key", "new", stderr=subprocess.PIPE)
key, public = made.stdout.strip(), re.search(r"public half: ([0-9a-f]{128})", made.stderr)[1]


def package(version):
    """emoshi as [version], as it ships: one file, or on a Mac its bundle."""
    into = work / version
    release = f"{version}\n{public}\n{address}\n" + ("" if linux else "restart\n")
    if mac:
        app = into / "emoshi.app"
        shutil.copytree(build / "program/macos/emoshi.app", app, symlinks=True)
        (app / "Contents/Resources/release.txt").write_text(release)
        subprocess.run(["codesign", "--force", "--sign", "-", str(app)], check=True)
        return app
    image = into / "image"
    shutil.copytree(build / ("program/windows" if windows else "program/linux"), image)
    (image / "release.txt").write_text(release)
    program = into / ("emoshi.exe" if windows else "emoshi-linux-x64")
    launcher, target = ("emoshi.dll", "windows-x86_64") if windows else ("emoshi", "linux-x86_64")
    cli("single-file", image, program, "--product", "emoshi", "--home", ".emoshi", "--launcher", launcher, "--system", target)
    return program


def released(program):
    """What a release has of [program]: the file itself, on a Mac a zip of the bundle."""
    if not mac:
        return program
    packed = program.parent / "emoshi-macos-arm64.zip"
    subprocess.run(["ditto", "-c", "-k", "--keepParent", str(program), str(packed)], check=True)
    return packed


old, new = package(OLD), package(NEW)
asset, manifest = released(new), work / "update.json"
cli("sign-release", manifest, "--program", "emoshi", "--version", NEW, "--public", public, f"{system}={asset}", input=key)
at = f"/isycat/emoshi/releases/download/release-{NEW}"
pages["/repos/isycat/emoshi/releases"] = json.dumps([{"tag_name": f"release-{NEW}", "assets": [{"name": "update.json"}]}]).encode()
pages[f"{at}/update.json"] = manifest.read_bytes()
pages[f"{at}/{asset.name}"] = asset.read_bytes()

apps = work / "apps of mine"
apps.mkdir()
program = apps / old.name
(shutil.copytree if mac else shutil.copy2)(old, program, **({"symlinks": True} if mac else {}))
executable = program / "Contents/MacOS/emoshi" if mac else program
(home / ".emoshi").mkdir(parents=True)
environment = {**os.environ, "HOME": str(home), "USERPROFILE": str(home)}
environment.pop("XDG_CONFIG_HOME", None)


def version():
    """The version in the program's place, by what its file is; None while it is neither."""
    def of(path):
        file = path / "Contents/Resources/release.txt" if mac else path
        return hashlib.sha256(file.read_bytes()).hexdigest() if file.exists() else None
    return {of(old): OLD, of(new): NEW}.get(of(program))


def settling():
    """Whether the version in place is still kept an eye on, with the one before it beside it."""
    return any("trying" in word.read_text() for word in apps.glob(".*.update"))


def started_with_system():
    """What the system starts as the person signs in, if emoshi asked it to."""
    if windows:
        import winreg
        try:
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Run") as run:
                return winreg.QueryValueEx(run, "emoshi")[0]
        except FileNotFoundError:
            return None
    entry = home / ("Library/LaunchAgents/com.isycat.emoshi.plist" if mac else ".config/autostart/emoshi.desktop")
    return entry.read_text() if entry.exists() else None


def end_all():
    """Ends every emoshi started here, one that restarted itself too."""
    if windows:
        subprocess.run(["taskkill", "/F", "/T", "/IM", "emoshi.exe"], capture_output=True)
    else:
        subprocess.run(["pkill", "-KILL", "-f", str(work)], capture_output=True)
    time.sleep(1)


def require(what, holds):
    print(("ok: " if holds else "FAILED: ") + what, flush=True)
    if holds:
        return
    for file in [*home.rglob("updates.txt"), *apps.glob(".*.update"), *work.glob("*.log")]:
        print(f"--- {file.name}\n{file.read_text(errors='replace')[-3000:]}")
    print("beside it:", sorted(file.name for file in apps.iterdir()), "startup:", started_with_system(), "asked:", asked)
    raise SystemExit(1)


def until(what, done, seconds):
    since = time.time()
    while not done() and time.time() - since < seconds:
        time.sleep(0.2)
    require(f"{what} ({time.time() - since:.0f} s)", done())


def start(settings):
    file = home / ".emoshi/settings.txt"
    file.write_text(settings) if settings else file.unlink(missing_ok=True)
    return subprocess.Popen([str(executable)], env=environment, stdout=open(work / "said.log", "ab"), stderr=subprocess.STDOUT)


class Tray:
    """A desktop's tray, which reads emoshi's menu and presses in it."""

    def __init__(self):
        import gi
        from gi.repository import Gio, GLib
        self.Gio, self.GLib, self.item = Gio, GLib, None
        self.bus = Gio.bus_get_sync(Gio.BusType.SESSION)
        node = Gio.DBusNodeInfo.new_for_xml('<node><interface name="org.kde.StatusNotifierWatcher"><method name="RegisterStatusNotifierItem"><arg type="s" direction="in"/></method></interface></node>')

        def called(bus, sender, path, interface, method, parameters, call):
            self.item = sender
            call.return_value(None)
        self.bus.register_object("/StatusNotifierWatcher", node.interfaces[0], called, None, None)
        Gio.bus_own_name_on_connection(self.bus, "org.kde.StatusNotifierWatcher", 0, None, None)
        threading.Thread(target=GLib.MainLoop().run, daemon=True).start()

    def call(self, method, parameters):
        return self.bus.call_sync(self.item, "/Menu", "com.canonical.dbusmenu", method, parameters, None, 0, 5000).unpack()

    def menu(self):
        """The menu's items by their names: the number of each, and whether it can be pressed."""
        if not self.item:
            return {}
        rows = self.call("GetLayout", self.GLib.Variant("(iias)", (0, -1, [])))[1][2]
        return {properties["label"]: (number, properties["enabled"]) for number, properties, _ in rows}

    def press(self, name):
        self.call("Event", self.GLib.Variant("(isvu)", (self.menu()[name][0], "clicked", self.GLib.Variant("i", 0), 0)))


AFTER_FIRST_LOOK = 9  # The first look for updates is 5 s after the start.
tray = Tray() if linux else None
before = started_with_system()
try:
    require("nothing of emoshi is in the way", before is None)

    first = start(None)
    time.sleep(AFTER_FIRST_LOOK)
    require("the first run stays, and waits for its answers", first.poll() is None)
    require("before them no server is asked, and the system does not start emoshi", not asked and started_with_system() is None)
    end_all()

    off = start("set up = true\nstart with system = false\nupdate automatically = false\n")
    time.sleep(AFTER_FIRST_LOOK)
    require("without automatic updates no server is asked, and without the other the system does not start emoshi", off.poll() is None and not asked and started_with_system() is None)
    if tray:
        require("the menu has nothing of updates", list(tray.menu()) == ["Open picker", "Preferences", "Quit"])
    end_all()

    on = start("set up = true\nstart with system = true\nupdate automatically = true\n")
    until("the newer version is in place", lambda: version() == NEW, 90)
    require("the system starts emoshi", str(executable) in (started_with_system() or ""))
    if tray:
        until("the menu says so", lambda: "Restart" in tray.menu(), 10)
        require("in words that cannot be pressed", tray.menu().get("Update pending, restart to apply", (0, True))[1] is False)
        earlier = tray.item
        tray.press("Restart")
    until("the older version ends to restart", lambda: on.poll() is not None, 30)
    until("the newer version runs, and is kept", lambda: not settling(), 60)
    if tray:
        until("it has its own menu in the tray", lambda: tray.item != earlier and list(tray.menu()) == ["Open picker", "Preferences", "Quit"], 10)
    require("the newer version is still in place", version() == NEW)
    require("nothing is left beside it", windows or not [file.name for file in apps.iterdir() if ".prev" in file.name or ".new" in file.name])
    print(f"updated from {OLD} to {NEW} on {system}")
finally:
    end_all()
    if windows and before is None and started_with_system():
        import winreg
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Run", 0, winreg.KEY_SET_VALUE) as run:
            winreg.DeleteValue(run, "emoshi")
    server.shutdown()
    shutil.rmtree(work, ignore_errors=True)
