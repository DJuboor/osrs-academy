import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.*;
import org.teavm.diagnostics.*;
import org.teavm.tooling.*;
import org.teavm.vm.TeaVMOptimizationLevel;

/** TeaVM over the ported classes. Compile classpath out-dir SIMPLE|ADVANCED|FULL WEBASSEMBLY_GC|JAVASCRIPT [debug] */
public final class Compile {
	public static void main(String[] a) throws Exception {
		List<URL> urls = new ArrayList<>();
		for (String p : a[0].split(":")) {
			urls.add(new File(p).toURI().toURL());
		}
		TeaVMTool t = new TeaVMTool();
		t.setLog(new ConsoleTeaVMToolLog(false));
		t.setClassLoader(new URLClassLoader(urls.toArray(new URL[0]), Compile.class.getClassLoader()));
		t.setMainClass("academy.web.Main");
		t.setTargetDirectory(new File(a[1]));
		t.setTargetType(TeaVMTargetType.valueOf(a[3]));
		t.setTargetFileName(a[3].equals("JAVASCRIPT") ? "client.js" : "client.wasm");
		t.setOptimizationLevel(TeaVMOptimizationLevel.valueOf(a[2]));
		boolean debug = a.length > 4;
		t.setFastDependencyAnalysis(false);
		t.setObfuscated(!debug);
		t.setAsyncEnabled(true);
		t.setStrict(true); // the client relies on the exceptions a bad index throws
		t.setAssertionsRemoved(true);
		t.setMinDirectBuffersSize(16);
		t.setDebugInformationGenerated(debug);
		long start = System.currentTimeMillis();
		t.generate();
		Map<String, Integer> seen = new LinkedHashMap<>();
		boolean bad = false;
		for (Problem p : t.getProblemProvider().getProblems()) {
			DefaultProblemTextConsumer text = new DefaultProblemTextConsumer();
			p.render(text);
			seen.merge(p.getSeverity() + " " + text.getText() + " at " + (p.getLocation() == null ? "?" : p.getLocation().getMethod() + ":" + p.getLocation().getSourceLocation()), 1, Integer::sum);
			bad |= p.getSeverity() == ProblemSeverity.ERROR;
		}
		seen.forEach((k, n) -> System.out.println(k));
		System.out.println("compile: " + t.getClasses().size() + " classes reached, " + seen.size() + " problems, " + (System.currentTimeMillis() - start) / 1000 + " s");
		System.exit(bad ? 1 : 0);
	}
}
