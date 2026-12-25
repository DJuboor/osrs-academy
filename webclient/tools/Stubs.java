import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/**
 * The desktop classes the client names and the phone's runtime lacks (Swing, mostly: RuneLite's plugins build side
 * panels the phone never shows), written out as classes that do nothing: each has the constructors, methods and fields
 * the client's code refers to and no others, its real superclass and interfaces where the runtime or this set has
 * them, and its real constants. A method returns nothing, zero, or what academy.awt.Nothing makes of its type. What the
 * build's own JDK says of a class (java.lang.reflect) is where the shape comes from.
 * A member the client uses of a class the stand-in (awt/) has by hand cannot be written here: those are listed, and
 * fail the build. Stubs client.jar runtime-classpath out-dir
 */
public final class Stubs {
	/** A class as its bytes declare it: the client's, or the runtime's. */
	private static final class Info {
		String superName;
		String[] interfaces;
		int access;
		final Map<String, Integer> members = new HashMap<>(); // name+desc of a method, #name of a field: its access
	}

	private static final class Gen {
		final Class<?> real;
		final Map<String, Executable> methods = new TreeMap<>();
		final Map<String, Field> fields = new TreeMap<>();

		Gen(Class<?> real) {
			this.real = real;
		}
	}

	private static final Map<String, Info> CLIENT = new HashMap<>();
	private static final Map<String, Info> RUNTIME = new HashMap<>();
	private static final List<ZipFile> JARS = new ArrayList<>();
	private static final List<File> DIRS = new ArrayList<>();
	private static final Map<String, Gen> GEN = new TreeMap<>();
	private static final Set<String> BY_HAND = new TreeSet<>(), NOTES = new TreeSet<>();

	private static boolean desktop(String n) {
		return n.startsWith("java/awt/") || n.startsWith("javax/swing/") || n.startsWith("java/beans/") || n.startsWith("javax/accessibility/") || n.startsWith("java/applet/") || n.startsWith("javax/imageio/") || n.startsWith("javax/sound/");
	}

	private static Info info(byte[] bytes) {
		Info info = new Info();
		ClassReader r = new ClassReader(bytes);
		info.superName = r.getSuperName();
		info.interfaces = r.getInterfaces();
		info.access = r.getAccess();
		r.accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
				info.members.put(name + desc, access);
				return null;
			}

