package rt4;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * academy: on Windows a player's client has an entry in the Start menu with the server's name and icon, and its window
 * is that entry's: its button on the taskbar wears the icon, and pinning it pins the game. Windows takes a window for
 * its program's, here the bundled javaw.exe, which pinned starts nothing; the two are tied by an application id
 * ([appId]) the process and the shortcut both carry. The shortcut starts the same javaw.exe on the same client.jar as
 * the .bat does, so an update, which replaces only the jar, leaves it and every pinned copy of it good, and the client
 * an update starts carries the same id. Written by the client and not the zip, so it reaches the folders players
 * already have, and written again when the folder was moved. Only for the zip's client (config.json update_check, its
 * own runtime beside the jar): a developer's leaves the Start menu alone.
 */
final class AcademyShortcut {
	static final String ARGUMENTS = "-jar client.jar --config config.json"; // the .bat's
	private static final int[] SIZES = {16, 20, 24, 32, 40, 48, 64, 128, 256};
	private static final String SHELL_LINK = "00021401-0000-0000-C000-000000000046", I_SHELL_LINK = "000214F9-0000-0000-C000-000000000046",
		I_PROPERTY_STORE = "886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99", I_PERSIST_FILE = "0000010B-0000-0000-C000-000000000046",
		TASKBAR_LIST = "56FDF344-FD6D-11D0-958A-006097C9A090", I_TASKBAR_LIST = "56FDF342-FD6D-11D0-958A-006097C9A090",
		APP_USER_MODEL = "9F4C2855-9F79-4B39-A8D0-E1D42DE1D5F3"; // PKEY_AppUserModel_ID is its property 5

	private AcademyShortcut() {
	}

	/** Before the first window: Windows reads a window's application id as it opens. Nothing here may keep the game from starting. */
	static void start() {
		if (!System.getProperty("os.name", "").startsWith("Windows") || !GlobalJsonConfig.updateCheck() || AcademyDriver.ENABLED) {
			return;
		}
		File dir = new File(System.getProperty("user.dir")), java = new File(System.getProperty("java.home"), "bin\\javaw.exe");
		String appData = System.getenv("APPDATA");
		if (appData == null || !bundled(dir, java)) {
			return;
		}
		String brand = GlobalJsonConfig.brand();
		try {
			check(Function.getFunction("shell32", "SetCurrentProcessExplicitAppUserModelID").invokeInt(new Object[]{new WString(appId(brand))}));
		} catch (Throwable e) {
			System.err.println("shortcut: no application id: " + e);
			return;
		}
		File icon = new File(dir, fileName(brand) + ".ico"), link = new File(appData, "Microsoft\\Windows\\Start Menu\\Programs\\" + fileName(brand) + ".lnk");
		String[] words = {java.getPath(), dir.getPath(), ARGUMENTS, icon.getPath(), appId(brand)};
		CountDownLatch written = new CountDownLatch(1);
		Thread t = new Thread(() -> {
			try {
				byte[] ico = ico(AcademyBrand.icon());
				if (!icon.isFile() || !Arrays.equals(Files.readAllBytes(icon.toPath()), ico)) {
					File part = new File(icon.getPath() + ".part");
					Files.write(part.toPath(), ico);
					Files.move(part.toPath(), icon.toPath(), StandardCopyOption.REPLACE_EXISTING);
				}
				if (!says(link, words)) {
					write(link, java, dir, icon, appId(brand), "Play " + brand);
					System.out.println("shortcut: " + link);
					written.countDown();
					buttonAgain(link);
				}
				pins(new File(appData, "Microsoft\\Internet Explorer\\Quick Launch\\User Pinned\\TaskBar"), link, words, appId(brand));
			} catch (Throwable e) {
				System.err.println("shortcut: not written: " + e);
			} finally {
				written.countDown();
			}
		}, "academy-shortcut");
		t.setDaemon(true);
		t.start();
		try { // the first start: the window opens once its entry is there
			if (!says(link, words)) {
				written.await(5, TimeUnit.SECONDS);
			}
		} catch (IOException | InterruptedException e) {
			System.err.println("shortcut: " + e);
		}
	}

