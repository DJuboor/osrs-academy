package content.quest.recipefordisaster

import content.data.Quests
import core.api.*
import core.game.component.Component
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import java.util.Random

/**
 * Recipe for Disaster (2006): the hundredth quest. The Lumbridge Cook recreates his ancestor's banquet for the secret
 * council and frees the Culinaromancer instead; Aris freezes the dining room in time, and each council member is
 * protected by their own dish before the Culinaromancer is followed into his portal and finished.
 *
 * One quest-list entry covers the whole quest. The main stage runs the Cook's part, the frozen room and the portal;
 * the eight free-order subquests are saved attributes (one per guest, see [Guest]), each with its own progress number
 * and 100 for freed. Every subquest pays a quest point as it is freed (counted by [getPartialQuestPoints]); the
 * tenth comes with the Culinaromancer. The Culinaromancer's Chest in the castle cellar opens a tier per part done.
 *
 * Sources: the 2009-02 wiki articles (the quest and each subquest), the OSRS wiki transcripts for the wording (the
 * same quest; the 2009 lines are unchanged apart from the Selim branch, which is OSRS-only and left out).
 */
@Initializable
class RecipeForDisaster : Quest(Quests.RECIPE_FOR_DISASTER, 102, 101, 1, 0, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        /** The quest's config: varbit 1850 drives the quest list, the chest in the cellar, and Aris and the portal in the castle. */
        const val VARBIT = 1850
        const val VARBIT_COMPLETE = 5

        // Main stages
        const val STARTED = 10       // the Cook wants an eye of newt, a Dirty Blast, a rotten tomato and a Greenman's ale
        const val COOK_DONE = 20     // Another Cook's Quest: go and look at the feast in the dining room
        const val FROZEN = 30        // Tempus Cessit: the dining room is frozen, the guests can be inspected and fed
        const val PORTAL = 40        // all eight freed: time restarted, the Culinaromancer fled through his portal
        const val COMPLETE = 100

        const val FREED = 100        // a guest's attribute at this value: protected and teleported away
        const val ATTR_FIGHT = "/save:rfd:fight"          // bosses beaten in the Culinaromancer's dimension, 0..5
        const val ATTR_COOK_RECALLED = "/save:rfd:cook-recalled"  // the Cook's "you were incredible" talk happened once

        val FINAL_BOSSES = intArrayOf(NPCs.AGRITH_NA_NA_3493, NPCs.FLAMBEED_3494, NPCs.KARAMEL_3495, NPCs.DESSOURT_3496, NPCs.GELATINNOTH_MOTHER_3497)

        fun stage(player: Player) = getQuestStage(player, Quests.RECIPE_FOR_DISASTER)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.RECIPE_FOR_DISASTER, stage) }
        fun frozen(player: Player) = stage(player) >= FROZEN
        fun freedCount(player: Player) = Guest.values().count { it.freed(player) }
        fun allFreed(player: Player) = freedCount(player) == Guest.values().size

        /** Cook's Assistant and Cooking 10. */
        fun canStart(player: Player) = hasRequirement(player, QuestReq(QuestRequirements.COOK_ASSIST), false) && getStatLevel(player, Skills.COOKING) >= 10

        /**
         * The Culinaromancer's Chest tier (0 closed): one for the Cook's part, one per freed guest and one for the
         * Culinaromancer, ten in all. The chest itself falls back to quest points for players who never started, unless
         * world.rfd_chest_needs_quest: then it is there, as in OSRS, from the feast that freezes and not before.
         */
        fun chestUnlocked(player: Player) = stage(player) >= if (core.ServerConstants.RFD_CHEST_NEEDS_QUEST) FROZEN else COOK_DONE
        fun chestTier(player: Player): Int {
            if (!chestUnlocked(player)) return 0
            return 1 + freedCount(player) + if (stage(player) >= COMPLETE) 1 else 0
        }

        fun unlockMusic(player: Player, name: String) {
            MusicEntry.getSongs().values.firstOrNull { it.name.equals(name, true) }?.let { player.musicPlayer.unlock(it.id, false) }
        }

        /** A subquest's reward scroll: one quest point now, the experience, the chest's next tier. */
        fun completeSubquest(player: Player, title: String, rewards: List<String>, xp: Map<Int, Double>) {
            for (i in 0 until 18) if (i != 9 && i != 3 && i != 6) setInterfaceText(player, "", Components.QUEST_COMPLETE_SCROLL_277, i)
            player.questRepository.incrementPoints(1)
            player.questRepository.syncronizeTab(player)
            xp.forEach { (skill, amount) -> rewardXP(player, skill, amount) }
            player.interfaceManager.open(Component(Components.QUEST_COMPLETE_SCROLL_277))
            setInterfaceText(player, "${player.questRepository.points}", Components.QUEST_COMPLETE_SCROLL_277, 7)
            setInterfaceText(player, title, Components.QUEST_COMPLETE_SCROLL_277, 4)
            var ln = 10
            for (reward in rewards) setInterfaceText(player, reward, Components.QUEST_COMPLETE_SCROLL_277, ln++)
            sendMessage(player, "Congratulations! Quest complete!")
            playJingle(player, intArrayOf(152, 153, 154)[core.tools.RandomFunction.RANDOM.nextInt(3)]) // academy: the seeded generator
        }

        /** Aris's line after a guest is fed; the eighth guest restarts time (see DiningRoom.timeRestarts). */
        fun freeGuest(player: Player, guest: Guest, npc: NPC?) {
            if (guest.freed(player)) return
            guest.setStage(player, FREED)
            DiningRoom.syncGuests(player)
            npc?.let { if (it.isActive) poofClear(it) }
            completeSubquest(player, guest.scrollTitle, guest.rewardLines, guest.xp)
            val left = Guest.values().size - freedCount(player)
            if (left > 0) {
                runTask(player, 1) {
                    sendNPCDialogue(player, NPCs.GYPSY_3385, "Good work adventurer, I've teleported them away to safety! You only have $left council member${if (left == 1) "" else "s"} left to protect!")
                }
            } else {
                runTask(player, 1) { DiningRoom.timeRestarts(player) }
            }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!Cook?? in the", ln++)
            line(player, "kitchen of !!Lumbridge Castle??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!Cook's Assistant??", ln++, hasRequirement(player, QuestReq(QuestRequirements.COOK_ASSIST), false))
            line(player, "Level 10 Cooking", ln++, getStatLevel(player, Skills.COOKING) >= 10)
            line(player, "", ln++)
            line(player, "Each part of the quest has its own requirements, and only", ln++)
            line(player, "the very best adventurers will finish all of it.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "!!Another Cook's Quest??", ln++)
        line(player, "The Cook is recreating the banquet his ancestor cooked for", ln++, stage >= COOK_DONE)
        line(player, "the secret council a hundred years ago. He needs an !!eye of", ln++, stage >= COOK_DONE)
        line(player, "newt??, a freshly made !!Dirty Blast?? (a Fruit Blast with ashes", ln++, stage >= COOK_DONE)
        line(player, "in), a !!rotten tomato?? and a glass of !!Greenman's ale??.", ln++, stage >= COOK_DONE)
        if (stage >= COOK_DONE) {
            line(player, "I brought the Cook his ingredients. He wants me to see the", ln++, stage >= FROZEN)
            line(player, "feast in the !!dining room?? next to the kitchen.", ln++, stage >= FROZEN)
        }
        ln++
        if (stage >= FROZEN) {
            line(player, "The !!Culinaromancer??, an evil food magician the Cook's", ln++, stage >= PORTAL)
            line(player, "ancestor banished, came back through the banquet and attacked", ln++, stage >= PORTAL)
            line(player, "the council. !!Aris?? froze the room in time. I must protect", ln++, stage >= PORTAL)
            line(player, "each council member with their own dish: I should !!inspect??", ln++, stage >= PORTAL)
            line(player, "them in the dining room and Aris will advise me.", ln++, stage >= PORTAL)
            ln++
            for (guest in Guest.values()) {
                val done = guest.freed(player)
                line(player, "!!${guest.scrollTitle}??", ln++, done)
                for (text in guest.journal(player)) line(player, text, ln++, done)
                ln++
            }
        }
        if (stage >= PORTAL) {
            line(player, "!!Defeating the Culinaromancer??", ln++, stage >= COMPLETE)
            line(player, "Every council member is safe and Aris restarted time. The", ln++, stage >= COMPLETE)
            line(player, "Culinaromancer fled through a !!portal?? in the dining room.", ln++, stage >= COMPLETE)
            line(player, "I must follow him and finish him. He will set the monsters", ln++, stage >= COMPLETE)
            line(player, "of my past quests on me first, and my prayers won't work", ln++, stage >= COMPLETE)
            line(player, "there. I need !!175 quest points??, !!Desert Treasure?? and", ln++, stage >= COMPLETE)
            line(player, "!!Horror from the Deep?? to enter.", ln++, stage >= COMPLETE)
            val fight = getAttribute(player, ATTR_FIGHT, 0)
            if (stage < COMPLETE && fight > 0) line(player, "I have beaten $fight of his five champions.", ln++)
            ln++
        }
        if (stage >= COMPLETE) {
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Recipe for Disaster Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.ANTIQUE_LAMP_7498, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "20,000 XP lamp (any skill over 50)", ln++)
        drawReward(player, "Full access to the Culinaromancer's Chest", ln++)
        addItemOrDrop(player, Items.ANTIQUE_LAMP_7498)
    }

    override fun hasRequirements(player: Player) = canStart(player)

    /** academy: the subquests' quest points before the quest itself is complete, so a point sync keeps them. */
    override fun getPartialQuestPoints(player: Player): Int {
        val stage = stage(player)
        if (stage >= COMPLETE) return 0
        return (if (stage >= COOK_DONE) 1 else 0) + freedCount(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        // 1850 on world 8's cache: 3 shows the chest in the cellar, 4 adds Aris and the portal in the castle's dining room, 5 keeps the chest alone
        val value = when { stage == 0 -> 0; stage >= COMPLETE -> VARBIT_COMPLETE; stage >= PORTAL -> 4; chestUnlocked(player) -> 3; else -> 1 }
        setVarbit(player, VARBIT, value, true)
        DiningRoom.syncGuests(player)
        Skrach.syncBoat(player)
        Awowogei.syncTree(player)
    }
}

/**
 * The eight council members to protect, in the 2009 release order, each with its saved attribute, the frozen NPC in
 * the dining room, the dish that frees them, and the subquest's rewards (2009-02 wiki).
 */
enum class Guest(val key: String, val scrollTitle: String, val npcs: IntArray, val food: Int, val xp: Map<Int, Double>) {
    DWARF("dwarf", "Freeing the Mountain Dwarf", intArrayOf(NPCs.MOUNTAIN_DWARF_3390), Items.DWARVEN_ROCK_CAKE_7510, mapOf(Skills.SLAYER to 1000.0, Skills.COOKING to 1000.0)),
    GOBLINS("goblins", "Freeing the Goblin generals", intArrayOf(NPCs.GENERAL_WARTFACE_3391, NPCs.GENERAL_BENTNOZE_3392), Items.SLOP_OF_COMPROMISE_7511, mapOf(Skills.COOKING to 1000.0, Skills.FARMING to 1000.0, Skills.CRAFTING to 1000.0)),
    PETE("pete", "Freeing Pirate Pete", intArrayOf(NPCs.PIRATE_PETE_3389), Items.COOKED_FISHCAKE_7530, mapOf(Skills.COOKING to 1000.0, Skills.CRAFTING to 1000.0, Skills.FISHING to 1000.0, Skills.SMITHING to 1000.0)),
    GUIDE("guide", "Freeing the Lumbridge Guide", intArrayOf(NPCs.LUMBRIDGE_GUIDE_3393), Items.CAKE_OF_GUIDANCE_7542, mapOf(Skills.COOKING to 2500.0, Skills.MAGIC to 2500.0)),
    DAVE("dave", "Freeing Evil Dave", intArrayOf(NPCs.EVIL_DAVE_3394), Items.SPICY_STEW_7479, mapOf(Skills.COOKING to 7000.0)),
    SKRACH("skrach", "Freeing Skrach Uglogwee", intArrayOf(NPCs.SKRACH_UGLOGWEE_3398), Items.COOKED_JUBBLY_7568, mapOf(Skills.WOODCUTTING to 1500.0, Skills.COOKING to 1500.0, Skills.CRAFTING to 1500.0, Skills.RANGE to 1500.0)),
    AMIK("amik", "Freeing Sir Amik Varze", intArrayOf(NPCs.SIR_AMIK_VARZE_3395), Items.BRULEE_SUPREME_7476, mapOf(Skills.COOKING to 4000.0, Skills.HITPOINTS to 4000.0)),
    AWOWOGEI("awowogei", "Freeing King Awowogei", intArrayOf(NPCs.AWOWOGEI_3396), Items.STUFFED_SNAKE_7579, mapOf(Skills.COOKING to 10000.0, Skills.AGILITY to 10000.0));

    val attribute = "/save:rfd:$key"
    /** The varbit of this guest's seat in the frozen room, 1858 to 1865 in this order: 1 frozen there, 0 gone. */
    val seatVarbit = 1858 + ordinal
    val rewardLines: List<String>
        get() = listOf("1 Quest Point") + xp.map { (skill, amount) -> "${"%,d".format(amount.toInt())} ${Skills.SKILL_NAME[skill]} XP" } + "Further access to the Culinaromancer's Chest"

    fun stage(player: Player) = getAttribute(player, attribute, 0)
    fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setAttribute(player, attribute, stage) }
    fun inspected(player: Player) = stage(player) > 0
    fun freed(player: Player) = stage(player) >= RecipeForDisaster.FREED || RecipeForDisaster.stage(player) >= RecipeForDisaster.COMPLETE

    /** The journal's lines for this part once the room is frozen. */
    fun journal(player: Player): List<String> = when (this) {
        DWARF -> listOf("The dwarf wants a !!dwarven rock cake??. His father !!Rohak??, in the", "tunnel under White Wolf Mountain, bakes them; Asgarnian ale with", "a coin in it loosens his tongue. The cake must be cooled first.")
        GOBLINS -> listOf("The generals need a dish both will eat. !!Mudknuckles??, the cook", "under Goblin Village, makes it from dyed orange slices, spicy", "maggots and soggy bread.")
        PETE -> listOf("Pirate Pete wants !!fishcakes??: ground cod, ground kelp, ground", "giant crab meat and breadcrumbs. !!Murphy?? at Port Khazard", "takes divers down to the kelp and the crabs.")
        GUIDE -> listOf("The Lumbridge Guide needs a !!Cake of Guidance??. Wizard", "!!Traiborn?? enchants an egg, milk and flour for it.")
        DAVE -> listOf("Evil Dave needs a !!spicy stew?? seasoned exactly as his mother's.", "He lives in !!Doris??'s basement in Edgeville; his hell-rats", "have her spices.")
        SKRACH -> listOf("Skrach wants !!Jubbly Chompy??, roasted on an ogre spit. !!Rantz??", "in the Feldip Hills knows how to catch one, for a few favours.")
        AMIK -> listOf("Sir Amik Varze needs a !!creme brulee supreme??: milk, cream,", "cornflour, a vanilla pod, the !!Evil Chicken's egg?? and cinnamon,", "flambeed by a dragon's breath.")
        AWOWOGEI -> when {
            stage(player) >= Awowogei.COOKED -> listOf("I have cooked the !!stuffed snake??. Awowogei is waiting in the", "frozen dining room; I must wear my monkeyspeak amulet.")
            stage(player) >= Awowogei.STUFFED -> listOf("The !!raw stuffed snake?? must be roasted on the long rock beyond", "the crack in the temple's vault, across the !!hot rocks??; only a", "zombie monkey can stand on them.")
            stage(player) >= Awowogei.RECIPE -> listOf("Awowogei likes a !!giant snake?? stuffed with sliced !!red banana?? and", "!!Tchiki monkey nut?? paste. The snakes live in the pit on !!Crash", "Island??, the red banana tree is on the atoll's west coast and the", "nut bush is down the hole after the agility course's rope swing.")
            stage(player) >= Awowogei.ASKED_KING -> listOf("Awowogei won't name his favourite dish, but the !!three monkeys??", "in the temple of Marimbo were made to keep it quiet...")
            else -> listOf("Awowogei's favourite food is a mystery. I should ask him in his", "palace on !!Ape Atoll??.")
        }
    }
}
