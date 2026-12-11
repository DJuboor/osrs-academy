package academy.jvm;

import java.awt.image.BufferedImage;
import java.io.File;
import academy.awt.Host;

/**
 * The phone's Java on this machine's JVM, with no window: the same client classes, AWT stand-in and generated Swing
 * the app is compiled from (jvm.sh puts them where the JVM's own desktop classes would be, and leaves those out), with
 * a host that keeps the frame instead of showing it. For looking at the phone's screens and RuneLite's layer without
 * the simulator: the client's test driver (-Dacademy.driver=port) clicks and types, and a file named "want" in the shots
 * folder is answered with the frame as screen.png. Text of fonts other than RuneScape's is not drawn (no text engine).
 * Main home-dir config.json WIDTHxHEIGHT inset shots-dir
 */
public final class Main {
	private static volatile int[] frame;
	private static volatile int width, height;

	public static void main(String[] args) throws Exception {
		File home = new File(args[0]), shots = new File(args[4]);
		home.mkdirs();
		shots.mkdirs();
		System.setProperty("user.home", home.getPath());
		System.setProperty("clientHomeOverride", home.getPath() + "/");
		Host.width = Integer.parseInt(args[2].substring(0, args[2].indexOf('x')));
		Host.height = Integer.parseInt(args[2].substring(args[2].indexOf('x') + 1));
		Host.screen = (pixels, w, h) -> {
			frame = pixels;
			width = w;
			height = h;
		};
		Host.desk = new Host.Desk() {
			@Override
			public void open(String url) {
				System.out.println("academy.jvm: open " + url);
			}

			@Override
			public String clipboard() {
				return null;
			}

			@Override
			public void clipboard(String text) {
			}
		};
		rt4.AcademyPhone.on = true;
		rt4.AcademyPhone.insetLeft = Integer.parseInt(args[3]);
		Thread shooter = new Thread(() -> {
			File want = new File(shots, "want");
			for (; ; ) {
				try {
					Thread.sleep(100);
					int[] f = frame;
					if (want.exists() && f != null) {
						BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB, f.clone());
						File part = new File(shots, "screen.png.part");
						javax.imageio.ImageIO.write(image, "png", part);
						part.renameTo(new File(shots, "screen.png"));
						want.delete();
					}
				} catch (InterruptedException e) {
					return;
				} catch (Exception e) {
					e.printStackTrace();
				}
			}
		}, "shots");
		shooter.setDaemon(true);
		shooter.start();
		Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
			System.err.println("academy.jvm: thread " + t.getName() + " ended:");
			e.printStackTrace();
		});
		rt4.client.main(new String[] {"--config", args[1]});
		Thread.currentThread().join(); // the client's threads are daemons: on the desktop AWT's own thread keeps the JVM up
	}

	private Main() {
	}
}