	/**
	 * The window's button taken off the taskbar and put back, once, after the entry was written: Windows looks for the
	 * entry as it makes the button and reads the Start menu a moment after a file lands there, so the first start's
	 * button found none and could not be pinned until the next start.
	 */
	private static void buttonAgain(File link) throws InterruptedException {
		Function.getFunction("shell32", "SHChangeNotify").invokeVoid(new Object[]{2, 0x1005, new WString(link.getPath()), null}); // SHCNE_CREATE, SHCNF_PATHW and SHCNF_FLUSH
		java.awt.Frame f;
		while ((f = GameShell.frame) == null || !f.isShowing() || AcademyTakeover.waits()) { // a client taking over is off the screen until it has the game
			Thread.sleep(500);
		}
		Thread.sleep(4000);
		if (!f.isShowing()) {
			return;
		}
		PointerByReference out = new PointerByReference();
		check(Function.getFunction("ole32", "CoCreateInstance").invokeInt(new Object[]{guid(TASKBAR_LIST), null, 1, guid(I_TASKBAR_LIST), out}));
		Pointer list = out.getValue(), window = com.sun.jna.Native.getWindowPointer(f);
		call(list, 3); // HrInit
		call(list, 5, window); // DeleteTab
		call(list, 4, window); // AddTab
		if (f.isActive()) {
			call(list, 6, window); // ActivateTab
		}
		method(list, 2).invokeInt(new Object[]{list}); // Release
	}

	/**
	 * The pins on the taskbar that are this game's but start it from another folder (an older one, before the game had a
	 * place of its own: AcademyInstall), pointed here. Windows keeps a pin as a copy of the Start menu's entry and reads
	 * it at a click. One that cannot be written still works while its folder is there.
	 */
	private static void pins(File taskbar, File link, String[] words, String appId) throws IOException {
		for (File pin : stale(taskbar, words, appId)) {
			try {
				Files.copy(link.toPath(), pin.toPath(), StandardCopyOption.REPLACE_EXISTING);
				Function.getFunction("shell32", "SHChangeNotify").invokeVoid(new Object[]{0x2000, 0x1005, new WString(pin.getPath()), null}); // SHCNE_UPDATEITEM
				System.out.println("shortcut: " + pin + " starts the game here now");
			} catch (IOException e) {
				System.err.println("shortcut: " + pin + " not changed: " + e);
			}
		}
	}

	/** The shortcuts in [taskbar] with this game's [appId] that do not say all of [words]. */
	static java.util.List<File> stale(File taskbar, String[] words, String appId) throws IOException {
		java.util.List<File> found = new java.util.ArrayList<>();
		File[] pins = taskbar.listFiles((d, n) -> n.toLowerCase(java.util.Locale.ROOT).endsWith(".lnk"));
		for (File pin : pins == null ? new File[0] : pins) {
			if (pin.length() < 1 << 20 && says(pin, appId) && !says(pin, words)) {
				found.add(pin);
			}
		}
		return found;
	}

	/** Whether [dir] is a player's folder as the zip has it, run by its own runtime's [java]. */
	static boolean bundled(File dir, File java) {
		return java.toPath().normalize().startsWith(dir.toPath().normalize()) && java.isFile() && new File(dir, "client.jar").isFile() && new File(dir, "config.json").isFile();
	}

	/** The server's own, so two servers' clients are two programs on the taskbar: no spaces, 128 characters at most. */
	static String appId(String brand) {
		String s = brand.replaceAll("[^\\p{L}\\p{N}]", "");
		return s.substring(0, Math.min(s.length(), 100)) + ".Client";
	}

	/** [brand] without what a Windows file name cannot have. */
	static String fileName(String brand) {
		return brand.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").trim();
	}

	/** Whether the shortcut [link] is there and names every one of [words], which it holds as UTF-16: it is written only when something changed. */
	static boolean says(File link, String... words) throws IOException {
		if (!link.isFile()) {
			return false;
		}
		String all = new String(Files.readAllBytes(link.toPath()), StandardCharsets.ISO_8859_1);
		for (String w : words) {
			if (!all.contains(new String(w.getBytes(StandardCharsets.UTF_16LE), StandardCharsets.ISO_8859_1))) {
				return false;
			}
		}
		return true;
	}

