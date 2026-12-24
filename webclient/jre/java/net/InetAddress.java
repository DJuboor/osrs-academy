package java.net;
/** A name and nothing more: the browser looks it up. */
public class InetAddress {
	private final String host;

	InetAddress(String host) {
		this.host = host;
	}

	public static InetAddress getByName(String host) throws java.io.IOException {
		return new InetAddress(host);
	}

	public static InetAddress getLoopbackAddress() {
		return new InetAddress("127.0.0.1");
	}

	public String getHostName() {
		return host;
	}

	public String getHostAddress() {
		return host;
	}
}
