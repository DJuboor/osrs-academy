package content.minigame.pestcontrol;

import core.cache.def.impl.ItemDefinition;
import core.game.component.Component;
import core.game.component.ComponentDefinition;
import core.game.component.ComponentPlugin;
import core.game.node.entity.skill.Skills;
import content.skill.herblore.Herbs;
import core.game.node.entity.player.Player;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import core.plugin.Plugin;
import core.tools.RandomFunction;
import org.rs09.consts.Items;

import static core.api.ContentAPIKt.getStatLevel;

/**
 * Represents the pest control reward interface.
 * @author 'Vexia
 */
public final class PCRewardInterface extends ComponentPlugin {

	/**
	 * Represents the red colour.
	 */
	public static final String RED = "<col=FF0000>";

	/**
	 * Represents the green colour.
	 */
	public static final String GREEN = "<col=04B404>";

	/**
	 * Represents the white colour.
	 */
	public static final String WHITE = "<col=FFFFFF>";

	/**
	 * academy: Korasi's sword's row (the cache tool's VoidRewards.kt), hidden until {@link KorasiReward} sells it: the line over it, its picture, name and price.
	 */
	private static final int[] KORASI_ROW = { 121, 122, 123, 124, 125 };
	private static final int KORASI_PICTURE = 123, KORASI_PRICE = 125, KORASI_ZOOM = 230;

	/**
	 * Represents the skill headers ordered by skill index.
	 */
	public static final int[] SKILL_HEADER = new int[] { 10, 12, 11, 15, 13, 16, 14 };

	/**
	 * Represents the skill array of exp rewards.
	 */
	public static final int[] SKILL_ARRAY = new int[] { Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE,  Skills.RANGE, Skills.MAGIC, Skills.HITPOINTS, Skills.PRAYER };

	/**
	 * Represents the skill options array.
	 */
	public static final int[] SKILL_POINTS = new int[] { 1, 10, 100 };

	/**
	 * Represents the charm points.
	 */
	public static final int[] CHARM_POINTS = new int[] { 2, 28, 56 };

	/**
	 * Represents the amount of charms to get the from the points.
	 */
	public static final int[] CHARM_AMOUNTS = new int[] { 1, 14, 28 };

	/**
	 * The least and most of each herb in a herb pack, in the pack's order.
	 */
	private static final int[][] HERB_AMOUNTS = { { 2, 4 }, { 2, 3 }, { 1, 4 }, { 2, 4 }, { 1, 4 }, { 1, 5 } };

	/**
	 * What each of a seed pack's three rolls draws from, as seed, amount, weight: OSRS's table without its later seeds (snape
	 * grass, celastrus and redwood). A plain roll, not a drop table's: the preset's drop dials are for what monsters drop.
	 */
	private static final int[][] SEEDS = {
		{ Items.POTATO_SEED_5318, 14, 200 },
		{ Items.SWEETCORN_SEED_5320, 3, 120 },
		{ Items.TOMATO_SEED_5322, 6, 110 },
		{ Items.LIMPWURT_SEED_5100, 2, 100 },
		{ Items.ONION_SEED_5319, 11, 100 },
		{ Items.CABBAGE_SEED_5324, 9, 100 },
		{ Items.WATERMELON_SEED_5321, 2, 90 },
		{ Items.STRAWBERRY_SEED_5323, 2, 90 },
		{ Items.ACORN_5312, 1, 30 },
		{ Items.WILLOW_SEED_5313, 1, 20 },
		{ Items.RANARR_SEED_5295, 1, 20 },
		{ Items.MAPLE_SEED_5314, 1, 10 },
		{ Items.YEW_SEED_5315, 1, 8 },
		{ Items.MAGIC_SEED_5316, 1, 1 },
		{ Items.SPIRIT_SEED_5317, 1, 1 },
	};

