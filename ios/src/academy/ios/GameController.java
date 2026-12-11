package academy.ios;

import academy.awt.Host;
import rt4.AcademyHop;
import rt4.AcademyRuneLite;
import org.robovm.apple.coregraphics.CGAffineTransform;
import org.robovm.apple.coregraphics.CGRect;
import org.robovm.apple.dispatch.DispatchQueue;
import org.robovm.apple.uikit.UIButton;
import org.robovm.apple.uikit.UIButtonType;
import org.robovm.apple.uikit.UIColor;
import org.robovm.apple.uikit.UIControlState;
import org.robovm.apple.uikit.UIRectEdge;
import org.robovm.apple.uikit.UIView;
import org.robovm.apple.uikit.UIViewController;
import org.robovm.apple.uikit.UIWindow;

/**
 * The screen: the game beside the camera housing (the app is landscape with the housing on the left, and the strip it
 * leaves holds the app's five buttons), at the size the game is drawn at. The client starts once that size is known.
 */
final class GameController extends UIViewController {
	private final Keys keys = new Keys();
	private GameView game;

	/** On the main thread, after a delay. */
	static void after(long ms, Runnable r) {
		DispatchQueue.getMainQueue().after(ms, java.util.concurrent.TimeUnit.MILLISECONDS, r);
	}

	/** The game is landscape, the camera housing on the left; the report sheet over it turns with the phone. */
	@Override
	public org.robovm.apple.uikit.UIInterfaceOrientationMask getSupportedInterfaceOrientations() {
		return org.robovm.apple.uikit.UIInterfaceOrientationMask.LandscapeRight;
	}

	@Override
	public boolean prefersHomeIndicatorAutoHidden() {
		return true;
	}

	@Override
	public boolean prefersStatusBarHidden() {
		return true;
	}

	@Override
	public UIRectEdge getPreferredScreenEdgesDeferringSystemGestures() {
		return UIRectEdge.All;
	}

