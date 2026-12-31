package content.quest.anma;

import java.util.HashMap;
import java.util.Map;

import core.cache.def.impl.ItemDefinition;
import core.cache.def.impl.NPCDefinition;
import core.cache.def.impl.SceneryDefinition;
import core.game.component.Component;
import core.game.component.ComponentDefinition;
import core.game.component.ComponentPlugin;
import core.plugin.Initializable;
import core.game.node.entity.skill.Skills;
import content.data.skill.SkillingTool;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.OptionHandler;
import core.game.interaction.UseWithHandler;
import core.game.node.Node;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.quest.Quest;
import core.game.node.item.Item;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Direction;
import core.game.world.map.Location;
import core.game.world.map.zone.MapZone;
import core.game.world.map.zone.ZoneBorders;
import core.game.world.map.zone.ZoneBuilder;
import core.game.world.update.flag.context.Animation;
import core.plugin.Plugin;
import core.plugin.ClassScanner;
import core.tools.RandomFunction;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.*;
import content.data.Quests;

/**
 * Handles the animal magnetism plugin.
 * @author Vexia
 */
@Initializable
public final class AnimalMagnetismPlugin extends OptionHandler {

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		ItemDefinition.forId(688).getHandlers().put("option:polish", this);
		ItemDefinition.forId(4251).getHandlers().put("option:empty", this);
		ItemDefinition.forId(4251).getHandlers().put("option:drop", this);
		ItemDefinition.forId(4252).getHandlers().put("option:drop", this);
		NPCDefinition.forId(5198).getHandlers().put("option:trade", this);
		// academy: the memorial's Push (5167) is Creature of Fenkenstrain's listener alone, which covers both memorials and the
		// finished quest; this one collided with it
		AnimalMagnetism.RESEARCH_NOTES.getDefinition().getHandlers().put("option:translate", this);
		ItemDefinition.forId(AnimalMagnetism.CRONE_AMULET.getId()).getHandlers().put("option:wear", this);
		ItemDefinition.forId(AnimalMagnetism.CRONE_AMULET.getId()).getHandlers().put("option:equip", this);
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		switch (node.getId()) {
		case 5167:
			if (!hasRequirement(player, Quests.CREATURE_OF_FENKENSTRAIN)) {
				break;
			}
			player.teleport(new Location(3577, 9927));
			break;
		case 5198:
		case 5199:
			if (player.getQuestRepository().getQuest(Quests.ANIMAL_MAGNETISM).getStage(player) == 0) {
				player.getDialogueInterpreter().sendDialogues((NPC) node, null, "Hello there, I'm busy with my research. Come back in a", "bit, could you?");
				break;
			}
			node.asNpc().openShop(player);
			break;
		case 10500:
			player.getPacketDispatch().sendMessage("Perhaps you should wait a few hundred years or so?");
			break;
		case 10492:
			open(player);
			break;
		case 688:
			player.lock(1);
			if (player.getSkills().getLevel(Skills.CRAFTING) < 3) {
				player.getPacketDispatch().sendMessage("You need a Crafting level of at least 3 in order to do that.");
				return true;
			}
			player.getSkills().addExperience(Skills.CRAFTING, 5, true);
			player.getInventory().replace(AnimalMagnetism.POLISHED_BUTTONS, ((Item) node).getSlot());
			playAudio(player, Sounds.ANMA_POLISH_BUTTONS_3281);
			break;
		}
		return true;
	}
	
	/**
	 * Clears the note cache.
	 * @param player the player.
	 */
	private void clearCache(Player player) {
		player.removeAttribute("note-cache");
		player.removeAttribute("note-disabled");
	}
	
	/**
	 * Opens the interface.
	 * @param player the player.
	 */
	public void open(Player player) {
		clearCache(player);
		player.getInterfaceManager().open(new Component(480));
		player.getPacketDispatch().sendMessage("You fiddle with the notes.");
	}

	/**
	 * Handles the hammering of a magnet.
	 * @author Vexia
	 */
	public static final class HammerMagnetPlugin extends UseWithHandler {

		/**
		 * The animation used when hammering a magnet.
		 */
		private static final Animation ANIMATION = new Animation(5365);

		/**
		 * Constructs a new {@code HammerMagnetPlugin} {@code Object}.
		 */
		public HammerMagnetPlugin() {
			super(2347);
		}

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			ZoneBuilder.configure(new MapZone("rimmington mine", true) {
				@Override
				public void configure() {
					register(new ZoneBorders(2970, 3230, 2984, 3249));
				}
			});
			addHandler(AnimalMagnetism.SELECTED_IRON.getId(), ITEM_TYPE, this);
			return this;
		}

		@Override
		public boolean handle(final NodeUsageEvent event) {
			final Player player = event.getPlayer();
			player.animate(ANIMATION);
			playAudio(player, Sounds.ANMA_HAMMER_IRON_3280);
			player.lock(ANIMATION.getDefinition().getDurationTicks());
			GameWorld.getPulser().submit(new Pulse(ANIMATION.getDefinition().getDurationTicks(), player) {
				@Override
				public boolean pulse() {
					if (!player.getZoneMonitor().isInZone("rimmington mine")) {
						player.getPacketDispatch().sendMessage("You aren't in the right area for this to work.");
					} else {
						if (player.getDirection() != Direction.NORTH) {
							player.getPacketDispatch().sendMessage("You think that facing North might work better.");
						} else {
							player.getInventory().replace(AnimalMagnetism.BAR_MAGNET, event.getUsedItem().getSlot());
							playAudio(player, Sounds.ANMA_MAGNET_3282);
							player.getPacketDispatch().sendMessage("You hammer the iron bar and create a magnet.");
						}
					}
					return true;
				}
			});
			return true;
		}

	}

	/**
	 * Handles the axe on a undead tree.
	 * @author Vexia
	 */
	public static final class UndeadTreePlugin extends UseWithHandler {

		/**
		 * The axe ids.
		 */
		private final int[] IDS = new int[] { 1355, 1357, 1359, 6739 };

		/**
		 * The blessed axe's own swings (human_woodcutting_blessed_axe and its miss): 5366 to 5369 are the axes that bounce off.
		 */
		private static final Animation BLESSED_AXE_CHOP = new Animation(5383, Priority.HIGH), BLESSED_AXE_MISS = new Animation(5384, Priority.HIGH);

		/**
		 * How long the blessed axe chops: three whole swings of its looping animation.
		 */
		private static final int CHOP_TICKS = 4;

		/**
		 * An axe swung at an undead tree and bouncing off it, with its sound on the swing's own tick.
		 */
		private static void bounce(final Player player, final Animation animation) {
			GameWorld.getPulser().submit(new Pulse(2, player) {
				@Override
				public boolean pulse() {
					player.animate(animation);
					playAudio(player, Sounds.ANMA_AXE_BOUNCE_3274);
					return true;
				}
			});
		}

		/**
		 * Constructs a new {@code UndeadTreePlugin} {@code Object}.
		 */
		public UndeadTreePlugin() {
			super(1355, 1357, 1359, 6739);
		}

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			ClassScanner.definePlugin(new OptionHandler() {
				@Override
				public Plugin<Object> newInstance(Object arg) throws Throwable {
					NPCDefinition.forId(5208).getHandlers().put("option:chop", this);
					return this;
				}

				@Override
				public boolean handle(Player player, Node node, String option) {
					final Quest quest = player.getQuestRepository().getQuest(Quests.ANIMAL_MAGNETISM);
					if (quest.getStage(player) <= 28) {
						SkillingTool tool = SkillingTool.getHatchet(player);
						if (tool == null || tool.ordinal() < 4) {
							player.getPacketDispatch().sendMessage("You don't have the required axe in order to do that.");
							return true;
						}
						final Animation animation = getAnimation(tool.getId());
						bounce(player, animation);
						if (quest.getStage(player) == 28) {
							quest.setStage(player, 29);
						}
						player.sendMessage("The axe bounces off the undead wood." + (quest.getStage(player) == 28 || quest.getStage(player) == 29 ? " I should report this to Ava." : ""));
						return true;
					}
					if (player.getInventory().freeSlots() < 1) {
						player.sendMessage("Your inventory is full right now.");
						return true;
					}
					if (!player.getInventory().containsItem(AnimalMagnetism.BLESSED_AXE) && !player.getEquipment().containsItem(AnimalMagnetism.BLESSED_AXE)) {
						player.getPacketDispatch().sendMessage("You need a blessed axe in order to do that.");
						return true;
					}
					final boolean missed = RandomFunction.random(10) < 3;
					final Animation animation = missed ? BLESSED_AXE_MISS : BLESSED_AXE_CHOP; // the chop makes its own sound
					player.lock(2 + (missed ? animation.getDefinition().getDurationTicks() : CHOP_TICKS));
					if (missed) {
						player.sendMessage("You almost remove a suitable twig, but you don't quite manage it.");
					} else {
						player.getInventory().add(AnimalMagnetism.UNDEAD_TWIGS);
						player.sendMessage("You cut some undead twigs.");
					}
					player.animate(animation, 2);
					if (!missed) {
						player.animate(new Animation(-1, Priority.HIGH), 2 + CHOP_TICKS); // it would go on for a fourth swing
					}
					return true;
				}

			});
			addHandler(5208, NPC_TYPE, this);
			addHandler(152, NPC_TYPE, this);
			return this;
		}

		@Override
		public boolean handle(NodeUsageEvent event) {
			final Player player = event.getPlayer();
			final Animation animation = getAnimation(event.getUsedItem().getId());
			final Quest quest = player.getQuestRepository().getQuest(Quests.ANIMAL_MAGNETISM);
			bounce(player, animation);
			if (quest.getStage(player) == 28) {
				quest.setStage(player, 29);
			}
			player.sendMessage("The axe bounces off the undead wood." + (quest.getStage(player) == 28 || quest.getStage(player) == 29 ? " I should report this to Ava." : ""));
			return true;
		}

		/**
		 * Gets the animation id.
		 * @param itemId the item id.
		 * @return {@code Animation} the animation.
		 */
		public Animation getAnimation(int itemId) {
			for (int i = 0; i < IDS.length; i++) {
				if (IDS[i] == itemId) {
					return new Animation(5366 + i, Priority.HIGH);
				}
			}
			return null;
		}
	}

	/**
	 * Handles the research note handler.
	 * @author Vexia
	 * @version 1.0
	 */
	public static final class ResearchNoteHandler extends ComponentPlugin {

		/**
		 * The layer of the notes each of the nine lights shows while it is green, from the left (480's anma_complete_a to c for
		 * the second, fifth and ninth, anma_random_1 to 6 for the others).
		 */
		private static final int[] NOTES = { 6, 3, 7, 8, 4, 9, 10, 11, 5 };

		/**
		 * The first light's components, each followed by the other eight lights': the layers of the green and of the red
		 * light, one of which shows, and in them the buttons to click, the red one's (Select) before the green one's (De-select).
		 */
		private static final int GREEN_LAYER = 12, RED_LAYER = 21, FIRST_BUTTON = 39;

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			ComponentDefinition.forId(480).setPlugin(this);
			return this;
		}

		@Override
		public boolean handle(Player player, Component component, int opcode, int button, int slot, int itemId) {
			final int light = (button - FIRST_BUTTON) / 2;
			if (button < FIRST_BUTTON || light >= NOTES.length || player.getAttribute("note-disabled", false)) {
				return true;
			}
			final boolean green = (button - FIRST_BUTTON) % 2 == 0; // the red light clicked turns green
			final Quest quest = player.getQuestRepository().getQuest(Quests.ANIMAL_MAGNETISM);
			playAudio(player, Sounds.ANMA_INTERFACE_BUTTON_3279);
			player.getPacketDispatch().sendInterfaceConfig(480, GREEN_LAYER + light, !green);
			player.getPacketDispatch().sendInterfaceConfig(480, RED_LAYER + light, green);
			player.getPacketDispatch().sendInterfaceConfig(480, NOTES[light], !green);
			if (quest.getStage(player) == 33) {
				setNoteCache(player, light, green);
				if (isTranslated(player)) {
					if (player.getInventory().remove(AnimalMagnetism.RESEARCH_NOTES)) {
						player.setAttribute("note-disabled", true);
						player.getInventory().add(AnimalMagnetism.TRANSLATED_NOTES);
						playAudio(player, Sounds.ANMA_PUZZLE_COMPLETE_3283);
						player.getPacketDispatch().sendMessage("It suddenly all makes sense.");
					}
				}
			}
			return true;
		}

		/**
		 * Sets the note in the cache.
		 * @param player the player.
		 * @param index the index.
		 * @param toggled if toggled.
		 */
		private void setNoteCache(Player player, int index, boolean toggled) {
			Map<Integer, Boolean> cache = getNoteCache(player);
			cache.put(index, toggled);
			player.setAttribute("note-cache", cache);
		}

		/**
		 * Checks if the notes are translated.
		 * @param player the player.
		 * @return {@code True} if so.
		 */
		private boolean isTranslated(Player player) {
			Map<Integer, Boolean> cache = getNoteCache(player);
			int[] correct = new int[] { 0, 2, 3, 5, 6, 7 };
			int[] wrong = new int[] { 1, 4, 8 };
			for (int i : correct) {
				if (cache.get(i).booleanValue()) {
					return false;
				}
			}
			for (int i : wrong) {
				if (!cache.get(i).booleanValue()) {
					return false;
				}
			}
			return true;
		}

		/**
		 * Gets the note cache.
		 * @param player the player.
		 * @return the cache of toggled buttons.
		 */
		private Map<Integer, Boolean> getNoteCache(Player player) {
			Map<Integer, Boolean> cache = player.getAttribute("note-cache", null);
			if (cache == null) {
				cache = new HashMap<Integer, Boolean>();
				for (int i = 0; i < NOTES.length; i++) {
					cache.put(i, true);
				}
			}
			return cache;
		}

	}

	/**
	 * Handles the creating of a container.
	 * @author Vexia
	 */
	public static final class ContainerHandler extends UseWithHandler {

		/**
		 * Constructs a new {@code ContainerHandler} {@code Object}.
		 */
		public ContainerHandler() {
			super(10496, 1743);
		}

		@Override
		public Plugin<Object> newInstance(Object arg) throws Throwable {
			addHandler(AnimalMagnetism.PATTERN.getId(), ITEM_TYPE, this);
			return this;
		}

		@Override
		public boolean handle(NodeUsageEvent event) {
			final Player player = event.getPlayer();
			if (!player.getInventory().containsItem(AnimalMagnetism.HARD_LEATHER)) {
				player.sendMessage("You need hard leather as well as these 2 items.");
				return true;
			}
			if (!player.getInventory().containsItem(AnimalMagnetism.POLISHED_BUTTONS)) {
				player.sendMessage("You need polished buttons as well as these 2 items.");
				return true;
			}
			if (player.getInventory().remove(AnimalMagnetism.HARD_LEATHER, AnimalMagnetism.POLISHED_BUTTONS, AnimalMagnetism.PATTERN)) {
				player.getInventory().add(AnimalMagnetism.CONTAINER);
				playAudio(player, Sounds.ANMA_CRAFT_CONTAINER_3278);
			}
			return true;
		}

	}

	@Override
	public boolean isWalk(Player player, Node node) {
		return !(node instanceof Item);
	}

	@Override
	public boolean isWalk() {
		return false;
	}
}