	/**
	 * Rolls a seed pack's seeds once.
	 * @return the seeds.
	 */
	private static Item rollSeeds() {
		int total = 0;
		for (int[] seed : SEEDS) {
			total += seed[2];
		}
		int roll = RandomFunction.random(total);
		for (int[] seed : SEEDS) {
			if ((roll -= seed[2]) < 0) {
				return new Item(seed[0], seed[1]);
			}
		}
		throw new IllegalStateException();
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		ComponentDefinition.forId(267).setPlugin(this);
		return this;
	}

	@Override
	public boolean handle(Player player, Component component, int opcode, int button, int slot, int itemId) {
		switch (button) {
		case 96:
			confirm(player);
			return true;
		default:
			if (button >= 34 && button <= 86 || button == KORASI_PRICE && KorasiReward.sold()) {
				if (button != KORASI_PRICE && player.getSavedData().getActivityData().getPestPoints() == 0) {
					player.getPacketDispatch().sendMessage("You don't have enough points.");
					return true;
				}
				select(player, button);
			}
			break;
		}
		return true;
	}

	/**
	 * Method used to open the pest control reward interface.
	 * @param player the player.
	 */
	public static void open(final Player player) {
		player.removeAttribute("pc-reward");
		sendString(player, "Points: " + player.getSavedData().getActivityData().getPestPoints(), 105);
		clear(player);
		player.getInterfaceManager().open(new Component(267));
		if (KorasiReward.sold()) {
			for (int child : KORASI_ROW) {
				player.getPacketDispatch().sendInterfaceConfig(267, child, false);
			}
			player.getPacketDispatch().sendItemZoomOnInterface(content.item.KorasiSword.ID, KORASI_ZOOM, 267, KORASI_PICTURE);
		}
	}

	/**
	 * Method used to send the skill headers.
	 * @param player the player.
	 */
	private static final void sendSkills(final Player player) {
		for (int skill : SKILL_ARRAY) {
			sendString(player, getSkillCondition(player, skill), getSkillChild(skill));
		}
	}

	/**
	 * Method used to send a string onto this interface.
	 * @param player the player instance.
	 * @param string the string to send.
	 * @param child the child to send it on.
	 */
	private static final void sendString(final Player player, String string, int child) {
		player.getPacketDispatch().sendString(string, 267, child);
	}

	/**
	 * Method used to select a reward.
	 * @param player the player.
	 * @param button the button.
	 */
	public void select(final Player player, final int button) {
		final Reward reward = Reward.forButton(button);
		final int option = reward.getOption(button);
		if (!reward.checkRequirements(player, option)) {
			return;
		}
		cacheReward(player, reward, option);
	}

	/**
	 * Method used to selected the current reward.
	 * @param player the player.
	 */
	public boolean deselect(final Player player) {
		return deselect(player, getReward(player));
	}

	/**
	 * Method used to deselect the reward.
	 * @param player the player.
	 * @param reward the reward.
	 */
	public boolean deselect(final Player player, final Reward reward) {
		if (reward == null) {
			return false;
		}
		clear(player);
		reward.deselect(player, getCachedOption(player));
		return true;
	}

	/**
	 * Method used to cache the reward.
	 * @param player
	 */
	public final void cacheReward(final Player player, final Reward reward, final int option) {
		deselect(player);// delect any previous ones.
		reward.select(player, option);
		sendString(player, "<col=F7DF22>Confirm:", 106);
		sendString(player, reward.getName(), 104);
		player.setAttribute("pc-reward", reward);
		player.setAttribute("pc-reward:option", option);
	}

