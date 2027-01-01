package core.game.world.map.zone.impl;

import content.skill.skillcapes.SkillcapePerks;
import core.game.event.EventHook;
import core.game.event.UseWithEvent;
import core.game.component.Component;
import content.data.LightSource;
import core.game.interaction.Option;
import core.game.interaction.QueueStrength;
import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.ImpactHandler.HitsplatType;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.system.task.Pulse;
import core.game.world.map.zone.MapZone;
import core.game.world.map.zone.RegionZone;
import core.game.world.map.zone.ZoneBorders;
import kotlin.Unit;
import org.jetbrains.annotations.NotNull;
import org.rs09.consts.Components;
import core.api.Event;
import core.game.world.GameWorld;

import static core.api.ContentAPIKt.*;

/**
 * Handles a dark area.
 * @author Emperor
 */
public final class DarkZone extends MapZone implements EventHook<UseWithEvent>{

	/**
	 * The darkness overlay.
	 */
	public static final Component DARKNESS_OVERLAY = new Component(96) {
		@Override
		public void open(final Player player) {
			Pulse pulse = player.getExtension(DarkZone.class);
			if (pulse != null && pulse.isRunning()) {
				return;
			}
			pulse = new Pulse(2, player) {
				int count = 0;

				@Override
				public boolean pulse() {
					if (count == 0) {
						player.getPacketDispatch().sendMessage("You hear tiny insects skittering over the ground...");
					} else if (count == 5) {
						player.getPacketDispatch().sendMessage("Tiny biting insects swarm all over you!");
					} else if (count > 5) {
						player.getImpactHandler().manualHit(player, 1, HitsplatType.NORMAL);
					}
					count++;
					return false;
				}
			};
			GameWorld.getPulser().submit(pulse);
			player.addExtension(DarkZone.class, pulse);
			super.open(player);
		}

		@Override
		public boolean close(final Player player) {
			if (!super.close(player)) {
				return false;
			}
			Pulse pulse = player.getExtension(DarkZone.class);
			if (pulse != null) {
				pulse.stop();
			}
			return true;
		}
	};

	/**
	 * The places this zone covers.
	 */
	private final ZoneBorders[] borders;

	/**
	 * Whether the place has some light of its own: no insects, and never darker than an oil lamp makes a dark place.
	 */
	private final boolean dim;

	/**
	 * Constructs a new {@code DarkZone} {@code Object}.
	 */
	public DarkZone() {
		this("Dark zone", false, BORDERS);
	}

	private DarkZone(String name, boolean dim, ZoneBorders... borders) {
		super(name, true);
		this.dim = dim;
		this.borders = borders;
	}

	/**
	 * The Tears of Guthix cave: the light creatures and the tears light it a little, so it needs no light source.
	 */
	public static DarkZone tearsOfGuthix() {
		return new DarkZone("Chasm of Tears", true, ZoneBorders.forRegion(12948));
	}

	/**
	 * The overlay a player with this light source (or none) sees here; -1 for none.
	 */
	private int overlayFor(LightSource source) {
		if (dim && (source == null || source.getInterfaceId() != -1)) {
			return Components.DARKNESS_LIGHT_97;
		}
		return source == null ? DARKNESS_OVERLAY.getId() : source.getInterfaceId();
	}

	private static Component component(int id) {
		return id == DARKNESS_OVERLAY.getId() ? DARKNESS_OVERLAY : new Component(id);
	}

	/**
	 * The dark places (the travel planner keeps an unlit player out of them where it can).
	 */
	public static final ZoneBorders[] BORDERS = {
		new ZoneBorders(1728, 5120, 1791, 5247),
		ZoneBorders.forRegion(12693),
		ZoneBorders.forRegion(12949),
		ZoneBorders.forRegion(13200), // academy: the tunnels under Sophanem (Contact!)
		ZoneBorders.forRegion(12944), // academy: the cavern beyond them
		ZoneBorders.forRegion(13457), // academy: the crevice west of Nardah (Spirits of the Elid): bugs without a light
		new ZoneBorders(3306,9661,3222,9600),
		new ZoneBorders(3717,9473,3841,9346),
	};

