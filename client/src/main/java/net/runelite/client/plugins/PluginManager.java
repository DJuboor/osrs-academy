package net.runelite.client.plugins;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLite;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.plugins.config.ConfigPlugin;
import net.runelite.client.plugins.grounditems.GroundItemsPlugin;
import net.runelite.client.plugins.groundmarkers.GroundMarkerPlugin;
import net.runelite.client.plugins.interacthighlight.InteractHighlightPlugin;
import net.runelite.client.plugins.loottracker.LootTrackerPlugin;
import net.runelite.client.plugins.npchighlight.NpcIndicatorsPlugin;
import net.runelite.client.plugins.objectindicators.ObjectIndicatorsPlugin;
import net.runelite.client.plugins.opponentinfo.OpponentInfoPlugin;
import net.runelite.client.plugins.questhelper.QuestHelperPlugin;
import net.runelite.client.plugins.xptracker.XpTrackerPlugin;
import net.runelite.client.plugins.boosts.BoostsPlugin;
import net.runelite.client.plugins.regenmeter.RegenMeterPlugin;
import net.runelite.client.plugins.statusbars.StatusBarsPlugin;
import net.runelite.client.plugins.timersandbuffs.TimersAndBuffsPlugin;
import net.runelite.client.plugins.idlenotifier.IdleNotifierPlugin;

/**
 * academy: RuneLite's PluginManager for the plugins built into this client: each is made by the injector, enabled
 * by its "runelite.&lt;name&gt;plugin" key (its descriptor's enabledByDefault when unset), started and stopped on the
 * EDT and registered on the event bus while active, as RuneLite's does.
 */