	/**
	 * Method used to clear the interface with new data.
	 * @param player the player.
	 */
	public final static void clear(final Player player) {
		sendSkills(player);
		for (Reward reward : Reward.values()) {
			if (reward.isSkillReward()) {
				continue;
			}
			if (reward == Reward.KORASIS_SWORD) {
				if (KorasiReward.sold()) {
					boolean needsPoints = !KorasiReward.bought(player) && player.getSavedData().getActivityData().getPestPoints() < reward.getPoints();
					sendString(player, KorasiReward.has(player) ? GREEN + reward.getName() + " (yours)" : needsPoints ? RED + "You need " + reward.getPoints() + " points." : GREEN + reward.getName(), reward.getHeader());
					sendString(player, "(" + KorasiReward.price(player) + ")", KORASI_PRICE);
				}
				continue;
			}
			if (reward.charm) {
				sendString(player, (player.getSavedData().getActivityData().getPestPoints() < 2 ? RED + "You need 2 points." : GREEN + reward.getName()), reward.getHeader());
				continue;
			}
			sendString(player, (player.getSavedData().getActivityData().getPestPoints() < reward.getPoints() ? player.getSavedData().getActivityData().getPestPoints() < 1 ? RED + ("You need at least 1 point.") : RED + ("You need " + reward.getPoints() + " points.") : (GREEN + reward.getName())), reward.getHeader());
		}
	}

	/**
	 * Method used to calculate the experience the player can receive in this skill.
	 * @param player the player.
	 * @return the experience as an integer.
	 */
	public static int calculateExperience(final Player player, final int skillId, final int points) {
		int level = getStatLevel(player, skillId);
		int N = 0;
		switch (skillId) {
			case Skills.PRAYER:
				N = 18;
				break;
			case Skills.MAGIC:
			case Skills.RANGE:
				N = 32;
				break;
			case Skills.ATTACK:
			case Skills.STRENGTH:
			case Skills.DEFENCE:
			case Skills.HITPOINTS:
				N = 35;
				break;
		}
		int xpPerPoint = (int) ((double) (level * level) / 600) * N;
		double bonus = 1.0;
		if (points >= 100) {
			bonus = 1.1;
		} else if (points >= 10) {
			bonus = 1.01;
		}
		return (int) (points * xpPerPoint * bonus);
	}

	/**
	 * Method used to get the skill condition string to send.
	 * @param player the player.
	 * @param skillId the skillId.
	 * @return the string to send.
	 */
	public static String getSkillCondition(final Player player, final int skillId) {
		if (player.getSkills().getStaticLevel(skillId) < 25) {
			return RED + "Must reach level 25 first.";
		}
		return GREEN + getSkillXp(player, skillId);
	}

	/**
	 * Method used to get the skill experience string.
	 * @param player the player.
	 * @param skillId the skill id.
	 * @return the string.
	 */
	public static String getSkillXp(final Player player, int skillId) {
		return Skills.SKILL_NAME[skillId] + " - " + calculateExperience(player, skillId, 1) + " xp";
	}

	/**
	 * Method used to get the skill header by the index.
	 * @param skill the skill index.
	 * @return the skill child id.
	 */
	public static int getSkillChild(final int skill) {
		return SKILL_HEADER[skill];
	}

	/**
	 * Method used to get the current reward.
	 * @param player the player.
	 * @return the reward.
	 */
	public static Reward getReward(final Player player) {
		return player.getAttribute("pc-reward", null);
	}

	/**
	 * Method used to check if the player has a reward set.
	 * @param player the player.
	 * @return the reward.
	 */
	public static boolean hasReward(final Player player) {
		return getReward(player) != null;
	}

	/**
	 * Method used to get the pest control reward option index.
	 * @param player the player.
	 * @return the option index.
	 */
	public static int getCachedOption(final Player player) {
		return player.getAttribute("pc-reward:option", 0);
	}

