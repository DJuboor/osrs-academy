package core.live

import MockPlayer
import content.data.Quests
import content.minigame.duel.DuelArea
import content.minigame.duel.DuelSession
import core.api.setAttribute
import core.game.container.Container
import core.game.global.action.DropListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.request.RequestType
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.rl.LockstepTest
import core.rl.ReplayTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.accounts.LoginTokens
import platform.agent.ToolError
import platform.live.Ladder
import platform.live.LadderTicker
import platform.rl.Duel
import platform.rl.Seat
import java.io.File
import java.sql.DriverManager

/**
 * The Ladder's matches (platform.live.Ladder): the queue pairs entrants of one ladder, or an entrant with the scripted
 * anchor; duel-kits puts one drawn kit on both sides, duel-byok each side's own kit, sealed until the fight, checked
 * against its brackets; and however a match ends nothing of a kit stays with anyone: not traded, dropped or banked in it,
 * not kept at a death, a logout or a disconnect, each character's own gear, stats and bank back exactly.
 */
@Suppress("UNCHECKED_CAST")
class LadderMatchTest {
    companion object {
        private val ticker = LadderTicker()
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
            GameWorld.tickListeners.add(ticker)
        }
        @AfterAll @JvmStatic fun restore() { GameWorld.tickListeners.remove(ticker); ReplayTest.restore() }
        private var arenaUp = false
        private const val BYOK = "duel-byok/10m/zerker"
    }

    private val db = File.createTempFile("ladder", ".db").also { it.deleteOnExit() }
    private val none = Ladder.Spend(null, null, null)
    private val made = ArrayList<Player>()

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true\nladder = true")
        val connect = LoginTokens.connect
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Ladder.file = File.createTempFile("ladder", ".json").also { it.deleteOnExit() }
        Ladder.clear(); Ladder.anchoring = false; Ladder.draw = { Duel.PURE }; Ladder.price = { 1000L }
        LockstepTest.lockstep {
            if (!arenaUp) { core.game.world.map.zone.ZoneBuilder.configure(content.minigame.duel.DuelArenaActivity()); arenaUp = true }
            try { block() } finally {
                made.forEach { Repository.removePlayer(it) }; made.clear()
                Ladder.clear(); Ladder.anchoring = true; Ladder.maxTicks = 3000
                LoginTokens.connect = connect; db.delete()
            }
        }
    }

    /** A person with a life of their own: levels and XP, hurt, a pack, a sword, a bank, the Lunar book, no quests done. */
    private fun person(name: String): Player = TestUtils.getMockPlayer(name).also { q ->
        made.add(q)
        q.session.lastPing = Long.MAX_VALUE; q.setAttribute("tutorial:complete", true)
        q.skills.addExperience(Skills.ATTACK, 30_000.0); q.skills.addExperience(Skills.STRENGTH, 12_345.0)
        q.skills.setStaticLevel(Skills.HITPOINTS, 40); q.skills.lifepoints = 23
        q.skills.setStaticLevel(Skills.PRAYER, 31); q.skills.prayerPoints = 12.0
        q.skills.setLevel(Skills.ATTACK, q.skills.getStaticLevel(Skills.ATTACK) + 3) // a boost on
        q.settings.specialEnergy = 60; q.settings.attackStyleIndex = 1
        q.inventory.add(Item(Items.COINS_995, 1234)); q.inventory.add(Item(Items.LOBSTER_379)); q.inventory.add(Item(Items.SHARK_385, 2))
        q.equipment.replace(Item(Items.BRONZE_SWORD_1277), 3); q.equipment.replace(Item(Items.LEATHER_BODY_1129), 4)
        q.bank.add(Item(Items.RUNE_PLATEBODY_1127)); q.bank.add(Item(Items.COINS_995, 500))
        q.spellBookManager.setSpellBook(SpellBookManager.SpellBook.LUNAR)
    }

    /** Everything a kit could change on [q], but run energy (it regenerates as ticks pass), as one string. */
    private fun own(q: Player): String {
        fun c(x: Container) = x.toArray().withIndex().filter { it.value != null }.joinToString(",") { (i, it) -> "$i:${it!!.id}x${it.amount}c${it.charge}" }
        return listOf("skills " + (0 until 24).joinToString(",") { "${q.skills.getStaticLevel(it)}/${q.skills.getLevel(it)}/${q.skills.getExperience(it)}" },
            "hitpoints ${q.skills.lifepoints}", "prayer ${q.skills.prayerPoints}", "special ${q.settings.specialEnergy}",
            "style ${q.settings.attackStyleIndex}", "total xp ${q.skills.experienceGained}", "inventory ${c(q.inventory)}", "worn ${c(q.equipment)}",
            "bank ${c(q.bank)}", "book ${q.spellBookManager.spellBook}", "quests ${listOf(Quests.LOST_CITY, Quests.DESERT_TREASURE, Quests.MONKEY_MADNESS).map { q.questRepository.getStage(it) }}",
            "quest points ${q.questRepository.points}").joinToString(" | ")
    }

    private fun step(n: Int = 1) = platform.rl.Lockstep.step(n)
    private fun stepUntil(max: Int = 60, done: () -> Boolean) { var n = 0; while (!done() && n++ < max) step() }
    private fun fighting(q: Player) = q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1
    private fun worn(q: Player) = (0 until 14).mapNotNull { q.equipment[it]?.id }.sorted()
    private fun nothingOnTheGround(vararg qs: Player) = GroundItemManager.getItems().none { g -> g.isActive && qs.any { g.droppedBy(it) } }
    private fun entrant(account: String) = Ladder.enter(account, "bot", "bot", "", "", "", "", none)

    /** [a] and [b] queued on [ladder] (in their kits on a duel-byok one) and into the fight, its countdown over. */
    private fun matched(a: Player, b: Player, ladder: String = Ladder.KITS, ka: Duel.Build? = null, kb: Duel.Build? = null) {
        Ladder.join(a.username, entrant(a.username + "_acct"), ladder, ka, ka?.let { Ladder.worth(it) })
        Ladder.join(b.username, entrant(b.username + "_acct"), ladder, kb, kb?.let { Ladder.worth(it) })
        stepUntil(40) { fighting(a) }
        assertTrue(fighting(a) && fighting(b) && Seat.seated(a) && Seat.seated(b), "both in the fight, in their kits")
    }

    /** [q] forfeits, and the match is over for both. */
    private fun forfeit(q: Player, foe: Player) {
        DuelArea.handleForfeit(q)
        q.dialogueInterpreter.actions.removeLast().handle(q, 2)
        stepUntil { !Seat.seated(q) && !Seat.seated(foe) }
        step(3) // nothing comes back after
    }

    /** A loadout as the kernel's Build::text writes it: [b]'s pieces, supplies and book (stats the bracket sets). */
    private fun text(b: Duel.Build, book: String = b.spellbook, boosts: String = "") =
        "stats=1,1,1,1,1,1,1;sets=${b.sets.joinToString("/") { it.joinToString(",") }};items=${b.items.joinToString(",")};food=${b.food}x${b.foods};" +
            "combo=${b.combo}x${b.combos};pots=${(0 until 6).joinToString(",") { (b.potions.getOrNull(it)?.second ?: 0).toString() }};boosts=$boosts;eagle=0;mystic=0;smite=0;" +
            "ammo=${b.ammo?.let { "${it.first}x${it.second}" } ?: "0x0"};runes=0;book=$book;quests="

    @Test fun theQueuePairsEntrantsOfOneLadderAndNoneWithoutItsDial() = world {
        val a = person("ldqa"); val b = person("ldqb"); val c = person("ldqc")
        val ea = entrant("ldq_one")
        Ladder.join(a.username, ea, Ladder.KITS)
        Ladder.join(c.username, ea, Ladder.KITS)
        Ladder.join(b.username, entrant("ldq_two"), BYOK, Ladder.seal(text(Duel.PURE), BYOK).first, 1L)
        step(3)
        assertNull(Ladder.state(a.username)["match"], "an entrant's two characters, and two ladders, make no match")
        assertThrows(ToolError::class.java) { Ladder.join(b.username, entrant("ldq_two"), Ladder.KITS, Duel.PURE, 1L) }
        Ladder.join(b.username, entrant("ldq_two"), Ladder.KITS)
        stepUntil(40) { fighting(b) }
        val m = Ladder.state(b.username)["match"] as Map<String, Any?>
        assertEquals(ea.id, m["foe_entrant"]); assertEquals(worn(b), worn(Repository.getPlayerByName(m["foe"].toString())!!), "one drawn kit on both sides")
        forfeit(b, Repository.getPlayerByName(m["foe"].toString())!!)
        assertEquals(ea.id, (Ladder.table(Ladder.KITS).first { it["wins"] == 1 })["entrant"], "a forfeit is the other's win, rated on its ladder")
        // off its dial the world plays none
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val e = assertThrows(ToolError::class.java) { Ladder.tools.first { it.name == "ladder_queue" }.run(mapOf("player" to "ldqa", "entrant" to "bot", "ladder" to Ladder.KITS)) }
        assertTrue("Express" in e.message!!, e.message)
        step(3)
        assertNull(Ladder.state(c.username)["match"], "nor pairs its queue")
    }

    @Test fun aMatchWithNoResultEndsUnratedWithBothTheirOwnBack() = world {
        val a = person("ldidla"); val b = person("ldidlb")
        val before = own(a) to own(b)
        Ladder.maxTicks = 60
        matched(a, b) // and neither swings
        stepUntil(120) { !Seat.seated(a) && !Seat.seated(b) }
        step(3)
        assertEquals(before, own(a) to own(b), "their own, exactly")
        assertNull(a.getExtension<DuelSession>(DuelSession::class.java)); assertNull(b.getExtension<DuelSession>(DuelSession::class.java))
        assertEquals("no result in 60 ticks", (Ladder.state(a.username)["last"] as Map<*, *>)["note"])
        assertTrue(Ladder.table(Ladder.KITS).none { it["wins"] != 0 }, "unrated")
        Ladder.join(a.username, entrant(a.username + "_acct"), Ladder.KITS)
        Ladder.join(b.username, entrant(b.username + "_acct"), Ladder.KITS)
        stepUntil(40) { fighting(a) }
        assertTrue(fighting(a), "free for the next match")
    }

    @Test fun theScriptedAnchorFightsAVersionDueOneInTheDrawnKit() = world {
        Ladder.anchoring = true
        for (n in Ladder.ANCHORS.flatMap { it.characters }) TestUtils.getMockPlayer(n).also { it.session.lastPing = Long.MAX_VALUE; made.add(it) }
        val q = person("ldanchor")
        val before = own(q)
        val e = entrant("ldanchor_acct")
        Ladder.join(q.username, e, Ladder.KITS)
        stepUntil(40) { fighting(q) }
        val m = Ladder.state(q.username)["match"] as Map<String, Any?>
        assertEquals(Ladder.SCRIPTED, m["foe_entrant"], "a new version is due an anchor")
        val foe = Repository.getPlayerByName(m["foe"].toString())!!
        assertEquals(worn(q), worn(foe)); assertEquals(Duel.PURE.sets[0].sorted(), worn(q))
        stepUntil(600) { !Seat.seated(q) } // it never swings back
        step(3)
        assertEquals(before, own(q), "their own, exactly")
        val row = Ladder.table(Ladder.KITS).firstOrNull { it["entrant"] == e.id } ?: throw AssertionError("no rated result: ${Ladder.state(q.username)["last"]}")
        assertEquals(1, row["matches"]); assertEquals(0, row["wins"]); assertTrue((row["rating"] as Double) < 1000.0)
    }

    /** A person the anchor beats wakes in the arena's hospital, as after any duel, not at home. */
    @Test fun aLoserToTheAnchorWakesInTheHospital() = world {
        Ladder.anchoring = true
        for (n in Ladder.ANCHORS.flatMap { it.characters }) TestUtils.getMockPlayer(n).also { it.session.lastPing = Long.MAX_VALUE; made.add(it) }
        for ((name, ladder) in listOf("ldanchork" to Ladder.KITS, "ldanchorb" to BYOK)) {
            val q = person(name)
            if (ladder == BYOK) Ladder.join(q.username, entrant(name + "_acct"), ladder, Ladder.seal(text(Duel.PURE), ladder).first, 1L)
            else Ladder.join(q.username, entrant(name + "_acct"), ladder)
            stepUntil(40) { fighting(q) }
            assertTrue(fighting(q), "$ladder: in a fight with the anchor")
            q.skills.lifepoints = 1
            stepUntil(600) { !Seat.seated(q) }
            step(10)
            assertTrue(DuelArea.RESPAWN_LOCATIONS.any { it.getDistance(q.location) <= 6 }, "$ladder: in the hospital, not at ${q.location}")
        }
    }

    @Test fun aByokKitIsSealedUntilTheFightAndWornAtItsBracketsStats() = world {
        val a = person("ldseala"); val b = person("ldsealb")
        val (ka, _) = Ladder.seal(text(Duel.PURE), BYOK)
        val (kb, _) = Ladder.seal(text(Duel.ZERKER_BUDGET), BYOK)
        Ladder.join(a.username, entrant("ldseal_a"), BYOK, ka, 1L); Ladder.join(b.username, entrant("ldseal_b"), BYOK, kb, 2L)
        stepUntil(10) { Seat.seated(a) }
        assertFalse(fighting(a), "the countdown")
        assertEquals("sealed until the fight", (Ladder.state(a.username)["match"] as Map<String, Any?>)["foe_kit"])
        stepUntil(40) { fighting(a) }
        assertEquals(kb.kit(), (Ladder.state(a.username)["match"] as Map<String, Any?>)["foe_kit"], "the foe's kit once the fight is on")
        assertEquals(Duel.PURE.sets[0].sorted(), worn(a)); assertEquals(Duel.ZERKER_BUDGET.sets[0].sorted(), worn(b), "each side in its own kit")
        for ((k, v) in Ladder.BUILDS.getValue("zerker")) { val i = Skills.SKILL_NAME.indexOf(k); assertEquals(v, a.skills.getStaticLevel(i), k); assertEquals(v, b.skills.getStaticLevel(i), k) }
        forfeit(a, b)
        assertEquals(listOf("ldseal_b/bot@1"), Ladder.table(BYOK).filter { it["wins"] == 1 }.map { it["entrant"] })
    }

    @Test fun aByokKitOffTheListOverItsBudgetOrOutOfItsBracketIsRefused() = world {
        Ladder.price = { id -> if (id == Items.ARMADYL_GODSWORD_11694) 20_000_000L else 1000L }
        fun refused(why: String, kit: String, ladder: String = BYOK) = assertThrows(ToolError::class.java) { Ladder.seal(kit, ladder) }.message!!.let { assertTrue(why in it, it) }
        val main = text(Duel.MAIN, boosts = "${core.game.node.entity.player.link.prayer.PrayerType.PIETY.ordinal}")
        refused("budget is 10,000,000", main, "duel-byok/10m/main") // the godsword alone is over 10M
        val (k, w) = Ladder.seal(main, "duel-byok/unlimited/main")
        assertEquals(Ladder.BUILDS["main"], k.stats, "the bracket's stats, whatever the text says")
        assertEquals(Ladder.worth(k), w); assertTrue(w > 20_000_000L)
        refused("Piety asks", text(Duel.PURE, boosts = "${core.game.node.entity.player.link.prayer.PrayerType.PIETY.ordinal}"), "duel-byok/unlimited/zerker")
        refused("not on the Ladder's list", text(Duel.PURE).replace("sets=4151", "sets=1038")) // a party hat is no kit's
        refused("asks 45 Defence", text(Duel.ZERKER_BUDGET), "duel-byok/1m/pure") // a berserker helm on a pure
        refused("two pieces in one slot", text(Duel.PURE).replace("sets=4151", "sets=4151,4587"))
        refused("28", text(Duel.PURE).replace("food=385x19", "food=385x29"))
        refused("Lunar", text(Duel.PURE, book = "lunar").replace("food=385x19", "food=385x10"), "duel-byok/1m/pure")
        refused("Build::text", "sets=4151")
        // every bracket has its frozen anchor kit, in the bracket and under its budget
        for (l in Ladder.ladders().drop(1)) assertNotNull(Ladder.anchorKit(l), l)
    }

    // ---- nothing of a kit leaves the match ----

    @Test fun aKitIsNeverTraded() = world {
        val a = person("ldtradea"); val b = person("ldtradeb"); val by = person("ldtradeby")
        val before = own(a)
        matched(a, b)
        by.location = a.location
        for ((x, y) in listOf(a to by, by to a, a to b)) assertFalse(x.requestManager.request(y, RequestType.TRADE), "${x.username} trading ${y.username}")
        forfeit(a, b)
        assertEquals(before, own(a)); assertTrue(by.inventory.toArray().filterNotNull().none { it.id in Duel.PURE.sets.flatten() })
    }

    @Test fun aKitIsNeverDropped() = world {
        val a = person("lddropa"); val b = person("lddropb")
        val before = own(a)
        matched(a, b)
        val dagger = a.inventory.toArray().first { it?.id == Items.DRAGON_DAGGERP_PLUS_PLUS_5698 }!!
        setAttribute(a, "interact:option", "drop")
        DropListener.drop(a, dagger)
        step(2)
        assertTrue(a.inventory.containsItem(Item(Items.DRAGON_DAGGERP_PLUS_PLUS_5698)) && nothingOnTheGround(a), "kept in the pack, nothing on the ground")
        forfeit(a, b)
        assertEquals(before, own(a)); assertTrue(nothingOnTheGround(a, b))
    }

    @Test fun aKitIsNeverBanked() = world {
        val a = person("ldbanka"); val b = person("ldbankb")
        val before = own(a)
        matched(a, b)
        a.bank.open(); a.bank.openDepositBox()
        assertFalse(a.bank.isOpen); assertTrue(a.interfaceManager.opened?.id !in listOf(11, 762), "neither the bank nor a deposit box opens")
        forfeit(a, b)
        assertEquals(before, own(a), "their own bank, exactly")
    }

    @Test fun aDeathKeepsNothingOfTheKit() = world {
        val a = person("lddeatha"); val b = person("lddeathb")
        val (ba, bb) = own(a) to own(b)
        matched(a, b)
        a.skills.lifepoints = 1; b.attack(a)
        stepUntil(80) { !Seat.seated(a) && !Seat.seated(b) }
        step(5)
        assertEquals(ba, own(a), "the loser's own, exactly"); assertEquals(bb, own(b), "the winner's own, exactly")
        assertTrue(nothingOnTheGround(a, b))
        assertEquals("lddeathb_acct/bot@1", Ladder.table(Ladder.KITS).first { it["wins"] == 1 }["entrant"], "the winner's win, rated")
    }

    @Test fun aLogoutMidMatchKeepsNothingOfTheKit() = world {
        val a = person("ldlogouta"); val b = person("ldlogoutb")
        val (ba, bb) = own(a) to own(b)
        matched(a, b)
        made.remove(a); (a as MockPlayer).close()
        assertFalse(Seat.seated(a)); assertEquals(ba, own(a), "put back before its save")
        assertTrue((PlayerSaver(a).populate()["attributes"] as? List<Map<String, Any?>>).orEmpty().none { it["key"] == "rl:seat" }, "the save holds no kit")
        stepUntil { !Seat.seated(b) }
        step(3)
        assertEquals(bb, own(b), "the one left in the ring has their own back too"); assertTrue(nothingOnTheGround(a, b))
    }

    @Test fun aDisconnectMidMatchKeepsNothingOfTheKit() = world {
        val a = person("lddisca"); val b = person("lddiscb")
        val (ba, bb) = own(a) to own(b)
        matched(a, b)
        Repository.disconnectionQueue.add(a)
        stepUntil(60) { Repository.getPlayerByName(a.username) == null }
        made.remove(a)
        assertNull(Repository.getPlayerByName(a.username), "gone from the world")
        assertFalse(Seat.seated(a)); assertEquals(ba, own(a), "put back before its save")
        assertTrue((PlayerSaver(a).populate()["attributes"] as? List<Map<String, Any?>>).orEmpty().none { it["key"] == "rl:seat" }, "the save holds no kit")
        stepUntil { !Seat.seated(b) }
        step(3)
        assertEquals(bb, own(b)); assertTrue(nothingOnTheGround(a, b))
    }
}
