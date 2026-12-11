package academy.ios;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.robovm.apple.foundation.NSPathUtilities;

/**
 * The app's output kept in a file under its own folder, the run before it beside it. A run that ended on screen (its
 * file does not end with going to the background: a crash, most likely) or lost a thread to an error has its last lines
 * said again at the next start, so the next bug report carries them.
 */
final class Log {
	static final String BACKGROUND = "academy.ios: background", ENDED = "academy.ios: thread ";
	private static List<String> lastRun;

	static void start(String path) {
		try {
			File dir = new File(NSPathUtilities.getHomeDirectory(), "Library/Application Support/client");
			dir.mkdirs();
			File file = path != null ? new File(path) : new File(dir, "app.log"), before = new File(dir, "app.before.log");
			if (path == null && file.isFile()) {
				List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
				boolean trouble = !lines.isEmpty() && !lines.get(lines.size() - 1).equals(BACKGROUND);
				for (String line : lines) {
					trouble |= line.startsWith(ENDED);
				}
				if (trouble) {
					lastRun = lines.subList(Math.max(0, lines.size() - 60), lines.size());
				}
				Files.move(file.toPath(), before.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
			OutputStream to = new FileOutputStream(file);
			System.setOut(new PrintStream(new Both(System.out, to), true));
			System.setErr(new PrintStream(new Both(System.err, to), true));
		} catch (IOException | RuntimeException e) {
			e.printStackTrace();
		}
	}

	static void sayLastRun() {
		if (lastRun != null) {
			System.out.println("academy.ios: the last run had trouble; its last lines:");
			for (String line : lastRun) {
				System.out.println("  | " + line);
			}
			lastRun = null;
		}
	}

	private static final class Both extends OutputStream {
		private final OutputStream a, b;

		Both(OutputStream a, OutputStream b) {
			this.a = a;
			this.b = b;
		}

		@Override
		public synchronized void write(int c) throws IOException {
			a.write(c);
			b.write(c);
		}

		@Override
		public synchronized void write(byte[] bytes, int off, int len) throws IOException {
			a.write(bytes, off, len);
			b.write(bytes, off, len);
		}

		@Override
		public void flush() throws IOException {
			a.flush();
			b.flush();
		}
	}

	private Log() {
	}
}
