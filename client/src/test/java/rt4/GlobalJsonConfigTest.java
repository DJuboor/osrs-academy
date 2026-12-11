package rt4;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GlobalJsonConfigTest {

	/** With no wiki_url or orb_url in config.json, both are the world's own machine: no host is built in. */
	@Test
	public void wikiAndOrbDefaultToTheWorldsAddress() {
		GlobalJsonConfig saved = GlobalJsonConfig.instance;
		try {
			GlobalJsonConfig c = new GlobalJsonConfig();
			c.ip_address = "192.0.2.7";
			c.world = 6;
			GlobalJsonConfig.instance = c;
			assertEquals("http://192.0.2.7:7810", GlobalJsonConfig.wikiUrl());
			assertEquals("http://192.0.2.7:7796", GlobalJsonConfig.orbUrl());
			c.wiki_url = "https://wiki.example/";
			c.orb_url = "https://orb.example/";
			assertEquals("https://wiki.example", GlobalJsonConfig.wikiUrl());
			assertEquals("https://orb.example", GlobalJsonConfig.orbUrl());
		} finally {
			GlobalJsonConfig.instance = saved;
		}
	}

	/** The phone's one config names its home world's agent layer: after a hop, the world it is on is asked (Beta's tests). */
	@Test
	public void phoneAgentUrlFollowsAHop() throws Exception {
		GlobalJsonConfig saved = GlobalJsonConfig.instance;
		boolean phone = AcademyPhone.on;
		java.io.File f = java.io.File.createTempFile("config", ".json");
		try {
			java.nio.file.Files.write(f.toPath(), "{\"ip_address\":\"192.0.2.7\",\"world\":6,\"copilot_url\":\"https://host.example:8443\"}".getBytes());
			GlobalJsonConfig.load(f.getPath());
			AcademyPhone.on = true;
			assertEquals("https://host.example:8443", GlobalJsonConfig.agentUrl());
			GlobalJsonConfig.instance.world = 9; // AcademyHop.point
			assertEquals("http://192.0.2.7:7799", GlobalJsonConfig.agentUrl());
			AcademyPhone.on = false; // the desktop keeps its copilot_url
			assertEquals("https://host.example:8443", GlobalJsonConfig.agentUrl());
		} finally {
			AcademyPhone.on = phone;
			GlobalJsonConfig.instance = saved;
			f.delete();
		}
	}

	/** A downloaded client's config of world 0 at the world's own port: the hopper asks each world at 43594 + its id. */
	@Test
	public void aWorldZeroConfigHopsAtEachWorldsOwnPort() throws Exception {
		GlobalJsonConfig saved = GlobalJsonConfig.instance;
		java.io.File f = java.io.File.createTempFile("config", ".json");
		try {
			java.nio.file.Files.write(f.toPath(), "{\"ip_address\":\"play.example.org\",\"world\":0,\"server_port\":43600,\"wl_port\":43600,\"js5_port\":43600}".getBytes());
			GlobalJsonConfig.load(f.getPath());
			assertEquals(6, GlobalJsonConfig.instance.world);
			assertEquals(43599, AcademyHop.port(5));
			assertEquals(43603, AcademyHop.port(9));
		} finally {
			GlobalJsonConfig.instance = saved;
			f.delete();
		}
	}

	/** On a public host the desktop asks the world it hopped to, by that world's own name: the AI Spectator on Quest
	 *  asked Express, where the character was not. */
	@Test
	public void desktopAgentUrlOnAPublicHostFollowsAHopByName() throws Exception {
		GlobalJsonConfig saved = GlobalJsonConfig.instance;
		boolean phone = AcademyPhone.on;
		java.io.File f = java.io.File.createTempFile("config", ".json");
		try {
			java.nio.file.Files.write(f.toPath(), "{\"ip_address\":\"play.example.org\",\"world\":6,\"copilot_url\":\"https://w6.play.example.org/\"}".getBytes());
			GlobalJsonConfig.load(f.getPath());
			AcademyPhone.on = false;
			assertEquals("https://w6.play.example.org", GlobalJsonConfig.agentUrl());
			GlobalJsonConfig.instance.world = 8;
			assertEquals("https://w8.play.example.org", GlobalJsonConfig.agentUrl());
		} finally {
			AcademyPhone.on = phone;
			GlobalJsonConfig.instance = saved;
			f.delete();
		}
	}

	/** On a public host the phone hops to a world's own public name: its agent port answers only on that machine. */
	@Test
	public void phoneAgentUrlOnAPublicHostFollowsAHopByName() throws Exception {
		GlobalJsonConfig saved = GlobalJsonConfig.instance;
		boolean phone = AcademyPhone.on;
		java.io.File f = java.io.File.createTempFile("config", ".json");
		try {
			java.nio.file.Files.write(f.toPath(), "{\"ip_address\":\"play.example.org\",\"world\":6,\"copilot_url\":\"https://w6.play.example.org/\"}".getBytes());
			GlobalJsonConfig.load(f.getPath());
			AcademyPhone.on = true;
			GlobalJsonConfig.instance.world = 9;
			assertEquals("https://w9.play.example.org", GlobalJsonConfig.agentUrl());
		} finally {
			AcademyPhone.on = phone;
			GlobalJsonConfig.instance = saved;
			f.delete();
		}
	}
}
