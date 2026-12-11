package content.quest.myarm

import content.data.Quests
import content.quest.myarm.MyArmsBigAdventure.Companion.ADVENTURER
import content.quest.myarm.MyArmsBigAdventure.Companion.AT_ARDOUGNE
import content.quest.myarm.MyArmsBigAdventure.Companion.BABY_ROC
import content.quest.myarm.MyArmsBigAdventure.Companion.BABY_ROC_NPC
import content.quest.myarm.MyArmsBigAdventure.Companion.BACK_TO_ROOF
import content.quest.myarm.MyArmsBigAdventure.Companion.BARNABY_QUEST
import content.quest.myarm.MyArmsBigAdventure.Companion.BROODOO_VICTIM
import content.quest.myarm.MyArmsBigAdventure.Companion.BURNTMEAT
import content.quest.myarm.MyArmsBigAdventure.Companion.DRUNKEN_DWARF
import content.quest.myarm.MyArmsBigAdventure.Companion.GOT_TUBERS
import content.quest.myarm.MyArmsBigAdventure.Companion.HEARD_STORY
import content.quest.myarm.MyArmsBigAdventure.Companion.JAGBAKOBA
import content.quest.myarm.MyArmsBigAdventure.Companion.LEPRECHAUN
import content.quest.myarm.MyArmsBigAdventure.Companion.MURCAILY
import content.quest.myarm.MyArmsBigAdventure.Companion.MUSIC_JOURNEY
import content.quest.myarm.MyArmsBigAdventure.Companion.MY_ARM
import content.quest.myarm.MyArmsBigAdventure.Companion.ON_ROOF
import content.quest.myarm.MyArmsBigAdventure.Companion.QUTIEDOLL
import content.quest.myarm.MyArmsBigAdventure.Companion.SAILED
import content.quest.myarm.MyArmsBigAdventure.Companion.TROLL_CHILD
import content.quest.myarm.MyArmsBigAdventure.Companion.VB_DWARFJOKE
import content.quest.myarm.MyArmsBigAdventure.Companion.setStage
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Direction
import core.game.world.map.Location
import org.rs09.consts.Items

/*
 * The quest's cutscenes, staged in copies of the real regions. Lines are the transcript's; local tiles are this
 * world's (dump.json and npc_spawns.json), with the cutscene-only spots (the adventurer's pot, the ship's deck, the
 * jungle My Arm smashes) placed by the walkthrough's pictures. Animations and spot animations are the cache's
 * MYARM_* ones (4983-5036, 836-857).
 */

private const val KITCHEN_REGION = 11421   // the Stronghold's kitchen (plane 1) and Troll Generals' cave (plane 2)
private const val OUTSIDE_REGION = 11321   // the Stronghold's back door, the roof and the path south-east
private const val PLATEAU_REGION = 11320   // the path's end and the rocks up to Death Plateau
private const val SHIP_REGION = 7500       // the ship at sea (dolphins 18841, deck ladder 18843)
private const val VILLAGE_REGION = 11056   // Tai Bwo Wannai

private const val MY_ARM_ATTACK = 4987
private const val MY_ARM_RUN = 4990
private const val MY_ARM_BREAKING = 4998
private const val BUSH_SHAKE = 5013
private const val DWARF_HIT = 5019
private const val DWARF_ROLL = 5020
private const val GFX_DRAGONLEGS = 836
private const val GFX_BUSH = 839
private const val GFX_DWARF_HIT = 851
private const val GFX_DWARF_ROLL = 852
private const val LEPRECHAUN_SCARED = 5018
private const val BABY_ROC_WALK = 5030
private const val DOLPHIN_JUMP = 5012

private fun Cutscene.say(id: Int, line: String, expr: FacialExpression = FacialExpression.NEUTRAL) = dialogueUpdate(id, expr, line)
private fun Cutscene.me(line: String, expr: FacialExpression = FacialExpression.NEUTRAL) = playerDialogueUpdate(expr, line)
private fun Cutscene.shout(id: Int, line: String, ticks: Int = 3) { getNPC(id)?.let { sendChat(it, line) }; timedUpdate(ticks) }

