package at.ucmd.ucmdmax.gui;

import java.util.function.Supplier;

import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import at.ucmd.ucmdmax.UcmdMax;
import at.ucmd.ucmdmax.alarm.ChatAlarm;
import at.ucmd.ucmdmax.alarm.EigenerTon;

/**
 * Einstellungen der Alarm-Toene: jeden Alarm an/aus, Lautstaerke, Test-Knoepfe und der Ordner
 * fuer eigene Toene. Geht auch ohne Verbindung zum Bot (/ucmdmax einstellungen).
 */
public final class EinstellungenScreen extends UcmdScreen {
	private static final String[][] ALARME = {
			{"alarm", "Staatsbank-Alarm"},
			{"bombe", "Bomben-Warnung"},
	};

	private final Supplier<Screen> zurueck;
	private LautstaerkeRegler regler;
	private int[] zeilenY;
	private int obenY;

	/** {@code zurueck} liefert den Bildschirm, zu dem "Fertig" zurueckgeht (null = Spiel). */
	public EinstellungenScreen(Supplier<Screen> zurueck) {
		super(Component.literal("Einstellungen"));
		this.zurueck = zurueck;
	}

	@Override
	protected void init() {
		int breite = 220;
		int x = (this.width - breite) / 2;
		int hoehe = ALARME.length * 36 + 24 + 24 + 30 + 36 + 28;
		obenY = Math.max(8, (this.height - hoehe) / 2);
		zeilenY = new int[ALARME.length];

		int y = obenY + 36;
		for (int i = 0; i < ALARME.length; i++) {
			String ton = ALARME[i][0];
			int index = i;
			zeilenY[i] = y;
			knopf(schalterText(index), x, y, breite - 62, b -> {
				UcmdMax.konfig().setAlarmAn(ton, !UcmdMax.konfig().alarmAn(ton));
				b.setMessage(schalterText(index));
			});
			knopf("Testen", x + breite - 58, y, 58, b -> testen(ton));
			y += 36;
		}

		regler = addRenderableWidget(new LautstaerkeRegler(x, y, breite));
		y += 24;
		knopf("Ordner für eigene Töne öffnen", x, y, breite, b -> ordnerOeffnen(EigenerTon.ordnerAnlegen()));
		y += 24;
		knopf("Fertig", x, y + 6, breite, b -> onClose());
	}

	/** Oeffnet den Ordner im Datei-Explorer des Betriebssystems. */
	private static void ordnerOeffnen(java.nio.file.Path ordner) {
		String pfad = ordner.toAbsolutePath().toString();
		String[] befehl = switch (Util.getPlatform()) {
			case WINDOWS -> new String[] {"explorer.exe", pfad};
			case OSX -> new String[] {"open", pfad};
			default -> new String[] {"xdg-open", pfad};
		};
		try {
			new ProcessBuilder(befehl).start();
		} catch (java.io.IOException e) {
			UcmdMax.chatFehler("Der Ordner konnte nicht geöffnet werden: " + pfad);
		}
	}

	private Component schalterText(int index) {
		boolean an = UcmdMax.konfig().alarmAn(ALARME[index][0]);
		return Component.literal(ALARME[index][1] + ": " + (an ? "AN" : "AUS"));
	}

	private void testen(String ton) {
		// Test spielt immer, auch wenn der Alarm abgeschaltet ist
		ChatAlarm.abspielen(ton, UcmdMax::chatFehler);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(zurueck == null ? null : zurueck.get());
	}

	@Override
	public void removed() {
		// Lautstaerke erst beim Schliessen speichern, nicht bei jedem Ziehen
		// Der Wert steht schon im Speicher (auch nach einer Groessenaenderung), jetzt auf die Platte
		UcmdMax.konfig().speichern();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		mitte(g, "UCMD Max - Einstellungen", obenY, GOLD);
		mitte(g, "Alarm-Töne bei Chat-Meldungen", obenY + 16, GRAU);
		int x = (this.width - 220) / 2;
		for (int i = 0; i < ALARME.length; i++) {
			String quelle = ChatAlarm.quelle(ALARME[i][0]);
			String text = quelle != null ? "Ton: " + quelle : "Ton: Standard (Raid-Horn)";
			g.text(this.font, kuerzen(text, 216), x + 2, zeilenY[i] + 23, quelle != null ? GRUEN : DUNKELGRAU);
		}
		int unten = zeilenY[ALARME.length - 1] + 36 + 24 + 24 + 32;
		mitteUmbrochen(g, Component.literal("Eigener Ton: alarm.wav/.ogg bzw. bombe.wav/.ogg in den Ordner legen. "
				+ "MP3 vorher umwandeln."), unten, Math.min(300, this.width - 20), DUNKELGRAU, 3);
	}

	/** Regler 0-100 % fuer die Lautstaerke der Alarm-Toene. */
	private static final class LautstaerkeRegler extends AbstractSliderButton {
		boolean veraendert;

		LautstaerkeRegler(int x, int y, int breite) {
			super(x, y, breite, 20, Component.empty(), UcmdMax.konfig().alarmLautstaerke() / 100.0);
			updateMessage();
		}

		int prozent() {
			return (int) Math.round(this.value * 100);
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal("Lautstärke: " + prozent() + " %"));
		}

		@Override
		protected void applyValue() {
			// Sofort im Speicher (Testen und Groessenaenderung), auf Platte beim Schliessen
			veraendert = true;
			UcmdMax.konfig().setAlarmLautstaerkeLokal(prozent());
		}
	}
}
