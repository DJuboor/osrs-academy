package rt4;

import static org.junit.Assert.assertTrue;

import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.Collections;
import org.junit.Test;

/** The world settings' https trust: Java's public roots (ts.net's Let's Encrypt) plus the keychain's (the home CA). */
public class AcademyWorldTrustTest {
	@Test
	public void theTrustKeepsJavasPublicRootsBesideTheKeychains() throws Exception {
		KeyStore keychain = KeyStore.getInstance(KeyStore.getDefaultType());
		keychain.load(null, null);
		KeyStore ks = AcademyWorld.trustStore(keychain);
		boolean isrg = false;
		for (String a : Collections.list(ks.aliases())) {
			isrg |= ((X509Certificate) ks.getCertificate(a)).getSubjectX500Principal().getName().contains("ISRG Root X1");
		}
		assertTrue("Let's Encrypt's root, which signs ts.net's certificates", isrg);

		KeyStore home = KeyStore.getInstance(KeyStore.getDefaultType());
		home.load(null, null);
		home.setCertificateEntry("home-ca", ks.getCertificate(ks.aliases().nextElement()));
		assertTrue("the keychain's certificates join them", AcademyWorld.trustStore(home).containsAlias("keychain-home-ca"));
	}
}
