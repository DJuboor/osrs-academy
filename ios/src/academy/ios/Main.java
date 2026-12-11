package academy.ios;

import org.robovm.apple.foundation.NSAutoreleasePool;
import org.robovm.apple.uikit.UIApplication;
import org.robovm.apple.uikit.UIApplicationDelegateAdapter;
import org.robovm.apple.uikit.UIApplicationLaunchOptions;
import org.robovm.apple.uikit.UISceneConfiguration;
import org.robovm.apple.uikit.UISceneConnectionOptions;
import org.robovm.apple.uikit.UISceneSession;
import org.robovm.apple.uikit.UIWindow;

/** The iPhone app: one scene (Scene), whose window holds GameController, which holds the game. */
public final class Main extends UIApplicationDelegateAdapter {
	@Override
	public boolean didFinishLaunching(UIApplication application, UIApplicationLaunchOptions options) {
		Log.start(System.getProperty("academy.log")); // here: UIApplication.main installs the runtime's own streams
		// a thread that ends on an error says so where the app's output goes (the runtime's own report goes elsewhere),
		// and on the screen: without its thread the game stands still or goes black
		Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
			System.err.println(Log.ENDED + thread.getName() + " ended:");
			error.printStackTrace();
			StackTraceElement[] at = error.getStackTrace();
			String where = at.length > 0 ? "\nat " + at[0] : "";
			org.robovm.apple.dispatch.DispatchQueue.getMainQueue().async(() -> {
				UIWindow w = Scene.window;
				if (w != null && w.getRootViewController() != null && w.getRootViewController().getPresentedViewController() == null) {
					org.robovm.apple.uikit.UIAlertController alert = new org.robovm.apple.uikit.UIAlertController("A part of the game stopped", error + where + "\n\nIt is in the log: open the app again and send a report.", org.robovm.apple.uikit.UIAlertControllerStyle.Alert);
					alert.addAction(new org.robovm.apple.uikit.UIAlertAction("OK", org.robovm.apple.uikit.UIAlertActionStyle.Default, null));
					w.getRootViewController().presentViewController(alert, true, null);
				}
			});
		});
		return true;
	}

	@Override
	public UISceneConfiguration getConfigurationForConnectingSceneSession(UIApplication application, UISceneSession session, UISceneConnectionOptions options) {
		UISceneConfiguration c = new UISceneConfiguration("Default", session.getRole());
		c.setDelegateClass(Scene.class);
		return c;
	}

	public static void main(String[] args) {
		// ACADEMY_PROPS: name=value;name=value, the -D switches of a desktop launch (the test driver's port, a log file);
		// a launch's arguments do not reach here
		String props = System.getenv("ACADEMY_PROPS");
		for (String p : props == null ? new String[0] : props.split(";")) {
			int eq = p.indexOf('=');
			if (eq > 0) {
				System.setProperty(p.substring(0, eq), p.substring(eq + 1));
			}
		}
		try (NSAutoreleasePool pool = new NSAutoreleasePool()) {
			UIApplication.main(args, null, Main.class);
		}
	}
}
