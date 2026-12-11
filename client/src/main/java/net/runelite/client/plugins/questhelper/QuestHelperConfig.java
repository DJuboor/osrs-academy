package net.runelite.client.plugins.questhelper;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

/** academy: RuneLite Quest Helper's settings that its port uses (its own names and defaults). */
@ConfigGroup(QuestHelperConfig.GROUP)
public interface QuestHelperConfig extends Config
{
	String GROUP = "questhelper";

	@ConfigItem(keyName = "showOverlay", name = "Display step overlay", description = "Show the current step in a box over the game.", position = 0)
	default boolean showOverlay()
	{
		return true;
	}

	@ConfigItem(keyName = "showMiniMapArrow", name = "Display minimap arrow", description = "Point at the step's target on the minimap.", position = 1)
	default boolean showMiniMapArrow()
	{
		return true;
	}

	@ConfigItem(keyName = "showWorldArrow", name = "Display arrow over target", description = "Draw an arrow above the step's target in the world.", position = 2)
	default boolean showWorldArrow()
	{
		return true;
	}

	@ConfigItem(keyName = "highlightDialogue", name = "Highlight dialogue options", description = "Show the step's dialogue options in the highlight colour.", position = 3)
	default boolean highlightDialogue()
	{
		return true;
	}

	@ConfigItem(keyName = "targetOverlayColor", name = "Color of target overlay", description = "Change the colour which target NPCs/Objects will be highlighted with", position = 4)
	default Color targetOverlayColor()
	{
		return Color.CYAN;
	}

	@ConfigItem(keyName = "textHighlightColor", name = "Text highlight colour", description = "Change the colour of dialogue options to choose", position = 5)
	default Color textHighlightColor()
	{
		return Color.BLUE;
	}

	/** Quest Helper's "Filters" dropdown, on what this world's quest list says (no quest types or members flags). */
	enum QuestFilter
	{
		SHOW_ALL("Show all"),
		WITH_GUIDE("With a guide"),
		IMPLEMENTED("Playable here");

		private final String name;

		QuestFilter(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	/** Quest Helper's "Ordering" dropdown: its A - Z and Z - A, and the quests by state (this port's old order). */
	enum QuestOrdering
	{
		A_TO_Z("A - Z"),
		Z_TO_A("Z - A"),
		BY_STATE("Quest state");

		private final String name;

		QuestOrdering(String name)
		{
			this.name = name;
		}

		@Override
		public String toString()
		{
			return name;
		}
	}

	@ConfigItem(keyName = "orderListBy", name = "Quest order", description = "Configures which way to order the quest list", position = 6)
	default QuestOrdering orderListBy()
	{
		return QuestOrdering.A_TO_Z;
	}

	@ConfigItem(keyName = "filterListBy", name = "Filter", description = "Configures what to filter in the quest list", position = 7)
	default QuestFilter filterListBy()
	{
		return QuestFilter.IMPLEMENTED; // academy: the list opens on the quests this world can play (all of them one dropdown away)
	}

	@ConfigItem(keyName = "showCompletedQuests", name = "Show Completed Quests", description = "Will include completed quests in the other filter(s) that are chosen", position = 8)
	default boolean showCompletedQuests()
	{
		return false;
	}

	enum NpcHighlightStyle
	{
		NONE,
		OUTLINE,
		CONVEX_HULL,
		TILE
	}

	enum InventoryItemHighlightStyle
	{
		NONE,
		SQUARE,
		OUTLINE,
		FILLED_OUTLINE
	}

	@ConfigItem(keyName = "showSymbolOverlay", name = "Display icons on NPCs and objects", description = "Choose whether NPCs should have icons marking them as the current target or not", position = 9)
	default boolean showSymbolOverlay()
	{
		return true;
	}

	@ConfigItem(keyName = "highlightStyleNpcs", name = "Highlight style NPCs", description = "Choose the highlight style of the target NPCs", position = 10)
	default NpcHighlightStyle highlightStyleNpcs()
	{
		return NpcHighlightStyle.OUTLINE;
	}

	@ConfigItem(keyName = "highlightStyleInventoryItems", name = "Highlight style inventory items", description = "Choose the highlight style of the target inventory items", position = 11)
	default InventoryItemHighlightStyle highlightStyleInventoryItems()
	{
		return InventoryItemHighlightStyle.FILLED_OUTLINE;
	}

	@ConfigItem(keyName = "outlineThickness", name = "Outline thickness", description = "Choose the thickness of target model outlines", position = 12)
	default int outlineThickness()
	{
		return 4;
	}

	@ConfigItem(keyName = "outlineFeathering", name = "Outline feathering", description = "Choose how the model outline is faded out", position = 13)
	default int outlineFeathering()
	{
		return 4;
	}

	@ConfigItem(keyName = "showWorldMapPoint", name = "Display world map point", description = "Choose whether the arrow & icon of your current step should be visible on the world map.", position = 14)
	default boolean showWorldMapPoint()
	{
		return true;
	}
}
