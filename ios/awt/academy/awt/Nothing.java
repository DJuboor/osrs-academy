package academy.awt;

import java.lang.reflect.Array;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;

/**
 * What a method of a class that does nothing (the generated Swing: tools/Stubs.java) returns for an object: a value
 * the caller can go on with. An empty string or array, an empty size or colour, another class that does nothing, an
 * interface whose methods do the same; and null where null is the honest answer (a parent, a selection, an owner),
 * so that a walk up the parents ends.
 */
public final class Nothing {
	public static Object of(Class<?> type, String name) {
		if (name.startsWith("getSelected") || name.contains("Parent") || name.contains("Ancestor") || name.contains("Owner") || name.equals("getInvoker") || name.equals("getClientProperty") || name.equals("getSource") || name.equals("getValue") || name.equals("getNextFocusableComponent")) {
			return null;
		}
		// where the caller casts what it gets to a narrower class, that class
		String narrower = name.equals("getEditor") ? "javax.swing.JSpinner$DefaultEditor" : name.equals("getDocument") ? "javax.swing.text.AbstractDocument" : null;
		if (narrower != null) {
			try {
				Class<?> c = Class.forName(narrower);
				if (type.isAssignableFrom(c)) {
					return make(c, 0);
				}
			} catch (ClassNotFoundException | LinkageError e) {
				// the declared type, then
			}
		}
		return make(type, 0);
	}

	private static Object make(Class<?> type, int depth) {
		try {
			if (type == String.class) {
				return "";
			}
			if (type == Object.class || depth > 3) {
				return null;
			}
			if (type.isArray()) {
				return Array.newInstance(type.getComponentType(), 0);
			}
			if (type == java.awt.Insets.class) {
				return new java.awt.Insets(0, 0, 0, 0);
			}
			if (type == java.awt.Color.class) {
				return java.awt.Color.BLACK;
			}
			if (type == java.awt.Font.class) {
				return new java.awt.Font("Dialog", java.awt.Font.PLAIN, 12);
			}
			if (type == java.awt.FontMetrics.class) {
				return new java.awt.FontMetrics(new java.awt.Font("Dialog", java.awt.Font.PLAIN, 12));
			}
			if (type == java.awt.Cursor.class) {
				return new java.awt.Cursor(java.awt.Cursor.DEFAULT_CURSOR);
			}
			if (type.isInterface()) {
				String pkg = type.getName();
				if (!pkg.startsWith("java.awt.") && !pkg.startsWith("javax.swing.")) {
					return null;
				}
				return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
					Class<?> r = method.getReturnType();
					if (method.getName().equals("equals")) {
						return proxy == args[0];
					}
					if (method.getName().equals("hashCode")) {
						return System.identityHashCode(proxy);
					}
					if (method.getName().equals("toString")) {
						return "nothing(" + type.getName() + ")";
					}
					if (r == void.class) {
						return null;
					}
					if (r == boolean.class) {
						return false;
					}
					if (r == char.class) {
						return (char) 0;
					}
					if (r == byte.class) {
						return (byte) 0;
					}
					if (r == short.class) {
						return (short) 0;
					}
					if (r == int.class) {
						return 0;
					}
					if (r == long.class) {
						return 0L;
					}
					if (r == float.class) {
						return 0f;
					}
					if (r == double.class) {
						return 0d;
					}
					return of(r, method.getName());
				});
			}
			String n = type.getName();
			if ((n.startsWith("java.awt.") || n.startsWith("javax.swing.")) && !Modifier.isAbstract(type.getModifiers())) {
				java.lang.reflect.Constructor<?> c = type.getDeclaredConstructor();
				c.setAccessible(true);
				return c.newInstance();
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// then null
		}
		return null;
	}

	private Nothing() {
	}
}