			@Override
			public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
				info.members.put("#" + name, access);
				return null;
			}
		}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
		return info;
	}

	private static Info runtime(String name) {
		if (!RUNTIME.containsKey(name)) {
			Info found = null;
			try {
				for (File d : DIRS) {
					File f = new File(d, name + ".class");
					if (found == null && f.isFile()) {
						found = info(Files.readAllBytes(f.toPath()));
					}
				}
				for (ZipFile z : JARS) {
					ZipEntry e = found == null ? z.getEntry(name + ".class") : null;
					if (e != null) {
						found = info(read(z.getInputStream(e)));
					}
				}
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
			RUNTIME.put(name, found);
		}
		return RUNTIME.get(name);
	}

	/** The access of the runtime class's member, its own or inherited; null when it has none. */
	private static Integer runtimeMember(String owner, String key) {
		Info c = runtime(owner);
		if (c == null) {
			return null;
		}
		Integer own = c.members.get(key);
		if (own != null || key.startsWith("<init>")) {
			return own;
		}
		List<String> supers = new ArrayList<>();
		if (c.superName != null) {
			supers.add(c.superName);
		}
		supers.addAll(java.util.Arrays.asList(c.interfaces));
		if (c.superName == null && !owner.equals("java/lang/Object")) {
			supers.add("java/lang/Object");
		}
		for (String s : supers) {
			Integer found = runtimeMember(s, key);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private static Class<?> real(String name) {
		try {
			return Class.forName(name.replace('/', '.'), false, ClassLoader.getPlatformClassLoader());
		} catch (ClassNotFoundException | LinkageError e) {
			return null;
		}
	}

	private static String internal(Class<?> c) {
		return c.getName().replace('.', '/');
	}

	/** A class the client names: generated, unless the runtime has it. */
	private static void need(String name) {
		if (!desktop(name) || runtime(name) != null || GEN.containsKey(name)) {
			return;
		}
		Class<?> real = real(name);
		if (real == null) {
			NOTES.add("no such class in this JDK: " + name);
			return;
		}
		GEN.put(name, new Gen(real));
		if (real.getDeclaringClass() != null) {
			String outer = internal(real.getDeclaringClass());
			if (runtime(outer) != null) {
				BY_HAND.add(name.replace('/', '.') + " (a class inside one written by hand)");
			}
			need(outer);
		}
		for (Class<?> s = real.getSuperclass(); s != null && s != Object.class; s = s.getSuperclass()) {
			need(internal(s));
		}
	}

	private static Executable declared(Class<?> r, String name, String desc) {
		try {
			if (name.equals("<init>")) {
				for (Constructor<?> c : r.getDeclaredConstructors()) {
					if (Type.getConstructorDescriptor(c).equals(desc)) {
						return c;
					}
				}
				return null;
			}
			for (Method m : r.getDeclaredMethods()) {
				if (m.getName().equals(name) && Type.getMethodDescriptor(m).equals(desc)) {
					return m;
				}
			}
		} catch (LinkageError e) {
			NOTES.add("cannot read " + r.getName() + ": " + e);
		}
		return null;
	}

	/** The real method, in the class or the nearest supertype that declares it. */
	private static Executable find(Class<?> r, String name, String desc) {
		for (Class<?> c = r; c != null; c = c.getSuperclass()) {
			Executable e = declared(c, name, desc);
			if (e != null || name.equals("<init>")) {
				return e;
			}
		}
		for (Class<?> i : allInterfaces(r)) {
			Executable e = declared(i, name, desc);
			if (e != null) {
				return e;
			}
		}
		return r.isInterface() ? declared(Object.class, name, desc) : null;
	}

	private static Set<Class<?>> allInterfaces(Class<?> r) {
		Set<Class<?>> all = new LinkedHashSet<>();
		for (Class<?> c = r; c != null; c = c.getSuperclass()) {
			for (Class<?> i : c.getInterfaces()) {
				if (all.add(i)) {
					all.addAll(allInterfaces(i));
				}
			}
		}
		return all;
	}

	private static Field findField(Class<?> r, String name) {
		for (Class<?> c = r; c != null; c = c.getSuperclass()) {
			try {
				return c.getDeclaredField(name);
			} catch (NoSuchFieldException | LinkageError e) {
				// further up
			}
		}
		for (Class<?> i : allInterfaces(r)) {
			try {
				return i.getDeclaredField(name);
			} catch (NoSuchFieldException | LinkageError e) {
				// the next
			}
		}
		return null;
	}

	/** A member of a desktop class the client refers to: into the generated class that declares it. */
	private static boolean resolve(String owner, String name, String desc, boolean field, String user) {
		Class<?> r = real(owner);
		if (r == null) {
			return false;
		}
		Class<?> declaring;
		Executable e = null;
		Field f = null;
		if (field) {
			f = findField(r, name);
			declaring = f == null ? null : f.getDeclaringClass();
		} else {
			e = find(r, name, desc);
			declaring = e == null ? null : e.getDeclaringClass();
		}
		if (declaring == null) {
			return false;
		}
		String d = internal(declaring), key = field ? "#" + name : name + desc;
		if (runtime(owner) != null) { // a class written by hand: the member is its own to have, wherever the JDK declares it
			if (runtimeMember(owner, key) == null) {
				BY_HAND.add(owner.replace('/', '.') + (field ? "#" + name + " " + desc : "." + name + desc) + "   in " + user.replace('/', '.'));
			}
			return true;
		}
		if (runtime(d) != null) {
			if (runtimeMember(d, key) == null && runtimeMember(owner, key) == null) {
				BY_HAND.add(d.replace('/', '.') + (field ? "#" + name + " " + desc : "." + name + desc) + "   in " + user.replace('/', '.'));
			}
			return true;
		}
		if (!desktop(d)) {
			NOTES.add("not in the runtime and not a desktop class: " + d + "." + name + desc + " in " + user);
			return true;
		}
		need(d);
		Gen g = GEN.get(d);
		if (g != null) {
			if (field) {
				g.fields.put(name, f);
			} else {
				g.methods.put(name + desc, e);
			}
		}
		return true;
	}

	/** A reference in the client's code: followed up the client's own classes to the desktop class it is inherited from. */
	private static void ref(String owner, String name, String desc, boolean field, String user) {
		if (owner.startsWith("[")) {
			return;
		}
		String key = field ? "#" + name : name + desc;
		Set<String> exits = new LinkedHashSet<>(), seen = new LinkedHashSet<>();
		if (leaves(owner, key, exits, seen)) {
			return; // the client's own
		}
		for (String exit : exits) {
			if (desktop(exit) && resolve(exit, name, desc, field, user)) {
				return;
			}
		}
	}

	/** True when a client class on the way up declares the member; the first classes past the client's go into exits. */
	private static boolean leaves(String owner, String key, Set<String> exits, Set<String> seen) {
		if (!seen.add(owner)) {
			return false;
		}
		Info c = CLIENT.get(owner);
		if (c == null) {
			exits.add(owner);
			return false;
		}
		if (c.members.containsKey(key)) {
			return true;
		}
		if (c.superName != null && leaves(c.superName, key, exits, seen)) {
			return true;
		}
		for (String i : c.interfaces) {
			if (leaves(i, key, exits, seen)) {
				return true;
			}
		}
		return false;
	}

	public static void main(String[] args) throws Exception {
		for (String p : args[1].split(":")) {
			File f = new File(p);
			if (f.isDirectory()) {
				DIRS.add(f);
			} else if (f.isFile()) {
				JARS.add(new ZipFile(f));
			}
		}
		Map<String, byte[]> classes = new LinkedHashMap<>();
		try (ZipFile in = new ZipFile(args[0])) {
			for (Enumeration<? extends ZipEntry> e = in.entries(); e.hasMoreElements(); ) {
				ZipEntry entry = e.nextElement();
				if (entry.getName().endsWith(".class")) {
					byte[] bytes = read(in.getInputStream(entry));
					classes.put(new ClassReader(bytes).getClassName(), bytes);
					CLIENT.put(new ClassReader(bytes).getClassName(), info(bytes));
				}
			}
		}
		List<String[]> refs = new ArrayList<>();
		for (Map.Entry<String, byte[]> c : classes.entrySet()) {
			String user = c.getKey();
			Remapper notes = new Remapper() {
				@Override
				public String map(String n) {
					need(n);
					return n;
				}

				@Override
				public String mapMethodName(String owner, String name, String desc) {
					refs.add(new String[] {owner, name, desc, null, user});
					return name;
				}

				@Override
				public String mapFieldName(String owner, String name, String desc) {
					refs.add(new String[] {owner, name, desc, "field", user});
					return name;
				}
			};
			new ClassReader(c.getValue()).accept(new ClassRemapper(new ClassWriter(0), notes), 0);
		}
		for (String[] r : refs) {
			ref(r[0], r[1], r[2], r[3] != null, r[4]);
		}
		File out = new File(args[2]);
		int files = 0;
		for (Gen g : new ArrayList<>(GEN.values())) {
			if (g.real.getDeclaringClass() == null) {
				StringBuilder s = new StringBuilder();
				String pkg = g.real.getPackage().getName();
				s.append("// generated by tools/Stubs.java: does nothing\npackage ").append(pkg).append(";\n\n");
				emit(g, s, "");
				File f = new File(out, internal(g.real) + ".java");
				f.getParentFile().mkdirs();
				Files.write(f.toPath(), s.toString().getBytes(StandardCharsets.UTF_8));
				files++;
			}
		}
		System.out.println("stubs: " + GEN.size() + " classes that do nothing, in " + files + " files");
		Files.write(new File(out, "notes.txt").toPath(), NOTES);
		for (String m : BY_HAND) {
			System.err.println("stubs: the stand-in lacks " + m);
		}
		if (!BY_HAND.isEmpty()) {
			System.err.println("stubs: " + BY_HAND.size() + " members of classes written by hand (awt/): add them there");
			System.exit(1);
		}
	}

	private static boolean available(Class<?> c) {
		if (c.isPrimitive()) {
			return true;
		}
		if (c.isArray()) {
			return available(c.getComponentType());
		}
		String n = internal(c);
		return GEN.containsKey(n) || runtime(n) != null;
	}

	private static String tn(Class<?> c) {
		if (c.isArray()) {
			return tn(c.getComponentType()) + "[]";
		}
		return c.isPrimitive() ? c.getName() : c.getName().replace('$', '.');
	}

	private static String tn(Type t) {
		return t.getClassName().replace('$', '.');
	}

	/** The nearest superclass the phone has. */
	private static Class<?> superOf(Class<?> r) {
		for (Class<?> s = r.getSuperclass(); s != null; s = s.getSuperclass()) {
			if (s == Object.class || available(s)) {
				return s;
			}
		}
		return Object.class;
	}

	/** The interfaces to declare: the real ones the phone has, and those of the ones it has not. */
	private static void interfacesOf(Class<?>[] real, Set<Class<?>> into) {
		for (Class<?> i : real) {
			if (available(i)) {
				into.add(i);
			} else {
				interfacesOf(i.getInterfaces(), into);
			}
		}
	}

	private static String zero(Class<?> t, String name) {
		if (t == void.class) {
			return "";
		}
		if (t == boolean.class) {
			return "return false;";
		}
		if (t.isPrimitive()) {
			return "return 0;";
		}
		return "return (" + tn(t) + ") academy.awt.Nothing.of(" + tn(t) + ".class, \"" + name + "\");";
	}

	private static String literal(Object v, Class<?> t) {
		if (v instanceof String) {
			StringBuilder s = new StringBuilder("\"");
			for (char ch : ((String) v).toCharArray()) {
				s.append(ch == '"' || ch == '\\' ? "\\" + ch : ch < 32 || ch > 126 ? String.format("\\u%04x", (int) ch) : String.valueOf(ch));
			}
			return s.append('"').toString();
		}
		if (v instanceof Character) {
			return "(char) " + (int) (Character) v;
		}
		if (v instanceof Long) {
			return v + "L";
		}
		if (v instanceof Float) {
			float f = (Float) v;
			return Float.isNaN(f) ? "Float.NaN" : Float.isInfinite(f) ? (f > 0 ? "Float.POSITIVE_INFINITY" : "Float.NEGATIVE_INFINITY") : v + "f";
		}
		if (v instanceof Double) {
			double d = (Double) v;
			return Double.isNaN(d) ? "Double.NaN" : Double.isInfinite(d) ? (d > 0 ? "Double.POSITIVE_INFINITY" : "Double.NEGATIVE_INFINITY") : String.valueOf(v);
		}
		if (v instanceof Byte || v instanceof Short) {
			return "(" + tn(t) + ") " + v;
		}
		return String.valueOf(v);
	}

	private static String params(Class<?>[] types) {
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < types.length; i++) {
			s.append(i == 0 ? "" : ", ").append(tn(types[i])).append(" p").append(i);
		}
		return s.toString();
	}

	/** What a generated class and its generated superclasses give a body to (name+desc). */
	private static Set<String> provided(Class<?> r) {
		Set<String> all = new TreeSet<>();
		for (Class<?> c = r; c != null && c != Object.class; c = c.getSuperclass()) {
			Gen g = GEN.get(internal(c));
			if (g != null) {
				all.addAll(g.methods.keySet());
				all.addAll(duties(c).keySet());
			}
		}
		return all;
	}

	/**
	 * The abstract methods a generated class must give a body to, beyond those the client refers to: its interfaces'
	 * (the generated ones' and the runtime's own, as MouseListener's five for a MouseAdapter) and those of an
	 * abstract runtime superclass. name+desc: the Java source of its parameters and return type.
	 */
	private static Map<String, String[]> duties(Class<?> r) {
		Map<String, String[]> duties = new TreeMap<>();
		if (r.isInterface()) {
			return duties;
		}
		Gen own = GEN.get(internal(r));
		Class<?> sup = superOf(r);
		Set<String> inherited = GEN.containsKey(internal(sup)) ? provided(sup) : new TreeSet<>();
		Set<Class<?>> declared = new LinkedHashSet<>();
		interfacesOf(r.getInterfaces(), declared);
		Set<String> runtimeTypes = new LinkedHashSet<>();
		for (Class<?> i : declared) {
			Set<Class<?>> every = new LinkedHashSet<>();
			every.add(i);
			every.addAll(allInterfaces(i));
			for (Class<?> each : every) {
				Gen g = GEN.get(internal(each));
				if (g != null) {
					for (Map.Entry<String, Executable> m : g.methods.entrySet()) {
						Executable e = m.getValue();
						if (!Modifier.isStatic(e.getModifiers()) && !((Method) e).isDefault() && !inherited.contains(m.getKey()) && !own.methods.containsKey(m.getKey())) {
							duties.put(m.getKey(), new String[] {tn(((Method) e).getReturnType()), e.getName(), params(e.getParameterTypes()), zero(((Method) e).getReturnType(), e.getName())});
						}
					}
				}
				runtimeTypes.add(internal(each)); // a runtime interface reached through a generated one too (Action's ActionListener)
			}
		}
		if (runtime(internal(sup)) != null) {
			runtimeTypes.add(internal(sup));
		}
		Set<String> seen = new LinkedHashSet<>();
		for (String t : runtimeTypes) {
			runtimeDuties(t, internal(sup), inherited, own, duties, seen);
		}
		return duties;
	}

	private static void runtimeDuties(String type, String sup, Set<String> inherited, Gen own, Map<String, String[]> duties, Set<String> seen) {
		Info c = runtime(type);
		if (c == null || !seen.add(type)) {
			return;
		}
		for (Map.Entry<String, Integer> m : c.members.entrySet()) {
			String key = m.getKey();
			if (key.startsWith("#") || key.startsWith("<") || (m.getValue() & Opcodes.ACC_ABSTRACT) == 0 || inherited.contains(key) || own.methods.containsKey(key)) {
				continue;
			}
			Integer above = runtime(sup) != null ? runtimeMember(sup, key) : null;
			if (above != null && (above & Opcodes.ACC_ABSTRACT) == 0) {
				continue; // the runtime superclass has a body for it
			}
			String name = key.substring(0, key.indexOf('('));
			Type[] ps = Type.getArgumentTypes(key.substring(key.indexOf('(')));
			Type ret = Type.getReturnType(key.substring(key.indexOf('(')));
			StringBuilder p = new StringBuilder();
			for (int i = 0; i < ps.length; i++) {
				p.append(i == 0 ? "" : ", ").append(tn(ps[i])).append(" p").append(i);
			}
			String body = ret.getSort() == Type.VOID ? "" : ret.getSort() == Type.BOOLEAN ? "return false;" : ret.getSort() < Type.ARRAY ? "return 0;" : "return null;";
			duties.put(key, new String[] {tn(ret), name, p.toString(), body});
		}
		if (c.superName != null && (c.access & Opcodes.ACC_INTERFACE) == 0) {
			runtimeDuties(c.superName, sup, inherited, own, duties, seen);
		}
		for (String i : c.interfaces) {
			runtimeDuties(i, sup, inherited, own, duties, seen);
		}
	}

	private static void emit(Gen g, StringBuilder s, String in) {
		Class<?> r = g.real;
		boolean itf = r.isInterface(), en = r.isEnum();
		Set<Class<?>> interfaces = new LinkedHashSet<>();
		interfacesOf(r.getInterfaces(), interfaces);
		Class<?> sup = itf || en ? Object.class : superOf(r);
		s.append(in).append("public ").append(r.getDeclaringClass() != null && !itf && !en ? "static " : "").append(itf ? "interface " : en ? "enum " : "class ").append(r.getSimpleName());
		if (sup != Object.class) {
			s.append(" extends ").append(tn(sup));
		}
		if (!interfaces.isEmpty()) {
			s.append(itf ? " extends " : " implements ");
			int n = 0;
			for (Class<?> i : interfaces) {
				s.append(n++ == 0 ? "" : ", ").append(tn(i));
			}
		}
		s.append(" {\n");
		String t = in + "\t";
		if (en) {
			int n = 0;
			s.append(t);
			for (Object c : r.getEnumConstants()) {
				s.append(n++ == 0 ? "" : ", ").append(((Enum<?>) c).name());
			}
			s.append(";\n");
		}
		// its real constants, and the other fields the client reads or writes
		Set<String> written = new TreeSet<>();
		try {
			for (Field f : r.getDeclaredFields()) {
				int m = f.getModifiers();
				if (Modifier.isStatic(m) && Modifier.isFinal(m) && (Modifier.isPublic(m) || Modifier.isProtected(m)) && (f.getType().isPrimitive() || f.getType() == String.class) && !f.isSynthetic()) {
					try {
						f.setAccessible(true);
						Object v = f.get(null);
						if (v != null) {
							s.append(t).append(itf ? "" : "public static final ").append(tn(f.getType())).append(' ').append(f.getName()).append(" = ").append(literal(v, f.getType())).append(";\n");
							written.add(f.getName());
						}
					} catch (Throwable e) {
						NOTES.add("constant not read: " + r.getName() + "." + f.getName() + ": " + e);
					}
				}
			}
		} catch (LinkageError e) {
			NOTES.add("cannot read the fields of " + r.getName() + ": " + e);
		}
		for (Field f : g.fields.values()) {
			if (written.contains(f.getName()) || f.isEnumConstant() || !available(f.getType())) {
				continue;
			}
			boolean st = Modifier.isStatic(f.getModifiers());
			s.append(t).append(itf ? "" : "public " + (st ? "static " : "")).append(tn(f.getType())).append(' ').append(f.getName());
			if (st && !f.getType().isPrimitive()) {
				s.append(" = (").append(tn(f.getType())).append(") academy.awt.Nothing.of(").append(tn(f.getType())).append(".class, \"").append(f.getName()).append("\")");
			} else if (itf) {
				s.append(" = ").append(f.getType() == boolean.class ? "false" : "0");
			}
			s.append(";\n");
		}
		if (!itf && !en) {
			boolean plain = false;
			for (Executable e : g.methods.values()) {
				if (e instanceof Constructor && paramsAvailable(e)) {
					plain |= e.getParameterCount() == 0;
					s.append(t).append("public ").append(r.getSimpleName()).append('(').append(params(e.getParameterTypes())).append(") {").append(superCall(sup, e.getParameterTypes())).append("}\n");
				}
			}
			if (!plain) {
				s.append(t).append("public ").append(r.getSimpleName()).append("() {").append(superCall(sup, new Class<?>[0])).append("}\n");
			}
		}
		// one method a name and parameter list: where the client names two return types, the narrower
		Map<String, Method> methods = new TreeMap<>();
		for (Executable e : g.methods.values()) {
			if (e instanceof Method && paramsAvailable(e) && !(en && (e.getName().equals("values") || e.getName().equals("valueOf")))) {
				Method m = (Method) e, other = methods.get(m.getName() + java.util.Arrays.toString(m.getParameterTypes()));
				if (other == null || other.getReturnType().isAssignableFrom(m.getReturnType())) {
					methods.put(m.getName() + java.util.Arrays.toString(m.getParameterTypes()), m);
				}
			}
		}
		for (Method m : methods.values()) {
			boolean st = Modifier.isStatic(m.getModifiers());
			if (itf && !st && !m.isDefault()) {
				s.append(t).append(tn(m.getReturnType())).append(' ').append(m.getName()).append('(').append(params(m.getParameterTypes())).append(");\n");
			} else {
				s.append(t).append(itf ? (st ? "static " : "default ") : "public " + (st ? "static " : "")).append(tn(m.getReturnType())).append(' ').append(m.getName()).append('(').append(params(m.getParameterTypes())).append(") { ").append(zero(m.getReturnType(), m.getName())).append(" }\n");
			}
		}
		for (String[] d : duties(r).values()) {
			s.append(t).append("public ").append(d[0]).append(' ').append(d[1]).append('(').append(d[2]).append(") { ").append(d[3]).append(" }\n");
		}
		for (Gen inner : GEN.values()) {
			if (inner.real.getDeclaringClass() == r) {
				emit(inner, s, t);
			}
		}
		s.append(in).append("}\n");
	}

	private static boolean paramsAvailable(Executable e) {
		boolean all = !(e instanceof Method) || available(((Method) e).getReturnType());
		for (Class<?> p : e.getParameterTypes()) {
			all &= available(p);
		}
		if (!all) {
			NOTES.add("left out, a type the phone has not: " + e);
		}
		return all;
	}

	/** The call to a runtime superclass's constructor, where it has none without arguments. */
	private static String superCall(Class<?> sup, Class<?>[] own) {
		String name = internal(sup);
		Info c = GEN.containsKey(name) ? null : runtime(name);
		if (c == null) {
			return "";
		}
		Integer plain = c.members.get("<init>()V");
		if (plain != null && (plain & Opcodes.ACC_PRIVATE) == 0) {
			return "";
		}
		String best = null;
		for (Map.Entry<String, Integer> m : c.members.entrySet()) {
			if (m.getKey().startsWith("<init>") && (m.getValue() & Opcodes.ACC_PRIVATE) == 0 && (best == null || Type.getArgumentTypes(m.getKey().substring(6)).length < Type.getArgumentTypes(best.substring(6)).length)) {
				best = m.getKey();
			}
		}
		if (best == null) {
			return "";
		}
		StringBuilder s = new StringBuilder(" super(");
		boolean[] used = new boolean[own.length];
		Type[] ps = Type.getArgumentTypes(best.substring(6));
		for (int i = 0; i < ps.length; i++) {
			String arg = null;
			for (int j = 0; j < own.length && arg == null; j++) {
				if (!used[j] && (Type.getType(own[j]).equals(ps[i]) || ps[i].getSort() == Type.OBJECT && ps[i].getClassName().equals("java.lang.Object") && !own[j].isPrimitive())) {
					used[j] = true;
					arg = "p" + j;
				}
			}
			if (arg == null) {
				arg = ps[i].getSort() == Type.BOOLEAN ? "false" : ps[i].getSort() < Type.ARRAY ? "0" : ps[i].getClassName().equals("java.lang.Object") || ps[i].getClassName().equals("java.lang.String") ? "\"\"" : "(" + tn(ps[i]) + ") null";
			}
			s.append(i == 0 ? "" : ", ").append(arg);
		}
		return s.append("); ").toString();
	}

	private static byte[] read(InputStream in) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buffer = new byte[65536];
		for (int n; (n = in.read(buffer)) > 0; ) {
			out.write(buffer, 0, n);
		}
		return out.toByteArray();
	}
}
