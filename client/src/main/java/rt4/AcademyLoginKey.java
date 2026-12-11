package rt4;

import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

/**
 * academy: the public half of the key a login's and a registration's RSA block is encrypted to. 2009scape's own
 * (GlobalConfig.RSA_MODULUS) has its private half in every copy of the server's source, so a world strangers reach has a
 * key of its own (the server's platform.accounts.LoginKey), and the build stamps its modulus into the jar: academy-login-key.txt,
 * in hex, from config.yaml's login_modulus (client/justfile build). A jar built without one keeps 2009scape's. The
 * exponent is 65537 either way.
 */
public final class AcademyLoginKey {
	private static BigInteger modulus;
	private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

	private AcademyLoginKey() {
	}

	/**
	 * A random number in [0, bound) for a login's or a registration's RSA block (the ISAAC seeds, the block's filler):
	 * the block has no padding, so these are all that keeps two blocks apart, and Math.random() is predictable.
	 */
	public static int nonce(int bound) {
		return RANDOM.nextInt(bound);
	}

	/** The modulus a stamp names: its hex, or 2009scape's when there is none. */
	static BigInteger parse(String stamp) {
		String hex = stamp == null ? "" : stamp.trim();
		return hex.isEmpty() ? GlobalConfig.RSA_MODULUS : new BigInteger(hex, 16);
	}

	public static synchronized BigInteger modulus() {
		if (modulus == null) {
			String stamp = null;
			try (InputStream in = AcademyLoginKey.class.getResourceAsStream("/academy-login-key.txt")) {
				if (in != null) {
					stamp = new String(in.readAllBytes(), StandardCharsets.UTF_8);
				}
			} catch (Exception e) {
				// no stamp: 2009scape's key
			}
			modulus = parse(stamp);
		}
		return modulus;
	}
}
