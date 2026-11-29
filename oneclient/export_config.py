#!/usr/bin/env python3
"""Copy the settings of a working instance into this folder, so they can be committed and restored on another PC.

Run it on the PC whose settings you want to keep, with the game closed:

  python3 oneclient/export_config.py                    find Prism and the instance "1.8.9-oneclient" by itself
  python3 oneclient/export_config.py --prism DIR --name NAME
  python3 oneclient/export_config.py --dry-run          only list what would change

What is copied: config/ (mod settings, OneConfig HUD positions, AxolotlClient and the Extras menu), oneconfig/
(OneConfig profiles and key bind conflicts), options.txt (key binds, video and sound settings) and
overflowanimations_utility.json.

What is left out or blanked, so the folder can be public:
  - account files, name history, caches, OneConfig's own backups, logs, crash copies ("*.corrupted", "*.before*")
  - every value whose key names an API key, token or password (your Hypixel API key, for example), and your alert
    lists and player notes (other players' names with your notes about them)
  - the last server you joined (options.txt "lastServer", REDACTION's "lastServerIP")
Afterwards every exported file is searched for the blanked values and for the names and UUIDs of the accounts in
Prism's accounts.json; a hit stops the export before anything is written.

Then review "git diff" and commit. Restore it on the other PC with "python3 oneclient/setup.py --config".
"""
import argparse
import fnmatch
import json
import os
import re
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.dont_write_bytecode = True
sys.path.insert(0, HERE)
# The keys to blank are the ones setup.py --config keeps from the instance, so the two always agree.
from setup import PERSONAL_JSON, PERSONAL_OPTIONS, SECRET_KEY, find_prism  # noqa: E402

TOP_DIRS = ("config", "oneconfig")
TOP_FILES = ("options.txt", "overflowanimations_utility.json")

# Paths (relative to the game folder) never exported: personal data, caches and backups.
SKIP = [
    "config/axolotlclient/accounts.json",
    "config/axolotlclient/pluralkit_sensitive.json",
    "config/hychatter/name_history.txt",
    "config/packed_packs/__*",
    "config/spark/*",
    "config/polyplus/*",
    "oneconfig/backup/*",
    "oneconfig/sounds/*",
    "*.corrupted",
    "*.before*",
    "*.bak",
    "*.tmp",
    "*.log",
]


def skipped(rel):
    return any(fnmatch.fnmatch(rel, p) for p in SKIP)


def settings_files(game):
    """Every settings file of a game folder, as paths relative to it."""
    out = []
    for top in TOP_DIRS:
        for root, dirs, files in os.walk(os.path.join(game, top)):
            dirs.sort()
            for f in sorted(files):
                rel = os.path.relpath(os.path.join(root, f), game).replace(os.sep, "/")
                if not skipped(rel):
                    out.append(rel)
    out += [f for f in TOP_FILES if os.path.isfile(os.path.join(game, f))]
    return out


def blank_secrets(obj, removed, personal=()):
    """Blanks secret and personal values in parsed JSON, collecting what was removed."""
    if isinstance(obj, dict):
        for k, v in obj.items():
            if isinstance(v, (dict, list)):
                blank_secrets(v, removed, personal)
            elif isinstance(v, str) and v and (SECRET_KEY.search(k) or k in personal):
                removed.append(v)
                obj[k] = ""
    elif isinstance(obj, list):
        for v in obj:
            blank_secrets(v, removed, personal)
    return obj


def clean(rel, data, removed):
    """The exported bytes of one file."""
    if rel == "options.txt":
        lines = []
        for line in data.decode("utf-8").splitlines(True):
            key = line.split(":", 1)[0]
            if key in PERSONAL_OPTIONS and line.split(":", 1)[1].strip():
                removed.append(line.split(":", 1)[1].strip())
                line = key + ":" + ("\r\n" if line.endswith("\r\n") else "\n")
            lines.append(line)
        return "".join(lines).encode("utf-8")
    if rel.endswith(".json"):
        text = data.decode("utf-8")
        try:
            obj = json.loads(text)
        except ValueError:
            return data
        found = []
        blank_secrets(obj, found, PERSONAL_JSON.get(rel, ()))
        # Blank the values in the text itself, so the file keeps its own layout and the diff shows only the change.
        # A value written some other way is not matched here, and then stops the export in the leak check.
        for value in found:
            pattern = re.compile(r'("(?:[^"\\]|\\.)*"\s*:\s*)' + re.escape(json.dumps(value, ensure_ascii=False)))
            text = pattern.sub(lambda m: m.group(1) + '""', text)
        removed += found
        return text.encode("utf-8")
    return data


def forbidden_words(prism, removed):
    """The blanked values, plus account names and UUIDs from Prism, none of which may end up in the folder."""
    words = {w for w in removed if len(w) >= 4}
    try:
        accounts = json.load(open(os.path.join(prism, "accounts.json"), encoding="utf-8"))
        for acc in accounts.get("accounts", []):
            profile = acc.get("profile", {})
            for w in (profile.get("name"), profile.get("id")):
                if w and len(w) >= 3:
                    words.add(w)
                    if len(w) == 32:
                        words.add("-".join((w[:8], w[8:12], w[12:16], w[16:20], w[20:])))
    except (OSError, ValueError, AttributeError):
        print("note: Prism's accounts.json could not be read; account names are not checked")
    return words


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--prism", help="Prism data folder (contains 'instances')")
    ap.add_argument("--name", default="1.8.9-oneclient", help="instance folder name")
    ap.add_argument("--dry-run", action="store_true", help="only list what would change")
    a = ap.parse_args()

    prism = find_prism(a.prism)
    game = os.path.join(prism, "instances", a.name, "minecraft")
    if not os.path.isdir(game):
        sys.exit(game + " does not exist")

    removed = []
    exported = {}
    for rel in settings_files(game):
        with open(os.path.join(game, rel), "rb") as f:
            exported[rel] = clean(rel, f.read(), removed)

    words = forbidden_words(prism, removed)
    leaks = []
    for rel, data in exported.items():
        text = data.decode("utf-8", "replace").lower()
        leaks += [rel for w in words if w.lower() in text]
    if leaks:
        sys.exit("stopped: personal data would be exported in " + ", ".join(sorted(set(leaks)))
                 + "\nAdd the file to SKIP or its key to the blanked ones in export_config.py, then run it again.")

    old = set(settings_files(HERE)) if os.path.isdir(os.path.join(HERE, "config")) else set()
    changed = [rel for rel, data in exported.items()
               if not os.path.isfile(os.path.join(HERE, rel)) or open(os.path.join(HERE, rel), "rb").read() != data]
    gone = sorted(old - set(exported))
    for rel in changed:
        print(("new      " if rel not in old else "changed  ") + rel)
    for rel in gone:
        print("removed  " + rel)
    print("%d changed, %d removed, %d values blanked" % (len(changed), len(gone), len(removed)))
    if a.dry_run or not (changed or gone):
        return

    for rel in changed:
        dst = os.path.join(HERE, *rel.split("/"))
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        fd, tmp = tempfile.mkstemp(dir=os.path.dirname(dst))
        with os.fdopen(fd, "wb") as f:
            f.write(exported[rel])
        os.replace(tmp, dst)
    for rel in gone:
        os.remove(os.path.join(HERE, *rel.split("/")))
    print("\nwritten to", HERE, "\nreview it with 'git diff', then commit")


if __name__ == "__main__":
    main()
