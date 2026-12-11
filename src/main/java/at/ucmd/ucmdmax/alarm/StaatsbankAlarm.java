package at.ucmd.ucmdmax.alarm;

import java.util.Locale;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;

import at.ucmd.ucmdmax.UcmdMax;

/**
 * Staatsbank-Alarm: Kommt vom Server die Meldung
 * "sᴛᴀᴀᴛsʙᴀɴᴋ » ALARM! Einbruch in den Haupttresor - Schalterhalle!",
 * spielt die Mod einen Ton und zeigt einen Titel. So merken es auch Medics,
 * die gerade ausgetabbt sind (Minecraft spielt Ton auch im Hintergrund).
 *
 * <p>Ton: Hat ein Ressourcenpaket einen Sound "ucmdmax:alarm" (z.B. ein eigenes Lied),
 * wird der gespielt. Sonst das Raid-Horn aus Minecraft. Die Mod selbst enthaelt keine Musik.
 */
public final class StaatsbankAlarm {
	private static final Identifier EIGENER_TON = Identifier.fromNamespaceAndPath(UcmdMax.MOD_ID, "alarm");
	/** Hoechstens ein Alarm pro Minute, falls die Meldung mehrfach kommt. */
	private static final long PAUSE_MS = 60_000;

	private static long letzterAlarm;
	private static SoundInstance laeuft;

	private StaatsbankAlarm() {
	}

	public static void registrieren() {
		// Nur System-Nachrichten vom Server, nicht der Chat von Spielern
		ClientReceiveMessageEvents.GAME.register((nachricht, actionbar) -> {
			if (istAlarm(nachricht.getString())) {
				ausloesen(false);
			}
		});
	}

	/**
	 * Erkennt die Meldung auch dann, wenn der Server den Namen in Kapitaelchen (sᴛᴀᴀᴛsʙᴀɴᴋ)
	 * oder normal schreibt, und egal ob mit langem oder kurzem Strich.
	 * Die Nachricht muss mit "Staatsbank »" anfangen, damit Spieler den Alarm nicht per /msg ausloesen.
	 */
	public static boolean istAlarm(String text) {
		String t = normalisieren(text).strip();
		return t.startsWith("staatsbank »")
				&& t.contains("alarm!")
				&& t.contains("einbruch in den haupttresor");
	}

	/** Kapitaelchen wie ᴀ ʙ ᴄ in normale Buchstaben umwandeln, alles klein. */
	static String normalisieren(String text) {
		String kapitaelchen = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢ";
		String normal = "abcdefghijklmnopqrstuvwyz";
		StringBuilder sb = new StringBuilder(text.length());
		for (char c : text.toCharArray()) {
			int i = kapitaelchen.indexOf(c);
			sb.append(i >= 0 ? normal.charAt(i) : c);
		}
		return sb.toString().toLowerCase(Locale.ROOT);
	}

	/** @param test true = /ucmdmax alarm test (ignoriert Pause und an/aus) */
	public static void ausloesen(boolean test) {
		if (!test && !UcmdMax.konfig().staatsbankAlarm()) {
			return;
		}
		long jetzt = System.currentTimeMillis();
		if (!test && jetzt - letzterAlarm < PAUSE_MS) {
			return;
		}
		letzterAlarm = jetzt;

		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			SoundManager sounds = mc.getSoundManager();
			boolean eigener = sounds.getSoundEvent(EIGENER_TON) != null;
			SoundEvent ton = eigener ? SoundEvent.createVariableRangeEvent(EIGENER_TON) : SoundEvents.RAID_HORN.value();
			if (laeuft != null) {
				sounds.stop(laeuft);
			}
			laeuft = SimpleSoundInstance.forUI(ton, 1.0f, 1.0f);
			sounds.play(laeuft);
			UcmdMax.LOG.info("Staatsbank-Alarm{} (Ton: {})", test ? " (Test)" : "", eigener ? EIGENER_TON : "Raid-Horn");

			mc.gui.hud.setTimes(10, 100, 20);
			mc.gui.hud.setTitle(Component.literal("BANKALARM").withStyle(ChatFormatting.RED));
			mc.gui.hud.setSubtitle(Component.literal("Staatsbank: Einbruch in den Haupttresor").withStyle(ChatFormatting.GOLD));
			UcmdMax.chat(Component.literal("Staatsbank-Alarm! ").withStyle(ChatFormatting.RED)
					.append(Component.literal("Ton stoppen: /ucmdmax alarm stopp").withStyle(ChatFormatting.GRAY)));
		});
	}

	public static void stoppen() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (laeuft != null) {
				mc.getSoundManager().stop(laeuft);
				laeuft = null;
			}
		});
	}
}
