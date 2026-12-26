package content

import MockSession
import TestUtils
import content.diary.DiaryJournal
import content.minigame.dungeoneering.DaemonheimTasks
import content.minigame.dungeoneering.DaemonheimTasks.Task
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonParty
import content.minigame.dungeoneering.DungeonProgress
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Dungeoneering
import content.minigame.dungeoneering.FloorEnd
import content.minigame.dungeoneering.HardMode
import content.minigame.dungeoneering.KinshipListeners
import content.minigame.dungeoneering.Monsters
import content.minigame.dungeoneering.Provisions
import content.minigame.dungeoneering.ThokDialogue
import core.api.openDialogue
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** 2013's Daemonheim Tasks: what ticks them off, Thok's claims and the aura's tiers. */
class DaemonheimTasksTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    private val made = ArrayList<Player>()

    private fun dungeoneer(name: String) = TestUtils.getMockPlayer("dgt-$name", rights = Rights.REGULAR_PLAYER).also {
        made.add(it)
        it.location = Location.create(3445, 3730, 0)
        it.inventory.clear(); it.equipment.clear()
    }

    /** [p] on a fresh solo floor. */
    private fun floor(p: Player): Dungeon = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!.also { TestUtils.advanceTicks(2, false) }

    @AfterEach fun after() {
        made.forEach { p -> Dungeon.of(p)?.leave(p, false) }
        made.forEach { (it as AutoCloseable).close() }
    }

    @Test fun a_solo_floor_ticks_off_its_tasks_and_thok_gives_the_aura_for_a_finished_set() {
        val p = dungeoneer("solo")
        DaemonheimTasks.finished(floor(p), p)
        assertEquals(setOf(Task.LONE, Task.UNTOUCHABLE), DaemonheimTasks.done(p))
        assertNull(DaemonheimTasks.claimable(p))
        Task.values().filter { it.set == 0 }.forEach { DaemonheimTasks.complete(p, it) }
        assertTrue(DaemonheimTasks.claim(p))
        assertEquals(1, DaemonheimTasks.aura(p))
        assertEquals(listOf(2_000 to 24), DaemonheimTasks.lamps(p))
        assertFalse(DaemonheimTasks.claim(p)) // the medium set isn't done
    }

    @Test fun a_solo_abandoned_furnished_or_occult_floor_ticks_off_its_theme_s_task() {
        for ((floor, task) in listOf(12 to Task.DERE_LICKED, 18 to Task.NICE_DRAPES, 36 to Task.OCCULT_CLASSIC)) {
            val p = dungeoneer("theme$floor")
            val d = Dungeon(DungeonSettings(floor, 1, DungeonSize.SMALL, 1), listOf(p)).also { it.start() }
            DaemonheimTasks.finished(d, p)
            assertTrue(DaemonheimTasks.isDone(p, task), "floor $floor")
            d.leave(p, false)
        }
    }

    @Test fun the_tier_4_aura_restores_prayer_from_bones_buried_in_a_dungeon() {
        val p = dungeoneer("bury")
        for (set in 0..3) { Task.values().filter { it.set == set }.forEach { DaemonheimTasks.complete(p, it) }; assertTrue(DaemonheimTasks.claim(p)) }
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 50.0
        DaemonheimTasks.buried(p, false)
        assertEquals(50.0, p.skills.prayerPoints, "only in a dungeon")
        floor(p)
        DaemonheimTasks.buried(p, false); DaemonheimTasks.buried(p, true)
        assertEquals(56.0, p.skills.prayerPoints, "2 for bones, 4 for dragon bones")
    }

    @Test fun making_cooking_and_gathering_on_a_floor_tick_off_their_tasks() {
        val p = dungeoneer("make")
        floor(p)
        listOf(16691, 17239, 16669, 16339).forEach { DaemonheimTasks.made(p, Dg.obj(it)) } // novite helm, platebody, platelegs, boots
        assertFalse(DaemonheimTasks.isDone(p, Task.SETTING_UP))
        DaemonheimTasks.made(p, Dg.obj(16273)) // and gauntlets
        assertTrue(DaemonheimTasks.isDone(p, Task.SETTING_UP))
        DaemonheimTasks.made(p, Dg.obj(16709)) // a promethium helm, from bars not smelted here
        assertFalse(DaemonheimTasks.isDone(p, Task.TOP_HAT))
        DaemonheimTasks.gathered(p, Dg.obj(17648)); DaemonheimTasks.made(p, Dg.obj(17668)); DaemonheimTasks.made(p, Dg.obj(16709))
        assertTrue(DaemonheimTasks.isDone(p, Task.TOP_HAT))
        (0..9).forEach { DaemonheimTasks.cooked(p, it) }
        assertTrue(DaemonheimTasks.isDone(p, Task.ANY_FIN))
        DaemonheimTasks.made(p, Dg.obj(Provisions.FISH_EDICAP + 12))
        DaemonheimTasks.ate(p, Dg.obj(Provisions.FISH_EDICAP + 12)) // not in the boss room
        assertFalse(DaemonheimTasks.isDone(p, Task.GET_STUFFED))
    }

    @Test fun a_hard_mode_floor_is_at_its_most_with_every_door_held_and_skill_doors_at_90() {
        val p = dungeoneer("hard")
        val s = DungeonSettings(30, 6, HardMode.size(1), 1, hard = true)
        assertEquals(DungeonSize.MEDIUM, s.size)
        assertEquals(Monsters.level(Int.MAX_VALUE, DungeonSettings(30, 6, DungeonSize.MEDIUM, 5)), Monsters.level(3, s))
        val d = Dungeon(s, listOf(p)).also { it.start() } // past the floor and complexity checks: a fresh player has neither open
        assertTrue(d.unlocked.isEmpty()) // no door opens freely
        assertTrue(d.layout.doors.values.filterIsInstance<Door.Skill>().all { it.level >= 90 })
        assertTrue(95 in tests.guide(3355).getValue(0).map { it.first }) // the skill guide lists it under Floors
        HardMode.completed(p, 2)
        assertEquals(0b10L, HardMode.done(p))
    }

    @Test fun the_floor_after_a_hard_mode_floor_is_hard_too() {
        val p = dungeoneer("goon")
        for (set in 0..3) { Task.values().filter { it.set == set }.forEach { DaemonheimTasks.complete(p, it) }; assertTrue(DaemonheimTasks.claim(p)) }
        p.skills.setStaticLevel(Skills.DUNGEONEERING, 95)
        Dungeoneering.save(p, DungeonProgress(unlocked = 20, complexity = 6))
        val d = Dungeoneering.start(listOf(p), DungeonSettings(3, 6, HardMode.size(1), 1, hard = true))!!
        TestUtils.advanceTicks(2, false)
        FloorEnd.end(d)
        FloorEnd.choose(p, FloorEnd.READY)
        TestUtils.advanceTicks(2, false)
        assertEquals(DungeonSettings(4, 6, HardMode.size(1), 1, hard = true), Dungeon.of(p)?.settings)
        // whoever leads on without the tasks leads a normal floor
        val party = DungeonParty(Dungeoneering.member(p))
        assertFalse(FloorEnd.following(d.settings, party, 1, leaderMay = false).hard)
    }

    @Test fun the_auras_tiers_work_in_daemonheim() {
        val p = dungeoneer("aura")
        for (set in 0..3) { Task.values().filter { it.set == set }.forEach { DaemonheimTasks.complete(p, it) }; assertTrue(DaemonheimTasks.claim(p)) }
        assertEquals(40_000, Dungeoneering.tokens(p))
        assertEquals(12, DaemonheimTasks.pool(p))
        assertEquals(90, DaemonheimTasks.smugglerPrice(p, 100))
        assertEquals(95, DaemonheimTasks.recharge(p, 100))
        assertFalse(DaemonheimTasks.hardMode(p))
        p.skills.setStaticLevel(Skills.DUNGEONEERING, 95)
        assertTrue(DaemonheimTasks.hardMode(p))
        assertFalse(DaemonheimTasks.canCollectRunes(p)) // only in a dungeon
        floor(p)
        DaemonheimTasks.collectRunes(p)
        assertEquals(40, p.inventory.getAmount(Dg.obj(17792)))
        assertEquals(40, p.inventory.getAmount(Dg.obj(17789)))
        assertFalse(DaemonheimTasks.canCollectRunes(p)) // once a dungeon
        assertTrue(DaemonheimTasks.freeDeath(p))
        assertFalse(DaemonheimTasks.freeDeath(p)) // once a day
    }

    /** What the world sent [p]'s client (its interface texts) while [act] ran. */
    private fun sent(p: Player, act: () -> Unit): List<String> {
        val session = p.details.session as MockSession
        core.net.packet.PacketWriteQueue.flush(); session.clear()
        act()
        core.net.packet.PacketWriteQueue.flush()
        return session.getPacketsWithOpcode(171).map { String(it, Charsets.ISO_8859_1) }
    }

    @Test fun the_achievement_diary_tab_lists_daemonheim_and_opens_its_journal() {
        val p = dungeoneer("tab")
        DaemonheimTasks.complete(p, Task.LONE)
        val tab = sent(p) { DiaryJournal.openTab(p) }
        assertTrue(tab.any { it.contains("Daemonheim|1|1|28|1/11|0/7|0/6|0/4") }, "its row, started, a count per set")
        val journal = sent(p) { assertTrue(DiaryJournal.click(p, DiaryJournal.TAB, DiaryJournal.TAB_DAEMONHEIM)) }
        assertEquals(DiaryJournal.JOURNAL, p.interfaceManager.opened?.id)
        assertTrue(journal.any { it.contains("Achievement Diary - Daemonheim") })
        assertTrue(journal.any { it.contains("t|<str>The Lone Dungeoneer: Complete a dungeon solo.") })
        assertTrue(journal.any { it.contains("Reward: Daemonheim aura tier 1, an experience lamp (2,000 XP in a skill at level 24 or more)") })
        val summary = DiaryJournal.summary(p).split("|")
        assertEquals(DiaryJournal.AREAS.sumOf { t -> t.achievements.indices.sumOf { t.getAchievements(it).size } } + 28, summary[7].toInt(), "the summary counts its tasks")
    }

    @Test fun thok_grants_the_tier_of_a_finished_set() {
        val p = dungeoneer("thok")
        Task.values().filter { it.set == 0 }.forEach { DaemonheimTasks.complete(p, it) }
        assertTrue(DaemonheimTasks.lines(p).contains("l|<col=8A0808>Claim it from Thok."))
        openDialogue(p, ThokDialogue(), NPC(KinshipListeners.THOK))
        p.dialogueInterpreter.handle(0, 1) // past his greeting
        p.dialogueInterpreter.handle(0, 5) // "Daemonheim Tasks."
        p.dialogueInterpreter.handle(0, 1) // past his line
        p.dialogueInterpreter.handle(0, 3) // "I've finished a set."
        assertEquals(1, DaemonheimTasks.aura(p))
        assertTrue(DaemonheimTasks.lines(p).contains("l|<col=006000>Claimed."))
        assertTrue(DaemonheimTasks.tabRow(p).startsWith("Daemonheim|1|11|28|11/11|"))
    }
}
