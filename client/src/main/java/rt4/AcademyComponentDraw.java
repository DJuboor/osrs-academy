package rt4;

/**
 * academy: an interface component was drawn at x, y (Cs1ScriptRunner): the academy's windows note where theirs are,
 * and the Interface Debug plugin, while on, labels it.
 */
public final class AcademyComponentDraw {
	/** A component drawn: its index in its parent, the component, where on the canvas. */
	public interface Listener {
		void drawn(int index, Component component, int x, int y);
	}

	/** The Interface Debug plugin's, while it is on. */
	public static volatile Listener debug;

	static void drawn(int index, Component component, int x, int y) {
		AcademyBank.drawn(component, x, y); // where the bank is on screen, for Alt-drag
		AcademyChat.drawn(component, x, y); // where the chat line is, for the "/" commands
		AcademyRuneLiteClient.componentDrawn(component, x, y); // where item slots are, for RuneLite's item overlays
		AcademyExchange.drawn(component, x, y); // where the Grand Exchange window is, for its hover faces
		AcademyGeSearch.drawn(component, x, y); // where the Grand Exchange search is, for its lit rows
		AcademySlayerRewards.drawn(component, x, y); // where the Slayer Rewards window is, for its hover faces
		AcademyMakeX.drawn(component, x, y); // where the Make-X menu is, for its hovered box
		AcademyAnvil.drawn(component, x, y); // where the anvil is, for its hovered cell
		AcademyEquipStats.drawn(component, x, y); // where the OSRS windows over 667, 102, 762 and 671 are
		AcademyBankWorn.drawn(component, x, y);
		AcademyFamiliar.drawn(component, x, y);
		AcademyRunePouchWindow.drawn(component, x, y); // where the rune pouch and seed vault windows are
		AcademySeedVault.drawn(component, x, y);
		AcademyQuesting.drawn(component, x, y); // where the Questing windows are, for their lit buttons and lists
		AcademyGroupFinder.drawn(component, x, y); // where the Group Finder is, for its lit buttons and list
		AcademyClanTab.drawn(component, x, y); // where the clan tab's Group Finder button is, for its hover
		AcademyKiln.drawn(component, x, y); // where the Stealing Creation kiln's window is, for its lit cells
		AcademyJewelleryBox.drawn(component, x, y); // where the jewellery box window is, for its hovered places
		AcademyDiary.drawn(component, x, y); // where the quest tab's pages are, for their hovers
		AcademyCollectionLog.drawn(component, x, y); // where the collection log is, for its hovers and scrollbars
		AcademyXpOrb.drawn(component, x, y); // where the XP button is, for its hovered face
		AcademyLogout.drawn(component, x, y); // where the Logout tab is, for the World Switcher's scrollbar
		AcademyQuickPrayers.drawn(component, x, y); // where the quick-prayer setup's Done is, for its hovered face
		AcademyCollectBox.drawn(component, x, y); // where the collection box is, for its hovered buttons
		AcademyLootingBag.drawn(component, x, y); // where the looting bag's Check is, for its scrolling grid
		AcademyToolbelt.drawn(component, x, y); // where the toolbelt's panel and button are
		AcademyPortalNexus.drawn(component, x, y); // where the Portal Nexus window is, for its hovers and lists
		AcademyHouseViewer.drawn(component, x, y); // where the House Viewer is, for its drag and hovers
		AcademySkillHover.drawn(component, x, y); // where the skill tooltip and the Skills tab are
		AcademyGuideMode.drawn(component, x, y); // where the party panel's Guide Mode row is, for its tooltip
		Listener l = debug;
		if (l != null) {
			try {
				l.drawn(index, component, x, y);
			} catch (RuntimeException e) { // a plugin's fault is not the frame's: its hook goes, said once
				debug = null;
				e.printStackTrace();
			}
		}
	}

	private AcademyComponentDraw() {
	}
}