@Slf4j
public class PluginManager
{
	/** The RuneLite plugins in this client, in start order. */
	private static final List<Class<? extends Plugin>> BUILTIN = List.of(
		ConfigPlugin.class,
		XpTrackerPlugin.class,
		GroundMarkerPlugin.class,
		GroundItemsPlugin.class,
		LootTrackerPlugin.class,
		QuestHelperPlugin.class,
		NpcIndicatorsPlugin.class,
		ObjectIndicatorsPlugin.class,
		StatusBarsPlugin.class,
		BoostsPlugin.class,
		net.runelite.client.plugins.antidrag.AntiDragPlugin.class,
		net.runelite.client.plugins.combatlevel.CombatLevelPlugin.class,
		net.runelite.client.plugins.inventoryvalue.InventoryValuePlugin.class,
		net.runelite.client.plugins.inventoryviewer.InventoryViewerPlugin.class,
		net.runelite.client.plugins.playeralarm.PlayerAlarmPlugin.class,
		net.runelite.client.plugins.runenergy.RunEnergyPlugin.class,
		RegenMeterPlugin.class,
		net.runelite.client.plugins.inventorytags.InventoryTagsPlugin.class,
		net.runelite.client.plugins.itemprices.ItemPricesPlugin.class,
		net.runelite.client.plugins.itemstats.ItemStatPlugin.class,
		InteractHighlightPlugin.class,
		OpponentInfoPlugin.class,
		TimersAndBuffsPlugin.class,
		net.runelite.client.plugins.poison.PoisonPlugin.class,
		IdleNotifierPlugin.class,
		net.runelite.client.plugins.agility.AgilityPlugin.class,
		net.runelite.client.plugins.fishing.FishingPlugin.class,
		net.runelite.client.plugins.thieving.ThievingPlugin.class,
		net.runelite.client.plugins.implings.ImplingsPlugin.class,
		net.runelite.client.plugins.pyramidplunder.PyramidPlunderPlugin.class,
		net.runelite.client.plugins.mta.MageTrainingArenaPlugin.class,
		net.runelite.client.plugins.party.PartyMarkersPlugin.class,
		net.runelite.client.plugins.party.PartyPanelPlugin.class,
		net.runelite.client.plugins.fightcaves.FightCaveWavesPlugin.class,
		net.runelite.client.plugins.routeplanner.RoutePlannerPlugin.class,
		net.runelite.client.plugins.worldmap.WorldMapPlugin.class,
		net.runelite.client.plugins.zulrah.ZulrahHelperPlugin.class,
		net.runelite.client.plugins.supplytracker.SupplyTrackerPlugin.class,
		net.runelite.client.plugins.woodcutting.WoodcuttingPlugin.class,
		net.runelite.client.plugins.mining.MiningPlugin.class,
		net.runelite.client.plugins.hunter.HunterPlugin.class, // academy: RuneLite's Hunter on this world's traps
		net.runelite.client.plugins.slayer.SlayerPlugin.class,
		net.runelite.client.plugins.skillingtask.SkillingSlayerPlugin.class, // academy: the Skilling master's tasks
		net.runelite.client.plugins.barrows.BarrowsPlugin.class,
		net.runelite.client.plugins.cannon.CannonPlugin.class,
		net.runelite.client.plugins.fairyring.FairyRingPlugin.class,
		net.runelite.client.plugins.pestcontrol.PestControlPlugin.class,
		net.runelite.client.plugins.baminigame.BaMinigamePlugin.class, // academy: BegOSRS's Barbarian Assault plugin
		net.runelite.client.plugins.bacallhighlight.BaCallHighlightPlugin.class, // academy: rugg0064's, beside it
		net.runelite.client.plugins.keyremapping.KeyRemappingPlugin.class,
		net.runelite.client.plugins.worldhopper.WorldHopperPlugin.class,
		net.runelite.client.plugins.questing.QuestingPlugin.class,
		net.runelite.client.plugins.aispectator.AiSpectatorPlugin.class,
		net.runelite.client.plugins.itemcharges.ItemChargePlugin.class,
		net.runelite.client.plugins.itemidentification.ItemIdentificationPlugin.class,
		net.runelite.client.plugins.runepouch.RunepouchPlugin.class,
		net.runelite.client.plugins.xpdrop.XpDropPlugin.class,
		net.runelite.client.plugins.npcunaggroarea.NpcAggroAreaPlugin.class,
		net.runelite.client.plugins.tileindicators.TileIndicatorsPlugin.class,
		net.runelite.client.plugins.droptable.DropTablePlugin.class,
		net.runelite.client.plugins.hiscores.HiscoresPlugin.class,
		net.runelite.client.plugins.cluescrolls.ClueScrollPlugin.class,
		net.runelite.client.plugins.emoteclueitems.EmoteClueItemsPlugin.class, // academy: larsvansoest's Emote Clue Items, on this world's clues
		net.runelite.client.plugins.puzzlesolver.PuzzleSolverPlugin.class,
		net.runelite.client.plugins.runecraft.RunecraftPlugin.class,
		net.runelite.client.plugins.blastfurnace.BlastFurnacePlugin.class,
		net.runelite.client.plugins.skillcalculator.SkillCalculatorPlugin.class,
		net.runelite.client.plugins.bankedexperience.BankedExperiencePlugin.class, // academy: the hub's Banked Experience on this world's bank and recipes
		net.runelite.client.plugins.bankmemory.BankMemoryPlugin.class, // academy: the hub's Bank Memory on this world's bank
		net.runelite.client.plugins.timetracking.TimeTrackingPlugin.class, // academy: RuneLite's Time Tracking on this world's farming
		net.runelite.client.plugins.entityhider.EntityHiderPlugin.class,
		net.runelite.client.plugins.playerindicators.PlayerIndicatorsPlugin.class,
		net.runelite.client.plugins.dungeoneering.DungeoneeringPlugin.class,
		net.runelite.client.plugins.notes.NotesPlugin.class,
		net.runelite.client.plugins.cooking.CookingPlugin.class,
		net.runelite.client.plugins.bugreport.BugReportPlugin.class,
		net.runelite.client.plugins.updates.UpdatesPlugin.class,
		net.runelite.client.plugins.bettershiftdrop.BetterShiftDropPlugin.class,
		net.runelite.client.plugins.escclose.EscClosePlugin.class,
		net.runelite.client.plugins.stretchedmode.StretchedModePlugin.class, // academy: RuneLite's Stretched Mode (rt4.AcademyStretch)
		net.runelite.client.plugins.unlockfps.UnlockFpsPlugin.class, // academy: Unlock FPS (rt4.AcademyFps)
		net.runelite.client.plugins.hd.HdPlugin.class, // academy: HD, in the place of RuneLite's GPU (rt4.AcademyHd)
		net.runelite.client.plugins.camera.CameraPlugin.class, // academy: RuneLite's Camera (rt4.AcademyCamera)
		net.runelite.client.plugins.interfacedebug.InterfaceDebugPlugin.class,
		net.runelite.client.plugins.overheaddebug.OverheadDebugPlugin.class,
		net.runelite.client.plugins.varplog.VarpLogPlugin.class
	);
	private static final String RUNELITE_GROUP = "runelite";

	private final ConfigManager configManager;
	private final EventBus eventBus;
	private final List<Plugin> plugins = new ArrayList<>();
	private final Set<Plugin> activePlugins = new CopyOnWriteArraySet<>();

