package javax.swing;

public class InputMap {
	private final java.util.Map<KeyStroke, Object> keys = new java.util.HashMap<>();

	public void put(KeyStroke k, Object action) {
		keys.put(k, action);
	}

	public Object get(KeyStroke k) {
		return keys.get(k);
	}
}
