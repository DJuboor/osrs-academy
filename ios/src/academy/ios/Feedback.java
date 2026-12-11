package academy.ios;

import java.io.File;
import org.robovm.apple.coregraphics.CGRect;
import org.robovm.apple.dispatch.DispatchQueue;
import org.robovm.apple.uikit.UIBarButtonItem;
import org.robovm.apple.uikit.UIBarButtonItemStyle;
import org.robovm.apple.uikit.UIColor;
import org.robovm.apple.uikit.UIDevice;
import org.robovm.apple.uikit.UIFont;
import org.robovm.apple.uikit.UIImage;
import org.robovm.apple.uikit.UIImageView;
import org.robovm.apple.uikit.UILabel;
import org.robovm.apple.uikit.UINavigationController;
import org.robovm.apple.uikit.UISegmentedControl;
import org.robovm.apple.uikit.UITextView;
import org.robovm.apple.uikit.UIView;
import org.robovm.apple.uikit.UIViewContentMode;
import org.robovm.apple.uikit.UIViewController;
import rt4.AcademyBugReport;

/**
 * The bug button's sheet, as Counterloop's: on a tap of the ladybug (GameController's strip) it takes the screen and
 * asks what happened. The report is the
 * client's own (AcademyBugReport: the world files it with the screen, the client's state and its recent output), sent from
 * Kept, where it waits if there is no login yet.
 */
final class Feedback {
	static void report(UIViewController presenter) {
		int w = academy.awt.Host.width, h = academy.awt.Host.height;
		int[] screen = java.util.Arrays.copyOf(academy.awt.Host.surface(), w * h); // the game's screen as it is now
		UIImage shot = Screen.picture();
		Sheet sheet = new Sheet(shot, screen, w, h);
		UINavigationController nav = new UINavigationController(sheet) {
			@Override
			public org.robovm.apple.uikit.UIInterfaceOrientationMask getSupportedInterfaceOrientations() {
				return org.robovm.apple.uikit.UIInterfaceOrientationMask.AllButUpsideDown; // upright to type, if the phone is
			}
		};
		nav.setModalPresentationStyle(org.robovm.apple.uikit.UIModalPresentationStyle.FullScreen);
		nav.setOverrideUserInterfaceStyle(org.robovm.apple.uikit.UIUserInterfaceStyle.Dark);
		presenter.presentViewController(nav, true, null);
	}

	/** Bug or feature, what happened, the screen it goes with; Send hands it to the client. */
	private static final class Sheet extends UIViewController {
		private final UIImage shot;
		private final UISegmentedControl kind = new UISegmentedControl("Bug", "Feature");
		private final UITextView text = new UITextView(new CGRect(0, 0, 10, 10));
		private final UILabel status = new UILabel(new CGRect(0, 0, 10, 10));
		private final UIImageView preview = new UIImageView(new CGRect(0, 0, 10, 10));

		private final int[] screen;
		private final int w, h;

		Sheet(UIImage shot, int[] screen, int w, int h) {
			this.shot = shot;
			this.screen = screen;
			this.w = w;
			this.h = h;
		}

		@Override
		public void viewDidLoad() {
			super.viewDidLoad();
			setTitle("Report");
			UIView v = getView();
			v.setBackgroundColor(UIColor.fromWhiteAlpha(0.11, 1));
			getNavigationItem().setLeftBarButtonItem(new UIBarButtonItem("Cancel", UIBarButtonItemStyle.Plain, item -> dismissViewController(true, null)));
			getNavigationItem().setRightBarButtonItem(new UIBarButtonItem("Send", UIBarButtonItemStyle.Done, item -> send()));
			kind.setSelectedSegment(0);
			text.setFont(UIFont.getSystemFont(16));
			text.setBackgroundColor(UIColor.fromWhiteAlpha(0.18, 1));
			text.setTextColor(UIColor.white());
			text.getLayer().setCornerRadius(8);
			status.setFont(UIFont.getSystemFont(13));
			status.setTextColor(UIColor.fromWhiteAlpha(1, 0.6));
			status.setNumberOfLines(2);
			status.setText("What happened? The screen and the client's recent log go with it. Before the login it waits for one.");
			preview.setImage(shot);
			preview.setContentMode(UIViewContentMode.ScaleAspectFit);
			preview.getLayer().setBorderWidth(1);
			preview.getLayer().setBorderColor(UIColor.fromWhiteAlpha(1, 0.18).getCGColor());
			v.addSubview(kind);
			v.addSubview(text);
			v.addSubview(status);
			v.addSubview(preview);
			text.becomeFirstResponder();
		}

