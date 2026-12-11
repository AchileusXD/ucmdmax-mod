package at.ucmd.ucmdmax.alarm;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;

import at.ucmd.ucmdmax.UcmdMax;

/**
 * Alarm-Toene bei bestimmten Server-Meldungen im Chat. So merken es auch Medics,
 * die gerade ausgetabbt sind (Minecraft spielt Ton auch im Hintergrund).
 * Es kommt nur ein Ton - keine Anzeige, keine Befehle, immer an.
 *
 * <p>Ton: Hat ein Ressourcenpaket die Datei assets/ucmdmax/sounds/&lt;name&gt;.ogg
 * (und den passenden Eintrag in sounds.json), wird die gespielt. Sonst das Raid-Horn
 * aus Minecraft. Die Mod selbst enthaelt keine Musik.
 */
public final class ChatAlarm {
	/** Hoechstens ein Ton pro Alarm-Art und Minute, falls die Meldung mehrfach kommt. */
	private static final long PAUSE_MS = 60_000;

	/** Eine Alarm-Art: Anfang der Meldung (klein, ohne Kapitaelchen) und Name des eigenen Tons. */
	private static final class Art {
		final String anfang;
		final String ton;
		long letzterAlarm;

		Art(String anfang, String ton) {
			this.anfang = anfang;
			this.ton = ton;
		}
	}

	private static final List<Art> ARTEN = List.of(
			// "sᴛᴀᴀᴛsʙᴀɴᴋ » ALARM! Einbruch in den Haupttresor - Schalterhalle!"
			new Art("staatsbank » alarm! einbruch in den haupttresor", "alarm"),
			// "News: ACHTUNG! Es wurde eine Bombe in der Naehe ..."
			new Art("news: achtung! es wurde eine bombe in der nähe", "bombe"));

	private static SoundInstance laeuft;

	private ChatAlarm() {
	}

	public static void registrieren() {
		// Nur System-Nachrichten vom Server, nicht der Chat von Spielern
		ClientReceiveMessageEvents.GAME.register((nachricht, actionbar) -> {
			String ton = erkennen(nachricht.getString());
			if (ton != null) {
				ausloesen(ton);
			}
		});
	}

	/**
	 * Gibt den Namen des Tons zurueck, wenn die Meldung ein Alarm ist, sonst null.
	 * Die Meldung muss mit dem bekannten Text ANFANGEN, damit Spieler den Alarm nicht
	 * per /msg ausloesen ("Name » ..."). Kapitaelchen, Gross/klein und Leerzeichen am Rand sind egal.
	 */
	public static String erkennen(String text) {
		String t = normalisieren(text).strip();
		for (Art art : ARTEN) {
			if (t.startsWith(art.anfang)) {
				return art.ton;
			}
		}
		return null;
	}

	/** Kapitaelchen wie ᴀ ʙ ᴄ in normale Buchstaben umwandeln, langer Strich zu "-", alles klein. */
	static String normalisieren(String text) {
		String kapitaelchen = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢ";
		String normal = "abcdefghijklmnopqrstuvwyz";
		StringBuilder sb = new StringBuilder(text.length());
		for (char c : text.toCharArray()) {
			int i = kapitaelchen.indexOf(c);
			sb.append(i >= 0 ? normal.charAt(i) : (c == '–' || c == '—' ? '-' : c));
		}
		return sb.toString().toLowerCase(Locale.ROOT);
	}

	private static void ausloesen(String tonName) {
		Art art = ARTEN.stream().filter(a -> a.ton.equals(tonName)).findFirst().orElseThrow();
		long jetzt = System.currentTimeMillis();
		if (jetzt - art.letzterAlarm < PAUSE_MS) {
			return;
		}
		art.letzterAlarm = jetzt;

		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			Identifier eigenerTon = Identifier.fromNamespaceAndPath(UcmdMax.MOD_ID, tonName);
			Identifier datei = Identifier.fromNamespaceAndPath(UcmdMax.MOD_ID, "sounds/" + tonName + ".ogg");
			SoundManager sounds = mc.getSoundManager();
			// Eigener Ton nur, wenn ein Ressourcenpaket den Eintrag UND die Datei mitbringt
			boolean eigener = sounds.getSoundEvent(eigenerTon) != null
					&& mc.getResourceManager().getResource(datei).isPresent();
			SoundEvent ton = eigener ? SoundEvent.createVariableRangeEvent(eigenerTon) : SoundEvents.RAID_HORN.value();
			if (laeuft != null) {
				sounds.stop(laeuft);
			}
			laeuft = SimpleSoundInstance.forUI(ton, 1.0f, 1.0f);
			sounds.play(laeuft);
			UcmdMax.LOG.info("Chat-Alarm {} (Ton: {})", tonName, eigener ? eigenerTon : "Raid-Horn");
		});
	}
}
