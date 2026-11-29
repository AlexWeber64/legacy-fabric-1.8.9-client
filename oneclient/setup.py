#!/usr/bin/env python3
"""Rebuild the 1.8.9 OneClient + AxolotlClient instance for Prism Launcher on a new PC.

It creates one new Prism instance (default name "1.8.9-oneclient") from the files next to this script:

  mods.json      every mod and resource pack to download (URL and sha1 pinned), checked after the download
  instance/      the Prism version patches and component list (Ornithe, Fabric Loader 0.20.1, LWJGL 2)
  mods/          the add-on jar built from this repository
  config/ ...    the game settings (no accounts, API keys, server list or chat logs)

Nothing outside the new instance folder is touched. It refuses to overwrite an existing instance.

Usage:
  python3 setup.py                         find Prism and Java 25 by itself
  python3 setup.py --prism DIR --java PATH name them (DIR holds "instances" and "java")
  python3 setup.py --update                refresh the mods and the add-on jar of an existing instance
  python3 setup.py --config                put these settings over an existing instance's (HUDs, key binds,
                                           mod and Extras settings); the replaced files are saved first, and the
                                           instance keeps its own API keys and last server

To bring newer settings from your main PC into this folder, see export_config.py.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.request

if sys.version_info < (3, 8):
    sys.exit("Python 3.8 or newer is needed (this is " + sys.version.split()[0] + ")")

HERE = os.path.dirname(os.path.abspath(__file__))
JVM_ARGS = "-Dfabric.fixPackageAccess=true -Dfabric.gameVersion=1.8.9 -XX:-UseBASE64Intrinsics"
SERVER_AUTH = "1.3.6.1.5.5.7.3.1"


def make_ssl_context():
    """HTTPS checks against the system's certificates too, not only Python's own list.

    On Windows, Python does not read the Windows certificate store by itself, so antivirus "HTTPS scanning", a VPN or
    a company proxy (each with its own root certificate in Windows) made every download fail. The check stays on.
    """
    try:
        import truststore  # optional: pip install truststore
        return truststore.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    except ImportError:
        pass
    ctx = ssl.create_default_context()
    if os.name == "nt":
        for store in ("ROOT", "CA"):
            try:
                for cert, encoding, trust in ssl.enum_certificates(store):
                    if encoding == "x509_asn" and (trust is True or (isinstance(trust, set) and SERVER_AUTH in trust)):
                        try:
                            ctx.load_verify_locations(cadata=ssl.DER_cert_to_PEM_cert(cert))
                        except ssl.SSLError:
                            pass  # one unreadable certificate does not stop the others
            except OSError:
                pass
    return ctx


SSL_CONTEXT = make_ssl_context()


def prism_candidates():
    home = os.path.expanduser("~")
    return [
        os.path.join(home, ".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher"),  # Flatpak
        os.path.join(home, ".local/share/PrismLauncher"),
        os.path.join(home, "Library/Application Support/PrismLauncher"),
        os.path.join(os.environ.get("APPDATA", "\0"), "PrismLauncher"),
    ]


def find_prism(given):
    if given:
        return given
    for c in prism_candidates():
        if os.path.isdir(os.path.join(c, "instances")):
            return c
    sys.exit("Prism Launcher's data folder was not found. Start Prism once, or pass --prism DIR "
             "(the folder that contains 'instances').")


def java_major(java):
    try:
        out = subprocess.run([java, "-version"], capture_output=True, text=True, timeout=20).stderr
        first = out.split('"')[1]
        return int(first.split(".")[0]) if not first.startswith("1.") else int(first.split(".")[1])
    except (OSError, IndexError, ValueError, subprocess.SubprocessError):
        return 0


def find_java(given, prism):
    exe = "java.exe" if os.name == "nt" else "java"
    cands = [given] if given else []
    jdir = os.path.join(prism, "java")
    if os.path.isdir(jdir):
        cands += [os.path.join(jdir, d, "bin", exe) for d in sorted(os.listdir(jdir))]
    if os.environ.get("JAVA_HOME"):
        cands.append(os.path.join(os.environ["JAVA_HOME"], "bin", exe))
    if shutil.which("java"):
        cands.append(shutil.which("java"))
    for c in cands:
        if c and os.path.isfile(c) and java_major(c) == 25:
            return c
    return None


def sha1_of(path):
    h = hashlib.sha1()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def download(entry, out):
    if os.path.exists(out) and sha1_of(out) == entry["sha1"]:
        return "have"
    os.makedirs(os.path.dirname(out), exist_ok=True)
    req = urllib.request.Request(entry["url"], headers={"User-Agent": "instance-setup"})
    for attempt in range(1, 4):
        try:
            with urllib.request.urlopen(req, timeout=60, context=SSL_CONTEXT) as r, open(out + ".part", "wb") as w:
                shutil.copyfileobj(r, w)
            break
        except urllib.error.URLError as e:
            if isinstance(e.reason, ssl.SSLCertVerificationError):
                sys.exit("HTTPS certificate check failed for " + entry["url"] + ".\nThis is usually antivirus "
                         "'HTTPS scanning' or a VPN or proxy. Run 'pip install truststore' and try again, or pause "
                         "that feature while the setup runs.")
            if attempt == 3:
                sys.exit("download failed for " + entry["url"] + ": " + str(e.reason) + "\nCheck the internet "
                         "connection and run the setup again; it starts over.")
        except OSError as e:
            if attempt == 3:
                sys.exit("download failed for " + entry["url"] + ": " + str(e) + "\nCheck the internet "
                         "connection and run the setup again; it starts over.")
        print("   download failed, trying again (%d of 3)" % (attempt + 1), flush=True)
        time.sleep(3 * attempt)
    if sha1_of(out + ".part") != entry["sha1"]:
        os.remove(out + ".part")
        sys.exit("sha1 mismatch for " + entry["path"] + " (the file at " + entry["url"] + " changed)")
    os.replace(out + ".part", out)
    return "got"


def mediafire_link(page):
    """The current direct link on a Mediafire file page (the direct links expire), or None."""
    req = urllib.request.Request(page, headers={"User-Agent": "Mozilla/5.0"})
    try:
        with urllib.request.urlopen(req, timeout=60, context=SSL_CONTEXT) as r:
            html = r.read().decode("utf-8", "replace")
    except OSError:
        return None
    m = re.search(r'href="(https://download\d*\.mediafire\.com/[^"]+)"', html)
    return m.group(1) if m else None


def download_from_page(entry, out):
    """A file only offered on a download page: the link is read from the page, and the file is still checked by sha1.

    If that does not work (the page changed, or the file did), the page is opened in the browser to download it by hand.
    """
    if os.path.exists(out) and sha1_of(out) == entry["sha1"]:
        return "have"
    link = mediafire_link(entry["page"])
    if link:
        try:
            return download(dict(entry, url=link), out)
        except SystemExit as e:
            print("   " + str(e).splitlines()[0])
    print("   could not download it here. Opening its page: save the file as\n     " + out
          + "\n   (" + entry["page"] + ")", flush=True)
    try:
        import webbrowser
        webbrowser.open(entry["page"])
    except Exception:  # no browser is fine, the link is printed
        pass
    return "by hand"


def install_files(game_dir):
    manifest = json.load(open(os.path.join(HERE, "mods.json"), encoding="utf-8"))["files"]
    for i, e in enumerate(manifest, 1):
        out = os.path.join(game_dir, *e["path"].split("/"))
        if e.get("disabled"):
            out += ".disabled"
        got = download_from_page(e, out) if e.get("page") else download(e, out)
        print("[%2d/%d] %s %s" % (i, len(manifest), got, e["path"]), flush=True)
    for name in os.listdir(os.path.join(HERE, "mods")):
        shutil.copyfile(os.path.join(HERE, "mods", name), os.path.join(game_dir, "mods", name))
        print("copied", "mods/" + name)


# A JSON key whose value is a secret or private: blanked by export_config.py, kept from the instance by --config.
# The alert lists and notes are names of other players with your notes about them, which must not be made public.
SECRET_KEY = re.compile(r"api.?key|(access|auth|refresh|session|_)?token$|password|alert(hackers|others|notes)$", re.I)
# Values tied to where you play: blanked by export_config.py, kept from the instance by --config.
PERSONAL_JSON = {"config/redaction.json": ("lastServerIP",)}
PERSONAL_OPTIONS = ("lastServer",)


def kept_values(obj, personal, out):
    """The secret and personal values an instance already has, by key."""
    if isinstance(obj, dict):
        for k, v in obj.items():
            if isinstance(v, (dict, list)):
                kept_values(v, personal, out)
            elif isinstance(v, str) and v and (SECRET_KEY.search(k) or k in personal):
                out.setdefault(k, v)
    elif isinstance(obj, list):
        for v in obj:
            kept_values(v, personal, out)
    return out


def with_local_values(rel, new, old):
    """The new file, with the API keys and last server the instance had put back in place of the blanks."""
    if rel == "options.txt":
        mine = {}
        for line in old.decode("utf-8", "replace").splitlines():
            key, _, value = line.partition(":")
            if key in PERSONAL_OPTIONS and value.strip():
                mine[key] = value
        out = []
        for line in new.decode("utf-8").splitlines(True):
            key, _, value = line.partition(":")
            if key in mine and not value.strip():
                line = key + ":" + mine[key] + ("\r\n" if line.endswith("\r\n") else "\n")
            out.append(line)
        return "".join(out).encode("utf-8")
    if not rel.endswith(".json"):
        return new
    try:
        mine = kept_values(json.loads(old.decode("utf-8")), PERSONAL_JSON.get(rel, ()), {})
        text = new.decode("utf-8")
    except ValueError:
        return new
    for key, value in mine.items():
        pattern = re.compile("(" + re.escape(json.dumps(key)) + r'\s*:\s*)""')
        text = pattern.sub(lambda m: m.group(1) + json.dumps(value, ensure_ascii=False), text)
    return text.encode("utf-8")


def game_running(game_dir):
    """Whether a game is running from this folder (Linux only; elsewhere this cannot tell)."""
    if not os.path.isdir("/proc"):
        return False
    needle = os.path.realpath(game_dir).encode()
    for pid in os.listdir("/proc"):
        try:
            with open(os.path.join("/proc", pid, "cmdline"), "rb") as f:
                if needle in f.read():
                    return True
        except OSError:
            continue
    return False


def setting_files():
    """The settings files in this folder, as paths relative to it."""
    out = []
    for top in ("config", "oneconfig"):
        for root, dirs, files in os.walk(os.path.join(HERE, top)):
            dirs.sort()
            out += [os.path.relpath(os.path.join(root, f), HERE).replace(os.sep, "/") for f in sorted(files)]
    return out + ["options.txt", "overflowanimations_utility.json"]


def apply_settings(game_dir):
    """Put this folder's settings over an existing instance's, after saving the files it replaces."""
    backup = os.path.join(game_dir, "settings-backup", time.strftime("%Y%m%d-%H%M%S"))
    n = 1
    while os.path.exists(backup):
        n += 1
        backup = os.path.join(game_dir, "settings-backup", time.strftime("%Y%m%d-%H%M%S") + "-" + str(n))
    changed = 0
    for rel in setting_files():
        src = os.path.join(HERE, *rel.split("/"))
        dst = os.path.join(game_dir, *rel.split("/"))
        with open(src, "rb") as f:
            new = f.read()
        if os.path.exists(dst):
            with open(dst, "rb") as f:
                old = f.read()
            new = with_local_values(rel, new, old)
            if new == old:
                continue
            os.makedirs(os.path.dirname(os.path.join(backup, *rel.split("/"))), exist_ok=True)
            shutil.copyfile(dst, os.path.join(backup, *rel.split("/")))
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        with open(dst + ".part", "wb") as f:
            f.write(new)
        os.replace(dst + ".part", dst)
        print("set", rel)
        changed += 1
    print("%d settings files changed" % changed)
    if os.path.isdir(backup):
        print("the files they replaced are in", backup)


def report_missing_packs(game_dir):
    """Names the resource packs options.txt has selected that are not in the instance (packs nobody may share)."""
    try:
        with open(os.path.join(game_dir, "options.txt"), encoding="utf-8") as f:
            line = next((l for l in f if l.startswith("resourcePacks:")), "resourcePacks:[]")
        selected = json.loads(line.split(":", 1)[1])
    except (OSError, ValueError):
        return
    missing = [p for p in selected if not os.path.exists(os.path.join(game_dir, "resourcepacks", p))]
    if missing:
        print("\nThese selected resource packs are not downloadable here; copy them into\n  "
              + os.path.join(game_dir, "resourcepacks") + "\nfrom your other PC (the game skips a missing one):")
        for p in missing:
            print("  " + p)


def copy_settings(game_dir):
    """Copy the settings, never over a file that is already there."""
    for top in ("config", "oneconfig"):
        for root, _, files in os.walk(os.path.join(HERE, top)):
            for f in files:
                src = os.path.join(root, f)
                dst = os.path.join(game_dir, os.path.relpath(src, HERE))
                if not os.path.exists(dst):
                    os.makedirs(os.path.dirname(dst), exist_ok=True)
                    shutil.copyfile(src, dst)
    for f in ("options.txt", "overflowanimations_utility.json"):
        dst = os.path.join(game_dir, f)
        if not os.path.exists(dst):
            shutil.copyfile(os.path.join(HERE, f), dst)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--prism", help="Prism data folder (contains 'instances' and 'java')")
    ap.add_argument("--java", help="path to a Java 25 executable")
    ap.add_argument("--name", default="1.8.9-oneclient", help="instance folder name")
    ap.add_argument("--update", action="store_true", help="only refresh mods and the add-on jar of an existing instance")
    ap.add_argument("--config", action="store_true",
                    help="put this folder's settings over an existing instance's (backed up first)")
    a = ap.parse_args()

    prism = find_prism(a.prism)
    inst = os.path.join(prism, "instances", a.name)
    game = os.path.join(inst, "minecraft")
    if a.config:
        if not os.path.isdir(game):
            sys.exit(inst + " does not exist yet; run without --config first")
        if game_running(game):
            sys.exit("the game is running from this instance; close it first (it saves its settings on exit, over these)")
        if not os.path.isdir("/proc"):
            print("Make sure the game is closed: it saves its settings when it quits, over these.\n")
        apply_settings(game)
        return
    if a.update:
        if not os.path.isdir(game):
            sys.exit(inst + " does not exist yet; run without --update")
        install_files(game)
        # settings an earlier, interrupted setup did not write (existing ones are left alone; see --config)
        copy_settings(game)
        report_missing_packs(game)
        print("updated", inst)
        return
    if os.path.exists(inst):
        sys.exit(inst + " already exists, refusing to overwrite it (use --update, or --name for another folder)")

    java = find_java(a.java, prism)
    try:
        os.makedirs(os.path.join(inst, "patches"))
        os.makedirs(os.path.join(game, "mods"))
        for f in os.listdir(os.path.join(HERE, "instance", "patches")):
            shutil.copyfile(os.path.join(HERE, "instance", "patches", f), os.path.join(inst, "patches", f))
        shutil.copyfile(os.path.join(HERE, "instance", "mmc-pack.json"), os.path.join(inst, "mmc-pack.json"))

        cfg = ["[General]", "ConfigVersion=1.3", "InstanceType=OneSix", "name=" + a.name, "iconKey=default",
               "IgnoreJavaCompatibility=true", "OverrideMemory=true", "MinMemAlloc=2048", "MaxMemAlloc=4096",
               "OverrideJavaArgs=true", 'JvmArgs="' + JVM_ARGS + '"',
               "OverrideModDownloadLoaders=true", 'ModDownloadLoaders="[\\"ornithe\\",\\"fabric\\"]"']
        if java:
            # Prism's settings file reads "\" as an escape, so a Windows path is written with "/"
            cfg += ["OverrideJavaLocation=true", "AutomaticJava=false", "JavaPath=" + java.replace("\\", "/")]
        with open(os.path.join(inst, "instance.cfg"), "w", encoding="utf-8") as f:
            f.write("\n".join(cfg) + "\n")

        install_files(game)
        copy_settings(game)
    except BaseException:
        # a failed first run leaves nothing behind, so running it again starts over instead of refusing
        shutil.rmtree(inst, ignore_errors=True)
        raise
    report_missing_packs(game)
    print("\ninstance written to", inst)
    if not java:
        print("\nNo Java 25 was found. This version needs it: install Temurin 25 and, for the Flatpak Prism, put it "
              "in\n  " + os.path.join(prism, "java") + "\n(Flatpak cannot see ~/.sdkman), then pick it in the "
              "instance's Settings > Java.")
    print("\nNext: add your Microsoft account in Prism, then see oneclient/README.md for what to restore by hand.")


if __name__ == "__main__":
    main()
