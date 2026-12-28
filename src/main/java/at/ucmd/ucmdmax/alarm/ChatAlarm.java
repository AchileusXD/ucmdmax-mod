package at.ucmd.ucmdmax.alarm;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;

import at.ucmd.ucmdmax.UcmdMax;

/**
 * Alarm-Toene bei bestimmten Server-Meldungen im Chat. So merken es auch Medics,
 * die gerade ausgetabbt sind (Minecraft spielt Ton auch im Hintergrund).
 * Es kommt nur ein Ton - keine Anzeige im Spiel. In den Einstellungen
 * (/ucmdmax einstellungen) kann jeder Alarm abgeschaltet und leiser gestellt werden.
 *
 * <p>Ton: Liegt eine Datei alarm.wav/.ogg (bzw. bombe...) in config/ucmdmax/sounds/, wird die
 * gespielt. Sonst, wenn ein Ressourcenpaket assets/ucmdmax/sounds/&lt;name&gt;.ogg
 * (und den Eintrag in sounds.json) mitbringt, die. Sonst das Raid-Horn aus Minecraft.
 * Die Mod selbst enthaelt keine Musik.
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

	/** Farbcodes wie §e oder §6, falls sie als Text in der Nachricht stehen. */
	private static final Pattern FARBCODE = Pattern.compile("§.");
	/** Alles vor dem eigentlichen Text: Uhrzeiten und Zeichen wie ┃ » ●, aber keine Woerter. */
	private static final Pattern VORSPANN = Pattern.compile("^(?:\\d{1,2}:\\d{2}(?::\\d{2})?|[^\\p{L}\\p{N}_])+");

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
	 * Der Server setzt Farbcodes, Zeichen und die Uhrzeit davor, z.B.
	 * "§e┃ §621:12:31 §8» §r● sᴛᴀᴀᴛsʙᴀɴᴋ » ALARM! ...". Das wird abgeschnitten, danach muss
	 * die Meldung mit dem bekannten Text ANFANGEN. So kann kein Spieler den Alarm per Chat
	 * oder /msg ausloesen, denn dort steht vorher sein Name. Kapitaelchen und Gross/klein sind egal.
	 */
	public static String erkennen(String text) {
		String t = normalisieren(FARBCODE.matcher(text).replaceAll(""));
		t = VORSPANN.matcher(t).replaceFirst("");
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
		// Abgeschaltete Alarme zaehlen nicht als ausgeloest
		if (!UcmdMax.konfig().alarmAn(tonName)) {
			return;
		}
		Art art = ARTEN.stream().filter(a -> a.ton.equals(tonName)).findFirst().orElseThrow();
		long jetzt = System.currentTimeMillis();
		if (jetzt - art.letzterAlarm < PAUSE_MS) {
			return;
		}
		art.letzterAlarm = jetzt;
		abspielen(tonName, null);
	}

	/**
	 * Spielt den Ton eines Alarms: erst die eigene Datei aus config/ucmdmax/sounds/, dann ein
	 * Ressourcenpaket, sonst das Raid-Horn. Die Lautstaerke kommt aus den Einstellungen.
	 * {@code hinweis} (darf null sein) bekommt eine Meldung, falls die eigene Datei nicht ging.
	 */
	public static void abspielen(String tonName, Consumer<String> hinweis) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			float lautstaerke = UcmdMax.konfig().alarmLautstaerke() / 100f;
			Path datei = EigenerTon.finden(tonName);
			if (datei == null) {
				standardTon(mc, tonName, lautstaerke);
				return;
			}
			// Gesamtlautstaerke von Minecraft gilt auch fuer die eigene Datei
			float gesamt = lautstaerke * mc.options.getSoundSourceVolume(SoundSource.MASTER);
			EigenerTon.abspielen(datei, gesamt, ok -> mc.execute(() -> {
				if (ok) {
					UcmdMax.LOG.info("Chat-Alarm {} (Datei: {})", tonName, datei.getFileName());
				} else {
					UcmdMax.LOG.warn("Eigener Ton {} ging nicht, nehme den Standard-Ton", datei.getFileName());
					if (hinweis != null) {
						hinweis.accept("Die Datei " + datei.getFileName()
								+ " konnte nicht abgespielt werden (kaputt, leer oder zu lang). Es kommt der Standard-Ton.");
					}
					standardTon(mc, tonName, lautstaerke);
				}
			}));
		});
	}

	/** Was der Alarm gerade abspielen wuerde, als kurzer Text fuer die Einstellungen. */
	public static String quelle(String tonName) {
		Path datei = EigenerTon.finden(tonName);
		return datei != null ? "Datei " + datei.getFileName() : null;
	}

	private static void standardTon(Minecraft mc, String tonName, float lautstaerke) {
		Identifier eigenerTon = Identifier.fromNamespaceAndPath(UcmdMax.MOD_ID, tonName);
		Identifier datei = Identifier.fromNamespaceAndPath(UcmdMax.MOD_ID, "sounds/" + tonName + ".ogg");
		SoundManager sounds = mc.getSoundManager();
		// Ton aus dem Ressourcenpaket nur, wenn es den Eintrag UND die Datei mitbringt
		boolean paket = sounds.getSoundEvent(eigenerTon) != null
				&& mc.getResourceManager().getResource(datei).isPresent();
		SoundEvent ton = paket ? SoundEvent.createVariableRangeEvent(eigenerTon) : SoundEvents.RAID_HORN.value();
		if (laeuft != null) {
			sounds.stop(laeuft);
		}
		laeuft = SimpleSoundInstance.forUI(ton, 1.0f, lautstaerke);
		sounds.play(laeuft);
		UcmdMax.LOG.info("Chat-Alarm {} (Ton: {})", tonName, paket ? eigenerTon : "Raid-Horn");
	}
}
