import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;

/**
 * The client's classes, and its libraries', for TeaVM, whose class library is part of the JDK's:
 * - a JDK class written here (jre/, awt/ and swing/) is renamed to
 *   academy.jre.&lt;its name&gt; wherever it is named, so it is an ordinary class and TeaVM never looks for the JDK's;
 * - a JDK (or JOGL) class nobody wrote is generated with the members the code names, each of which throws: desktop
 *   things the browser never reaches (the updater, the relaunch, the test driver, a key store);
 * - a method TeaVM's class lacks becomes a call to academy.web.Compat's of that name (the receiver first) or, where it
 *   has none, one that throws. Those are listed in target/absent.txt: read it when the browser stops on one.
 * The client's own calls to what throws are held against tools/absent.txt, those the page never comes to: one that is not
 * there stops the build (a plugin's would end the plugin in the browser, and nowhere else).
 * Port teavm-classlib.jar out.jar real-classes(jar:jar) jre-dir,jre-dir... in.jar|dir...
 */
public final class Port {
	private static final String JRE = "academy/jre/", COMPAT = "academy/web/Compat", ABSENT = "academy/web/Absent";
	private static final Map<String, byte[]> LIB = new HashMap<>(), WRITTEN = new TreeMap<>(), IN = new TreeMap<>();
	private static final Map<String, byte[]> OTHER = new TreeMap<>(); // resources
	private static final Map<String, Gen> GEN = new TreeMap<>();
	private static final Map<String, String[]> ABSENTS = new TreeMap<>(); // name+desc: what it stands for
	private static final Set<String> OWN = new TreeSet<>(); // "class method" of the client's own calls to what throws
	private static String in; // the class being ported
	private static final Map<String, Boolean> HAS = new HashMap<>();
	private static final Set<String> COMPATS = new HashSet<>(), OBJECT = Set.of("wait()V", "wait(J)V", "notify()V", "notifyAll()V", "getClass()Ljava/lang/Class;");
	/** Methods without their lock: a page's threads take turns only where one waits, and in these nothing does, so none
	 *  can be met halfway. With it each may wait, and so may all that calls them: every GL call, for the names GlRenderer interns. */
	private static final Set<String> TURNS = Set.of("rt4/JagString.intern", "rt4/Buffer.allocate", "rt4/Bzip2Decompressor.bunzip2");
	private static ClassLoader real;

	private static final class Gen {
		boolean itf;
		String superName = "java/lang/Object";
		final List<String> interfaces = new ArrayList<>();
		final Map<String, Integer> methods = new TreeMap<>(), fields = new TreeMap<>();
	}

	private static boolean platform(String n) {
		return (n.startsWith("java/") || n.startsWith("javax/") || n.startsWith("sun/") || n.startsWith("jdk/") || n.startsWith("com/sun/") || n.startsWith("com/jogamp/") || n.startsWith("jogamp/"))
			&& !n.startsWith("java/lang/invoke/") && !n.startsWith("java/lang/annotation/") && !n.equals("java/lang/Object");
	}

	/** java/util/Map$Entry as TeaVM keeps it: org/teavm/classlib/java/util/TMap$Entry (some: $TEntry). */
	private static byte[] lib(String n) {
		int s = n.lastIndexOf('/');
		String t = "org/teavm/classlib/" + n.substring(0, s + 1) + "T" + n.substring(s + 1);
		byte[] b = LIB.get(t);
		return b != null ? b : LIB.get(t.replace("$", "$T"));
	}

	private static String plain(String s) {
		return s.replaceAll("org/teavm/classlib/((?:\\w+/)+)T", "$1").replace("$T", "$");
	}

