package core.rl

import MockPlayer
import content.data.Quests
import content.interfaces.CombatTabInterface
import content.minigame.duel.ChallengeOptionPlugin
import content.minigame.duel.DuelArea
import content.minigame.duel.DuelSession
import core.game.component.Component
import core.game.container.Container
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaveParser
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.repository.Repository
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Duel
import platform.rl.Seat

/**
 * A person who challenges the arena's champion chooses its kit (the task's build) or their own; in its kit they
 * start exactly as the champion does, and however the duel ends (a loss, a win, a forfeit, a logout, a save taken
 * mid-duel) they are put back exactly as they were, with nothing of the kit left anywhere.
 */
@Suppress("UNCHECKED_CAST")
class SeatTest {
    companion object {
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val CHAMP = "rl_champ"
        private var arenaUp = false
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun act(vararg h: Pair<String, Int>) = Duel.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private val idle = act()
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private fun champStep(a: List<Int> = idle) = tool("env_step", "player" to CHAMP, "act" to a, "ticks" to 1)

    private fun seat(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            if (!arenaUp) { core.game.world.map.zone.ZoneBuilder.configure(content.minigame.duel.DuelArenaActivity()); arenaUp = true }
            try { block() } finally { gone() }
        }
    }

    private fun champion(task: String = "duel_tribrid"): Player {
        tool("env_reset", "player" to CHAMP, "task" to task, "world" to false, "champion" to true, "label" to "u100")
        return p(CHAMP)
    }

    /** A person with a life of their own: levels and XP, hurt, a pack, a sword, a bank, the Lunar book, no quests done. */
    private fun person(name: String): Player = TestUtils.getMockPlayer(name).also { q ->
        q.session.lastPing = Long.MAX_VALUE; q.setAttribute("tutorial:complete", true)
        q.skills.addExperience(Skills.ATTACK, 30_000.0); q.skills.addExperience(Skills.STRENGTH, 12_345.0)
        q.skills.setStaticLevel(Skills.HITPOINTS, 40); q.skills.lifepoints = 23
        q.skills.setStaticLevel(Skills.PRAYER, 31); q.skills.prayerPoints = 12.0
        q.skills.setLevel(Skills.ATTACK, q.skills.getStaticLevel(Skills.ATTACK) + 3) // a boost on
        q.settings.runEnergy = 37.0; q.settings.specialEnergy = 60; q.settings.attackStyleIndex = 1
        q.inventory.add(Item(Items.COINS_995, 1234)); q.inventory.add(Item(Items.LOBSTER_379)); q.inventory.add(Item(Items.SHARK_385, 2))
        q.equipment.replace(Item(Items.BRONZE_SWORD_1277), 3); q.equipment.replace(Item(Items.LEATHER_BODY_1129), 4)
        q.bank.add(Item(Items.RUNE_PLATEBODY_1127))
        q.spellBookManager.setSpellBook(SpellBookManager.SpellBook.LUNAR)
        q.location = champLocation().transform(1, 0, 0)
    }
    private fun champLocation() = p(CHAMP).location

    /** Everything a kit could change on [q], as one string; [run] false leaves out run energy (it regenerates as ticks pass). */
    private fun own(q: Player, run: Boolean = true): String {
        fun c(x: Container) = x.toArray().withIndex().filter { it.value != null }.joinToString(",") { (i, it) -> "$i:${it!!.id}x${it.amount}c${it.charge}" }
        return listOf("skills " + (0 until 24).joinToString(",") { "${q.skills.getStaticLevel(it)}/${q.skills.getLevel(it)}/${q.skills.getExperience(it)}" },
            "hitpoints ${q.skills.lifepoints}", "prayer ${q.skills.prayerPoints}", "run ${if (run) q.settings.runEnergy else "-"}", "special ${q.settings.specialEnergy}",
            "style ${q.settings.attackStyleIndex}", "total xp ${q.skills.experienceGained}", "inventory ${c(q.inventory)}", "worn ${c(q.equipment)}",
            "bank ${c(q.bank)}", "book ${q.spellBookManager.spellBook}", "quests ${listOf(Quests.LOST_CITY, Quests.DESERT_TREASURE).map { q.questRepository.getStage(it) }}",
            "quest points ${q.questRepository.points}").joinToString(" | ")
    }

