package content.interfaces;

import core.api.ContentAPIKt;
import core.game.component.Component;
import core.game.component.ComponentDefinition;
import core.game.component.ComponentPlugin;
import core.plugin.Initializable;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.combat.spell.MagicStaff;
import core.game.node.entity.combat.spell.Runes;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.system.task.Pulse;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Plugin;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playAudio;

/**
 * Represents the component plugin used to handle the bolt enchanting interface.
 * @author Emperor
 * @author SonicForce41
 */
@Initializable
public final class BoltEnchantingInterface extends ComponentPlugin {

	/**
	 * Represents the graphics to use.
	 */
	private static final Graphics GRAPHICS = new Graphics(759);

	/**
	 * Represents the animation to use.
	 */
	private static final Animation ANIMATION = new Animation(4462);

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		ComponentDefinition.put(432, this);
		return this;
	}

	@Override
	public boolean handle(final Player player, Component component, int opcode, int button, int slot, int itemId) {
		final Bolts bolts = Bolts.forId(button);
		if (bolts != null) {
			player.getInterfaceManager().close();
			if (player.getSkills().getLevel(Skills.MAGIC) < bolts.getLevel()) {
				player.getPacketDispatch().sendMessage("You need a level of " + bolts.getLevel() + " to cast this spell.");
				return true;
			}
			// academy: the runes as every spell counts them: staves, combination runes and a carried rune pouch (SpellUtils.hasRunes)
			if (content.skill.magic.SpellUtils.hasRunes(player, bolts.getRunes()) != null) {
				player.getPacketDispatch().sendMessage("You do not have enough runes to cast this spell.");
				return true;
			}
			// academy: the gem's own bolts first, else its dragon bolts (content.item.DragonBolts), ten of one kind a cast
			final boolean dragon = !player.getInventory().contains(bolts.getBolt(), 1) && player.getInventory().contains(bolts.getDragon(), 1);
			final int bolt = dragon ? bolts.getDragon() : bolts.getBolt();
			final int amount = player.getInventory().getAmount(new Item(bolt, 1));
			if (amount < 1) {
				player.getPacketDispatch().sendMessage("You don't have any bolts to enchant.");
				return true;
			}
			final Item add = new Item(dragon ? bolts.getDragonEnchanted() : bolts.getEnchanted());
			if (amount > 10 && !player.getInventory().hasSpaceFor(add)) {
				player.getPacketDispatch().sendMessage("Not enough space in your inventory!");
				return true;
			}
			player.graphics(GRAPHICS);
			player.animate(ANIMATION);
			// academy: make all: casts go on, ten bolts each, until the bolts or the runes run out or the player does something else
			player.getPulseManager().run(new Pulse(1) {
				@Override
				public boolean pulse() {
					int enchant = Math.min(10, player.getInventory().getAmount(new Item(bolt, 1)));
					if (enchant < 1) {
						return true;
					}
					add.setAmount(enchant);
					Item missing = content.skill.magic.SpellUtils.hasRunes(player, bolts.getRunes());
					if (missing != null) {
						player.getPacketDispatch().sendMessage("You do not have enough " + missing.getName() + "s to cast this spell.");
						return true;
					}
					java.util.ArrayList<Item> runes = player.getAttribute("spell:runes", new java.util.ArrayList<>());
					player.removeAttribute("spell:runes");
					// academy: the rune_saving dial, as MagicSpell's casts
					if (core.tools.RandomFunction.RANDOM.nextDouble() < ((Number) platform.scaling.Preset.INSTANCE.getDials().get("rune_saving")).doubleValue()) runes.clear();
					player.getInventory().remove(new Item(bolt, enchant));
					player.getInventory().add(add);
					platform.scaling.Batching.process(player, java.util.Collections.singletonList(new Item(bolt, enchant)), add.getId(), enchant); // academy: a batch of tens a cast, from a batch of bolts
					content.skill.slayer.RunePouchSpells.remove(player, runes);
					player.getSkills().addExperience(Skills.MAGIC, bolts.getExp(), true);
					player.getPacketDispatch().sendMessage("The magic of the runes coaxes out the true nature of the gem tips.");
					playAudio(player, Sounds.ENCHANTED_TIPPING_2921);
					if (player.getInventory().getAmount(new Item(bolt, 1)) < 1 || content.skill.magic.SpellUtils.hasRunes(player, bolts.getRunes()) != null) {
						player.removeAttribute("spell:runes");
						return true;
					}
					player.removeAttribute("spell:runes");
					setDelay(3);
					player.graphics(GRAPHICS);
					player.animate(ANIMATION);
					return false;
				}
			});
			return true;
		}
		return false;
	}

	/**
	 * Checks if the player is holding the staff that will be used instead of
	 * the rune.
	 * @param p The player.
	 * @param rune The rune item id.
	 * @return {@code True} if the player is wearing the correct staff for this
	 * rune.
	 */
	public boolean usingStaff(Player p, int rune) {
		Item weapon = p.getEquipment().get(3);
		if (weapon == null) {
			return false;
		}
		MagicStaff staff = MagicStaff.forId(rune);
		if (staff == null) {
			return false;
		}
		int[] staves = staff.getStaves();
		for (int id : staves) {
			if (weapon.getId() == id) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Represents the enumeration of bolts.
	 * @author SonicForce41
	 * @version 1
	 */
	public enum Bolts {
		OPAL(14, 879, 4, new Item[] { new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.AIR_RUNE.getId(), 2) }, 9, 9236), SAPPHIRE(29, 9337, 7, new Item[] { new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.MIND_RUNE.getId(), 1), new Item(Runes.WATER_RUNE.getId(), 1) }, 17, 9240), JADE(18, 9335, 14, new Item[] { new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.EARTH_RUNE.getId(), 2) }, 19, 9237), PEARL(22, 880, 24, new Item[] { new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.WATER_RUNE.getId(), 2) }, 29, 9238), EMERALD(32, 9338, 27, new Item[] { new Item(Runes.NATURE_RUNE.getId(), 1), new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.AIR_RUNE.getId(), 3) }, 37, 9241), RED_TOPAZ(26, 9336, 29, new Item[] { new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.FIRE_RUNE.getId(), 2) }, 33, 9239), RUBY(35, 9339, 49, new Item[] { new Item(Runes.BLOOD_RUNE.getId(), 1), new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.FIRE_RUNE.getId(), 5) }, 59, 9242), DIAMOND(38, 9340, 57, new Item[] { new Item(Runes.LAW_RUNE.getId(), 2), new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.EARTH_RUNE.getId(), 10) }, 67, 9243), DRAGONSTONE(41, 9341, 68, new Item[] { new Item(Runes.SOUL_RUNE.getId(), 1), new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.EARTH_RUNE.getId(), 15) }, 78, 9244), ONYX(44, 9342, 87, new Item[] { new Item(Runes.DEATH_RUNE.getId(), 1), new Item(Runes.COSMIC_RUNE.getId(), 1), new Item(Runes.FIRE_RUNE.getId(), 20) }, 97, 9245);

		/**
		 * The button
		 */
		private int button;

		/**
		 * The actual bolt
		 */
		private int bolt;

		/**
		 * The level
		 */
		private int level;

		/**
		 * The runes required
		 */
		private Item[] runes;

		/**
		 * The exp gained
		 */
		private double exp;

		/**
		 * The enchanted bolt
		 */
		private int enchanted;

		/**
		 * Constructs a new {@code BoltEnchantingInterface} {@code Object}.
		 * @param button the button.
		 * @param bolt the bolt.
		 * @param level the level.
		 * @param runes the runes.
		 * @param exp the exp.
		 * @param enchanted the enchanted.
		 */
		Bolts(int button, int bolt, int level, Item[] runes, double exp, int enchanted) {
			this.button = button;
			this.bolt = bolt;
			this.level = level;
			this.runes = runes;
			this.exp = exp;
			this.enchanted = enchanted;
		}

		/** academy: this gem's dragon bolts (content.item.DragonBolts), by its place in their gem order. */
		public int getDragon() {
			return content.item.DragonBolts.INSTANCE.getTIPPED().get(gem());
		}

		/** academy: this gem's enchanted dragon bolts. */
		public int getDragonEnchanted() {
			return content.item.DragonBolts.INSTANCE.getENCHANTED().get(gem());
		}

		/** The gem's place in DragonBolts' order: opal, jade, pearl, topaz, sapphire, emerald, ruby, diamond, dragonstone, onyx. */
		private int gem() {
			return java.util.Arrays.asList(879, 9335, 880, 9336, 9337, 9338, 9339, 9340, 9341, 9342).indexOf(bolt);
		}

		/**
		 * Gets the button.
		 * @return The button.
		 */
		public int getButton() {
			return button;
		}

		/**
		 * Gets the bolt.
		 * @return The bolt.
		 */
		public int getBolt() {
			return bolt;
		}

		/**
		 * Gets the level.
		 * @return The level.
		 */
		public int getLevel() {
			return level;
		}

		/**
		 * Gets the runes.
		 * @return The runes.
		 */
		public Item[] getRunes() {
			return runes;
		}

		/**
		 * Gets the exp.
		 * @return The exp.
		 */
		public double getExp() {
			return exp;
		}

		/**
		 * Gets the enchanted.
		 * @return The enchanted.
		 */
		public int getEnchanted() {
			return enchanted;
		}

		/**
		 * Gets the bolt by the id.
		 * @param button the button.
		 * @return the bolt.
		 */
		public static Bolts forId(int button) {
			for (Bolts bolts : Bolts.values()) {
				if (bolts.getButton() == button)
					return bolts;
			}
			return null;
		}
	}

}
