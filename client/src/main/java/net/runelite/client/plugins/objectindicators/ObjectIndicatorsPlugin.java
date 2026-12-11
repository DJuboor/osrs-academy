/*
 * Copyright (c) 2018, Tomas Slusny <slusnucky@gmail.com>
 * Copyright (c) 2018, Adam <Adam@sigterm.info>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.plugins.objectindicators;

import com.google.common.base.MoreObjects;
import com.google.common.base.Strings;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.inject.Inject;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.KeyCode;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.ObjectComposition;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ColorUtil;
import static net.runelite.client.plugins.objectindicators.ColorTileObject.HF_CLICKBOX;
import static net.runelite.client.plugins.objectindicators.ColorTileObject.HF_HULL;
import static net.runelite.client.plugins.objectindicators.ColorTileObject.HF_TILE;

/**
 * academy: RuneLite's Object Markers for one scene. RuneLite keeps its marked objects from the four object spawn
 * events; here each game tick looks the scene's locs up against the marked points of the loaded regions (a door that
 * opens is another loc, as a spawn would have said). The points, menu, and saved JSON (region_<id>) are RuneLite's.
 * No model outlines yet, and no colour picker: "Set color" rows only.
 */
@PluginDescriptor(
	name = "Object Markers",
	description = "Enable marking of objects using the Shift key",
	tags = {"overlay", "objects", "mark", "marker"},
	enabledByDefault = false
)
@Slf4j
public class ObjectIndicatorsPlugin extends Plugin
{
	private static final String CONFIG_GROUP = "objectindicators";
	private static final String MARK = "Mark object";
	private static final String UNMARK = "Unmark object";

	@Getter(AccessLevel.PACKAGE)
	private final List<ColorTileObject> objects = new ArrayList<>();
	private final Map<Integer, Set<ObjectPoint>> points = new HashMap<>();

	@Inject
	private Client client;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ObjectIndicatorsOverlay overlay;

	@Inject
	private ObjectIndicatorsConfig config;

	@Inject
	private Gson gson;