	/**
	 * Method used to confirm the reward.
	 * @param player the player.
	 */
	public void confirm(final Player player) {
		if (!hasReward(player)) {
			player.getPacketDispatch().sendMessage("Please choose a reward.");
			return;
		}
		final Reward reward = getReward(player);
		if (reward == Reward.KORASIS_SWORD) {
			player.getInterfaceManager().close();
			if (KorasiReward.buy(player)) {
				player.getDialogueInterpreter().sendDialogue("The Void Knight has given you Korasi's sword.", "<col=571D07>Remaining Void Knight Commendation Points: " + player.getSavedData().getActivityData().getPestPoints());
			}
			return;
		}
		if ((reward.charm || !reward.isSkillReward()) && player.getInventory().freeSlots() == 0) {
			player.getPacketDispatch().sendMessage("You don't have enough inventory space.");
			return;
		}
		final int option = getCachedOption(player);
		final int points = reward.getPoints(option);
		String message;
		player.getInterfaceManager().close();
		if (player.getSavedData().getActivityData().getPestPoints() >= points) {
			if (!reward.isSkillReward() && !reward.checkItemRequirement(player, option)) { // academy: before the points go, not after
				return;
			}
			player.getSavedData().getActivityData().decreasePestPoints(points);
			if (reward.isSkillReward()) {
				int experience = calculateExperience(player, reward.getSkill(), points);
				player.getSkills().addExperienceAsListed(reward.getSkill(), experience); // academy: bought XP, as listed (x1; the points already come at the preset's rate)
				message = "The Void Knight has granted you " + experience + " " + reward.getName() + ".";
			} else {
				if (!reward.charm) {
					if (reward.getReward().length > 1) {
						Item[] pack = reward.constructPack();
						for (Item i : pack) {
							if (!player.getInventory().add(i)) {
								GroundItemManager.create(i, player);
							}
						}
					} else {
						content.system.CollectionLog.obtain(player, reward.getReward()[0].getId(), 1); // academy: the collection log's Pest Control
						if (!player.getInventory().add(reward.getReward()[0])) {
							GroundItemManager.create(reward.getReward()[0], player);
						}
					}
				} else {
					Item charm = new Item(reward.getReward()[0].getId());
					int amt = CHARM_AMOUNTS[option - 1];
					for (int i = 0; i < amt; i++) {
						if (!player.getInventory().add(charm)) {
							GroundItemManager.create(charm, player);
						}
					}
				}
				message = "The Void Knight has given you a " + reward.getName() + ".";
			}
			player.getDialogueInterpreter().sendDialogue(message, "<col=571D07>Remaining Void Knight Commendation Points: " + player.getSavedData().getActivityData().getPestPoints());
		}
	}

