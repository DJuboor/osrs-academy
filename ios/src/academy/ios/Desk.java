package academy.ios;

import org.robovm.apple.dispatch.DispatchQueue;
import org.robovm.apple.foundation.NSURL;
import org.robovm.apple.uikit.UIApplication;
import org.robovm.apple.uikit.UIApplicationOpenURLOptions;
import org.robovm.apple.uikit.UIPasteboard;

/** What AWT's Desktop and clipboard are on the phone: Safari and the pasteboard. */
final class Desk implements academy.awt.Host.Desk {
	/** Only http or https on this config's own hosts (rt4.AcademyLinks): a world can't send the phone to another app or site (R13). */
	@Override
	public void open(String url) {
		if (!rt4.AcademyLinks.own(url)) {
			System.err.println("academy.ios: not opened (not this world's): " + url);
			return;
		}
		DispatchQueue.getMainQueue().async(() -> UIApplication.getSharedApplication().openURL(new NSURL(url), new UIApplicationOpenURLOptions(), null));
	}

	@Override
	public String clipboard() {
		return UIPasteboard.getGeneralPasteboard().getString();
	}

	/**
	 * A copy stays on this phone (never Universal Clipboard's other devices) and is gone after a minute: the game's
	 * copies (a chat line, the share link, the AI token) are for pasting at once, and the token plays the character.
	 */
	@Override
	public void clipboard(String text) {
		java.util.Map<String, org.robovm.apple.foundation.NSObject> item = new java.util.HashMap<>();
		item.put("public.utf8-plain-text", new org.robovm.apple.foundation.NSString(text));
		UIPasteboard.getGeneralPasteboard().setItems(java.util.Collections.singletonList(item),
			new org.robovm.apple.uikit.UIPasteboardOptions().setLocalOnly(true).setExpirationDate(new org.robovm.apple.foundation.NSDate().newDateByAddingTimeInterval(60)));
	}
}