/** Burntmeat's story: the adventurer in the pot, his dragon armour, and the goutweed he grew. */
class AdventurerCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(KITCHEN_REGION)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                addNPC(BURNTMEAT, 29, 10, Direction.EAST, 1)
                addNPC(ADVENTURER, 31, 10, Direction.WEST, 1)
                teleport(player, 27, 12, 1)
                timedUpdate(3)
            }
            1 -> { moveCamera(27, 7, 400); rotateCamera(30, 10); fadeFromBlack(); timedUpdate(3) }
            2 -> say(ADVENTURER, "You like my armour? If you let me go, I'll let you keep it!", FacialExpression.AFRAID)
            3 -> say(BURNTMEAT, "Nah, silly red metal just hurt troll teeth.")
            4 -> {
                getNPC(BURNTMEAT)?.let { animate(it, MY_ARM_ATTACK) }
                sendGraphics(GFX_DRAGONLEGS, base.transform(31, 9, 1))
                timedUpdate(2)
            }
            5 -> say(BURNTMEAT, "Huh? What dis? You got goutweed here!", FacialExpression.ASKING)
            6 -> say(ADVENTURER, "You can have that too! Just let me go!", FacialExpression.AFRAID)
            7 -> say(BURNTMEAT, "Only place find goutweed is my storeroom. You bin stealing?", FacialExpression.ANGRY)
            8 -> say(ADVENTURER, "No! I-I- I grew that myself!", FacialExpression.AFRAID)
            9 -> say(BURNTMEAT, "What say? Goutweed not grow now. Trolls pick it all.", FacialExpression.ASKING)
            10 -> say(ADVENTURER, "No, no; I grew it.", FacialExpression.AFRAID)
            11 -> say(BURNTMEAT, "Humans grow goutweed? You lying to Burntmeat!", FacialExpression.ANGRY)
            12 -> say(ADVENTURER, "You can get the gout tuber from Tai Bwo Wannai Village. Go there and ask Murcaily. Then you plant it in a farming patch.", FacialExpression.AFRAID)
            13 -> say(BURNTMEAT, "Mmmm. Burntmeat think that sound good. But Burntmeat cook you first.", FacialExpression.HAPPY)
            14 -> say(ADVENTURER, "Oh b...", FacialExpression.AFRAID)
            15 -> end {
                setStage(player, HEARD_STORY)
                val cook = findLocalNPC(player, BURNTMEAT) ?: return@end
                DialogueLabeller.open(player, BurntmeatMyArmDialogue("after_cutscene"), cook)
            }
        }
    }
}

