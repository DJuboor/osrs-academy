package academy.ios;

import org.robovm.apple.uikit.UIColor;
import org.robovm.apple.uikit.UIScene;
import org.robovm.apple.uikit.UISceneConnectionOptions;
import org.robovm.apple.uikit.UISceneSession;
import org.robovm.apple.uikit.UIWindow;
import org.robovm.apple.uikit.UIWindowScene;
import org.robovm.apple.uikit.UIWindowSceneDelegateAdapter;

/** The app's one scene (the UIScene life cycle iOS 27's SDK asks for): its window holds GameController. */
public final class Scene extends UIWindowSceneDelegateAdapter {
	static UIWindow window; // for Main's alert on a thread that ended

	@Override
	public void willConnect(UIScene scene, UISceneSession session, UISceneConnectionOptions options) {
		UIWindow w = new UIWindow((UIWindowScene) scene);
		w.setBackgroundColor(UIColor.black());
		w.setRootViewController(new GameController());
		w.makeKeyAndVisible();
		setWindow(w);
		window = w;
	}

	@Override
	public void sceneDidEnterBackground(UIScene scene) {
		System.out.println(Log.BACKGROUND);
	}

	@Override
	public void sceneWillEnterForeground(UIScene scene) {
		System.out.println("academy.ios: foreground");
	}
}
