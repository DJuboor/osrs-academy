package javax.swing;

import java.util.Arrays;

public class JPasswordField extends JTextField {
	public char[] getPassword() {
		return getText().toCharArray();
	}

	@Override
	protected String seen() {
		char[] dots = new char[getText().length()];
		Arrays.fill(dots, '*');
		return new String(dots);
	}

	@Override
	protected boolean copies() {
		return false;
	}
}
