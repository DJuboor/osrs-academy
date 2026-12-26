package content.area.falador;

import java.util.ArrayList;
import java.util.List;

import core.cache.def.impl.SceneryDefinition;
import core.game.container.Container;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.item.GroundItem;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import core.game.node.scenery.Scenery;
import core.game.node.scenery.SceneryBuilder;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.game.world.update.flag.context.Animation;
import core.plugin.Plugin;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.*;


/**
 * Manages the droped party balloons.
 * @author Vexia
 */
public final class BalloonManager extends OptionHandler {

	/**
	 * The list of dropped balloons.
	 */
	private static final List<Scenery> balloons = new ArrayList<>(20);

	/**
	 * The count down time until droping.
	 */
	private int countdown;

	/**
	 * Constructs a new {@Code BalloonManager} {@Code Object}
	 */
	public BalloonManager() {
		/**
		 * empty.
		 */
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		for (PartyBalloon balloon : PartyBalloon.values()) {
			SceneryDefinition.forId(balloon.getBalloonId()).getHandlers().put("option:burst", this);
		}
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		switch (option) {
		case "burst":
			PartyBalloon.forId(node.getId()).burst(player, node.asScenery());
			return true;
		}
		return true;
	}

	@Override
	public Location getDestination(Node node, Node n) {
		return n.getLocation();
	}

	/**
	 * Starts the count down.
	 */
	public void start() {
		if (isCountingDown()) {
			return;
		}
		start(GameWorld.getTicks() + getDropDelay());
	}

	/**
	 * Counts down to a tick and drops the balloons at it.
	 * @param at the tick.
	 */
	public void start(final int at) {
		countdown = at;
		final NPC partyPete = RegionManager.getNpc(new Location(3052, 3373, 0), 659, 1);
		GameWorld.getPulser().submit(new Pulse(1) {
			@Override
			public boolean pulse() {
				if (countdown != at) {
					return true;
				}
				int left = at - GameWorld.getTicks();
				for (ChestViewer viewer : PartyRoomPlugin.getViewers().values()) {
					setVarp(viewer.getPlayer(), 1135, left);
				}
				if (left <= 0) {
					drop();
					return true;
				}
				if (partyPete != null) {
					partyPete.sendChat("" + left);
				}
				return false;
			}
		});
	}

	/**
	 * Stops the count: the next server goes on with it.
	 * @return the tick the balloons were to fall at, 0 if nobody pulled the lever.
	 */
	public int stop() {
		int at = countdown;
		countdown = 0;
		return at;
	}

	/**
	 * Drops the balloons.
	 */
	private void drop() {
		countdown = 0;
		balloons.clear();
		final Container queue = PartyRoomPlugin.getChestQueue();
		for (int slot = 0; slot < queue.capacity(); slot++) { // what has no room beside the last drop's leftovers waits for the next
			if (queue.get(slot) != null && PartyRoomPlugin.getPartyChest().add(queue.get(slot))) {
				queue.replace(null, slot, false);
			}
		}
		queue.shift();
		PartyRoomPlugin.update();
		GameWorld.getPulser().submit(new Pulse(1) {
			int waves;

			@Override
			public boolean pulse() {
				if (waves == 0 || waves == 3 || waves == 5 || waves == 8 || waves == 10 || waves == 12 || waves == 15 || waves == 18 || waves == 20) {
					for (int i = 0; i < 30; i++) {
						Scenery balloon = getBalloon();
						if (balloon != null) {
							balloons.add(balloon);
							SceneryBuilder.add(balloon, RandomFunction.random(200, 300));
						}
					}
				}
				return ++waves > 20;
			}

		});
	}

	/**
	 * Gets the balloon drop.
	 * @return the balloon.
	 */
	private Scenery getBalloon() {
		final Location location = new Location(3045 + RandomFunction.randomSign(RandomFunction.getRandom(8)), 3378 + RandomFunction.randomSign(RandomFunction.getRandom(6)), 0);
		if (!RegionManager.isTeleportPermitted(location) || RegionManager.getObject(location) != null) {
			return null;
		}
		return new Scenery(PartyBalloon.values()[RandomFunction.random(PartyBalloon.values().length)].getBalloonId(), location);
	}

