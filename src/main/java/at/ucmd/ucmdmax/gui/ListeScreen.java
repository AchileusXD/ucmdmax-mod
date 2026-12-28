package at.ucmd.ucmdmax.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import at.ucmd.ucmdmax.akti.AktiListe;
import at.ucmd.ucmdmax.akti.AktiListe.Eintrag;
import at.ucmd.ucmdmax.akti.AktiListe.Uebersicht;

/**
 * "Meine Aktis": Zaehler und Punkte je Bereich oben, darunter die Eintraege (neueste zuerst).
 * Ein Klick auf einen Eintrag zeigt alle Angaben und erlaubt, noch nicht kontrollierte zu loeschen.
 */
public final class ListeScreen extends UcmdScreen {
	private static final int ZEILE = 22;
	private static final int LISTE_OBEN = 76;

	/** Gewaehlter Bereich bleibt beim Aktualisieren und Zurueckgehen erhalten (-1 = alle). */
	static int letzterFilter = -1;

	private final AktiListe liste;
	private int filter;
	private int seite;

	private final List<Button> zeilen = new ArrayList<>();
	private List<Eintrag> sichtbar = List.of();
	private int proSeite = 1;
	private int seiten = 1;
	private int breite;
	private int links;
	private Button vorher;
	private Button weiter;

	public ListeScreen(AktiListe liste) {
		this(liste, letzterFilter, 0);
	}

	ListeScreen(AktiListe liste, int filter, int seite) {
		super(Component.literal("Meine Aktis"));
		this.liste = liste;
		this.filter = filter >= 0 && filter < liste.uebersicht().size() ? filter : -1;
		this.seite = seite;
	}

	@Override
	protected void init() {
		zeilen.clear();
		breite = Math.min(400, this.width - 20);
		links = (this.width - breite) / 2;

		// Bereiche waehlen: Alle + je ein Knopf
		int n = liste.uebersicht().size() + 1;
		int knopfBreite = (breite - (n - 1) * 2) / n;
		for (int i = -1; i < liste.uebersicht().size(); i++) {
			int index = i;
			String name = i < 0 ? "Alle" : liste.uebersicht().get(i).titel();
			Component text = Component.literal(kuerzen(name, knopfBreite - 8));
			if (i == filter) {
				text = Component.literal(kuerzen(name, knopfBreite - 8)).withStyle(ChatFormatting.GREEN);
			}
			knopf(text, links + (i + 1) * (knopfBreite + 2), 34, knopfBreite, b -> {
				filter = index;
				letzterFilter = index;
				seite = 0;
				rebuildWidgets();
			});
		}

		// Zeilen der Liste
		int unten = this.height - 54;
		proSeite = Math.max(1, (unten - LISTE_OBEN) / ZEILE);
		for (int i = 0; i < proSeite; i++) {
			int platz = i;
			zeilen.add(knopf("", links, LISTE_OBEN + i * ZEILE, breite, b -> oeffnen(platz)));
		}

		vorher = knopf("◀", this.width / 2 - 70, this.height - 48, 30, b -> blaettern(-1));
		weiter = knopf("▶", this.width / 2 + 40, this.height - 48, 30, b -> blaettern(1));

		int bw = Math.min(92, (breite - 6) / 4);
		int x = (this.width - (4 * bw + 6)) / 2;
		int y = this.height - 26;
		knopf("Neue Akti", x, y, bw, b -> this.minecraft.gui.setScreen(new LadeScreen()));
		knopf("Aktualisieren", x + bw + 2, y, bw, b -> {
			letzterFilter = filter;
			this.minecraft.gui.setScreen(new LadeScreen(LadeScreen.Ziel.LISTE));
		});
		Button website = knopf("Website", x + 2 * (bw + 2), y, bw, b -> linkOeffnen(liste.url()));
		website.active = liste.url().startsWith("https://");
		knopf("Schließen", x + 3 * (bw + 2), y, bw, b -> onClose());

		anzeigen();
	}

	private List<Uebersicht> gewaehlteBereiche() {
		return filter < 0 ? liste.uebersicht() : List.of(liste.uebersicht().get(filter));
	}

