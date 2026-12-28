package at.ucmd.ucmdmax.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import at.ucmd.ucmdmax.UcmdMax;
import at.ucmd.ucmdmax.api.ApiFehler;
import at.ucmd.ucmdmax.api.BotApi;

/**
 * Laedt vom Bot, was als Naechstes angezeigt wird (Formular zum Eintragen oder die Liste der eigenen Aktis).
 * Zeigt Fehler verstaendlich an.
 */
public final class LadeScreen extends UcmdScreen {
	public enum Ziel {
		/** Kategorien, Felder und Dropdowns fuer /ucmdmax newakti. */
		EINTRAGEN,
		/** Die eigenen Aktis fuer /ucmdmax aktis. */
		LISTE
	}

	private final Ziel ziel;
	private boolean gestartet;
	private ApiFehler fehler;
	private Button nochmal;

	public LadeScreen() {
		this(Ziel.EINTRAGEN);
	}

	public LadeScreen(Ziel ziel) {
		super(Component.literal(ziel == Ziel.LISTE ? "Meine Aktis" : "Neue Akti eintragen"));
		this.ziel = ziel;
	}

	@Override
	protected void init() {
		int y = this.height / 2 + 34;
		nochmal = knopf("Erneut versuchen", this.width / 2 - 104, y, 100, b -> laden());
		knopf("Schließen", this.width / 2 + 4, y, 100, b -> onClose());
		nochmal.visible = fehler != null;
		if (!gestartet) {
			gestartet = true;
			laden();
		}
	}

	private void laden() {
		fehler = null;
		nochmal.visible = false;
		BotApi api = UcmdMax.api();
		if (ziel == Ziel.LISTE) {
			api.danach(api.aktiListe(), liste -> {
				if (this.minecraft.gui.screen() == this) {
					this.minecraft.gui.setScreen(new ListeScreen(liste));
				}
			}, this::fehlerZeigen);
		} else {
			api.danach(api.aktiFormular(), formular -> {
				if (this.minecraft.gui.screen() == this) {
					this.minecraft.gui.setScreen(new KategorieScreen(formular));
				}
			}, this::fehlerZeigen);
		}
	}

	private void fehlerZeigen(ApiFehler f) {
		fehler = f;
		nochmal.visible = true;
	}

	private String fehlerText() {
		// Aeltere Bot-Versionen kennen die Liste noch nicht (Seite nicht gefunden)
		if (ziel == Ziel.LISTE && fehler.status() == 404) {
			return "Dieser Bot kann die Akti-Liste noch nicht. Der Bot muss aktualisiert werden, "
					+ "bitte bei der Leitung melden.";
		}
		return fehler.getMessage();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		mitte(g, this.title, this.height / 2 - 46, GOLD);
		if (fehler == null) {
			String punkte = ".".repeat(1 + (int) (System.currentTimeMillis() / 400 % 3));
			mitte(g, (ziel == Ziel.LISTE ? "Lade deine Aktis" : "Lade dein Akti-Blatt") + punkte,
					this.height / 2 - 10, GRAU);
		} else {
			mitteUmbrochen(g, Component.literal(fehlerText()), this.height / 2 - 24,
					Math.min(340, this.width - 40), ROT);
		}
	}
}
