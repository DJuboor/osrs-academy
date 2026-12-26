package content.quest.dwarfcannon;

import content.data.Quests;
import core.cache.def.impl.SceneryDefinition;
import core.game.dialogue.DialogueAction;
import core.game.global.action.ClimbActionHandler;
import core.game.global.action.DoorActionHandler;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.OptionHandler;
import core.game.interaction.UseWithHandler;
import core.game.node.Node;
import core.game.node.entity.combat.ImpactHandler.HitsplatType;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.quest.Quest;
import core.game.node.item.Item;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.plugin.Plugin;
import core.tools.RandomFunction;
import core.game.node.scenery.Scenery;

import static core.api.ContentAPIKt.*;

/**
 * Handles the dwarf cannon quest interactions.
 * @author Vexia
 */
public class DwarfCannonPlugin extends OptionHandler {

	/**
	 * The lollk npc.
	 */
	private static NPC lollk;

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {  
		SceneryDefinition.forId(3).getHandlers().put("option:open", this);
		SceneryDefinition.forId(5).getHandlers().put("option:inspect", this);
		SceneryDefinition.forId(2).getHandlers().put("option:enter", this);
		SceneryDefinition.forId(11).getHandlers().put("option:climb-up", this);
		SceneryDefinition.forId(13).getHandlers().put("option:climb-over", this);
		SceneryDefinition.forId(15601).getHandlers().put("option:inspect", this);
		for (int i = 15; i < 21; i++) {
			SceneryDefinition.forId(i).getHandlers().put("option:inspect", this);
		}
		SceneryDefinition.forId(15596).getHandlers().put("option:take", this);
		SceneryDefinition.forId(1).getHandlers().put("option:search", this);
		UseWithHandler.addHandler(5, UseWithHandler.OBJECT_TYPE, new UseWithHandler(1) {

			@Override
			public Plugin<Object> newInstance(Object arg) throws Throwable {
				return this;
			}

			@Override
			public boolean handle(NodeUsageEvent event) {
				final Player player = event.getPlayer();
				final Quest quest = player.getQuestRepository().getQuest(Quests.DWARF_CANNON);
				if (quest.getStage(player) > 50) {
					player.getDialogueInterpreter().sendDialogues(player, null, "This should work nicely now that I've fixed it.");
					return true;
				}
				//setVarp(player, 1, 2041, true);
                                setVarp(player, 0, 8, true);
				player.getQuestRepository().getQuest(Quests.DWARF_CANNON).setStage(player, 60);
				player.sendMessage("Well done! You've fixed the cannon! Better go and tell Captain Lawgof.");
				return true;
			}

		});
		return this;
	}

