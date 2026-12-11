package content.area.burthorpe;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import core.api.ContentAPIKt;
import core.cache.def.impl.SceneryDefinition;
import core.game.container.impl.EquipmentContainer;
import core.plugin.Initializable;
import core.game.dialogue.DialogueInterpreter;
import core.game.dialogue.DialoguePlugin;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import core.game.node.scenery.Scenery;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.game.world.map.path.Pathfinder;
import core.game.world.map.zone.MapZone;
import core.game.world.map.zone.ZoneBorders;
import core.game.world.map.zone.ZoneBuilder;
import core.game.world.map.zone.ZoneRestriction;
import core.plugin.Plugin;
import core.plugin.ClassScanner;
import core.tools.RandomFunction;
import kotlin.Unit;

import static core.api.ContentAPIKt.clearLogoutListener;
import static core.api.ContentAPIKt.registerLogoutListener;

/**
 * The cyclopes room.
 * @author Emperor
 */
@Initializable
public final class CyclopesRoom extends MapZone implements Plugin<Object> {

	/**
	 * The defenders.
	 */
	private static final int[] DEFENDERS = content.item.Defenders.CHAIN; // academy: bronze to rune, then OSRS's dragon and avernic

	/**
	 * The players in the room.
	 */
	private static final List<Player> PLAYERS = new ArrayList<>(20);

	/**
	 * The pulse.
	 */
	private static final Pulse PULSE = new Pulse(5) {
		@Override
		public boolean pulse() {
			if (PLAYERS.isEmpty()) {
				return true;
			}
			for (Iterator<Player> it = PLAYERS.iterator(); it.hasNext();) {
				Player p = it.next();
				int current = p.getAttribute("cyclops_ticks", 0) + 5;
				// academy: 10 tokens a minute of wall time at any tick (the real game's 100 ticks at 600 ms)
				int period = Math.max(5, (int) Math.round(60_000.0 / core.ServerConstants.TICK_MS / 5) * 5);
				if (current % period == 0) {
					boolean pen = content.item.Warlords.inPen(p); // academy: the warlords' pen eats tokens twice as fast
					Item tokens = new Item(8851, pen ? 20 : 10); // academy
					if (!p.getInventory().containsItem(tokens)) {
						if (pen) { // academy: out of the pen first, to the cyclopes, who take the usual 10
							content.item.Warlords.eject(p);
							p.setAttribute("cyclops_ticks", current);
							continue;
						}
						if (!p.getLocks().isMovementLocked()) {
							p.getPulseManager().clear();
							Pathfinder.find(p.getLocation(), Location.create(2847, 3541, 2)).walk(p);
							p.lock(50);
						} else {
							Scenery object = RegionManager.getObject(2847, 3541, 2);
							if (object != null && p.getLocation().getX() == 2847 && p.getLocation().getY() == 3541) {
								ContentAPIKt.handleAutowalkDoor(p, object);
								leave(p);
								p.unlock();
								p.lock(3);
								it.remove();
							}
						}
						continue;
					}
					p.getInventory().remove(tokens);
					p.getPacketDispatch().sendMessage(tokens.getAmount() + " of your tokens crumble away."); // academy: 20 in the pen
				}
				p.setAttribute("cyclops_ticks", current);
			}
			return false;
		}
	};

	/**
	 * Constructs a new {@code CyclopesRoom} {@code Object}.
	 */
	public CyclopesRoom() {
		super("wg cyclopes", true, ZoneRestriction.RANDOM_EVENTS);
	}

	@Override
	public boolean leave(Entity e, boolean logout) {
		if (e instanceof Player) {
			leave((Player) e);
			PLAYERS.remove(e);
			if (logout) {
				e.setLocation(Location.create(2846, 3540, 2));
			}
		        clearLogoutListener((Player) e, "cyclopes");
		}
		return super.leave(e, logout);
	}

	@Override
	public boolean death(Entity e, Entity killer) {
		if (killer instanceof Player && e instanceof NPC && (e.getId() == 4292 || e.getId() == 4291)) {
			// academy: the next defender (content.item.Defenders) at its rate, boosted by the preset's drop dials
			int defender = content.item.Defenders.next(getDefenderIndex((Player) killer));
			if (platform.scaling.Drops.roll(content.skill.skillcapes.SkillcapeFunctions.defenderOneIn((Player) killer, content.item.Defenders.oneIn(defender)))) { // academy: the Attack cape doubles the chance
				GroundItemManager.create(new Item(defender), e.getLocation(), (Player) killer);
				content.system.CollectionLog.obtain((Player) killer, defender, 1); // academy: the collection log's Warriors' Guild
			}
		}
		return false;
	}

