package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.NPC;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.client.eventbus.EventBus;
import org.junit.Test;

public class AcademyNpcTest {
	@Test
	public void aRemovedNpcKeepsItsTypeForItsDespawn() {
		NpcType chicken = new NpcType();
		chicken.id = 41;
		chicken.name = JagString.of("Chicken");
		Npc npc = new Npc();
		npc.setNpcType(chicken);
		AcademyNpc seen = new AcademyNpc(npc, 7);

		npc.setNpcType(null); // the NPC packet removes it before the despawn is posted (Protocol.readNpcPacket)

		assertEquals(41, seen.getId());
		assertEquals("Chicken", seen.getName());
		assertEquals("Chicken", seen.getComposition().getName());
	}

	/** A size-2 NPC standing on tile (10, 10), as the bug report had Flight Kilisa and a war tortoise on one tile. */
	private static Npc standing(String name, boolean follower) {
		NpcType type = new NpcType();
		type.name = JagString.of(name);
		type.size = 2;
		if (follower) {
			type.ops[0] = JagString.of("Interact");
		}
		Npc npc = new Npc();
		npc.setNpcType(type);
		npc.setSize(2);
		npc.xFine = 10 * 128 + 128; // a size-2 NPC's centre on its south-west tile (10, 10)
		npc.yFine = 10 * 128 + 128;
		return npc;
	}

	@Test
	public void aFamiliarOnAMonstersTileYieldsIt() {
		Npc aviansie = standing("Flight Kilisa", false);
		Npc tortoise = standing("War tortoise", true);
		for (Npc[] order : new Npc[][] {{aviansie, tortoise}, {tortoise, aviansie}}) { // 530 drew only the later one
			SceneGraph.init(25, false);
			NpcList.npcs[1] = order[0];
			NpcList.npcs[2] = order[1];
			NpcList.ids[0] = 1;
			NpcList.ids[1] = 2;
			NpcList.size = 2;
			try {
				ScriptRunner.clearTileEntityCounts();
				ScriptRunner.addNpcsToScene(false);
				List<Entity> drawn = new ArrayList<>();
				for (int i = 0; i < SceneGraph.sceneryLen; i++) {
					drawn.add(SceneGraph.scenery[i].entity);
				}
				assertEquals(List.of(aviansie), drawn);

				NpcList.npcs[1] = tortoise; // alone, it is drawn
				NpcList.size = 1;
				SceneGraph.init(25, false);
				ScriptRunner.clearTileEntityCounts();
				ScriptRunner.addNpcsToScene(false);
				assertEquals(1, SceneGraph.sceneryLen);
				assertSame(tortoise, SceneGraph.scenery[0].entity);
			} finally {
				NpcList.npcs[1] = null;
				NpcList.npcs[2] = null;
				NpcList.size = 0;
			}
		}
	}

	/** The NPCs ScriptRunner draws with [npcs] in the list. */
	private static List<Entity> drawn(Npc... npcs) {
		SceneGraph.init(25, false);
		for (int i = 0; i < npcs.length; i++) {
			NpcList.npcs[i + 1] = npcs[i];
			NpcList.ids[i] = i + 1;
		}
		NpcList.size = npcs.length;
		try {
			ScriptRunner.clearTileEntityCounts();
			ScriptRunner.addNpcsToScene(false);
			List<Entity> out = new ArrayList<>();
			for (int i = 0; i < SceneGraph.sceneryLen; i++) {
				out.add(SceneGraph.scenery[i].entity);
			}
			return out;
		} finally {
			for (int i = 0; i < npcs.length; i++) {
				NpcList.npcs[i + 1] = null;
			}
			NpcList.size = 0;
		}
	}

	@Test
	public void aFollowerHalfOverAMonsterIsHiddenWhileTheSettingIsOn() { // a pack yak under the GWD's minions
		Npc minion = standing("Spiritual warrior", false);
		minion.type.ops[1] = JagString.of("Attack");
		Npc yak = standing("Pack yak", true);
		yak.xFine += 128; // one tile east: half its tiles under the minion
		Npc banker = standing("Banker", false);
		boolean saved = ScriptRunner.hideFollowersUnderMonsters;
		try {
			ScriptRunner.hideFollowersUnderMonsters = true;
			assertEquals(List.of(minion), drawn(minion, yak));
			assertEquals(List.of(banker, yak), drawn(banker, yak)); // nothing to attack there: drawn
			yak.xFine += 128; // beside the minion, touching only: drawn
			assertEquals(List.of(minion, yak), drawn(minion, yak));
			yak.xFine -= 128;
			ScriptRunner.hideFollowersUnderMonsters = false;
			assertEquals(List.of(minion, yak), drawn(minion, yak));
		} finally {
			ScriptRunner.hideFollowersUnderMonsters = saved;
		}
	}

	@Test
	public void aRegionLoadKeepsAnNpcsWrapperSoItsDespawnReachesPlugins() {
		AcademyRuneLiteClient rl = new AcademyRuneLiteClient();
		EventBus bus = new EventBus();
		List<NPC> drawn = new ArrayList<>(); // as the Fishing plugin keeps its spots
		bus.register(NpcSpawned.class, e -> drawn.add(e.getNpc()), 0);
		bus.register(NpcDespawned.class, e -> drawn.remove(e.getNpc()), 0);
		NpcType spot = new NpcType();
		spot.id = 316;
		Npc npc = new Npc();
		npc.setNpcType(spot);
		try {
			NpcList.npcs[9] = npc;
			NpcList.ids[0] = 9;
			NpcList.size = 1;
			client.gameState = 30;
			rl.diffNpcs(bus);
			client.gameState = 25; // a region load (walking along the shore): the same NPC stays in the list
			rl.diffNpcs(bus);
			client.gameState = 30;
			rl.diffNpcs(bus);
			assertEquals(1, drawn.size());

			NpcList.npcs[9] = null; // it leaves (moved out of view)
			NpcList.size = 0;
			rl.diffNpcs(bus);
			assertTrue(drawn.isEmpty()); // no wrapper left drawing at its old tile
		} finally {
			NpcList.npcs[9] = null;
			NpcList.size = 0;
			client.gameState = 0;
		}
	}
}