	@Override
	public void viewDidLayoutSubviews() {
		super.viewDidLayoutSubviews();
		CGRect bounds = getView().getBounds();
		if (game != null || bounds.getWidth() < bounds.getHeight()) {
			return; // started; or still upright, on its way to landscape
		}
		// the game fills the screen, the scene under the camera housing too, as OSRS's phone app; what must be seen and
		// touched (the chat, the login's button, this strip's buttons) keeps clear of the housing (AcademyPhone.insetLeft)
		int left = (int) Math.ceil(getView().getSafeAreaInsets().getLeft());
		int width = (int) bounds.getWidth(), height = (int) bounds.getHeight();
		String size = System.getProperty("academy.screen"); // WxH: a smaller phone's game area, to look at its layout
		if (size != null) {
			width = Integer.parseInt(size.substring(0, size.indexOf('x')));
			height = Integer.parseInt(size.substring(size.indexOf('x') + 1));
		}
		// the game's pixels to a point: the game is 503 pixels high on the phone, whatever the phone's height, as OSRS's
		// own phone app draws its 503-high layout to the screen's height. A pixel a point (375 on an iPhone 13 mini) was
		// "so huge" and ran the side panel into the orbs; one and a half left the bank "a bit small"
		String asked = System.getProperty("academy.scale");
		double scale = asked != null ? Double.parseDouble(asked) : height >= 503 ? 1 : 503.0 / height;
		int points = width, pointsHigh = height;
		width = (int) Math.round(width * scale);
		height = (int) Math.round(height * scale);
		game = new GameView(new CGRect(0, 0, points, pointsHigh), scale);
		rt4.AcademyPhone.insetLeft = (int) Math.ceil(left * scale);
		game.setBackgroundColor(UIColor.black());
		getView().addSubview(game);
		getView().addSubview(keys.field);
		// the glass is round at its corners: what sits in one keeps clear of it, the strip's buttons here and the side
		// tabs' grid in the game (AcademyPhone.corner: far enough in from both edges for a square corner to show whole)
		double round = left > 0 ? cornerRadius() : 0;
		rt4.AcademyPhone.corner = round > 0 ? (int) Math.ceil((round * 0.293 + 2) * scale) : 0;
		// the strip's buttons, in the interface's stone: the keyboard, the chat on and off and the plugin list above the
		// housing, the world list and the bug report under it (OSRS's phone app keeps such a column at the screen's left).
		// They stand at the strip's inner edge, as large as three fit between the round corner and the housing (which
		// is 163 points long in the middle of the edge)
		double bottom = bounds.getHeight(), room = (bottom - 163) / 2 - 1, side = 36, x = 2, top = 4;
		for (; side >= 26; side--) {
			x = Math.max(2, left - side - 2);
			top = cornerClear(round, x);
			if (top + 3 * side + 4 <= room) {
				break;
			}
		}
		chat = stone("bubble.left.and.bubble.right.fill", x, top + side + 2, side, button -> chat(!rt4.AcademyPhone.chatShown));
		stone("keyboard", x, top, side, button -> keys.toggle());
		stone("wrench.and.screwdriver.fill", x, top + 2 * (side + 2), side, button -> rt4.AcademyPhonePlugins.toggle()); // RuneLite's plugins and their settings
		stone("globe", x, bottom - top - 2 * side - 2, side, button -> rt4.AcademyPhoneWorlds.toggle());
		stone("ladybug.fill", x, bottom - top - side, side, button -> Feedback.report(this));
		// the Report a bug key and ::bug open this sheet too
		rt4.AcademyPhone.report = () -> DispatchQueue.getMainQueue().async(() -> Feedback.report(this));
		// the chat the client brings back (a dialogue after the button put it away) lights the button again
		rt4.AcademyPhone.chatChanged = () -> DispatchQueue.getMainQueue().async(() -> chat(rt4.AcademyPhone.chatShown));
		// the keyboard covers the screen's lower half. In game the chat is at the top, in sight above it, so nothing moves
		// (the chat is shown if it was put away: what is typed is seen). The login's box is in the middle: the game moves
		// up there, as far as puts the box's bottom edge just over the keyboard
		UIWindow.Notifications.observeKeyboardWillShow(a -> {
			rt4.AcademyPhone.keyboardUp = true;
			double keyboard = a.getEndFrame().getHeight();
			if (rt4.AcademyPhoneSheet.typing()) {
				return; // the sheet stands at the screen's top with the typed line: nothing moves
			}
			if (rt4.client.gameState == 30) {
				chat(true);
			} else {
				double up = rt4.AcademyLogin.boxBottom() / scale + 6 - (getView().getBounds().getHeight() - keyboard);
				game.setTransform(CGAffineTransform.createTranslation(0, -Math.max(0, Math.min(keyboard, up))));
			}
		});
		UIWindow.Notifications.observeKeyboardWillHide(a -> {
			rt4.AcademyPhone.keyboardUp = false;
			game.setTransform(CGAffineTransform.Identity());
		});
		// a sheet's typed line (a plugin's text setting) asks for the keyboard and sends it away
		rt4.AcademyPhone.keys = up -> DispatchQueue.getMainQueue().async(() -> {
			if (up != keys.field.isFirstResponder()) {
				keys.toggle();
			}
		});
		Host.width = width;
		Host.height = height;
		Screen.view = game;
		Host.screen = new Screen();
		Host.text = new Text();
		Host.desk = new Desk();
		if (!"off".equals(System.getProperty("academy.sound"))) {
			Host.audio = new Sound();
		}
		Feedback.Kept.start();
		System.out.println("academy.ios: game " + width + "x" + height + " in " + points + "x" + pointsHigh + " points, the housing " + left);
		Game.start();
		Eyes.watch(getView());
		// for a check without fingers (the simulator takes none): academy.worlds=N opens the world list N seconds in,
		// academy.hop=ID,N hops to a world N seconds in, academy.bug=N opens the report sheet, academy.report=N sends a test report
		String show = System.getProperty("academy.worlds"), hop = System.getProperty("academy.hop");
		String bug = System.getProperty("academy.bug"), report = System.getProperty("academy.report");
		if (bug != null) {
			after(Integer.parseInt(bug) * 1000L, () -> Feedback.report(this));
		}
		if (report != null) {
			after(Integer.parseInt(report) * 1000L, () -> {
				Feedback.Kept.keep("bug", "iPhone client: a test of the report button (academy.report); close me", java.util.Arrays.copyOf(Host.surface(), Host.width * Host.height), Host.width, Host.height);
			});
		}
		if (show != null) {
			after(Integer.parseInt(show) * 1000L, rt4.AcademyPhoneWorlds::toggle);
		}
		if (hop != null) {
			int id = Integer.parseInt(hop.split(",")[0]);
			after(Integer.parseInt(hop.split(",")[1]) * 1000L, () -> {
				Thread t = new Thread(() -> {
					AcademyHop.refresh();
					hop(id);
				}, "hop");
				t.start();
			});
		}
	}

