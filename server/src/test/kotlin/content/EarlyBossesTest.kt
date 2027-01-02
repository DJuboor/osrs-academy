package content

import MockSession
import TestUtils
import content.boss.early.*
import core.api.getAttribute
import core.api.setAttribute
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.combat.CombatStyle
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** OSRS's early bosses (content.boss.early): their ways in, fights, chests and rewards. */
class EarlyBossesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (b in listOf(OborBehavior(), BryophytaBehavior(), GrowthlingBehavior(), BrutusBehavior(), ArchaeologistBehavior(), FanaticBehavior(), ScorpiaBehavior(), OffspringBehavior(), GuardianBehavior())) NPCBehavior.register(b.ids, b)
            for (l in listOf(LairListener(), OborListener(), BryophytaListener(), GiantItemsListener(), BrutusListener(), ScorpiaListener(), RewardsListener(), MilkBucketListener())) l.defineListeners()
        }
    }

    private fun player(name: String, at: Location, test: (Player) -> Unit) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).use { p ->
        p.location = at
        p.properties.isRetaliating = false
        TestUtils.advanceTicks(2, false)
        ClientView.watch(p)
        try { test(p) } finally { Lair.of(p)?.end() }
    }

    /** The nearest object [id] round [at]. */
    private fun near(at: Location, id: Int, r: Int = 20): Scenery = (-r..r).flatMap { x -> (-r..r).map { y -> at.transform(x, y, 0) } }
        .sortedBy { it.getDistance(at) }.firstNotNullOf { RegionManager.getObject(it)?.takeIf { s -> s.id == id } }

    private fun click(p: Player, id: Int, option: String) {
        for (i in 0..20) if (p.locks.isInteractionLocked) TestUtils.advanceTicks(1, false) // thrown back just now
        val s = near(p.location, id)
        assertTrue(InteractionListeners.run(id, IntType.SCENERY, option, p, s), "$option on $id")
        for (i in 0..30) { TestUtils.advanceTicks(1, false); if (!p.pulseManager.hasPulseRunning()) break }
    }
    private fun pick(p: Player, option: Int) { p.dialogueInterpreter.actions.removeFirstOrNull()!!.handle(p, option + 1) }
    private fun reaches(p: Player, to: Location): Boolean = Pathfinder.find(p, to).let { it.isSuccessful && !it.isMoveNear }
    private fun strong(p: Player) { for (i in 0..23) p.skills.setStaticLevel(i, 99); p.skills.updateLevel(3, 99); p.skills.lifepoints = 99 }

    private fun killed(p: Player, visit: Lair.Visit) {
        val boss = visit.boss!!
        boss.impactHandler.manualHit(p, 500, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        TestUtils.advanceTicks(10, false)
        assertFalse(visit.alive()); assertTrue(visit.spoils)
    }

    @Test fun oborsGateWantsTheKeyOnceAndHisChestOneEachTime() = player("obor-way", Lair.OBOR.outside) { p ->
        strong(p)
        click(p, 59605, "open")
        assertNull(Lair.of(p), "locked without a key")
        p.inventory.add(Item(EarlyBosses.GIANT_KEY, 2))
        click(p, 59605, "open"); pick(p, 1)
        TestUtils.advanceTicks(4, false)
        val visit = Lair.of(p)!!
        assertEquals(visit.at(Lair.OBOR.inside), p.location)
        assertEquals(2, p.inventory.getAmount(EarlyBosses.GIANT_KEY), "the gate keeps no key")
        assertTrue(visit.alive()); assertEquals(visit.at(3092, 9799), visit.boss!!.location)
        TestUtils.advanceTicks(5, false)
        val rocks = near(p.location, 59608)
        assertTrue(Pathfinder.find(p, rocks).let { it.isSuccessful && !it.isMoveNear }, "the pit's rocks can be walked to")
        assertFalse(reaches(p, visit.at(3088, 9800)), "no way down but the rocks")
        InteractionListeners.run(59608, IntType.SCENERY, "climb", p, rocks)
        var hurt = false
        repeat(80) { TestUtils.advanceTicks(1, false); hurt = hurt || p.skills.lifepoints < 99; p.skills.lifepoints = 99 }
        assertTrue(p.location.y <= visit.at(0, 9806).y, "${p.location} in the pit")
        assertTrue(hurt, "he fights")
        click(p, 59609, "open")
        assertEquals(2, p.inventory.getAmount(EarlyBosses.GIANT_KEY), "not while he lives")
        killed(p, visit)
        val bones = GroundItemManager.getItems().filter { it.location.regionId in visit.regions }.map { it.id }
        assertTrue(EarlyBosses.GIANT_BONES in bones, "$bones")
        click(p, 59609, "open")
        TestUtils.advanceTicks(2, false)
        assertEquals(1, p.inventory.getAmount(EarlyBosses.GIANT_KEY)); assertEquals(1, Lair.OBOR.opened(p))
        assertTrue(GroundItemManager.getItems().any { it.location == visit.at(Lair.OBOR.loot) }, "loot by the chest")
        TestUtils.advanceTicks(Lair.RETURNS, false)
        assertTrue(visit.alive(), "he is back")
        click(p, 59608, "climb"); TestUtils.advanceTicks(6, false)
        assertTrue(p.location.y >= visit.at(0, 9807).y, "up again")
        click(p, 59606, "quick-exit")
        TestUtils.advanceTicks(5, false)
        assertEquals(Lair.OBOR.outside, p.location); assertNull(Lair.of(p)); assertTrue(visit.over)
        p.inventory.clear()
        click(p, 59605, "open"); pick(p, 1); TestUtils.advanceTicks(4, false)
        assertNotNull(Lair.of(p), "no key needed again")
    }

    /** From afar he throws every time and comes closer one time in three, or always at one who prays against missiles. */
    @Test fun oborComesCloserToWhoPraysAgainstMissiles() = player("obor-closer", Lair.OBOR.outside) { p ->
        strong(p)
        setAttribute(p, Lair.OBOR.unlocked, true)
        Lair.enter(p, Lair.OBOR, false)
        TestUtils.advanceTicks(4, false)
        val visit = Lair.of(p)!!; val boss = visit.boss!!
        val home = visit.at(3092, 9799); val spot = visit.at(3092, 9804)
        fun came(pray: Boolean): Int = (1..30).count {
            boss.properties.combatPulse.stop(); boss.walkingQueue.reset(); boss.teleport(home)
            p.teleport(spot); p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
            if (p.prayer.get(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES) != pray) p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES)
            boss.properties.combatPulse.setNextAttack(0)
            core.api.removeAttribute(boss, "academy:obor:closes")
            TestUtils.advanceTicks(1, false)
            boss.attack(p)
            TestUtils.advanceTicks(5, false)
            assertTrue(boss.properties.combatPulse.getNextAttack() > core.game.world.GameWorld.ticks, "he threw from afar")
            boss.location != home
        }
        assertEquals(30, came(true))
        assertTrue(came(false) in 2..20, "about a third")
    }

    @Test fun bryophytasGrowthlingsGuardHerTillTheyArePruned() = player("bryo-way", Lair.BRYOPHYTA.outside) { p ->
        strong(p)
        setAttribute(p, Lair.BRYOPHYTA.unlocked, true)
        Lair.enter(p, Lair.BRYOPHYTA, false)
        TestUtils.advanceTicks(4, false)
        val visit = Lair.of(p)!!; val boss = visit.boss!!
        assertEquals(visit.at(Lair.BRYOPHYTA.inside), p.location)
        var hurt = false
        for (i in 0..300) { TestUtils.advanceTicks(1, false); hurt = hurt || p.skills.lifepoints < 99; p.skills.lifepoints = 99; if (hurt) break }
        assertTrue(hurt, "she fights")
        assertTrue(Bryophyta.growthlings(boss).isEmpty(), "none above three quarters")
        boss.skills.lifepoints = 50
        for (i in 0..400) { TestUtils.advanceTicks(1, false); p.skills.lifepoints = 99; if (Bryophyta.growthlings(boss).isNotEmpty()) break }
        val up = Bryophyta.growthlings(boss)
        assertEquals(3, up.size); for (g in up) assertTrue(g.location.regionId in visit.regions && RegionManager.isTeleportPermitted(g.location))
        val hp = boss.skills.lifepoints
        val state = core.game.node.entity.combat.BattleState(p, boss).also { it.estimatedHit = 20 }
        boss.behavior.beforeDamageReceived(boss, p, state); assertEquals(0, state.estimatedHit)
        assertEquals(hp, boss.skills.lifepoints)
        assertEquals(9, up[0].behavior.takes(up[0], 30, core.game.node.entity.combat.BattleState(p, up[0])), "never dead without an axe")
        p.equipment.replace(Item(1351), 3)
        assertEquals(10, up[0].behavior.takes(up[0], 0, core.game.node.entity.combat.BattleState(p, up[0])))
        p.equipment.clear()
        p.teleport(up[1].location.transform(1, 0, 0)); p.skills.lifepoints = 99; TestUtils.advanceTicks(2, false)
        for (i in 0..5) if (up[1].skills.lifepoints > 0) { p.skills.lifepoints = 99; InteractionListeners.run(Item(1351), up[1], IntType.NPC, p); TestUtils.advanceTicks(3, false) }
        assertFalse(up[1] in Bryophyta.growthlings(boss), "an axe used on it kills it")
        click(p, 59613, "take-axe")
        assertEquals(1, p.inventory.getAmount(1351))
    }

    @Test fun theChestsHoldWhatOsrssDo() {
        for (lair in Lair.values()) assertEquals(118.0, Lair.chest(lair).rows.sumOf { it.weight }, lair.title)
        player("chests", Lair.OBOR.outside) { p ->
            val seen = (1..4000).flatMap { Lair.chest(Lair.OBOR).roll(p) }
            assertTrue(seen.any { it.id == EarlyBosses.HILL_GIANT_CLUB })
            val rubies = seen.count { it.id == Item(1619).noteChange }; assertEquals(rubies, seen.count { it.id == Item(1617).noteChange })
            assertEquals(250.0, seen.count { it.id == EarlyBosses.GIANT_KEY }.toDouble(), 70.0)
            for (i in seen + (1..2000).flatMap { Lair.chest(Lair.BRYOPHYTA).roll(p) }) assertNotEquals("null", ItemDefinition.forId(i.id).name)
        }
    }

    @Test fun bryophytasStaffHoldsNatureRunes() = player("bryo-staff", Lair.BRYOPHYTA.outside) { p ->
        p.inventory.add(Item(EarlyBosses.STAFF_UNCHARGED), Item(561, 1200))
        GiantItems.charge(p, p.inventory[0])
        assertEquals(EarlyBosses.STAFF to 1000, p.inventory[0].let { it.id to it.charge }); assertEquals(200, p.inventory.getAmount(561))
        p.equipment.replace(Item(EarlyBosses.STAFF, 1, 3), 3)
        var n = 0
        while (GiantItems.stored(p, 561) > 0 && n < 100) { assertEquals(1, GiantItems.take(p, 1)); n++ }
        assertTrue(n >= 3); assertEquals(EarlyBosses.STAFF_UNCHARGED, p.equipment[3].id)
    }

    @Test fun brutusStompsASideOrACornerAndChargesToAWall() {
        val sw = Location.create(3257, 3280, 0)
        fun t(vararg at: Pair<Int, Int>) = at.map { (x, y) -> sw.transform(x, y, 0) }.toSet()
        fun stomp(x: Int, y: Int) = Brutus.aim(sw, sw.transform(x, y, 0)).let { (cx, cy) -> Brutus.tiles(sw, cx, cy).toSet() }
        assertEquals(t(0 to -1, 1 to -1, 2 to -1), stomp(1, -3))
        assertEquals(t(3 to 0, 3 to 1, 3 to 2), stomp(3, 1))
        assertEquals(t(-1 to -1, 0 to -1, 1 to -1, -1 to 0, -1 to 1), stomp(0, -1))
        assertEquals(t(3 to 3, 2 to 3, 1 to 3, 3 to 2, 3 to 1), stomp(5, 5))
        for (x in -2..4) for (y in -2..4) if (x !in 0..2 || y !in 0..2) if (x in -1..3 && y in -1..3) assertTrue(sw.transform(x, y, 0) in stomp(x, y), "$x $y")
        assertEquals(1 to 0, Brutus.direction(sw, sw.transform(6, 3, 0))); assertEquals(0 to -1, Brutus.direction(sw, sw.transform(2, -6, 0)))
        // the field's east fence stands between 3265 and 3266 at 3280
        assertEquals(6, Brutus.room(sw, 1 to 0)); assertEquals(7, Brutus.room(sw, -1 to 0))
        assertEquals(0, Brutus.room(Location.create(3263, 3280, 0), 1 to 0))
        assertTrue(Brutus.inLane(sw, sw.transform(4, 0, 0), sw.transform(5, 2, 0))); assertFalse(Brutus.inLane(sw, sw.transform(4, 0, 0), sw.transform(1, 1, 0)))
        assertEquals("0:52.20", Brutus.time(87))
    }

    @Test fun aGateLeftOpenInTheWorldIsShutInHisFieldAndRunningToItEndsTheFight() = player("brutus-gate", Location.create(3254, 3267, 0)) { p ->
        strong(p)
        core.game.global.action.DoorActionHandler.handleDoor(p, RegionManager.getObject(Location.create(3253, 3267, 0))!!)
        TestUtils.advanceTicks(3, false)
        assertNotNull(RegionManager.getObject(Location.create(3252, 3266, 0)), "it stands open")
        fun field(): Brutus.Field { Brutus.enter(p); TestUtils.advanceTicks(5, false); return Brutus.Field.of(p)!! }
        fun over(f: Brutus.Field, how: String) { TestUtils.advanceTicks(7, false); assertTrue(f.over, how); assertNull(Brutus.Field.of(p), how); assertEquals(Brutus.OUTSIDE, p.location, how); assertFalse(p.properties.isSafeZone, how) }
        try {
            var f = field()
            for ((x, y, id) in listOf(Triple(3253, 3266, 59625), Triple(3253, 3267, 59626), Triple(3262, 3294, 59627), Triple(3263, 3294, 59628)))
                assertEquals(id, RegionManager.getObject(f.at(Location.create(x, y, 0)))?.id)
            for (x in 3250..3252) for (y in 3265..3268) assertNull(RegionManager.getObject(f.at(Location.create(x, y, 0))), "no leaf left open")
            for (at in listOf(Location.create(3256, 3266, 0), Location.create(3254, 3264, 0), Location.create(3241, 3288, 0), Location.create(3265, 3256, 0))) { p.location = f.at(at); TestUtils.advanceTicks(2, false); assertFalse(f.leaving, "$at is in the field") }
            p.location = f.at(Location.create(3254, 3267, 0)); TestUtils.advanceTicks(1, false)
            assertTrue(f.leaving); assertNull(f.boss, "he is gone at once")
            over(f, "run to the gate")
            f = field(); p.location = f.at(Location.create(3250, 3262, 0)); over(f, "over the fence")
            f = field(); click(p.also { it.location = f.at(Location.create(3256, 3267, 0)) }, 59626, "leave"); over(f, "Leave, no question asked")
            f = field(); p.location = Location.create(3222, 3218, 0); TestUtils.advanceTicks(4, false); assertTrue(f.over, "teleported away"); assertEquals(3222, p.location.x)
            // with him dead the loot by the gate can be picked up; and the gate itself still lets out
            f = field(); f.boss!!.impactHandler.manualHit(p, 500, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL); TestUtils.advanceTicks(2, false)
            p.location = f.at(Location.create(3254, 3267, 0)); TestUtils.advanceTicks(5, false); assertFalse(f.leaving)
            Brutus.leave(p); over(f, "with him dead")
        } finally { Brutus.Field.of(p)?.end() }
    }

    /** Shot at from anywhere in the field he comes up, charges or stamps within reach; he never stands stuck on a fence or a sign. */
    @Test fun brutusGetsToAnArcherWhereverTheyStand() = player("brutus-archer", Location.create(3262, 3293, 0)) { p ->
        strong(p)
        try {
            Brutus.enter(p); TestUtils.advanceTicks(5, false)
            val f = Brutus.Field.of(p)!!; val stuck = ArrayList<String>()
            for (x in 3241..3266 step 2) for (y in 3256..3297 step 3) {
                val at = f.at(Location.create(x, y, 0))
                if (x < 3243 && y in 3285..3286) continue // behind a trough, where he has no room to stand
                if (f.nearGate(at) || !f.inside(at) || RegionManager.isClipped(at)) continue
                for (i in 0..40) if (f.mind.busy || f.boss!!.locks.isMovementLocked) TestUtils.advanceTicks(1, false)
                val b = f.boss!!; b.walkingQueue.reset(); b.location = f.at(Brutus.SPAWN); p.location = at
                var got = false; var n = 0
                while (n++ < 70 && !got) { p.skills.lifepoints = 99; TestUtils.advanceTicks(1, false); got = EarlyBosses.beside(b, p) }
                if (!got) stuck.add("$x,$y: he is at ${b.location.x - f.at(Brutus.SPAWN).x + Brutus.SPAWN.x},${b.location.y - f.at(Brutus.SPAWN).y + Brutus.SPAWN.y}")
            }
            assertEquals(emptyList<String>(), stuck)
            // one who walks out from under his stamps is followed after the first
            for (i in 0..60) if (f.mind.busy || f.boss!!.locks.isMovementLocked) TestUtils.advanceTicks(1, false)
            val b = f.boss!!; b.walkingQueue.reset(); b.location = f.at(Brutus.SPAWN)
            p.location = b.location.transform(1, -1, 0); f.mind.stomp(b, p, 3); p.location = b.location.transform(1, -7, 0)
            TestUtils.advanceTicks(Brutus.STOMP_APART, false); assertTrue(!f.mind.busy || b.location != f.at(Brutus.SPAWN), "no second stamp at nobody")
        } finally { Brutus.Field.of(p)?.end() }
    }

    /** The sounds sent to [p] since the last call, in order. */
    private fun sounds(p: Player): List<Int> {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.session as MockSession
        val out = session.receivedPackets.map { it.payload }.filter { it.size == 6 && (it[0].toInt() and 0xff) == 172 }.map { ((it[1].toInt() and 0xff) shl 8) or (it[2].toInt() and 0xff) }
        session.receivedPackets.clear()
        return out
    }

    @Test fun aHitOfNothingMakesNoCryAndBrutusMakesOneWhenHurt() = player("hurt-sounds", Location.create(3222, 3218, 0)) { p ->
        strong(p)
        val cries = setOf(506, 507, 508, 510, 516, 517, 518, 522); val block = setOf(511)
        for (id in listOf(EarlyBosses.OBOR, EarlyBosses.BRYOPHYTA, EarlyBosses.BRUTUS, EarlyBosses.ARCHAEOLOGIST, EarlyBosses.FANATIC, EarlyBosses.SCORPIA)) {
            val npc = NPC(id, p.location.transform(1, 0, 0)); sounds(p)
            val state = core.game.node.entity.combat.BattleState(npc, p).also { object : BossSwing() { override fun attack(npc: NPC, p: Player) {}; override fun reaches(npc: NPC, p: core.game.node.entity.Entity) = true }.swing(npc, p, it) }
            assertEquals(0, state.estimatedHit, "the combat pulse cries out at anything else")
            EarlyBosses.land(npc, p, CombatStyle.MELEE, 0, 1, 3); TestUtils.advanceTicks(2, false)
            sounds(p).let { assertTrue(it.none { s -> s in cries } && it.any { s -> s in block }, "$id, nothing: $it") }
            EarlyBosses.land(npc, p, CombatStyle.MELEE, 2, 1, 3); TestUtils.advanceTicks(2, false)
            sounds(p).let { assertEquals(1, it.count { s -> s in cries }, "$id, hurt: $it") }
            EarlyBosses.land(npc, p, CombatStyle.MAGIC, 0, 1, 3); TestUtils.advanceTicks(2, false)
            sounds(p).let { assertTrue(it.none { s -> s in cries || s in block }, "$id, a spell of nothing: $it") }
            p.skills.lifepoints = 99
            assertNotNull(npc.getAudio(1), "$id has a sound when hurt")
        }
    }

    @Test fun theBonesOfAGiantAndOfBrutusAreBuriedWhereTheyLie() = player("bury", Location.create(3222, 3218, 0)) { p ->
        for ((id, xp) in listOf(EarlyBosses.BULL_BONES to 40.0, EarlyBosses.GIANT_BONES to 150.0)) {
            val bones = GroundItemManager.create(Item(id), p.location, p)
            val had = p.skills.getExperience(Skills.PRAYER)
            assertTrue((0..7).any { bones.interaction[it]?.name == "Bury" }, "$id offers it")
            assertTrue(InteractionListeners.run(id, IntType.GROUNDITEM, "Bury", p, bones), "$id")
            TestUtils.advanceTicks(1, false)
            if (!getAttribute(p, LairListener.BURY_ASKED, false)) pick(p, 2) // and don't ask again: for both kinds
            TestUtils.advanceTicks(3, false)
            assertFalse(bones in GroundItemManager.getItems(), "$id is buried"); assertEquals(had + xp * p.skills.experienceMultiplier, p.skills.getExperience(Skills.PRAYER), 0.01)
        }
    }

    @Test fun brutusDropsTheCowbellAmuletAsSeldomAsHisBucket() {
        val him = NPC(EarlyBosses.BRUTUS, Brutus.SPAWN)
        for (id in listOf(16742, Cowbell.EMPTY)) assertEquals(4 / 150.0, platform.live.GameFeed.killChance(him, id), 1e-6, "$id, as the game feed tells it too")
    }

    @Test fun brutusLeavesHisPenFightsAndComesBack() = player("brutus-way", Location.create(3262, 3293, 0)) { p ->
        strong(p)
        try {
            click(p, 59622, "release"); pick(p, 1)
            TestUtils.advanceTicks(3, false)
            val f = Brutus.Field.of(p)!!
            assertEquals(f.at(Brutus.INSIDE), p.location); assertEquals(f.at(Brutus.SPAWN), f.boss!!.location)
            assertEquals(1, core.game.world.repository.Repository.npcs.count { it.location.regionId in f.regions }, "nothing else there")
            assertEquals(59625, RegionManager.getObject(f.at(Location.create(3253, 3266, 0)))!!.id); assertEquals(59628, RegionManager.getObject(f.at(Location.create(3263, 3294, 0)))!!.id)
            p.location = f.at(Location.create(3258, 3270, 0)) // with room for a charge on every side
            var hurt = false; var slid = 0; var before = f.boss!!.location
            for (i in 0..400) {
                TestUtils.advanceTicks(1, false)
                val b = f.boss!!
                hurt = hurt || p.skills.lifepoints <= 84; p.skills.lifepoints = 99
                if (b.location.getDistance(before) >= 2.0) slid++
                before = b.location
                assertTrue(b.location.x in f.at(Location.create(3253, 3255, 0)).x..f.at(Location.create(3266, 3255, 0)).x, "in the field: ${b.location}")
                if (hurt && slid >= 2) break
            }
            assertTrue(hurt, "a special lands"); assertTrue(slid >= 2, "he charges")
            val b = f.boss!!
            b.impactHandler.manualHit(p, 500, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            TestUtils.advanceTicks(1, false)
            assertNull(f.boss); assertTrue(f.waiting())
            var gone = 0; while (b.isActive && gone < 12) { TestUtils.advanceTicks(1, false); gone++ }
            assertTrue(GroundItemManager.getItems().any { it.location.regionId in f.regions && it.id == 16749 }, "his bones")
            assertEquals(1, p.savedData.globalData.bossCounters[content.data.BossKillCounter.BRUTUS.ordinal])
            assertTrue(f.ring()); assertFalse(f.ring(), "once each time")
            TestUtils.advanceTicks(Brutus.RINGS - 1, false); assertNull(f.boss)
            TestUtils.advanceTicks(2, false); assertNotNull(f.boss)
            // a death there is a safe one
            val held = Item(4151); p.inventory.add(held); p.inventory.add(Item(4587), Item(4675), Item(1127), Item(1079))
            p.impactHandler.manualHit(f.boss, 500, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            TestUtils.advanceTicks(12, false)
            assertNull(Brutus.Field.of(p), "out"); assertTrue(f.over); assertEquals(5, p.inventory.itemCount()); assertFalse(p.properties.isSafeZone)
            assertEquals(1, getAttribute(p, Brutus.DEATHS, 0))
            p.location = Location.create(3262, 3293, 0)
            Brutus.enter(p); TestUtils.advanceTicks(5, false)
            val g = Brutus.Field.of(p)!!
            Brutus.leave(p); TestUtils.advanceTicks(6, false)
            assertEquals(Brutus.OUTSIDE, p.location); assertTrue(g.over)
        } finally { Brutus.Field.of(p)?.end() }
    }

    private fun boss(id: Int, at: Location, test: (NPC) -> Unit) {
        val n = NPC.create(id, at); n.init()
        try { test(n) } finally { n.isRespawn = false; n.clear() }
    }

    /** Ticks with [p] kept alive till [until]; how often they were hurt, and the worst of it. */
    private fun fight(p: Player, n: NPC, ticks: Int, until: () -> Boolean = { false }): Pair<Int, Int> {
        var hits = 0; var worst = 0
        n.attack(p)
        for (i in 0 until ticks) {
            TestUtils.advanceTicks(1, false)
            val lost = 99 - p.skills.lifepoints
            if (lost > 0) { hits++; worst = maxOf(worst, lost) }
            p.skills.lifepoints = 99
            if (until()) break
        }
        return hits to worst
    }

    @Test fun theArchaeologistThrowsBooksAndRainsThem() = player("arch", Location.create(2982, 3704, 0)) { p ->
        strong(p)
        boss(EarlyBosses.ARCHAEOLOGIST, Location.create(2977, 3703, 0)) { n ->
            val (hits, worst) = fight(p, n, 200)
            assertTrue(hits > 5, "$hits"); assertTrue(worst > Archaeologist.MAX, "the rain hurts more: $worst"); assertTrue(worst <= 3 * Archaeologist.RAIN + Archaeologist.MAX)
            val drops = arrayListOf(Item(1622, 6)); n.behavior.onDropTableRolled(n, p, drops)
            assertEquals(listOf(1622 to 6, 1624 to 4), drops.map { it.id to it.amount })
            p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES)
        }
        assertTrue(core.game.world.map.zone.impl.WildernessZone.isInZone(p))
    }

    @Test fun theFanaticBurstsDisarmsAndHurts() = player("fanatic", Location.create(2979, 3841, 0)) { p ->
        strong(p)
        boss(EarlyBosses.FANATIC, Location.create(2979, 3846, 0)) { n ->
            p.equipment.replace(Item(4151), 3); p.equipment.replace(Item(1127), 4)
            assertTrue(Fanatic.disarm(p)); assertNull(p.equipment[3]); assertEquals(1, p.inventory.getAmount(4151)); assertNotNull(p.equipment[4])
            assertTrue(Fanatic.disarm(p)); assertNull(p.equipment[4])
            p.equipment.replace(Item(4151), 3); while (p.inventory.freeSlots() > 0) p.inventory.add(Item(379))
            assertFalse(Fanatic.disarm(p), "a full pack keeps it")
            val (hits, worst) = fight(p, n, 300)
            assertTrue(hits > 10, "$hits"); assertTrue(worst in 10..3 * Fanatic.BURST + 2 * Fanatic.MAX, "$worst")
            val drops = arrayListOf(Item(1033)); n.behavior.onDropTableRolled(n, p, drops); assertEquals(listOf(1033, 1035), drops.map { it.id })
        }
    }

    @Test fun theFanaticsOrbsHurtOnlyWhoHeFights() = player("fanatic-one", Location.create(2979, 3841, 0)) { p -> player("fanatic-other", Location.create(2979, 3841, 0)) { q ->
        strong(p); strong(q)
        boss(EarlyBosses.FANATIC, Location.create(2979, 3846, 0)) { n ->
            n.properties.isRetaliating = false; n.isNeverWalks = true
            var hurt = false
            repeat(5) { n.lock(20); Fanatic.burst(n, p); TestUtils.advanceTicks(8, false); hurt = hurt || p.skills.lifepoints < 99; assertEquals(99, q.skills.lifepoints); p.skills.lifepoints = 99 }
            assertTrue(hurt)
        }
    } }

    @Test fun scorpiasCaveHasItsThreeWaysAndHerGuardiansHealHer() = player("scorpia", Location.create(3233, 3940, 0)) { p ->
        strong(p)
        boss(EarlyBosses.SCORPIA, Location.create(3233, 10341, 0)) { n ->
            n.isWalks = false
            for ((mouth, crevice) in Scorpia.WAYS) {
                p.location = Scorpia.landing(mouth, if (mouth.y == 3936) 2 else -1)
                click(p, 59617, "enter"); TestUtils.advanceTicks(3, false)
                assertTrue(p.location.getDistance(crevice) < 6, "$mouth to ${p.location}")
                assertTrue(reaches(p, Location.create(3231, 10340, 0)), "to her from ${p.location}")
                assertTrue(core.game.world.map.zone.impl.WildernessZone.isInZone(p))
                click(p, 59616, "use"); TestUtils.advanceTicks(3, false)
                assertTrue(p.location.getDistance(mouth) < 6, "back to ${p.location}")
            }
            p.location = Location.create(3231, 10342, 0)
            TestUtils.advanceTicks(2, false)
            p.skills.prayerPoints = 99.0
            p.properties.isMultiZone = true; n.properties.isMultiZone = true // a mock player's zones are never entered
            val (hits, worst) = fight(p, n, 200)
            assertTrue(hits > 5, "$hits"); assertTrue(worst <= Scorpia.MAX + Scorpia.POISON, "$worst")
            assertTrue(Scorpia.guards(n).isEmpty())
            n.skills.lifepoints = 100
            n.behavior.beforeDamageReceived(n, p, core.game.node.entity.combat.BattleState(p, n))
            assertTrue(Scorpia.guards(n).isEmpty(), "not at half")
            n.skills.lifepoints = 90
            n.behavior.beforeDamageReceived(n, p, core.game.node.entity.combat.BattleState(p, n))
            assertEquals(2, Scorpia.guards(n).size)
            TestUtils.advanceTicks(10, false)
            assertTrue(n.skills.lifepoints in 90 + 2 * 2 * 8..99 + 8 * 8, "healed to ${n.skills.lifepoints}")
            n.skills.lifepoints = 200
            TestUtils.advanceTicks(30, false)
            assertTrue(Scorpia.guards(n).isEmpty(), "gone with nothing to heal")
        }
    }

    @Test fun theOpenBossesStandAtTheirPlaces() {
        val all = EarlyBossSpawns.spawn()
        try {
            assertEquals(31, all.size)
            for (n in all) assertTrue(RegionManager.isTeleportPermitted(n.location) && !RegionManager.isClipped(n.location), "${n.name} at ${n.location}")
        } finally { for (n in all) { n.isRespawn = false; n.clear() } }
    }

    private fun item(p: Player, id: Int): Item = p.inventory.toArray().first { it != null && it.id == id }!!
    private fun use(p: Player, item: Item, option: String) = assertTrue(InteractionListeners.run(item.id, IntType.ITEM, option, p, item), "$option on ${item.id}")

    @Test fun theBottomlessBucketHoldsOneKindAndAnswersForBuckets() = player("milk", Location.create(3253, 3270, 0)) { p ->
        strong(p)
        p.inventory.add(Item(MilkBucket.EMPTY)); p.inventory.add(Item(1927, 3))
        assertFalse(MilkBucket.count(p, 1927) > 0); assertTrue(MilkBucket.canMilk(p))
        use(p, item(p, MilkBucket.EMPTY), "fill")
        p.getAttribute<(Any) -> Unit>("runscript", null)!!(3)
        pick(p, 1); pick(p, 1)
        assertEquals(3, MilkBucket.count(p, 1927)); assertEquals(3, p.inventory.getAmount(1925)); assertEquals(0, p.inventory.getAmount(1927))
        assertTrue(MilkBucket.milk(p)); assertEquals(4, MilkBucket.count(p, 1927))
        p.inventory.add(Item(1975))
        assertTrue(InteractionListeners.run(Item(1975), item(p, MilkBucket.FILLED), IntType.ITEM, p))
        assertEquals(1, p.inventory.getAmount(1977)); assertEquals(3, MilkBucket.count(p, 1927))
        p.inventory.clear(); p.inventory.add(MilkBucket.holding(2, 1927))
        p.pulseManager.run(content.skill.cooking.DairyChurnPulse(p, Item(1927), content.skill.cooking.DairyProduct.CHEESE, 28))
        TestUtils.advanceTicks(30, false)
        assertEquals(2, p.inventory.getAmount(1985)); assertEquals(0, p.inventory.getAmount(1925)); assertEquals(1, p.inventory.getAmount(MilkBucket.EMPTY))
        p.inventory.clear(); p.inventory.add(MilkBucket.holding(MilkBucket.MAX, 1504))
        val full = item(p, MilkBucket.FILLED)
        assertEquals(MilkBucket.MAX, MilkBucket.uses(full)); assertEquals(1504, MilkBucket.kind(full))
        assertFalse(MilkBucket.canMilk(p)); assertFalse(MilkBucket.isFull(p), "holds another kind")
        assertTrue(MilkBucket.take(p, 1504)); assertEquals(MilkBucket.MAX - 1, MilkBucket.count(p, 1504))
    }

    @Test fun theCowbellRingsChargesAndTeleports() = player("cowbell", Location.create(3222, 3218, 0)) { p ->
        p.savedData.globalData.bossCounters[content.data.BossKillCounter.BRUTUS.ordinal] = 1
        assertFalse(Cowbell.due(p), "Gillie has none for one who never got Brutus's")
        val drops = arrayListOf(Item(Cowbell.EMPTY)); BrutusBehavior().onDropTableRolled(NPC(EarlyBosses.BRUTUS, p.location), p, drops)
        assertEquals(1, drops.size); assertTrue(Cowbell.due(p))
        p.inventory.add(Item(Cowbell.EMPTY)); p.inventory.add(Item(556, 2))
        assertFalse(Cowbell.due(p))
        use(p, item(p, Cowbell.EMPTY), "ring"); p.dialogueInterpreter.close()
        use(p, item(p, Cowbell.EMPTY), "charge")
        p.getAttribute<(Any) -> Unit>("runscript", null)!!(2)
        assertEquals(2, item(p, Cowbell.CHARGED).charge); assertEquals(0, p.inventory.getAmount(556))
        use(p, item(p, Cowbell.CHARGED), "teleport")
        TestUtils.advanceTicks(9, false)
        assertTrue(p.location.getDistance(Location.create(3259, 3276, 0)) < 3, "${p.location}"); assertFalse(p.locks.isMovementLocked)
        use(p, item(p, Cowbell.CHARGED), "uncharge")
        assertEquals(1, p.inventory.getAmount(556)); assertEquals(1, p.inventory.getAmount(Cowbell.EMPTY))
    }

    @Test fun everyBosssUniqueDropSounds() = player("unique-sound", Location.create(3222, 3218, 0)) { p ->
        val sound = content.boss.UniqueDrop.SOUND
        fun drop(npc: Int, item: Int): Int {
            TestUtils.advanceTicks(1, false); sounds(p)
            core.game.node.entity.npc.NPC(npc, p.location).let { it.definition.dropTables.createDrop(Item(item), p, it, p.location) }
            return sounds(p).count { it == sound }
        }
        // every unique on a boss's own table; nothing for the same boss's common drops, nor for a monster that is no boss
        val seen = HashSet<Int>()
        for (npc in content.boss.UniqueDrop.BOSSES) {
            val table = core.cache.def.impl.NPCDefinition.forId(npc).dropTables.table
            val items = (table + table.tertiaryDrops).map { it.id }.toSet()
            for (i in items.filter { it in content.boss.UniqueDrop.ITEMS }) { assertEquals(1, drop(npc, i), "$i of $npc"); seen += i }
            assertEquals(0, drop(npc, 526), "bones of $npc")
        }
        assertEquals(0, drop(54, 11286), "a black dragon is no boss")
        // the rest is handed out by the code: the giants' chests, Barrows, Nex, Jad, the phoenix, the Kalphite King's drygores
        val rest = content.boss.UniqueDrop.ITEMS - seen
        val byCode = setOf(16721, 16723, 6570, 14627, 14626) + (4708..4759) + (16006..16016) + content.boss.kalphiteking.KalphiteKing.DRYGORES.toSet()
        assertEquals(emptySet<Int>(), rest - byCode, "a unique no boss's table or hand-out gives")
        // once a tick, however many; a sound effect of the player's own
        TestUtils.advanceTicks(1, false); sounds(p)
        content.boss.UniqueDrop.got(p, listOf(Item(4708), Item(4710))); content.boss.UniqueDrop.got(p, listOf(Item(4712)))
        assertEquals(1, sounds(p).count { it == sound })
    }

    @Test fun theForgeTakesThreeShardsOfAKind() = player("forge", Location.create(3366, 3936, 0)) { p ->
        val forge = near(p.location, 59624, 3)
        p.inventory.add(Item(16726)); p.inventory.add(Item(16727)); p.inventory.add(Item(16731))
        InteractionListeners.run(Item(16726), forge, IntType.SCENERY, p); TestUtils.advanceTicks(5, false)
        assertEquals(3, p.inventory.itemCount(), "not the whole set")
        p.inventory.add(Item(16728))
        assertTrue(InteractionListeners.run(Item(16728), forge, IntType.SCENERY, p))
        TestUtils.advanceTicks(5, false)
        assertEquals(1, p.inventory.getAmount(16733)); assertEquals(1, p.inventory.getAmount(16731)); assertEquals(2, p.inventory.itemCount())
    }

    /** OSRS's numbers (its wiki, after 29 May 2024): each ward's bonuses, and 2% more magic damage with the malediction ward held. */
    @Test fun theWardsHaveOsrsStatsAndTheMaledictionWardAddsTwoPerCentMagicDamage() = player("wards", Location.create(3222, 3218, 0)) { p ->
        fun hold(id: Int) { p.equipment.replace(Item(id), 5); core.game.container.impl.EquipmentContainer.updateBonuses(p) }
        fun most(modifier: Double) = CombatStyle.MAGIC.swingHandler.calculateHit(p, p, modifier)
        p.skills.setStaticLevel(Skills.DEFENCE, 60); p.skills.updateCombatLevel()
        hold(1201); assertEquals(101, most(100.0))
        hold(16733); assertEquals(101, most(100.0), "the odium ward adds none"); assertEquals(4, p.properties.bonuses[14], "ranged strength")
        assertEquals(listOf(-12, -12, -12, -8, 12, 0, 0, 0, 24, 52), p.properties.bonuses.take(10))
        hold(16732); assertEquals(103, most(100.0), "two per cent of 101")
        assertEquals(listOf(-8, -8, -8, 12, -12, 50, 52, 48, 15, 0), p.properties.bonuses.take(10))
    }

    @Test fun petsFollowOrSneakIntoThePack() = player("pets", Location.create(3222, 3218, 0)) { p ->
        val drops = arrayListOf(Item(526), Item(EarlyPets.BEEF))
        EarlyPets.claim(p, drops)
        assertEquals(1, drops.size); assertEquals(EarlyBosses.BEEF_PET, p.familiarManager.familiar.id); assertEquals(0, p.inventory.itemCount())
        val beef = p.familiarManager.familiar
        for (option in listOf("talk-to", "interact")) { assertTrue(InteractionListeners.run(beef.id, IntType.NPC, option, p, beef)); TestUtils.advanceTicks(3, false); if (option == "interact") pick(p, 2) else p.dialogueInterpreter.close() }
        assertTrue(beef.definition.hasAction("interact")); assertTrue(beef.definition.hasAction("pick-up"))
        EarlyPets.claim(p, arrayListOf(Item(EarlyPets.OFFSPRING)))
        assertEquals(1, p.inventory.getAmount(EarlyPets.OFFSPRING))
        p.familiarManager.dismiss()
        p.inventory.clear(); TestUtils.advanceTicks(2, false)
        EarlyPets.claim(p, arrayListOf(Item(EarlyPets.CHAOS)))
        val jr = p.familiarManager.familiar
        assertEquals(EarlyBosses.CHAOS_PET, jr.id); assertEquals("Chaos Elemental Jr.", jr.name)
        p.familiarManager.dismiss()
    }

    @Test fun slippersSwapAndWornOptionsAreListed() = player("slippers", Location.create(3222, 3218, 0)) { p ->
        p.inventory.add(Item(16738))
        repeat(400) { val s = p.inventory.toArray().first { it != null }!!; if (s.id != 16741) use(p, s, "swap") }
        assertEquals(1, p.inventory.getAmount(16741), "the fourth comes up in time")
        fun worn(id: Int) = content.item.ItemOps.options(id, content.item.ItemOps.WORN)
        assertEquals(listOf("Ring", "Teleport", "Check"), worn(Cowbell.CHARGED)); assertEquals(listOf("Tip"), worn(16734)); assertEquals(listOf("Swap"), worn(16739)); assertEquals(listOf("Check"), worn(EarlyBosses.STAFF))
        for (id in listOf(Cowbell.CHARGED, 16734, 16739, EarlyBosses.STAFF)) for (o in worn(id)) assertNotNull(InteractionListeners.get(id, IntType.ITEM.ordinal, o.lowercase()), "$o on $id")
        assertEquals(16747, content.skill.cooking.CookableItems.forId(16746).cooked)
    }
}
