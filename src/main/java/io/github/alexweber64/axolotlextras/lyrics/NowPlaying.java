package io.github.alexweber64.axolotlextras.lyrics;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.github.alexweber64.axolotlextras.ExtrasLog;

/**
 * Finds out what your computer is playing, on a background thread, from the system's media controls (the same ones
 * your keyboard's play key and the lock screen use), so any player works: Spotify, a browser tab, a desktop app.
 *
 * <ul>
 * <li>Linux: MPRIS over D-Bus, read with {@code gdbus}. Prism from Flathub needs to be allowed to see the players
 * (see {@link #FLATPAK_FIX}).</li>
 * <li>Windows: the system media controls (GlobalSystemMediaTransportControls), read by a small Windows PowerShell
 * script that keeps running next to the game.</li>
 * </ul>
 *
 * Nothing is sent anywhere from here: it only reads what your own computer says.
 */
final class NowPlaying {

	/** The command that lets Prism from Flathub see the music players. */
	static final String FLATPAK_FIX = "flatpak override --user --talk-name=org.mpris.MediaPlayer2.* org.prismlauncher.PrismLauncher";

	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().startsWith("windows");

	private volatile Track track;
	/** Why nothing can be read (no gdbus, the Flatpak cannot see players), or null. */
	private volatile String problem;
	private volatile boolean running;
	private Thread thread;
	private Process windowsScript;

	Track track() {
		return track;
	}

	String problem() {
		return problem;
	}

	synchronized void start() {
		if (running) {
			return;
		}
		running = true;
		thread = new Thread(WINDOWS ? this::windowsLoop : this::linuxLoop, "AxolotlExtras now playing");
		thread.setDaemon(true);
		thread.start();
	}

	synchronized void stop() {
		running = false;
		if (thread != null) {
			thread.interrupt();
			thread = null;
		}
		if (windowsScript != null) {
			windowsScript.destroy();
			windowsScript = null;
		}
		track = null;
	}

	// -------------------------------------------------------------------------------------------------------- Linux

	private void linuxLoop() {
		String chosen = null;
		List<String> players = new ArrayList<>();
		int tick = 0;
		while (running) {
			try {
				if (tick++ % 5 == 0 || players.isEmpty()) {
					String names = run("gdbus", "call", "--session", "--dest", "org.freedesktop.DBus",
						"--object-path", "/org/freedesktop/DBus", "--method", "org.freedesktop.DBus.ListNames");
					if (names == null) {
						problem = "gdbus is missing or failed, so the music player cannot be read";
						track = null;
						sleep(5000);
						continue;
					}
					players = MprisText.playerNames(names);
					problem = players.isEmpty() && flatpakWithoutAccess()
						? "Prism (Flatpak) cannot see your music player. Close the game and run: " + FLATPAK_FIX : null;
				}
				Track best = null;
				String bestName = null;
				for (String player : players) {
					long at = System.nanoTime();
					String props = run("gdbus", "call", "--session", "--dest", player, "--object-path", "/org/mpris/MediaPlayer2",
						"--method", "org.freedesktop.DBus.Properties.GetAll", "org.mpris.MediaPlayer2.Player");
					Track t = props == null ? null : MprisText.parse(props, at);
					if (t == null) {
						continue;
					}
					// a playing player wins; between equals, the one used last
					boolean better = best == null || (t.playing && !best.playing) || (t.playing == best.playing && player.equals(chosen));
					if (better) {
						best = t;
						bestName = player;
					}
				}
				chosen = bestName;
				track = best;
				if (best == null) {
					players.clear();
				}
				sleep(1000);
			} catch (InterruptedException e) {
				return;
			} catch (Exception e) {
				ExtrasLog.LOGGER.warn("[Extras] Lyrics: reading the music player failed: " + e);
				try {
					sleep(5000);
				} catch (InterruptedException ie) {
					return;
				}
			}
		}
	}

	/** In the Flathub Prism without the MPRIS permission (the sandbox hides the players' names). */
	private static boolean flatpakWithoutAccess() {
		File info = new File("/.flatpak-info");
		if (!info.isFile()) {
			return false;
		}
		try {
			return !new String(Files.readAllBytes(Paths.get(info.getPath())), StandardCharsets.UTF_8).contains("org.mpris.MediaPlayer2");
		} catch (Exception e) {
			return false;
		}
	}