	@Override
	public void configure() {
		super.register(new ZoneBorders(2838, 3534, 2876, 3556, 2));
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		ZoneBuilder.configure(this);
		PULSE.stop();
		ClassScanner.definePlugin(new KamfreenaDial());
		ClassScanner.definePlugin(new OptionHandler() {

			@Override
			public Plugin<Object> newInstance(Object arg) throws Throwable {
				SceneryDefinition.forId(15641).getHandlers().put("option:open", this);
				SceneryDefinition.forId(15644).getHandlers().put("option:open", this);
				return this;
			}

			@Override
			public boolean handle(Player player, Node node, String option) {
				if (content.item.Warlords.isPenDoor(node)) { // academy: the Cyclops warlords' pen
					return content.item.Warlords.openPenDoor(player, (Scenery) node);
				}
				if (player.getLocation().getX() <= 2846) {
					Item tokens = new Item(8851, 100);
					Item tokens10 = new Item(8851, 10);
					if (!player.getInventory().containsItem(tokens)) {
						player.getDialogueInterpreter().sendItemMessage(tokens, "You don't have enough Warrior Guild Tokens to enter", "the cyclopes enclosure yet, collect at least 100 then", "come back.");
						return true;
					}
					if (!player.getAttribute("sent_dialogue", false)) {
						player.getDialogueInterpreter().open(DialogueInterpreter.getDialogueKey("defender entry"), getDefenderIndex(player));
						return true;
					}
					player.removeAttribute("sent_dialogue");
					player.getInventory().remove(tokens10);
					player.sendMessages("10 tokens are taken as you enter the room.");
					enter(player);
				} else {
					leave(player);
					PLAYERS.remove(player);
				}
				ContentAPIKt.handleAutowalkDoor((Player) player, (Scenery) node);
				return true;
			}

		});
		return this;
	}

	/**
	 * Gets the current defender index.
	 * @param player The player.
	 * @return The defender index.
	 */
	private static int getDefenderIndex(Player player) {
		return content.item.Defenders.shown(player); // academy: the same test, shared with the warlords' pen
	}

	/**
	 * Enters the cyclopes room.
	 * @param player The player.
	 */
	private static void enter(Player player) {
		if (!PLAYERS.contains(player)) {
			PLAYERS.add(player);
		}
		if (!PULSE.isRunning()) {
			PULSE.restart();
			PULSE.start();
			GameWorld.getPulser().submit(PULSE);
		}
		registerLogoutListener(player, "cyclopes", player1 -> {
			player1.setLocation(Location.create(2844, 3540, 2));
			return Unit.INSTANCE;
		});
	}

	/**
	 * Leaves the room.
	 * @param player The player.
	 */
	private static void leave(Player player) {
		player.removeAttribute("cyclops_ticks");
	}

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	/**
	 * The Kamfreena entrance dialogue.
	 * @author Emperor
	 */
	private static class KamfreenaDial extends DialoguePlugin {

		/**
		 * The current defender item id.
		 */
		private int defenderId;

		/**
		 * Constructs a new {@code KamfreenaDial} {@code Object}.
		 */
		public KamfreenaDial() {
			super();
		}

		/**
		 * Constructs a new {@code KamfreenaDial} {@code Object}.
		 * @param player The player.
		 */
		public KamfreenaDial(Player player) {
			super(player);
		}

		@Override
		public DialoguePlugin newInstance(Player player) {
			return new KamfreenaDial(player);
		}

		@Override
		public boolean open(Object... args) {
			defenderId = (Integer) args[0];
			if (defenderId == -1) {
				npc(4289, "Well, since you haven't shown me a defender to prove", "your prowess as a warrior,");
			} else {
				npc(4289, "Ahh I see that you have one of the defenders already!", "Well done.");
			}
			return true;
		}

		@Override
		public boolean handle(int interfaceId, int buttonId) {
			switch (stage) {
			case 0:
				player.setAttribute("sent_dialogue", true);
				if (defenderId >= content.item.Defenders.DRAGON_INDEX) { // academy: the cyclopes top out at dragon; the warlords keep the avernic
					npc(4289, "I'll release some cyclopes which might drop another", "dragon defender for you. The avernic is guarded by the", "warlords in the east pen. Have fun in there.");
				} else if (defenderId == -1) {
					npc(4289, "I'll release some cyclopes which might drop bronze", "defenders for you to start off with, unless you show me", "another. Have fun in there.");
				} else {
					npc(4289, "I'll release some cyclopes which might drop the next", "defender for you. Have fun in there.");
				}
				stage = 1;
				break;
			case 1:
				end();
				break;
			}
			return true;
		}

		@Override
		public int[] getIds() {
			return new int[] { DialogueInterpreter.getDialogueKey("defender entry") };
		}

	}

}