/** Burntmeat's directions to Death Plateau, shown along the way. */
class DirectionsCutscene(player: Player) : Cutscene(player) {
    private val boots = inEquipment(player, Items.CLIMBING_BOOTS_3105) || inInventory(player, Items.CLIMBING_BOOTS_3105)

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(KITCHEN_REGION)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); teleport(player, 30, 16, 1); timedUpdate(3) }
            1 -> { moveCamera(30, 12, 500); rotateCamera(30, 30); fadeFromBlack(); timedUpdate(2) }
            2 -> say(BURNTMEAT, "You go out da north door of my kitchen an' walk all da way down da corridor.")
            3 -> { moveCamera(36, 50, 600); rotateCamera(37, 59); timedUpdate(2) }
            4 -> say(BURNTMEAT, "Turn right at da end, and go down da stairs to da prison where we keep meat fresh.")
            5 -> me("A prison where you keep meat fresh?", FacialExpression.ASKING)
            6 -> say(BURNTMEAT, "Yup. Can't keep people in crates like goutweed, dey go all dead an' smelly. Burntmeat tried it.")
            7 -> me("...")
            8 -> { teleport(player, 37, 58, 0); moveCamera(37, 40, 600, 50); rotateCamera(37, 5); timedUpdate(3) }
            9 -> say(BURNTMEAT, "Walk straight through da prison. Da back door of da Stronghold is at da south end.")
            10 -> me("Okay, so I've gone northwards up the corridor, down the stairs, then southwards through the prison.")
            11 -> say(BURNTMEAT, "Dat is correct. Now you gettin' outside...")
            12 -> { fadeToBlack(); loadRegion(OUTSIDE_REGION); timedUpdate(2) }
            13 -> { teleport(player, 23, 40, 0); moveCamera(20, 38, 700); rotateCamera(36, 5); fadeFromBlack(); timedUpdate(2) }
            14 -> say(BURNTMEAT, "When you outside, you turn left an' go long way south-east along path.")
            15 -> { fadeToBlack(); loadRegion(PLATEAU_REGION); timedUpdate(2) }
            16 -> { teleport(player, 40, 36, 0); moveCamera(36, 34, 700); rotateCamera(43, 42); fadeFromBlack(); timedUpdate(2) }
            17 -> if (boots) say(BURNTMEAT, "At the end, you gotta turn left for Death Plateau. You got da special boots, so you gonna be okay on da rocks there.")
                  else say(BURNTMEAT, "At the end, you gotta turn left for Death Plateau. But watch out for da tricky rocks - maybe you gonna have trouble climbing dem.")
            18 -> if (boots) updateStage(21) else me("How do I get to Death Plateau if I can't climb the rocks?", FacialExpression.ASKING)
            19 -> say(BURNTMEAT, "Burntmeat heard where da humans going on Death Plateau wear funny boots to help climb rocks. Dey get da boots from little dwarf woman wot lives near da plateau. Turn right to go to her house.")
            20 -> updateStage(21)
            21 -> end {
                val cook = findLocalNPC(player, BURNTMEAT) ?: return@end
                DialogueLabeller.open(player, BurntmeatMyArmDialogue("after_directions"), cook)
            }
        }
    }
}

/** My Arm leads the way from the kitchen, through the Troll Generals' cave, up his ladder to the roof. */
class LeadCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(MyArmsBigAdventure.ROOF_LANDING)
        loadRegion(KITCHEN_REGION)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> dialogueUpdate("My Arm leads you through the Troll Stronghold...")
            1 -> {
                fadeToBlack()
                addNPC(MY_ARM, 38, 4, Direction.NORTH, 1)
                teleport(player, 38, 3, 1)
                timedUpdate(2)
            }
            2 -> { moveCamera(34, 2, 500); rotateCamera(38, 10); fadeFromBlack(); getNPC(MY_ARM)?.let { animate(it, MY_ARM_RUN); move(it, 38, 14) }; move(player, 38, 12); timedUpdate(1) }
            3 -> shout(MY_ARM, "Hurry up, ${player.username}!", 4)
            4 -> {
                fadeToBlack()
                getNPC(MY_ARM)?.let { teleport(it, 22, 28, 2) }
                teleport(player, 24, 28, 2)
                timedUpdate(2)
            }
            5 -> { moveCamera(26, 22, 600); rotateCamera(20, 30); fadeFromBlack(); shout(MY_ARM, "Dis is Troll Generals' cave.", 4) }
            6 -> { getNPC(MY_ARM)?.let { move(it, 15, 28) }; move(player, 16, 28); timedUpdate(4) }
            7 -> shout(MY_ARM, "Climb up 'ere.", 3)
            8 -> end {
                setStage(player, ON_ROOF)
            }
        }
    }
}

/** The crossing with Captain Barnaby: to Karamja, or back to Ardougne. */
class ShipCutscene(player: Player, private val toKaramja: Boolean) : Cutscene(player) {
    override fun setup() {
        setExit(if (toKaramja) MyArmsBigAdventure.BRIMHAVEN_DOCK else MyArmsBigAdventure.ARDOUGNE_DOCK)
        loadRegion(SHIP_REGION)
    }

