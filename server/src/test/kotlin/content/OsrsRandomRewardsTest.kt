package content

import TestUtils
import content.clue.ClueLevel
import content.clue.ClueScrollPlugin
import content.clue.CoordinateCluePlugin
import content.clue.CoordinateClueScroll
import content.clue.SearchClues
import content.clue.TreasureTrailManager
import content.event.random.*
import core.ServerConstants
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.timer.impl.AntiMacro
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** The random events' rewards as OSRS pays them, a host's switch (content.event.random.OsrsRewards). */
class OsrsRandomRewardsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (ClueScrollPlugin.getClueScrolls().values.none { it is SearchClues }) SearchClues().newInstance(null)
            if (ClueScrollPlugin.getClueScrolls().values.none { it is CoordinateClueScroll }) CoordinateCluePlugin().newInstance(null)
        }
    }

    @BeforeEach fun switchOn() { ServerConstants.OSRS_RANDOM_REWARDS = true }
    @AfterEach fun switchOff() { ServerConstants.OSRS_RANDOM_REWARDS = false }

    private fun play(name: String, body: (Player) -> Unit) = TestUtils.getMockPlayer(name).use { p -> p.inventory.clear(); body(p) }
    private fun held(p: Player) = p.inventory.toArray().filterNotNull()
    private fun WeightBasedTable.share(id: Int, amount: Int? = null) =
        filter { it.id == id && (amount == null || it.minAmt == amount && it.maxAmt == amount) }.sumOf { it.weight }

    /** Each table's total and a few of its shares, as the wiki's pages list them. */
    @Test fun theTablesHoldTheWikisOdds() {
        assertEquals(150.0, OsrsRewards.GIFT.totalWeight, 1e-9)
        assertEquals(120.0, OsrsRewards.PILLORY.totalWeight, 1e-9)
        assertEquals(5660.0, OsrsRewards.PRISON_PETE.totalWeight, 1e-9) // the page's shares are rounded: 5,656
        assertEquals(6.0, OsrsRewards.GIFT.share(Items.COINS_995, 240))
        assertEquals(0.0, OsrsRewards.GIFT.share(Items.COINS_995, 20))
        assertEquals(10.0, OsrsRewards.PILLORY.share(Items.COINS_995, 20))
        assertEquals(6.0, OsrsRewards.PILLORY.share(Items.COINS_995, 80))
        for (t in listOf(OsrsRewards.GIFT, OsrsRewards.PILLORY)) for (half in intArrayOf(985, 987)) assertEquals(1.0, t.share(half))
        for (half in intArrayOf(985, 987)) assertEquals(0.0, OsrsRewards.PRISON_PETE.share(half), "no key halves from Pete")
        val names = mapOf(1620 to "uncut ruby", 1618 to "uncut diamond", 3050 to "grimy toadflax", 3052 to "grimy snapdragon")
        for ((id, name) in names) {
            assertTrue(OsrsRewards.PRISON_PETE.any { it.id == id }, name)
            assertEquals(name, getItemName(id).lowercase())
            assertTrue(Item(id).definition.isStackable, "$name is noted")
        }
    }

    @Test fun thePresentsTakeTheOsrsTableOnlyWithTheSwitch() {
        val certer = RandomEvents.CERTER.loot
        assertSame(OsrsRewards.GIFT, OsrsRewards.table(certer))
        assertSame(OsrsRewards.GIFT, OsrsRewards.table(RandomEvents.RICK_TURPENTINE.loot))
        assertSame(OsrsRewards.GIFT, OsrsRewards.table(StrangeBox.LOOT))
        assertSame(CapnHandNPC.LOOT, OsrsRewards.table(CapnHandNPC.LOOT), "OSRS has no list for him")
        assertNull(OsrsRewards.table(null))
        ServerConstants.OSRS_RANDOM_REWARDS = false
        assertSame(certer, OsrsRewards.table(certer))
        assertSame(StrangeBox.LOOT, OsrsRewards.table(StrangeBox.LOOT))
    }

    /** Capt' Arnav's coins and the Quiz Master's nature runes paid one, whatever the table said. */
    @Test fun arnavAndTheQuizMasterPayTheWholeAmountWithTheSwitchOffToo() {
        for (on in listOf(true, false)) play("osrsarnav$on") { p ->
            ServerConstants.OSRS_RANDOM_REWARDS = on
            val coins = HashSet<Int>()
            repeat(150) {
                p.inventory.clear()
                openDialogue(p, CaptArnavPassDialogue(), NPC(NPCs.CAPT_ARNAV_2308))
                val got = held(p)
                assertEquals(1, got.size, "one prize: $got")
                if (got[0].id == Items.COINS_995) coins += got[0].amount
                closeDialogue(p)
            }
            if (on) assertEquals(setOf(125), coins) else assertTrue(coins.isNotEmpty() && coins.all { it >= 80 }, "$coins")
            var runes = 0
            repeat(400) {
                p.inventory.clear()
                QuizMasterDialogueFile.giveItem(p)
                amountInInventory(p, Items.NATURE_RUNE_561).takeIf { it > 0 && held(p).size == 1 }?.let { runes = maxOf(runes, it) }
            }
            assertTrue(runes >= 20, "nature runes: $runes")
        }
    }

    @Test fun theQuizMastersClueIsNothingToAPlayerWhoHasOne() = play("osrsquiz") { p ->
        fun level(id: Int) = ClueScrollPlugin.getClueScrolls()[id]?.level
        setAttribute(p, "tt-manager", TreasureTrailManager(p)) // as a login gives it
        assertNotNull(ClueScrollPlugin.getClue(ClueLevel.EASY))
        val seen = (1..1500).mapNotNull { OsrsRewards.quiz(p) }.mapNotNull { level(it.id) }.toSet()
        assertTrue(ClueLevel.EASY in seen && seen.size > 1, "$seen")
        p.inventory.add(ClueScrollPlugin.getClue(ClueLevel.EASY))
        assertTrue(TreasureTrailManager.getInstance(p).hasClue(ClueLevel.EASY))
        val prizes = (1..1500).map { OsrsRewards.quiz(p) }
        assertTrue(prizes.none { it != null && level(it.id) == ClueLevel.EASY })
        assertTrue(prizes.any { it == null })
    }

    @Test fun aPlayerWithTheWholeOutfitGetsALamp() = play("osrsoutfit") { p ->
        intArrayOf(7594, 7592, 7593, 7595, 7596, 6656, 6654, 6655, 6182, 6180, 6181).forEach { p.inventory.add(Item(it)) }
        for (e in arrayOf(Emotes.ZOMBIE_WALK, Emotes.ZOMBIE_DANCE)) p.emoteManager.unlock(e)
        GravediggerNPC.reward(p)
        assertEquals(1, amountInInventory(p, Items.LAMP_2528), "Leo")
        FreakUtils.reward(p)
        assertEquals(2, amountInInventory(p, Items.LAMP_2528), "the forester")
        assertEquals(0, amountInInventory(p, Items.COINS_995))
        ServerConstants.OSRS_RANDOM_REWARDS = false
        FreakUtils.reward(p)
        GravediggerNPC.reward(p)
        assertEquals(1000, amountInInventory(p, Items.COINS_995))
        assertEquals(2, amountInInventory(p, Items.LAMP_2528))
    }

    @Test fun leoGivesTwoPartsOrAnEmote() {
        val seen = HashSet<Int>()
        repeat(40) { n ->
            play("osrsleo$n") { p ->
                GravediggerNPC.reward(p)
                val emotes = arrayOf(Emotes.ZOMBIE_WALK, Emotes.ZOMBIE_DANCE).count { p.emoteManager.isUnlocked(it) }
                assertEquals(if (emotes == 0) 2 else 0, held(p).size)
                seen += emotes
            }
        }
        assertEquals(setOf(0, 1), seen)
    }

    @Test fun mollyAndTheBeeKeeperPayAsInOsrs() = play("osrsmolly") { p ->
        val amounts = HashSet<Int>()
        repeat(60) { p.inventory.clear(); EvilTwin.succeed(p); amounts += held(p).single().amount }
        assertEquals(setOf(2, 3, 4), amounts)
        p.inventory.clear()
        Beekeeper.reward(p)
        assertEquals(1, amountInInventory(p, Items.LAMP_2528))
        assertTrue(amountInInventory(p, 1780) in 1..27)
    }

    @Test fun pinballPaysFiveGemsOrTwoDiamonds() = play("osrspinball") { p ->
        repeat(60) {
            p.inventory.clear()
            setAttribute(p, Pinball.ATTR_SCORE, 10)
            Pinball.exit(p)
            val gem = held(p).single()
            assertEquals(if (gem.id == Items.DIAMOND_1602) 2 else 5, gem.amount)
        }
    }

    /** The wiki's example: 1,772 total at three quarters is 4,430 coins, 491 chaos runes or 27 mithril ore a roll. */
    @Test fun theMazePaysTheWikisExample() = play("osrsmaze") { p ->
        for (s in 0 until Skills.SKILL_NAME.size) p.skills.setStaticLevel(s, 1)
        var left = 1772 - p.skills.totalLevel
        for (s in 0 until Skills.SKILL_NAME.size) { val add = left.coerceIn(0, 98); p.skills.setStaticLevel(s, 1 + add); left -= add }
        assertEquals(1772, p.skills.totalLevel)
        setAttribute(p, MazeInterface.MAZE_ATTRIBUTE_TICKS_LEFT, 375)
        for ((id, n) in listOf(Items.COINS_995 to 4430, Items.CHAOS_RUNE_562 to 492, Items.MITHRIL_ORE_448 to 27)) {
            p.inventory.clear()
            MazeInterface.rollLoot(p, MazeInterface.REWARD_ITEM.indexOf(id))
            assertEquals(n, amountInInventory(p, id), "item $id")
        }
    }

    @Test fun aSecondBookOfKnowledgeIsAnotherPrize() = play("osrsexam") { p ->
        SurpriseExamUtils.cleanup(p)
        TestUtils.advanceTicks(4, false)
        assertEquals(1, amountInInventory(p, Items.BOOK_OF_KNOWLEDGE_11640))
        SurpriseExamUtils.cleanup(p)
        TestUtils.advanceTicks(4, false)
        assertEquals(1, amountInInventory(p, Items.BOOK_OF_KNOWLEDGE_11640))
        assertEquals(2, held(p).size, "and a prize: ${held(p)}")
    }

    @Test fun theEvilChickensFeathersFollowTheCombatLevel() = play("osrschicken") { p ->
        val level = p.properties.currentCombatLevel
        repeat(300) { assertTrue(OsrsRewards.feathers(p) in level..level + 86) }
    }

    @Test fun aFrogTokenBuysALamp() = play("osrsfrog") { p ->
        p.inventory.add(Item(Items.FROG_TOKEN_6183))
        val talk = ThessaliaFrogTokenDialogue()
        openDialogue(p, talk, NPC(NPCs.THESSALIA_548))
        talk.stage = 12
        talk.handle(0, 3)
        talk.handle(0, 0)
        assertEquals(1, amountInInventory(p, Items.LAMP_2528))
        assertEquals(0, amountInInventory(p, Items.FROG_TOKEN_6183))
    }

    /** OSRS: the next one is due one to two hours on; without the switch, 30 to 90 minutes. */
    @Test fun theyComeEveryOneToTwoHours() = play("osrsdelay") { p ->
        val timer = getTimer<AntiMacro>(p)!!
        timer.paused = true // each run only sets the next time
        fun waits() = (1..3000).map { timer.run(p); timer.runInterval }
        val osrs = waits()
        assertTrue(osrs.all { it in 6000..12000 } && osrs.minOrNull()!! < 6300 && osrs.maxOrNull()!! > 11700)
        ServerConstants.OSRS_RANDOM_REWARDS = false
        val before = waits()
        assertTrue(before.all { it in 3000..9000 } && before.minOrNull()!! < 3300 && before.maxOrNull()!! > 8700)
    }
}
