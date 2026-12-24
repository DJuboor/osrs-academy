package java.net;
public class InetSocketAddress extends SocketAddress {
	final String host;
	final int port;

	public InetSocketAddress(String host, int port) {
		this.host = host;
		this.port = port;
	}

	public InetSocketAddress(InetAddress a, int port) {
		this(a.getHostName(), port);
	}
}
