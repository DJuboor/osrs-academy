package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class InterfaceListOnLoadTest {
	private static final int IFACE = 387, SCRIPT = 0x7ffff0;

	@Test
	public void aNullChildIsSkippedAndTheOthersOnLoadStillRuns() {
		Component[][] saved = InterfaceList.components;
		boolean[] savedLoaded = InterfaceList.interfaceLoaded;
		try {
			ClientScript script = new ClientScript(); // push 7, store it in int local 0, return
			script.opcodes = new int[] {0, 34, 21};
			script.intOperands = new int[] {7, 0, 0};
			script.intLocals = 1;
			ClientScriptList.scripts.put(script, SCRIPT);
			Component child = new Component();
			child.onLoad = new Object[] {SCRIPT};
			InterfaceList.components = new Component[IFACE + 1][];
			InterfaceList.interfaceLoaded = new boolean[IFACE + 1];
			InterfaceList.interfaceLoaded[IFACE] = true;
			InterfaceList.components[IFACE] = new Component[] {null, child, null}; // 387 after an unload kept its inventory
			InterfaceList.runOnLoadScripts(IFACE);
			assertEquals(7, ScriptRunner.intLocals[0]);
		} finally {
			ClientScriptList.scripts.clear();
			InterfaceList.components = saved;
			InterfaceList.interfaceLoaded = savedLoaded;
		}
	}
}
