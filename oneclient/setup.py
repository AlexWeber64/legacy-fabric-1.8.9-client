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
"""
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
JVM_ARGS = "-Dfabric.fixPackageAccess=true -Dfabric.gameVersion=1.8.9 -XX:-UseBASE64Intrinsics"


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
    with urllib.request.urlopen(req, timeout=60) as r, open(out + ".part", "wb") as w:
        shutil.copyfileobj(r, w)
    if sha1_of(out + ".part") != entry["sha1"]:
        os.remove(out + ".part")
        sys.exit("sha1 mismatch for " + entry["path"] + " (the file at " + entry["url"] + " changed)")
    os.replace(out + ".part", out)
    return "got"


def install_files(game_dir):
    manifest = json.load(open(os.path.join(HERE, "mods.json"), encoding="utf-8"))["files"]
    for i, e in enumerate(manifest, 1):
        out = os.path.join(game_dir, *e["path"].split("/"))
        if e.get("disabled"):
            out += ".disabled"
        print("[%2d/%d] %s %s" % (i, len(manifest), download(e, out), e["path"]), flush=True)
    for name in os.listdir(os.path.join(HERE, "mods")):
        shutil.copyfile(os.path.join(HERE, "mods", name), os.path.join(game_dir, "mods", name))
        print("copied", "mods/" + name)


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
    a = ap.parse_args()

    prism = find_prism(a.prism)
    inst = os.path.join(prism, "instances", a.name)
    game = os.path.join(inst, "minecraft")
    if a.update:
        if not os.path.isdir(game):
            sys.exit(inst + " does not exist yet; run without --update")
        install_files(game)
        print("updated", inst)
        return
    if os.path.exists(inst):
        sys.exit(inst + " already exists, refusing to overwrite it (use --update, or --name for another folder)")

    java = find_java(a.java, prism)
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
        cfg += ["OverrideJavaLocation=true", "AutomaticJava=false", "JavaPath=" + java]
    with open(os.path.join(inst, "instance.cfg"), "w", encoding="utf-8") as f:
        f.write("\n".join(cfg) + "\n")

    install_files(game)
    copy_settings(game)
    print("\ninstance written to", inst)
    if not java:
        print("\nNo Java 25 was found. This version needs it: install Temurin 25 and, for the Flatpak Prism, put it "
              "in\n  " + os.path.join(prism, "java") + "\n(Flatpak cannot see ~/.sdkman), then pick it in the "
              "instance's Settings > Java.")
    print("\nNext: add your Microsoft account in Prism, then see oneclient/README.md for what to restore by hand.")


if __name__ == "__main__":
    main()
