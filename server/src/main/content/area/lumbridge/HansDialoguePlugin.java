package content.area.lumbridge;

import core.game.dialogue.DialoguePlugin;
import core.game.dialogue.FacialExpression;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.link.IronmanMode;
import core.game.world.map.zone.ZoneBorders;
import core.plugin.Initializable;
import core.game.node.entity.player.Player;

import static core.tools.DialogueConstKt.END_DIALOGUE;


/**
 * Represents the dialogue plugin used for the hans npc.
 */
@Initializable
public final class HansDialoguePlugin extends DialoguePlugin {

	private int[] timePlayed = new int[3];
	private int joinDateDays;
	private boolean inStartDungeon;

	/**
	 * Constructs a new {@code HansDialoguePlugin} {@code Object}.
	 */
	public HansDialoguePlugin() {
		/**
		 * empty.
		 */
	}

	/**
	 * Constructs a new {@code HansDialoguePlugin} {@code Object}.
	 * @param player the player.
	 */
	public HansDialoguePlugin(Player player) {
		super(player);
	}

	@Override
	public DialoguePlugin newInstance(Player player) {
		return new HansDialoguePlugin(player);
	}

	@Override
	public boolean open(Object... args) {
		npc = (NPC) args[0];
		interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "Hello. What are you doing here?");
		stage = 0;
		if (new ZoneBorders(2528, 5004, 2520, 4997).insideBorder(player.getLocation())) {
			inStartDungeon = true;
		}
		return true;
	}

	@Override
	public boolean handle(int interfaceId, int buttonId) {

		if (inStartDungeon && stage == 0) {
			stage = 1;
			buttonId = 4;
		}

		switch (stage) {
			case 0:
				mainOptions();
				break;
			case 1:
				switch (buttonId) {
					case 1:
						interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "Who, the Duke? He's in his study, on the first floor.");
						stage = 50;
						break;
					case 2:
						end();
						//TODO:
						// Face the player and walk away from them (like moon walking?).
						// After a moment, return to normal pathing associated with HansNPC.java
						npc.sendChat("Help! Help!");
						break;
					case 3:
						interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "You are in Lumbridge Castle.");
						stage = 50;
						break;
					case 4:
						interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "I've been patrolling this castle for years!");
						stage = 41;
						break;
					case 5: //About Iron Man mode...
						if (player.getIronmanManager().isIronman()) {
							npc("Your ironman mode is: " + player.getIronmanManager().getMode().name().toLowerCase());
							stage = 124;
						} else {
							interpreter.sendOptions("Select an Option", "I would like to be an Iron Man.", "What is an Iron Man?", "Go Back...");
							stage = 110;
						}
						break;
				}
				break;
			case 10:
				switch (buttonId) {
					case 1:
						//Have you been here as long as me?
						interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "I've been patrolling this castle for years!");
						stage = 41;
						break;
					case 2:
						npc("Your current XP rate is: " + player.getSkills().experienceMultiplier);
						stage = 11;
						break;
					case 3:
						//About Iron Man Mode...
						if (player.getIronmanManager().isIronman()) {
							npc("Your ironman mode is: " + player.getIronmanManager().getMode().name().toLowerCase());
							stage = 50;
						} else {
							interpreter.sendOptions("Select an Option", "I would like to be an Iron Man.", "What is an Iron Man?", "Go Back...");
							stage = 110;
						}
						break;
					case 4:
						interpreter.sendDialogue("Randoms are now permanently enabled. This option to be removed","at a later date.");
						stage = END_DIALOGUE;
						break;
					case 5: // Go back
						interpreter.sendOptions("Select an Option", "I'm looking for whoever is in charge of this place.", "I have come to kill everyone in this castle!", "I don't know. I'm lost. Where am I?", "More Options...");
						stage = 1;
						break;
				}
				break;

			case 11:
				if (player.getSkills().experienceMultiplier == 5.0) {
					player.newPlayer = player.getSkills().getTotalLevel() < 50;
					options("Change xp rate", "Nevermind.");
					stage++;
				} else {
					npc("Have a great day!");
					stage = 131;
				}
				break;
			case 12:
				switch(buttonId){
					case 1:
						if(player.getAttributes().containsKey("permadeath")){
							options("1.0x", "2.5x", "Stay 5.0x", "(HCIM Only) 10x");
						} else {
							options("1.0x", "2.5x", "Stay 5.0x");
						}
						stage++;
						break;
					case 2:
						npc(FacialExpression.LAUGH, "Haha, alright then!");
						stage = 50;
						break;
				}
				break;
			case 13:
				switch(buttonId){
					case 1:
						if(player.newPlayer) {
							player.getSkills().experienceMultiplier = 1.0; platform.scaling.XpRate.send(player);
							stage = 14;
						} else {
							stage = 15;
							break;
						}
						break;
					case 2:
						if(player.newPlayer){
							player.getSkills().experienceMultiplier = 2.5; platform.scaling.XpRate.send(player);
							stage = 14;
						} else {
							stage = 15;
						}
						break;
					case 3:
						playerl(FacialExpression.FRIENDLY, "I'd rather stay 5x, thank you.");
						stage = END_DIALOGUE;
						return true;
					case 4:
						if (player.newPlayer) {
							player.getSkills().experienceMultiplier = 10.0; platform.scaling.XpRate.send(player);
							stage = 14;
						} else {
							stage = 15;
						}
						break;					
				}
				npc("One moment, please...");
				break;
			case 14:
				npc("Tada, your xp rate is now " + player.getSkills().experienceMultiplier);
				stage = 131;
				break;
			case 15:
				npc("Sorry, only new accounts can select 2.5x.");
				stage = 131;
				break;
				//Have you been here as long as me?
			case 41:
				interpreter.sendDialogues(player, FacialExpression.THINKING, "You must be old then?");
				stage++;
				break;
			case 42:
				interpreter.sendDialogues(npc, FacialExpression.LAUGH, "Haha, you could say I'm quite the veteran of these lands.", "Yes, I've been here a fair while...");
				stage++;
				break;
			case 43: //mixing OSRS here
				interpreter.sendDialogues(player, FacialExpression.ASKING, "Can you tell me how long I've been here?");
				stage++;
				break;
			case 44:
				if (!inStartDungeon) {
					int played = platform.scaling.Telemetry.Companion.played(player); // academy: the account's real time played, as OSRS's Hans tells it
					interpreter.sendDialogues(npc, FacialExpression.FRIENDLY, "Ahh, I see all the newcomers arriving in Lumbridge, ","fresh-faced and eager for adventure. I remember you...", "You've spent " + played / 86400 + " days, " + played % 86400 / 3600 + " hours, " + played % 3600 / 60 + " minutes in the world.");
				} else {
					interpreter.sendDialogues(npc, FacialExpression.FRIENDLY, "Ahh, I see all the newcomers arriving in Lumbridge, ","fresh-faced and eager for adventure.", "But this is the first time meeting you...");
				}
				stage = 50;
				break;
				//TODO:
			/*case 45:
				getTimePlayed();

				//The text:
				//NOTE: it splits the text in different spots if the hours/minutes/days are 0 (because 0 days sounds weird, so it doesn't show it).

				//You've spent [amount] days, [amount] hours, [amount] minutes in the world (NEXT LINE) since you arrived [amount] days ago.
				//You've spent [amount] (days/hours), [amount] (hours/minutes) in the world since (NEXT LINE) you arrived [amount] days ago.
				//You've spent [amount] (days/hours/minutes) in the world since you arrived (NEXT LINE) [amount] days ago.
			*/

			//Closing Chat
			case 50:
				end();
				break;

			//About Iron Man Mode...
			case 100:
				switch (buttonId) {
					case 1: //no longer want to be iron: a fallen Hardcore, now a Standard, may too
						if (player.getIronmanManager().getMode() == IronmanMode.GROUP) {
							interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "A Group Iron Man stays in their group:", "I can't remove your status.");
							stage = 50;
							break;
						}
						interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "If I remove your Iron Man status, it is gone for good:", "you will never be able to become an Iron Man again.");
						stage = 101;
						break;
					case 2: //change ironman mode
						if (player.getSavedData().getActivityData().getHardcoreDeath() == true) {
							interpreter.sendDialogues(npc, FacialExpression.GUILTY, "Sorry, but you've fallen as a Hardcore Iron Man", "already. It would be unfair for those with other", " restrictions if your status were to be changed!");
							stage = 50;
							break;
						}
						if (player.getIronmanManager().getMode() == IronmanMode.GROUP) {
							interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "A Group Iron Man stays in their group:", "I can't change your mode.");
							stage = 50;
						} else if (player.getIronmanManager().canStepDownTo(IronmanMode.STANDARD)) {
							interpreter.sendOptions("Select a Mode", "Standard", "Nevermind.");
							stage = 150;
						} else {
							interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "A Standard Iron Man can only leave the mode, not change it.", "Iron Man modes are chosen as you leave Tutorial Island.");
							stage = 50;
						}
						break;
					case 3: // What is Iron Man Mode?
						interpreter.sendDialogues(player, FacialExpression.ASKING,"What is an Iron Man?");
						stage = 120;
						break;
					case 4: //Go back.
						mainOptions();
						break;
				}
				break;
			case 101:
				interpreter.sendOptions("Remove your Iron Man status?", "Yes, remove it for good.", "No, I'll stay an Iron Man.");
				stage = 102;
				break;
			case 102:
				if (buttonId == 1 && player.getIronmanManager().stepDown(IronmanMode.NONE)) {
					interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "I have removed your Iron Man status.");
					player.sendMessage("Your Iron Man status has been removed.");
					stage = 50;
				} else {
					end();
				}
				break;
			case 110:
				switch (buttonId) {
					case 1: //I would like to be an Iron Man: chosen only as Tutorial Island ends
						interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "Iron Man modes are chosen as you leave Tutorial Island.", "I can't make you an Iron Man now.");
						stage = 50;
						break;
					case 2: // What is Iron Man Mode?
						player("What is an Iron Man?");
						stage = 120;
						break;
					case 3: //Go back.
						mainOptions();
						break;
				}
				break;

			//What is an Iron Man?
			case 120:
				interpreter.sendDialogues(npc, FacialExpression.NEUTRAL,"An Iron Man account is a style of playing where players", "are completely self-sufficient.");
				stage++;
				break;
			case 121:
				interpreter.sendDialogues(npc, FacialExpression.NEUTRAL,"A Standard Ironman does not receive items or", "assistance from other players. They cannot trade, stake,", "receive PK loot, scavenge dropped items, nor play", "certain minigames.");
				stage++;
				break;
			case 122:
				interpreter.sendDialogues(npc, FacialExpression.NEUTRAL,"In addition to Standard Ironman restrictions,", "<col=8A0808>Hardcore</col> Ironmen only have one life. In the event of","a dangerous death, a player will be downgraded to a", "Standard Ironman, and their stats frozen on the hiscores.");
				stage++;
				break;
			case 123:
				interpreter.sendDialogues(npc, FacialExpression.NEUTRAL,"For the ultimate challenge, players who choose the", "<col=ECEBEB>Ultimate</col> Ironman mode cannot use banks, nor", "retain any items on death in dangerous areas.");
				stage = 125;
				break;
			case 125:
				interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "<col=1F459B>Group</col> Ironmen play as a group of two to five.", "They may trade, share drops and assist each other,", "and share a group storage beside their bank. With", "everyone else, the Standard Ironman rules hold.");
				stage = 124;
				break;
			case 124:
				if (player.getIronmanManager().isIronman()) {
					interpreter.sendOptions("Select an Option", "I no longer want to be an Iron Man", "I'd like to change my Iron Man mode", "What is an Iron Man?", "Go Back.");
					stage = 100;
				} else {
					interpreter.sendOptions("Select an Option", "I would like to be an Iron Man.", "What is an Iron Man?", "Go Back...");
					stage = 110;
				}
				break;

			case 131:
				end();
				break;
			//Change Iron man mode dialogue/code: a step down to Standard only
			case 150:
				if (buttonId == 1 && player.getIronmanManager().stepDown(IronmanMode.STANDARD)) {
					interpreter.sendDialogues(npc, FacialExpression.NEUTRAL, "I have changed your Iron Man mode to:", "Standard Ironman mode.");
					player.sendMessage("Your Iron Man status has been changed.");
					stage = 50;
				} else {
					end();
				}
				break;


			//About XP Multiplier
			case 200:
				interpreter.sendOptions("Select an Option", "Set my experience rate to 10x", "Nevermind.");
				stage++;
				break;
			case 201:
				switch (buttonId) {
					case 1:
						interpreter.sendDialogues(npc, FacialExpression.FRIENDLY, "Tada! Your experience rate is now 10x.", "Happy Scaping!");
						player.getSkills().experienceMultiplier = 10.0; platform.scaling.XpRate.send(player);
						stage = 50;
						break;
					case 2:
					    end();
						break;
				}
				break;
		}

		return true;
	}

	/**
	 * The opening menu: OSRS's four, and Iron Man mode.
	 */
	private void mainOptions() {
		interpreter.sendOptions("Select an Option", "I'm looking for whoever is in charge of this place.", "I have come to kill everyone in this castle!", "I don't know. I'm lost. Where am I?", "Have you been here as long as me?", "About Iron Man mode...");
		stage = 1;
	}

	@Override
	public int[] getIds() {
		return new int[] { 0 };
	}
}
