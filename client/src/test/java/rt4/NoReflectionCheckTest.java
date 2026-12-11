package rt4;

import static org.junit.Assert.fail;

import org.junit.Test;

/** The server cannot name a class and method for the client to run. */
public class NoReflectionCheckTest {
	@Test
	public void theReflectionCheckHandlerIsGone() {
		try {
			Class.forName("rt4.ReflectionCheck");
			fail("rt4.ReflectionCheck loads and invokes whatever the server's packet 114 names");
		} catch (ClassNotFoundException expected) {
			// the packet is read and dropped in Protocol
		}
	}
}