	@Inject
	private ClientThread clientThread;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
		clientThread.invokeLater(() ->
		{
			loadPoints();
			refresh();
		});
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		points.clear();
		objects.clear();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOADING)
		{
			points.clear();
			objects.clear();
		}
		else if (event.getGameState() == GameState.LOGGED_IN)
		{
			loadPoints();
			refresh();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		refresh();
	}

	/** The scene's locs that match a marked point (RuneLite's checkObjectPoints, for each loc as it spawned). */
	private void refresh()
	{
		objects.clear();
		if (points.isEmpty())
		{
			return;
		}
		for (TileObject object : client.getTileObjects())
		{
			checkObjectPoints(object);
		}
	}

	private void loadPoints()
	{
		points.clear();
		int[] regions = client.getMapRegions();
		if (regions == null)
		{
			return;
		}

		for (int regionId : regions)
		{
			final Set<ObjectPoint> regionPoints = loadPoints(regionId);
			if (regionPoints != null)
			{
				points.put(regionId, regionPoints);
			}
		}
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (event.getType() != MenuAction.EXAMINE_OBJECT.getId() || !client.isKeyPressed(KeyCode.KC_SHIFT))
		{
			return;
		}

		final TileObject tileObject = findTileObject(event.getActionParam0(), event.getActionParam1(), event.getIdentifier());
		if (tileObject == null)
		{
			return;
		}

		int idx = -1;
		final var marked = objects.stream().filter(o -> o.getTileObject().equals(tileObject)).findFirst();
		client.createMenuEntry(idx--)
			.setOption(marked.isPresent() ? UNMARK : MARK)
			.setTarget(event.getTarget())
			.setParam0(event.getActionParam0())
			.setParam1(event.getActionParam1())
			.setIdentifier(event.getIdentifier())
			.setType(MenuAction.RUNELITE)
			.onClick(this::markObject);

		if (marked.isPresent())
		{
			idx = createTagBorderColorMenu(idx, event.getTarget(), tileObject);
			idx = createTagFillColorMenu(idx, event.getTarget(), tileObject);
			idx = createTagStyleMenu(idx, event.getTarget(), tileObject);
		}
	}

	private int createTagBorderColorMenu(int idx, String target, TileObject object)
	{
		List<Color> colors = getUsedColors(ObjectPoint::getBorderColor);
		for (Color default_ : new Color[]{Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.MAGENTA})
		{
			if (colors.size() < 5 && !colors.contains(default_))
			{
				colors.add(default_);
			}
		}

		MenuEntry parent = client.createMenuEntry(idx--)
			.setOption("Mark border color")
			.setTarget(target)
			.setType(MenuAction.RUNELITE);
		Menu submenu = parent.createSubMenu();

		for (final Color c : colors)
		{
			submenu.createMenuEntry(0)
				.setOption(ColorUtil.prependColorTag("Set color", c))
				.setType(MenuAction.RUNELITE)
				.onClick(e -> updateObjectConfig(object, p -> p.setBorderColor(c)));
		}

		return idx;
	}

	private int createTagFillColorMenu(int idx, String target, TileObject object)
	{
		List<Color> colors = getUsedColors(ObjectPoint::getFillColor);
		for (Color default_ : new Color[]{Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.MAGENTA})
		{
			default_ = ColorUtil.colorWithAlpha(default_, default_.getAlpha() / 12);
			if (colors.size() < 5 && !colors.contains(default_))
			{
				colors.add(default_);
			}
		}

		MenuEntry parent = client.createMenuEntry(idx--)
			.setOption("Mark fill color")
			.setTarget(target)
			.setType(MenuAction.RUNELITE);
		Menu submenu = parent.createSubMenu();

		for (final Color c : colors)
		{
			// the fill is faint: the row's tag shows the colour itself
			submenu.createMenuEntry(0)
				.setOption(ColorUtil.prependColorTag("Set color", ColorUtil.colorWithAlpha(c, 255)))
				.setType(MenuAction.RUNELITE)
				.onClick(e -> updateObjectConfig(object, p -> p.setFillColor(c)));
		}

		submenu.createMenuEntry(0)
			.setOption("Reset")
			.setType(MenuAction.RUNELITE)
			.onClick(e -> updateObjectConfig(object, p -> p.setFillColor(null)));

		return idx;
	}

	private int createTagStyleMenu(int idx, String target, TileObject object)
	{
		MenuEntry parent = client.createMenuEntry(idx--)
			.setOption("Mark style")
			.setTarget(target)
			.setType(MenuAction.RUNELITE);
		Menu submenu = parent.createSubMenu();

		submenu.createMenuEntry(0)
			.setOption("Hull")
			.setType(MenuAction.RUNELITE)
			.onClick(e -> updateObjectConfig(object, c -> c.setHull(c.getHull() != Boolean.TRUE)));

		submenu.createMenuEntry(0)
			.setOption("Clickbox")
			.setType(MenuAction.RUNELITE)
			.onClick(e -> updateObjectConfig(object, c -> c.setClickbox(c.getClickbox() != Boolean.TRUE)));

		submenu.createMenuEntry(0)
			.setOption("Tile")
			.setType(MenuAction.RUNELITE)
			.onClick(e -> updateObjectConfig(object, c -> c.setTile(c.getTile() != Boolean.TRUE)));

		submenu.createMenuEntry(0)
			.setOption("Reset")
			.setType(MenuAction.RUNELITE)
			.onClick(e ->
				updateObjectConfig(object, c ->
				{
					c.setHull(null);
					c.setOutline(null);
					c.setClickbox(null);
					c.setTile(null);
				}));

		return idx;
	}

	private void markObject(MenuEntry entry)
	{
		TileObject object = findTileObject(entry.getParam0(), entry.getParam1(), entry.getIdentifier());
		if (object == null)
		{
			return;
		}

		// object.getId() is always the base object id, getObjectComposition transforms it to
		// the correct object we see
		ObjectComposition objectDefinition = getObjectComposition(object.getId());
		String name = objectDefinition == null ? null : objectDefinition.getName();
		// Name is probably never "null" - however prevent adding it if it is, as it will
		// become ambiguous as objects with no name are assigned name "null"
		if (Strings.isNullOrEmpty(name) || name.equals("null"))
		{
			return;
		}

		final WorldPoint worldPoint = WorldPoint.fromLocalInstance(client, object.getLocalLocation());
		final int regionId = worldPoint.getRegionID();
		final ObjectPoint point = new ObjectPoint(
			object.getId(),
			name,
			regionId,
			worldPoint.getRegionX(),
			worldPoint.getRegionY(),
			worldPoint.getPlane(),
			config.markerColor(),
			config.fillColor(),
			// use the default config values
			null, null, null, null);

		Set<ObjectPoint> objectPoints = points.computeIfAbsent(regionId, k -> new HashSet<>());

		if (objectPoints.removeIf(findObjectPredicate(objectDefinition, object, worldPoint)))
		{
			log.debug("Unmarking object: {}", point);
		}
		else
		{
			objectPoints.add(point);
			log.debug("Marking object: {}", point);
		}

		savePoints(regionId, objectPoints);
		refresh();
	}

	private void updateObjectConfig(TileObject object, Consumer<ObjectPoint> c)
	{
		final WorldPoint worldPoint = WorldPoint.fromLocalInstance(client, object.getLocalLocation());
		final int regionId = worldPoint.getRegionID();
		Set<ObjectPoint> objectPoints = points.get(regionId);
		if (objectPoints == null || objectPoints.isEmpty())
		{
			return;
		}

		final ObjectComposition objectComposition = getObjectComposition(object.getId());
		ObjectPoint objectPoint = objectPoints.stream().filter(findObjectPredicate(objectComposition, object, worldPoint)).findFirst().orElse(null);
		if (objectPoint == null)
		{
			return;
		}

		c.accept(objectPoint);

		savePoints(regionId, objectPoints);
		refresh();
	}

	private void checkObjectPoints(TileObject object)
	{
		final WorldPoint worldPoint = WorldPoint.fromLocalInstance(client, object.getLocalLocation());
		final Set<ObjectPoint> objectPoints = points.get(worldPoint.getRegionID());

		if (objectPoints == null)
		{
			return;
		}

		for (ObjectPoint objectPoint : objectPoints)
		{
			if (worldPoint.getRegionX() == objectPoint.getRegionX()
					&& worldPoint.getRegionY() == objectPoint.getRegionY()
					&& worldPoint.getPlane() == objectPoint.getZ()
					&& objectPoint.getId() == object.getId())
			{
				ObjectComposition objectComposition = client.getObjectDefinition(object.getId());
				if (objectComposition.getImpostorIds() == null)
				{
					// Multiloc names are instead checked in the overlay
					String name = objectComposition.getName();
					if (Strings.isNullOrEmpty(name) || name.equals("null"))
					{
						// was marked, but name has changed
						return;
					}
				}

				var flags =
					(objectPoint.getHull() == Boolean.TRUE ? HF_HULL : 0) |
					(objectPoint.getClickbox() == Boolean.TRUE ? HF_CLICKBOX : 0) |
					(objectPoint.getTile() == Boolean.TRUE ? HF_TILE : 0);
				objects.add(new ColorTileObject(object,
					objectComposition,
					objectPoint.getName(),
					objectPoint.getBorderColor(),
					objectPoint.getFillColor(),
					(byte) flags));
				break;
			}
		}
	}

	private TileObject findTileObject(int x, int y, int id)
	{
		for (TileObject object : client.getTileObjects(x, y))
		{
			if (objectIdEquals(object, id))
			{
				return object;
			}
		}
		return null;
	}

	private boolean objectIdEquals(TileObject tileObject, int id)
	{
		if (tileObject.getId() == id)
		{
			return true;
		}

		// Menu action EXAMINE_OBJECT sends the transformed object id, not the base id, unlike
		// all of the GAME_OBJECT_OPTION actions, so check the id against the impostor ids
		final ObjectComposition comp = client.getObjectDefinition(tileObject.getId());

		if (comp.getImpostorIds() != null)
		{
			for (int impostorId : comp.getImpostorIds())
			{
				if (impostorId == id)
				{
					return true;
				}
			}
		}

		return false;
	}

	private static Predicate<ObjectPoint> findObjectPredicate(ObjectComposition objectComposition, TileObject object, WorldPoint worldPoint)
	{
		// Find the ObjectPoint for the given composition, object, and world point. There are two cases:
		// 1) object is a multiloc, the name may have changed since marking - match from base id
		// 2) not a multiloc, but an object has spawned with an identical name and a different
		//    id as what was originally marked
		return op -> ((op.getId() == -1 || op.getId() == object.getId()) || op.getName().equals(objectComposition.getName()))
			&& op.getRegionX() == worldPoint.getRegionX()
			&& op.getRegionY() == worldPoint.getRegionY()
			&& op.getZ() == worldPoint.getPlane();
	}

	private void savePoints(final int id, final Set<ObjectPoint> points)
	{
		if (points.isEmpty())
		{
			configManager.unsetConfiguration(CONFIG_GROUP, "region_" + id);
		}
		else
		{
			final String json = gson.toJson(points);
			configManager.setConfiguration(CONFIG_GROUP, "region_" + id, json);
		}
	}

	private Set<ObjectPoint> loadPoints(final int id)
	{
		final String json = configManager.getConfiguration(CONFIG_GROUP, "region_" + id);

		if (Strings.isNullOrEmpty(json))
		{
			return null;
		}

		Set<ObjectPoint> points = gson.fromJson(json, new TypeToken<Set<ObjectPoint>>()
		{
		}.getType());
		// Prior to multiloc support the plugin would mark objects named "null", which breaks
		// in most cases due to the specific object being identified being ambiguous, so remove
		// them
		return points.stream()
			.filter(point -> !point.getName().equals("null"))
			.collect(Collectors.toSet());
	}

	private ObjectComposition getObjectComposition(int id)
	{
		ObjectComposition objectComposition = client.getObjectDefinition(id);
		return objectComposition.getImpostorIds() == null ? objectComposition : objectComposition.getImpostor();
	}

	private List<Color> getUsedColors(Function<ObjectPoint, Color> getColor)
	{
		List<Color> colors = new ArrayList<>();
		for (Set<ObjectPoint> regionPoints : points.values())
		{
			for (var p : regionPoints)
			{
				Color c = getColor.apply(p);
				if (c != null && !colors.contains(c))
				{
					colors.add(c);
					if (colors.size() >= 5)
					{
						return colors;
					}
				}
			}
		}
		return colors;
	}

	Color defaultBorder(ColorTileObject obj)
	{
		return MoreObjects.firstNonNull(obj.getBorderColor(), config.markerColor());
	}
}
