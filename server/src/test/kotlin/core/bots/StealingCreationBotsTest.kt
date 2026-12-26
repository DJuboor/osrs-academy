package core.bots

import TestUtils
import content.minigame.stealingcreation.*
import content.minigame.stealingcreation.StealingCreation.Kind
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.*
import platform.bots.minigames.stealingcreation.*
import platform.relay.Crossing

/** Stealing Creation's bots: two even teams about the level of the people in the game, and the tactics the able use. */
class StealingCreationBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            core.game.ge.GEDB.init("ge_test.db")
            for (s in listOf(content.skill.magic.IceSpells(), content.skill.magic.BloodSpells(), content.skill.magic.FireSpell(), content.skill.magic.WaterSpell(), content.skill.magic.AirSpell(), content.skill.magic.EarthSpell(), content.skill.magic.SmokeSpells(), content.skill.magic.ShadowSpells())) s.newInstance(null)
            GameWorld.settings?.enable_stealing_creation = true
            ClassScanner.definePlugins(ClayFamiliar())
            for (c in listOf(StealingCreationLobbyPlugin(), StealingCreationListeners(), StealingCreationDialogues(), MinigameBotsTicker(), core.game.global.action.EquipHandler())) ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach fun off() {
        StealingCreationLobby.games.toList().forEach { it.end() }
        MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear()
        StealingCreationBots.clear()
        TestUtils.advanceTicks(6, false)
    }

    private fun until(max: Int, what: String, cond: () -> Boolean) {
        for (i in 0 until max) { if (cond()) return; TestUtils.advanceTicks(1, false) }
        fail<Unit>("not within $max ticks: $what")
    }

    /** A game of [players] with one person of [level] in the blue pen. */
    private fun game(name: String, level: Int, players: Int = 10, body: (StealingCreationGame, Player) -> Unit) {
        platform.rl.Seed.seed(1)
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["sc"] = players
        TestUtils.getMockPlayer(name).use { me ->
            for (s in 0 until Skills.NUM_SKILLS) { me.skills.setStaticLevel(s, level); me.skills.setLevel(s, level) }
            me.skills.updateCombatLevel()
            me.location = Location(3128, 3624, 0)
            until(1200, "a game") { StealingCreationLobby.game != null }
            TestUtils.advanceTicks(2, false)
            body(StealingCreationLobby.game!!, me)
        }
    }

    /** An update's next server (platform.relay.Crossing); here both are this one. */
    @Test fun a_bot_that_waited_in_a_pen_on_the_server_before_has_its_own_kit_when_it_climbs_out() {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        fun penned() = StealingCreationBots.bots.filter { it.player in StealingCreationLobby.blue || it.player in StealingCreationLobby.red }
        fun worn(p: Player) = p.equipment.toArray().map { it?.id }
        for (sent in listOf(true, false)) {
            MinigameBots.countOverride["sc"] = 12
            until(600, "twelve in the pens") { penned().size == 12 }
            val kits = penned().associate { it.name to it.player.getAttribute<Pair<List<Item?>, *>>(StealingCreation.OWN_KIT, null)!!.first.map { i -> i?.id } }
            val come = StealingCreationBots.written().map { JSONParser().parse(it.toJSONString()) as JSONObject }
            if (!sent) come.forEach { it.remove("kit") } // as a server that knows nothing of it
            StealingCreationBots.clear()
            Crossing.coming = true // nobody is let go
            try {
                StealingCreationBots.comeAlong(come)
                assertEquals(kits.keys, penned().map { it.name }.toSet())
                assertTrue(penned().all { it.player.equipment.isEmpty })
                MinigameBots.countOverride["sc"] = 2
                until(200, "ten back in the camp, dressed") { penned().size == 2 && StealingCreationBots.bots.none { it !in penned() && it.player.equipment.isEmpty } }
                if (sent) for (b in StealingCreationBots.bots) if (b.name in kits && b !in penned()) assertEquals(kits[b.name], worn(b.player), b.name)
            } finally { Crossing.coming = false; StealingCreationBots.clear() }
        }
    }

    @Test fun a_level_fifty_persons_game_has_two_even_teams_near_their_level_and_their_class_of_clay() = game("scb-mid", 42, 20) { game, me ->
        val bots = StealingCreationBots.bots.filter { game.teamOf(it.player) != null }
        val cb = me.properties.currentCombatLevel
        val near = bots.count { Math.abs(it.player.properties.currentCombatLevel - cb) <= 15 }
        assertTrue(near >= bots.size * 6 / 10, "a level $cb meets ${bots.map { it.player.properties.currentCombatLevel }}")
        // and one maxed player on each side, who can work the best clay
        val maxed = bots.filter { it.player.skills.getStaticLevel(Skills.HITPOINTS) == 99 && it.level(Skills.MINING) == 99 && it.level(Skills.SMITHING) == 99 }
        assertEquals(StealingCreationGame.Team.values().toSet(), maxed.map { game.teamOf(it.player) }.toSet()); assertEquals(2, maxed.size)
        assertTrue(maxed.all { it.profile.competence >= Competence.SKILLED && StealingCreationBots.role(it) == ScRole.SKILLER })
        // and the fighters of one team are the match of the other's
        val fighters = StealingCreationGame.Team.values().map { t -> bots.filter { game.teamOf(it.player) == t && StealingCreationBots.role(it) in setOf(ScRole.COLLECTOR, ScRole.BLITZER) }.map { it.player.properties.currentCombatLevel } }
        assertTrue(Math.abs(fighters[0].average() - fighters[1].average()) <= 8, "fighters of $fighters")
        val teams = StealingCreationGame.Team.values().map { t -> game.teams.filter { it.value == t }.keys.map { it.properties.currentCombatLevel } }
        assertTrue(Math.abs(teams[0].average() - teams[1].average()) <= 4, "teams of $teams")
        // its gatherers work about the person's class of clay (level 42: class 3), not the top one
        for (b in bots.filter { StealingCreationBots.role(it) == ScRole.SKILLER && it !in maxed }) assertTrue(b.level(Skills.MINING) in 25..70, "Mining ${b.level(Skills.MINING)}")
        // and nobody brought more in than the game gives
        for (b in bots) assertTrue(b.player.inventory.toArray().all { it == null || StealingCreation.isArenaItem(it.id) }, "${b.name} carries its own")
        // and a bot whose stay is over plays the game out: no team loses its place in it, the maxed one's included
        val places = bots.associate { it.player to it.profile }
        for (b in bots) b.gamesPlayed = 99
        MinigameBots.countOverride["sc"] = 2
        TestUtils.advanceTicks(200, false)
        assertEquals(places, StealingCreationBots.bots.filter { game.teamOf(it.player) != null }.associate { it.player to it.profile })
    }

    @Test fun a_mage_without_runes_is_not_armed_and_a_familiar_carries_the_haul_home() = game("scb-kit", 60) { game, _ ->
        val bot = StealingCreationBots.bots.first { game.teamOf(it.player) != null && StealingCreationBots.role(it) == ScRole.SKILLER }
        val p = bot.player
        p.inventory.clear()
        // Given a staff and no runes, Then it is no weapon; with runes it is
        p.equipment.replace(Item(Kind.STAFF.item(1)), EquipmentContainer.SLOT_WEAPON)
        assertFalse(ScCombat.armed(bot))
        p.inventory.add(Item(Kind.ELEMENTAL_RUNES.first, 60)); p.inventory.add(Item(Kind.CATALYTIC_RUNES.first, 60))
        assertTrue(ScCombat.armed(bot))
        // Given a pouch in the pack and the Summoning for it, Then it is out on the bot's next turns
        p.inventory.clear(); p.equipment.replace(null, EquipmentContainer.SLOT_WEAPON)
        for (s in listOf(Skills.SUMMONING)) { p.skills.setStaticLevel(s, 60); p.skills.setLevel(s, 60) }
        p.inventory.add(Item(Kind.POUCH.item(3)))
        until(80, "the familiar summoned") { p.familiarManager.familiar is ClayFamiliar }
        val beast = p.familiarManager.familiar as ClayFamiliar
        // When it has a haul in the pack, Then the familiar takes it, and it comes home to the team's table
        p.inventory.add(Item(Kind.CLAY.item(1), 14))
        until(60, "the haul on the familiar: ${bot.task}") { !beast.container.isEmpty }
        val before = game.score(p)
        until(600, "its load home: ${bot.task}") { beast.container.isEmpty && game.score(p) > before }
    }

    @Test fun a_crafter_lays_rings_beside_the_builder_while_few_stand() = game("scb-ring", 60, 20) { game, _ ->
        fun crafters() = StealingCreationBots.bots.filter { game.teamOf(it.player) != null && StealingCreationBots.role(it) == ScRole.SUPPLIER && it.memory["fortifies"] == true }
        until(600, "a crafter on rings") { crafters().isNotEmpty() }
        assertTrue(crafters().groupBy { game.teamOf(it.player) }.values.all { it.size == 1 }, "one a team at a time")
        val bot = crafters().first()
        val p = bot.player
        // When it holds the four walls of a ring, Then it puts them up
        p.inventory.clear(); p.inventory.add(Item(Kind.BARRIER.item(1), StealingCreationBarriers.PIECES))
        until(600, "its ring up: ${bot.task}") { p.inventory.getAmount(Kind.BARRIER.item(1)) == 0 && game.barriers.values.any { it.team == game.teamOf(p) } }
    }
}
