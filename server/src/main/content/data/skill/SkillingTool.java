package content.data.skill;

import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.world.update.flag.context.Animation;
import org.rs09.consts.Items;

/**
 * Represents a skilling tool (such as knife, axe, needle, ...)
 * @author Emperor
 */
public enum SkillingTool {
	/**
	 * Represents a bronze axe (woodcutting).
	 */
	BRONZE_AXE(1351, 1, 0.05D, new Animation(879)),

	/**
	 * Represents an iron axe (woodcutting).
	 */
	IRON_AXE(1349, 1, 0.1D, new Animation(877)),

	/**
	 * Represents a steel axe (woodcutting).
	 */
	STEEL_AXE(1353, 6, 0.2D, new Animation(875)),

	/**
	 * Represents a black axe (woodcutting).
	 */
	BLACK_AXE(1361, 6, 0.25D, new Animation(873)),

	/**
	 * Represents a mithril axe (woodcutting).
	 */
	MITHRIL_AXE(1355, 21, 0.30D, new Animation(871)),

	/**
	 * Represents an adamant axe (woodcutting).
	 */
	ADAMANT_AXE(1357, 31, 0.45D, new Animation(869)),

	/**
	 * Represents a rune axe (woodcutting).
	 */
	RUNE_AXE(1359, 41, 0.65D, new Animation(867)),

	/**
	 * Represents a dragon axe (woodcutting).
	 */
	DRAGON_AXE(6739, 61, 0.85D, new Animation(2846)),

	/**
	 * Represents a bronze pickaxe (mining).
	 */
	BRONZE_PICKAXE(1265, 1, 0.05D, new Animation(625)),

	/**
	 * Represents an iron pickaxe (mining).
	 */
	IRON_PICKAXE(1267, 1, 0.1D, new Animation(626)),

	/**
	 * Represents a steel pickaxe (mining).
	 */
	STEEL_PICKAXE(1269, 6, 0.2D, new Animation(627)),

	/**
	 * Represents a mithril pickaxe (mining).
	 */
	MITHRIL_PICKAXE(1273, 21, 0.30D, new Animation(629)),

	/**
	 * Represents an adamant pickaxe (mining).
	 */
	ADAMANT_PICKAXE(1271, 31, 0.45D, new Animation(628)),

	/**
	 * Represents a rune pickaxe (mining).
	 */
	RUNE_PICKAXE(1275, 41, 0.65D, new Animation(624)),

	// academy: OSRS's dragon pickaxe (content.item.DragonPickaxe): rune's success, a roll a tick early now and then (MiningListener.getDelay), its own swing
	DRAGON_PICKAXE(content.item.DragonPickaxe.ID, 61, 0.65D, new Animation(content.item.DragonPickaxe.MINING_ANIMATION)),
	
	/**
	 * Represents the Inferno Adze (woodcutting)
	 */
	INFERNO_ADZE(13661, 61, 0.85D, new Animation(10251)),
	
	/**
	 * Represents the Inferno Adze (mining)
	 */
	INFERNO_ADZE2(13661, 61, 1.0D, new Animation(10222)),

    HATCHET_CLASS1(Items.HATCHET_CLASS_1_14132, 1, 0.1, new Animation(10603)),
    HATCHET_CLASS2(Items.HATCHET_CLASS_2_14134, 20, 0.3, new Animation(10604)),
    HATCHET_CLASS3(Items.HATCHET_CLASS_3_14136, 40, 0.65, new Animation(10605)),
    HATCHET_CLASS4(Items.HATCHET_CLASS_4_14138, 60, 0.85, new Animation(10606)),
    HATCHET_CLASS5(Items.HATCHET_CLASS_5_14140, 80, 1.0, new Animation(10607)),
    PICKAXE_CLASS1(Items.PICKAXE_CLASS_1_14122, 1, 0.1, new Animation(10608)),
    PICKAXE_CLASS2(Items.PICKAXE_CLASS_2_14124, 20, 0.3, new Animation(10609)),
    PICKAXE_CLASS3(Items.PICKAXE_CLASS_3_14126, 40, 0.65, new Animation(10610)),
    PICKAXE_CLASS4(Items.PICKAXE_CLASS_4_14128, 60, 0.85, new Animation(10611)),
    PICKAXE_CLASS5(Items.PICKAXE_CLASS_5_14130, 80, 1.0, new Animation(10612)),
    HARPOON_CLASS1(Items.HARPOON_CLASS_1_14142, 1, 0.1, new Animation(10613)),
    HARPOON_CLASS2(Items.HARPOON_CLASS_2_14144, 20, 0.3, new Animation(10614)),
    HARPOON_CLASS3(Items.HARPOON_CLASS_3_14146, 40, 0.65, new Animation(10615)),
    HARPOON_CLASS4(Items.HARPOON_CLASS_4_14148, 60, 0.85, new Animation(10616)),
    HARPOON_CLASS5(Items.HARPOON_CLASS_5_14150, 80, 1.0, new Animation(10617)),
    BUTTERFLY_NET_CLASS1(Items.BUTTERFLY_NET_CLASS_1_14152, 1, 0.1, new Animation(10618)),
    BUTTERFLY_NET_CLASS2(Items.BUTTERFLY_NET_CLASS_2_14154, 20, 0.3, new Animation(10619)),
    BUTTERFLY_NET_CLASS3(Items.BUTTERFLY_NET_CLASS_3_14156, 40, 0.65, new Animation(10620)),
    BUTTERFLY_NET_CLASS4(Items.BUTTERFLY_NET_CLASS_4_14158, 60, 0.85, new Animation(10621)),
    BUTTERFLY_NET_CLASS5(Items.BUTTERFLY_NET_CLASS_5_14160, 80, 1.0, new Animation(10622)),

