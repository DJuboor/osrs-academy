package net.runelite.client.plugins.aispectator;

import java.awt.Color;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.Range;
import net.runelite.client.ui.overlay.OverlayPosition;

@ConfigGroup(AiSpectatorConfig.GROUP)
public interface AiSpectatorConfig extends Config
{
	String GROUP = "aispectator";

	@ConfigSection(name = "Clicks", description = "Where your AI clicks.", position = 0)
	String clicks = "clicks";

	@ConfigSection(name = "Path", description = "The route your AI is walking.", position = 1)
	String path = "path";

	@ConfigSection(name = "Panel", description = "The status, controls and stats panel.", position = 2)
	String panel = "panel";

	@ConfigSection(name = "More", description = "Its narration over your head, item changes and the danger alert.", position = 3)
	String more = "more";

	@ConfigSection(name = "Agents", description = "Watching your characters an AI is playing (the Agents panel lists them).", position = 4)
	String agents = "agents";

	@ConfigItem(keyName = "showClicks", name = "Show clicks", description = "The game's click cross where your AI clicks, and its target outlined.", position = 0, section = clicks)
	default boolean showClicks()
	{
		return true;
	}

	@ConfigItem(keyName = "clickLabels", name = "Label clicks", description = "A floating label with the option and target (\"Chop down Willow\").", position = 1, section = clicks)
	default boolean clickLabels()
	{
		return true;
	}

	@ConfigItem(keyName = "labelWalks", name = "Label walks", description = "Label each walk click too (\"Walk here\").", position = 2, section = clicks)
	default boolean labelWalks()
	{
		return false;
	}

	@Alpha
	@ConfigItem(keyName = "targetColor", name = "Target outline", description = "The outline of what your AI clicked.", position = 3, section = clicks)
	default Color targetColor()
	{
		return new Color(255, 48, 48, 220);
	}

	@Alpha
	@ConfigItem(keyName = "labelColor", name = "Label colour", description = "The floating label's text.", position = 4, section = clicks)
	default Color labelColor()
	{
		return new Color(255, 255, 255, 255);
	}

	@ConfigItem(keyName = "showPath", name = "Show path", description = "The route your AI is walking, dotted on the ground.", position = 0, section = path)
	default boolean showPath()
	{
		return true;
	}

	@Alpha
	@ConfigItem(keyName = "pathColor", name = "Path colour", description = "The dotted line and its waypoint circles.", position = 1, section = path)
	default Color pathColor()
	{
		return new Color(255, 255, 0, 200);
	}

	@Alpha
	@ConfigItem(keyName = "destinationColor", name = "Destination outline", description = "The line around the destination tile.", position = 2, section = path)
	default Color destinationColor()
	{
		return new Color(255, 255, 0, 255);
	}

	@Alpha
	@ConfigItem(keyName = "destinationFill", name = "Destination fill", description = "The destination tile's fill.", position = 3, section = path)
	default Color destinationFill()
	{
		return new Color(255, 255, 0, 50);
	}

	@ConfigItem(keyName = "transportLabels", name = "Label transports", description = "Name the next ladder, door or teleport on the way (\"Climb-up Ladder\").", position = 4, section = path)
	default boolean transportLabels()
	{
		return true;
	}

	@ConfigItem(keyName = "pathOnMinimap", name = "Path on minimap", description = "The route faintly on the minimap, its destination flagged.", position = 5, section = path)
	default boolean pathOnMinimap()
	{
		return true;
	}

	@ConfigItem(keyName = "showPanel", name = "Show panel", description = "Status, time played, what your AI is doing and its stats; Pause / Resume / Stop while the mouse is over it.", position = 0, section = panel)
	default boolean showPanel()
	{
		return true;
	}

	@ConfigItem(keyName = "streamerMode", name = "Streamer mode", description = "Status, time and stats only: no narration and no Pause / Resume / Stop, even under the mouse.", position = 1, section = panel)
	default boolean streamerMode()
	{
		return false;
	}

	@ConfigItem(keyName = "panelPosition", name = "Panel position", description = "Where the panel sits (Alt-drag moves it too).", position = 2, section = panel)
	default OverlayPosition panelPosition()
	{
		return OverlayPosition.TOP_LEFT;
	}

	@Range(max = 255)
	@ConfigItem(keyName = "panelOpacity", name = "Panel opacity", description = "The panel's background, 0 (clear) to 255.", position = 3, section = panel)
	default int panelOpacity()
	{
		return 190;
	}

	@ConfigItem(keyName = "showTitle", name = "Show title", description = "\"AI\" before the status.", position = 4, section = panel)
	default boolean showTitle()
	{
		return false;
	}

	@ConfigItem(keyName = "alwaysShowControls", name = "Always show controls", description = "Pause / Resume and Stop always, not only while the mouse is over the panel.", position = 5, section = panel)
	default boolean alwaysShowControls()
	{
		return false;
	}

	@Range(max = 3)
	@ConfigItem(keyName = "narrationLines", name = "Narration lines", description = "Your AI's last lines (what it says it is doing), newest first, one line each; the goal shows under the mouse.", position = 6, section = panel)
	default int narrationLines()
	{
		return 1;
	}

	@ConfigItem(keyName = "showStats", name = "Show stats", description = "XP and XP/h of the top skills, kills and loot this session.", position = 7, section = panel)
	default boolean showStats()
	{
		return true;
	}

	@Range(min = 1, max = 8)
	@ConfigItem(keyName = "topSkills", name = "Skills shown", description = "How many skills the stats list, the most XP first.", position = 8, section = panel)
	default int topSkills()
	{
		return 3;
	}

	@ConfigItem(keyName = "hideLootValue", name = "Hide loot value", description = "Leave the loot's worth off the panel.", position = 9, section = panel)
	default boolean hideLootValue()
	{
		return false;
	}

	@ConfigItem(keyName = "overheadSay", name = "Narration overhead", description = "Your AI's newest line above your character, as overhead chat.", position = 0, section = more)
	default boolean overheadSay()
	{
		return true;
	}

	@ConfigItem(keyName = "itemChanges", name = "Item changes", description = "+N / -N item icons by the inventory as items come and go.", position = 1, section = more)
	default boolean itemChanges()
	{
		return true;
	}

	@ConfigItem(keyName = "dangerAlert", name = "Danger alert", description = "Flash the panel with your AI's last action when hitpoints run low.", position = 2, section = more)
	default boolean dangerAlert()
	{
		return true;
	}

	@Range(min = 5, max = 95)
	@ConfigItem(keyName = "dangerPercent", name = "Danger below (%)", description = "Hitpoints under this share of your most count as danger.", position = 3, section = more)
	default int dangerPercent()
	{
		return 40;
	}

	@ConfigItem(keyName = "previousAgent", name = "Watch previous", description = "Watch the character an AI plays before the one you watch, in the Agents panel's order.", position = 0, section = agents)
	default Keybind previousAgent()
	{
		return new Keybind(KeyEvent.VK_UP, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
	}

	@ConfigItem(keyName = "nextAgent", name = "Watch next", description = "Watch the character an AI plays after the one you watch, in the Agents panel's order.", position = 1, section = agents)
	default Keybind nextAgent()
	{
		return new Keybind(KeyEvent.VK_DOWN, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
	}
}
