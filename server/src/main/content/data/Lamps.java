package content.data;

import core.game.node.item.Item;
import org.rs09.consts.Items;

/**
 * Represents an experience lamp.
 * @author Vexia
 */
public enum Lamps {
	GENIE_LAMP(new Item(Items.LAMP_2528), 10),
	GOULASH(new Item(Items.GOULASH_14058), 10), // academy: Swept Away's goulash, worth ten times a skill's level as the genie's lamp is

	FAIRYTALE_II_LAMP(new Item(Items.ANTIQUE_LAMP_6543), 2500, 30), // academy: the Fairy Queen's reward

	STRONGHOLD_LAMP1(new Item(Items.ANTIQUE_LAMP_12627), 500),
	STRONGHOLD_LAMP2(new Item(Items.ANTIQUE_LAMP_12628), 500),

	MYSTERIOUS_LAMP(new Item(Items.MYSTERIOUS_LAMP_13227), 10000, 30),

	KINGS_RANSOM_LAMP(new Item(11679), 5000, 50), // academy: King Arthur's reward

	ONE_SMALL_FAVOUR_LAMP(new Item(Items.ANTIQUE_LAMP_4447), 10000, 30),

	BLESSED_LAMP(new Item(Items.BLESSED_LAMP_10889), 5000, 30), // academy: The Great Brain Robbery's reward (Pray-over)

	RECIPE_FOR_DISASTER_LAMP(new Item(Items.ANTIQUE_LAMP_7498), 20000, 50),

	DREAMY_LAMP(new Item(11157), 15000), // academy: Dream Mentor's reward: a combat skill other than Attack or Prayer

	K_ACHIEVEMENT_1(new Item(Items.ANTIQUE_LAMP_11137), 1000, 30),
	K_ACHIEVEMENT_2(new Item(Items.ANTIQUE_LAMP_11139), 5000, 40),
	K_ACHIEVEMENT_3(new Item(Items.ANTIQUE_LAMP_11141), 10000, 50),

	V_ACHIEVEMENT_1(new Item(Items.ANTIQUE_LAMP_11753), 1000, 30),
	V_ACHIEVEMENT_2(new Item(Items.ANTIQUE_LAMP_11754), 5000, 40),
	V_ACHIEVEMENT_3(new Item(Items.ANTIQUE_LAMP_11755), 10000, 50),

	VM_STORY_LAMP(new Item(Items.ANTIQUE_LAMP_11188), 1000, 20), // academy: Historian Minas's lamps
	VM_CURSE_LAMP(new Item(Items.ANTIQUE_LAMP_11189), 10000, 50), // academy: Minas, for the Curse of the Empty Lord
	L_ACHIEVEMENT_1(new Item(Items.ANTIQUE_LAMP_11185), 500, 1),
	L_ACHIEVEMENT_2(new Item(Items.ANTIQUE_LAMP_11186), 1000, 30),
	L_ACHIEVEMENT_3(new Item(Items.ANTIQUE_LAMP_11187), 1500, 35),

	FALLY_ACHIEVEMENT_1(new Item(Items.ANTIQUE_LAMP_14580), 1000, 30),
	FALLY_ACHIEVEMENT_2(new Item(Items.ANTIQUE_LAMP_14581), 5000, 40),
	FALLY_ACHIEVEMENT_3(new Item(Items.ANTIQUE_LAMP_14582), 10000, 50),

	FREM_ACHIEVEMENT_1(new Item(Items.ANTIQUE_LAMP_14574), 5000, 30),
	FREM_ACHIEVEMENT_2(new Item(Items.ANTIQUE_LAMP_14575), 10000, 40),
	FREM_ACHIEVEMENT_3(new Item(Items.ANTIQUE_LAMP_14576), 15000, 50),

	SEERS_ACHIEVEMENT_1(new Item(Items.ANTIQUE_LAMP_14633), 1000, 30),
	SEERS_ACHIEVEMENT_2(new Item(Items.ANTIQUE_LAMP_14634), 5000, 40),
	SEERS_ACHIEVEMENT_3(new Item(Items.ANTIQUE_LAMP_14635), 10000, 50),
	MYTHS_OF_THE_WHITE_LANDS(new Item(Items.ANTIQUE_LAMP_13446), 500), // academy: Explorer Jack's old lamp (Myths of the White Lands)
	DRAGONKIN_LAMP(new Item(content.activity.effigies.Effigies.DRAGONKIN_LAMP), 0), // academy: the gorged effigy's: (level^3 - 2 level^2 + 100 level) / 20 (LampPlugin)
	EFFIGY_LAMP(new Item(content.activity.effigies.Effigies.ANTIQUE_LAMP), 5000, 50), // academy: Historian Minas's, for an ancient effigy
	HUMBLE_PIE(new Item(content.activity.courtcases.CourtCases.HUMBLE_PIE), 10); // academy: Court Cases' Miss Schism reward, eaten: ten times a skill's level

	/**
	 * The item id.
	 */
	private final Item item;

	/**
	 * The experience gained.
	 */
	private final int experience;

	/**
	 * The level requirement.
	 */
	private final int levelRequirement;

	/**
	 * Constructs a new {@code Lamps} {@code Object}
	 * @param item the item.
	 * @param experience the exp.
	 * @param levelRequirement the level requirement to meet.
	 */
	Lamps(Item item, int experience, int levelRequirement) {
		this.item = item;
		this.experience = experience;
		this.levelRequirement = levelRequirement;
	}

	/**
	 * Constructs a new {@code Lamps} {@code Object}
	 * @param item the item.
	 * @param experience the exp.
	 */
	Lamps(Item item, int experience) {
		this(item, experience, 0);
	}

	/**
	 * Gets the lamp by the item.
	 * @param item the item.
	 * @return the lamp.
	 */
	public static Lamps forItem(Item item) {
		for (Lamps l : values()) {
			if (l.getItem().getId() == item.getId()) {
				return l;
			}
		}
		return null;
	}

	/**
	 * Gets the item.
	 * @return the item
	 */
	public Item getItem() {
		return item;
	}

	/**
	 * Gets the mod.
	 * @return the mod
	 */
	public int getExp() {
		return experience;
	}

	/**
	 * Gets the levelRequirement.
	 * @return the levelRequirement
	 */
	public int getLevelRequirement() {
		return levelRequirement;
	}

}