	private static boolean has(String owner, String method, Set<String> seen) {
		if (!seen.add(owner)) {
			return false;
		}
		boolean ours = WRITTEN.containsKey(owner);
		byte[] b = ours ? WRITTEN.get(owner) : lib(owner);
		if (b == null) {
			return false;
		}
		ClassReader r = new ClassReader(b);
		boolean[] found = {false};
		r.accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
				String at = ours ? d : plain(d);
				found[0] |= (n + at).equals(method);
				return ours ? null : new MethodVisitor(Opcodes.ASM9) {
					@Override
					public AnnotationVisitor visitAnnotation(String type, boolean visible) { // TeaVM's getMessage0 is its getMessage
						return !type.endsWith("/Rename;") ? null : new AnnotationVisitor(Opcodes.ASM9) {
							@Override
							public void visit(String k, Object v) {
								found[0] |= (v + at).equals(method);
							}
						};
					}
				};
			}
		}, 0);
		if (found[0] || method.startsWith("<")) {
			return found[0];
		}
		List<String> up = new ArrayList<>(Arrays.asList(r.getInterfaces()));
		if (r.getSuperName() != null) {
			up.add(r.getSuperName());
		}
		up.add("java/lang/Object");
		for (String u : up) {
			if (has(ours ? u : plain(u), method, seen)) {
				return true;
			}
		}
		return false;
	}

	private static Class<?> real(String n) {
		try {
			return Class.forName(n.replace('/', '.'), false, real);
		} catch (Throwable t) {
			return null;
		}
	}

	private static Gen gen(String n) {
		Gen g = GEN.get(n);
		if (g == null) {
			GEN.put(n, g = new Gen());
			Class<?> c = real(n);
			if (c != null) {
				g.itf = c.isInterface();
				if (c.getSuperclass() != null) {
					g.superName = c.getSuperclass().getName().replace('.', '/');
					name(g.superName);
				}
				for (Class<?> i : c.getInterfaces()) {
					String in = i.getName().replace('.', '/');
					g.interfaces.add(in);
					name(in);
				}
			}
		}
		return g;
	}

	/** A class the code names, as it is to be named. */
	private static String name(String n) {
		if (WRITTEN.containsKey(n)) {
			return JRE + n;
		}
		if (!platform(n) || lib(n) != null || IN.containsKey(n)) {
			return n;
		}
		gen(n);
		return JRE + n;
	}

	private static final Remapper NAMES = new Remapper(Opcodes.ASM9) {
		@Override
		public String map(String n) {
			return name(n);
		}
	};

	private static void throwing(String what) {
		if (in.startsWith("rt4/") || in.startsWith("net/runelite/")) {
			OWN.add(in.replaceAll("\\$.*", "") + " " + what);
		}
	}

	/** What a call to a JDK method becomes: null, itself; else {class, name, descriptor} of a static one. */
	private static String[] call(int op, String owner, String method, String desc) {
		if (owner.equals("com/google/gson/internal/$Gson$Types") && COMPATS.contains(method + desc)) {
			return new String[] {COMPAT, method, desc}; // its own ask a class for its generic supertypes, which TeaVM's do not know
		}
		if (owner.equals("net/runelite/client/ui/laf/RuneLiteLAF") && method.equals("setup")) {
			return new String[] {COMPAT, "noLook", desc}; // swing/ draws in the look itself
		}
		if (owner.equals("rt4/AcademyGlOverlay") && method.equals("drawn")) {
			return new String[] {COMPAT, method, desc}; // awt/ knows the rows drawn on
		}
		if (owner.equals("net/runelite/client/config/ConfigSerializer")) {
			return new String[] {COMPAT, "serializer", "(L" + owner + ";)Ljava/lang/Class;"};
		}
		if (owner.startsWith("java/lang/invoke/MethodHandle")) { // a config default's body on the desktop: here AcademyConfigs has it
			String n = owner.substring(owner.lastIndexOf('/') + 1).replace('$', '_') + "_" + method, to = op == Opcodes.INVOKESTATIC ? desc : "(L" + owner + ";" + desc.substring(1);
			to = to.replaceAll("Ljava/lang/invoke/[^;]*;", "Ljava/lang/Object;");
			ABSENTS.put(n + to, new String[] {n, to, owner + "." + method + desc});
			throwing(owner + "." + method + desc);
			return new String[] {ABSENT, n, to};
		}
		if (owner.startsWith("[") || !platform(owner) && !owner.equals("java/lang/Object") || IN.containsKey(owner) || OBJECT.contains(method + desc)) {
			return null;
		}
		String c = owner + "." + method + desc;
		if (WRITTEN.containsKey(owner) || lib(owner) != null || owner.equals("java/lang/Object")) {
			String to = op == Opcodes.INVOKESTATIC || op == Opcodes.H_INVOKESTATIC ? desc : "(L" + owner + ";" + desc.substring(1);
			if (COMPATS.contains(method + to)) { // also where TeaVM has one: ours is meant
				return new String[] {COMPAT, method, to};
			}
			if (HAS.computeIfAbsent(c, k -> has(owner, method + desc, new HashSet<>()))) {
				return null;
			}
			throwing(c);
			if (method.equals("<init>")) {
				ABSENTS.put("constructor " + c, null);
				return null;
			}
			String n = owner.substring(owner.lastIndexOf('/') + 1).replace('$', '_') + "_" + method;
			ABSENTS.put(n + to, new String[] {n, to, c});
			return new String[] {ABSENT, n, to};
		}
		return null;
	}

	/** Notes a member of a generated class; [owner] may only inherit it: declared on the owner all the same. */
	private static void member(String owner, String n, String desc, int access, boolean itf) {
		if (platform(owner) && !owner.startsWith("[") && !WRITTEN.containsKey(owner) && lib(owner) == null && !IN.containsKey(owner)) {
			Gen g = gen(owner);
			(desc.startsWith("(") ? g.methods : g.fields).put(n + (desc.startsWith("(") ? "" : " ") + desc, access);
			if (desc.startsWith("(")) {
				if (!(n + desc).equals("<init>()V")) { // that one does nothing
					throwing(owner + "." + n + desc);
				}
				g.itf |= itf;
			}
		}
	}

	/** A class of the client's that Gson reads and that has no plain constructor: the desktop's Gson makes one without
	 *  calling any (sun.misc.Unsafe), so it is given one that does nothing. */
	private static boolean unmade(ClassReader r) {
		boolean[] plain = {(r.getAccess() & (Opcodes.ACC_INTERFACE | Opcodes.ACC_ENUM | Opcodes.ACC_ABSTRACT)) != 0 || !r.getSuperName().equals("java/lang/Object")
			|| !r.getClassName().startsWith("net/runelite/client/") && !r.getClassName().startsWith("rt4/Academy")};
		r.accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String n, String d, String s, String[] e) {
				plain[0] |= n.equals("<init>") && d.equals("()V");
				return null;
			}
		}, ClassReader.SKIP_CODE);
		return !plain[0];
	}

	private static byte[] port(byte[] code) {
		ClassReader r = new ClassReader(code);
		in = r.getClassName();
		ClassWriter w = new ClassWriter(0);
		ClassVisitor calls = new ClassVisitor(Opcodes.ASM9, new ClassRemapper(w, NAMES)) {
			@Override
			public MethodVisitor visitMethod(int access, String n, String d, String s, String[] e) {
				boolean turns = TURNS.contains(r.getClassName() + "." + n) || n.equals("fillInStackTrace"); // that one: every index and null check makes an exception
				if (turns) {
					access &= ~Opcodes.ACC_SYNCHRONIZED;
				}
				return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, n, d, s, e)) {
					@Override
					public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
						String[] to = call(op, owner, name, desc);
						if (to != null) {
							super.visitMethodInsn(Opcodes.INVOKESTATIC, to[0], to[1], to[2], false);
							return;
						}
						member(owner, name, desc, op == Opcodes.INVOKESTATIC ? Opcodes.ACC_STATIC : 0, itf);
						super.visitMethodInsn(op, owner, name, desc, itf);
					}

					@Override
					public void visitInsn(int op) {
						super.visitInsn(turns && (op == Opcodes.MONITORENTER || op == Opcodes.MONITOREXIT) ? Opcodes.POP : op);
					}

					@Override
					public void visitMaxs(int stack, int locals) {
						super.visitMaxs(stack + 2, locals); // for Peers
					}

					@Override
					public void visitFieldInsn(int op, String owner, String name, String desc) {
						if (op == Opcodes.PUTFIELD && desc.equals("I") && owner.startsWith("rt4/Gl") && name.matches("textureId|displayListId|id")) {
							super.visitInsn(Opcodes.DUP2);
							super.visitMethodInsn(Opcodes.INVOKESTATIC, "com/jogamp/opengl/Peers", name, "(Ljava/lang/Object;I)V", false);
						}
						member(owner, name, desc, op == Opcodes.GETSTATIC || op == Opcodes.PUTSTATIC ? Opcodes.ACC_STATIC : 0, false);
						super.visitFieldInsn(op, owner, name, desc);
					}

					@Override
					public void visitInvokeDynamicInsn(String name, String desc, Handle b, Object... args) {
						Object[] a = args.clone();
						for (int i = 0; i < a.length; i++) {
							if (a[i] instanceof Handle) {
								Handle h = (Handle) a[i];
								String[] to = h.getTag() < Opcodes.H_INVOKEVIRTUAL ? null : call(h.getTag(), h.getOwner(), h.getName(), h.getDesc());
								if (to != null) {
									a[i] = new Handle(Opcodes.H_INVOKESTATIC, to[0], to[1], to[2], false);
								} else if (h.getTag() >= Opcodes.H_INVOKEVIRTUAL) {
									member(h.getOwner(), h.getName(), h.getDesc(), h.getTag() == Opcodes.H_INVOKESTATIC ? Opcodes.ACC_STATIC : 0, h.isInterface());
								}
							}
						}
						super.visitInvokeDynamicInsn(name, desc, b, a);
					}
				};
			}
		};
		r.accept(calls, 0);
		if (unmade(r)) {
			MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC, "<init>", "()V", null, null);
			m.visitCode();
			m.visitVarInsn(Opcodes.ALOAD, 0);
			m.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
			m.visitInsn(Opcodes.RETURN);
			m.visitMaxs(1, 1);
			m.visitEnd();
		}
		return w.toByteArray();
	}

	private static void body(ClassVisitor w, int access, String n, String desc, String why, String superName) {
		MethodVisitor m = w.visitMethod(access, n, desc, null, null);
		m.visitCode();
		if (n.equals("<init>")) {
			m.visitVarInsn(Opcodes.ALOAD, 0);
			m.visitMethodInsn(Opcodes.INVOKESPECIAL, superName, "<init>", "()V", false);
		}
		m.visitTypeInsn(Opcodes.NEW, "java/lang/UnsupportedOperationException");
		m.visitInsn(Opcodes.DUP);
		m.visitLdcInsn("not in the browser: " + why.replace('/', '.'));
		m.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/UnsupportedOperationException", "<init>", "(Ljava/lang/String;)V", false);
		m.visitInsn(Opcodes.ATHROW);
		m.visitMaxs(3, (Type.getArgumentsAndReturnSizes(desc) >> 2) + 1);
		m.visitEnd();
	}

	private static byte[] write(String n, Gen g) {
		ClassWriter raw = new ClassWriter(0);
		ClassVisitor w = new ClassRemapper(raw, NAMES);
		boolean plainSuper = g.superName.equals("java/lang/Object") || GEN.containsKey(g.superName) || has(g.superName, "<init>()V", new HashSet<>());
		String up = g.itf || !plainSuper ? "java/lang/Object" : g.superName;
		w.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | (g.itf ? Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT : Opcodes.ACC_SUPER), n, null, up, g.interfaces.toArray(new String[0]));
		boolean none = false;
		for (Map.Entry<String, Integer> f : g.fields.entrySet()) {
			String[] p = f.getKey().split(" ");
			w.visitField(Opcodes.ACC_PUBLIC | f.getValue() | (g.itf ? Opcodes.ACC_STATIC | Opcodes.ACC_FINAL : 0), p[0], p[1], null, null).visitEnd();
		}
		for (Map.Entry<String, Integer> e : g.methods.entrySet()) {
			String k = e.getKey(), name = k.substring(0, k.indexOf('(')), desc = k.substring(k.indexOf('('));
			none |= k.equals("<init>()V");
			if (name.equals("<init>") && !desc.equals("()V") || !name.equals("<init>")) {
				if (g.itf && e.getValue() == 0) {
					w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, name, desc, null, null).visitEnd();
				} else {
					body(w, Opcodes.ACC_PUBLIC | e.getValue(), name, desc, n + "." + name, up);
				}
			}
		}
		if (!g.itf) { // quiet: a subclass, or an exception, is made without harm
			MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
			m.visitCode();
			m.visitVarInsn(Opcodes.ALOAD, 0);
			m.visitMethodInsn(Opcodes.INVOKESPECIAL, up, "<init>", "()V", false);
			m.visitInsn(Opcodes.RETURN);
			m.visitMaxs(1, 1);
			m.visitEnd();
		}
		w.visitEnd();
		return raw.toByteArray();
	}

	private static void read(File f, String at, Map<String, byte[]> into, Map<String, byte[]> other) throws IOException {
		if (f.isDirectory()) {
			for (File c : Objects.requireNonNull(f.listFiles())) {
				read(c, at + c.getName() + "/", into, other);
			}
		} else if (f.getName().endsWith(".jar") && at.isEmpty()) {
			try (ZipFile z = new ZipFile(f)) {
				for (ZipEntry e : Collections.list(z.entries())) {
					if (!e.isDirectory() && !e.getName().startsWith("META-INF/versions") && !e.getName().endsWith("module-info.class")) {
						put(e.getName(), z.getInputStream(e).readAllBytes(), into, other);
					}
				}
			}
		} else {
			put(at.substring(0, at.length() - 1), Files.readAllBytes(f.toPath()), into, other);
		}
	}

	private static void put(String n, byte[] b, Map<String, byte[]> into, Map<String, byte[]> other) {
		if (n.endsWith(".class")) {
			into.putIfAbsent(new ClassReader(b).getClassName(), b);
		} else if (other != null) {
			other.putIfAbsent(n, b);
		}
	}

	public static void main(String[] a) throws Exception {
		read(new File(a[0]), "", LIB, null);
		List<URL> urls = new ArrayList<>();
		for (String p : a[2].split(":")) {
			urls.add(new File(p).toURI().toURL());
		}
		real = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getPlatformClassLoader());
		for (String d : a[3].split(",")) {
			read(new File(d), "", WRITTEN, OTHER);
		}
		Map<String, byte[]> ours = new TreeMap<>(WRITTEN);
		WRITTEN.keySet().removeIf(n -> !n.startsWith("java/") && !n.startsWith("javax/")); // academy.awt.*: a class like any other
		for (int i = 4; i < a.length; i++) {
			read(new File(a[i]), "", IN, OTHER);
		}
		for (String n : WRITTEN.keySet()) {
			IN.remove(n);
		}
		for (Map.Entry<String, byte[]> e : ours.entrySet()) {
			if (!WRITTEN.containsKey(e.getKey())) {
				IN.put(e.getKey(), e.getValue());
			}
		}
		new ClassReader(Objects.requireNonNull(IN.get(COMPAT))).accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int x, String n, String d, String s, String[] e) {
				COMPATS.add(n + d);
				return null;
			}
		}, ClassReader.SKIP_CODE);
		StringBuilder tokens = new StringBuilder();
		for (byte[] b : IN.values()) {
			new ClassReader(b).accept(new ClassVisitor(Opcodes.ASM9) {
				@Override
				public void visit(int v, int access, String n, String sig, String up, String[] i) {
					if (sig != null && "com/google/gson/reflect/TypeToken".equals(up)) {
						tokens.append(n.replace('/', '.')).append('\t').append(NAMES.mapSignature(sig, false)).append('\n');
					}
				}
			}, ClassReader.SKIP_CODE);
		}
		OTHER.put("academy/tokens.txt", tokens.toString().getBytes("UTF-8"));
		Map<String, byte[]> out = new TreeMap<>();
		for (byte[] b : IN.values()) {
			byte[] p = port(b);
			out.put(new ClassReader(p).getClassName(), p);
		}
		for (byte[] b : WRITTEN.values()) {
			byte[] p = port(b);
			out.put(new ClassReader(p).getClassName(), p);
		}
		ClassWriter raw = new ClassWriter(0);
		ClassVisitor w = new ClassRemapper(raw, NAMES);
		w.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, ABSENT, null, "java/lang/Object", null);
		List<String> list = new ArrayList<>();
		for (Map.Entry<String, String[]> e : ABSENTS.entrySet()) {
			if (e.getValue() == null) {
				list.add(e.getKey());
			} else {
				body(w, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, e.getValue()[0], e.getValue()[1], e.getValue()[2], null);
				list.add("method " + e.getValue()[2]);
			}
		}
		w.visitEnd();
		out.put(ABSENT, raw.toByteArray());
		for (Set<String> done = new HashSet<>(); done.size() < GEN.size(); ) { // writing one may name another
			for (String n : new ArrayList<>(GEN.keySet())) {
				if (done.add(n)) {
					out.put(JRE + n, write(n, GEN.get(n)));
					list.add("class " + n);
				}
			}
		}
		try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(a[1]))) {
			z.setLevel(1);
			for (Map.Entry<String, byte[]> e : out.entrySet()) {
				z.putNextEntry(new ZipEntry(e.getKey() + ".class"));
				z.write(e.getValue());
			}
			for (Map.Entry<String, byte[]> e : OTHER.entrySet()) {
				z.putNextEntry(new ZipEntry(e.getKey()));
				z.write(e.getValue());
			}
		}
		Files.write(new File(new File(a[1]).getParentFile(), "absent.txt").toPath(), list);
		System.out.println("port: " + out.size() + " classes, " + WRITTEN.size() + " JDK classes written here, " + GEN.size() + " generated, " + ABSENTS.size() + " methods absent (target/absent.txt)");
		OWN.removeAll(Files.readAllLines(new File("tools/absent.txt").toPath()));
		if (!OWN.isEmpty()) {
			System.err.println("port: the client calls what throws in the browser. Write it in academy.web.Compat or jre/, or, if the page never comes to it, add the line to webclient/tools/absent.txt:");
			OWN.forEach(System.err::println);
			System.exit(1);
		}
	}

	private Port() {
	}
}
