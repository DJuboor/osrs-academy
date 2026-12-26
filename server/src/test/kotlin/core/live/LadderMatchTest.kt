package core.live

import MockPlayer
import content.boss.zulrah.ZulrahItems
import content.data.Quests
import content.minigame.duel.DuelArea
import content.minigame.duel.DuelRule
import content.minigame.duel.DuelSession
import content.skill.slayer.SlayerRewards
import core.api.setAttribute
import core.game.container.Container
import core.game.global.action.DropListener
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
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
        private const val BYOK = "duel-byok/10m"
        /** A place no teleport leaves, as a minigame's, a dungeon's or deep Wilderness's zone is. */
        private val FENCE = object : core.game.world.map.zone.MapZone("ladder test: no teleports out", true) {
            override fun configure() { register(core.game.world.map.zone.ZoneBorders(3095, 3295, 3105, 3305)) }
            override fun teleport(e: core.game.node.entity.Entity, type: Int, node: core.game.node.Node?): Boolean = false
        }
        private var fenceUp = false
        /** A kit that shoots: a magic shortbow and adamant arrows. */
        private val RANGED = Duel.Build("ranged", mapOf("Attack" to 99, "Strength" to 99, "Defence" to 99, "Hitpoints" to 99, "Ranged" to 99, "Prayer" to 1, "Magic" to 1),
            listOf(listOf(Items.MAGIC_SHORTBOW_861)), Items.SHARK_385, 1, Items.COOKED_KARAMBWAN_3144, 0, emptyList(), emptyList(), ammo = Items.ADAMANT_ARROW_890 to 100)
        /** The Grand Exchange's database, a fresh one for this class. */
        private val exchange by lazy {
            core.game.ge.GEDB.init(File.createTempFile("ladder-ge", ".db").also { it.delete(); it.deleteOnExit() }.path)
            core.game.ge.PriceIndex.allowItem(Items.DRAGON_DAGGERP_PLUS_PLUS_5698)
        }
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
            "quest points ${q.questRepository.points}", "recoil ${q.savedData.globalData.recoilDamage}").joinToString(" | ")
    }

    /** [n] ticks, each after the anchor bodies called in the last are in: they log in by the wall clock, which these ticks run ahead of. */
    private fun step(n: Int = 1) = repeat(n) { platform.rl.Lockstep.step(1); while (Ladder.bodiesLoggingIn) Thread.sleep(1) }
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
    /** [b]'s kit as Build::text writes it, at [stats] (its own levels unless they say). */
    private fun text(b: Duel.Build, book: String = b.spellbook, boosts: String = "", stats: Map<String, Int> = b.stats) =
        "stats=${listOf("Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic").joinToString(",") { "${stats[it]}" }};sets=${b.sets.joinToString("/") { it.joinToString(",") }};items=${b.items.joinToString(",")};food=${b.food}x${b.foods};" +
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

    @Test fun nobodysTwoEntrantsMeet() = world {
        val a = person("ldtwoa"); val b = person("ldtwob")
        fun mine(name: String) = Ladder.enter("ldtwo_acct", name, "bot", "", "", "", "", none)
        Ladder.join(a.username, mine("main"), Ladder.KITS)
        Ladder.join(b.username, mine("second"), Ladder.KITS)
        step(5)
        assertNull(Ladder.state(a.username)["match"]); assertNull(Ladder.state(b.username)["match"])
        Ladder.join(b.username, entrant("ldtwo_other"), Ladder.KITS)
        stepUntil(40) { fighting(a) }
        assertTrue(fighting(a) && fighting(b), "another person's does")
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

    /** A kit's whip is of the kind of their own: the style used in the kit does not stay with it, on the server or on the combat tab. */
    @Test fun theirOwnStyleIsBackAfterAKitWithTheSameWeapon() = world {
        val q = person("ldstyle")
        q.equipment.replace(Item(Items.ABYSSAL_WHIP_4151), 3)
        val tab = WeaponInterface(q).also { it.open(q) }
        fun styles() = core.api.getVarp(q, 43) to q.properties.attackStyle.style
        tab.setAttackStyle(4)
        assertEquals(2 to WeaponInterface.STYLE_DEFENSIVE, styles())
        Seat.take(q, Duel.PURE)
        tab.setAttackStyle(2)
        assertEquals(0 to WeaponInterface.STYLE_ACCURATE, styles(), "in the kit")
        Seat.leave(q)
        assertEquals(2 to WeaponInterface.STYLE_DEFENSIVE, styles(), "their own whip in hand again")
    }

    /** What a kit's items are loaded into or stored in off the pack is as it was before the kit, and nothing of it is left on the floor. */
    @Test fun nothingOfAKitStaysInTheirOwnStores() = world {
        val q = person("ldstores")
        val darts = ZulrahItems.DARTS_ATTR
        val own = SlayerRewards.of(q)
        q.setAttribute(darts, "810:7"); own.pouch.add(Items.DEATH_RUNE_560, 40); own.tools.add(Items.KNIFE_946)
        Seat.take(q, Duel.PURE)
        q.setAttribute(darts, "11230:16383"); own.pouch.add(Items.DEATH_RUNE_560, 1000); own.tools.add(Items.RUNE_PICKAXE_1275)
        val dropped = GroundItemManager.create(Item(Items.SHARK_385), q)
        assertTrue(dropped.isRemainPrivate, "theirs alone to see")
        Seat.leave(q)
        assertEquals("810:7", q.getAttribute(darts, "")); assertEquals(40, own.pouch.amount(Items.DEATH_RUNE_560)); assertEquals(setOf(Items.KNIFE_946), own.tools)
        assertFalse(dropped in GroundItemManager.getItems(), "off the floor")
        val none = person("ldstores2") // one who keeps nothing there of their own
        Seat.take(none, Duel.PURE)
        none.setAttribute(darts, "11230:16383"); SlayerRewards.of(none).tools.add(Items.RUNE_PICKAXE_1275)
        Seat.leave(none)
        assertNull(none.getAttribute<Any?>(darts, null)); assertEquals(emptySet<Int>(), SlayerRewards.of(none).tools)
    }

    /** A duel's rules hold for a prayer, a special and a worn item however they are asked for, and for what was on before it. */
    @Test fun aDuelsRulesHoldHoweverAThingIsAskedFor() = world {
        val a = person("ldrulea"); val b = person("ldruleb")
        a.settings.toggleSpecialBar(); a.inventory.add(Item(Items.BRONZE_FULL_HELM_1155))
        DuelSession.academyStart(a, b, DuelRule.NO_PRAYER, DuelRule.NO_SPECIAL_ATTACKS, DuelRule.NO_HATS)
        assertFalse(a.settings.isSpecialToggled, "armed before the duel")
        a.settings.toggleSpecialBar()
        assertFalse(a.settings.isSpecialToggled, "armed in it")
        assertFalse(PrayerType.THICK_SKIN.permitted(a)); assertTrue(PrayerType.THICK_SKIN.permitted(person("ldrulec")))
        core.game.global.action.EquipHandler().handleEquip(a, a.inventory[a.inventory.getSlot(Item(Items.BRONZE_FULL_HELM_1155))])
        assertNull(a.equipment[0], "a hat")
    }

    /** An anchor's bodies are in the world only for their matches: none stands about while nobody queues, five versions
     *  queued at once each get a body of the scripted anchor (its characters and more of it), all one entrant, and each
     *  body leaves once its match is over. */
    @Test fun anAnchorsBodiesAreInTheWorldOnlyForTheirMatches() = world {
        Ladder.anchoring = true
        fun anchorsIn() = Repository.players.filterNotNull().filter { it.isActive && it.username.startsWith("anchor_") }.map { it.username }
        val qs = (1..5).map { person("ldbody$it") }
        step(3)
        assertEquals(emptyList<String>(), anchorsIn(), "no anchor in the world while nobody queues")
        for (q in qs) Ladder.join(q.username, entrant(q.username + "_acct"), Ladder.KITS)
        stepUntil(Ladder.WAIT_TICKS + 10) { qs.all { fighting(it) } }
        val foes = qs.map { Ladder.matchOf(it.username)?.foe(platform.live.Live.key(it)) }
        assertTrue(foes.all { it?.entrant == Ladder.SCRIPTED }, "each fights the scripted anchor: ${foes.map { it?.entrant }}, in the world ${anchorsIn()}")
        assertEquals(5, foes.map { it!!.character }.distinct().size, "each on a body of its own")
        for ((q, foe) in qs.zip(foes)) forfeit(q, Repository.getPlayerByName(foe!!.character)!!)
        for (q in qs) (Ladder.state(q.username)["last"] as Map<String, Any?>).let { assertEquals(Ladder.SCRIPTED, it["b"]); assertEquals(true, it["rated"], it.toString()) }
        stepUntil(60) { anchorsIn().isEmpty() }
        assertEquals(emptyList<String>(), anchorsIn(), "each body leaves once its match is over")
        // one queued alone, past its anchor share: the anchor's body comes once it has waited, and leaves after
        val q = qs[0]
        Ladder.join(q.username, entrant(q.username + "_acct"), Ladder.KITS)
        step(Ladder.WAIT_TICKS - 2)
        assertFalse(fighting(q)); assertEquals(emptyList<String>(), anchorsIn(), "not due one: no body before its wait is over")
        stepUntil(10) { Ladder.matchOf(q.username) != null }
        val foe = Ladder.matchOf(q.username)?.foe(platform.live.Live.key(q)) ?: throw AssertionError("no match ${Ladder.WAIT_TICKS + 8} ticks on")
        assertEquals(Ladder.SCRIPTED, foe.entrant)
        stepUntil(40) { fighting(q) } // the duel's countdown
        forfeit(q, Repository.getPlayerByName(foe.character)!!)
        stepUntil(60) { anchorsIn().isEmpty() }
        assertEquals(emptyList<String>(), anchorsIn())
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

    @Test fun aByokKitIsSealedUntilTheFightAndWornAtItsOwnLevels() = world {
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
        for ((q, kit) in listOf(a to Duel.PURE, b to Duel.ZERKER_BUDGET)) for ((k, v) in kit.stats) assertEquals(v, q.skills.getStaticLevel(Skills.SKILL_NAME.indexOf(k)), "${q.username} $k")
        forfeit(a, b)
        assertEquals(listOf("ldseal_b/bot@1"), Ladder.table(BYOK).filter { it["wins"] == 1 }.map { it["entrant"] })
    }

    /** Every Ladder bracket's anchor kit as the Bench seals it (rs_rl.byok.anchor, held in kernel-golden/ladder_anchors.txt
     *  by test_byok) passes the server's own check: the two sides take the same pieces and the same levels. */
    @Test fun theBenchsAnchorKitOfEveryBracketIsSealedHere() = world {
        if (platform.market.Values.version == null) platform.market.Values.apply() // the exchange's list Ladder.budgeted reads
        val f = File(System.getProperty("kernel.golden") ?: "src/test/kernel-golden", "ladder_anchors.txt")
        val rows = f.readLines().filter { it.isNotBlank() }.map { it.substringBefore(' ') to it.substringAfter(' ') }
        assertEquals(Ladder.BRACKETS.keys.map { "${Ladder.BYOK}/$it" }, rows.map { it.first })
        for ((ladder, kit) in rows) try { Ladder.seal(kit, ladder) } catch (e: ToolError) { throw AssertionError("$ladder: ${e.message}") }
    }

    @Test fun aByokKitOffTheListOverItsBudgetOrOutOfItsBracketIsRefused() = world {
        Ladder.price = { id -> if (id == Items.ARMADYL_GODSWORD_11694) 20_000_000L else 1000L }
        fun refused(why: String, kit: String, ladder: String = BYOK) = assertThrows(ToolError::class.java) { Ladder.seal(kit, ladder) }.message!!.let { assertTrue(why in it, it) }
        refused("budget is 10,000,000", text(Duel.PURE).replace("sets=4151", "sets=11694")) // the godsword alone is over 10M
        val main = text(Duel.MAIN, boosts = "${core.game.node.entity.player.link.prayer.PrayerType.PIETY.ordinal}")
        val (k, w) = Ladder.seal(main, "duel-byok/max")
        assertEquals(Duel.MAIN.stats, k.stats, "the kit's own levels")
        assertEquals(Ladder.worth(k), w); assertTrue(w > 20_000_000L)
        refused("Piety asks", text(Duel.PURE, boosts = "${core.game.node.entity.player.link.prayer.PrayerType.PIETY.ordinal}"), "duel-byok/max")
        refused("neither an equippable item", text(Duel.PURE).replace("sets=4151", "sets=4151,995")) // coins are not worn
        Ladder.seal(text(Duel.PURE).replace("sets=4151", "sets=35"), "duel-byok/max") // any equippable item: Excalibur
        // but none that stays in Stealing Creation's arena
        val arena = (14122..14431).first { platform.rl.Duel.slot(it) == 3 }
        refused("neither an equippable item", text(Duel.PURE).replace("sets=4151", "sets=$arena"), "duel-byok/max")
        refused("asks 45 Defence", text(Duel.ZERKER_BUDGET, stats = Duel.PURE.stats), "duel-byok/1m") // a berserker helm on a pure
        refused("two pieces in one slot", text(Duel.PURE).replace("sets=4151", "sets=4151,4587"))
        refused("28", text(Duel.PURE).replace("food=385x19", "food=385x29"))
        refused("Lunar", text(Duel.PURE, book = "lunar").replace("food=385x19", "food=385x10"), "duel-byok/1m")
        refused("Build::text", "sets=4151")
        // every bracket has its frozen anchor kit, in the bracket and under its budget
        for (l in Ladder.ladders().drop(1)) assertNotNull(Ladder.anchorKit(l), l)
    }

    @Test fun aKitOverItsBracketsLevelBudgetIsRefusedWithItsSum() = world {
        Ladder.price = { 1000L }
        fun refused(why: String, stats: Map<String, Int>, ladder: String) =
            assertThrows(ToolError::class.java) { Ladder.seal(text(Duel.PURE, stats = stats), ladder) }.message!!.let { assertTrue(why in it, it) }
        refused("the kit's combat levels add up to 548; the bracket's budget is 350", Ladder.levels(99, 1, 99, 99, 99, 52, 99), "duel-byok/1m")
        refused("the kit's combat levels add up to 693; the bracket's budget is 560", Ladder.MAXED, "duel-byok/100m")
        refused("Hitpoints is at least 10", Ladder.levels(75, 1, 99, 9, 1, 52, 1), "duel-byok/1m")
        refused("a combat level is 1 to 99", Ladder.levels(75, 0, 99, 99, 1, 52, 1), "duel-byok/1m")
        assertEquals(548, Ladder.seal(text(Duel.PURE, stats = Ladder.levels(99, 1, 99, 99, 99, 52, 99)), "duel-byok/max").first.stats.values.sum(), "under 693 in Max")
    }

    @Test fun aPureAZerkerAndAMainEachSpendABracketsLevelsWithinItsCap() = world {
        Ladder.price = { 1000L }
        for ((bracket, ways) in Ladder.SPENDS) {
            val ladder = "${Ladder.BYOK}/$bracket"
            // Piety asks 70 Prayer and 70 Defence: the <1M main prays the two below it
            val boosts = if (bracket == "1m") "${PrayerType.ULTIMATE_STRENGTH.ordinal},${PrayerType.INCREDIBLE_REFLEXES.ordinal}" else "${PrayerType.PIETY.ordinal}"
            // the <1M zerker's 42 Magic reaches no Lunar spellbook; the main swings a dragon scimitar (60 Attack)
            val kits = mapOf("pure" to text(Duel.PURE), "zerker" to text(Duel.ZERKER_BUDGET, book = if (bracket == "1m") "modern" else "lunar"),
                "main" to text(Duel.PURE, boosts = boosts).replace("sets=4151,1725,6568,544,542,1059,3105", "sets=4587,1163,1127,1079,1201,11732,1712,6570,7462"))
            assertEquals(ways, Ladder.spends(ladder), "the kit builder's ways for $bracket")
            for ((way, levels) in ways) {
                assertEquals(Ladder.bracket(ladder).levels, levels.values.sum(), "$bracket $way")
                val (k, w) = Ladder.seal(kits.getValue(way).replace(Regex("stats=[0-9,]+"), "stats=" + levels.values.joinToString(",")), ladder)
                assertEquals(levels, k.stats, "$bracket $way"); assertTrue(w <= Ladder.bracket(ladder).gold!!, "$bracket $way: $w")
            }
        }
    }

    @Test fun maxTakesEveryLevel99() = world {
        val main = text(Duel.MAIN, boosts = "${PrayerType.PIETY.ordinal}")
        assertEquals(Ladder.MAXED, Ladder.seal(main, "duel-byok/max").first.stats)
        assertEquals(693, Ladder.bracket("duel-byok/max").levels)
        assertEquals(mapOf("max" to Ladder.MAXED), Ladder.spends("duel-byok/max"), "the kit builder's one way: all 99")
    }

    @Test fun aCursesKitFightsOnTheAncientCursesWhereItsLevelsReachThem() = world {
        fun curses(stats: Map<String, Int>) = text(Duel.PURE, boosts = "${PrayerType.TURMOIL.ordinal}", stats = stats).replace("smite=0", "smite=1") + ";curses=1"
        val turmoil = curses(Ladder.MAXED)
        val (k, _) = Ladder.seal(turmoil, "duel-byok/max")
        assertTrue(k.curses); assertEquals(listOf(PrayerType.TURMOIL), k.boosts); assertEquals(PrayerType.SOUL_SPLIT, k.smitePrayer)
        assertEquals(PrayerType.DEFLECT_MELEE, k.overheads[2])
        fun refused(why: String, kit: String, ladder: String) = assertThrows(ToolError::class.java) { Ladder.seal(kit, ladder) }.message!!.let { assertTrue(why in it, it) }
        refused("Turmoil asks 95 Prayer", curses(Duel.PURE.stats), "duel-byok/max")
        refused("not in the Ancient Curses", text(Duel.PURE, boosts = "${PrayerType.PIETY.ordinal}", stats = Ladder.MAXED) + ";curses=1", "duel-byok/max")
        refused("not in the standard prayer book", text(Duel.PURE, boosts = "${PrayerType.TURMOIL.ordinal}", stats = Ladder.MAXED), "duel-byok/max")
        refused("saps, the leeches and Turmoil", text(Duel.PURE, boosts = "${PrayerType.BERSERKER.ordinal}", stats = Ladder.MAXED) + ";curses=1", "duel-byok/max")
        // in the match: the book open, the kit's own curse on, the standard book back after
        val a = person("ldcursea"); val b = person("ldcurseb")
        Ladder.join(a.username, entrant("ldcurse_a"), "duel-byok/max", k, 1L)
        Ladder.join(b.username, entrant("ldcurse_b"), "duel-byok/max", Ladder.seal(text(Duel.PURE), "duel-byok/max").first, 2L)
        stepUntil(40) { fighting(a) }
        assertTrue(content.skill.prayer.AncientCurses.isCursing(a), "the curses kit's side prays the curses")
        assertFalse(content.skill.prayer.AncientCurses.isCursing(b), "the other side the standard book")
        assertTrue(a.prayer.toggle(PrayerType.TURMOIL), "Turmoil turns on")
        forfeit(a, b)
        assertFalse(content.skill.prayer.AncientCurses.isCursing(a), "their own book back after")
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

    @Test fun aKitIsNeverSoldAtTheExchange() = world {
        exchange
        val a = person("ldgea"); val b = person("ldgeb")
        val before = own(a)
        matched(a, b)
        a.setAttribute("ge-records", core.game.ge.GrandExchangeRecords())
        // as an agent's ge_offer places it: a side matched by a clerk is seated a tick before the duel takes it away
        val sale = core.game.ge.GrandExchangeOffer().also { it.itemID = Items.DRAGON_DAGGERP_PLUS_PLUS_5698; it.amount = 1; it.offeredValue = 1000; it.sell = true; it.player = a }
        assertEquals(content.interfaces.StockMarket.OfferConfirmResult.OfferPlacementError, content.interfaces.StockMarket().confirmOffer(a, sale, 0))
        assertTrue(a.inventory.containsItem(Item(Items.DRAGON_DAGGERP_PLUS_PLUS_5698)), "kept in the pack")
        assertNull(core.game.ge.GrandExchangeRecords.getInstance(a).offerRecords[0], "no offer stands")
        assertEquals("You can't do that in a duel's kit.", platform.market.OsrsExchange.modify(a, 0, 2, 1000))
        forfeit(a, b)
        assertEquals(before, own(a))
    }

    @Test fun aKitIsNeverSoldToAShop() = world {
        exchange
        val a = person("ldshopa"); val b = person("ldshopb")
        val before = own(a)
        val store = TestUtils.getMockShop("General", true, false, Item(Items.LOBSTER_379, 1))
        matched(a, b)
        a.setAttribute("shop-cont", store.getContainer(a)) // a shop's window once opened, its attributes stay: an agent's shop_sell sells to it from anywhere
        val slot = a.inventory.getSlot(Item(Items.DRAGON_DAGGERP_PLUS_PLUS_5698))
        assertTrue(store.sell(a, slot, 1) is core.game.shops.Shop.TransactionStatus.Failure)
        assertTrue(a.inventory.containsItem(Item(Items.DRAGON_DAGGERP_PLUS_PLUS_5698)), "kept in the pack")
        assertEquals(0, store.getContainer(a).getAmount(Items.DRAGON_DAGGERP_PLUS_PLUS_5698), "none in the shop's stock")
        forfeit(a, b)
        assertEquals(before, own(a))
    }

    @Test fun aKitsSpentAmmoIsNoOneElsesToPickUp() = world {
        platform.scaling.Preset.apply(com.moandjiezana.toml.Toml().read("[world]\npreset = \"authentic\"")) // 2009's ammo: a shot not used up lands by its target
        try {
            Ladder.draw = { RANGED }
            val a = person("ldammoa"); val b = person("ldammob")
            matched(a, b)
            fun spent() = GroundItemManager.getItems().filter { it.isActive && it.droppedBy(a) && it.id == Items.ADAMANT_ARROW_890 }
            a.attack(b)
            stepUntil(40) { spent().isNotEmpty() }
            assertTrue(spent().isNotEmpty(), "shots land in the ring")
            assertTrue(spent().all { it.isRemainPrivate }, "the shooter's alone: it never turns public for another duel's fighters in the ring")
            forfeit(a, b)
            assertTrue(nothingOnTheGround(a, b))
        } finally { platform.scaling.Preset.apply(ReplayTest.conf!!) }
    }

    @Test fun aKitsRingOfRecoilLeavesTheirOwnRingsChargesAlone() = world {
        Ladder.draw = { Duel.MED_BUDGET } // it wears a ring of recoil
        val a = person("ldrecoila"); val b = person("ldrecoilb")
        a.savedData.globalData.recoilDamage = 7 // their own ring, nearly spent: its charges are the character's
        val before = own(a)
        matched(a, b)
        assertEquals(40, a.savedData.globalData.recoilDamage, "the kit's ring is new")
        a.savedData.globalData.recoilDamage = 12 // the kit's ring spends its charges
        forfeit(a, b)
        assertEquals(before, own(a), "their own ring's 7 charges, neither the kit's 12 nor a new ring's 40")
    }

    @Test fun aMatchTakesNoOneFromWhereATeleportCouldNot() = world {
        if (!fenceUp) { core.game.world.map.zone.ZoneBuilder.configure(FENCE); fenceUp = true }
        val a = person("ldfencea"); val b = person("ldfenceb")
        a.teleport(core.game.world.map.Location.create(3100, 3300, 0))
        step(3)
        assertTrue(a.zoneMonitor.isInZone(FENCE.name), "in a zone no teleport leaves")
        val before = own(a)
        Ladder.join(a.username, entrant("ldfence_a"), Ladder.KITS); Ladder.join(b.username, entrant("ldfence_b"), Ladder.KITS)
        step(5)
        assertFalse(Seat.seated(a) || Seat.seated(b), "no match takes them: its items would leave with them, or a death there be saved")
        assertNull(Ladder.state(a.username)["queued"], "out of the queue, told why"); assertNotNull(Ladder.state(b.username)["queued"], "the other waits on")
        assertEquals(before, own(a))
    }

    @Test fun aKitThatCannotBeDressedLeavesBothTheirOwn() = world {
        Ladder.draw = { Duel.Build("broken", mapOf("No such skill" to 1), Duel.PURE.sets, Items.SHARK_385, 1, Items.COOKED_KARAMBWAN_3144, 0, emptyList(), emptyList()) }
        val a = person("ldbrokena"); val b = person("ldbrokenb")
        val (ba, bb) = own(a) to own(b)
        Ladder.join(a.username, entrant("ldbroken_a"), Ladder.KITS); Ladder.join(b.username, entrant("ldbroken_b"), Ladder.KITS)
        step(5)
        assertFalse(Seat.seated(a) || Seat.seated(b), "no one left in a kit outside the ring")
        assertEquals(ba, own(a)); assertEquals(bb, own(b))
    }

    @Test fun aBudgetBuysWhatTheExchangePricesAndTheKitTableWears() = world {
        Ladder.price = { 1L }
        fun with(id: Int) = text(Duel.PURE, stats = Ladder.levels(80, 1, 99, 99, 1, 52, 18)).replace("sets=4151", "sets=$id") // 350 levels, Vesta's 78 Attack
        // Given Excalibur, on no exchange
        val sword = 35
        assertTrue(Duel.slot(sword) == 3 && !platform.market.Values.onExchange(Duel.def(sword)))
        // Then a cap refuses it by name, however cheap, and a bracket with none takes it
        for (b in listOf("1m", "10m", "100m")) assertThrows(ToolError::class.java) { Ladder.seal(with(sword), "duel-byok/$b") }.message!!
            .let { assertTrue(Duel.def(sword).name in it && "($sword)" in it && "no price on the Grand Exchange" in it, it) }
        Ladder.seal(with(sword), "duel-byok/max")
        // And the pieces it takes that the exchange does not sell are the kit tables' own: the duel kits' and the parties' defenders
        val own = Ladder.LISTED.filter { Duel.slot(it) in 0..13 && Ladder.budgeted(it) && !platform.market.Values.onExchange(Duel.def(it)) }
        assertEquals(setOf(2414, 6570, 7460, 7462, 8839, 8840, 8842, 8850, 10499, 10551, 11283, 11664, 14670, 14671), own.toSet())
        // But not its corrupt Vesta's longsword, Vesta's at a seventh of the price: a bracket with no cap alone
        assertThrows(ToolError::class.java) { Ladder.seal(with(Items.CORRUPT_VESTAS_LONGSWORD_13923), "duel-byok/100m") }
        Ladder.seal(with(Items.CORRUPT_VESTAS_LONGSWORD_13923), "duel-byok/max")
        Ladder.seal(text(Duel.PURE).replace(",6568", ",6570"), "duel-byok/1m") // a fire cape on the pure
    }

    @Test fun aPieceAlchemyLeavesAtNothingCostsItsStoreValue() {
        assertTrue(Items.BEARHEAD_4502 in Ladder.LISTED && Items.VARROCK_ARMOUR_1_11756 in Ladder.LISTED, "any equippable item, worth something or not")
        assertEquals(0, Duel.def(Items.BEARHEAD_4502).getAlchemyValue(true))
        assertEquals(3000L, Ladder.store(Items.BEARHEAD_4502), "its item config's shop price")
        assertEquals(0L, Ladder.store(Items.VARROCK_ARMOUR_1_11756), "no store sells it")
    }

    @Test fun aPieceNothingPricesCostsWhatItsStatsBuy() {
        if (platform.market.Values.version == null) platform.market.Values.apply()
        // Varrock armour 3's bonuses sum to 77: the cheapest tradeable body summing as much is a hardleather body
        assertEquals(platform.market.Values.changed[Items.HARDLEATHER_BODY_1131]!!.toLong(), Ladder.statPrice(Items.VARROCK_ARMOUR_3_11758))
        assertEquals(Ladder.statPrice(Items.VARROCK_ARMOUR_3_11758), Ladder.unlisted(Items.VARROCK_ARMOUR_3_11758))
        assertTrue(Ladder.statPrice(Items.SHADOW_SWORD_10858) > 0, "a weapon with real stats is never free")
        assertEquals(0L, Ladder.unlisted(17107), "a ring of kinship: no combat bonus, free")
        assertEquals(3000L, Ladder.unlisted(Items.BEARHEAD_4502), "a store price comes before the stats'")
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