	private static String run(String... command) throws InterruptedException {
		try {
			Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
			byte[] out = readAll(p);
			if (!p.waitFor(3, TimeUnit.SECONDS)) {
				p.destroyForcibly();
				return null;
			}
			return p.exitValue() == 0 ? new String(out, StandardCharsets.UTF_8) : null;
		} catch (java.io.IOException e) {
			return null;
		}
	}

	private static byte[] readAll(Process p) throws java.io.IOException {
		java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
		byte[] chunk = new byte[4096];
		int n;
		while ((n = p.getInputStream().read(chunk)) > 0) {
			buf.write(chunk, 0, n);
		}
		return buf.toByteArray();
	}

	private static void sleep(long ms) throws InterruptedException {
		Thread.sleep(ms);
	}

	// ------------------------------------------------------------------------------------------------------ Windows

	/**
	 * Prints one line about every half second: "N" when nothing plays, or "T", playing (True/False), title, artist,
	 * album, length in ms and position in ms, split by tabs. Needs Windows PowerShell 5 (powershell.exe, part of
	 * Windows), since PowerShell 7 cannot load these Windows parts.
	 */
	private static final String WINDOWS_SCRIPT = String.join("\n",
		"$ErrorActionPreference = 'Stop'",
		"[Console]::OutputEncoding = [System.Text.Encoding]::UTF8",
		"Add-Type -AssemblyName System.Runtime.WindowsRuntime",
		"$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]",
		"function Await($op, [Type]$type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); [void]$t.Wait(-1); $t.Result }",
		"[void][Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType=WindowsRuntime]",
		"$mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])",
		"function Clean($s) { if ($s -eq $null) { '' } else { ($s -replace \"[`t`r`n]\", ' ') } }",
		"while ($true) {",
		"  try {",
		"    $s = $mgr.GetCurrentSession()",
		"    if ($s -eq $null) { [Console]::Out.WriteLine('N') } else {",
		"      $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])",
		"      $tl = $s.GetTimelineProperties()",
		"      $playing = $s.GetPlaybackInfo().PlaybackStatus -eq 'Playing'",
		"      $pos = $tl.Position.TotalMilliseconds",
		"      if ($playing -and $tl.LastUpdatedTime.Year -gt 2000) { $pos += ([DateTimeOffset]::Now - $tl.LastUpdatedTime).TotalMilliseconds }",
		"      [Console]::Out.WriteLine(\"T`t$playing`t$(Clean $p.Title)`t$(Clean $p.Artist)`t$(Clean $p.AlbumTitle)`t$([long]$tl.EndTime.TotalMilliseconds)`t$([long]$pos)\")",
		"    }",
		"  } catch { [Console]::Out.WriteLine('E') }",
		"  [Console]::Out.Flush()",
		"  Start-Sleep -Milliseconds 500",
		"}");

	private void windowsLoop() {
		while (running) {
			try {
				String encoded = Base64.getEncoder().encodeToString(WINDOWS_SCRIPT.getBytes(StandardCharsets.UTF_16LE));
				ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
					"-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-EncodedCommand", encoded);
				pb.redirectErrorStream(true);
				Process p = pb.start();
				synchronized (this) {
					windowsScript = p;
				}
				try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
					String line;
					while (running && (line = in.readLine()) != null) {
						track = parseWindowsLine(line, System.nanoTime());
						problem = null;
					}
				}
				p.destroy();
				if (running) {
					problem = "the Windows media reader stopped; trying again";
					Thread.sleep(5000);
				}
			} catch (InterruptedException e) {
				return;
			} catch (Exception e) {
				problem = "could not start Windows PowerShell to read the music player";
				ExtrasLog.LOGGER.warn("[Extras] Lyrics: " + problem + ": " + e);
				try {
					Thread.sleep(10000);
				} catch (InterruptedException ie) {
					return;
				}
			}
		}
	}

	/** One line of the Windows script, or null when nothing plays (or the line is not one of ours). */
	static Track parseWindowsLine(String line, long readAt) {
		String[] f = line.split("\t", -1);
		if (f.length < 7 || !"T".equals(f[0]) || f[2].trim().isEmpty()) {
			return null;
		}
		try {
			return new Track(f[2].trim(), f[3].trim(), f[4].trim(), Long.parseLong(f[5].trim()),
				Math.max(0, Long.parseLong(f[6].trim())), "True".equalsIgnoreCase(f[1].trim()), readAt);
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
