package academy.ios;

import java.awt.Component;
import java.awt.event.KeyEvent;
import org.robovm.apple.coregraphics.CGRect;
import org.robovm.apple.foundation.NSRange;
import org.robovm.apple.uikit.UIKeyboardAppearance;
import org.robovm.apple.uikit.UITextAutocapitalizationType;
import org.robovm.apple.uikit.UITextAutocorrectionType;
import org.robovm.apple.uikit.UITextField;
import org.robovm.apple.uikit.UITextFieldDelegateAdapter;
import org.robovm.apple.uikit.UITextSmartDashesType;
import org.robovm.apple.uikit.UITextSmartQuotesType;
import org.robovm.apple.uikit.UITextSpellCheckingType;

/**
 * The phone's keyboard as the client's: a text field nobody sees holds one space, so every key (Backspace too) asks to
 * change it; the change is refused and goes to the game as key events instead.
 */
final class Keys extends UITextFieldDelegateAdapter {
	final UITextField field = new UITextField(new CGRect(-10, -10, 1, 1));

	Keys() {
		field.setText(" ");
		field.setAutocorrectionType(UITextAutocorrectionType.No);
		field.setAutocapitalizationType(UITextAutocapitalizationType.None);
		field.setSpellCheckingType(UITextSpellCheckingType.No);
		field.setSmartQuotesType(UITextSmartQuotesType.No);
		field.setSmartDashesType(UITextSmartDashesType.No); // a password's "--" stays two hyphens, not a dash the game cannot type
		field.setKeyboardAppearance(UIKeyboardAppearance.Dark);
		field.setDelegate(this);
	}

	void toggle() {
		if (field.isFirstResponder()) {
			field.resignFirstResponder();
		} else {
			field.becomeFirstResponder();
		}
	}

	static void key(int code, char ch) {
		Component c = rt4.GameShell.canvas;
		if (c == null) {
			return;
		}
		long now = System.currentTimeMillis();
		c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_PRESSED, now, 0, code, ch));
		c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_TYPED, now, 0, KeyEvent.VK_UNDEFINED, ch));
		c.dispatchEvent(new KeyEvent(c, KeyEvent.KEY_RELEASED, now, 0, code, ch));
	}

	@Override
	public boolean shouldChangeCharacters(UITextField textField, NSRange range, String string) {
		if (string.isEmpty()) {
			key(KeyEvent.VK_BACK_SPACE, '\b');
		}
		for (int i = 0; i < string.length(); i++) {
			char ch = string.charAt(i);
			key(KeyEvent.getExtendedKeyCodeForChar(ch), ch);
		}
		return false;
	}

	@Override
	public boolean shouldReturn(UITextField textField) {
		key(KeyEvent.VK_ENTER, '\n');
		return false;
	}
}