    private fun barnabyScreams() { getNPC(BARNABY_QUEST)?.let { sendChat(it, "Aaaaargh!") } }
    private fun dolphins() { for (x in intArrayOf(25, 26, 31, 35)) getObject(x, 3 + (x % 7))?.let { animateScenery(it, DOLPHIN_JUMP) } }

    override fun runStage(stage: Int) {
        if (!toKaramja) return homeward(stage)
        when (stage) {
            0 -> {
                fadeToBlack()
                addNPC(MY_ARM, 31, 7, Direction.NORTH, 1)
                addNPC(BARNABY_QUEST, 34, 5, Direction.WEST, 1)
                teleport(player, 32, 6, 1)
                player.musicPlayer.unlock(MUSIC_JOURNEY)
                timedUpdate(3)
            }
            1 -> { moveCamera(28, 1, 700); rotateCamera(32, 6); fadeFromBlack(); dolphins(); timedUpdate(2) }
            2 -> dialogueUpdate("My Arm is thinking...")
            3 -> say(MY_ARM, "Urrrgh!", FacialExpression.SAD)
            4 -> me("What?", FacialExpression.ASKING)
            5 -> say(MY_ARM, "My Arm not liking dis.", FacialExpression.SAD)
            6 -> me("What's wrong with your ar... What's wrong with you?", FacialExpression.ASKING)
            7 -> say(MY_ARM, "You ever hear stories of troll sailors or troll pirates?", FacialExpression.ASKING)
            8 -> { barnabyScreams(); me("Um... can't think of any just now.", FacialExpression.THINKING) }
            9 -> say(MY_ARM, "Dat 'cos trolls don't like da sea. We kinda sink.")
            10 -> if (getQuestStage(player, Quests.SWAN_SONG) > 0) me("I'm sure I've met some trolls that lived in the sea. There's a Fishing Colony up in the north-west.")
                  else me("Aren't there... river trolls and sea trolls and things? They seem happy enough in the sea.", FacialExpression.ASKING)
            11 -> say(MY_ARM, "Them not proper trolls. Proper trolls live in mountains.")
            12 -> me("But they look just like land trolls!")
            13 -> say(MY_ARM, "We trolls. Them not trolls. 'Nuff said.", FacialExpression.ANGRY)
            14 -> me("Oh, please yourself!", FacialExpression.ANNOYED)
            15 -> { dolphins(); dialogueUpdate("My Arm is thinking...") }
            16 -> say(MY_ARM, "Are we dere yet?", FacialExpression.ASKING)
            17 -> me("No! Look - no land.", FacialExpression.ANNOYED)
            18 -> { barnabyScreams(); dialogueUpdate("My Arm is thinking...") }
            19 -> say(MY_ARM, "How 'bout now?", FacialExpression.ASKING)
            20 -> me("Still. No. Land.", FacialExpression.ANGRY)
            21 -> dialogueUpdate("My Arm is thinking...")
            22 -> say(MY_ARM, "You gettin' angry with My Arm, huh?", FacialExpression.SAD)
            23 -> me("No, no.")
            24 -> say(MY_ARM, "Is it 'cos I is thick?", FacialExpression.SAD)
            25 -> me("I'm not angry with you.")
            26 -> say(MY_ARM, "Oh, right.")
            27 -> { dolphins(); barnabyScreams(); dialogueUpdate("My Arm is thinking...") }
            28 -> say(MY_ARM, "Are we dere now?", FacialExpression.ASKING)
            29 -> end {
                setStage(player, SAILED)
                val arm = findLocalNPC(player, MyArmsBigAdventure.MY_ARM_BRIMHAVEN) ?: return@end setStage(player, MyArmsBigAdventure.AT_VILLAGE)
                DialogueLabeller.open(player, MyArmDialogue("sick"), arm)
            }
        }
    }