    /** [q] challenges the champion and, offered the choice, takes its kit (true) or their own (false). */
    private fun challenge(q: Player, kit: Boolean?) {
        ChallengeOptionPlugin().handle(q, p(CHAMP), "challenge")
        if (kit != null) q.dialogueInterpreter.actions.removeLast().handle(q, if (kit) 2 else 3)
    }
    private fun dueling(q: Player) = q.getExtension<DuelSession>(DuelSession::class.java) != null
    private fun inArena(q: Player) = q.zoneMonitor.zones.any { it.zone is DuelArea }
    private fun stepUntil(max: Int = 60, done: () -> Boolean) { var n = 0; while (!done() && n++ < max) platform.rl.Lockstep.step(1) }

    private fun gone() {
        if (Agents.get(CHAMP)?.player == null) return
        tool("env_logout", "players" to listOf(CHAMP))
        repeat(40) { if (Repository.getPlayerByName(CHAMP) != null) platform.rl.Lockstep.step(1) }
        platform.rl.Lockstep.step(5)
    }

    @Test fun aPersonIsOfferedTheChoiceAndABotIsNot() = seat {
        champion()
        val bot = TestUtils.getMockPlayer("rlseatbot", isBot = true).also { it.session.lastPing = Long.MAX_VALUE }
        challenge(bot, null)
        assertTrue(dueling(bot), "a bot fights at once, in its own kit")
        assertTrue(bot.dialogueInterpreter.actions.isEmpty()); assertFalse(Seat.seated(bot))
        Repository.removePlayer(bot)
        champion()
        val q = person("rlseatask")
        ChallengeOptionPlugin().handle(q, p(CHAMP), "challenge")
        assertFalse(dueling(q), "a person chooses first"); assertEquals(1, q.dialogueInterpreter.actions.size)
        val other = TestUtils.getMockPlayer("rlseatbot2", isBot = true).also { it.session.lastPing = Long.MAX_VALUE }
        challenge(other, null)
        assertFalse(dueling(other), "the champion keeps itself for the one choosing")
        Repository.removePlayer(other)
        q.dialogueInterpreter.actions.removeLast().handle(q, 3)
        assertTrue(dueling(q)); assertFalse(Seat.seated(q), "their own kit")
        Repository.removePlayer(q)
    }

    @Test fun inItsKitAPersonStartsWithExactlyTheChampionsStatsAndItems() = seat {
        val champ = champion()
        val q = person("rlseatkit")
        val bank = q.bank.toArray().filterNotNull().map { it.id to it.amount }
        challenge(q, true)
        assertTrue(dueling(q) && Seat.seated(q))
        assertEquals("tribrid", platform.rl.Env.episode(CHAMP)!!.side!!.opp.name, "in its kit the challenger is its build")
        for ((k, v) in Duel.TRIBRID.stats) { val i = Skills.SKILL_NAME.indexOf(k); assertEquals(listOf(v, v), listOf(q.skills.getStaticLevel(i), q.skills.getLevel(i)), k) }
        fun items(x: Container) = x.toArray().filterNotNull().groupBy { it.id }.mapValues { (_, l) -> l.sumOf { it.amount } }
        assertEquals(items(champ.inventory), items(q.inventory), "the champion's pack")
        assertEquals(items(champ.equipment), items(q.equipment), "the champion's gear, the bolts too")
        assertEquals(listOf(90, 52.0, 100, 100.0), listOf(q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.settings.runEnergy))
        assertEquals(SpellBookManager.SpellBook.ANCIENT.interfaceId, q.spellBookManager.spellBook)
        assertEquals(listOf(100, 100), listOf(Quests.LOST_CITY, Quests.DESERT_TREASURE).map { q.questRepository.getStage(it) })
        assertEquals(bank, q.bank.toArray().filterNotNull().map { it.id to it.amount }, "the bank is never touched")
        // nothing is gained in the kit
        val xp = q.skills.getExperience(Skills.STRENGTH)
        q.skills.addExperience(Skills.STRENGTH, 500.0)
        assertEquals(xp, q.skills.getExperience(Skills.STRENGTH))
        Repository.removePlayer(q)
    }