	/**
	 * Represents the rewards that are obtainable with this interface.
	 * @author 'Vexia
	 */
	public enum Reward {
		ATTACK(Skills.ATTACK, new int[] { 10, 34, 49, 56 }), STRENGTH(Skills.STRENGTH, new int[] { 11, 35, 50, 57 }), DEFENCE(Skills.DEFENCE, new int[] { 12, 36, 51, 58 }), RANGE(Skills.RANGE, new int[] { 13, 37, 52, 59 }), MAGIC(Skills.MAGIC, new int[] { 14, 38, 53, 60 }), HITPOINTS(Skills.HITPOINTS, new int[] { 15, 39, 54, 61 }), PRAYER(Skills.PRAYER, new int[] { 16, 40, 55, 62 }), HERB_PACK("Herb Pack", 30, new Item[] { Herbs.HARRALANDER.getHerb(), Herbs.RANARR.getHerb(), Herbs.TOADFLAX.getHerb(), Herbs.IRIT.getHerb(), Herbs.AVANTOE.getHerb(), Herbs.KWUARM.getHerb() }, new int[] { 32, 45 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				if (player.getSkills().getLevel(Skills.HERBLORE) < 25) {
					player.getPacketDispatch().sendMessage("You need level 25 herblore to purchase this pack.");
					return false;
				}
				return true;
			}
		},
		MINERAL_PACK("Mineral Pack", 15, new Item[] { new Item(453, 25), new Item(440, 18) }, new int[] { 47, 46 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				if (player.getSkills().getLevel(Skills.MINING) < 25) {
					player.getPacketDispatch().sendMessage("You need level 25 mining to purchase this pack.");
					return false;
				}
				return true;
			}
		},
		SEED_PACK("Seed Pack", 15, new Item[] { new Item(5320), new Item(5322), new Item(5100) }, new int[] { 33, 48 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				if (player.getSkills().getLevel(Skills.FARMING) < 25) {
					player.getPacketDispatch().sendMessage("You need level 25 farming to purchase this pack.");
					return false;
				}
				return true;
			}
		},
		VOID_MACE("Void Knight Mace", 250, new Item[] { new Item(8841) }, new int[] { 28, 41 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				return hasVoidSkills(player);
			}
		},
		VOID_TOP("Void Knight Top", 250, new Item[] { new Item(8839) }, new int[] { 29, 42 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				return hasVoidSkills(player);
			}
		},
		VOID_ROBES("Void Knight Robes", 250, new Item[] { new Item(8840) }, new int[] { 30, 43 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				return hasVoidSkills(player);
			}
		},
		VOID_GLOVES("Void Knight Gloves", 150, new Item[] { new Item(8842) }, new int[] { 31, 44 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				return hasVoidSkills(player);
			}
		},
		VOID_MAGE_HELM("Void Knight Mage Helm", 200, new Item[] { new Item(11663) }, new int[] { 63, 67 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				return hasVoidSkills(player);
			}
		},
		VOID_RANGER_HELM("Void Knight Ranger Helm", 200, new Item[] { new Item(11664) }, new int[] { 64, 68 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				return hasVoidSkills(player);
			}
		},
		VOID_MELEE_HELM("Void Knight Melee Helm", 200, new Item[] { new Item(11665) }, new int[] { 65, 69 }) {
			@Override
			public boolean checkItemRequirement(final Player player, final int option) {
				return hasVoidSkills(player);
			}
		},
		VOID_KNIGHT_SEAL("Void Knight Seal", 10, new Item[] { new Item(11666) }, new int[] { 66, 70 }), SPINNER_CHARM("Spinner Charm", new Item(12166), 71, 75, 76, 77), RAVAGER_CHARM("Ravager Charm", new Item(12164), 72, 81, 82, 83), TORCHER_CHARM("Torcher Charm", new Item(12167), 74, 78, 79, 80), SHIFTER_CHAR("Shifter Charm", new Item(12165), 73, 84, 85, 86),
		KORASIS_SWORD("Korasi's Sword", KorasiReward.POINTS, new Item[] { new Item(content.item.KorasiSword.ID) }, new int[] { 124, KORASI_PRICE }) { // academy: KorasiReward
			@Override
			public boolean checkRequirements(final Player player, final int option) {
				final String refusal = KorasiReward.refusal(player);
				if (refusal != null) {
					player.getPacketDispatch().sendMessage(refusal);
				}
				return refusal == null;
			}
		};

		/**
		 * Represents the void required skills.
		 */
		private final int[] VOID_SKILLS = new int[] { Skills.HITPOINTS, Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.RANGE, Skills.MAGIC, Skills.PRAYER };

		/**
		 * Represents the childs(header, pts).
		 */
		private final int[] childs;

		/**
		 * Represents the skill id.
		 */
		private int skill;

		/**
		 * Represents the reward items.
		 */
		private Item[] reward;

		/**
		 * Represents the reward name.
		 */
		private String name;

		/**
		 * Represents the points required for this reward.
		 */
		private int points;

		/**
		 * Represents if the reward is a charm.
		 */
		private boolean charm = false;

		/**
		 * Constructs a new {@code PCRewardInterface} {@code Object}.
		 * @param childs the childs.
         */
		Reward(final int[] childs) {
			this.childs = childs;
		}

