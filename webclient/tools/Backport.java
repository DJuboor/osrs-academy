import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * The client's classes for a runtime with Android 12's class library: a call to a JDK method that library lacks becomes
 * a call to its stand-in in academy.awt.Compat (the receiver as the first argument). Every other call to a java.* or
 * javax.* method is looked up in the runtime (its jar, the AWT stand-in, the libraries): one that is not there would
 * end the game's thread on the phone when it is reached (the special attack orb's Color.HSBtoRGB did), so it fails the
 * build here, unless it is in the code named in UNPORTED. Backport in.jar out.jar runtime-classpath
 */
public final class Backport {
	private static final String COMPAT = "academy/awt/Compat";
	/** owner.name+descriptor of the missing method: its stand-in's descriptor (static, receiver first). */
	private static final Map<String, String> CALLS = new HashMap<>();

	static {
		CALLS.put("java/io/InputStream.readAllBytes()[B", "(Ljava/io/InputStream;)[B");
		CALLS.put("java/util/regex/Matcher.appendReplacement(Ljava/lang/StringBuilder;Ljava/lang/String;)Ljava/util/regex/Matcher;", "(Ljava/util/regex/Matcher;Ljava/lang/StringBuilder;Ljava/lang/String;)Ljava/util/regex/Matcher;");
		CALLS.put("java/util/regex/Matcher.appendTail(Ljava/lang/StringBuilder;)Ljava/lang/StringBuilder;", "(Ljava/util/regex/Matcher;Ljava/lang/StringBuilder;)Ljava/lang/StringBuilder;");
		CALLS.put("java/util/regex/Matcher.replaceAll(Ljava/util/function/Function;)Ljava/lang/String;", "(Ljava/util/regex/Matcher;Ljava/util/function/Function;)Ljava/lang/String;");
		CALLS.put("java/util/stream/Collectors.toUnmodifiableMap(Ljava/util/function/Function;Ljava/util/function/Function;)Ljava/util/stream/Collector;", "(Ljava/util/function/Function;Ljava/util/function/Function;)Ljava/util/stream/Collector;");
		CALLS.put("java/lang/reflect/Method.getParameterCount()I", "(Ljava/lang/reflect/Method;)I");
		CALLS.put("java/net/URLEncoder.encode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;", "(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;");
		CALLS.put("java/net/URLDecoder.decode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;", "(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;");
		CALLS.put("java/lang/String.isBlank()Z", "(Ljava/lang/String;)Z");
		CALLS.put("java/util/Arrays.mismatch([III[III)I", "([III[III)I");
	}

	/**
	 * Class name prefixes whose missing calls are known and not reached (listed in target/unported.txt, not refused):
	 * the look RuneLite gives Swing (FlatLaf's, which the phone never sets up) and the test driver's desktop window
	 * commands (wclick, wshot), the method handle a config default is called with on the desktop (AcademyConfigs: not here),
	 * and the desktop client's restart into an update it downloaded (AcademyRelaunch: the phone's app comes from its store).
	 */
	private static final String[] UNPORTED = {"net/runelite/client/ui/laf/", "net/runelite/client/config/ConfigInvocationHandler", "rt4/AcademyDriver", "rt4/AcademyRelaunch", "rt4/AcademyTakeover"};
	private static final String CONFIG = "net/runelite/client/config/Config", CONFIGS = "net/runelite/client/config/AcademyConfigs";
	private static final Map<String, ClassReader> RUNTIME = new HashMap<>();
	private static final java.util.List<ZipFile> JARS = new java.util.ArrayList<>();
	private static final java.util.List<java.io.File> DIRS = new java.util.ArrayList<>();

	private static ClassReader runtime(String name) throws Exception {
		if (!RUNTIME.containsKey(name)) {
			ClassReader found = null;
			for (java.io.File d : DIRS) {
				java.io.File f = new java.io.File(d, name + ".class");
				if (found == null && f.isFile()) {
					found = new ClassReader(java.nio.file.Files.readAllBytes(f.toPath()));
				}
			}
			for (ZipFile z : JARS) {
				ZipEntry e = found == null ? z.getEntry(name + ".class") : null;
				if (e != null) {
					found = new ClassReader(read(z.getInputStream(e)));
				}
			}
			RUNTIME.put(name, found);
		}
		return RUNTIME.get(name);
	}

