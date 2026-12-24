package academy.web;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** JDK methods TeaVM's class library lacks; tools/Port points the client's calls here, the receiver first. */
public final class Compat {
	public static java.nio.file.Path toPath(java.io.File f) {
		return java.nio.file.Paths.get(f.getPath());
	}

	public static java.util.stream.IntStream parallel(java.util.stream.IntStream s) {
		return s;
	}

	private static final ThreadGroup GROUP = new ThreadGroup();

	public static ThreadGroup getThreadGroup(Thread t) {
		return GROUP;
	}

	public static long maxMemory(Runtime r) {
		return 1L << 30;
	}

	public static void addShutdownHook(Runtime r, Thread t) {
	}

	public static boolean setReadable(java.io.File f, boolean on, boolean owner) {
		return true;
	}

	public static boolean setWritable(java.io.File f, boolean on, boolean owner) {
		return true;
	}

	/** The client's jar beside it: its resources, unpacked with the rest of files.pack. */
	private static java.io.File resource(Class<?> c, String name) {
		String at = name.startsWith("/") ? name.substring(1) : c.getName().substring(0, c.getName().lastIndexOf('.') + 1).replace('.', '/') + name;
		return new java.io.File("/client/res/" + at);
	}

	public static java.io.InputStream getResourceAsStream(Class<?> c, String name) {
		java.io.File f = resource(c, name); // asked first: a browser spends more on the exception than on the file
		if (!f.isFile()) {
			return null;
		}
		try {
			return new java.io.FileInputStream(f);
		} catch (java.io.FileNotFoundException e) {
			return null;
		}
	}

	public static java.net.URL getResource(Class<?> c, String name) {
		java.io.File f = resource(c, name);
		if (!f.isFile()) {
			return null;
		}
		try {
			return new java.net.URL("file", "", -1, f.getPath(), new java.net.URLStreamHandler() {
				@Override
				protected java.net.URLConnection openConnection(java.net.URL u) {
					return new java.net.URLConnection(u) {
						@Override
						public void connect() {
						}

						@Override
						public java.io.InputStream getInputStream() throws java.io.IOException {
							return new java.io.FileInputStream(f);
						}
					};
				}
			});
		} catch (java.net.MalformedURLException e) {
			throw new IllegalStateException(e);
		}
	}

	public static boolean isAnonymousClass(Class<?> c) {
		return false;
	}

	/** Known only of Gson's TypeTokens made in place (new TypeToken&lt;List&lt;X&gt;&gt;() {}): tools/Port writes them down. */
	public static Type getGenericSuperclass(Class<?> c) {
		if (tokens == null) {
			tokens = new HashMap<>();
			try (BufferedReader in = new BufferedReader(new InputStreamReader(getResourceAsStream(Compat.class, "/academy/tokens.txt"), "UTF-8"))) {
				for (String l; (l = in.readLine()) != null; ) {
					tokens.put(l.substring(0, l.indexOf('\t')), l.substring(l.indexOf('\t') + 1));
				}
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}
		String s = tokens.get(c.getName());
		return s == null ? c.getSuperclass() : type(s, new int[1]);
	}

	private static Map<String, String> tokens;

	/** Ljava/util/Map&lt;Ljava/lang/String;Ljava/lang/Object;&gt;; as a type. */
	private static Type type(String s, int[] at) {
		int end = at[0];
		while (s.charAt(end) != '<' && s.charAt(end) != ';') {
			end++;
		}
		Class<?> raw;
		try {
			raw = Class.forName(s.substring(at[0] + 1, end).replace('/', '.'));
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
		at[0] = end + 1;
		if (s.charAt(end) == ';') {
			return raw;
		}
		List<Type> args = new ArrayList<>();
		while (s.charAt(at[0]) != '>') {
			args.add(type(s, at));
		}
		at[0] += 2;
		return com.google.gson.internal.$Gson$Types.newParameterizedTypeWithOwner(null, raw, args.toArray(new Type[0]));
	}

	/** Gson's: the element type of a collection's type, its one argument in every type the client names. */
	public static Type getCollectionElementType(Type context, Class<?> raw) {
		return context instanceof ParameterizedType ? ((ParameterizedType) context).getActualTypeArguments()[0] : Object.class;
	}

	public static Type[] getMapKeyAndValueTypes(Type context, Class<?> raw) {
		return context instanceof ParameterizedType ? ((ParameterizedType) context).getActualTypeArguments() : new Type[] {Object.class, Object.class};
	}

	/** GlRenderer.readPixels: only pixelData() reads the frame, of the game's own size. */
	public static void unread() {
		rt4.GlRenderer.shotWidth = rt4.GlRenderer.canvasWidth;
		rt4.GlRenderer.shotHeight = rt4.GlRenderer.canvasHeight;
	}

	/** GlRenderer.pixelData: the frame as it is, bottom row first (a bug report's picture). */
	public static int[] pixelData() {
		if (!rt4.GlRenderer.enabled) {
			return null;
		}
		int n = rt4.GlRenderer.canvasWidth * rt4.GlRenderer.canvasHeight;
		java.nio.ByteBuffer b = java.nio.ByteBuffer.allocateDirect(n * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		rt4.GlRenderer.gl.glReadPixels(0, 0, rt4.GlRenderer.canvasWidth, rt4.GlRenderer.canvasHeight, 0, 0, b);
		int[] px = new int[n];
		b.asIntBuffer().get(px);
		return px;
	}

	/** The class @ConfigSerializer names on XpSave, the one class that has it: read out of an annotation, a class has no name or constructors here. */
	public static Class<?> serializer(net.runelite.client.config.ConfigSerializer c) throws ClassNotFoundException {
		return Class.forName("net.runelite.client.plugins.xptracker.XpSaveSerializer");
	}

	/** What stands for RuneLite's look (ui/laf): its fonts; swing/ draws in its colours. */
	public static boolean noLook() {
		javax.swing.UIManager.put("defaultFont", net.runelite.client.ui.FontManager.getRunescapeFont());
		javax.swing.UIManager.put("boldFont", net.runelite.client.ui.FontManager.getRunescapeBoldFont());
		return true;
	}

	public static boolean isDefault(java.lang.reflect.Method m) {
		return m.getDeclaringClass().isInterface()
			&& (m.getModifiers() & (java.lang.reflect.Modifier.ABSTRACT | java.lang.reflect.Modifier.STATIC)) == 0;
	}

	/** Asked by SLF4J for its bindings: it finds its own class. */
	public static java.util.Enumeration<java.net.URL> getResources(ClassLoader c, String name) {
		return java.util.Collections.emptyEnumeration();
	}

	public static java.util.Enumeration<java.net.URL> getSystemResources(String name) {
		return java.util.Collections.emptyEnumeration();
	}

	public static <T> java.util.concurrent.ConcurrentHashMap$KeySetView<T, Boolean> newKeySet() {
		return new java.util.concurrent.ConcurrentHashMap$KeySetView<>();
	}

	private Compat() {
	}
}