	/** [image] as an .ico with a PNG for each size Windows asks for. */
	static byte[] ico(Image image) throws IOException {
		int w = image.getWidth(null), h = image.getHeight(null), at = 6 + 16 * SIZES.length;
		ByteBuffer head = ByteBuffer.allocate(at).order(ByteOrder.LITTLE_ENDIAN);
		ByteArrayOutputStream pictures = new ByteArrayOutputStream();
		head.putShort((short) 0).putShort((short) 1).putShort((short) SIZES.length);
		for (int s : SIZES) {
			BufferedImage b = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = b.createGraphics();
			double scale = (double) s / Math.max(w, h);
			int sw = Math.max(1, (int) Math.round(w * scale)), sh = Math.max(1, (int) Math.round(h * scale));
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			// smaller: every pixel counted (bicubic alone skips most of a large picture's)
			Image fit = scale < 1 ? new javax.swing.ImageIcon(image.getScaledInstance(sw, sh, Image.SCALE_AREA_AVERAGING)).getImage() : image;
			g.drawImage(fit, (s - sw) / 2, (s - sh) / 2, sw, sh, null);
			g.dispose();
			ByteArrayOutputStream png = new ByteArrayOutputStream();
			javax.imageio.ImageIO.write(b, "png", png);
			head.put((byte) s).put((byte) s).putShort((short) 0).putShort((short) 1).putShort((short) 32).putInt(png.size()).putInt(at + pictures.size()); // 256 is written 0
			png.writeTo(pictures);
		}
		return ByteBuffer.allocate(at + pictures.size()).put(head.array()).put(pictures.toByteArray()).array();
	}

	/** The shortcut by Windows' own hand (IShellLink). The application id is a property no script or .bat can set. */
	private static void write(File link, File java, File dir, File icon, String appId, String description) {
		Function.getFunction("ole32", "CoInitializeEx").invokeInt(new Object[]{null, 2}); // this thread's alone, and it ends after
		PointerByReference out = new PointerByReference();
		check(Function.getFunction("ole32", "CoCreateInstance").invokeInt(new Object[]{guid(SHELL_LINK), null, 1, guid(I_SHELL_LINK), out}));
		Pointer shell = out.getValue();
		call(shell, 20, new WString(java.getPath())); // SetPath
		call(shell, 11, new WString(ARGUMENTS)); // SetArguments
		call(shell, 9, new WString(dir.getPath())); // SetWorkingDirectory
		call(shell, 17, new WString(icon.getPath()), 0); // SetIconLocation
		call(shell, 7, new WString(description)); // SetDescription
		call(shell, 0, guid(I_PROPERTY_STORE), out); // QueryInterface
		Pointer store = out.getValue();
		Memory key = new Memory(20), value = new Memory(24), text = new Memory(2L * (appId.length() + 1));
		key.write(0, bytes(APP_USER_MODEL), 0, 16);
		key.setInt(16, 5);
		text.setWideString(0, appId);
		value.clear();
		value.setShort(0, (short) 31); // VT_LPWSTR
		value.setPointer(8, text);
		call(store, 6, key, value); // SetValue
		call(store, 7); // Commit
		call(shell, 0, guid(I_PERSIST_FILE), out);
		Pointer file = out.getValue();
		call(file, 6, new WString(link.getPath()), 1); // Save
		for (Pointer p : new Pointer[]{file, store, shell}) {
			method(p, 2).invokeInt(new Object[]{p}); // Release
		}
	}

	private static Function method(Pointer object, int index) {
		return Function.getFunction(object.getPointer(0).getPointer((long) index * com.sun.jna.Native.POINTER_SIZE));
	}

	private static void call(Pointer object, int index, Object... args) {
		Object[] all = new Object[args.length + 1];
		all[0] = object;
		System.arraycopy(args, 0, all, 1, args.length);
		check(method(object, index).invokeInt(all));
	}

	private static void check(int hresult) {
		if (hresult < 0) {
			throw new IllegalStateException("Windows says 0x" + Integer.toHexString(hresult));
		}
	}

	private static Memory guid(String s) {
		Memory m = new Memory(16);
		m.write(0, bytes(s), 0, 16);
		return m;
	}

	/** A GUID as Windows lays it out: its first three numbers little end first. */
	static byte[] bytes(String guid) {
		java.util.UUID u = java.util.UUID.fromString(guid);
		long hi = u.getMostSignificantBits();
		return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putInt((int) (hi >>> 32)).putShort((short) (hi >>> 16)).putShort((short) hi)
			.order(ByteOrder.BIG_ENDIAN).putLong(u.getLeastSignificantBits()).array();
	}
}
