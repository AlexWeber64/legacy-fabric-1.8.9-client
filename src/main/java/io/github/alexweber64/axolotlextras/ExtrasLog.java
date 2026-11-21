package io.github.alexweber64.axolotlextras;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** The add-on's log. AxolotlClient 3.2 no longer has a public static logger to share. */
public final class ExtrasLog {
	public static final Logger LOGGER = LogManager.getLogger("AxolotlExtras");

	private ExtrasLog() {
	}
}