		/**
		 * Constructs a new {@code PCRewardInterface} {@code Object}.
		 * @param skill the skill.
		 * @param childs the childs.
		 */
		Reward(int skill, final int[] childs) {
			this.skill = skill;
			this.childs = childs;
		}

		/**
		 * Constructs a new {@code PCRewardInterfacce} {@code Object}.
		 * @param name the name.
		 * @param points the points.
		 * @param childs the childs.
		 */
		Reward(String name, int points, final Item[] reward, final int[] childs) {
			this.name = name;
			this.points = points;
			this.reward = reward;
			this.childs = childs;
		}

		/**
		 * Constructs a new {@code PCRewardInterface} {@code Object}.
		 * @param name the name.
		 * @param charm the charm.
		 * @param childs the child.
		 */
		Reward(final String name, final Item charm, final int... childs) {
			this.name = name;
			this.charm = true;
			this.reward = new Item[] { charm };
			this.childs = childs;
		}

		/**
		 * Method used to check the requirements of a reward.
		 * @param player the player.
		 * @param option the option.
		 * @return <code>True</code> if so.
		 */
		public boolean checkRequirements(final Player player, final int option) {
			if (player.getSavedData().getActivityData().getPestPoints() < getPoints(option)) {
				player.getPacketDispatch().sendMessage("You don't have enough points.");
				return false;
			}
			return isSkillReward() ? checkSkillRequirement(player, option) : checkItemRequirement(player, option);
		}

		/**
		 * Method used to select a reward.
		 * @param player the player.
		 * @param option the option.
		 */
		public void select(final Player player, final int option) {
			if (isSkillReward()) {
				skillSelect(player, option);
			} else {
				itemSelect(player, option);
			}
		}

		/**
		 * Method used to delect a reward.
		 * @param player the player.
		 * @param option the option.
		 */
		public void deselect(final Player player, final int option) {
			if (isSkillReward()) {
				skillDeselect(player, option);
			} else {
				itemDeselect(player, option);
			}
		}

		/**
		 * Method used to select a skill.
		 * @param player the player.
		 * @param option the option index.
		 */
		public final void skillSelect(final Player player, final int option) {
			sendString(player, WHITE + getSkillXp(player, skill), getHeader());
			sendString(player, WHITE + getOptionString(option), getChilds()[option]);
		}

		/**
		 * Method used to handle the item select.
		 * @param player the player.
		 * @param option the option.
		 */
		public final void itemSelect(final Player player, final int option) {
			sendString(player, WHITE + getName(), getHeader());
			if (charm) {
				sendString(player, WHITE + getOptionString(option), getChilds()[option]);
			}
		}

		/**
		 * Method used to deselect a skill.
		 * @param player the player.
		 * @param option the option.
		 */
		public final void skillDeselect(final Player player, final int option) {
			sendString(player, "<col=784F1C>" + getOptionString(option), getChilds()[option]);
		}

		/**
		 * Method used to handle the item deselect.
		 * @param player the player.
		 * @param option the option.
		 */
		public final void itemDeselect(final Player player, final int option) {
			if (charm) {
				sendString(player, "<col=784F1C>" + getOptionString(option), getChilds()[option]);
			}
		}

		/**
		 * Method used to get the option string.
		 * @param option the option index.
		 * @return the string.
		 */
		public String getOptionString(int option) {
			if (charm) {
				return (option == 1 ? "(2 Pts)" : option == 2 ? "(28 Pts)" : "(56 Pts)");
			}
			return (option == 1 ? "(1 Pt)" : option == 2 ? "(10 Pts)" : "(100 Pts)");
		}

		/**
		 * Method used to get the option choosen.
		 * @param button the button.
		 * @return the optopms.
		 */
		public int getOption(int button) {
			int index = 0;
			for (int i : getChilds()) {
				if (i == button) {
					return index;
				}
				index++;
			}
			return -1;
		}

