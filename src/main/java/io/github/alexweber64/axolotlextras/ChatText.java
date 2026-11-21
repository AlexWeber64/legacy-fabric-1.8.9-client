package io.github.alexweber64.axolotlextras;

import io.github.axolotlclient.bridge.util.AxoText;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;

/**
 * AxolotlClient 3.2 hands chat lines over as its own AxoText. On 1.8.9 that is Minecraft's Text with an interface added
 * by a mixin, so a cast gets the vanilla methods back.
 */
public final class ChatText {
	private ChatText() {
	}

	/** The line with its section-sign colour codes. */
	public static String formatted(AxoText text) {
		return ((Text) (Object) text).getFormattedString();
	}

	/** The line without colour codes. */
	public static String plain(AxoText text) {
		return ((Text) (Object) text).getString();
	}

	public static AxoText literal(String value) {
		return (AxoText) (Object) new LiteralText(value);
	}
}
