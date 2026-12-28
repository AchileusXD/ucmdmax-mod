package at.ucmd.ucmdmax;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;

/**
 * Kurzform fuer das Navi des Servers: {@code /navi 437} wird beim Absenden zu {@code /navi haus:437}.
 * Geaendert wird nur, wenn nach /navi genau eine Zahl steht. Alles andere geht unveraendert raus.
 */
public final class NaviKurz {
	private static final Pattern HAUSNUMMER = Pattern.compile("(?i)navi +([0-9]+) *");

	private NaviKurz() {
	}

	public static void registrieren() {
		ClientSendMessageEvents.MODIFY_COMMAND.register(NaviKurz::erweitern);
	}

	/** Bekommt den Befehl ohne den Schraegstrich und gibt den Befehl zurueck, der an den Server geht. */
	static String erweitern(String befehl) {
		Matcher m = HAUSNUMMER.matcher(befehl);
		return m.matches() ? "navi haus:" + m.group(1) : befehl;
	}
}
