package core.bots

import TestUtils
import content.minigame.duel.DuelRule
import core.game.container.impl.EquipmentContainer
import core.game.ge.GrandExchange
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.combat.RangeSwingHandler
import core.game.node.entity.npc.NPC
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import platform.bots.minigames.BotBudget
import platform.bots.minigames.BotLoot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.bountyhunter.BountyHunterBots
import platform.bots.minigames.duel.DuelArenaBots
import platform.bots.minigames.duel.DuelFight
import platform.bots.minigames.duel.Preset
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Rules E9, A2 and A3: bots' money and loot come from a finite budget, their terms are ones they can play, and kills go by damage. */
class FairBotsTest {
    // the suite's shared exchange database (as PriceIndexTests): a stake's worth reads the guide, and another class's own database is gone once that class ends
    companion object { init { TestUtils.preTestSetup(); core.game.ge.GEDB.init("ge_test.db") } }

    @AfterEach
    fun tidy() {
        MinigameBots.controllers.forEach { it.clear() }
        for (b in listOf(BotBudget.DUEL)) { b.limitOverride = null; b.reset() }
    }

    @Test
    fun an_hourly_budget_grants_what_is_left_and_then_nothing() {
        val b = BotBudget("test_budget", 1_000).also { it.reset() }
        assertEquals(600, b.draw(600))
        assertFalse(b.drawWhole(500), "an item worth more than what is left")
        assertEquals(400, b.draw(900), "the rest of the hour's allowance, no more")
        assertEquals(0, b.draw(1))
        b.refund(250)
        assertEquals(250, b.left)
        b.refund(5_000)
        assertEquals(1_000, b.left, "a refund never makes an hour worth more than its allowance")
    }

    @Test
    fun a_duel_bots_purse_is_five_thousand_to_two_million_by_level_and_a_stake_is_worth_the_lower_of_guide_and_alchemy() {
        repeat(300) {
            assertTrue(DuelArenaBots.purseFor(30) in 5_000..50_000)
            assertTrue(DuelArenaBots.purseFor(70) in 20_000..300_000)
            assertTrue(DuelArenaBots.purseFor(90) in 100_000..1_000_000)
            assertTrue(DuelArenaBots.purseFor(126) in 300_000..2_000_000)
        }
        val scimitar = Item(1333, 2) // rune scimitar
        val expected = minOf(GrandExchange.getRecommendedPrice(1333), scimitar.definition.getAlchemyValue(true)).toLong() * 2
        assertEquals(expected, DuelFight.value(scimitar), "guide ${GrandExchange.getRecommendedPrice(1333)}, alchemy ${scimitar.definition.getAlchemyValue(true)}")
        assertEquals(7_500L, DuelFight.value(Item(DuelFight.COINS, 7_500)))
    }

    @Test
    fun a_duel_bot_turns_down_terms_that_take_away_what_it_fights_with_unless_they_are_its_own() {
        val bot = DuelArenaBots.spawn(Location(3366, 3271, 0))
        val ranger = DuelArenaBots.role(bot).name == "RANGER"
        assertNotNull(DuelFight.objection(bot, ranger, listOf(DuelRule.NO_WEAPON, DuelRule.NO_RANGE, DuelRule.NO_MAGIC), Preset.MELEE), "boxing forced on a bot that does not box")
        assertNotNull(DuelFight.objection(bot, ranger, listOf(DuelRule.FUN_WEAPONS), Preset.NORMAL))
        if (!ranger) {
            assertNull(DuelFight.objection(bot, false, Preset.BOXING.rules, Preset.BOXING), "a boxer's own rules")
            assertNull(DuelFight.objection(bot, false, emptyList(), Preset.MELEE))
            assertNotNull(DuelFight.objection(bot, false, listOf(DuelRule.NO_MELEE), Preset.MELEE))
        } else {
            assertEquals("no shield = no bow, no", DuelFight.objection(bot, true, listOf(DuelRule.NO_SHIELD), Preset.RANGE))
        }
    }