    /** A loss, a win and a forfeit (after crossbow bolts were shot into the ring) each put the person back exactly. */
    @Test fun afterALossAWinAndAForfeitThePersonIsExactlyAsBefore() = seat {
        for (ending in listOf("loss", "win", "forfeit")) {
            val champ = champion()
            val q = person("rlseat$ending")
            val before = own(q, run = false)
            challenge(q, true)
            stepUntil(30) { inArena(q) && q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 } // into a ring, the countdown
            assertTrue(inArena(q), "$ending: in a ring")
            when (ending) {
                "loss" -> { q.skills.lifepoints = 1; champStep(act("attack" to 1)) }
                "win" -> { champ.skills.lifepoints = 1; q.attack(champ) }
                "forfeit" -> {
                    q.equipment.replace(Item(Items.RUNE_CROSSBOW_9185), 3); q.attack(champ)
                    stepUntil(20) { (q.equipment[13]?.amount ?: 100) <= 94 }
                    assertTrue((q.equipment[13]?.amount ?: 100) < 100, "bolts shot")
                    DuelArea.handleForfeit(q)
                    q.dialogueInterpreter.actions.removeLast().handle(q, 2)
                }
            }
            stepUntil { !Seat.seated(q) }
            stepUntil(5) { false } // a tick or two more: nothing comes back after
            assertFalse(Seat.seated(q), "$ending: out of the kit"); assertFalse(inArena(q), "$ending: out of the ring")
            assertEquals(before, own(q, run = false), "$ending: as before")
            assertTrue(q.settings.runEnergy in 37.0..45.0, "$ending: their own run energy, regenerating since (the kit's is 100): ${q.settings.runEnergy}")
            assertTrue(GroundItemManager.getItems().none { it.isActive && it.droppedBy(q) }, "$ending: nothing of the kit on the ground")
            if (ending == "loss") {
                val rec = (platform.live.Fights.view(1)["past"] as List<Map<String, Any?>>).first { it["a"] == q.username.lowercase() || it["b"] == q.username.lowercase() }
                assertEquals("task", rec["kit"], "the record says it was the task's kit")
                assertEquals("tribrid", rec["kit_name"], "and which kit: Tribrid, NH and Main share their rules")
                assertTrue(platform.live.Ratings.task(rec).endsWith("/kit:tribrid"), platform.live.Ratings.task(rec))
            }
            Repository.removePlayer(q)
        }
    }