    // academy: Stealing Creation's reward tools: rune-tier, level 40 (the Rewards mystic's rule), the class-5 clay animations
    SACRED_CLAY_PICKAXE(Items.SACRED_CLAY_PICKAXE_14107, 40, 0.65, new Animation(10612)),
    VOLATILE_CLAY_PICKAXE(Items.VOLATILE_CLAY_PICKAXE_14099, 40, 0.65, new Animation(10612)),
    SACRED_CLAY_HATCHET(Items.SACRED_CLAY_HATCHET_14108, 40, 0.65, new Animation(10607)),
    VOLATILE_CLAY_HATCHET(Items.VOLATILE_CLAY_HATCHET_14100, 40, 0.65, new Animation(10607));


	/**
	 * The tool id.
	 */
	private final int id;

	/**
	 * The level required.
	 */
	private final int level;

	/**
	 * The ratio.
	 */
	private final double ratio;

	/**
	 * The animation.
	 */
	private final Animation animation;

	/**
	 * Constructs a new {@code SkillingTool} {@code Object}.
	 * @param id The tool item id.
	 * @param level The level required to use this.
	 * @param ratio The ratio.
	 * @param animation The animation.
	 */
	private SkillingTool(int id, int level, double ratio, Animation animation) {
		this.id = id;
		this.level = level;
		this.ratio = ratio;
		this.animation = animation;
	}

	/**
	 * Gets the tool by the item id.
	 * @param itemId The item id.
	 * @return The skilling tool, or {@code null} if the tool wasn't found.
	 */
	public static SkillingTool forId(int itemId) {
		for (SkillingTool tool : SkillingTool.values()) {
			if (tool.id == itemId) {
				return tool;
			}
		}
		return null;
	}

	/** The woodcutting tools, best first: the one used is the first the player holds and has the level for. */
	public static final SkillingTool[] HATCHETS = {
		SkillingTool.HATCHET_CLASS5,
		SkillingTool.HATCHET_CLASS4,
		SkillingTool.DRAGON_AXE,
		SkillingTool.HATCHET_CLASS3,
		SkillingTool.SACRED_CLAY_HATCHET,   // academy: the clay hatchets cut before a rune axe, so a charged one is the one used
		SkillingTool.VOLATILE_CLAY_HATCHET,
		SkillingTool.RUNE_AXE,
		SkillingTool.ADAMANT_AXE,
		SkillingTool.HATCHET_CLASS2,
		SkillingTool.MITHRIL_AXE,
		SkillingTool.BLACK_AXE,
		SkillingTool.STEEL_AXE,
		SkillingTool.HATCHET_CLASS1,
		SkillingTool.IRON_AXE,
		SkillingTool.BRONZE_AXE
	};

	/**
	 * Gets the hatchet used by the player.
	 * @param player The player.
	 * @return The hatchet.
	 */
	public static SkillingTool getHatchet(Player player) {
		SkillingTool reward = beltReward(player, Skills.WOODCUTTING, content.minigame.stealingcreation.StealingCreationRewards.HATCHET); // academy: a reward tool on the toolbelt is the one used
		if (reward != null) {
			return reward;
		}
		SkillingTool tool = null;
        for(SkillingTool hatchet : HATCHETS) {
            if (checkTool(player, Skills.WOODCUTTING, hatchet)) {
                tool = hatchet;
                break;
            }
        }
		if (checkTool(player, Skills.WOODCUTTING, SkillingTool.INFERNO_ADZE)) {
			if(player.getSkills().getLevel(Skills.FIREMAKING) >= 92) {
				tool = SkillingTool.INFERNO_ADZE;
			}
		}
		return tool;
	}

	/**
	 * academy: why getHatchet found none. An axe carried or wielded that the Woodcutting level does not allow (a dragon axe under
	 * 61) gets OSRS's own line, not "no axe".
	 */
	public static String noHatchetMessage(Player player) {
		for (SkillingTool tool : HATCHETS) {
			if (player.getEquipment().getNew(3).getId() == tool.getId() || player.getInventory().contains(tool.getId(), 1)) {
				return "You do not have an axe which you have the woodcutting level to use.";
			}
		}
		return "You do not have an axe to use.";
	}

