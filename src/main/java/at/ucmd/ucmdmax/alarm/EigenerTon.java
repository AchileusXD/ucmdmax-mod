package at.ucmd.ucmdmax.alarm;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;

import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

import net.fabricmc.loader.api.FabricLoader;

import at.ucmd.ucmdmax.UcmdMax;

/**
 * Eigene Toene aus dem Ordner config/ucmdmax/sounds/.
 * Dort liegt zum Beispiel alarm.wav oder bombe.ogg - die Mod spielt sie statt des Standard-Tons.
 *
 * <p>Erlaubt sind WAV und OGG (Vorbis). MP3 kann Minecraft nicht abspielen, die muss man vorher
 * umwandeln. Die Datei wird in einem eigenen Thread gelesen und ueber das Java-Audio abgespielt,
 * damit das Spiel dabei nicht haengt.
 */
public final class EigenerTon {
	/** Dateiendungen, die gesucht werden (in dieser Reihenfolge). */
	private static final String[] ENDUNGEN = {".ogg", ".wav"};
	/** Groessere Dateien werden nicht geladen. */
	private static final long MAX_BYTES = 25L * 1024 * 1024;
	/** Laengere Toene werden nicht geladen. */
	private static final int MAX_SEKUNDEN = 60;

	private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "ucmdmax-ton");
		t.setDaemon(true);
		return t;
	});

	private static Clip aktuell;

	private EigenerTon() {
	}

	public static Path ordner() {
		return FabricLoader.getInstance().getConfigDir().resolve("ucmdmax").resolve("sounds");
	}

	/** Legt den Ordner an, falls er fehlt. */
	public static Path ordnerAnlegen() {
		Path ordner = ordner();
		try {
			Files.createDirectories(ordner);
		} catch (IOException e) {
			UcmdMax.LOG.warn("Ton-Ordner konnte nicht angelegt werden", e);
		}
		return ordner;
	}

	/** Die Datei fuer diesen Ton (alarm oder bombe), oder null wenn keine im Ordner liegt. */
	public static Path finden(String ton) {
		for (String endung : ENDUNGEN) {
			Path datei = ordner().resolve(ton + endung);
			if (Files.isRegularFile(datei)) {
				return datei;
			}
		}
		return null;
	}

	/** Spielt die Datei im Hintergrund. {@code ergebnis} bekommt true bei Erfolg, sonst false (Datei kaputt o.ae.). */
	public static void abspielen(Path datei, float lautstaerke, java.util.function.Consumer<Boolean> ergebnis) {
		THREAD.execute(() -> {
			boolean ok = false;
			try {
				ok = spielen(datei, lautstaerke);
			} catch (Throwable e) {
				// Auch OutOfMemoryError: der Aufrufer muss immer eine Antwort bekommen, sonst bleibt der Alarm stumm
				UcmdMax.LOG.warn("Eigener Ton {} konnte nicht abgespielt werden: {}", datei.getFileName(), e.toString());
			}
			ergebnis.accept(ok);
		});
	}

	private static boolean spielen(Path datei, float lautstaerke) throws Exception {
		if (Files.size(datei) > MAX_BYTES) {
			UcmdMax.LOG.warn("Eigener Ton {} ist zu gross (max. 25 MB)", datei.getFileName());
			return false;
		}
		String name = datei.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
		Pcm pcm = name.endsWith(".ogg") ? ogg(datei) : wav(datei);
		if (pcm == null) {
			return false;
		}
		Clip clip = AudioSystem.getClip();
		clip.open(pcm.format, pcm.daten, 0, pcm.daten.length);
		if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
			FloatControl regler = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
			float db = (float) (20.0 * Math.log10(Math.max(0.0001, lautstaerke)));
			regler.setValue(Math.max(regler.getMinimum(), Math.min(regler.getMaximum(), db)));
		}
		clip.addLineListener(ereignis -> {
			if (ereignis.getType() == LineEvent.Type.STOP) {
				clip.close();
			}
		});
		synchronized (EigenerTon.class) {
			if (aktuell != null) {
				aktuell.stop();
			}
			aktuell = clip;
		}
		clip.start();
		return true;
	}

	private record Pcm(AudioFormat format, byte[] daten) {
	}

	private static Pcm wav(Path datei) throws Exception {
		try (InputStream roh = new BufferedInputStream(Files.newInputStream(datei));
				AudioInputStream quelle = AudioSystem.getAudioInputStream(roh)) {
			AudioFormat f = quelle.getFormat();
			AudioInputStream pcm = quelle;
			if (f.getEncoding() != AudioFormat.Encoding.PCM_SIGNED || f.getSampleSizeInBits() != 16
					|| f.isBigEndian()) {
				// Alles (8/24/32 Bit, Float, ulaw ...) auf 16 Bit PCM bringen, das kann jedes Clip
				int kanaele = Math.max(1, f.getChannels());
				AudioFormat ziel = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, f.getSampleRate(), 16,
						kanaele, kanaele * 2, f.getSampleRate(), false);
				pcm = AudioSystem.getAudioInputStream(ziel, quelle);
				f = pcm.getFormat();
			}
			long maxBytes = (long) f.getFrameSize() * (long) Math.ceil(f.getFrameRate()) * MAX_SEKUNDEN;
			byte[] daten = pcm.readNBytes((int) Math.min(maxBytes, Integer.MAX_VALUE - 8));
			if (daten.length == 0) {
				return null;
			}
			// Nur ganze Frames
			int ganz = daten.length - daten.length % f.getFrameSize();
			return new Pcm(f, ganz == daten.length ? daten : java.util.Arrays.copyOf(daten, ganz));
		}
	}

	private static Pcm ogg(Path datei) throws IOException {
		byte[] roh = Files.readAllBytes(datei);
		ByteBuffer puffer = MemoryUtil.memAlloc(roh.length);
		ShortBuffer samples = null;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			puffer.put(roh).flip();
			// Erst nur die Laenge lesen, damit eine lange Datei gar nicht erst dekodiert wird
			IntBuffer fehler = stack.mallocInt(1);
			long handle = STBVorbis.stb_vorbis_open_memory(puffer, fehler, null);
			if (handle == 0L) {
				return null;
			}
			try {
				STBVorbisInfo info = STBVorbisInfo.malloc(stack);
				STBVorbis.stb_vorbis_get_info(handle, info);
				long sekunden = (long) STBVorbis.stb_vorbis_stream_length_in_samples(handle)
						/ Math.max(1, info.sample_rate());
				if (sekunden > MAX_SEKUNDEN) {
					UcmdMax.LOG.warn("Eigener Ton {} ist laenger als {} Sekunden", datei.getFileName(), MAX_SEKUNDEN);
					return null;
				}
			} finally {
				STBVorbis.stb_vorbis_close(handle);
			}
			IntBuffer kanaele = stack.mallocInt(1);
			IntBuffer rate = stack.mallocInt(1);
			samples = STBVorbis.stb_vorbis_decode_memory(puffer, kanaele, rate);
			if (samples == null) {
				return null;
			}
			int anzahlKanaele = kanaele.get(0);
			int abtastrate = rate.get(0);
			if (anzahlKanaele < 1 || anzahlKanaele > 2 || abtastrate <= 0) {
				return null;
			}
			int anzahl = samples.remaining();
			if (anzahl == 0 || anzahl / anzahlKanaele > (long) abtastrate * MAX_SEKUNDEN) {
				UcmdMax.LOG.warn("Eigener Ton {} ist leer oder laenger als {} Sekunden", datei.getFileName(), MAX_SEKUNDEN);
				return null;
			}
			byte[] daten = new byte[anzahl * 2];
			for (int i = 0; i < anzahl; i++) {
				short s = samples.get(i);
				daten[i * 2] = (byte) s;
				daten[i * 2 + 1] = (byte) (s >> 8);
			}
			return new Pcm(new AudioFormat(abtastrate, 16, anzahlKanaele, true, false), daten);
		} finally {
			if (samples != null) {
				LibCStdlib.free(samples);
			}
			MemoryUtil.memFree(puffer);
		}
	}
}