	/**
	 * Whether a tile lies in a dark place.
	 */
	public static boolean isDark(int x, int y, int z) {
		for (ZoneBorders b : BORDERS) {
			if (b.insideBorder(x, y, z)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void configure() {
		for (ZoneBorders b : borders) {
			register(b);
		}
	}

	@Override
	public boolean continueAttack(Entity e, Node target, CombatStyle style, boolean message) {
		if (e instanceof Player) {
			Player player = (Player) e;
			if (player.getInterfaceManager().getOverlay() != DARKNESS_OVERLAY) {
				return true;
			}
			return false;
		}
		return true;
	}

	@Override
	public boolean interact(Entity e, Node target, Option option) {
		if (!dim && target instanceof Item) {
			Item item = (Item) target;
			LightSource s = LightSource.forProductId(item.getId());
			if (s != null) {
				String name = option.getName().toLowerCase();
				if (name.equals("drop")) {
					((Player) e).getPacketDispatch().sendMessage("Dropping the " + s.getName() + " would leave you without a light source.");
					return true;
				}
				if (name.equals("extinguish")) {
					((Player) e).getPacketDispatch().sendMessage("Extinguishing the " + s.getName() + " would leave you without a light source.");
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean enter(Entity e) {
		if (e instanceof Player) {
			final Player player = (Player) e;
			LightSource source = LightSource.getActiveLightSource(player);
			if(SkillcapePerks.isActive(SkillcapePerks.CONSTANT_GLOW,player)){
				return true;
			}
			if (overlayFor(source) > 0) {
				player.getInterfaceManager().openOverlay(component(overlayFor(source)));
			}
		}
		e.hook(Event.getUsedWith(), this);
		return true;
	}

	@Override
	public boolean leave(Entity e, boolean logout) {
		if (e instanceof Player) {
			((Player) e).getInterfaceManager().closeOverlay();
		}
		e.unhook(this);
		return true;
	}

	/**
	 * Updates the overlay.
	 * @param player The player.
	 */
	public void updateOverlay(Player player) {
		LightSource source = LightSource.getActiveLightSource(player);
		if(SkillcapePerks.isActive(SkillcapePerks.CONSTANT_GLOW,player)){
			queueScript(player, 1, QueueStrength.SOFT, false, (Integer stage) -> {
				if(player.getInterfaceManager().getOverlay().getId() == DARKNESS_OVERLAY.getId())
					player.getInterfaceManager().closeOverlay();
				return stopExecuting(player);
			});
		}
		int overlay = -1;
		if (player.getInterfaceManager().getOverlay() != null) {
			overlay = player.getInterfaceManager().getOverlay().getId();
		}
		if (source == null && !dim) {
			if (overlay != DARKNESS_OVERLAY.getId()) {
				player.getInterfaceManager().openOverlay(DARKNESS_OVERLAY);
			}
			return;
		}
		Pulse pulse = player.getExtension(DarkZone.class);
		if (pulse != null) {
			pulse.stop();
		}
		int shown = overlayFor(source);
		if (shown != overlay) {
			if (shown == -1) {
				player.getInterfaceManager().closeOverlay();
				return;
			}
			player.getInterfaceManager().openOverlay(new Component(shown));
		}
	}

	/**
	 * Checks if the player is in a dark area and will update accordingly.
	 * @param p The player.
	 */
	public static boolean checkDarkArea(Player p) {
		for (RegionZone r : p.getZoneMonitor().getZones()) {
			if (r.getZone() instanceof DarkZone) {
				DarkZone zone = (DarkZone) r.getZone();
				zone.updateOverlay(p);
				return true;
			}
		}
		return false;
	}

	@Override
	public void process(@NotNull Entity entity, @NotNull UseWithEvent event) {
		boolean isTinderbox = getItemName(event.getUsed()).equals("Tinderbox") || getItemName(event.getWith()).equals("Tinderbox");

		if (isTinderbox && entity instanceof Player) runTask(entity, 2, 1, () -> {
			checkDarkArea(entity.asPlayer());
			return Unit.INSTANCE;
		});
	}
}
