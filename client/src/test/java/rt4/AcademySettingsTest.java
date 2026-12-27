package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;

import org.junit.Test;

public class AcademySettingsTest {
	@Test
	public void theBanksExpansionIsKeptInTheSettingsFile() throws Exception {
		File file = File.createTempFile("academy-settings", ".json");
		int saved = AcademyBank.expanded;
		try {
			AcademyBank.expanded = 140;
			AcademySettings.save(file);
			AcademyBank.expanded = 0;
			AcademySettings.load(file);
			assertEquals(140, AcademyBank.expanded);
		} finally {
			AcademyBank.expanded = saved;
			file.delete();
		}
	}

	@Test
	public void anInstallsSettingsUnderTheOldNameAreTakenUp() throws Exception {
		// Given an install whose settings are still lab-settings.json (the old name)
		File dir = java.nio.file.Files.createTempDirectory("install").toFile();
		File old = new File(dir, "lab-settings.json"), now = new File(dir, "academy-settings.json");
		java.nio.file.Files.write(old.toPath(), "{\"bankExpanded\": 140}".getBytes("UTF-8"));
		int saved = AcademyBank.expanded;
		try {
			// When the new client starts, Then the file has the new name and its settings are read
			AcademySettings.renamed(old, now);
			AcademySettings.load(now);
			assertFalse(old.exists());
			assertEquals(140, AcademyBank.expanded);
			// and an install that has both keeps the new one
			java.nio.file.Files.write(old.toPath(), "{}".getBytes("UTF-8"));
			AcademySettings.renamed(old, now);
			assertTrue(old.exists() && now.length() > 2);
		} finally {
			AcademyBank.expanded = saved;
			old.delete();
			now.delete();
			dir.delete();
		}
	}

	private static boolean listed(String name) {
		for (Object line : AcademySettings.lines()) {
			if (line instanceof AcademySettings.Setting && ((AcademySettings.Setting) line).name.equals(name)) {
				return true;
			}
		}
		return false;
	}

	@Test
	public void vialSmashingIsListedOnceTheWorldSaysItIsLearnt() {
		int saved = VarpDomain.varp[AcademySettings.VARP_VIAL_SMASH];
		try {
			VarpDomain.varp[AcademySettings.VARP_VIAL_SMASH] = 0;
			assertFalse(listed("Vial smashing"));
			VarpDomain.varp[AcademySettings.VARP_VIAL_SMASH] = 2;
			assertTrue(listed("Vial smashing"));
			assertTrue(listed("Hide followers on monsters"));
		} finally {
			VarpDomain.varp[AcademySettings.VARP_VIAL_SMASH] = saved;
		}
	}

	@Test
	public void hideRoofsOnHidesEveryRoofAsOsrssDoes() { // "Remove roofs above you" on left the roofs up
		boolean saved = Preferences.removeRoofsSelectively;
		try {
			AcademySettings.Setting row = null;
			for (AcademySettings.Setting s : AcademySettings.SETTINGS) {
				if (s.name.equals("Hide roofs")) {
					row = s;
				}
			}
			Preferences.removeRoofsSelectively = false;
			assertEquals(1, row.get.getAsInt());
			assertEquals(1, ScriptRunner.getRoofRemovalMode()); // every roof
			Preferences.removeRoofsSelectively = true;
			assertEquals(0, row.get.getAsInt());
			assertEquals(2, ScriptRunner.getRoofRemovalMode()); // the one over you
		} finally {
			Preferences.removeRoofsSelectively = saved;
		}
	}

	@Test
	public void smoothAnimationsIsInDisplayAndKept() throws Exception {
		boolean saved = SeqType.applyTweening;
		java.io.File file = java.io.File.createTempFile("settings", ".json");
		try {
			AcademySettings.Setting row = null;
			for (AcademySettings.Setting s : AcademySettings.SETTINGS) {
				if (s.name.equals("Smooth animations")) {
					row = s;
				}
			}
			assertEquals("Display", row.category);
			row.set.accept(0);
			assertFalse(SeqType.applyTweening);
			AcademySettings.save(file);
			row.set.accept(1);
			assertTrue(SeqType.applyTweening);
			AcademySettings.load(file);
			assertFalse("off, as it was saved", SeqType.applyTweening);
		} finally {
			SeqType.applyTweening = saved;
			file.delete();
		}
	}

	@Test
	public void theVialSmashingRowSendsTheWorldsOwnOptionsButton() { // the tab has no component 101: ClientProt sent nothing
		int saved = VarpDomain.varp[AcademySettings.VARP_VIAL_SMASH];
		try {
			VarpDomain.varp[AcademySettings.VARP_VIAL_SMASH] = 2;
			Protocol.outboundBuffer.setKey(new int[4]);
			Protocol.outboundBuffer.offset = 0;
			for (Object line : AcademySettings.lines()) {
				if (line instanceof AcademySettings.Setting && ((AcademySettings.Setting) line).name.equals("Vial smashing")) {
					((AcademySettings.Setting) line).set.accept(0);
				}
			}
			Packet sent = new Packet(16);
			System.arraycopy(Protocol.outboundBuffer.data, 0, sent.data, 0, Protocol.outboundBuffer.offset);
			sent.setKey(new int[4]);
			assertEquals(7, Protocol.outboundBuffer.offset);
			assertEquals(155, sent.g1isaac()); // IF_ACTION_1
			assertEquals(AcademyOptionsTab.OPTIONS << 16 | 101, sent.g4());
		} finally {
			VarpDomain.varp[AcademySettings.VARP_VIAL_SMASH] = saved;
			Protocol.outboundBuffer.offset = 0;
		}
	}
}