	/**
	 * Gets the pickaxe used by the player.
	 * @param player The player.
	 * @return The hatchet.
	 */
	public static SkillingTool getPickaxe(Player player) {
		SkillingTool reward = beltReward(player, Skills.MINING, content.minigame.stealingcreation.StealingCreationRewards.PICKAXE); // academy: a reward tool on the toolbelt is the one used
		if (reward != null) {
			return reward;
		}
		SkillingTool tool = null;
        SkillingTool[] pickaxePriority = new SkillingTool[] {
            SkillingTool.PICKAXE_CLASS5,
            SkillingTool.PICKAXE_CLASS4,
            SkillingTool.DRAGON_PICKAXE,        // academy: OSRS's, past rune
            SkillingTool.SACRED_CLAY_PICKAXE,   // academy: as the hatchets
            SkillingTool.VOLATILE_CLAY_PICKAXE,
            SkillingTool.RUNE_PICKAXE,
            SkillingTool.PICKAXE_CLASS3,
            SkillingTool.ADAMANT_PICKAXE,
            SkillingTool.PICKAXE_CLASS2,
            SkillingTool.MITHRIL_PICKAXE,
            SkillingTool.STEEL_PICKAXE,
            SkillingTool.PICKAXE_CLASS1,
            SkillingTool.IRON_PICKAXE,
            SkillingTool.BRONZE_PICKAXE,
        };
        for(SkillingTool pickaxe : pickaxePriority) {
            if (checkTool(player, Skills.MINING, pickaxe)) {
                tool = pickaxe;
                break;
            }
        }
		if (checkTool(player, Skills.MINING, SkillingTool.INFERNO_ADZE2)) {
			if (player.getSkills().getLevel(Skills.FIREMAKING) >= 92) {
				tool = SkillingTool.INFERNO_ADZE2;
			}
		} 
		return tool;
	}

	public static SkillingTool getHarpoon(Player player) {
		SkillingTool tool = null;
        SkillingTool[] harpoonPriority = new SkillingTool[] {
            SkillingTool.BUTTERFLY_NET_CLASS5,
            SkillingTool.BUTTERFLY_NET_CLASS4,
            SkillingTool.BUTTERFLY_NET_CLASS3,
            SkillingTool.BUTTERFLY_NET_CLASS2,
            SkillingTool.BUTTERFLY_NET_CLASS1,
        };
        for(SkillingTool harpoon : harpoonPriority) {
            if (checkTool(player, Skills.FISHING, harpoon)) {
                tool = harpoon;
                break;
            }
        }
		return tool;
	}

	public static SkillingTool getButterflyNet(Player player) {
		SkillingTool tool = null;
        SkillingTool[] butterflyNetPriority = new SkillingTool[] {
            SkillingTool.BUTTERFLY_NET_CLASS5,
            SkillingTool.BUTTERFLY_NET_CLASS4,
            SkillingTool.BUTTERFLY_NET_CLASS3,
            SkillingTool.BUTTERFLY_NET_CLASS2,
            SkillingTool.BUTTERFLY_NET_CLASS1,
        };
        for(SkillingTool butterflyNet : butterflyNetPriority) {
            if (checkTool(player, Skills.HUNTER, butterflyNet)) {
                tool = butterflyNet;
                break;
            }
        }
		return tool;
	}

	/** academy: the Stealing Creation reward tool of [form] on the toolbelt, if the level allows it (content.item.Toolbelt.rewardTool). */
	private static SkillingTool beltReward(Player player, int skillId, int form) {
		SkillingTool tool = forId(content.item.Toolbelt.rewardTool(player, form));
		return tool != null && checkTool(player, skillId, tool) ? tool : null;
	}

	/**
	 * Checks if the player has a tool and if he can use it.
	 * @param tool The tool.
	 * @return {@code True} if the tool is usable.
	 */
	public static boolean checkTool(Player player, int skillId, SkillingTool tool) {
		if (player.getSkills().getStaticLevel(skillId) < tool.getLevel()) {
			return false;
		}
		if (player.getEquipment().getNew(3).getId() == tool.getId()) {
			return true;
		}
		return player.getInventory().contains(tool.getId(), 1);
	}

	/**
	 * Gets the id.
	 * @return The id.
	 */
	public int getId() {
		return id;
	}

	/**
	 * Gets the level.
	 * @return The level.
	 */
	public int getLevel() {
		return level;
	}

	/**
	 * Gets the ratio.
	 * @return The ratio.
	 */
	public double getRatio() {
		return ratio;
	}

	/**
	 * Gets the animation.
	 * @return The animation.
	 */
	public Animation getAnimation() {
		return animation;
	}
}