	public PluginManager(ConfigManager configManager, EventBus eventBus)
	{
		this.configManager = configManager;
		this.eventBus = eventBus;
	}

	public void loadBuiltinPlugins()
	{
		// academy: a plugin the old plugins folder had off starts off, until its own switch is set
		if (rt4.GlobalJsonConfig.instance != null)
		{
			for (String key : LegacyPluginSettings.turnedOff(new java.io.File(rt4.GlobalJsonConfig.instance.pluginsFolder)))
			{
				if (configManager.getConfiguration(RUNELITE_GROUP, key) == null)
				{
					configManager.setConfiguration(RUNELITE_GROUP, key, "false");
				}
			}
		}
		for (Class<? extends Plugin> type : BUILTIN)
		{
			if (type == net.runelite.client.plugins.aispectator.AiSpectatorPlugin.class && !rt4.AcademyAiPlay.on())
			{
				continue; // no AI Spectator where no AI plays (rt4.AcademyAiPlay)
			}
			try
			{
				Plugin plugin = RuneLite.getInstance(type);
				plugins.add(plugin);
				Config config = getPluginConfigProxy(plugin);
				if (config != null)
				{
					configManager.setDefaultConfiguration(config, false);
				}
			}
			catch (RuntimeException | LinkageError e) // academy: one plugin's missing class is that plugin's loss
			{
				log.error("plugin {} not loaded", type.getSimpleName(), e);
			}
		}
	}

	public void startPlugins()
	{
		for (Plugin plugin : plugins)
		{
			if (isPluginEnabled(plugin))
			{
				try
				{
					startPlugin(plugin);
				}
				catch (PluginInstantiationException e)
				{
					log.error("plugin {} not started", plugin.getName(), e);
				}
			}
		}
	}

	public Collection<Plugin> getPlugins()
	{
		return Collections.unmodifiableList(plugins);
	}

	/** The plugin's config proxy: its @Inject field of a Config type (RuneLite finds it by its @Provides method). */
	public Config getPluginConfigProxy(Plugin plugin)
	{
		for (Field f : plugin.getClass().getDeclaredFields())
		{
			if (Config.class.isAssignableFrom(f.getType()) && f.getType().isInterface())
			{
				try
				{
					f.setAccessible(true);
					return (Config) f.get(plugin);
				}
				catch (IllegalAccessException e)
				{
					return null;
				}
			}
		}
		return null;
	}

	public List<Plugin> conflictsForPlugin(Plugin plugin)
	{
		return Collections.emptyList();
	}

	public boolean isPluginEnabled(Plugin plugin)
	{
		PluginDescriptor descriptor = plugin.getClass().getAnnotation(PluginDescriptor.class);
		String value = configManager.getConfiguration(RUNELITE_GROUP, key(plugin));
		return value == null ? descriptor == null || descriptor.enabledByDefault() : Boolean.parseBoolean(value);
	}

	public void setPluginEnabled(Plugin plugin, boolean enabled)
	{
		configManager.setConfiguration(RUNELITE_GROUP, key(plugin), String.valueOf(enabled));
	}

	public boolean isPluginActive(Plugin plugin)
	{
		return activePlugins.contains(plugin);
	}

	public boolean startPlugin(Plugin plugin) throws PluginInstantiationException
	{
		if (activePlugins.contains(plugin))
		{
			return false;
		}
		try
		{
			plugin.startUp();
			eventBus.register(plugin);
		}
		catch (Exception | LinkageError e) // academy: a class the phone lacks stops this plugin, not the rest
		{
			// A partial start can already own overlays or listeners.
			eventBus.unregister(plugin);
			try
			{
				plugin.shutDown();
			}
			catch (Exception | LinkageError cleanup)
			{
				if (cleanup != e) e.addSuppressed(cleanup);
			}
			throw new PluginInstantiationException(e);
		}
		activePlugins.add(plugin);
		eventBus.post(new PluginChanged(plugin, true));
		return true;
	}

	public boolean stopPlugin(Plugin plugin) throws PluginInstantiationException
	{
		if (!activePlugins.remove(plugin))
		{
			return false;
		}
		eventBus.unregister(plugin);
		try
		{
			plugin.shutDown();
		}
		catch (Exception | LinkageError e)
		{
			throw new PluginInstantiationException(e);
		}
		finally
		{
			eventBus.post(new PluginChanged(plugin, false));
		}
		return true;
	}

	private static String key(Plugin plugin)
	{
		return plugin.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
	}
}
