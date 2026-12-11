package content.quest.thefeud

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Menaphite Leader 1900 (the cache's second leader, varbit 336) spawned at 3335,2955 beside 1899; no OSRS spawn
 *   for it.
 * - Mayor kept at academy's tile 3373,2972 (OSRS 3360,2970, where Sumona's multi 7784 now stands).
 * - Tough Guy spawn 3335,2957; champion 3355,3001.
 * - Bandit base 1879 stats (thug's copied); villager pickpocket after the quest: level 30, 30 XP, 5-25 coins, 40% +
 *   level/2.
 * - Knock-Out XP 10 for every mark (the wiki gives it for bandits); unconscious 8 ticks; NPC animation 838, player
 *   827/881.
 * - Snake charming succeeds half the time with a basket in hand (the transcript has a failure line, no rule).
 * - Combat-level hint uses `properties.currentCombatLevel`.
 * - Dung spawns at 3344,2961 for 200 ticks; 6258/6259 (old/poisoned dung) unused.
 */

/**
 * The Feud (2005): Ali Morrisane of Al Kharid sends you to Pollnivneach for his nephew. The town is split between the
 * bandits in the north and the Menaphites in the south; you buy their peace with two camels, join the Menaphites under
 * Ali the Operator (pickpocketing, blackjacking, the mayor's safe, poisoning Traitorous Ali), then turn on both gangs:
 * the Tough Guy and the Bandit champion fall, the mayor thanks you, and Ali Morrisane admits it was a tourism scheme.
 *
 * Built by the content README's method for a quest with no 2004 script. Stages are the cache's own quest varbit (334 in varp
 * 435, 0 to 28; 28 is complete and shows the blackjack seller), so journal, code, the OSRS quest helper and the
 * transcript's varbit notes share one numbering. Dialogue is the OSRS wiki transcript's, word for word, generated into
 * [FeudChat]; what the lines do lives in [FeudHooks]. The cache's side varbits (315 to 344) are kept as the transcript
 * records them, so the NPCs it morphs (villagers, thugs, bandits, the two leaders, the mayor) show as they should.
 */
@Initializable
class TheFeud : Quest(Quests.THE_FEUD, 60, 59, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 435
        const val VARBIT = 334
        const val VARBIT_COMPLETE = 28

        const val STARTED = 1          // Ali Morrisane: find my nephew in Pollnivneach
        const val DRUNK_TOLD = 2       // Drunken Ali, three beers in: the gangs know where young Ali is
        const val GANGS_ASKED = 3      // both gangs want camels
        const val CAMELS_BOUGHT = 4    // the camel man's two receipts
        const val CAMELS_GIVEN = 5     // both gangs have a receipt: ask Ali the Operator
        const val JOINED = 6           // the Menaphites' recruit: pick a villager's pocket
        const val CAUGHT = 7           // the villager caught you: ask the Operator again, try the urchin
        const val DISTRACTED = 8       // the urchin is distracting a villager
        const val PICKED = 9           // one pocket picked: the distraction will not work again
        const val LURED = 10           // a villager follows you to a quiet spot
        const val KNOCKED_OUT = 11     // the villager is out cold
        const val BLACKJACKED = 12     // and robbed: report to the Operator
        const val HEIST = 13           // the mayor's keys: stake out the house from behind the cactus
        const val COAST_CLEAR = 14     // nobody's home: in through the door, up the stairs, the safe
        const val JEWELS = 15          // the mayor's jewels in hand
        const val TRAITOR_HUNT = 16    // the Operator wants the traitor found
        const val TRAITOR_FOUND = 17   // Traitorous Ali drinks at the bar: make poison
        const val SNAKE_GIVEN = 18     // the hag has her snake: now camel dung
        const val POISON = 22          // the hag's poison: into his drink
        const val POISONED = 23        // he drank it: tell the Operator
        const val LEADER = 24          // meet the Menaphite Leader (the Tough Guy)
        const val TOUGH_GUY_DEAD = 25  // the Menaphites are beaten: the villagers send you to the bandits
        const val CHAMPION_DEAD = 26   // the bandits are beaten: the mayor comes out
        const val MAYOR_THANKED = 27   // back to Ali Morrisane
        const val COMPLETE = 100

        /** Bits of the cache's own varbits, as the transcript records them (OSRS names). */
        const val VB_TALK_GANGS = 315      // 1 the bandits asked, 2 the Menaphites asked
        const val VB_COMP_GANGS = 316      // 1 the bandits' receipt, 2 the Menaphites'
        const val VB_BEERS = 318           // Drunken Ali's beers, 0 to 3
        const val VB_URCHIN = 319          // 1 the urchin was paid, 2 refused
        const val VB_MAYORS_DOOR = 320     // 1 the keys have unlocked the mayor's door
        const val VB_DRINK_FOUND = 321     // the barman named Traitorous Ali's table
        const val VB_MENABOSS = 322        // the Tough Guy has been called
        const val VB_BANDITBOSS = 323      // the champion has been called
        const val VB_SAFE_DIGITS = 325     // dial positions entered so far
        const val VB_SAFE_ON = 326         // a combination is being entered
        const val VB_HAG = 328             // 1 the hag asked for a snake, 2 for dung
        const val VB_MONEY = 331           // Ali Morrisane paid you
        const val VB_URCHIN_ASKED = 332
        const val VB_BOSS_VIS = 335        // the Menaphite Leader at his tent (NPC 1899)
        const val VB_BOSS_VIS2 = 336       // the Menaphite Leader leaving (NPC 1900)
        const val VB_USED_SAUCE = 337
        const val VB_BANDIT_BOSS_VIS = 338 // the Bandit Leader (NPC 1877)
        const val VB_GIVEN_JEWELS = 339
        const val VB_NPC_MULTI = 340       // villagers, thugs, bandits: 0 talk/pickpocket, 1 +lure, 2 +knock-out
        const val VB_REPORT_DRINK = 341    // the barman's warning about the poisoned beer, 1 begun, 2 done
        const val VB_FOUND_TRAIT = 342
        const val VB_TALK_VILLAGER = 343   // 1 the villagers sent you to the bandits, 2 the mayor is back
        const val VB_MAYOR_INVIS = 344     // 1 hides the mayor (NPC 1869)

        const val KEYS = Items.KEYS_4589
        const val JEWELS_ITEM = Items.JEWELS_4590
        const val HEADPIECE = Items.KARIDIAN_HEADPIECE_4591
        const val BEARD = Items.FAKE_BEARD_4593
        const val NOTE_FIB = Items.NOTE_4597
        const val NOTE_NUMBERS = Items.NOTE_4598
        const val OAK_BLACKJACK = Items.OAK_BLACKJACK_4599
        const val WILLOW_BLACKJACK = Items.WILLOW_BLACKJACK_4600
        const val DUNG = Items.UGTHANKI_DUNG_4601
        const val RECEIPT = Items.RECEIPT_4603
        const val POISON_ITEM = Items.HAGS_POISON_4604
        const val SNAKE_CHARM = Items.SNAKE_CHARM_4605
        const val SNAKE_BASKET = Items.SNAKE_BASKET_4606
        const val SNAKE_BASKET_FULL = Items.SNAKE_BASKET_FULL_4607
        const val HOT_SAUCE = Items.RED_HOT_SAUCE_4610
        const val DISGUISE = Items.DESERT_DISGUISE_4611
        val BLACKJACKS = intArrayOf(4599, 4600, 6408, 6410, 6412, 6414, 6416, 6418, 6420)

        fun stage(player: Player) = getQuestStage(player, Quests.THE_FEUD)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.THE_FEUD, stage) }
        fun done(player: Player) = isQuestComplete(player, Quests.THE_FEUD)
        /** Blackjacking is the quest's: learned at the Operator's knock-out lesson. */
        fun mayBlackjack(player: Player) = stage(player) >= PICKED
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Ali Morrisane?? in the", ln++)
            line(player, "market in the north of !!Al Kharid??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 30 !!Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 30)
            line(player, "I should be able to defeat a !!level 75?? warrior.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        fun step(text: String, from: Int, to: Int = Int.MAX_VALUE) {
            if (stage < from) return
            line(player, text, ln++, stage > to)
        }
        step("Ali Morrisane asked me to find his nephew, Ali, in Pollnivneach.", STARTED, STARTED)
        step("Drunken Ali told me the gangs might know where young Ali is.", DRUNK_TOLD, DRUNK_TOLD)
        step("The bandits and the Menaphites both want a camel.", GANGS_ASKED, GANGS_ASKED)
        step("I bought two camels; each gang should get a receipt.", CAMELS_BOUGHT, CAMELS_BOUGHT)
        step("The gangs suggested I talk to !!Ali the Operator??.", CAMELS_GIVEN, CAMELS_GIVEN)
        step("I've joined the Menaphites. I must pick a !!villager's?? pocket.", JOINED, JOINED)
        step("The villagers are wary. A !!street urchin?? could distract one.", CAUGHT, DISTRACTED)
        step("I need to !!lure?? a villager somewhere quiet, !!knock?? them out", PICKED, KNOCKED_OUT)
        step("with a blackjack and pick their pocket.", PICKED, KNOCKED_OUT)
        step("I need to stake out the !!mayor's house?? from behind the cactus,", BLACKJACKED, COAST_CLEAR)
        step("then use the keys and steal the !!jewels?? from his safe.", BLACKJACKED, COAST_CLEAR)
        step("I must give the jewels to Ali the Operator.", JEWELS, JEWELS)
        step("There is a traitor among the Menaphites. I must find him.", TRAITOR_HUNT, TRAITOR_HUNT)
        step("Traitorous Ali drinks at the bar. !!Ali the Hag?? can make poison.", TRAITOR_FOUND, SNAKE_GIVEN)
        step("I need to put the !!hag's poison?? in Traitorous Ali's drink.", POISON, POISON)
        step("Traitorous Ali is dead. I should tell Ali the Operator.", POISONED, POISONED)
        step("I should meet the !!Menaphite Leader??.", LEADER, LEADER)
        step("The Menaphites are beaten. Now the !!Bandit Leader??.", TOUGH_GUY_DEAD, TOUGH_GUY_DEAD)
        step("The bandits are beaten. The !!mayor?? wants to see me.", CHAMPION_DEAD, CHAMPION_DEAD)
        step("I should return to !!Ali Morrisane?? in Al Kharid.", MAYOR_THANKED, MAYOR_THANKED)
        if (stage >= COMPLETE) {
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Feud!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, OAK_BLACKJACK, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "15,000 Thieving XP", ln++)
        drawReward(player, "500 coins", ln++)
        drawReward(player, "Blackjacking in Pollnivneach", ln++)
        drawReward(player, "Access to the Rogue Trader miniquest", ln++)
        rewardXP(player, Skills.THIEVING, 15000.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = getStatLevel(player, Skills.THIEVING) >= 30

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        // Villagers, thugs and bandits gain Lure at the first failed pickpocket and Knock-Out once blackjacking is taught.
        val multi = when {
            stage >= COMPLETE || stage >= PICKED -> 2
            stage >= CAUGHT -> 1
            else -> 0
        }
        setVarbit(player, VB_NPC_MULTI, multi, true)
        // The Menaphite Leader waits at his tent from the poisoning until the Tough Guy falls.
        setVarbit(player, VB_BOSS_VIS, if (stage in POISONED..LEADER) 1 else 0, true)
        setVarbit(player, VB_BOSS_VIS2, 0, true)
        // The Bandit Leader shows from the villagers' complaint until the mayor's thanks.
        val villager = getVarbit(player, VB_TALK_VILLAGER)
        setVarbit(player, VB_BANDIT_BOSS_VIS, if ((stage == TOUGH_GUY_DEAD && villager >= 1) || stage == CHAMPION_DEAD) 1 else 0, true)
        // The mayor hides from the champion's fall until a villager says he is safe.
        setVarbit(player, VB_MAYOR_INVIS, if (stage == CHAMPION_DEAD && villager < 2) 1 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