		/**
		 * Gets the amt of required points.
		 * @return the points.
		 */
		public int getPoints(final int option) {
			if (charm) {
				return CHARM_POINTS[option - 1];
			}
			return isSkillReward() ? SKILL_POINTS[option - 1] : getPoints();
		}

		/**
		 * Method used to check if the player has the skills to buy void.
		 * @param player the player.
		 * @return <code>True</code> if so.
		 */
		public boolean hasVoidSkills(final Player player) {
			for (int skill : VOID_SKILLS) {
				if (player.getSkills().getLevel(skill) < (skill != Skills.PRAYER ? 42 : 22)) {
					player.getPacketDispatch().sendMessage("You need level 42 in hitpoints, attack, defence, strength, ranged, magic, and");
					player.getPacketDispatch().sendMessage("22 prayer to purchase the " + name.toLowerCase().replace("_", " ").replace("void knight", "").trim() + ".");
					return false;
				}
			}
			return true;
		}

		/**
		 * Gets the name of this reward.
		 * @return the name.
		 */
		public String getName() {
			return isSkillReward() ? Skills.SKILL_NAME[skill] + " xp" : name;
		}

		/**
		 * Method used to check if it's a charm.
		 * @return <code>True</code> if so.
		 */
		public boolean isCharm() {
			return charm;
		}

		/**
		 * Method used to check a skill requirement.
		 * @param player the player.
		 * @return <code>True</code> if so.
		 */
		public boolean checkSkillRequirement(final Player player, final int option) {
			if (player.getSkills().getLevel(skill) < 25) {
				player.getPacketDispatch().sendMessage("The Void Knights will not offer training in skills which you have a level of");
				player.getPacketDispatch().sendMessage("less than 25.");
				return false;
			}
			return true;
		}

		/**
		 * Method used to check the item requirement reward.
		 * @param player the player.
		 * @param option the option.
		 * @return <code>True</code> if so.
		 */
		public boolean checkItemRequirement(final Player player, final int option) {
			/*
			 * empty.
			 */
			return true;
		}

		/**
		 * Method used to open an item pack (academy: OSRS's amounts, which the packs shown in 2009 agree with).
		 * @return the items in the pack.
		 */
		public Item[] constructPack() {
			if (this == SEED_PACK) {
				return new Item[] { rollSeeds(), rollSeeds(), rollSeeds() };
			}
			final Item[] pack = new Item[getReward().length];
			for (int i = 0; i < pack.length; i++) {
				final int amount = this == HERB_PACK ? RandomFunction.random(HERB_AMOUNTS[i][0], HERB_AMOUNTS[i][1] + 1) : getReward()[i].getAmount();
				pack[i] = new Item(ItemDefinition.forId(getReward()[i].getId()).getNoteId(), amount);
			}
			return pack;
		}

		/**
		 * Method used to get the reward type based off the button.
		 * @param button the button.
		 * @return the reward type.
		 */
		public static Reward forButton(final int button) {
			for (Reward reward : values()) {
				for (int i : reward.getChilds()) {
					if (i == button) {
						return reward;
					}
				}
			}
			return null;
		}

		/**
		 * Checks if this reward is a skill reward.
		 * @return <code>True</code> if so.
		 */
		public boolean isSkillReward() {
			return getChilds().length > 2 && !charm;
		}

		/**
		 * Gets the skill.
		 * @return the skill.
		 */
		public int getSkill() {
			return skill;
		}

		/**
		 * Gets the header.
		 * @return the header.
		 */
		public int getHeader() {
			return childs[0];
		}

		/**
		 * Gets the childs.
		 * @return The childs.
		 */
		public int[] getChilds() {
			return childs;
		}

		/**
		 * Gets the points.
		 * @return The points.
		 */
		public int getPoints() {
			return points;
		}

		/**
		 * Gets the reward.
		 * @return The reward.
		 */
		public Item[] getReward() {
			return reward;
		}
	}

}