	private void anzeigen() {
		if (filter < 0) {
			sichtbar = liste.eintraege();
		} else {
			String key = liste.uebersicht().get(filter).key();
			sichtbar = liste.eintraege().stream().filter(e -> e.kategorie().equals(key)).toList();
		}
		seiten = Math.max(1, (sichtbar.size() + proSeite - 1) / proSeite);
		seite = Math.clamp(seite, 0, seiten - 1);
		for (int i = 0; i < zeilen.size(); i++) {
			zeilen.get(i).visible = seite * proSeite + i < sichtbar.size();
		}
		vorher.visible = seiten > 1;
		weiter.visible = seiten > 1;
		vorher.active = seite > 0;
		weiter.active = seite < seiten - 1;
	}

	private void blaettern(int richtung) {
		seite += richtung;
		anzeigen();
	}

	private void oeffnen(int platz) {
		int index = seite * proSeite + platz;
		if (index < sichtbar.size()) {
			letzterFilter = filter;
			this.minecraft.gui.setScreen(new EintragScreen(liste, sichtbar.get(index), filter, seite));
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (seiten > 1 && scrollY != 0) {
			int neu = Math.clamp(seite + (scrollY > 0 ? -1 : 1), 0, seiten - 1);
			if (neu != seite) {
				seite = neu;
				anzeigen();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		mitte(g, this.title, 10, GOLD);
		// Zeigt der Bot nur die neuesten Eintraege (Obergrenze), steht das gleich hier - kein Platz-Konflikt unten
		boolean gekuerzt = liste.eintraege().size() < liste.anzahlEintraege();
		mitte(g, "Akti-Blatt: " + liste.blatt() + (gekuerzt ? " (nur die neuesten " + liste.eintraege().size() + " Aktis)" : ""),
				22, GRAU);

		// Zaehler: nur kontrollierte Aktis zaehlen und geben Punkte
		List<Uebersicht> bereiche = gewaehlteBereiche();
		int kontrolliert = bereiche.stream().mapToInt(Uebersicht::kontrolliert).sum();
		int offen = bereiche.stream().mapToInt(Uebersicht::offen).sum();
		// Wie auf der Website: Aktipunkte (nur kontrollierte) + Ingame-Punkte der Leitung = Gesamtpunkte.
		// Ingame/Gesamt gehoeren zur ganzen Woche, deshalb nur bei "Alle".
		Component zaehler = Component.literal("Kontrolliert: " + kontrolliert).withStyle(ChatFormatting.GREEN)
				.append(Component.literal("   Offen: " + offen).withStyle(ChatFormatting.GOLD))
				.append(Component.literal("   Punkte: " + AktiListe.punkteSumme(bereiche)).withStyle(ChatFormatting.WHITE));
		if (filter < 0 && !liste.gesamt().isEmpty()) {
			zaehler = zaehler.copy()
					.append(Component.literal("   Ingame: " + liste.ingame()).withStyle(ChatFormatting.GRAY))
					.append(Component.literal("   Gesamt: " + liste.gesamt()).withStyle(ChatFormatting.AQUA));
		}
		g.centeredText(this.font, zaehler, this.width / 2, 60, WEISS);

		int platzFuerInfo = breite - 12 - 62 - (filter < 0 ? 72 : 0) - 78 - 48;
		for (int i = 0; i < zeilen.size(); i++) {
			Button b = zeilen.get(i);
			if (!b.visible) {
				continue;
			}
			Eintrag e = sichtbar.get(seite * proSeite + i);
			int y = b.getY() + 7;
			int x = links + 6;
			g.text(this.font, Component.literal(e.datum()), x, y, WEISS);
			x += 62;
			if (filter < 0) {
				g.text(this.font, Component.literal(kuerzen(e.titel(), 66)), x, y, GRAU);
				x += 72;
			}
			g.text(this.font, Component.literal(kuerzen(e.art(), 72)), x, y, WEISS);
			x += 78;
			if (platzFuerInfo > 24) {
				g.text(this.font, Component.literal(kuerzen(e.kurzinfo(), platzFuerInfo)), x, y, GRAU);
			}
			Component status = e.kontrolliert()
					? Component.literal("✔").withStyle(ChatFormatting.GREEN)
					: Component.literal("offen").withStyle(ChatFormatting.GOLD);
			g.text(this.font, status, links + breite - 6 - this.font.width(status), y, WEISS);
		}

		if (sichtbar.isEmpty()) {
			mitte(g, filter < 0 ? "Du hast noch keine Aktis eingetragen." : "Keine Aktis in diesem Bereich.",
					LISTE_OBEN + 14, GRAU);
		}
		if (seiten > 1) {
			mitte(g, "Seite " + (seite + 1) + " / " + seiten, this.height - 42, GRAU);
		}
	}
}
