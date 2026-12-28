package at.ucmd.ucmdmax.akti;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import at.ucmd.ucmdmax.api.BotApi;

/**
 * Was der Bot unter /api/v1/akti/meine schickt: die eigenen Aktis (neueste zuerst)
 * und je Bereich die Zaehler und Punkte. Gezaehlt wird nur, was die Leitung kontrolliert hat.
 */
public record AktiListe(String blatt, String url, String ingame, String gesamt, List<Uebersicht> uebersicht,
		List<Eintrag> eintraege) {

	/** Zaehler je Bereich (Roleplay, Großereignis, ...). {@code punkte} kommt als fertiger Text vom Server. */
	public record Uebersicht(String key, String titel, int gesamt, int kontrolliert, int offen, String punkte) {
	}

	/** Eine Zeile "Art: KU" im Detail eines Eintrags. */
	public record Paar(String label, String wert) {
	}

	public record Eintrag(String id, String kategorie, String titel, String datum, String art, boolean kontrolliert,
			boolean loeschbar, String erstellt, String leitung, List<Paar> felder) {

		/**
		 * Ein kurzer Hinweis fuer die Liste, z.B. der Patient bei Roleplay oder der Ort bei Grossereignissen:
		 * das erste Feld, das kein Datum/Art, kein Link, kein Ja/Nein und keine Bemerkung/Geldsumme ist.
		 */
		public String kurzinfo() {
			for (Paar p : felder) {
				String label = p.label().toLowerCase(Locale.ROOT);
				String wert = p.wert();
				if (label.equals("datum") || label.equals("art") || label.contains("bemerkung") || label.contains("geld")
						|| wert.startsWith("http") || wert.equals("Ja") || wert.equals("Nein")) {
					continue;
				}
				return wert;
			}
			return "";
		}
	}

	public int anzahlEintraege() {
		return uebersicht.stream().mapToInt(Uebersicht::gesamt).sum();
	}

	public static AktiListe aus(JsonObject json) {
		List<Uebersicht> uebersicht = new ArrayList<>();
		for (JsonObject u : objekte(json.get("uebersicht"))) {
			uebersicht.add(new Uebersicht(BotApi.text(u, "key", ""), BotApi.text(u, "titel", "?"),
					BotApi.zahl(u, "gesamt", 0), BotApi.zahl(u, "kontrolliert", 0), BotApi.zahl(u, "offen", 0),
					BotApi.text(u, "punkte", "0")));
		}
		List<Eintrag> eintraege = new ArrayList<>();
		for (JsonObject e : objekte(json.get("eintraege"))) {
			List<Paar> felder = new ArrayList<>();
			for (JsonObject f : objekte(e.get("felder"))) {
				felder.add(new Paar(BotApi.text(f, "label", "?"), BotApi.text(f, "wert", "")));
			}
			eintraege.add(new Eintrag(BotApi.text(e, "id", ""), BotApi.text(e, "kategorie", ""),
					BotApi.text(e, "titel", "?"), BotApi.text(e, "datum", ""), BotApi.text(e, "art", ""),
					BotApi.bool(e, "kontrolliert", false), BotApi.bool(e, "loeschbar", false),
					BotApi.text(e, "erstellt", ""), BotApi.text(e, "leitung", ""), List.copyOf(felder)));
		}
		// "ingame" und "gesamt" gibt es erst bei neueren Bot-Versionen; leer = nicht anzeigen
		return new AktiListe(BotApi.text(json, "blatt", "?"), BotApi.text(json, "url", ""),
				BotApi.text(json, "ingame", ""), BotApi.text(json, "gesamt", ""),
				List.copyOf(uebersicht), List.copyOf(eintraege));
	}

	/** Punkte mehrerer Bereiche zusammenzaehlen ("7" + "2,5" = "9,5"). */
	public static String punkteSumme(List<Uebersicht> bereiche) {
		double summe = 0;
		for (Uebersicht u : bereiche) {
			try {
				summe += Double.parseDouble(u.punkte().replace(',', '.'));
			} catch (NumberFormatException e) {
				// unlesbare Zahl zaehlt als 0
			}
		}
		return summe == Math.rint(summe) ? String.valueOf((long) summe) : String.format(Locale.GERMANY, "%.1f", summe);
	}

	private static List<JsonObject> objekte(JsonElement e) {
		List<JsonObject> liste = new ArrayList<>();
		if (e != null && e.isJsonArray()) {
			for (JsonElement x : (JsonArray) e) {
				if (x.isJsonObject()) {
					liste.add(x.getAsJsonObject());
				}
			}
		}
		return liste;
	}
}