	/** Whether the runtime's class (or a supertype) declares the method; null when it has no such class. */
	private static Boolean has(String owner, String name, String desc) throws Exception {
		ClassReader c = runtime(owner);
		if (c == null) {
			return null;
		}
		boolean[] found = {false};
		c.accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String n, String d, String signature, String[] exceptions) {
				// a signature-polymorphic method (MethodHandle.invoke) is called with any descriptor
				found[0] |= n.equals(name) && (d.equals(desc) || (access & Opcodes.ACC_VARARGS) != 0 && (access & Opcodes.ACC_NATIVE) != 0);
				return null;
			}
		}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
		if (found[0] || name.equals("<init>")) {
			return found[0];
		}
		java.util.List<String> supers = new java.util.ArrayList<>(java.util.Arrays.asList(c.getInterfaces()));
		if (c.getSuperName() != null) {
			supers.add(c.getSuperName());
		} else if (!owner.equals("java/lang/Object")) {
			supers.add("java/lang/Object");
		}
		for (String s : supers) {
			if (Boolean.TRUE.equals(has(s, name, desc))) {
				return true;
			}
		}
		return false;
	}

	public static void main(String[] args) throws Exception {
		for (String p : args[2].split(":")) {
			java.io.File f = new java.io.File(p);
			if (f.isDirectory()) {
				DIRS.add(f);
			} else if (f.isFile()) {
				JARS.add(new ZipFile(f));
			}
		}
		java.util.Set<String> missing = new java.util.TreeSet<>(), unported = new java.util.TreeSet<>();
		int[] changed = {0};
		try (ZipFile in = new ZipFile(args[0]); ZipOutputStream out = new ZipOutputStream(new FileOutputStream(args[1]))) {
			// the config interfaces (those that extend RuneLite's Config), each given an implementation: see AcademyConfigs
			Map<String, ClassReader> all = new java.util.TreeMap<>();
			for (Enumeration<? extends ZipEntry> e = in.entries(); e.hasMoreElements(); ) {
				ZipEntry entry = e.nextElement();
				if (entry.getName().endsWith(".class")) {
					ClassReader r = new ClassReader(read(in.getInputStream(entry)));
					all.put(r.getClassName(), r);
				}
			}
			java.util.List<String> configs = new java.util.ArrayList<>();
			for (ClassReader r : all.values()) {
				if ((r.getAccess() & Opcodes.ACC_INTERFACE) != 0 && (r.getAccess() & Opcodes.ACC_ANNOTATION) == 0 && !r.getClassName().equals(CONFIG) && isConfig(r.getClassName(), all)) {
					configs.add(r.getClassName());
					out.putNextEntry(new ZipEntry(r.getClassName() + "$Academy.class"));
					out.write(implement(r.getClassName(), all));
					out.closeEntry();
				}
			}
			System.out.println("backport: " + configs.size() + " config interfaces given an implementation");
			for (Enumeration<? extends ZipEntry> e = in.entries(); e.hasMoreElements(); ) {
				ZipEntry entry = e.nextElement();
				byte[] bytes = read(in.getInputStream(entry));
				if (entry.getName().endsWith(".class")) {
					ClassReader reader = new ClassReader(bytes);
					ClassWriter writer = new ClassWriter(reader, 0);
					String user = reader.getClassName();
					reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
						@Override
						public void visitEnd() {
							if (user.equals(CONFIGS)) {
								make(cv, configs);
							}
							super.visitEnd();
						}

						@Override
						public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
							if (user.equals(CONFIGS) && name.equals("make")) {
								return null; // written anew at the class's end
							}
							return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, descriptor, signature, exceptions)) {
								@Override
								public void visitMethodInsn(int opcode, String owner, String method, String desc, boolean itf) {
									String standIn = CALLS.get(owner + "." + method + desc);
									if (standIn != null) {
										changed[0]++;
										super.visitMethodInsn(Opcodes.INVOKESTATIC, COMPAT, method, standIn, false);
									} else {
										if ((owner.startsWith("java/") || owner.startsWith("javax/")) && !owner.startsWith("[")) {
											try {
												if (!Boolean.TRUE.equals(has(owner, method, desc))) {
													boolean known = false;
													for (String u : UNPORTED) {
														known |= user.startsWith(u);
													}
													(known ? unported : missing).add(owner.replace('/', '.') + "." + method + desc + " in " + user.replace('/', '.'));
												}
											} catch (Exception e) {
												throw new RuntimeException(e);
											}
										}
										super.visitMethodInsn(opcode, owner, method, desc, itf);
									}
								}
							};
						}
					}, 0);
					bytes = writer.toByteArray();
				}
				out.putNextEntry(new ZipEntry(entry.getName()));
				out.write(bytes);
				out.closeEntry();
			}
		}
		System.out.println("backport: " + changed[0] + " calls pointed at academy.awt.Compat; " + unported.size() + " missing in code not ported yet");
		java.nio.file.Files.write(new java.io.File(new java.io.File(args[1]).getParentFile(), "unported.txt").toPath(), unported);
		for (String m : missing) {
			System.err.println("backport: not in the runtime: " + m);
		}
		if (!missing.isEmpty()) {
			System.err.println("backport: give each a stand-in in awt/academy/awt/Compat.java and a line in CALLS (tools/Backport.java)");
			System.exit(1);
		}
	}

	private static boolean isConfig(String name, Map<String, ClassReader> all) {
		if (name.equals(CONFIG)) {
			return true;
		}
		ClassReader r = all.get(name);
		if (r != null) {
			for (String i : r.getInterfaces()) {
				if (isConfig(i, all)) {
					return true;
				}
			}
		}
		return false;
	}

	/** The interface's and its parent interfaces' instance methods (name+descriptor: whether it has a body). */
	private static void methods(String name, Map<String, ClassReader> all, Map<String, Boolean> into) {
		ClassReader r = all.get(name);
		if (r == null) {
			return;
		}
		r.accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public MethodVisitor visitMethod(int access, String n, String d, String signature, String[] exceptions) {
				if ((access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC)) == 0 && !into.containsKey(n + d)) {
					into.put(n + d, (access & Opcodes.ACC_ABSTRACT) == 0);
				}
				return null;
			}
		}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
		for (String i : r.getInterfaces()) {
			methods(i, all, into);
		}
	}

	private static void pushClass(MethodVisitor m, Type t) {
		String[] boxes = {null, "Boolean", "Character", "Byte", "Short", "Integer", "Float", "Long", "Double"};
		if (t.getSort() >= Type.BOOLEAN && t.getSort() <= Type.DOUBLE) {
			m.visitFieldInsn(Opcodes.GETSTATIC, "java/lang/" + boxes[t.getSort()], "TYPE", "Ljava/lang/Class;");
		} else {
			m.visitLdcInsn(t);
		}
	}

	/** Name$Academy: the config interface with every method sent to the handler, and name$default for each default's own body. */
	private static byte[] implement(String itf, Map<String, ClassReader> all) {
		String self = itf + "$Academy", handler = "Ljava/lang/reflect/InvocationHandler;";
		ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		w.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, self, null, "java/lang/Object", new String[] {itf});
		w.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "handler", handler, null, null).visitEnd();
		MethodVisitor c = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(" + handler + ")V", null, null);
		c.visitCode();
		c.visitVarInsn(Opcodes.ALOAD, 0);
		c.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
		c.visitVarInsn(Opcodes.ALOAD, 0);
		c.visitVarInsn(Opcodes.ALOAD, 1);
		c.visitFieldInsn(Opcodes.PUTFIELD, self, "handler", handler);
		c.visitInsn(Opcodes.RETURN);
		c.visitMaxs(0, 0);
		c.visitEnd();
		Map<String, Boolean> methods = new java.util.TreeMap<>();
		methods(itf, all, methods);
		for (Map.Entry<String, Boolean> e : methods.entrySet()) {
			String name = e.getKey().substring(0, e.getKey().indexOf('(')), desc = e.getKey().substring(e.getKey().indexOf('('));
			Type[] ps = Type.getArgumentTypes(desc);
			Type ret = Type.getReturnType(desc);
			MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC, name, desc, null, null);
			m.visitCode();
			m.visitVarInsn(Opcodes.ALOAD, 0);
			m.visitFieldInsn(Opcodes.GETFIELD, self, "handler", handler);
			m.visitVarInsn(Opcodes.ALOAD, 0);
			m.visitLdcInsn(name);
			m.visitLdcInsn(ps.length);
			m.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Class");
			for (int i = 0; i < ps.length; i++) {
				m.visitInsn(Opcodes.DUP);
				m.visitLdcInsn(i);
				pushClass(m, ps[i]);
				m.visitInsn(Opcodes.AASTORE);
			}
			m.visitLdcInsn(ps.length);
			m.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
			String[] boxes = {null, "Boolean", "Character", "Byte", "Short", "Integer", "Float", "Long", "Double"};
			for (int i = 0, local = 1; i < ps.length; local += ps[i].getSize(), i++) {
				m.visitInsn(Opcodes.DUP);
				m.visitLdcInsn(i);
				m.visitVarInsn(ps[i].getOpcode(Opcodes.ILOAD), local);
				if (ps[i].getSort() <= Type.DOUBLE) {
					m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/" + boxes[ps[i].getSort()], "valueOf", "(" + ps[i].getDescriptor() + ")Ljava/lang/" + boxes[ps[i].getSort()] + ";", false);
				}
				m.visitInsn(Opcodes.AASTORE);
			}
			m.visitMethodInsn(Opcodes.INVOKESTATIC, CONFIGS, "call", "(" + handler + "Ljava/lang/Object;Ljava/lang/String;[Ljava/lang/Class;[Ljava/lang/Object;)Ljava/lang/Object;", false);
			switch (ret.getSort()) {
				case Type.VOID:
					m.visitInsn(Opcodes.POP);
					break;
				case Type.BOOLEAN:
					m.visitMethodInsn(Opcodes.INVOKESTATIC, CONFIGS, "z", "(Ljava/lang/Object;)Z", false);
					break;
				case Type.CHAR:
					m.visitMethodInsn(Opcodes.INVOKESTATIC, CONFIGS, "c", "(Ljava/lang/Object;)C", false);
					break;
				case Type.BYTE:
				case Type.SHORT:
				case Type.INT:
					m.visitMethodInsn(Opcodes.INVOKESTATIC, CONFIGS, "i", "(Ljava/lang/Object;)I", false);
					break;
				case Type.LONG:
					m.visitMethodInsn(Opcodes.INVOKESTATIC, CONFIGS, "j", "(Ljava/lang/Object;)J", false);
					break;
				case Type.FLOAT:
					m.visitMethodInsn(Opcodes.INVOKESTATIC, CONFIGS, "f", "(Ljava/lang/Object;)F", false);
					break;
				case Type.DOUBLE:
					m.visitMethodInsn(Opcodes.INVOKESTATIC, CONFIGS, "d", "(Ljava/lang/Object;)D", false);
					break;
				default:
					m.visitTypeInsn(Opcodes.CHECKCAST, ret.getInternalName());
			}
			m.visitInsn(ret.getOpcode(Opcodes.IRETURN));
			m.visitMaxs(0, 0);
			m.visitEnd();
			if (e.getValue()) { // the default's own body, called on this
				MethodVisitor d = w.visitMethod(Opcodes.ACC_PUBLIC, name + "$default", desc, null, null);
				d.visitCode();
				d.visitVarInsn(Opcodes.ALOAD, 0);
				for (int i = 0, local = 1; i < ps.length; local += ps[i].getSize(), i++) {
					d.visitVarInsn(ps[i].getOpcode(Opcodes.ILOAD), local);
				}
				d.visitMethodInsn(Opcodes.INVOKESPECIAL, itf, name, desc, true);
				d.visitInsn(ret.getOpcode(Opcodes.IRETURN));
				d.visitMaxs(0, 0);
				d.visitEnd();
			}
		}
		w.visitEnd();
		return w.toByteArray();
	}

	/** AcademyConfigs.make: the implementation written for the interface, by its name; null for any other. */
	private static void make(ClassVisitor cv, java.util.List<String> configs) {
		MethodVisitor m = cv.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "make", "(Ljava/lang/Class;Ljava/lang/reflect/InvocationHandler;)Ljava/lang/Object;", null, null);
		m.visitCode();
		for (String itf : configs) {
			Label next = new Label();
			m.visitVarInsn(Opcodes.ALOAD, 0);
			m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getName", "()Ljava/lang/String;", false);
			m.visitLdcInsn(itf.replace('/', '.'));
			m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false);
			m.visitJumpInsn(Opcodes.IFEQ, next);
			m.visitTypeInsn(Opcodes.NEW, itf + "$Academy");
			m.visitInsn(Opcodes.DUP);
			m.visitVarInsn(Opcodes.ALOAD, 1);
			m.visitMethodInsn(Opcodes.INVOKESPECIAL, itf + "$Academy", "<init>", "(Ljava/lang/reflect/InvocationHandler;)V", false);
			m.visitInsn(Opcodes.ARETURN);
			m.visitLabel(next);
			m.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
		}
		m.visitInsn(Opcodes.ACONST_NULL);
		m.visitInsn(Opcodes.ARETURN);
		m.visitMaxs(3, 2);
		m.visitEnd();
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
