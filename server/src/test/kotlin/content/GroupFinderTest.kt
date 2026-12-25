package content

import TestUtils
import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinder
import content.system.groupfinder.GroupFinder.Kind
import content.system.groupfinder.GroupFinderWindow
import content.system.groupfinder.Match
import content.system.groupfinder.PartyStatus
import content.system.groupfinder.RlMembers
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.map.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The Group Finder's groups (content.system.groupfinder): a group is a clan channel; places fill after people first. */
class GroupFinderTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val made = ArrayList<Player>()
    private var clock = 1_000_000L
    private val graardor = Activities.get("graardor")!!
    private val ba = Activities.get("ba")!!

    @BeforeEach fun before() {
        GroupFinder.now = { clock }
        GroupFinder.agents = { emptyList() }
        GroupFinder.idleBots = { emptyList() }
        platform.bots.minigames.MinigameBots.enabledOverride = true // the bots' kind is "off" on a world without them
    }

    @AfterEach fun after() {
        GroupFinder.clear(); Match.clear(); RlMembers.clear()
        GroupFinder.now = platform.clock.GameClock::wallMillis
        platform.bots.minigames.MinigameBots.enabledOverride = null
        made.forEach { (it as AutoCloseable).close() }
    }

    private fun person(name: String, strength: Int = 99) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also {
        made.add(it)
        it.location = Location.create(3222, 3218, 0)
        it.skills.setStaticLevel(Skills.STRENGTH, strength)
    }

    private fun bot(name: String) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER, isBot = true).also { made.add(it) }

    @Test fun aLeaderCanResizeAfterFindWithoutDroppingAnyoneOrTheirInvites() {
        val leader = person("gf_size")
        val guest = person("gf_friend")
        assertNull(GroupFinder.find(leader, graardor, GroupFinder.filter(leader)))
        val group = GroupFinder.groupOf(leader)!!
        assertEquals(3, group.size)
        assertNull(GroupFinder.resize(group, leader, 4))
        assertNull(GroupFinder.join(guest, group))
        assertNotNull(GroupFinder.resize(group, guest, 5))
        assertNotNull(GroupFinder.resize(group, leader, 6))
        group.invited["other"] = clock + 30000
        group.invited["reserved"] = clock + 30000
        assertNotNull(GroupFinder.resize(group, leader, 3))
        group.invited.clear()
        assertNull(GroupFinder.resize(group, leader, 3))
        assertEquals(1, group.room)
        group.state = GroupFinder.IN
        assertNotNull(GroupFinder.resize(group, leader, 4))
        assertEquals(3, group.size)
    }

    @Test fun createMakesTheGroupsOwnChannel() {
        val leader = person("gf_lead")
        val own = ClanRepository("gf_home").also { it.name = "Home"; it.joinRequirement = ClanRank.NONE; ClanRepository.getClans()[it.owner] = it }
        own.enter(leader); leader.communication.clan = own
        val g = GroupFinder.create(leader, graardor, size = 4)!!
        assertSame(g.clan, leader.communication.clan)
        assertEquals("Group ${g.id}", g.clan.name)
        assertSame(g.clan, ClanRepository.getClans()["group ${g.id}"])
        assertEquals(GroupFinder.FORMING, g.state)
        // leaving puts the leader back in the channel they were in, and the group (no person left) ends
        GroupFinder.leave(g, g.member(leader)!!)
        assertSame(own, leader.communication.clan)
        assertFalse(GroupFinder.groups.containsKey(g.id))
        assertNull(ClanRepository.getClans()["group ${g.id}"])
    }

    /** Pest Control's bots stand at its landers and board with a person: its row offers them as the other games' do. */
    @Test fun pestControlsPlacesTakeItsScriptedBots() {
        assertEquals("", GroupFinder.why(Activities.get("pc"), Kind.BOT))
    }

    @Test fun aPersonTakesDamageBeforeTank() {
        val leader = person("gf_role_lead")
        val g = GroupFinder.create(leader, graardor, size = 3, tanks = 1)!!
        assertEquals("Damage", g.member(leader)!!.role, "the leader is not made the tank by creating the group")
        assertEquals("Tank", g.freePlace(), "the tank's place stays open for the next member")
    }

    @Test fun joinAndLeavePassTheLead() {
        val leader = person("gf_lead2"); val other = person("gf_join2")
        val g = GroupFinder.create(leader, graardor, size = 3)!!
        assertNull(GroupFinder.join(other, g))
        assertSame(g.clan, other.communication.clan)
        assertEquals(2, g.members.size)
        GroupFinder.leave(g, g.member(leader)!!)
        assertEquals(other.name, g.leader)
        assertTrue(GroupFinder.groups.containsKey(g.id))
    }

    @Test fun needsAreCheckedOnJoin() {
        val leader = person("gf_lead3"); val weak = person("gf_weak3", strength = 60)
        val g = GroupFinder.create(leader, graardor, size = 3)!!
        assertEquals("${g.name} needs 70 Strength.", GroupFinder.join(weak, g))
        g.combat = 200
        assertTrue(GroupFinder.join(person("gf_strong3"), g)!!.contains("combat 200+"))
    }

    @Test fun aPeopleOnlyFilterNeverFillsFromABotKind() {
        val leader = person("gf_lead4")
        GroupFinder.idleBots = { listOf(bot("gf_bot4")) }
        val g = GroupFinder.create(leader, ba, kinds = Kind.PEOPLE.bit, first = 0)!!
        clock += 60_000
        repeat(3) { GroupFinder.tick(); clock += GroupFinder.FILL_EVERY_MS }
        assertEquals(1, g.members.size)
        assertNull(GroupFinder.fill(g))
    }

    @Test fun tickedKindsFillOnlyAfterPeopleFirst() {
        val leader = person("gf_lead5")
        val bots = listOf(bot("gf_bot5a"), bot("gf_bot5b"))
        GroupFinder.idleBots = { bots }
        val g = GroupFinder.create(leader, ba, kinds = Kind.PEOPLE.bit or Kind.BOT.bit, first = 30)!!
        GroupFinder.tick()
        clock += 29_000; GroupFinder.tick()
        assertEquals(1, g.members.size, "no bot during the people-first time")
        clock += 2_000; GroupFinder.tick()
        assertEquals(2, g.members.size)
        assertEquals(Kind.BOT, g.members[1].kind)
        assertEquals("Attacker", g.members[1].role, "Barbarian Assault's places are its roles")
        GroupFinder.tick()
        assertEquals(2, g.members.size, "one place every ${GroupFinder.FILL_EVERY_MS} ms")
        clock += GroupFinder.FILL_EVERY_MS; GroupFinder.tick()
        assertEquals(3, g.members.size)
        assertSame(g.clan, bots[0].communication.clan, "a scripted bot talks in the group's channel")
        assertTrue(g.clan.players.any { it.name == bots[0].name }, "and is listed in it")
        // When the group ends, Then the bot is out of the channel
        GroupFinder.end(g, "done")
        assertNull(bots[0].communication.clan)
    }

    @Test fun aScriptedBotWithAChannelOfItsOwnKeepsIt() {
        val leader = person("gf_lead5c")
        val own = ClanRepository("gf_bots_own").also { it.joinRequirement = ClanRank.NONE; ClanRepository.getClans()[it.owner] = it }
        val b = bot("gf_bot5c").also { own.enter(it); it.communication.clan = own }
        GroupFinder.idleBots = { listOf(b) }
        val g = GroupFinder.create(leader, ba, kinds = Kind.PEOPLE.bit or Kind.BOT.bit, first = 0)!!
        GroupFinder.tick()
        assertEquals(2, g.members.size)
        assertSame(own, b.communication.clan, "a Clan Wars bot keeps its own channel")
    }

    @Test fun aResidentIsInvitedAndHeldAPlace() {
        val leader = person("gf_lead6")
        val resident = person("gf_res6")
        GroupFinder.agents = { k -> if (k == Kind.RESIDENT) listOf(resident) else emptyList() }
        val g = GroupFinder.create(leader, graardor, size = 3, kinds = Kind.PEOPLE.bit or Kind.RESIDENT.bit, first = 0)!!
        GroupFinder.tick()
        assertTrue(g.invited.containsKey(resident.name))
        assertEquals(1, g.room)
        assertNull(GroupFinder.join(resident, g), "the invited agent takes its place, whatever the ticks")
        assertEquals(2, g.members.size)
    }

    @Test fun anInviteJoinsPastTheListing() {
        val leader = person("gf_lead7"); val friend = person("gf_friend7")
        val g = GroupFinder.create(leader, graardor, size = 3, kinds = Kind.PEOPLE.bit)!!
        g.kinds = 0 // listed for nobody: invites only
        assertEquals("${g.name} is not taking people.", GroupFinder.join(person("gf_stranger7"), g))
        assertNull(GroupFinder.invite(leader, friend))
        assertNull(GroupFinder.join(friend, g))
        assertEquals(2, g.members.size)
    }

    /** An invite is a line to another player: not to one who ignores the leader, and through the mute and flood limit. */
    @Test fun anInviteRespectsIgnoreListsMutesAndTheFloodLimit() {
        val leader = person("gf_lead_ig"); val ignorer = person("gf_ignorer"); val other = person("gf_other")
        val g = GroupFinder.create(leader, graardor, size = 5)!!
        ignorer.communication.blocked.add(leader.name)
        assertEquals("${ignorer.username} is not taking invites from you.", GroupFinder.invite(leader, ignorer))
        // a leader who has just said as much as the chat limit allows invites nobody
        repeat(platform.live.Moderation.FLOOD_MAX) { platform.live.Moderation.refuses(leader) }
        assertEquals("You are sending messages too quickly. Please slow down.", GroupFinder.invite(leader, other))
        assertFalse(other.name in g.asked || ignorer.name in g.asked)
    }

    /** The client's rank for a friend is Friend to General; the owner's and an administrator's are refused. */
    @Test fun aClanRankFromTheClientIsFriendToGeneral() {
        val owner = person("gf_rank_owner")
        val c = core.game.system.communication.Contact("gf_rank_friend")
        owner.communication.contacts["gf_rank_friend"] = c
        core.game.system.communication.CommunicationInfo.updateClanRank(owner, "gf_rank_friend", ClanRank.ADMINISTRATOR)
        core.game.system.communication.CommunicationInfo.updateClanRank(owner, "gf_rank_friend", ClanRank.OWNER)
        assertEquals(ClanRank.FRIEND, c.rank)
    }

    /** /groupfinder does not open over another window. */
    @Test fun theGroupFinderDoesNotOpenOverAnotherWindow() {
        content.system.groupfinder.GroupFinderCommands().defineCommands()
        val p = person("gf_window")
        p.interfaceManager.open(core.game.component.Component(org.rs09.consts.Components.BANK_V2_MAIN_762))
        core.game.system.command.PlayerCommands.run(p, "/groupfinder")
        assertFalse(GroupFinderWindow.isOpen(p))
        assertEquals(org.rs09.consts.Components.BANK_V2_MAIN_762, p.interfaceManager.opened?.id, "the bank stays open")
        p.interfaceManager.close()
        core.game.system.command.PlayerCommands.run(p, "/groupfinder")
        assertTrue(GroupFinderWindow.isOpen(p), "with nothing open it opens")
    }

    @Test fun theLootRuleIsTheChannelsLootShare() {
        val leader = person("gf_lead8"); val other = person("gf_other8")
        val g = GroupFinder.create(leader, graardor, size = 3, loot = GroupFinder.LOOT_COIN)!!
        GroupFinder.join(other, g)
        assertTrue(g.clan.isCoinShare)
        assertEquals(ClanRank.RECRUIT, g.clan.lootRequirement)
        assertTrue(other.communication.isLootShare)
        assertTrue(core.game.node.entity.npc.drop.NPCDropTables.sharesLoot(other, g.clan))
        assertNotNull(GroupFinder.setLoot(g, GroupFinder.LOOT_OFF, other), "only the leader sets it")
        assertNull(GroupFinder.setLoot(g, GroupFinder.LOOT_OFF, leader))
        assertFalse(g.clan.isCoinShare)
        assertEquals(ClanRank.ADMINISTRATOR, g.clan.lootRequirement)
        assertFalse(core.game.node.entity.npc.drop.NPCDropTables.sharesLoot(other, g.clan))
        g.state = GroupFinder.IN
        assertNotNull(GroupFinder.setLoot(g, GroupFinder.LOOT_SHARE, leader), "not once the group is in")
    }

    @Test fun teleportWaitsTwentyMinutes() {
        val leader = person("gf_lead9")
        GroupFinder.create(leader, graardor)
        leader.setAttribute(GroupFinder.TELEPORTED, GroupFinder.now() - 60_000)
        assertEquals("You can use the Group Finder's teleport again in 19 minutes.", GroupFinder.teleport(leader))
        leader.setAttribute(GroupFinder.TELEPORTED, GroupFinder.now() - GroupFinder.TELEPORT_WAIT_MS - 1)
        assertEquals(0L, GroupFinder.teleportLeft(leader))
    }

    @Test fun aLeaverOrLogoutIsGoneAtTheNextTick() {
        val leader = person("gf_lead10"); val other = person("gf_other10")
        val g = GroupFinder.create(leader, graardor, size = 3)!!
        GroupFinder.join(other, g)
        g.clan.leave(other, true); other.communication.clan = null // Leave Chat on the clan tab
        GroupFinder.tick()
        assertEquals(1, g.members.size)
    }

    // ---- matchmaking ----

    private fun champ(name: String, tier: String, rating: Int) = Match.Champ(person(name), "duel_tribrid", tier, rating)

    @Test fun aPersonInRangeComesBeforeAChampion() {
        val champs = listOf(champ("gf_c_nov", "Novice", 600), champ("gf_c_ad", "Adept", 1100))
        Match.champions = { champs }; Match.free = { _, _ -> true }; Match.hold = { _, _ -> }
        val a = person("gf_duel_a"); val b = person("gf_duel_b")
        assertNull(Match.find(a, "duel_tribrid", Kind.PEOPLE.bit or Kind.RL.bit, 0))
        assertNull(Match.find(b, "duel_tribrid", Kind.PEOPLE.bit or Kind.RL.bit, 0))
        Match.tick()
        assertSame(b, Match.search(a)!!.person?.player, "two Novices searching one kit meet")
        assertNull(Match.search(a)!!.champ)
    }

    @Test fun thenTheNearestChampionTier() {
        val champs = listOf(champ("gf_c_nov2", "Novice", 600), champ("gf_c_ad2", "Adept", 1100), champ("gf_c_ex2", "Expert", 1450))
        Match.champions = { champs }; Match.free = { _, _ -> true }; Match.hold = { _, _ -> }
        val novice = person("gf_duel_n")
        Match.find(novice, "duel_tribrid", Kind.PEOPLE.bit or Kind.RL.bit, 30)
        Match.tick()
        assertNull(Match.search(novice)!!.champ, "people first for 30 s")
        clock += 30_000; Match.tick()
        assertEquals("Novice", Match.search(novice)!!.champ!!.tier, "a Novice meets the Novice tier")
        val rated = Match.Search(person("gf_duel_r"), "duel_tribrid", 1400, Kind.PEOPLE.bit or Kind.RL.bit, 0, clock)
        assertEquals("Expert", Match.nearest(rated.player, "duel_tribrid", 1400)!!.tier)
        val peopleOnly = person("gf_duel_p")
        Match.find(peopleOnly, "duel_tribrid", Kind.PEOPLE.bit, 0)
        clock += 60_000; Match.tick()
        assertFalse(Match.search(peopleOnly)!!.found, "no champion unless RL agents are ticked")
    }

    /** Fight on a match teleports straight from anywhere into a ring, which enters the Duel Arena's zone and the ring's in
     *  one step: the zone put Challenge back over the ring's Fight, and neither side could attack. */
    @Test fun aDuelStartedFromOutsideKeepsTheRingsFight() {
        val a = person("gf_ring_a"); val b = person("gf_ring_b")
        a.addExtension(content.minigame.duel.DuelSession::class.java, content.minigame.duel.DuelSession(a, b, false))
        a.interaction.set(core.game.interaction.Option("Fight", 0))
        content.minigame.duel.DuelArenaActivity().enter(a)
        assertEquals("Fight", a.interaction.get(0)?.name)
        val c = person("gf_ring_c") // no duel: the lobby's Challenge, as before
        content.minigame.duel.DuelArenaActivity().enter(c)
        assertEquals("Challenge", c.interaction.get(0)?.name)
    }

    /** A side already in a duel (a stake under way) is never put in a new one: the new session would replace the stake's. */
    @Test fun aMatchNeverStartsOverADuelUnderWay() {
        Match.champions = { emptyList() }; Match.free = { _, _ -> true }; Match.hold = { _, _ -> }
        val a = person("gf_busy_a"); val b = person("gf_busy_b"); val c = person("gf_busy_c")
        Match.find(a, "duel_tribrid", Kind.PEOPLE.bit, 0); Match.find(b, "duel_tribrid", Kind.PEOPLE.bit, 0)
        Match.tick()
        assertSame(b, Match.search(a)!!.person?.player)
        val stake = content.minigame.duel.DuelSession(a, c, true)
        a.addExtension(content.minigame.duel.DuelSession::class.java, stake)
        assertNull(Match.fight(b), "b waits for a")
        assertEquals("One of you is already in a duel.", Match.fight(a))
        assertSame(stake, a.getExtension<Any?>(content.minigame.duel.DuelSession::class.java), "the stake's session stands")
        assertFalse(platform.rl.Seat.seated(a) || platform.rl.Seat.seated(b), "no kit taken")
    }

    /** Each kit row reads its own kit's rating: Tribrid, NH and Main share their rules but not their task. */
    @Test fun eachKitRowReadsItsOwnKitsRating() {
        assertEquals("duel/kit:tribrid", Match.task("duel_tribrid"))
        assertEquals("duel/kit:nh", Match.task("duel_nh"))
        assertEquals("duel/kit:main", Match.task("duel_main"))
        assertEquals("duel[no magic,no range]/kit:pure", Match.task("duel_pure"))
    }

    // ---- RL members ----

    private fun table(vararg e: Pair<String, String>) { RlMembers.targetsOverride = e.associate { (k, v) -> k to RlMembers.Target(k, "walk-2/u01912", v) } }

    @Test fun rlFillsEveryBossWithAPolicyCheckedOrNot() {
        assertEquals("off", GroupFinder.why(graardor, Kind.RL), "no fight server, no table")
        table("graardor" to "checked", "kq" to "not checked", "zilyana" to "underperforms", "ba" to "not checked")
        assertEquals("", GroupFinder.why(graardor, Kind.RL))
        assertEquals("", GroupFinder.why(Activities.get("kq"), Kind.RL), "untested, and on")
        assertEquals("underperforms", GroupFinder.why(Activities.get("zilyana"), Kind.RL))
        assertEquals("not trained", GroupFinder.why(Activities.get("corp"), Kind.RL))
        assertEquals("not checked", GroupFinder.why(ba, Kind.RL), "a minigame still needs its place check")
        // the window says which: checked, untested, or the entry's own note
        assertEquals("checked", RlMembers.label(RlMembers.targets()["graardor"]!!))
        assertEquals("untested", RlMembers.label(RlMembers.targets()["kq"]!!))
        assertEquals("weak alone, better in a full party", RlMembers.label(RlMembers.parse(
            """{"corp": {"policy": "walk-2/u00958", "verdict": "not checked", "note": "weak alone, better in a full party"}}""")["corp"]!!))
        // a checked boss's empty place, after people first, holds a place for the member logging in
        val spawned = ArrayList<GroupFinder.Group>()
        RlMembers.spawn = { g -> spawned.add(g); g.invited["rl_gf1"] = clock + GroupFinder.INVITE_MS; true }
        val g = GroupFinder.create(person("gf_rl_lead"), graardor, size = 3, kinds = Kind.PEOPLE.bit or Kind.RL.bit, first = 0)!!
        assertTrue(g.has(Kind.RL))
        GroupFinder.tick()
        assertEquals(listOf(g), spawned)
        assertEquals(1, g.room, "the member's place is held while it logs in")
        // and a boss whose policy underperforms never fills from RL, whatever the ticks
        val q = GroupFinder.create(person("gf_rl_lead2"), Activities.get("zilyana")!!, kinds = Kind.PEOPLE.bit or Kind.RL.bit, first = 0)!!
        assertFalse(q.has(Kind.RL))
    }

    /** Residents and co-pilots online who never take their invite (most residents) do not keep RL agents from a group's
     *  places: while an agent's invite waits, the next fill is an RL agent, which takes the waiting place when no other is free. */
    @Test fun agentsWhoNeverAnswerDoNotKeepRlAgentsFromTheEmptyPlaces() {
        table("corp" to "not checked")
        val residents = (1..6).map { person("gf_idle_res$it") }
        val copilot = person("gf_idle_cop")
        GroupFinder.agents = { k -> when (k) { Kind.RESIDENT -> residents; Kind.COPILOT -> listOf(copilot); else -> emptyList() } }
        val spawned = ArrayList<String>()
        RlMembers.spawn = { g -> val n = "rl_gf_idle${spawned.size + 1}"; spawned.add(n); RlMembers.runs[n] = RlMembers.Run(g, n); g.invited[n] = clock + GroupFinder.INVITE_MS; true }
        val all = Kind.values().fold(0) { m, k -> m or k.bit }
        val g = GroupFinder.create(person("gf_idle_lead"), Activities.get("corp")!!, size = 5, kinds = all, first = 30)!!
        clock += 30_000; GroupFinder.tick()
        assertEquals(1, GroupFinder.waiting(g).size, "an agent is asked first")
        repeat(4) { clock += GroupFinder.FILL_EVERY_MS; GroupFinder.tick() }
        assertEquals(4, spawned.size, "every empty place an RL agent's within a minute of people first: $spawned, invited ${g.invited.keys}")
        assertEquals(0, g.room)
        assertTrue(GroupFinder.waiting(g).isEmpty(), "the waiting invite's place went to the last RL agent")
    }

    @Test fun rlFillsTheKalphiteKingAndRiseOfTheSixAndItsMemberGoesDownAfterItsPeople() {
        table("kk" to "not checked", "rots" to "not checked")
        for (k in listOf("kk", "rots")) {
            val a = Activities.get(k)!!
            assertEquals("", GroupFinder.why(a, Kind.RL), "$k takes an RL member, untested")
            assertNotNull(platform.rl.Boss.kits(k)?.get("bis"), "$k's kit, by the Group Finder's key")
            assertEquals(a.at, RlMembers.door(a), "$k: it waits outside, where its people go down")
            assertEquals(a.at, RlMembers.waitAt(a))
        }
        // kitted for the Six, its member has done Priest in Peril (the well is in Morytania, which sends others back)
        val leader = person("gf_kk_lead")
        val g = GroupFinder.create(leader, graardor, size = 3)!!
        val rl = person("rl_gf_kk")
        val run = RlMembers.Run(g, rl.name).also { it.player = rl; RlMembers.runs[rl.name] = it }
        RlMembers.prepare(rl, Activities.get("rots")!!, RlMembers.Target("rots", "walk-2/u00958", "not checked", "bis"))
        assertTrue(core.api.isQuestComplete(rl, content.data.Quests.PRIEST_IN_PERIL))
        assertTrue(rl.inventory.containsItem(core.game.node.item.Item(8007)), "the tab for the leave head")
        // it holds outside until a person of its group is down in the lair, then goes into that same lair, not one of its own
        g.members.add(GroupFinder.Member(rl.name, rl, Kind.RL, "Any", null, false))
        content.boss.kalphiteking.KalphiteKing.configure()
        assertFalse(RlMembers.follow(run, g, platform.rl.Team.King), "nobody of its people is down yet")
        val lair = content.boss.kalphiteking.KalphiteKing.enter(leader)
        try {
            assertTrue(RlMembers.follow(run, g, platform.rl.Team.King))
            assertSame(lair, content.boss.kalphiteking.KalphiteKing.lair(rl)); assertFalse(lair.private, "its people's lair: deaths there are the game's own")
        } finally { lair.end() }
    }

    @Test fun aMemberThatCannotWalkInIsPutAtItsDoor() {
        assertEquals(Location.create(2909, 5265, 0), RlMembers.waitAt(Activities.get("zilyana")!!), "outside Zilyana's door, past the rocks")
        assertEquals(Location.create(2839, 5294, 2), RlMembers.waitAt(Activities.get("kreearra")!!), "past the grapple")
        assertEquals(Location.create(2925, 5334, 2), RlMembers.waitAt(Activities.get("kril")!!), "past the stronghold's minions")
        assertEquals(platform.rl.Boss.KQ.start, RlMembers.waitAt(Activities.get("kq")!!), "a lair: where its fight starts, past the tunnel")
    }

    @Test fun aMemberIsKittedForItsBossWithItsDoorsKillcount() {
        val p = person("gf_rl_kit", strength = 1)
        val g = GroupFinder.create(person("gf_rl_kitlead"), graardor)!!
        RlMembers.runs["gf_rl_kit"] = RlMembers.Run(g, "gf_rl_kit").also { it.player = p } // the world's own character: its kit is no fixture world's
        RlMembers.prepare(p, graardor, RlMembers.Target("graardor", "walk-2/u01912", "checked", "bis"))
        assertEquals(platform.scaling.Scaling.count(40, 5), p.getAttribute("gwd:bandoskc", 0), "the door's count, which the door takes")
        assertEquals(1, core.api.getVarbit(p, 3932)); assertEquals(1, core.api.getVarbit(p, 3936))
        assertTrue(p.equipment.containsItem(core.game.node.item.Item(11724)), "the Bandos kit's chestplate")
        assertTrue(p.skills.getStaticLevel(Skills.STRENGTH) >= 70 && p.skills.getStaticLevel(Skills.AGILITY) >= 70)
        assertTrue(p.inventory.containsItem(core.game.node.item.Item(2347)) && p.inventory.containsItem(core.game.node.item.Item(8007)), "a hammer and a tab")
        assertTrue(p.inventory.toArray().count { it != null } <= 28)
        // a lair has no killcount door: no hammer, the tab for the leave head
        val q = person("gf_rl_kit2")
        RlMembers.runs["gf_rl_kit2"] = RlMembers.Run(g, "gf_rl_kit2").also { it.player = q }
        RlMembers.prepare(q, Activities.get("kq")!!, RlMembers.Target("kq", "walk-2/u01912", "checked", "bis"))
        assertFalse(q.inventory.containsItem(core.game.node.item.Item(2347)))
        assertTrue(q.inventory.containsItem(core.game.node.item.Item(8007)))
        // every boss has a teleport now
        assertTrue(Activities.tab(Activities.BOSSES).all { it.at != null })
    }

    @Test fun aMinigameTakesRlOnceItsEntryIsCheckedAndItsBotsFightThroughTheSeats() {
        table("ba" to "checked")
        assertEquals("off", GroupFinder.why(ba, Kind.RL), "its RL bots are off (Seats' dial)")
        try {
            platform.rl.Seats.urlOverride = "http://seats"; platform.rl.Seats.dialOverride["ba"] = true
            assertEquals("", GroupFinder.why(ba, Kind.RL))
        } finally { platform.rl.Seats.urlOverride = null; platform.rl.Seats.dialOverride.clear() }
        val m = GroupFinder.Member("gf_rl_bot", null, Kind.RL, "Attacker", null, false, scripted = true).also { it.tier = "Adept" }
        assertTrue(m.bot, "a minigame's RL bot keeps its own channel, as its controller runs it")
    }

    @Test fun aPersonTakesAnRlMembersPlace() {
        table("graardor" to "checked")
        val g = GroupFinder.create(person("gf_yield_lead"), graardor, size = 3, kinds = Kind.PEOPLE.bit or Kind.RL.bit, first = 0)!!
        val rl = person("rl_gf_y")
        g.members.add(GroupFinder.Member(rl.name, rl, Kind.RL, "Any", null, false))
        g.invited["rl_gf_held"] = clock + GroupFinder.INVITE_MS
        RlMembers.runs["rl_gf_held"] = RlMembers.Run(g, "rl_gf_held") // still logging in: its place is held
        assertEquals(0, g.room)
        assertTrue(GroupFinder.open(graardor).contains(g), "listed for people while an RL member holds a place")
        // the first person takes the held place; the next one the RL member's
        assertNull(GroupFinder.join(person("gf_yield_a"), g))
        assertFalse(g.invited.containsKey("rl_gf_held"))
        assertNull(GroupFinder.join(person("gf_yield_b"), g))
        assertNull(g.members.firstOrNull { it.kind == Kind.RL }, "the RL member gave its place up")
        assertEquals(3, g.members.size)
        assertEquals("${g.name} is full.", GroupFinder.join(person("gf_yield_c"), g), "people never displace people")
    }

    /** People first: a scripted bot gives its place up before an RL member, and a resident after both. */
    @Test fun aPersonTakesABotsPlaceThenAResidents() {
        val g = GroupFinder.create(person("gf_seat_lead"), graardor, size = 3, kinds = GroupFinder.DEFAULT_FILTER, first = 0)!!
        val resident = person("gf_seat_res"); val scripted = bot("gf_seat_bot")
        g.members.add(GroupFinder.Member(resident.name, resident, Kind.RESIDENT, "Any", null, false))
        g.members.add(GroupFinder.Member(scripted.name, scripted, Kind.BOT, "Any", null, false))
        assertTrue(GroupFinder.open(graardor).contains(g), "listed for people while a bot holds a place")
        assertNull(GroupFinder.join(person("gf_seat_a"), g))
        assertNull(g.members.firstOrNull { it.kind == Kind.BOT }, "the scripted bot kept its place")
        assertNotNull(g.members.firstOrNull { it.kind == Kind.RESIDENT }, "the resident went before the bot")
        assertNull(GroupFinder.join(person("gf_seat_b"), g))
        assertEquals(3, g.members.count { it.kind == Kind.PEOPLE })
    }

    @Test fun aMemberHoldsAtTheDoorUntilAPersonComesThenGoesIn() {
        val leader = person("gf_door_lead")
        val g = GroupFinder.create(leader, graardor, size = 3)!!
        val rl = person("rl_gf_door")
        g.members.add(GroupFinder.Member(rl.name, rl, Kind.RL, "Any", null, false))
        val door = Location.create(2864, 5354, 2) // Graardor's killcount door
        val room = platform.rl.Boss.GRAARDOR.floor
        rl.location = door.transform(-2, 3, 0)
        leader.location = Location.create(2915, 3746, 0) // the leader still at the dungeon's entrance
        assertFalse(RlMembers.mayEnter(g, door, room), "the member holds while no person is near")
        leader.location = door.transform(-3, 2, 0)
        assertFalse(RlMembers.mayEnter(g, door, room), "a person at the door: the member still holds; a person calls the way in by going in")
        leader.location = Location.create(2870, 5360, 2)
        assertTrue(RlMembers.mayEnter(g, door, room), "a person in the room: in to them")
        // RL members alone never go in
        val solo = GroupFinder.Group(99, graardor, "rl_gf_door", g.clan).also { it.members.add(GroupFinder.Member(rl.name, rl, Kind.RL, "Any", null, false)) }
        assertFalse(RlMembers.mayEnter(solo, door, room))
        assertEquals(10 * 60_000L, RlMembers.WAIT_MS, "the lesser of the teleport's wait and ten minutes")
    }

    /** A group's people buy a private instance at the door (content.boss.instances): its RL member goes into that one, free,
     *  and fights there as in the public room: its chamber, its fight's anchor and the floor it takes from are the copy's. */
    @Test fun anRlMemberFollowsItsPeopleIntoTheirPrivateInstance() {
        val instances = content.boss.instances.BossInstances
        val leader = person("gf_inst_lead")
        val g = GroupFinder.create(leader, Activities.get("kq")!!, size = 3)!!
        val rl = person("rl_gf_inst")
        g.members.add(GroupFinder.Member(rl.name, rl, Kind.RL, "Any", null, false))
        g.clan.enter(rl); rl.communication.clan = g.clan // the group's channel, as its join puts a member there
        val run = RlMembers.Run(g, rl.name).also { it.player = rl; RlMembers.runs[rl.name] = it }
        val kq = platform.rl.Boss.KQ
        rl.location = kq.start
        assertFalse(RlMembers.followInstance(run, g), "no instance yet: it fights in the public lair")
        leader.inventory.add(core.game.node.item.Item(instances.COINS, 50_000))
        val inst = instances.open(leader, instances.room("kq"))!!
        try {
            leader.location = leader.properties.teleportLocation; leader.properties.teleportLocation = null
            assertSame(inst, RlMembers.groupInstance(g))
            assertTrue(RlMembers.followInstance(run, g))
            rl.location = rl.properties.teleportLocation; rl.properties.teleportLocation = null
            assertSame(inst, instances.of(rl), "the leader's instance, not one of its own")
            assertEquals(1, instances.live.size)
            assertEquals(0, rl.inventory.getAmount(995), "a member never pays")
            assertSame(kq, platform.rl.Boss.chamberOf(rl, platform.rl.Episodes.task(platform.rl.Boss.SEAT_HOUR_TASK)), "its seat's chamber: the Queen's")
            assertEquals(kq.start.transform(inst.dx, inst.dy, 0), platform.rl.Boss.anchorOf(rl, kq), "its fight anchored on the copy")
            assertTrue(RlMembers.floorOf(rl, kq).insideBorder(rl.location) && !kq.floor.insideBorder(rl.location))
        } finally { instances.end(inst) }
    }

    @Test fun membersStandOnTilesOfTheirOwnAtTheDoorAndInTheRoom() {
        val leader = person("gf_dot_lead")
        val g = GroupFinder.create(leader, graardor, size = 4)!!
        val at = RlMembers.waitAt(graardor)
        val first = RlMembers.freeTile(at, emptySet(), platform.rl.Boss.GRAARDOR.floor)!!
        leader.location = first // the person on the tile a member would take first
        val runs = (1..2).map { i -> person("rl_gf_dot$i").let { p -> p.location = at; RlMembers.Run(g, p.name).also { it.player = p; RlMembers.runs[p.name] = it } } }
        val tiles = runs.map { RlMembers.doorTile(it, graardor) }
        assertEquals(3, (tiles + first).toSet().size, "two members at the door: a tile each, neither the person's (no death-dot)")
        for (t in tiles) assertTrue(!platform.rl.Boss.GRAARDOR.floor.insideBorder(t) && RlMembers.standable(t) && t.withinDistance(at, RlMembers.SPREAD), "outside the chamber, by its door: $t")
        assertEquals(tiles[0], RlMembers.doorTile(runs[0], graardor), "a member keeps the tile it holds")
        // in the room: a member on a person's tile steps off to a free tile beside it, and only when it shares one
        val inRoom = Location.create(2870, 5360, 2)
        val m = runs[0].player!!
        leader.location = inRoom; m.location = inRoom; runs[1].player!!.location = at
        val to = RlMembers.unstack(runs[0], m)!!
        assertTrue(to != leader.location && to.getDistance(inRoom) < 2 && RlMembers.standable(to), "one step off the shared tile: $to")
        m.location = to
        assertNull(RlMembers.unstack(runs[0], m), "on a tile of its own it stays")
        // both members on the person's tile: each steps off, to tiles of their own
        val n = runs[1].player!!
        runs[0].stepTo = null; m.location = inRoom; n.location = inRoom
        val steps = listOf(RlMembers.unstack(runs[0], m)!!, RlMembers.unstack(runs[1], n)!!)
        assertEquals(3, (steps + inRoom).toSet().size, "two members step to two tiles: $steps")
    }

    @Test fun aMemberTakesItsOwnDropsAndFoodNeverAnotherPlayersItem() {
        val m = person("rl_gf_loot"); val other = person("gf_loot_other")
        val at = Location.create(2870, 5360, 2)
        m.location = at
        val hilt = core.game.node.item.GroundItemManager.create(core.game.node.item.Item(11704), at, m) // its LootShare drop lands for it
        val theirs = core.game.node.item.GroundItemManager.create(core.game.node.item.Item(11702), at, other)
        val theirShark = core.game.node.item.GroundItemManager.create(core.game.node.item.Item(385), at, other)
        val vial = core.game.node.item.GroundItemManager.create(core.game.node.item.Item(229), at, m)
        val shark = core.game.node.item.GroundItemManager.create(core.game.node.item.Item(385), at.transform(1, 0, 0)) // food nobody owns
        val takes = RlMembers.takeable(platform.rl.Boss.GRAARDOR, m)
        assertTrue(hilt in takes && shark in takes, "its own drop and food nobody owns")
        assertFalse(theirs in takes || theirShark in takes, "never another player's item, food or not")
        assertFalse(vial in takes, "not its own empty vials")
        for (i in listOf(hilt, theirs, theirShark, vial, shark)) core.game.node.item.GroundItemManager.destroy(i)
    }

    @Test fun aMemberTakesFromTheFloorOnceTheBossIsDownThoughHisBodyguardsStand() {
        val g = platform.rl.Boss.GRAARDOR
        val guard = core.game.node.entity.npc.NPC.create(g.minions[0], g.start).also { it.isActive = true }
        val boss = core.game.node.entity.npc.NPC.create(g.boss, g.start).also { it.isActive = true }
        assertTrue(RlMembers.lull(g, listOf(guard)), "a bodyguard alone does not hold the floor shut")
        assertFalse(RlMembers.lull(g, listOf(guard, boss)), "the boss standing does")
    }

    @Test fun aMemberKeepsItsPlaceUntilItsGroupEndsOrAPersonTakesIt() {
        val leader = person("gf_stay_lead")
        val g = GroupFinder.create(leader, graardor)!!
        val rl = person("rl_gf_stay")
        g.members.add(GroupFinder.Member(rl.name, rl, Kind.RL, "Any", null, false))
        g.size = g.members.size // full: the next person takes the member's place
        g.clan.rank(rl.name, ClanRank.RECRUIT); g.clan.enter(rl); rl.communication.clan = g.clan // in its channel, as a member is
        val run = RlMembers.Run(g, rl.name).also { it.player = rl; RlMembers.runs[rl.name] = it }
        assertEquals("fighting General Graardor", RlMembers.role(graardor), "every boss member fights the boss: no tank claimed")
        // Express refused every fight (no key): each failure is tried again, never a reason to leave
        repeat(5) { assertEquals(RlMembers.Next.RETRY, RlMembers.next(run, mapOf("result" to "error: this world takes the character from your login key"))) }
        assertEquals(RlMembers.RETRY_MAX_MS, RlMembers.backoff(run.errors))
        leader.location = Location.create(2915, 3746, 0) // the leader out of the room
        GroupFinder.tick()
        assertNotNull(g.member(rl), "still in the group while a person is")
        // a trip's end: back to restock and to the door; a fight cut at max_ticks goes on in the room
        assertEquals(RlMembers.Next.RESTOCK, RlMembers.next(run, mapOf("result" to "killed", "ended" to "left")))
        assertEquals(0, run.errors)
        assertEquals(RlMembers.Next.ROOM, RlMembers.next(run, mapOf("result" to "timeout", "ended" to "max_ticks")))
        rl.inventory.clear()
        assertEquals("Out of food, restocking, back soon.", RlMembers.restockLine(rl, mapOf("ended" to "left")))
        rl.inventory.add(core.game.node.item.Item(385))
        assertEquals("Restocking, back soon.", RlMembers.restockLine(rl, mapOf("ended" to "left")))
        assertEquals("Died, restocking, back soon.", RlMembers.restockLine(rl, mapOf("ended" to "death")))
        // a person takes its place, and it says so
        assertNull(GroupFinder.join(person("gf_stay_b"), g))
        assertNull(g.member(rl))
        assertEquals("Gf Stay B takes my place: leaving.", run.said.last())
        // the group's end
        val g2 = GroupFinder.create(person("gf_stay_lead2"), graardor, size = 2)!!
        val q = person("rl_gf_stay2")
        g2.members.add(GroupFinder.Member(q.name, q, Kind.RL, "Any", null, false))
        val run2 = RlMembers.Run(g2, q.name).also { it.player = q; RlMembers.runs[q.name] = it }
        GroupFinder.end(g2, "")
        assertEquals("The group ended: leaving.", run2.said.last())
    }

    @Test fun theClanTabsButtonOpensTheGroupFinderAndItsGearClanSetup() {
        content.interfaces.ClanTabInterface().defineInterfaceListeners() // as the world registers them at start
        content.system.groupfinder.GroupFinderListener().defineInterfaceListeners()
        val p = person("gf_tab")
        val tab = core.game.component.Component(GroupFinderWindow.CLAN_TAB)
        core.game.interaction.InterfaceListeners.run(p, tab, 155, 9, -1, -1) // the button that read Clan Setup
        assertTrue(GroupFinderWindow.isOpen(p))
        p.interfaceManager.close()
        core.game.interaction.InterfaceListeners.run(p, tab, 155, GroupFinderWindow.CLAN_SETUP, -1, -1) // the gear above LootShare
        assertEquals(590, p.interfaceManager.opened?.id)
    }

    @Test fun aPlayerPicksTheirOwnPlace() {
        val leader = person("gf_role_lead")
        val g = GroupFinder.create(leader, graardor, size = 3, tanks = 1)!!
        val me = g.member(leader)!!
        assertEquals("Damage", me.role, "a person takes Damage before Tank")
        // a click on your own row: the next kind of place that is free
        assertNull(GroupFinder.cycleRole(g, me)); assertEquals("Tank", me.role)
        assertNull(GroupFinder.cycleRole(g, me)); assertEquals("Damage", me.role)
        // a place another holds is not yours to take
        val other = person("gf_role_b")
        assertNull(GroupFinder.join(other, g))
        assertNull(GroupFinder.cycleRole(g, g.member(other)!!)); assertEquals("Tank", g.member(other)!!.role)
        assertEquals("No other place in ${g.name} is free.", GroupFinder.cycleRole(g, me)); assertEquals("Damage", me.role)
        // Create's Listed-as card: the draft's own place, given to the leader
        val d = GroupFinderWindow.Draft(graardor, leader).also { it.size = 3; it.tanks = 1 }
        assertEquals(listOf("Tank", "Damage"), d.roles()); assertEquals("Damage", d.ownRole())
        d.role = "Tank"
        val h = GroupFinder.create(person("gf_role_c"), graardor, size = 3, tanks = 1, role = d.ownRole())!!
        assertEquals("Tank", h.members[0].role)
    }

    @Test fun aBossGroupCountsItsBossKillsOnly() {
        val leader = person("gf_kc_lead")
        val g = GroupFinder.create(leader, graardor)!!
        GroupFinder.killed(core.game.node.entity.npc.NPC(6261), leader) // a bodyguard
        assertEquals(0, g.kills)
        assertEquals(GroupFinder.FORMING, g.state, "a bodyguard's death is no kill: the group is not in yet")
        GroupFinder.killed(core.game.node.entity.npc.NPC(6260), leader) // General Graardor
        assertEquals(1, g.kills); assertEquals(GroupFinder.IN, g.state)
        // the Queen's first form is no kill; her second is
        val q = GroupFinder.create(person("gf_kc_lead2"), Activities.get("kq")!!)!!
        GroupFinder.killed(core.game.node.entity.npc.NPC(1158), q.members[0].player!!)
        GroupFinder.killed(core.game.node.entity.npc.NPC(1160), q.members[0].player!!)
        assertEquals(1, q.kills)
        // a minigame's group counts what its members kill
        val b = GroupFinder.create(person("gf_kc_lead3"), ba)!!
        GroupFinder.killed(core.game.node.entity.npc.NPC(6261), b.members[0].player!!)
        assertEquals(1, b.kills)
    }

    private fun assertNotSame(a: Any?, b: Any?, message: String) = org.junit.jupiter.api.Assertions.assertNotSame(a, b, message)

    /** The Party Panel's answer: the whole group's hitpoints and prayer wherever they are, a varp counting each change,
     *  to its members alone and only while the group lasts. */
    @Test fun aGroupIsToldEachOthersHitpointsAndPrayer() {
        val leader = person("gf_hp1"); val far = person("gf_hp2"); val stranger = person("gf_hp3")
        val g = GroupFinder.create(leader, graardor, size = 3)!!
        assertNull(GroupFinder.join(far, g))
        far.location = Location.create(2850, 5300, 2)
        fun told(p: Player) = (org.json.simple.JSONValue.parse(PartyStatus.answer(p.name)) as Map<*, *>)["members"] as List<*>
        fun count(p: Player) = core.api.getVarp(p, PartyStatus.VARP_CHANGED)
        GroupFinder.tick()
        val before = count(leader)
        assertTrue(before > 0)
        GroupFinder.tick()
        assertEquals(before, count(leader), "nothing changed, nothing sent")
        far.skills.lifepoints = 3
        GroupFinder.tick()
        assertEquals(before + 1, count(leader))
        val other = told(leader)[1] as Map<*, *>
        assertEquals(listOf(3L, far.skills.maximumLifepoints.toLong(), "away"), listOf(other["hp"], other["maxHp"], other["where"]))
        far.location = Location.create(3222, 3218, 1)
        GroupFinder.tick()
        assertEquals("floor", (told(leader)[1] as Map<*, *>)["where"])
        // where they are, for the world map, is always the newest but is no change to read for
        val still = count(leader)
        far.location = Location.create(3223, 3219, 1)
        GroupFinder.tick()
        val moved = told(leader)[1] as Map<*, *>
        assertEquals(listOf(3223L, 3219L, 1L), listOf(moved["x"], moved["y"], moved["z"]))
        assertEquals(still, count(leader), "a step alone, nothing sent")
        assertEquals(2, told(far).size)
        assertEquals(0, told(stranger).size)
        assertEquals(0, count(stranger))
        GroupFinder.end(g, "")
        assertEquals(0, told(leader).size)
        assertEquals(0, count(leader))
    }
}
