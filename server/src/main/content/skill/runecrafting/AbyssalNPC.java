package content.skill.runecrafting;

import content.skill.runecrafting.RunePouch;
import core.api.ContentAPIKt;
import core.game.node.entity.Entity;
import core.game.node.entity.npc.AbstractNPC;
import core.game.node.entity.npc.agg.AggressiveBehavior;
import core.game.node.entity.npc.agg.AggressiveHandler;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.map.Location;
import core.tools.RandomFunction;
import platform.scaling.Scaling;

import static content.area.wiztower.WizardKorvakDialogue.medPouchObtainedAttr;

/**
 * Handles an abyssal npc.
 * @author Vexia
 */
public final class AbyssalNPC extends AbstractNPC {

	/** The default behaviour, which a player over twice its level is no target of, unless the abyss_aggressive dial is on (academy: Express). */
	private static final AggressiveBehavior ABYSS = new AggressiveBehavior() {
		@Override
		public boolean ignoreCombatLevelDifference() {
			return Scaling.getAbyssAggressive();
		}
	};

	/**
	 * Constructs a new {@code AbyssalNPC} {@code Object}.
	 */
	public AbyssalNPC() {
		super(0, null, true);
		setAggressive(true);
	}

	/**
	 * Constructs a new {@code AbyssalNPC} {@code Object}.
	 * @param id the id.
	 * @param location the location.
	 */
	public AbyssalNPC(int id, Location location) {
		super(id, location, true);
	}

	@Override
	public AbstractNPC construct(int id, Location location, Object... objects) {
		return new AbyssalNPC(id, location);
	}

	@Override
	public void init() {
		super.init();
		this.setDefaultBehavior();
	}

	@Override
	public void setDefaultBehavior() {
		super.setDefaultBehavior();
		if (getAggressiveHandler() != null) {
			int radius = getAggressiveHandler().getRadius();
			setAggressiveHandler(new AggressiveHandler(this, ABYSS));
			getAggressiveHandler().setRadius(radius);
		}
	}

	@Override
	public void handleTickActions() {
		super.handleTickActions();
	}

	@Override
	public void finalizeDeath(Entity killer) {
		super.finalizeDeath(killer);
		if (killer instanceof Player) {
			Player p = killer.asPlayer();
			if (RandomFunction.random(750) < 12) {
				Item pouch = pouchFor(p);
				if (pouch != null) {
					getDefinition().getDropTables().createDrop(pouch, p, this, getLocation());
				}
			}
		}
	}

	/**
	 * Gets the next pouch item: the smallest the player owns none of, then (academy) the ultra pouch where it drops.
	 * @param player the player.
	 * @return the pouch, or null when there is none to drop.
	 */
	public static Item pouchFor(Player player) {
		if (!player.hasItem(RunePouch.SMALL.getPouch())) {
			return RunePouch.SMALL.getPouch();
		}
		if (!player.hasItem(RunePouch.MEDIUM.getPouch()) && !player.hasItem(RunePouch.MEDIUM.getDecayedPouch())) {
			// this attribute is set so Korvak in the runecrafting guild knows if he can return a lost med pouch to the player for free.
			if (!ContentAPIKt.getAttribute(player, medPouchObtainedAttr, false)) {
				ContentAPIKt.setAttribute(player, medPouchObtainedAttr, true);
			}
			return RunePouch.MEDIUM.getPouch();
		}
		if (!player.hasItem(RunePouch.LARGE.getPouch()) && !player.hasItem(RunePouch.LARGE.getDecayedPouch())) {
			return RunePouch.LARGE.getPouch();
		}
		if (!player.hasItem(RunePouch.GIANT.getPouch()) && !player.hasItem(RunePouch.GIANT.getDecayedPouch())) {
			ContentAPIKt.setAttribute(player, UltraPouch.GIANT_DROPPED, true); // academy: the ultra pouch drops only after this
			return RunePouch.GIANT.getPouch();
		}
		if (UltraPouch.drops(player)) { // academy: the ultra_pouch dial (Express)
			return new Item(UltraPouch.ID);
		}
		return null;
	}

	@Override
	public int[] getIds() {
		return new int[] { 2263, 2264, 2265 };
	}

}