	/**
	 * Checks if the floor is cluttered.
	 * @return {@code True} if so.
	 */
	public boolean isCluttered() {
		for (Scenery object : balloons) {
			if (RegionManager.getObject(object.getLocation()) != null) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Gets the drop delay depending on wealth.
	 * @return the delay.
	 */
	public int getDropDelay() {
		int wealth = getWealth();
		if (wealth <= 50000) {
			return 10;
		} else if (wealth >= 50000 && wealth <= 150000) {
			return 100;
		} else if (wealth >= 150000 && wealth <= 1000000) {
			return 500;
		} else if (wealth > 1000000) {
			return 1000;
		}
		return 0;
	}

	/**
	 * Gets the amount of wealth in the chest.
	 * @return the wealth.
	 */
	public int getWealth() {
		return (int) Math.min(Integer.MAX_VALUE, (long) PartyRoomPlugin.getChestQueue().getWealth() + PartyRoomPlugin.getPartyChest().getWealth());
	}

	/**
	 * Checks if the balloon manager is counting down.
	 * @return {@code True} if so.
	 */
	public boolean isCountingDown() {
		return countdown > GameWorld.getTicks();
	}

	/**
	 * Gets the balloons.
	 * @return the balloons
	 */
	public static List<Scenery> getBalloons() {
		return balloons;
	}

	/**
	 * Gets the countdown.
	 * @return the countdown
	 */
	public int getCountdown() {
		return countdown;
	}

	/**
	 * A party balloon.
	 * @author Vexia
	 */
	enum PartyBalloon {
		YELLOW(115, 123), RED(116, 124), BLUE(117, 125), GREEN(118, 126), PURPLE(119, 127), WHITE(120, 128), GREEN_BLUE(121, 129), TRI(122, 130);

		/**
		 * The balloon id.
		 */
		private final int balloonId;

		/**
		 * The popping id.
		 */
		private final int popId;

		/**
		 * Constructs a new {@Code PartyBallon} {@Code Object}
		 * @param balloonId the balloon id.
		 * @param popId the pop id.
		 */
		private PartyBalloon(int balloonId, int popId) {
			this.balloonId = balloonId;
			this.popId = popId;
		}

		/**
		 * Bursts a party balloon.
		 * @param player the player.
		 * @param object the object.
		 */
		public void burst(final Player player, final Scenery object) {
			final Scenery popped = object.transform(popId);
			if (!getBalloons().contains(object)) {
				player.sendMessage("Error! Balloon not registered.");
				return;
			}
			player.lock(2);
			SceneryBuilder.remove(object);
			SceneryBuilder.add(popped);
			getBalloons().remove(object);
			player.animate(Animation.create(10017));

			GameWorld.getPulser().submit(new Pulse(1) {
				int counter;

				@Override
				public boolean pulse() {
					switch (++counter) {
					case 1:
						SceneryBuilder.remove(popped);
						if (!player.getIronmanManager().isIronman() && RandomFunction.random(3) == 1) {
							GroundItem ground = getGround(object.getLocation(), player);
							if (ground != null) {
								ground.belongings = true; // academy: another player's gift
								GroundItemManager.create(ground);
								PartyRoomPlugin.getPartyChest().shift();
								PartyRoomPlugin.update();
							}
						}
						return true;
					}
					return false;
				}
			});
		}

		/**
		 * Gets the ground item.
		 * @param location the location.
		 * @param player the player.
		 * @return the ground item.
		 */
		private GroundItem getGround(Location location, Player player) {
			final Item item = PartyRoomPlugin.getPartyChest().toArray()[RandomFunction.random(PartyRoomPlugin.getPartyChest().itemCount())];
			if (item == null) {
				return null;
			}
			if (PartyRoomPlugin.getPartyChest().removeHash(item, PartyRoomPlugin.getPartyChest().getSlotHash(item), true)) { // academy: this one, at its own charge
				final Item dropItem;
				int newamt;
				if (item.getAmount() > 1) {
					newamt = RandomFunction.random(1, item.getAmount());
					if (item.getAmount() - newamt > 0) {
						Item newItem = new Item(item.getId(), item.getAmount() - newamt);
						PartyRoomPlugin.getPartyChest().add(newItem);
					}
					dropItem = new Item(item.getId(), newamt);
				} else {
					dropItem = item;
				}
				return new GroundItem(dropItem, location, player);
			}
			return null;
		}

		/**
		 * Gets a party balloon.
		 * @param id the id.
		 * @return the balloon.
		 */
		public static PartyBalloon forId(int id) {
			for (PartyBalloon balloon : values()) {
				if (balloon.getBalloonId() == id) {
					return balloon;
				}
			}
			return null;
		}

		/**
		 * Gets the balloonId.
		 * @return the balloonId
		 */
		public int getBalloonId() {
			return balloonId;
		}

		/**
		 * Gets the popId.
		 * @return the popId
		 */
		public int getPopId() {
			return popId;
		}

	}

}