	@Override
	public boolean handle(final Player player, final Node node, String option) {
		final Quest quest = player.getQuestRepository().getQuest(Quests.DWARF_CANNON);
		switch (node.getId()) {
		case 3:
			if (!node.getLocation().equals(new Location(3015, 3453, 0))) {
				final Scenery object = node.asScenery();
				return handleAutowalkDoor(player, object);
			}
			if (quest.getStage(player) < 70) {
				player.sendMessage("The door is locked.");
				break;
			}
			final Scenery object = node.asScenery();
			return handleAutowalkDoor(player, object);
		case 5:
			if (quest.getStage(player) == 50) {
				player.getDialogueInterpreter().sendDialogues(player, null, "I guess I'd better fix it with the toolkit I was given.");
				break;
			} else if (quest.getStage(player) > 50) {
				player.getDialogueInterpreter().sendDialogues(player, null, "This should work nicely now that I've fixed it.");
				break;
			}
			player.getDialogueInterpreter().sendDialogue("The Black Guard sent Lawgof this cannon to help defend the mines", "against the goblins.");
			break;
		case 2:
			player.animate(Animation.create(845));
			player.teleport(new Location(2619, 9797, 0), 2);
			break;
		case 11:
			if (node.getLocation().equals(new Location(2570, 3443, 1))
					&& quest.getStage(player) == 20
					&& !player.hasItem(DwarfCannon.DWARF_REMAINS)) {
				setVarp(player, 0, 3, true);
			}
			return ClimbActionHandler.climbLadder(player, node.asScenery(), option);
		case 13:
			ClimbActionHandler.climb(player, new Animation(828), new Location(2623, 3391, 0));
			break;
		case 15601:
			if (node.getId() != node.asScenery().getWrapper().getId()) {
				player.getDialogueInterpreter().sendDialogues(player, null, "I think I've already fixed this one.");
			}
			return true;
		case 15:
		case 16:
		case 17:
		case 18:
		case 19:
		case 20:
                        int index = 15 - node.getId();
			final int shift = 10 - (20 - node.getId());
			player.faceLocation(node.getLocation());
			player.getDialogueInterpreter().sendDialogue("The railing is broken and needs to be replaced.");
			player.getDialogueInterpreter().addAction(new DialogueAction() {
				@Override
				public void handle(final Player player, int buttonId) {
					if (quest.getStage(player) < 10) {
						return;
					}
					if (!player.getInventory().contains(14, 1)) {
						player.getDialogueInterpreter().sendDialogues(player, null, "I'm not going to be able to fix this without a new", "railing. Lawgof should have some spare ones.");
						return;
					}
					player.sendMessage("You attempt to replace the broken railing...");
					if (!player.getInventory().contains(2347, 1)) {
						player.sendMessage("You will need a hammer to fix the railings.");
						return;
					}
					player.animate(Animation.create(4190));
					player.getPulseManager().run(new Pulse(1, player) {
						int count;
						boolean failed = RandomFunction.random(5) == 2;

						@Override
						public boolean pulse() {
							switch (++count) {
							case 1:
								if (RandomFunction.random(3) == 1) {
									player.sendChat("Urrghh!");
								}
								break;
							case 3:
								if (failed) {
									player.sendChat("Ow!");
									player.getImpactHandler().manualHit(player, 2, HitsplatType.NORMAL);
								}
								break;
							case 5:
								if (failed) {
									player.sendMessage("You accidentally crush your hand in the railing.");
									return true;
								}
								player.getInventory().remove(new Item(14));
								player.sendMessage("The railing is now fixed.");
                                                                setVarbit(player, ((Scenery) node).getDefinition().getVarbitID(), 1, true);
								if (DwarfCannon.allRailsFixed(player)) {
									player.getDialogueInterpreter().sendDialogues(player, null, "I've fixed all these railings now.");
								}
								return true;
							}
							return false;
						}

					});
				}
			});
			break;
		case 15596:
			if (player.hasItem(DwarfCannon.DWARF_REMAINS)) {
				player.getDialogueInterpreter().sendDialogues(player, null, "What? Carrying one set of Dwarf remains is enough...");
				return true;
			}
			player.getDialogueInterpreter().sendDialogues(player, null, "I had better take these remains.");
			player.getDialogueInterpreter().addAction(new DialogueAction() {

				@Override
				public void handle(Player player, int buttonId) {
					if (!player.getInventory().hasSpaceFor(DwarfCannon.DWARF_REMAINS)) {
						return;
					}
                                        setVarp(player, 0, 4, true);
					player.getInventory().add(DwarfCannon.DWARF_REMAINS);
				}

			});
			break;
		case 1:
			if (quest.getStage(player) != 30 || isSpawned()) {
				player.sendMessage("You search the crate but find nothing.");
				return true;
			}
			quest.setStage(player, 40);
                        setVarp(player, 0, 6, true);
			spawnLollk(player);
			break;
		}
		return true;
	}


	/**
	 * Spawns the lollk npc.
	 * @param player the player.
	 */
	private void spawnLollk(Player player) {
		player.sendMessages("You search the crate...", "Inside you see a dwarf child, tied up!", "You untie the child.");
		lollk.setInvisible(false);
		lollk.sendChat("Hooray!");
		GameWorld.getPulser().submit(new Pulse(platform.scaling.Scaling.waits(150), lollk) { // academy: a wait for a person (wait_scale)

			@Override
			public boolean pulse() {
				lollk.setInvisible(true);
				return true;
			}

		});
	}

	/**
	 * Checks if lollk is spawned.
	 * @return {@code True} if so.
	 */
	private boolean isSpawned() {
		if (lollk == null) {
			lollk = NPC.create(207, new Location(2571, 9851, 0));
			lollk.init();
			lollk.setInvisible(true);
			lollk.setWalks(false);
		}
		return !lollk.isInvisible();
	}

	@Override
	public Location getDestination(Node node, Node n) {
		if (n.getId() == 3) {
			return DoorActionHandler.getDestination(node.asPlayer(), n.asScenery());
		} else if (n.getId() == 15601) {
			if (n.getLocation().equals(new Location(2565, 3456, 0))) {
				return new Location(2566, 3456, 0);
			}
		}
		return null;
	}
}