    private fun homeward(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                addNPC(MY_ARM, 31, 7, Direction.NORTH, 1)
                addNPC(BARNABY_QUEST, 34, 5, Direction.WEST, 1)
                teleport(player, 32, 6, 1)
                timedUpdate(3)
            }
            1 -> { moveCamera(28, 1, 700); rotateCamera(32, 6); fadeFromBlack(); timedUpdate(2) }
            2 -> dialogueUpdate("My Arm is thinking...")
            3 -> say(MY_ARM, "Dat captain didn't look very happy to see us again.")
            4 -> me("No, he wasn't.")
            5 -> { barnabyScreams(); dialogueUpdate("My Arm is thinking...") }
            6 -> say(MY_ARM, "What was dat you said to him?", FacialExpression.ASKING)
            7 -> me("I told him he'd better take us back, or else...")
            8 -> say(MY_ARM, "Or else what?", FacialExpression.ASKING)
            9 -> me("Or else I'd let my arm loose on him.")
            10 -> { dolphins(); dialogueUpdate("My Arm is thinking...") }
            11 -> say(MY_ARM, "So... are we dere yet?", FacialExpression.ASKING)
            12 -> dialogueUpdate("Ardougne has never seemed so far away...")
            13 -> end {
                setStage(player, BACK_TO_ROOF)
                val arm = findLocalNPC(player, MyArmsBigAdventure.MY_ARM_ARDOUGNE) ?: return@end
                DialogueLabeller.open(player, MyArmDialogue("go_bank"), arm)
            }
        }
    }
}

