package content.skill.magic;

import core.game.event.SpellCastEvent;
import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.spell.MagicSpell;
import core.game.node.entity.combat.spell.Runes;
import core.game.node.entity.combat.spell.SpellType;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.SpellBookManager.SpellBook;
import core.game.node.entity.player.link.TeleportManager.TeleportType;
import core.game.node.entity.player.link.diary.DiaryType;
import core.game.node.item.Item;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.tools.Log;
import core.tools.RandomFunction;

import static content.skill.magic.HomeTeleportHelperKt.homeTeleport;
import kotlin.Unit;
import static core.api.ContentAPIKt.log;

/**
 * Represents the plugin used to handle all ancient teleporting plugins.
 * @author 'Vexia
 * @version 1.0
 */
@Initializable
public final class AncientTeleportPlugin extends MagicSpell {

	/**
	 * Represents the location to teleport to.
	 */
	private Location location;

	/** academy: Barrows Teleport's button on 193 (the academy client's) and where it lands, north of the mounds. */
	public static final int BARROWS_BUTTON = 38;
	public static final Location BARROWS = Location.create(3565, 3316, 0);

	/**
	 * Constructs a new {@code AncientTeleportPlugin} {@code Object}.
	 */
	public AncientTeleportPlugin() {
		/**
		 * empty.
		 */
	}

	/**
	 * Constructs a new {@code AncientTeleportPlugin.java} {@code Object}.
	 * @param level the level.
	 * @param experience the experience.
	 * @param location the location.
	 * @param items the items.
	 */
	public AncientTeleportPlugin(final int level, final double experience, final Location location, final Item... items) {
		super(SpellBook.ANCIENT, level, experience, null, null, null, items);
		this.location = location;
	}

	/** The book's teleports with a rune cost: their buttons on 193. */
	public static final int[] BUTTONS = { 20, 21, 22, 23, 24, 25, 26, 27, BARROWS_BUTTON };

	public Location getLocation() {
		return location;
	}

	@Override
	public boolean cast(Entity entity, Node target) {
		if (entity.isTeleBlocked() || !super.meetsRequirements(entity, true, false)) {
			entity.asPlayer().sendMessage("A magical force has stopped you from teleporting.");
			return false;
		}
		boolean isHomeTeleport = getSpellId() == 28;
		if (isHomeTeleport) {
			if (!entity.isPlayer()) {
				log(this.getClass(), Log.ERR, "Why the fuck is a non-player entity trying to cast ancient-magick home teleport?!");
				return false;
			}
			// Varrock Hard: "Use the Home Teleport spell in the Ancient Magicks spellbook to teleport to Edgeville", on landing
			homeTeleport((Player) entity, Location.create(3087, 3495, 0), p -> {
				p.getAchievementDiaryManager().finishTask(p, DiaryType.VARROCK, 2, 11);
				return Unit.INSTANCE;
			});
		    entity.dispatch(new SpellCastEvent(SpellBook.ANCIENT, getSpellId(), target));
		} else if (entity.getTeleporter().send(location.transform(0, RandomFunction.random(3), 0), TeleportType.ANCIENT)) {
			if (!super.meetsRequirements(entity, true, true)) {
				entity.getTeleporter().getCurrentTeleport().stop();
				return false;
			}
			entity.setAttribute("teleport:items", super.runes);
			entity.setAttribute("magic-delay", GameWorld.getTicks() + 5);
			return true;
		}
		return false;
	}

	@Override
	public Plugin<SpellType> newInstance(SpellType arg) throws Throwable {
		// home
		SpellBook.ANCIENT.register(28, new AncientTeleportPlugin(0, 0, Location.create(3087, 3495, 0)));
		// paddewwa teleport
		SpellBook.ANCIENT.register(20, new AncientTeleportPlugin(54, 64, Location.create(3098, 9882, 0), new Item(Runes.LAW_RUNE.getId(), 2), new Item(Runes.FIRE_RUNE.getId(), 1), new Item(Runes.AIR_RUNE.getId(), 1)));
		// sennisten teleport
		SpellBook.ANCIENT.register(21, new AncientTeleportPlugin(60, 70, Location.create(3320, 3338, 0), new Item(Runes.SOUL_RUNE.getId(), 1), new Item(Runes.LAW_RUNE.getId(), 2)));
		// karyll teleport
		SpellBook.ANCIENT.register(22, new AncientTeleportPlugin(66, 76, Location.create(3493, 3472, 0), new Item(Runes.LAW_RUNE.getId(), 2), new Item(Runes.BLOOD_RUNE.getId(), 1)));
		// lassar teleport
		SpellBook.ANCIENT.register(23, new AncientTeleportPlugin(72, 82, Location.create(3003, 3470, 0), new Item(Runes.LAW_RUNE.getId(), 2), new Item(Runes.WATER_RUNE.getId(), 4)));
		// dareeyak teleport
		SpellBook.ANCIENT.register(24, new AncientTeleportPlugin(78, 88, Location.create(2966, 3696, 0), new Item(Runes.LAW_RUNE.getId(), 2), new Item(Runes.FIRE_RUNE.getId(), 3), new Item(Runes.AIR_RUNE.getId(), 2)));
		// carralangar teleport
		SpellBook.ANCIENT.register(25, new AncientTeleportPlugin(84, 82, Location.create(3217, 3676, 0), new Item(Runes.SOUL_RUNE.getId(), 2), new Item(Runes.LAW_RUNE.getId(), 2)));
		// annakarl teleport
		SpellBook.ANCIENT.register(26, new AncientTeleportPlugin(90, 100, Location.create(3287, 3883, 0), new Item(Runes.BLOOD_RUNE.getId(), 2), new Item(Runes.LAW_RUNE.getId(), 2)));
		// ghorrock teleport
		SpellBook.ANCIENT.register(27, new AncientTeleportPlugin(96, 106, Location.create(2972, 3873, 0), new Item(Runes.LAW_RUNE.getId(), 2), new Item(Runes.WATER_RUNE.getId(), 8)));
		// academy: OSRS's Barrows Teleport (Arceuus there), on the button the academy client adds after the book's 38 components
		SpellBook.ANCIENT.register(BARROWS_BUTTON, new AncientTeleportPlugin(83, 90, BARROWS, new Item(Runes.BLOOD_RUNE.getId(), 1), new Item(Runes.LAW_RUNE.getId(), 2), new Item(Runes.SOUL_RUNE.getId(), 2)));
		return this;
	}

}
