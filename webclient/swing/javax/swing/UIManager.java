package javax.swing;

import java.util.HashMap;
import java.util.Map;

/** The look's few settings that are asked for by name. */
public class UIManager {
	private static final Map<Object, Object> VALUES = new HashMap<>();

	public static Object get(Object key) {
		return VALUES.get(key);
	}

	public static Object put(Object key, Object value) {
		return VALUES.put(key, value);
	}

	public static boolean getBoolean(Object key) {
		return Boolean.TRUE.equals(VALUES.get(key));
	}
}
