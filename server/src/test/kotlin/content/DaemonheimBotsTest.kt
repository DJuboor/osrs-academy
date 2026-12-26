package content

import TestUtils
import content.minigame.dungeoneering.*
import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinder
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.daemonheim.DaemonheimBots

/** Daemonheim's companions beside one person: suited to them, armed for the floor, and never left behind for good. */
class DaemonheimBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup(); DungeonListeners().defineListeners(); KinshipListeners().defineListeners(); DgSpellbook.Spells().defineListeners(); ProvisionListeners().defineListeners()
            ClassScanner.loadContentInterface(MinigameBotsTicker())
            for (t in listOf(core.game.system.timer.impl.Frozen(), core.game.system.timer.impl.FrozenImmunity())) core.game.system.timer.TimerRegistry.registerTimer(t) // a boss's freeze (the class scan registers them)
        }
    }

    @AfterEach fun off() { MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear(); DaemonheimBots.clear() }

    private fun delver(name: String, dg: Int, combat: Int) = TestUtils.getMockPlayer(name).also { p ->
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        for (s in 0..6) { p.skills.setStaticLevel(s, combat); p.skills.setLevel(s, combat) }
        p.skills.setStaticLevel(Skills.DUNGEONEERING, dg); p.skills.setLevel(Skills.DUNGEONEERING, dg)
        p.skills.updateCombatLevel()
        p.location = Location.create(3449, 3732, 0)
    }

    private fun settle(p: Player) {
        for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive() }
        TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    /**
     * A complexity without puzzle rooms, for the ways a companion is to walk: some leave a gap or a rock no companion crosses,
     * though solved by the test's word, and which puzzle a seed gives goes by the companions' levels, drawn at random.
     */
    private val NO_PUZZLES = 2

    @Test fun companions_are_near_the_person_and_go_down_armed() {
        val p = delver("dg-suited", 50, 65)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val mine = p.properties.currentCombatLevel
            for (b in bots) {
                assertTrue(b.player.properties.currentCombatLevel in mine - 20..mine + 20, "combat ${b.player.properties.currentCombatLevel} beside $mine")
                assertTrue(b.level(Skills.DUNGEONEERING) in 45..66, "Dungeoneering ${b.level(Skills.DUNGEONEERING)} beside 50")
            }
            val d = Dungeon(DungeonSettings(22, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, 50001L)
            d.start()
            repeat(30) { settle(p) }
            for (b in bots) assertNotNull(b.player.equipment[3], "${b.name} has no weapon in hand")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun a_group_finder_companion_keeps_no_one_from_their_floors() {
        val low = delver("dg-low", 30, 45); val high = delver("dg-high", 120, 99)
        low.setAttribute("/save:dg:unlocked", 15); high.setAttribute("/save:dg:unlocked", 60)
        val dungeoneering = Activities.get(Parties.ACTIVITY)!!
        MinigameBots.countOverride["dg"] = 6
        /** The bot that joins [team], with only bots of the low one's level in the castle. */
        fun joins(vararg team: Player): Player {
            DaemonheimBots.clear(); GroupFinder.clear()
            high.location = Location.create(3200, 3200, 0)
            repeat(3) { DaemonheimBots.spawn() }
            high.location = low.location
            val g = GroupFinder.create(team[0], dungeoneering, size = 5, kinds = GroupFinder.Kind.PEOPLE.bit or GroupFinder.Kind.BOT.bit)!!
            for (q in team.drop(1)) assertNull(GroupFinder.join(q, g))
            assertEquals(GroupFinder.Kind.BOT, GroupFinder.fill(g))
            val bot = g.members.last().player!!
            assertEquals(Parties.of(team.toList()).deepest, Parties.of(team.toList() + bot).deepest, "Dungeoneering ${bot.skills.getStaticLevel(Skills.DUNGEONEERING)} beside ${team.map { it.name }}")
            assertTrue(bot.properties.currentCombatLevel <= team.minOf { it.properties.currentCombatLevel } + 25)
            return bot
        }
        try {
            assertTrue(joins(high).skills.getStaticLevel(Skills.DUNGEONEERING) >= 119)
            joins(high, low)
        } finally { GroupFinder.clear(); low.close(); high.close() }
    }

    /** The room of [d] whose puzzle is the fallen rock. */
    private fun rock(d: Dungeon) = d.plan.entries.firstOrNull { it.value.template.let { t -> Puzzle.of(t)?.name?.startsWith("COLLAPS") == true } }?.key

    @Test fun a_companion_with_no_way_on_comes_back_by_the_start_rooms_portal() {
        val p = delver("dg-cut-off", 20, 50)
        try {
            val bot = DaemonheimBots.spawn(p.location.transform(1, 1, 0))
            // a floor with fallen rock across one of its rooms, the person gone on past it
            val d = (1L..200L).asSequence().map { Dungeon(DungeonSettings(8, 4, DungeonSize.SMALL, 2), listOf(p, bot.player), it) }
                .first { d -> rock(d)?.let { r -> d.layout.rooms.any { it != d.layout.boss && d.layout.parent[it] == r } } == true }
            val rock = rock(d)!!
            val beyond = d.layout.rooms.first { it != d.layout.boss && d.layout.parent[it] == rock }
            d.start(); repeat(3) { settle(p) }
            bot.player.inventory.toArray().filter { it != null && it.name.contains("pickaxe") }.forEach { bot.player.inventory.remove(it) } // it would dig its way through
            for (r in d.layout.pathTo(beyond)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            d.puzzles[rock]!!.solve()
            p.location = d.keyTile(beyond)
            bot.player.location = d.front(rock, Side.values().first { d.layout.neighbour(rock, it) == d.layout.parent[rock] })
            var portal = false
            for (t in 0 until 300) { settle(p); portal = portal || bot.task == "through the group gatestone portal"; if (d.map.roomAt(bot.player.location) == beyond) break }
            assertEquals(beyond, d.map.roomAt(bot.player.location), "${bot.name} is still ${bot.task}")
            assertTrue(portal, "there was a way on foot")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    private fun roomOf(d: Dungeon, p: Player) = d.map.roomAt(p.location)

    /** The person never leaves the start room: his companions look round without him, fetch the key they find and open its door. */
    @Test fun companions_explore_fetch_a_key_and_open_its_door_on_their_own() {
        val p = delver("dg-explore", 50, 65)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            // a key lying behind plain doors near the start, and its door as near
            fun plain(l: DungeonLayout, r: Int) = l.pathTo(r).let { w -> w.size <= 3 && r != l.boss && w.drop(1).all { l.doors[it] == Door.Open } && w.none { l.role[it] == RoomRole.PUZZLE } }
            fun locked(l: DungeonLayout) = l.rooms.firstOrNull { c -> (l.doors[c] as? Door.Key)?.let { plain(l, it.keyRoom) && plain(l, l.parent[c]) } == true }
            val d = (1L..300L).asSequence().map { Dungeon(DungeonSettings(8, 4, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, it) }.first { locked(it.layout) != null }
            val door = locked(d.layout)!!
            d.start()
            var apart = false; var t = 0
            while (door !in d.map.opened && t++ < 3000) {
                settle(p)
                p.skills.lifepoints = p.skills.maximumLifepoints
                apart = apart || bots.map { roomOf(d, it.player) }.toSet().size > 1
            }
            assertTrue(door in d.map.opened, "the key's door is shut after $t ticks: ${bots.map { "${it.name} ${it.task} in ${roomOf(d, it.player)}" }}, opened ${d.map.opened}, keys ${d.keys}")
            assertTrue(apart, "they never split up")
            assertFalse(d.layout.boss in d.map.opened, "the boss waits for the person")
            assertEquals(d.layout.start, roomOf(d, p))
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    /** The way on waits for a key left far behind, and nothing nearer is left to do. No puzzle room on the way: solved by the test's hand, its bridge or its doors would stand unmade. */
    @Test fun companions_fetch_the_key_the_way_on_waits_for_from_any_distance() {
        val p = delver("dg-farkey", 50, 65)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            fun far(l: DungeonLayout) = l.rooms.firstOrNull { c -> (l.doors[c] as? Door.Key)?.let { k -> c !in l.pathTo(k.keyRoom) && l.pathTo(k.keyRoom).size > 5 && l.pathTo(k.keyRoom).none { l.role[it] == RoomRole.PUZZLE } } == true }
            val d = (1L..300L).asSequence().map { Dungeon(DungeonSettings(8, 4, DungeonSize.MEDIUM, 4), listOf(p) + bots.map { it.player }, it) }.first { far(it.layout) != null }
            val door = far(d.layout)!!
            d.start(); repeat(3) { settle(p) }
            for (r in d.layout.rooms) {
                (d.layout.doors[r] as? Door.Key)?.let { if (r != door) d.keys += it.obj }
                if (door in d.layout.pathTo(r) || r == d.layout.boss) continue
                d.unlocked += r; d.open(r); d.entered += r; d.puzzles[r]?.solve(); d.guards[r].orEmpty().toList().forEach { it.clear() }
            }
            val key = (d.layout.doors.getValue(door) as Door.Key).obj
            for (t in 0 until 3000) { settle(p); p.skills.lifepoints = p.skills.maximumLifepoints; if (key in d.keys) break }
            assertTrue(key in d.keys, "the key is still there: ${bots.map { "${it.task} in ${roomOf(d, it.player)}" }}")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    /** Off on their own, they drop it for the person: his hitpoints low in a fight, or he stands at the boss's door. */
    @Test fun companions_come_when_the_person_is_in_trouble_and_to_the_boss_door() {
        val p = delver("dg-rally", 50, 65)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val d = Dungeon(DungeonSettings(8, NO_PUZZLES, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, 50001L)
            d.start(); repeat(3) { settle(p) }
            val way = d.layout.criticalPath.dropLast(1)
            d.layout.doors.values.forEach { if (it is Door.Key) d.keys += it.obj }
            for (r in way.drop(1)) { d.unlocked += r; d.open(r); d.entered += r; d.puzzles[r]?.solve(); d.guards[r].orEmpty().toList().forEach { it.clear() } }
            val last = way.last()
            p.location = d.keyTile(last)
            fun near() = bots.count { roomOf(d, it.player) == last }
            val foe = core.game.node.entity.npc.NPC(1, p.location.transform(1, 0, 0)).also { it.isWalks = false; it.init() }
            p.skills.lifepoints = p.skills.maximumLifepoints / 3
            for (t in 0 until 600) { foe.properties.combatPulse.attack(p); p.skills.lifepoints = p.skills.maximumLifepoints / 3; settle(p); if (near() == 3) break }
            assertEquals(3, near(), "all three to a fight going badly: ${bots.map { "${it.task} in ${roomOf(d, it.player)}" }}")
            foe.clear(); p.skills.lifepoints = p.skills.maximumLifepoints
            bots.forEach { it.player.location = d.home }
            p.location = d.front(last, Side.values().first { d.layout.neighbour(last, it) == d.layout.boss })
            for (t in 0 until 600) { settle(p); if (near() == 3) break }
            assertEquals(3, near(), "all three to the boss's door")
            repeat(60) { settle(p) }
            assertFalse(d.layout.boss in d.map.opened, "and none opens it before he does")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    /** The ladder stands on the tile of the boss room's Strange wall: companions found the wall there, and stood till the floor's time ran out. */
    @Test fun companions_climb_the_boss_ladder_after_the_person() {
        val p = delver("dg-climbs", 50, 65)
        try {
            for (floor in listOf(1, 12, 18, 30, 36, 48)) {
                val bots = (0 until 2).map { DaemonheimBots.spawn(p.location.transform(it, 1, 0)) }
                val d = Dungeon(DungeonSettings(floor, 6, DungeonSize.SMALL, 3), listOf(p) + bots.map { it.player }, 7L)
                d.start(); repeat(3) { settle(p) }
                val boss = d.layout.boss
                for (r in d.layout.pathTo(boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); d.entered += r }
                p.location = d.map.tile(boss, 7, 7); bots.forEach { it.player.location = d.map.tile(boss, 8, 8) }
                d.bossKilled()
                val id = Dg.loc(Dungeon.LADDER, d.theme)
                val ladder = (0 until 256).map { d.map.roomBase(boss).transform(it / 16, it % 16, 0) }.first { RegionManager.getObject(it.x, it.y, it.z, id) != null }
                d.ladder(p, ladder)
                var t = 0
                while (!FloorEnd.ended(d) && t++ < 80) { for (q in d.players) q.skills.lifepoints = q.skills.maximumLifepoints; settle(p) }
                assertTrue(FloorEnd.ended(d) && t < 80, "floor $floor: ladder $ladder, ${bots.map { "${it.task} at ${it.player.location}" }}")
                bots.forEach { d.leave(it.player, false); DaemonheimBots.despawn(it) }
                d.leave(p, false); settle(p); p.location = Location.create(3449, 3732, 0)
            }
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    /** With nothing to hit in the boss's room they stay by the person there; once he has climbed, one far off comes to the ladder too. */
    @Test fun companions_stay_in_the_boss_room_and_come_to_its_ladder_from_afar() {
        val p = delver("dg-stays", 50, 65)
        try {
            val bots = (0 until 2).map { DaemonheimBots.spawn(p.location.transform(it, 1, 0)) }
            // a plain door left shut next to the way there: a room to explore
            val d = (1L..300L).asSequence().map { Dungeon(DungeonSettings(8, NO_PUZZLES, DungeonSize.SMALL, 3), listOf(p) + bots.map { it.player }, it) }.first { d ->
                val near = d.layout.pathTo(d.layout.boss).dropLast(1).takeLast(2)
                d.layout.rooms.any { it !in d.layout.pathTo(d.layout.boss) && d.layout.parent[it] in near && d.layout.doors[it] == Door.Open }
            }
            d.start(); repeat(3) { settle(p) }
            fun tick() { for (q in d.players) q.skills.lifepoints = q.skills.maximumLifepoints; settle(p) }
            val boss = d.layout.boss
            for (r in d.layout.pathTo(boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); d.entered += r; d.puzzles[r]?.solve(); d.guards[r].orEmpty().toList().forEach { it.clear() } }
            p.location = d.map.tile(boss, 7, 7); bots.forEach { it.player.location = d.map.tile(boss, 8, 8) }
            d.bossMonster?.clear() // alive, he stands in the way to the ladder now and then
            d.bossKilled()
            repeat(100) { tick(); for (b in bots) assertEquals(boss, roomOf(d, b.player), "${b.name} ${b.task}") }
            bots.forEach { it.player.location = d.home }
            val id = Dg.loc(Dungeon.LADDER, d.theme)
            d.ladder(p, (0 until 256).map { d.map.roomBase(boss).transform(it / 16, it % 16, 0) }.first { RegionManager.getObject(it.x, it.y, it.z, id) != null })
            var t = 0
            while (!FloorEnd.ended(d) && t++ < 190) tick()
            assertTrue(t < 190, "only the count ended the floor: ${bots.map { "${it.task} in ${roomOf(d, it.player)}" }}")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    /** Each puzzle a companion knows, solved by two of them beside a person who does nothing but pull the first lever. */
    @Test fun companions_work_the_puzzles_they_know() {
        val p = delver("dg-puzzles", 50, 65)
        try {
            for (want in listOf(Puzzle.FLIP_TILES, Puzzle.FREMENNIK_CAMP, Puzzle.COLLAPSING_ROOM, Puzzle.RETURN_THE_FLOW, Puzzle.GHOSTS)) {
                val bots = (0 until 2).map { DaemonheimBots.spawn(p.location.transform(it, 1, 0)) }
                fun at(d: Dungeon) = d.plan.entries.firstOrNull { it.key != d.layout.boss && Puzzle.of(it.value.template) == want }?.key
                val d = (1L..2000L).asSequence().map { Dungeon(DungeonSettings(8, 6, DungeonSize.MEDIUM, 2), listOf(p) + bots.map { it.player }, it) }.first { at(it) != null }
                val room = at(d)!!
                d.start(); repeat(3) { settle(p) }
                for (r in d.layout.pathTo(room)) if (r != d.layout.start) { d.unlocked += r; d.open(r); d.entered += r; if (r != room) d.puzzles[r]?.solve(); d.guards[r].orEmpty().toList().forEach { it.clear() } }
                val z = d.puzzles.getValue(room)
                val spot = d.front(room, Side.values().first { d.layout.neighbour(room, it) == d.layout.parent[room] })
                p.location = spot; bots.forEach { it.player.location = spot }
                var t = 0
                while (!z.solved && t++ < 2500) { p.skills.lifepoints = p.skills.maximumLifepoints; settle(p) }
                assertTrue(z.solved, "$want after $t ticks: ${bots.map { "${it.task} in ${roomOf(d, it.player)}" }}")
                bots.forEach { d.leave(it.player, false); DaemonheimBots.despawn(it) }
                d.leave(p, false); settle(p); p.location = Location.create(3449, 3732, 0)
            }
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun companions_draw_yk_lagors_mages_away_and_hide_from_his_specials() {
        val p = delver("dg-yk", 95, 90)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val seed = (0L..10_000L).first { Dungeon.pickBoss(47, it) == Boss.YKLAGOR_THE_THUNDEROUS }
            val d = Dungeon(DungeonSettings(47, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, seed)
            d.start(); repeat(3) { settle(p) }
            for (r in d.layout.pathTo(d.layout.boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            val y = d.bossMonster!!.fight as YkLagor
            fun at(x: Int, y: Int) = d.map.tile(d.layout.boss, x, y)
            p.location = at(7, 1); bots.forEachIndexed { i, b -> b.player.location = at(6 + i, 2) }
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.properties.isRetaliating = false
            fun feed() { for (q in bots.map { it.player } + p) q.skills.lifepoints = 5000 }
            var free = -1; var hid = 0; var caught = 0; var warned = false; var struck = 0
            for (t in 0 until 700) {
                feed()
                if (y.warning && p.location !in y.hides) p.location = y.hides[1] else if (!y.warning && p !in y.held) p.location = at(8, 4)
                settle(p)
                if (free < 0 && !y.channelling) free = t
                if (warned && !y.warning) for (b in bots) if (y.hidden(b.player)) hid++ else caught++
                warned = y.warning
                if (y.npc.skills.lifepoints < y.npc.skills.maximumLifepoints) struck++
                y.npc.skills.lifepoints = y.npc.skills.maximumLifepoints
            }
            println("yk bots: free after $free ticks, hid $hid, caught $caught, hurt him in $struck ticks, ${y.done}")
            assertTrue(free in 1..400, "they draw four mages away: $free")
            assertTrue(hid > 3 * caught && hid > 20, "hid $hid, caught $caught")
            assertTrue(struck > 20, "and fight him between: $struck")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun companions_step_off_the_warped_gulegas_tentacles_and_fight_on() {
        val p = delver("dg-gulega", 110, 90)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val seed = (0L..10_000L).first { Dungeon.pickBoss(60, it) == Boss.WARPED_GULEGA }
            val d = Dungeon(DungeonSettings(60, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, seed)
            d.start(); repeat(3) { settle(p) }
            for (r in d.layout.pathTo(d.layout.boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            val g = d.bossMonster!!.fight as WarpedGulega
            fun at(x: Int, y: Int) = d.map.tile(d.layout.boss, x, y)
            p.location = at(7, 1); bots.forEachIndexed { i, b -> b.player.location = at(6 + i, 2) }
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.properties.isRetaliating = false
            var clear = 0; var caught = 0; var struck = 0; var trap: Location? = null
            for (t in 0 until 700) {
                for (q in bots.map { it.player } + p) q.skills.lifepoints = 5000
                settle(p)
                // his own tile or the one next to it: a companion moves in the same tick the arms strike
                if (trap == null) g.trap?.let { at -> if (bots.any { it.player.location.getDistance(at) < 2 }) clear++ }
                caught += bots.count { it.player.skills.lifepoints < 1000 }
                trap = g.trap
                if (g.npc.skills.lifepoints < g.npc.skills.maximumLifepoints) struck++
                g.npc.skills.lifepoints = g.npc.skills.maximumLifepoints
            }
            println("gulega bots: aimed at $clear, caught $caught, hurt it in $struck ticks, ${g.done}")
            assertTrue(clear > 5 && clear > 4 * caught, "aimed at $clear, caught $caught")
            assertTrue(struck > 20, "and fight it between: $struck")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun companions_shut_world_gorgers_eye_and_step_out_from_under_the_balls() {
        val p = delver("dg-gorger", 110, 90)
        try {
            val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
            val seed = (0L..10_000L).first { Dungeon.pickBoss(60, it) == Boss.WORLD_GORGER_SHUKARHAZH }
            val d = Dungeon(DungeonSettings(60, 5, DungeonSize.SMALL, 4), listOf(p) + bots.map { it.player }, seed)
            d.start(); repeat(3) { settle(p) }
            for (r in d.layout.pathTo(d.layout.boss)) if (r != d.layout.start) { d.unlocked += r; d.open(r); for (g in d.guards[r].orEmpty().toList()) g.clear() }
            val g = d.bossMonster!!.fight as WorldGorger
            val eyes = g.eyes.map { it.fight as FamishedEye }
            fun at(x: Int, y: Int) = d.map.tile(d.layout.boss, x, y)
            p.location = at(7, 1); bots.forEachIndexed { i, b -> b.player.location = at(6 + i, 2) }
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.properties.isRetaliating = false
            var under = 0; var struck = 0; var shut = 0
            val was = HashMap<FamishedEye, Location?>()
            fun beneath(l: Location, at: Location) = maxOf(kotlin.math.abs(l.x - at.x), kotlin.math.abs(l.y - at.y)) <= 1
            for (t in 0 until 700) {
                for (q in bots.map { it.player } + p) q.skills.lifepoints = 5000
                val here = bots.map { it.player.location }
                settle(p)
                for (e in eyes) { val f = e.falls; if (f != null && was[e] == null) under += here.count { beneath(it, f) }; was[e] = f }
                if (g.shut() > 0) shut++
                if (g.npc.skills.lifepoints < g.npc.skills.maximumLifepoints) struck++
                g.npc.skills.lifepoints = g.npc.skills.maximumLifepoints
            }
            val stayed = eyes.sumOf { e -> bots.sumOf { e.burst[it.player] ?: 0 } }
            println("gorger bots: under $under balls, $stayed stayed, an eye shut $shut ticks, hurt him in $struck, ${bots.map { b -> b.player.equipment[3]?.name }}")
            assertTrue(under > 5 && under > 3 * stayed, "under $under, stayed $stayed")
            assertTrue(struck > 20, "and fight him between: $struck")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }
}
