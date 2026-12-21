package net.runelite.client.plugins.thieving;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import javax.inject.Inject;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.client.callback.Hooks;
import net.runelite.client.ui.overlay.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PickpocketLoot;
import net.runelite.client.events.ThievingResult;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.util.QuantityFormatter;
import net.runelite.client.util.Text;

@PluginDescriptor(name = "Thieving", description = "Track pickpocket success, coins, stalls and chests. Resets after five idle minutes.",
	tags = {"skilling", "pickpocket", "stalls", "chests"}, enabledByDefault = false)
public class ThievingPlugin extends TickPanelPlugin
{
	@Inject private ThievingConfig config;
	@Inject private Hooks hooks;
	@Inject private OverlayManager overlays;
	private NPC mark;
	private long selected;
	private final Hooks.RenderableDrawListener filter = this::draw;
	private final Overlay highlight = new Overlay(this)
	{
		{
			setLayer(OverlayLayer.ABOVE_SCENE);
			setPosition(OverlayPosition.DYNAMIC);
		}

		@Override public Dimension render(Graphics2D graphics)
		{
			if (mark != null && config.highlight())
			{
				Shape hull = mark.getConvexHull();
				if (hull == null) hull = mark.getCanvasTilePoly();
				if (hull != null) OverlayUtil.renderPolygon(graphics, hull, Color.CYAN);
			}
			return null;
		}
	};

	@Override protected void startUp()
	{
		super.startUp();
		overlays.add(highlight);
		hooks.registerRenderableDrawListener(filter);
	}

	@Override protected void shutDown()
	{
		hooks.unregisterRenderableDrawListener(filter);
		overlays.remove(highlight);
		super.shutDown();
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked click)
	{
		String op = click.getMenuEntry().getOption();
		if ("Pickpocket".equalsIgnoreCase(op) || "Pick-pocket".equalsIgnoreCase(op))
		{
			mark = click.getMenuEntry().getNpc();
			selected = clock.getAsLong();
		}
		else if (click.getMenuEntry().getNpc() != null || "Walk here".equalsIgnoreCase(op))
		{
			mark = null;
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		if (event.getNpc() == mark) mark = null;
	}

	boolean draw(Object actor, boolean ui)
	{
		if (mark == null || actor == mark) return true;
		if (actor instanceof Player)
		{
			Player player = (Player) actor;
			if (player == client.getLocalPlayer()) return !config.hideSelf();
			return !config.hidePlayers() || !mark.getWorldLocation().equals(player.getWorldLocation());
		}
		if (actor instanceof NPC && (config.hideOtherNpcs() || config.hideNpcs()))
		{
			NPC npc = (NPC) actor;
			if (npc.isInCombat()) return true;
			if (config.hideOtherNpcs()) return false;
			return npc.getId() != mark.getId() || mark.getWorldLocation().distanceTo(npc.getWorldLocation()) > 2;
		}
		return true;
	}

	private static final long TIMEOUT = TimeUnit.MINUTES.toNanos(5);
	private final LongSupplier clock;
	private long last;
	private Session session;
	private List<LineComponent> rows = List.of();

	public ThievingPlugin()
	{
		this(System::nanoTime);
	}

	ThievingPlugin(LongSupplier clock)
	{
		this.clock = clock;
	}

	static final class Session
	{
		int picks, caught, stalls, chests;
		long coins;

		String rate()
		{
			return Math.round(100.0 * picks / (picks + caught)) + "%";
		}
	}

	private Session current()
	{
		if (session != null && clock.getAsLong() - last >= TIMEOUT)
		{
			resetSession();
		}
		if (session == null)
		{
			session = new Session();
		}
		return session;
	}

	@Subscribe
	public void onPickpocketLoot(PickpocketLoot event)
	{
		Session s = current();
		s.picks++;
		for (ItemStack item : event.getItems())
		{
			if (item.getId() == 995)
			{
				s.coins += item.getQuantity();
			}
		}
		update(event.getName(), s);
	}

	@Subscribe
	public void onThievingResult(ThievingResult event)
	{
		Session s = current();
		switch (event.getKind())
		{
			case PICK:
				if (event.getStunTicks() > 0)
				{
					s.caught++;
				}
				else
				{
					s.picks++;
				}
				break;
			case STALL: s.stalls++; break;
			case CHEST: s.chests++; break;
		}
		update(event.getTarget(), s);
	}

	private void update(String target, Session s)
	{
		last = clock.getAsLong();
		List<LineComponent> next = new ArrayList<>();
		next.add(line("Last", Text.removeTags(target)));
		if (s.picks + s.caught > 0)
		{
			next.add(line("Picks", s.picks + "/" + (s.picks + s.caught)));
			next.add(line("Success", s.rate()));
		}
		if (s.coins > 0) next.add(line("Coins", QuantityFormatter.quantityToStackSize(s.coins)));
		if (s.stalls > 0) next.add(line("Stalls", Integer.toString(s.stalls)));
		if (s.chests > 0) next.add(line("Chests", Integer.toString(s.chests)));
		rows = next;
	}

	@Override protected List<LineComponent> snapshot()
	{
		if (session != null && clock.getAsLong() - last >= TIMEOUT)
		{
			resetSession();
		}
		if (mark != null && clock.getAsLong() - selected >= TimeUnit.SECONDS.toNanos(12)) mark = null;
		return rows;
	}

	@Override protected void resetSession()
	{
		mark = null;
		session = null;
		rows = List.of();
	}
}
