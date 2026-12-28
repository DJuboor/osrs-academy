package content.skill.hunter;

import core.game.node.Node;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.node.scenery.Scenery;
import core.tools.Log;
import core.tools.SystemLogger;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import org.rs09.consts.Items;
import org.rs09.consts.NPCs;

import java.util.ArrayList;
import java.util.List;

import static core.api.ContentAPIKt.log;

/**
 * Represents a trap type.
 * @author Vexia
 *
 * Each creature's CatchRate is Jagex's (academy; the Old School wiki's charts). Those RuneScape added later or that no
 * source gives one for take their nearest neighbour's: the ferret, the pets of level 27 and 29 the swamp lizard's; the
 * platypus the chinchompa's; pawyas and grenwalls the red chinchompa's; the diseased kebbit the prickly kebbit's; the
 * wimpy bird follows the other birds' line.
 */
public enum Traps {
	BIRD_SNARE(new TrapSetting(10006, new int[] { 19175 }, new int[] {}, "lay", 19174, Animation.create(5208), Animation.create(5207), 1),
			new TrapNode(new int[] { 5073 }, 1, 34, new int[] { 19179, 19180 }, new Item[] { new Item(10088, 8), new Item(9978), new Item(526) }, new CatchRate(100, 420)),
			new TrapNode(new int[] { 5075 }, 5, 48, new int[] { 19183, 19184 }, new Item[] { new Item(10090, 8), new Item(9978), new Item(526) }, new CatchRate(92, 400)),
			new TrapNode(new int[] { 5076 }, 9, 61, new int[] { 19185, 19186 }, new Item[] { new Item(10091, 8), new Item(9978), new Item(526) }, new CatchRate(85, 390)),
			new TrapNode(new int[] { 5074 }, 11, 64.5, new int[] { 19181, 19182 }, new Item[] { new Item(10089, 8), new Item(9978), new Item(526) }, new CatchRate(82, 380)),
			new TrapNode(new int[] { 5072 }, 19, 95.2, new int[] { 19177, 19178 }, new Item[] { new Item(10087, 8), new Item(9978), new Item(526) }, new CatchRate(75, 370)),
			new TrapNode(new int[] { 7031 }, 39, 167, new int[] { 28931, 28930 }, new Item[] { new Item(11525, 8), new Item(9978), new Item(526) }, new CatchRate(49, 320)) {
		@Override
		public boolean canCatch(TrapWrapper wrapper, final NPC npc) {
			return content.quest.asafirstresort.AsAFirstResort.jungleBird(wrapper.getPlayer()) && super.canCatch(wrapper, npc); // academy: after starting As a First Resort..., lured with smouldering tansymum
		}
	}), 
	BOX_TRAP(new TrapSetting(10008, new int[] { 19187 }, new int[] { 1963, 12579, 1869, 9994, 9996, 5972, 12535, 2132, 2134, 2136, 2138 }, "lay", 19192, Animation.create(5208), new Animation(9726), 27),
			new BoxTrapNode(new int[] { 5081 }, 27, 100, new Item[] { new Item(10092) }, 1, new CatchRate(52, 360), 2132, 2134, 2136, 2138), // Ferret
			new BoxTrapNode(new int[] {NPCs.BABY_GECKO_6917 }, 27, 100, new Item[] { new Item(Items.BABY_GECKO_12488) }, 10, new CatchRate(52, 360)), // Gecko Orange
			new BoxTrapNode(new int[] {NPCs.BABY_GECKO_7285 }, 27, 100, new Item[] { new Item(Items.BABY_GECKO_12738) }, 10, new CatchRate(52, 360)), // Gecko Speckled
			new BoxTrapNode(new int[] {NPCs.BABY_GECKO_7286 }, 27, 100, new Item[] { new Item(Items.BABY_GECKO_12739) }, 10, new CatchRate(52, 360)), // Gecko Green
			new BoxTrapNode(new int[] {NPCs.BABY_GECKO_7287 }, 27, 100, new Item[] { new Item(Items.BABY_GECKO_12740) }, 10, new CatchRate(52, 360)), // Gecko Blue
			new BoxTrapNode(new int[] {NPCs.BABY_GECKO_7288 }, 27, 100, new Item[] { new Item(Items.BABY_GECKO_12741) }, 10, new CatchRate(52, 360)), // Gecko Red
			new BoxTrapNode(new int[] {NPCs.BABY_RACCOON_6997 }, 27, 100, new Item[] { new Item(Items.BABY_RACCOON_12486) }, 80, new CatchRate(52, 360)), // Raccoon Gray
			new BoxTrapNode(new int[] {NPCs.BABY_RACCOON_7275 }, 27, 100, new Item[] { new Item(Items.BABY_RACCOON_12734) }, 80, new CatchRate(52, 360)), // Raccoon Tan
			new BoxTrapNode(new int[] {NPCs.BABY_RACCOON_7276 }, 27, 100, new Item[] { new Item(Items.BABY_RACCOON_12736) }, 80, new CatchRate(52, 360)), // Raccoon Red
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_6944 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12496) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7228 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12682) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7229 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12684) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7230 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12686) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7231 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12688) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7232 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12690) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7233 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12692) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7234 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12694) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7235 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12696) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { NPCs.BABY_MONKEY_7236 }, 27, 100, new Item[] { new Item(Items.BABY_MONKEY_12698) }, 95, new CatchRate(52, 360), 1963), // Monkey
			new BoxTrapNode(new int[] { 7021, 7022, 7023 }, 48, 150, new Item[] { new Item(12551, 1) }, 1, new CatchRate(6, 268)) { // Platypus
				@Override
				public boolean canCatch(TrapWrapper wrapper, final NPC npc) {
					return content.quest.asafirstresort.AsAFirstResort.platypusPets(wrapper.getPlayer()) && super.canCatch(wrapper, npc); // academy: a reward of As a First Resort...
				}
			},
			new BoxTrapNode(new int[] { 5079 }, 53, 198, new Item[] { new Item(10033, 1) }, 1, new CatchRate(6, 268), 9994),             // Chinchompa
			new BoxTrapNode(new int[] { 5080 }, 63, 265, new Item[] { new Item(10034, 1) }, 1, new CatchRate(-78, 228), 9996),             // Red Chinchompa
			new BoxTrapNode(new int[] { 7012, 7014 }, 66, 400, new Item[] { new Item(12535) }, 1, new CatchRate(-78, 228), 5972) {                 // Pawya
				@Override
				public boolean canCatch(TrapWrapper wrapper, final NPC npc) {
					return wrapper.getBaitId() == Items.PAPAYA_FRUIT_5972 && super.canCatch(wrapper, npc); // academy: 2009's pawyas come only to a papaya
				}
			},
			new BoxTrapNode(new int[] { 7010, 7011 }, 77, 1100, new Item[] { new Item(Items.GRENWALL_SPIKES_12539, 18) }, 1, new CatchRate(-78, 228), 12535) {        // Grenwall
				@Override
				public boolean canCatch(TrapWrapper wrapper, final NPC npc) {
					return wrapper.getBaitId() == Items.RAW_PAWYA_MEAT_12535 && super.canCatch(wrapper, npc); // academy: 2009's grenwalls take only pawya meat
				}

				@Override
				public Item[] getRewards() {
					return new Item[] { new Item(Items.GRENWALL_SPIKES_12539, core.tools.RandomFunction.random(18, 22)) }; // academy: 18-21 spikes a catch (the RuneScape wiki)
				}
			}),
	RABBIT_SNARE(new TrapSetting(10031, new int[] { 19333 }, new int[] {}, "lay", -1, Animation.create(5208), Animation.create(9726), 27),
			new TrapNode(new int[] {}, 27, 144, new int[] { 19335, 19336 }, new Item[] { new Item(526), new Item(3226), new Item(10134) }, new CatchRate(0, 0))), // White rabbit (its rate is WhiteRabbits.holds)
	IMP_BOX(new MagicBoxSetting(),
			new TrapNode(new int[] { 708, 709, 1531 }, 71, 450, new int[] { -1, 19226 }, new Item[] { new Item(10027) }, new CatchRate(0, 197), 1470, 1472, 1474, 1476)),
	DEAD_FALL(new DeadfallSetting(),
			new TrapNode(new int[] { 5089 }, 23, 128, new int[] { 19213, 19214, 19218 }, new Item[] { new Item(10113), new Item(526) }, new CatchRate(29, 385), 2132, 2134, 2136, 2138),
			new TrapNode(new int[] { 5088 }, 33, 168, new int[] { 19211, 19212, 19217 }, new Item[] { new Item(10129), new Item(526) }, new CatchRate(-220, 1037), 10138),
			new TrapNode(new int[] { 5086 }, 37, 204, new int[] { 19208, 19208, 19217 }, new Item[] { new Item(10105), new Item(526) }, new CatchRate(-70, 331), 6006),
			new TrapNode(new int[] { 7039 }, 44, 200, new int[] { 28939, 28940, 28941 }, new Item[] { new Item(12567), new Item(526) }, new CatchRate(-70, 331), 12574) { // academy: after starting As a First Resort..., lured with smouldering fever grass
				@Override
				public boolean canCatch(TrapWrapper wrapper, final NPC npc) {
					return content.quest.asafirstresort.AsAFirstResort.jungleKebbit(wrapper.getPlayer()) && super.canCatch(wrapper, npc); // academy
				}
			},
			new TrapNode(new int[] { 5087 }, 51, 200, new int[] { 19209, 19210, 19216 }, new Item[] { new Item(10109), new Item(526) }, new CatchRate(-434, 820), 2132, 2134, 2136, 2138)),
	NET_TRAP(new NetTrapSetting(),
			new NetTrapNode(new int[] { 5117 }, 29, 152, new Item[] { new Item(10149) }, 1, new CatchRate(52, 360), 10142), // Swamp Lizard
			new NetTrapNode(new int[] { 5114 }, 47, 224, new Item[] { new Item(10146) }, 1, new CatchRate(16, 288), 10143), // Orange Salamander
			new NetTrapNode(new int[] { NPCs.BABY_SQUIRREL_6921 }, 29, 152, new Item[] { new Item(Items.BABY_SQUIRREL_12490) }, 60, new CatchRate(52, 360)), // Squirrel Gray
			new NetTrapNode(new int[] { NPCs.BABY_SQUIRREL_7309 }, 29, 152, new Item[] { new Item(Items.BABY_SQUIRREL_12754) }, 60, new CatchRate(52, 360)), // Squirrel Tan
			new NetTrapNode(new int[] { NPCs.BABY_SQUIRREL_7310 }, 29, 152, new Item[] { new Item(Items.BABY_SQUIRREL_12756) }, 60, new CatchRate(52, 360)), // Squirrel White
			new NetTrapNode(new int[] { NPCs.BABY_SQUIRREL_7311 }, 29, 152, new Item[] { new Item(Items.BABY_SQUIRREL_12758) }, 60, new CatchRate(52, 360)), // Squirrel Grayish/Brown w/e
			new NetTrapNode(new int[] { NPCs.BABY_SQUIRREL_7312 }, 29, 152, new Item[] { new Item(Items.BABY_SQUIRREL_12760) }, 60, new CatchRate(52, 360)), // Squirrel Brown
			new NetTrapNode(new int[] { 5115 }, 59, 272, new Item[] { new Item(10147) }, 1, new CatchRate(0, 240), 10144), // Red Salamander
			new NetTrapNode(new int[] { 5116 }, 67, 304, new Item[] { new Item(10148) }, 1, new CatchRate(0, 212), 10145)); // Black Salamander

	/**
	 * The location hooks for this node.
	 */
	private final List<TrapHook> hooks = new ArrayList<>(5);

	/**
	 * The trap settings.
	 */
	private final TrapSetting settings;

	/**
	 * The nodes related to the trap.
	 */
	private final TrapNode[] nodes;

	/**
	 * Constructs a new {@code TrapType} {@code Object}.
	 * @param settings the settings.
	 * @param nodes the nodes.
	 */
	Traps(TrapSetting settings, TrapNode... nodes) {
		this.settings = settings;
		this.nodes = nodes;
	}

	/**
	 * Creates a trap instance.
	 * @param player the player.
	 */
	public void create(Player player, Node node) {
		player.getPulseManager().run(new TrapCreatePulse(player, node, this));
	}

	/**
	 * Dismantles a trap.
	 * @param player the player.
	 * @param object the object.
	 */
	public void dismantle(Player player, Scenery object) {
		HunterManager instance = HunterManager.getInstance(player);

		if (!instance.isOwner(object)) {
			player.sendMessage("This isn't your trap!");
			return;
		}
		if (instance.getWrapper(object) == null) {
			log(this.getClass(), Log.ERR,  "NO WRAPPER (HUNTER DISMANTLE)");
			return;
		}
		player.faceLocation(object.getLocation());
		player.getPulseManager().run(new TrapDismantlePulse(player, object, instance.getWrapper(object)));
	}

	/**
	 * Investigates the trap.
	 * @param player the player.
	 * @param object the object.
	 */
	public void investigate(Player player, Scenery object) {
		getSettings().investigate(player, object);
	}

	/**
	 * Called when an npc is hooked.
	 * @param wrapper the wrapper.
	 * @param npc the npc.
	 */
	public void catchNpc(TrapWrapper wrapper, NPC npc) {
		final TrapNode trapNode = forNpc(npc);
		if (trapNode == null || !HunterPace.armed(wrapper) /* academy */ || !trapNode.canCatch(wrapper, npc) || !settings.canCatch(wrapper, npc)) {
			return;
		}
		settings.catchNpc(wrapper, trapNode, npc);
	}

	/**
	 * Adds a hook.
	 * @param wrapper the wrapper.
	 */
	public TrapHook addHook(TrapWrapper wrapper) {
		TrapHook hook = settings.createHook(wrapper);
		hooks.add(hook);
		return hook;
	}

	/**
	 * Gets a node by the npc.
	 * @param npc the npc.
	 * @return the node.
	 */
	public TrapNode forNpc(NPC npc) {
		for (TrapNode node : nodes) {
			for (int npcId : node.getNpcIds()) {
				if (npcId == npc.getId()) {
					return node;
				}
			}
		}
		return null;
	}

	/**
	 * Gets a trap by the node id.
	 * @param node the node.
	 * @return the {@code Traps}.
	 */
	public static Traps forNode(Node node) {
		for (Traps trap : Traps.values()) {
			for (int nodeId : trap.getSettings().getNodeIds()) {
				if (node.getId() == nodeId) {
					return trap;
				}
			}
			for (int objectId : trap.getSettings().getObjectIds()) {
				if (objectId == node.getId()) {
					return trap;
				}
			}
			for (TrapNode n : trap.getNodes()) {
				for (int id : n.getObjectIds()) {
					if (id == node.getId()) {
						return trap;
					}
				}
			}
			if (trap.getSettings().getFailId() == node.getId()) {
				return trap;
			}
			if (trap == NET_TRAP) {
				for (NetTrapSetting.NetTrap net : NetTrapSetting.NetTrap.values()) {
					if (net.getOriginal() == node.getId() || net.getFailed() == node.getId() || net.getNet() == node.getId() || net.getBent() == node.getId() || net.getCaught() == node.getId()) {
						return trap;
					}
				}
			}
		}
		return null;
	}

	/**
	 * Gets a trap node by the id.
	 * @param id the id.
	 * @return the node.
	 */
	public static Object[] getNode(int id) {
		for (Traps trap : values()) {
			for (TrapNode t : trap.getNodes()) {
				for (int i : t.getNpcIds()) {
					if (i == id) {
						return new Object[] { trap, t };
					}
				}
			}
		}
		return null;
	}

	/**
	 * Gets the wrapper by the hook.
	 * @param location the location.
	 * @return the wrapper.
	 */
	public TrapWrapper getByHook(Location location) {
		for (TrapHook hook : hooks) {
			if (hook.isHooked(location)) {
				return hook.getWrapper();
			}
		}
		return null;
	}

	/**
	 * Gets the settings.
	 * @return The settings.
	 */
	public TrapSetting getSettings() {
		return settings;
	}

	/**
	 * Gets the nodes.
	 * @return The nodes.
	 */
	public TrapNode[] getNodes() {
		return nodes;
	}

	/**
	 * Gets the hooks.
	 * @return The hooks.
	 */
	public List<TrapHook> getHooks() {
		return hooks;
	}

}
