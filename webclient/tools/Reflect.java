import java.util.function.Predicate;
import org.teavm.extension.introspect.*;
import org.teavm.extension.spi.reflection.SimpleReflectionPolicy;

/** What the client looks up by reflection: RuneLite's injection, configs and events, and the classes Gson reads and writes. */
public final class Reflect extends SimpleReflectionPolicy {
	@Override
	protected void setup() {
		Predicate<IntrospectMember> plain = m -> m instanceof IntrospectField || m.name().equals("<init>");
		selectClasses(c -> c.name().startsWith("net.runelite.client.") && !c.name().contains("$$_")).reflectableMembers(m -> plain.test(m) || !m.allAnnotations().isEmpty()).foundByName();
		selectClasses(c -> c.name().startsWith("academy.jre.java.awt.") || c.name().startsWith("academy.jre.javax.swing.")).reflectableMembers(m -> m.name().equals("<init>")).foundByName(); // academy.awt.Nothing
		selectClasses(c -> c.name().endsWith("$Academy")).reflectablePublicMembers(); // the configs' implementations (ios/tools/Backport)
		for (String n : new String[] {"java.lang.String", "java.lang.Object", "java.lang.Integer", "java.util.List", "java.util.ArrayList", "java.util.Set", "java.util.Map", "com.google.gson.reflect.TypeToken"}) {
			selectClass(n).foundByName(); // named by a TypeToken (academy.web.Compat)
		}
		selectClasses(c -> c.name().equals("rt4.GlobalJsonConfig") || c.name().startsWith("rt4.Academy") && c.name().contains("$")).reflectableMembers(plain);
	}
}
