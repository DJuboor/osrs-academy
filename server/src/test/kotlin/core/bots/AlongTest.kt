package core.bots

import TestUtils
import content.bots.Adventurer
import content.bots.CoalMiner
import content.bots.CowKiller
import core.game.bots.AIPlayer
import core.game.bots.GeneralBotCreator
import core.game.bots.Script
import core.game.bots.SkillingBotAssembler
import core.game.container.Container
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.Point
import core.game.world.repository.Repository
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.Along
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.bountyhunter.BountyHunterBots
import platform.bots.minigames.clanwars.ClanWarsBots
import platform.bots.minigames.fistofguthix.FistOfGuthixBots
import platform.bots.world.WorldBots

/** An update's next server (platform.relay.Crossing) has every bot of the one before it about its players; here both are this one. */
class AlongTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            core.game.ge.GEDB.init(java.io.File.createTempFile("along", ".db").apply { deleteOnExit() }.absolutePath)
        }
    }

    private val scripts = ArrayList<Script>()
    private val games = listOf(WorldBots, BountyHunterBots, ClanWarsBots, FistOfGuthixBots)
    init { MinigameBots.enabledOverride = true; games.forEach { it.clear() } }

    @AfterEach fun tidy() {
        MinigameBots.enabledOverride = null; games.forEach { it.clear() }
        walkers().forEach { it.running = false; AIPlayer.deregister((it.bot as AIPlayer).uid) }
    }

    private fun pulses() = GameWorld.Pulser.currentPulses.filterIsInstance<GeneralBotCreator.BotScriptPulse>().filter { it.botScript.running && it.botScript.bot.isActive }
    private fun walkers() = pulses().map { it.botScript }
    private fun walker(s: Script, at: Location) = s.also { GeneralBotCreator(it, SkillingBotAssembler().produce(SkillingBotAssembler.Wealth.AVERAGE, at)); TestUtils.advanceTicks(1, false) }
    /** What one server writes, as the other reads it. */
    private fun sent() = JSONParser().parse(JSONObject(mapOf(*Along.written())).toJSONString()) as JSONObject

    private fun items(c: Container) = c.toArray().map { it?.id to it?.amount }
    private fun who(p: Player) = listOf(p.username, p.index, p.location, p.direction, items(p.equipment), items(p.inventory), p.properties.currentCombatLevel, p.appearance.gender,
        p.appearance.appearanceCache.map { it.look to it.color }, p.walkingQueue.queue.map { it.x to it.y }, p.settings.isRunToggled, p.properties.spawnLocation, p.skills.lifepoints)
    private fun who(b: MinigameBot) = who(b.player) + listOf(b.profile, b.memory.filterValues { Along.text(it) != null }, b.gamesPlayed, b.gamesToPlay)

    @Test fun theScriptedOnesGoOnWithWhatTheyDid() {
        val at = Location.create(3222, 3218, 0)
        val miner = walker(CoalMiner(), at) as CoalMiner
        val traveller = walker(Adventurer(CombatStyle.RANGE), at.transform(2, 0, 0)) as Adventurer
        miner.state = CoalMiner.State.TO_BANK; miner.ladderSwitch = true; miner.bot.bank.add(Item(453, 81)); miner.bot.skills.setStaticLevel(Skills.MINING, 63)
        miner.bot.walkingQueue.reset(); miner.bot.walkingQueue.addPath(at.x, at.y + 5)
        traveller.city = Location.create(2965, 3380, 0); traveller.geWait = 7; traveller.freshspawn = false
        pulses().forEach { it.randomDelay = 50 } // resting between two things, as often: it walks on and does nothing new
        val were = listOf(miner, traveller).map { who(it.bot) }
        val o = sent()
        walkers().forEach { it.running = false; AIPlayer.deregister((it.bot as AIPlayer).uid) }
        val other = walker(CowKiller(), at)

        Along.carryOn(o)
        val now = walkers()
        assertEquals(were, now.map { who(it.bot) }); assertTrue(pulses().all { it.randomDelay == 50 }); assertFalse(other.bot.isActive, "those it began with have gone")
        (now[0] as CoalMiner).let { assertEquals(CoalMiner.State.TO_BANK, it.state); assertTrue(it.ladderSwitch); assertNotNull(it.overlay); assertEquals(81, it.bot.bank.getAmount(453)) }
        (now[1] as Adventurer).let { assertEquals(CombatStyle.RANGE, it.style); assertEquals(Location.create(2965, 3380, 0), it.city); assertEquals(7, it.geWait); assertFalse(it.freshspawn) }
        // the world comes a moment after they do: the same ones, a step on
        ((o["walkers"] as List<*>)[0] as MutableMap<Any?, Any?>)["at"] = listOf(at.x + 1, at.y + 1, 0)
        Along.carryOn(o)
        assertEquals(now, walkers()); assertEquals(at.transform(1, 1, 0), now[0].bot.location)
        TestUtils.advanceTicks(5, false)
        assertNotEquals(at.transform(1, 1, 0), now[0].bot.location, "and walks on")
    }

    @Test fun aLobbysCrowdIsTheSamePeople() {
        val old = List(6) { FistOfGuthixBots.spawn() } + List(4) { BountyHunterBots.spawn() } + List(7) { ClanWarsBots.spawn() } + WorldBots.spawn()
        for (b in old.filter { it in BountyHunterBots.bots }) { BountyHunterBots.crowd.habit(b); b.memory["crowd:spot"] = Location.create(3158, 3678, 0) }
        val clan = ClanWarsBots.clans.first(); assertTrue(clan.leader in old)
        val were = old.map { who(it) }
        val o = sent()
        games.forEach { it.clear() }
        val others = listOf(FistOfGuthixBots, ClanWarsBots, WorldBots).map { it.spawn() }
        val named = ((o["residents"] as List<*>)[0] as MutableMap<Any?, Any?>); named["name"] = others[0].name // as one of the other server's own is called

        repeat(2) { // as they come ahead, and again with the world
            Along.carryOn(o)
            val now = games.sortedBy { listOf(FistOfGuthixBots, BountyHunterBots, ClanWarsBots, WorldBots).indexOf(it) }.flatMap { it.bots }
            assertEquals(were.map { if (it[0] == old.last().name) listOf(others[0].name) + it.drop(1) else it }.toSet(), now.map { who(it) }.toSet()); assertEquals(old.size, now.size)
            assertTrue(now.all { b -> Repository.players.filter { it != null && it.username == b.name } == listOf(b.player) }, "one of each name")
        }
        assertTrue(others.none { it.player.isActive })
        assertTrue(ClanWarsBots.bots.all { it.side === clan && it.player.communication.clan === clan.repo && clan.repo != null }); assertEquals(1, ClanWarsBots.bots.count { clan.leader === it })
    }

    @Test fun whatAnOlderServerDoesNotSendIsDoneWithout() {
        val bot = WorldBots.spawn(); val fog = FistOfGuthixBots.spawn()
        val o = sent()
        val known = setOf("name", "at", "faces", "role", "levels", "tier", "aggression", "competence", "appearance", "worn", "carried", "home", "to", "leg", "trip", "keeps", "wants")
        for (r in o["residents"] as List<*>) (r as MutableMap<*, *>).keys.retainAll(known)
        o.keys.retainAll(setOf("residents"))
        val was = listOf(bot.name, bot.player.location, items(bot.player.equipment), items(bot.player.inventory), WorldBots.home(bot))
        WorldBots.clear()
        Along.carryOn(o)
        val now = WorldBots.bots.single()
        assertEquals(was, listOf(now.name, now.player.location, items(now.player.equipment), items(now.player.inventory), WorldBots.home(now)))
        assertEquals(listOf(fog), FistOfGuthixBots.bots, "a kind it says nothing of keeps those here")
        Along.carryOn(JSONObject())
        assertEquals(listOf(now), WorldBots.bots)
    }

    /** A game of its own, whose bots are in it when their memory says so. */
    private object Game : PopulationController("fog") {
        override val spawnArea = FistOfGuthixBots.spawnArea
        override fun population() = 3
        override fun peopleAround() = false
        override fun newProfile() = FistOfGuthixBots.newProfile()
        override fun think(bot: MinigameBot) {}
        override fun committed(bot: MinigameBot) = bot.memory["in"] == true
    }

    @Test fun oneInAGameStaysInIt() {
        val stays = Game.spawn().also { it.memory["in"] = true }; val goes = Game.spawn()
        val come = Game.written()
        assertEquals(listOf(goes.name), come.map { it["name"] }, "its game ends where it began")
        Game.despawn(goes)
        val lobby = Game.spawn(); val more = List(2) { Game.spawn().also { it.memory["in"] = true } }
        try {
            Game.comeAlong(come.map { JSONParser().parse(it.toJSONString()) as JSONObject })
            assertFalse(lobby.player.isActive); assertTrue(goes.name in Game.bots.map { it.name })
            assertEquals(3, Game.bots.size, "no more than there is room for, so nobody has to leave the lobby")
            assertEquals(2, (more + stays).count { it.player.isActive })
        } finally { Game.clear() }
    }
}
