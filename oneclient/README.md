# OneClient 1.8.9 + AxolotlClient + Extras (Ornithe)

A ready-to-restore setup for playing Minecraft 1.8.9 on **OneClient's Ornithe build** with **AxolotlClient 3.2.2**
and this add-on ported to Ornithe: one command rebuilds the Prism Launcher instance on a new PC, with the game
settings included.

> Branch `ornithe-port`: the add-on **with** Arch MC support.

## What it is

- OneClient 1.8.9 is a launcher plus four mod bundles (HUD, Performance, QoL, Utility, 78 files). Its 1.8.9 version runs
  on **Ornithe** (Fabric Loader 0.20.1, Calamus gen2 intermediary, Feather mappings), not on Legacy Fabric, and needs
  **Java 25**. Speed comes from Sarcio, Argentum/Celeritas, Pylon (LWJGL 3) and others.
- AxolotlClient 3.2.2 is added on top, with three changes that are already in this folder: its `legacy-lwjgl3`
  dependency is dropped (it clashes with Pylon, which OneConfig needs) through
  `config/fabric_loader_dependencies.json`, and OneClient's `soundfix` mod is installed disabled (AxolotlClient patches a
  different version).
- This add-on is the Legacy Fabric one, ported: `mods/axolotl-extras-0.1.0+ornithe.jar` is built from the source in
  this branch.
- In a same-machine test (singleplayer, same world and settings) OneClient with AxolotlClient was about three times
  faster than the Legacy Fabric setup, with better 1% lows.

## Set up on a new PC

For copy-and-paste commands that install everything (Prism, Git, Python, Java 25) on Windows or Linux, see
[`setup-help.txt`](../setup-help.txt) at the top of the repository.

You need Prism Launcher, Python 3.8 or newer, Java 25 (Temurin), and internet.

1. Install Prism Launcher, start it once, and add your Microsoft account.
2. Install a Java 25 JDK. For the Flatpak version of Prism, copy it into Prism's own `java` folder (the Flatpak
   cannot see your home folder's JDKs), for example `.../PrismLauncher/java/temurin-25`.
3. Run `python3 oneclient/setup.py` from the repository root. It finds Prism and Java 25 itself; otherwise pass
   `--prism DIR` (the folder that contains `instances`) and `--java PATH`.
4. Start the instance **1.8.9-oneclient** in Prism.

The script writes one new instance and nothing else. It refuses to overwrite an existing one. If it stops partway (a
failed download, for example), it removes the instance it started, so running it again starts over. Every download is
checked against the sha1 in `mods.json`, so a changed file stops the setup instead of being installed. Settings that
already exist in the instance are never overwritten. `python3 oneclient/setup.py --update` refreshes the mods and the
add-on jar of an existing instance.

### Windows 11

