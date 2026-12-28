package at.ucmd.ucmdmax.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import at.ucmd.ucmdmax.UcmdMax;
import at.ucmd.ucmdmax.akti.AktiListe;
import at.ucmd.ucmdmax.akti.AktiListe.Eintrag;
import at.ucmd.ucmdmax.akti.AktiListe.Paar;
import at.ucmd.ucmdmax.api.ApiFehler;
import at.ucmd.ucmdmax.api.BotApi;

/**
 * Alle Angaben eines Eintrags. Noch nicht kontrollierte Eintraege kann man loeschen
 * (zweimal klicken, damit es nicht aus Versehen passiert). Kontrollierte aendert nur die Leitung.
 */
public final class EintragScreen extends UcmdScreen {
	private static final long BESTAETIGEN_MS = 5000;
	private static final int OBEN = 44;

	private final AktiListe liste;
	private final Eintrag eintrag;
	private final int filter;
	private final int seite;

	private List<FormattedCharSequence> zeilen = List.of();
	private int scroll;
	private Button loeschen;
	private boolean sicher;
	private long sicherSeit;
	private boolean sendet;
	private boolean veraltet;
	private String meldung;

	EintragScreen(AktiListe liste, Eintrag eintrag, int filter, int seite) {
		super(Component.literal(eintrag.titel()));
		this.liste = liste;
		this.eintrag = eintrag;
		this.filter = filter;
		this.seite = seite;
	}

	private int unten() {
		return this.height - 54;
	}

	private int zeilenHoehe() {
		return this.font.lineHeight + 2;
	}

	@Override
	protected void init() {
		// Angaben umbrechen: "Label: Wert", Label grau, Wert weiss, Leiter-Bemerkung ganz unten
		int textBreite = Math.min(380, this.width - 30);
		List<FormattedCharSequence> neu = new ArrayList<>();
		for (Paar p : eintrag.felder()) {
			neu.addAll(this.font.split(Component.literal(p.label() + ": ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(p.wert()).withStyle(ChatFormatting.WHITE)), textBreite));
		}
		if (!eintrag.leitung().isBlank()) {
			neu.addAll(this.font.split(Component.literal("Leitung: ").withStyle(ChatFormatting.GOLD)
					.append(Component.literal(eintrag.leitung()).withStyle(ChatFormatting.WHITE)), textBreite));
		}
		zeilen = neu;
		scroll = Math.clamp(scroll, 0, maxScroll());

		int bw = 110;
		int x = this.width / 2 - bw - 2;
		int y = this.height - 26;
		loeschen = knopf(loeschenText(), x, y, bw, b -> loeschenKlick());
		// Der Zustand steckt in den Feldern, nicht im Knopf: init() laeuft auch bei Fenstergroessen-Aenderung neu
		loeschen.active = eintrag.loeschbar() && !sendet && !veraltet;
		if (!eintrag.loeschbar()) {
			loeschen.setTooltip(Tooltip.create(Component.literal(
					"Kontrollierte Aktis kann nur die Leitung ändern oder löschen.")));
		}
		knopf("Zurück zur Liste", x + bw + 4, y, bw, b -> zurueck());
	}

	private Component loeschenText() {
		if (sendet) {
			return Component.literal("Wird gelöscht...");
		}
		if (sicher) {
			return Component.literal("Wirklich löschen?").withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
		}
		return Component.literal("Löschen").withStyle(ChatFormatting.RED);
	}

	private int maxScroll() {
		int sichtbareZeilen = Math.max(1, (unten() - OBEN) / zeilenHoehe());
		return Math.max(0, zeilen.size() - sichtbareZeilen);
	}

	private void zurueck() {
		if (sendet) { // Waehrend des Loeschens nicht weg: sonst bleibt eine veraltete Liste stehen
			return;
		}
		if (veraltet) { // Der Eintrag gibt es nicht mehr oder wurde kontrolliert -> Liste neu laden
			ListeScreen.letzterFilter = filter;
			this.minecraft.gui.setScreen(new LadeScreen(LadeScreen.Ziel.LISTE));
		} else {
			this.minecraft.gui.setScreen(new ListeScreen(liste, filter, seite));
		}
	}

	@Override
	public void onClose() {
		zurueck();
	}

	private void loeschenKlick() {
		if (sendet || !eintrag.loeschbar()) {
			return;
		}
		if (!sicher) {
			sicher = true;
			sicherSeit = System.currentTimeMillis();
			meldung = null;
			loeschen.setMessage(loeschenText());
			return;
		}

		sendet = true;
		loeschen.active = false;
		loeschen.setMessage(loeschenText());
		BotApi api = UcmdMax.api();
		api.danach(api.aktiLoeschen(eintrag.id()), antwort -> {
			sendet = false;
			UcmdMax.chat(Component.literal("✔ Eintrag gelöscht: " + eintrag.titel() + " vom " + eintrag.datum())
					.withStyle(ChatFormatting.GREEN));
			if (this.minecraft.gui.screen() == this) {
				ListeScreen.letzterFilter = filter;
				this.minecraft.gui.setScreen(new LadeScreen(LadeScreen.Ziel.LISTE));
			}
		}, (ApiFehler f) -> {
			sendet = false;
			sicher = false;
			meldung = f.getMessage();
			// 404 = gibt es nicht mehr, 409 = inzwischen kontrolliert: die Liste ist veraltet
			veraltet = f.status() == 404 || f.status() == 409;
			loeschen.setMessage(loeschenText());
			loeschen.active = !veraltet;
		});
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int max = maxScroll();
		if (max > 0 && scrollY != 0) {
			scroll = Math.clamp(scroll + (scrollY > 0 ? -1 : 1), 0, max);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// Die Sicherheitsabfrage laeuft nach ein paar Sekunden ab
		if (sicher && !sendet && System.currentTimeMillis() - sicherSeit > BESTAETIGEN_MS) {
			sicher = false;
			loeschen.setMessage(loeschenText());
		}

		super.extractRenderState(g, mouseX, mouseY, delta);
		mitte(g, Component.literal(eintrag.titel()).withStyle(ChatFormatting.GOLD), 10, GOLD);
		Component status = eintrag.kontrolliert()
				? Component.literal("✔ Kontrolliert").withStyle(ChatFormatting.GREEN)
				: Component.literal("Noch nicht kontrolliert").withStyle(ChatFormatting.GOLD);
		g.centeredText(this.font, status, this.width / 2, 24, WEISS);
		if (!eintrag.kontrolliert()) {
			mitte(g, "Offene Aktis zählen erst, wenn die Leitung sie kontrolliert hat.", 34, DUNKELGRAU);
		}

		int textLinks = (this.width - Math.min(380, this.width - 30)) / 2;
		int sichtbareZeilen = Math.max(1, (unten() - OBEN) / zeilenHoehe());
		for (int i = 0; i < sichtbareZeilen; i++) {
			int index = scroll + i;
			if (index >= zeilen.size()) {
				break;
			}
			g.text(this.font, zeilen.get(index), textLinks, OBEN + i * zeilenHoehe(), WEISS);
		}
		if (maxScroll() > 0 && meldung == null) { // gleicher Platz wie die Fehlermeldung
			g.text(this.font, Component.literal("Mausrad: weitere Zeilen"), textLinks, unten() + 2, DUNKELGRAU);
		}

		if (meldung != null) {
			mitteUmbrochen(g, Component.literal(meldung), this.height - 50, Math.min(380, this.width - 20), ROT, 2);
		}
	}
}