    /** The styles clicked on the kit's weapons go with the kit, whether or not the person had chosen any of their own. */
    @Test fun theStylesChosenInTheKitAreNotThePersonsAfter() = seat {
        for (own in listOf(null, "SWORD_DAGGER=1")) {
            champion()
            val q = person("rlseatstyle${if (own == null) 0 else 1}")
            if (own != null) q.setAttribute(WeaponInterface.ATTRIBUTE_CHOSEN_STYLES, own)
            challenge(q, true)
            stepUntil(30) { inArena(q) && q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
            assertTrue(Seat.seated(q), "in the kit")
            val tab = q.getExtension<WeaponInterface>(WeaponInterface::class.java)
            CombatTabInterface().handle(q, Component(tab.weaponInterface.interfaceId), 155, 3, 0, -1)
            assertTrue(q.getAttribute(WeaponInterface.ATTRIBUTE_CHOSEN_STYLES, "").contains(tab.weaponInterface.name + "="), "a style chosen in the kit")
            DuelArea.handleForfeit(q)
            q.dialogueInterpreter.actions.removeLast().handle(q, 2)
            stepUntil { !Seat.seated(q) }
            assertFalse(Seat.seated(q), "out of the kit")
            assertEquals(own, q.getAttribute<String?>(WeaponInterface.ATTRIBUTE_CHOSEN_STYLES, null), "their own styles")
            Repository.removePlayer(q)
        }
    }

    /** A duel that ends with nobody dead (the challenger forfeits) ends the champion's fight on its next step: on live
     *  two champions stood in an emptied ring for their whole 1,000-step budget after Rook and Tyor459 left. */
    @Test fun aForfeitEndsTheChampionsFight() = seat {
        champion()
        val q = person("rlseatquit")
        challenge(q, false)
        stepUntil(30) { inArena(q) && q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
        assertTrue(inArena(q), "in a ring")
        DuelArea.handleForfeit(q)
        q.dialogueInterpreter.actions.removeLast().handle(q, 2)
        stepUntil { !dueling(q) }
        val r = champStep()
        assertEquals(true, r["terminated"], "the champion's fight is over")
        assertEquals(false, (r["info"] as Map<String, Any?>)["success"], "a forfeit is no kill")
        Repository.removePlayer(q)
    }

    @Test fun aLogoutOrASaveMidDuelPutsThePersonBackAtTheNextLogin() = seat {
        champion()
        val q = person("rlseatgone")
        val before = own(q)
        challenge(q, true)
        stepUntil(30) { inArena(q) }
        // a save taken mid-duel (an autosave, a crash, a restart) carries the person's own state to the next login
        val save = PlayerSaver(q).populate()
        val again = TestUtils.getMockPlayer("rlseatload")
        PlayerSaveParser(again).also { it.saveFile = save; it.parseData() }
        assertTrue(Seat.seated(again), "the save holds the snapshot")
        Seat.AtLogin().login(again)
        assertEquals(before, own(again), "put back at the login, before the client is set up")
        Seat.AtLogin().login(again)
        assertEquals(before, own(again), "and only once")
        Repository.removePlayer(again)
        // the logout itself puts it back before its save
        (q as MockPlayer).close()
        assertFalse(Seat.seated(q)); assertEquals(before, own(q))
        assertTrue((PlayerSaver(q).populate()["attributes"] as? List<Map<String, Any?>>).orEmpty().none { it["key"] == "rl:seat" }, "the save after holds no snapshot")
    }

    @Test fun inTheirOwnKitAPersonFightsAsBefore() = seat {
        champion()
        val q = person("rlseatown")
        val before = own(q)
        challenge(q, false)
        assertTrue(dueling(q)); assertFalse(Seat.seated(q))
        assertEquals("own", platform.rl.Env.episode(CHAMP)!!.side!!.opp.name, "the champion reads them as none of the builds, not as itself")
        // the duel's start restores their stats, as the arena starts every duel (DuelStartTest); nothing else of theirs changed
        assertEquals(before.substringAfter(" | run"), own(q).substringAfter(" | run"), "nothing else changed on the way in")
        assertEquals(q.skills.maximumLifepoints, q.skills.lifepoints, "at full hitpoints")
        stepUntil(30) { inArena(q) && q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
        q.skills.lifepoints = 1; champStep(act("attack" to 1))
        stepUntil { !inArena(q) }
        val rec = (platform.live.Fights.view(1)["past"] as List<Map<String, Any?>>).first { it["a"] == "rlseatown" || it["b"] == "rlseatown" }
        assertEquals("own", rec["kit"]); assertFalse(platform.live.Ratings.task(rec).contains("/kit"))
        assertEquals(Items.BRONZE_SWORD_1277, q.equipment[3]?.id, "their own sword, as before")
        Repository.removePlayer(q)
    }
}