    @Test
    fun a_bot_can_lose_metal_dhide_and_mystic_gear_and_nothing_it_was_only_dressed_in() {
        for (id in intArrayOf(1127, 1333, 1079, 2503, 2497, 4091, 1161)) assertTrue(BotLoot.commodity(Item(id)), "${Item(id).name} is a commodity")
        // whip, dragon dagger, AGS, dragon claws, rune and dragon defenders, Dharok's platebody, fury, fire cape
        for (id in intArrayOf(4151, 1215, 11694, 14484, 8850, content.item.Defenders.DRAGON, 4720, 6585, 6570)) assertFalse(BotLoot.commodity(Item(id)), "${Item(id).name} dropped from a bot")
    }

    @Test
    fun a_bounty_hunter_bot_leaves_a_person_far_from_its_level_alone_unless_they_started_it() {
        val bot = BountyHunterBots.spawn(Location(3156, 3674, 0))
        TestUtils.getMockPlayer("bh-low").use { person ->
            for (s in 0..6) { person.skills.setStaticLevel(s, 1); person.skills.setLevel(s, 1) }
            person.skills.updateCombatLevel()
            for (s in 0..6) { bot.player.skills.setStaticLevel(s, 99); bot.player.skills.setLevel(s, 99) }
            bot.player.skills.updateCombatLevel()
            assertFalse(BountyHunterBots.fair(bot, person, null), "a maxed bot picked on a level 3")
            person.skullManager.isSkulled = true // as everyone in a crater is
            assertFalse(BountyHunterBots.fair(bot, person, null), "the crater's own skull made a level 3 fair game")
            assertTrue(BountyHunterBots.fair(bot, person, person), "its assigned target is fair game")
            // When the person hits the bot, Then it may fight back
            bot.player.impactHandler.manualHit(person, 1, ImpactHandler.HitsplatType.NORMAL)
            assertTrue(BountyHunterBots.fair(bot, person, null))
        }
    }

    @Test
    fun a_kill_goes_to_whoever_did_the_most_damage_even_when_a_bot_lands_the_last_hit() {
        val bot = BountyHunterBots.spawn(Location(3156, 3674, 0))
        TestUtils.getMockPlayer("credit").use { person ->
            val npc = NPC.create(1, Location(3157, 3675, 0)).also { it.init() }
            try {
                npc.impactHandler.playerImpactLog[person.details.uid] = 30
                npc.impactHandler.playerImpactLog[bot.player.details.uid] = 5
                assertSame(person, npc.impactHandler.getMostDamageEntity(bot.player), "the bot's last hit took the kill")
                // and a bot that did the most damage still has its own kill
                npc.impactHandler.playerImpactLog[bot.player.details.uid] = 50
                assertSame(bot.player, npc.impactHandler.getMostDamageEntity(person))
            } finally { npc.clear() }
        }
    }

    /** Bots' spent dragon arrows littered the minigames' floors for people to take. */
    @Test
    fun a_bots_spent_arrows_are_used_up_and_never_land_for_a_person_to_take() {
        val at = Location(3222, 3218, 0)
        fun landed(p: core.game.node.entity.player.Player): Int {
            p.equipment.replace(Item(841), EquipmentContainer.SLOT_WEAPON) // a shortbow
            p.equipment.replace(Item(884, 100), EquipmentContainer.SLOT_ARROWS) // iron arrows
            GroundItemManager.getItems().clear()
            repeat(40) {
                val state = BattleState(p, p)
                RangeSwingHandler().configureRangeData(p, state)
                RangeSwingHandler.useAmmo(p, state, at)
            }
            return GroundItemManager.getItems().filter { it.id == 884 }.sumOf { it.amount }
        }
        try {
            TestUtils.getMockPlayer("arrows-person").use { assertTrue(landed(it) > 0, "a person's arrows land as ever") }
            TestUtils.getMockPlayer("arrows-bot", isBot = true).use {
                assertEquals(0, landed(it), "a bot's land nowhere")
                assertEquals(60, it.equipment[EquipmentContainer.SLOT_ARROWS]?.amount, "and are spent as a person's are")
            }
        } finally { GroundItemManager.getItems().clear() }
    }
}