Install [Prism Launcher](https://prismlauncher.org/download/windows/), [Python](https://www.python.org/downloads/)
(tick "Add python.exe to PATH"), [Git](https://git-scm.com/download/win) and
[Temurin 25](https://adoptium.net/temurin/releases/?version=25&os=windows) (the `.msi`). Start Prism once and add your
Microsoft account. Then, in PowerShell:

```powershell
cd $HOME
git clone -b ornithe-port https://github.com/AlexWeber64/legacy-fabric-1.8.9-client
cd legacy-fabric-1.8.9-client
python oneclient\setup.py
```

Use `-b ornithe-port-hypixel` instead for the version without Arch MC support. On Windows the command is `python`,
not `python3`.

- Do not clone into `C:\Windows\system32`, the folder an administrator PowerShell starts in. `cd $HOME` first.
- A certificate error ("CERTIFICATE_VERIFY_FAILED") comes from antivirus "HTTPS scanning", a VPN or a proxy. The
  script already trusts the Windows certificate store; if it still fails, run `pip install truststore` and try
  again, or pause that feature while the setup runs.
- To bring newer settings over later: `git pull`, close the game, then `python oneclient\setup.py --config`.

## Keeping the settings in sync between PCs

The settings in this folder are the HUD positions (OneConfig's `config/huds/`), key binds and video settings
(`options.txt`), every mod's settings, and AxolotlClient's profile, which holds the Extras menu, the hacks and the
AxolotlClient HUDs.

1. **On the PC whose settings you want to keep**, close the game and run `python3 oneclient/export_config.py`. It
   copies the current settings into this folder. Check them with `git diff`, then commit and push.
2. **On the other PC**, pull, close the game and run `python3 oneclient/setup.py --config`. It puts these settings
   over the instance's own and copies every file it replaces to `minecraft/settings-backup/<date>/` first.

Both scripts take `--prism DIR` and `--name NAME` like `setup.py`, and `export_config.py --dry-run` only lists what
would change.

What stays on each PC: the export blanks every API key, token and password, your alert lists and player notes, and
the last server you joined. A restore with `--config` keeps those values from the instance it writes to, so your
Hypixel API key and alert lists stay set. To move the alert lists to another PC, copy them by hand: AxolotlClient
options > Extras > Hacker List, Other People List and Player Notes are plain text fields. The
export also leaves out account files, name history, caches, logs and OneConfig's own backups. Before anything is
written, it searches the exported files for the blanked values and for the names and UUIDs of the accounts in Prism,
and stops if it finds one.

## Lyrics

The Lyrics option (Extras menu, "Lyrics") shows the words of the song your computer plays, in the world or on the
HUD. It reads the system's media controls, so Spotify, YouTube in a browser and most other players work, and gets
synced lyrics from LRCLIB (only the title, artist, album and length are sent).

- **Windows**: nothing to set up. It uses Windows PowerShell 5, which is part of Windows.
- **Linux with Prism from Flathub**: the sandbox hides music players from the game. Close the game and run this
  once:

  ```
  flatpak override --user --talk-name=org.mpris.MediaPlayer2.* org.prismlauncher.PrismLauncher
  ```

  Prism installed another way needs nothing.

## What is in this folder

| Path | What it is |
|---|---|
| `setup.py` | builds the instance; `--config` puts the settings over an existing one |
| `export_config.py` | copies your current settings into this folder, without personal data |
| `mods.json` | every mod and resource pack to download, with URL, size and sha1 (OneClient's bundles as of 2026-11-18, plus AxolotlClient 3.2.2) |
| `instance/` | Prism's version patches and component list (Ornithe, Fabric Loader 0.20.1, LWJGL 2) |
| `mods/` | the add-on jar |
| `config/`, `oneconfig/`, `options.txt` | the game and mod settings, key binds included |

## What is not included, and what to do by hand

On purpose, none of this is in the repository:

- **Accounts.** Add your Microsoft account in Prism.
- **Hypixel API key.** Get one at developer.hypixel.net and paste it into AxolotlClient's options, under Extras
  ("Hypixel API Key"). Without it the Bed Wars stats features show nothing.
- **Servers, worlds, screenshots, chat history, logs.** Copy `servers.dat` and `saves/` from the old PC's instance
  folder if you want them.
- **Resource packs are downloaded, not stored here.** The setup gets NewDefault, Telly 100K and Telly 60K (Modrinth)
  and the AciDicBliTzz short sword pack (from its Mediafire page, whose direct links expire, so the setup reads the
  current one from the page). Each is checked by sha1. If the Mediafire download does not work, the setup opens the
  page in your browser and prints where to save the file. It names any selected pack still missing at the end, and the
  game skips one it cannot find.
- AxolotlClient 3.2 may show a privacy notice for its online features on first start. The choice is yours; its online
  features and its Hypixel stats server have not been audited for the add-on's Privacy Lock.

## Rebuilding the add-on jar

Not needed to play, the jar is in `mods/`. To rebuild it: put AxolotlClient 3.2.2 and the libraries it bundles in
`libs/` (not in git, see "Building" in the main README), then
`JAVA_HOME=<a JDK 25> bash ./gradlew build`. Loom 1.19 needs JDK 25. The jar appears in `build/libs/`.
Unit tests run as part of the build.

## How the port was done

1. A script (not in this repository) chained Legacy Yarn 604 to Feather gen2 build 2 through the obfuscated names.
2. A Mercury-based remapper rewrote the Java sources, and a second script remapped mixin target strings and `@Shadow`
   names.
3. Hand fixes for the AxolotlClient 3.0.6 to 3.2.2 API: config options, `OptionCategory.create`, OSL key binds, HUD
   rendering, chat text, and the new `BedwarsPlayerStats` constructor.

Features dropped or changed by the port:

- Removed: the "Modern menus" restyle of AxolotlClient's config widgets (3.2 has its own rounded style), the HUD
  Corners box patches (3.2 has "round background" per HUD), the config search field patch, and hiding the Team Upgrades
  HUD option.
- Privacy Lock: its two targets (badge lookups, the Discord SDK download) no longer exist in 3.2. AxolotlClient 3.2's
  online API and Hypixel stats server are **not** audited or blocked.
- Hypixel API key: 3.2 has no key option, so the add-on has its own `axolotlextras.hypixelApiKey` field (empty here).
- Stats get a 15th value, `beds_lost_bedwars`, because 3.2's constructor wants beds lost.
- The mixin configs are non-fatal (`required: false`, `require = 0`), so after changes read the game log for mixin
  failures: a patch applying is not the same as the feature looking right.
- Not ported: the open pull requests (#14 upgrade levels, #17 build height).

## Arch MC support (this branch only)

Three switches in the Bed Wars section, all on by default:

- **Arch MC Bed Wars**: on `gateway.arch.mc` AxolotlClient's Bed Wars game starts on "The game starts in 1 second!"
  (Arch prints no "Protect your bed" banner), and the lines AxolotlClient reads are put in Hypixel's wording first. The
  chat you see is not changed.
- **FKDR On Arch MC**: each player's FKDR (Hypixel API, your key) after their name in the tab list and in the team
  picker's tooltips. "?" means no Hypixel stats, "..." still loading.
- **Look Up Names** (network): a player whose tab UUID is not a Mojang one is looked up by name at
  `api.mojang.com` first. Only the name is sent.

If you only play Hypixel, the branch `ornithe-port-hypixel` is the same setup without these.
