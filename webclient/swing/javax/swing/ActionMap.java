package javax.swing;

public class ActionMap {
	private final java.util.Map<Object, Action> actions = new java.util.HashMap<>();

	public void put(Object key, Action a) {
		actions.put(key, a);
	}

	public Action get(Object key) {
		return actions.get(key);
	}
}