		@Override
		public void viewDidLayoutSubviews() {
			super.viewDidLayoutSubviews();
			CGRect b = getView().getBounds();
			double left = getView().getSafeAreaInsets().getLeft() + 12, top = getView().getSafeAreaInsets().getTop() + 8;
			double width = b.getWidth() - left - getView().getSafeAreaInsets().getRight() - 12, shotW = Math.min(150, width * 0.3);
			kind.setFrame(new CGRect(left, top, width - shotW - 10, 30));
			preview.setFrame(new CGRect(left + width - shotW, top, shotW, 68));
			status.setFrame(new CGRect(left, top + 34, width - shotW - 10, 34));
			text.setFrame(new CGRect(left, top + 74, width, Math.max(44, b.getHeight() * (b.getHeight() > b.getWidth() ? 0.5 : 0.42) - top - 74)));
		}

		private void send() {
			String kindName = kind.getSelectedSegment() == 1 ? "feature" : "bug";
			UIDevice device = UIDevice.getCurrentDevice();
			String where = "[" + device.getModel() + ", iOS " + device.getSystemVersion() + ", " + w + "x" + h + "] ";
			String said = text.getText() == null ? "" : text.getText().trim();
			if (said.isEmpty()) {
				status.setTextColor(UIColor.fromRGBA(1, 0.45, 0.4, 1));
				status.setText(kindName.equals("feature") ? "Say what you would like first." : "Say what went wrong first.");
				return;
			}
			getNavigationItem().getRightBarButtonItem().setEnabled(false); // one report a sheet: every tap was one more
			Kept.keep(kindName, where + said, screen, w, h);
			// kept is as good as sent: it goes behind the game (the upload and the world's filing took a quarter of a
			// minute of looking at this sheet), and the world says in the chat what it filed it as
			if (rt4.client.gameState == 30) {
				Kept.now();
				dismissViewController(true, null);
			} else {
				status.setText("Kept: it sends itself once you are logged in.");
				GameController.after(1500, () -> dismissViewController(true, null));
			}
		}
	}

	/**
	 * Reports waiting to go, each a text file (its kind, then the words) and the screen as a PNG, under the app's own
	 * folder. The world files a report under a login, so one written at the login screen, or while the game's thread
	 * does not answer, waits here: every few seconds, logged in, the oldest is handed to the client and deleted once the
	 * world has it.
	 */
	static final class Kept {
		private static final File DIR = new File(org.robovm.apple.foundation.NSPathUtilities.getHomeDirectory(), "Library/Application Support/client/reports");
		private static boolean sending;

		static File keep(String kind, String words, int[] px, int w, int h) {
			try {
				DIR.mkdirs();
				String name = String.valueOf(System.currentTimeMillis());
				try (java.io.OutputStream out = new java.io.FileOutputStream(new File(DIR, name + ".png"))) {
					academy.awt.Png.encode(new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB, px), out);
				}
				File text = new File(DIR, name + ".txt");
				java.nio.file.Files.write(text.toPath(), (kind + "\n" + words).getBytes(java.nio.charset.StandardCharsets.UTF_8));
				System.out.println("academy.ios: report kept: " + name);
				return text;
			} catch (java.io.IOException | RuntimeException e) {
				e.printStackTrace();
				return null;
			}
		}

		private static final java.util.Timer TIMER = new java.util.Timer("reports", true);

		/** Without waiting for the next look. */
		static void now() {
			TIMER.schedule(new java.util.TimerTask() {
				@Override
				public void run() {
					try {
						sendOne();
					} catch (java.io.IOException | RuntimeException e) {
						e.printStackTrace();
					}
				}
			}, 0);
		}

		static void start() {
			TIMER.schedule(new java.util.TimerTask() {
				@Override
				public void run() {
					try {
						sendOne();
					} catch (java.io.IOException | RuntimeException e) {
						e.printStackTrace();
					}
				}
			}, 3000, 3000);
		}

		private static synchronized void sendOne() throws java.io.IOException {
			File[] texts = DIR.listFiles((dir, name) -> name.endsWith(".txt"));
			if (sending || texts == null || texts.length == 0 || rt4.client.gameState != 30 || rt4.PlayerList.self == null) {
				return;
			}
			java.util.Arrays.sort(texts);
			File text = texts[0], png = new File(DIR, text.getName().replace(".txt", ".png"));
			String[] parts = new String(java.nio.file.Files.readAllBytes(text.toPath()), java.nio.charset.StandardCharsets.UTF_8).split("\n", 2);
			java.awt.image.BufferedImage screen;
			try (java.io.InputStream in = new java.io.FileInputStream(png)) {
				screen = academy.awt.Png.decode(in);
			}
			sending = true;
			AcademyBugReport.submit(parts[0], parts.length > 1 ? parts[1] : "", screen.pixels(), screen.getWidth(), screen.getHeight(), (ok, message) -> {
				System.out.println("academy.ios: report " + text.getName() + (ok ? " sent: " : " not sent: ") + message);
				if (ok) {
					text.delete();
					png.delete();
				}
				synchronized (Kept.class) {
					sending = false;
				}
			});
		}
	}

	private Feedback() {
	}
}