/** Da Rumble in da Jungle: My Arm hurries Murcaily along. */
class RampageCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(Location(2782, 3120, 0)) // beside My Arm outside the village
        loadRegion(VILLAGE_REGION)
    }

    private fun arm(): NPC? = getNPC(MY_ARM)
    private fun smash() { arm()?.let { animate(it, MY_ARM_ATTACK); sendGraphics(GFX_BUSH, it.location.transform(0, 1, 0)) } }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                addNPC(MY_ARM, 31, 47, Direction.SOUTH, 0)
                addNPC(MURCAILY, 62, 11, Direction.WEST, 0)
                teleport(player, 61, 12, 0)
                timedUpdate(3)
            }
            1 -> { moveCamera(31, 42, 500); rotateCamera(31, 47); fadeFromBlack(); shout(MY_ARM, "My Arm bored...", 3) }
            2 -> { fadeToBlack(); moveCamera(60, 8, 500); rotateCamera(62, 11); timedUpdate(2) }
            3 -> { fadeFromBlack(); dialogueUpdate("Da Rumble in da Jungle!") }
            4 -> shout(MURCAILY, "What is this noise?")
            5 -> {
                fadeToBlack()
                arm()?.let { teleport(it, 50, 20, 0) }
                moveCamera(46, 16, 500); rotateCamera(50, 21)
                timedUpdate(2)
            }
            6 -> { fadeFromBlack(); smash(); shout(MY_ARM, "Where's da goutweed?") }
            7 -> { addNPC(QUTIEDOLL, 46, 18, Direction.EAST, 0); getNPC(QUTIEDOLL)?.let { move(it, 48, 19) }; timedUpdate(2) }
            8 -> shout(QUTIEDOLL, "Agh - a troll!")
            9 -> { smash(); shout(MY_ARM, "Want goutweed!") }
            10 -> { getNPC(QUTIEDOLL)?.let { sendChat(it, "Eek!"); move(it, 40, 12) }; timedUpdate(3) }
            11 -> { addNPC(MURCAILY, 56, 18, Direction.WEST, 0); getNPCs(MURCAILY).lastOrNull()?.let { move(it, 52, 20); sendChat(it, "Hey!") }; timedUpdate(3) }
            12 -> { getNPCs(MURCAILY).lastOrNull()?.let { sendChat(it, "What are you doing?") }; timedUpdate(3) }
            13 -> shout(MY_ARM, "My Arm want goutweed!")
            14 -> { getNPCs(MURCAILY).lastOrNull()?.let { sendChat(it, "Be careful!") }; timedUpdate(3) }
            15 -> { addNPC(BROODOO_VICTIM, 48, 22, Direction.SOUTH, 0); getNPCs(MURCAILY).lastOrNull()?.let { sendChat(it, "A broodoo man!") }; timedUpdate(3) }
            16 -> { getNPCs(MURCAILY).lastOrNull()?.let { move(it, 60, 14) }; shout(MY_ARM, "Has you got goutweed?") }
            17 -> { getNPC(BROODOO_VICTIM)?.let { face(it, arm()!!); animate(it, 422) }; shout(MY_ARM, "Ow!", 2) }
            18 -> shout(MY_ARM, "Grrr!", 2)
            19 -> {
                arm()?.let { a -> getNPC(BROODOO_VICTIM)?.let { v -> face(a, v); animate(a, MY_ARM_ATTACK); move(v, 44, 26) } }
                timedUpdate(2)
            }
            20 -> { getNPC(BROODOO_VICTIM)?.clear(); arm()?.let { move(it, 52, 21) }; shout(MY_ARM, "Still want goutweed!") }
            21 -> { smash(); addNPC(JAGBAKOBA, 58, 16, Direction.WEST, 0); getNPCs(MURCAILY).lastOrNull()?.let { move(it, 56, 17); sendChat(it, "Jagdakobo - here is the monster!") }; timedUpdate(3) }
            22 -> { getNPC(JAGBAKOBA)?.let { move(it, 53, 20); sendChat(it, "Prepare to die!") }; timedUpdate(3) }
            23 -> shout(MY_ARM, "Where you keep goutweed?")
            24 -> { getNPC(JAGBAKOBA)?.let { face(it, arm()!!); animate(it, 422) }; shout(MY_ARM, "Ow!", 2) }
            25 -> { arm()?.let { a -> getNPC(JAGBAKOBA)?.let { j -> face(a, j); animate(a, MY_ARM_ATTACK); animate(j, 422) } }; timedUpdate(2) }
            26 -> shout(MY_ARM, "You got issues!")
            27 -> { arm()?.let { a -> getNPC(JAGBAKOBA)?.let { j -> animate(a, MY_ARM_ATTACK); move(j, 60, 14) } }; timedUpdate(2) }
            28 -> shout(MY_ARM, "Humans all mental.")
            29 -> { fadeToBlack(); getNPCs(MURCAILY).lastOrNull()?.clear(); moveCamera(58, 8, 500); rotateCamera(62, 11); timedUpdate(2) }
            30 -> { fadeFromBlack(); arm()?.let { teleport(it, 59, 13, 0) }; getNPC(MURCAILY)?.let { animate(it, 860) }; shout(MURCAILY, "Make it go away!") }
            31 -> shout(MURCAILY, "I'll give you anything!")
            32 -> shout(MY_ARM, "My Arm want goutweed!")
            33 -> { getNPC(MURCAILY)?.let { sendChat(it, "Okay, here you go."); move(it, 61, 11) }; timedUpdate(2) }
            34 -> {
                addItemOrDrop(player, Items.HARDY_GOUT_TUBERS_9902)
                setStage(player, GOT_TUBERS)
                sendItemDialogue(player, Item(Items.HARDY_GOUT_TUBERS_9902, 5), "Murcaily has given you lots more hardy gout tubers.")
                timedUpdate(4)
            }
            35 -> end {
                val arm = findLocalNPC(player, MyArmsBigAdventure.MY_ARM_VILLAGE) ?: return@end
                DialogueLabeller.open(player, MyArmDialogue("after_rampage"), arm)
            }
        }
    }
}