	private UIButton chat;

	/** The chat and its filter buttons, shown or put away; the strip's button dims while they are away. */
	private void chat(boolean shown) {
		rt4.AcademyPhone.chatShown = shown;
		chat.setAlpha(shown ? 1 : 0.5);
	}

	/** The radius of the glass's corners in points. UIKit keeps it to itself; where it does not answer, a usual one. */
	private static double cornerRadius() {
		org.robovm.apple.uikit.UIScreen screen = org.robovm.apple.uikit.UIScreen.getMainScreen();
		if (screen.respondsToSelector(org.robovm.objc.Selector.register("_displayCornerRadius"))) {
			org.robovm.apple.foundation.NSObject r = screen.getKeyValueCoder().getValue("_displayCornerRadius");
			if (r instanceof org.robovm.apple.foundation.NSNumber && ((org.robovm.apple.foundation.NSNumber) r).doubleValue() > 0) {
				return ((org.robovm.apple.foundation.NSNumber) r).doubleValue();
			}
		}
		return 50;
	}

	/** How far from the top (or the bottom) a square's corner at x from the side edge must be to show whole. */
	private static double cornerClear(double round, double x) {
		return x >= round ? 4 : Math.max(4, Math.ceil(round - Math.sqrt(round * round - (round - x) * (round - x)) + 4));
	}

	private static void hop(int id) {
		AcademyRuneLite.clientThreadLater(() -> {
			String why = AcademyHop.hop(id); // on the game thread; null when the hop has started
			System.out.println("academy.ios: hop to " + id + (why == null ? "" : ": " + why));
		});
	}

	private interface Tap {
		void on(UIButton button);
	}

	private static org.robovm.apple.uikit.UIImage stoneFace;

	/** A square of the interface's stone (a dark rim, a light edge up and left, a dark one down and right). */
	private static org.robovm.apple.uikit.UIImage stoneFace(double side) {
		if (stoneFace == null) {
			org.robovm.apple.uikit.UIGraphics.beginImageContext(new org.robovm.apple.coregraphics.CGSize(side, side), true, 0);
			double[][] layers = {{0, 0, side, side, 0x1e1a14}, {1, 1, side - 2, side - 2, 0x6b5f4e}, {2, 2, side - 3, side - 3, 0x2e2820}, {2, 2, side - 4, side - 4, 0x463d31}};
			for (double[] l : layers) {
				int rgb = (int) l[4];
				UIColor.fromRGBA((rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0, 1).setFill();
				org.robovm.apple.uikit.UIGraphics.rectFill(new CGRect(l[0], l[1], l[2], l[3]));
			}
			stoneFace = org.robovm.apple.uikit.UIGraphics.getImageFromCurrentImageContext();
			org.robovm.apple.uikit.UIGraphics.endImageContext();
		}
		return stoneFace;
	}

	private UIButton stone(String symbol, double x, double y, double side, Tap tap) {
		UIButton button = new UIButton(UIButtonType.System);
		button.setFrame(new CGRect(x, y, side, side));
		button.setBackgroundImage(stoneFace(side), UIControlState.Normal);
		button.setImage(org.robovm.apple.uikit.UIImage.systemImageNamed(symbol), UIControlState.Normal);
		button.setTintColor(UIColor.fromRGBA(0.95, 0.89, 0.71, 1)); // the interface's cream
		button.addOnTouchUpInsideListener((control, event) -> {
			GameView.tick();
			tap.on(button);
		});
		getView().addSubview(button);
		return button;
	}
}
