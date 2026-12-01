package io.github.alexweber64.axolotlextras.lyrics;

/** What a music player says is playing, read at one moment. */
public final class Track {
	public final String title, artist, album;
	/** Length and position in milliseconds; 0 when the player does not say. */
	public final long lengthMs, positionMs;
	public final boolean playing;
	/** When this was read ({@link System#nanoTime()}), to move the position on between reads. */
	public final long readAt;

	public Track(String title, String artist, String album, long lengthMs, long positionMs, boolean playing, long readAt) {
		this.title = title == null ? "" : title;
		this.artist = artist == null ? "" : artist;
		this.album = album == null ? "" : album;
		this.lengthMs = lengthMs;
		this.positionMs = positionMs;
		this.playing = playing;
		this.readAt = readAt;
	}

	/** The song, for telling songs apart (the position and play state left out). */
	public String key() {
		return artist + "\u0000" + title + "\u0000" + album;
	}

	/** The position now: the one read, plus the time since if it is playing. */
	public long positionNow(long nanoNow) {
		long ms = positionMs + (playing ? (nanoNow - readAt) / 1_000_000 : 0);
		return lengthMs > 0 ? Math.min(ms, lengthMs) : ms;
	}
}