/** On the roof: My Arm sees off a drunken dwarf, and the birds notice the farming. */
class RocCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(MyArmsBigAdventure.PATCH_LOC.transform(1, -2, 0))
        loadRegion(OUTSIDE_REGION)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                addNPC(MY_ARM, 13, 49, Direction.SOUTH, 0)
                addNPC(LEPRECHAUN, 10, 37, Direction.NORTH, 0)
                teleport(player, 15, 45, 0)
                timedUpdate(3)
            }
            1 -> { moveCamera(18, 40, 600); rotateCamera(14, 48); fadeFromBlack(); addNPC(DRUNKEN_DWARF, 18, 42, Direction.NORTH_WEST, 0); getNPC(DRUNKEN_DWARF)?.let { move(it, 14, 48) }; timedUpdate(4) }
            2 -> shout(DRUNKEN_DWARF, "'Ello, matey!")
            3 -> shout(MY_ARM, "You a dwarf.")
            4 -> shout(MY_ARM, "You not my matey!")
            5 -> {
                val arm = getNPC(MY_ARM); val dwarf = getNPC(DRUNKEN_DWARF)
                if (arm != null && dwarf != null) { face(arm, dwarf); animate(arm, MY_ARM_ATTACK); visualize(dwarf, DWARF_HIT, GFX_DWARF_HIT) }
                timedUpdate(2)
            }
            6 -> { getNPC(DRUNKEN_DWARF)?.let { visualize(it, DWARF_ROLL, GFX_DWARF_ROLL); sendChat(it, "Aaaargh - matey!"); move(it, 3, 48) }; timedUpdate(3) }
            7 -> {
                getNPC(DRUNKEN_DWARF)?.clear()
                setVarbit(player, VB_DWARFJOKE, 1, true) // the leg he left behind
                addNPC(TROLL_CHILD, 6, 46, Direction.EAST, 0)
                shout(TROLL_CHILD, "Ooh. Food for me?")
            }
            8 -> me("Aww, poor dwarfie. But he's sure to turn up again one of these days - drunken dwarves always keep coming back...")
            9 -> say(MY_ARM, "Uh-oh - I fink da birds noticed us farming...", FacialExpression.AFRAID)
            10 -> { getNPC(TROLL_CHILD)?.clear(); moveCamera(20, 52, 700); rotateCamera(14, 47); shout(MY_ARM, "Akka akka!") }
            11 -> shout(MY_ARM, "Save da goutweed!")
            12 -> { addNPC(BABY_ROC_NPC, 22, 56, Direction.SOUTH_WEST, 0); timedUpdate(2) }
            13 -> { getNPC(LEPRECHAUN)?.let { animate(it, LEPRECHAUN_SCARED) }; shout(LEPRECHAUN, "Heheh - ickle birdie!") }
            14 -> { getNPC(BABY_ROC_NPC)?.let { animate(it, BABY_ROC_WALK); move(it, 15, 48) }; timedUpdate(4) }
            15 -> shout(MY_ARM, "Akka!")
            16 -> me("You're worried about that?", FacialExpression.ASKING)
            17 -> say(MY_ARM, "It gonna eat da goutweed - kill it, quick!", FacialExpression.AFRAID)
            18 -> end {
                setStage(player, BABY_ROC)
                MyArmRocs.ensure(player)
            }
        }
    }
}

/** The fade from the roof to Ardougne dock, where Captain Barnaby meets My Arm. */
class DockCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(MyArmsBigAdventure.ARDOUGNE_DOCK)
        loadRegion(OUTSIDE_REGION)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(3) }
            1 -> end {
                setStage(player, AT_ARDOUGNE)
                val barnaby = findLocalNPC(player, org.rs09.consts.NPCs.CAPTAIN_BARNABY_4974) ?: return@end
                DialogueLabeller.open(player, BarnabyMyArmDialogue(), barnaby)
            }
        }
    }
}

object MyArmTravel {
    fun toArdougneDock(player: Player) = DockCutscene(player).start()
}
