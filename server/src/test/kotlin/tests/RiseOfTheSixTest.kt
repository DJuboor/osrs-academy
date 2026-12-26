package tests

import TestUtils
import content.minigame.riseofthesix.RiseOfTheSix
import content.minigame.riseofthesix.RiseOfTheSix.Fight
import core.api.setAttribute
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.graves.GraveController
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Rise of the Six (content.minigame.riseofthesix): its places and the brothers' rules. */
class RiseOfTheSixTest {
    companion object { init { TestUtils.preTestSetup(); RiseOfTheSix.Listeners().defineListeners() } } // configure() and the well, portal and chest

    private fun walkable(l: Location) = RegionManager.isTeleportPermitted(l)

    private fun withFight(name: String, body: (Player, Fight) -> Unit) {
        TestUtils.getMockPlayer(name).use { p ->
            p.inventory.add(Item(RiseOfTheSix.TOTEM))
            val f = RiseOfTheSix.enter(p)!!
            try {
                f.join(p)
                p.location = f.local(33, 30)
                f.west = RiseOfTheSix.LAUNCH_WEST
                f.begin()
                body(p, f)
            } finally { f.end() }
        }
    }

    @Test fun theWellTheArenaAndTheTunnelAreWhereTheFightNeedsThem() {
        for (r in listOf(14131, 7716, 7717, 7718)) Region.load(RegionManager.forId(r))
        Assertions.assertTrue(walkable(RiseOfTheSix.OUTSIDE), "beside the well")
        Assertions.assertTrue((3541..3543).none { x -> (3310..3312).any { y -> walkable(Location.create(x, y, 0)) } }, "the well is solid")
        Assertions.assertTrue(walkable(Location.create(3540, 3309, 0)), "and the old well's tile is clear")
        Assertions.assertEquals(RiseOfTheSix.WELL, RegionManager.getObject(Location.create(3541, 3310, 0))?.id, "2013's well stands there")
        Assertions.assertTrue("Jump-in" in core.cache.def.impl.SceneryDefinition.forId(RiseOfTheSix.WELL).options, "with the option the way down listens for")
        Assertions.assertTrue("Enter-graveyard" in core.cache.def.impl.SceneryDefinition.forId(RiseOfTheSix.WELL).options, "and the graveyard's")
        for (y in listOf(0, 64)) {
            for ((x, yy) in listOf(36 to 36, 35 to 30, 36 to 24, 49 to 36, 49 to 30, 48 to 24, 33 to 30, 52 to 30, 37 to 31, 40 to 31, 45 to 31)) // spawns, arrivals, chest, both landings
                Assertions.assertTrue(walkable(Location.create(1920 + x, 2304 + y + yy, 0)), "arena ($x,$yy) +$y")
            Assertions.assertFalse((20..44).any { yy -> walkable(Location.create(1920 + 42, 2304 + y + yy, 0)) }, "the rift is shut but for the portal")
        }
        Assertions.assertTrue(walkable(Location.create(1920 + 20, 2432 + 30, 0)), "the tunnel's start")
        Assertions.assertTrue(walkable(Location.create(1920 + 45, 2432 + 6, 0)), "beside the rope out")
    }

    @Test fun theWayDownTakesOneTotemATeam() {
        TestUtils.getMockPlayer("six-totem").use { p ->
            Assertions.assertNull(RiseOfTheSix.enter(p), "no totem, no way down")
            p.inventory.add(Item(RiseOfTheSix.TOTEM))
            val f = RiseOfTheSix.enter(p)!!
            try { Assertions.assertFalse(p.inventory.contains(RiseOfTheSix.TOTEM, 1), "the totem is spent") } finally { f.end() }
        }
    }

    @Test fun aKillHealsTheOthersFivePerCent() = withFight("six-heal") { _, f ->
        for ((_, n) in f.alive) n.skills.lifepoints = 400
        val ahrim = f.alive.getValue(RiseOfTheSix.AHRIM)
        f.killed(ahrim)
        Assertions.assertEquals(5, f.alive.size)
        Assertions.assertTrue(f.alive.values.all { it.skills.lifepoints == 425 })
    }

    /** Twice 2009's attack speed: each brother's hitpoints twice over, and the heal and the rise by them. */
    @Test fun theirHitpointsAnswerHowFastTheirPlayersAttack() {
        TestUtils.getMockPlayer("six-fast").use { p ->
            p.setAttribute(platform.scaling.Scaling.ATTACK_SPEED, 2.0)
            val f = RiseOfTheSix.open()
            try {
                f.join(p)
                p.location = f.local(33, 30)
                f.west = RiseOfTheSix.LAUNCH_WEST
                f.begin()
                Assertions.assertTrue(f.alive.values.all { it.skills.lifepoints == 1000 && it.skills.maximumLifepoints == 1000 })
                Assertions.assertEquals(16, f.maxHit(f.alive.getValue(RiseOfTheSix.DHAROK)), "whole, he hits as at 2009's speed")
                for ((_, n) in f.alive) n.skills.lifepoints = 400
                f.killed(f.alive.getValue(RiseOfTheSix.KARIL))
                Assertions.assertTrue(f.alive.values.all { it.skills.lifepoints == 450 }, "a twentieth of 1,000")
                f.lastKill = GameWorld.ticks - RiseOfTheSix.REVIVE_TICKS
                f.tick()
                Assertions.assertEquals(500 to 1000, f.alive.getValue(RiseOfTheSix.KARIL).skills.let { it.lifepoints to it.maximumLifepoints })
            } finally { f.end() }
        }
    }

    @Test fun theFallenRiseAtHalfAfterFiftyTicksWithoutAKill() = withFight("six-revive") { _, f ->
        f.killed(f.alive.getValue(RiseOfTheSix.KARIL))
        f.lastKill = GameWorld.ticks - RiseOfTheSix.REVIVE_TICKS
        f.tick()
        Assertions.assertEquals(RiseOfTheSix.HITPOINTS / 2, f.alive.getValue(RiseOfTheSix.KARIL).skills.lifepoints)
        Assertions.assertTrue(f.dead.isEmpty())
    }

    @Test fun dharokSoaksAndAhrimFliesAboveMelee() = withFight("six-soak") { p, f ->
        val dharok = f.alive.getValue(RiseOfTheSix.DHAROK)
        f.dharok(dharok)
        val hit = BattleState(p, dharok).apply { style = CombatStyle.MELEE; estimatedHit = 40 }
        f.damage(dharok, p, hit)
        Assertions.assertEquals(0, hit.estimatedHit)
        Assertions.assertEquals(40, f.soaked)
        val ahrim = f.alive.getValue(RiseOfTheSix.AHRIM)
        f.ahrim(ahrim)
        val melee = BattleState(p, ahrim).apply { style = CombatStyle.MELEE; estimatedHit = 30 }
        f.damage(ahrim, p, melee)
        Assertions.assertEquals(0, melee.estimatedHit)
        val magic = BattleState(p, ahrim).apply { style = CombatStyle.MAGIC; estimatedHit = 30 }
        f.damage(ahrim, p, magic)
        Assertions.assertEquals(15, magic.estimatedHit)
    }

    @Test fun theShadowsDefendAlikeAndDharokHitsHarderAsHeFalls() = withFight("six-dharok") { _, f ->
        for (id in RiseOfTheSix.BROTHERS) {
            val b = core.cache.def.impl.NPCDefinition.forId(id).handlers[core.game.system.config.NPCConfigParser.BONUSES] as IntArray
            Assertions.assertEquals(List(5) { RiseOfTheSix.DEFENCE_BONUS }, b.slice(5..9), "${RiseOfTheSix.name(id)}: one defence in every style")
        }
        val dharok = f.alive.getValue(RiseOfTheSix.DHAROK)
        Assertions.assertEquals(16, f.maxHit(dharok))
        dharok.skills.lifepoints = 1
        Assertions.assertEquals(66, f.maxHit(dharok), "four times as hard at his last")
        f.realmEnds = GameWorld.ticks + 5
        Assertions.assertEquals(132, f.maxHit(dharok), "and double in the shadow realm")
        f.realmEnds = 0
    }

    @Test fun ahrimsSpellsHitNoMoreThanHisMaxHit() = withFight("six-ahrim") { p, f ->
        val ahrim = f.alive.getValue(RiseOfTheSix.AHRIM)
        p.skills.setStaticLevel(core.game.node.entity.skill.Skills.DEFENCE, 1)
        val max = RiseOfTheSix.MAX_HIT.getValue(RiseOfTheSix.AHRIM)
        var top = 0
        repeat(500) {
            val s = BattleState(ahrim, p)
            ahrim.getSwingHandler(true).swing(ahrim, p, s)
            f.attacked(ahrim, s)
            top = maxOf(top, (s.targets ?: arrayOf(s)).maxOf { it.estimatedHit })
        }
        Assertions.assertTrue(top in 1..max, "his spells land, none above $max: $top")
    }

    @Test fun toragHoldsUntilHeIsHitHardEnough() = withFight("six-pin") { p, f ->
        val torag = f.alive.getValue(RiseOfTheSix.TORAG)
        f.torag(torag, p)
        Assertions.assertSame(p, f.pinned)
        Assertions.assertTrue(f.held(p))
        val hit = { n: Int -> BattleState(p, torag).apply { style = CombatStyle.RANGE; estimatedHit = n }.also { f.damage(torag, p, it) } }
        Assertions.assertEquals(0, hit(RiseOfTheSix.PIN_BREAK - 1).estimatedHit, "holding, he feels none of it")
        Assertions.assertSame(p, f.pinned, "one short is not enough")
        hit(1)
        Assertions.assertNull(f.pinned, "alone on his side, the pinned player's own damage frees them")
    }

    @Test fun karilsCloudHurtsMostAtItsMiddle() = withFight("six-dash") { p, f ->
        val heard = ArrayList<Int>()
        val ear = content.boss.BossHitListener { n, who, _, dmg, _, _ -> if (who === p && n.id == RiseOfTheSix.KARIL) heard += dmg }
        content.boss.BossHits.listeners += ear
        try {
            val karil = f.alive.getValue(RiseOfTheSix.KARIL)
            for (off in listOf(0, RiseOfTheSix.DASH_REACH)) {
                karil.location = f.local(30, 30)
                f.karil(karil, p)
                p.location = f.local(30 - off, 30)
                val h = f.hazards.last()
                heard.add(h.damage(p))
                f.hazards.clear()
            }
        } finally { content.boss.BossHits.listeners -= ear }
        Assertions.assertEquals(listOf(RiseOfTheSix.DASH_MAX, RiseOfTheSix.DASH_MIN), heard)
    }

    /** The Hit chance page's chances for a 99 in Torva with Piety: the melee brothers' 65%, Karil's 47%, Ahrim's 89%. */
    @Test fun theBrothersHitATorvaPlayerAsOftenAsIn2013() = withFight("six-accuracy") { p, f ->
        TorvaPlayer.dress(p)
        for ((id, n) in f.alive) {
            val style = when (id) { RiseOfTheSix.AHRIM -> CombatStyle.MAGIC; RiseOfTheSix.KARIL -> CombatStyle.RANGE; else -> CombatStyle.MELEE }
            Assertions.assertEquals(mapOf(CombatStyle.MAGIC to 0.89, CombatStyle.RANGE to 0.47, CombatStyle.MELEE to 0.65).getValue(style), TorvaPlayer.hitBy(n, p, style), 0.02, RiseOfTheSix.name(id))
        }
    }

    @Test fun aBrotherIsFoughtFromHisSideOfTheRift() {
        TestUtils.getMockPlayer("six-west").use { west ->
            TestUtils.getMockPlayer("six-east").use { east ->
                west.inventory.add(Item(RiseOfTheSix.TOTEM))
                val f = RiseOfTheSix.enter(west)!!
                try {
                    f.join(west)
                    f.join(east)
                    west.location = f.local(33, 30)
                    east.location = f.local(52, 30)
                    f.west = RiseOfTheSix.LAUNCH_WEST
                    f.begin()
                    val karil = f.alive.getValue(RiseOfTheSix.KARIL)
                    Assertions.assertFalse(f.reachable(karil, west))
                    Assertions.assertTrue(f.reachable(karil, east))
                    east.location = f.local(36, 30)
                    Assertions.assertTrue(f.reachable(karil, west), "no one on his side: anyone may")
                } finally { f.end() }
            }
        }
    }

    /** The realm moves everyone at their own tick, so a special due with the move waits for it: a brother who leapt to where they had stood was out of reach, and the fight could not be won. */
    @Test fun aSpecialDueAsTheRealmOpensOrShutsFindsThemWhereTheyLand() {
        for (who in listOf("karil", "verac")) withFight("six-shift-$who") { p, f ->
            val realm = { e: Entity -> e.location.y - f.base.y >= 64 }
            val where = { "$who: ${f.alive.values.map { it.name to it.location }}, the player ${p.location}" }
            TestUtils.advanceTicks(2, false) // the join's own move to its arrival first
            p.skills.lifepoints = 100_000 // the brothers' swings meanwhile
            setAttribute(p, RiseOfTheSix.ATTR_NEXT, who)
            f.special("verac") // his soul bind; the smash is his next
            for (id in listOf(RiseOfTheSix.AHRIM, RiseOfTheSix.DHAROK, RiseOfTheSix.GUTHAN)) f.killed(f.alive.getValue(id))
            f.nextSpecial = GameWorld.ticks + 3
            TestUtils.advanceTicks(9, false)
            Assertions.assertTrue(f.inRealm(), "the third kill opens the realm")
            Assertions.assertTrue((f.alive.values + p).all(realm)) { "all in the realm, ${where()}" }
            Assertions.assertNull(f.bound, "a soul bind ends with the floor its tile was marked on")
            f.special(who)
            f.nextSpecial = f.realmEnds
            TestUtils.advanceTicks(f.realmEnds - GameWorld.ticks + 7, false)
            Assertions.assertTrue((f.alive.values + p).none(realm)) { "all out of it, ${where()}" }
        }
    }

    @Test fun thePortalTakesOneAcrossFromEitherSide() = withFight("six-portal") { p, f ->
        val portal = RegionManager.getObject(f.local(41, 30))!!
        Assertions.assertEquals(RiseOfTheSix.PORTAL, portal.id)
        TestUtils.advanceTicks(2, false) // the join's own move to its arrival first
        for ((from, west) in listOf(f.local(48, 30) to false, f.local(36, 30) to true)) {
            p.skills.lifepoints = 10_000 // the brothers' swings meanwhile
            p.location = from
            Assertions.assertTrue(core.game.interaction.InteractionListeners.run(portal.id, core.game.interaction.IntType.SCENERY, "enter", p, portal))
            TestUtils.advanceTicks(10, false)
            Assertions.assertEquals(!west, f.westOf(p.location), "from ${if (west) "west" else "east"} of the rift, through to the other side (${p.location})")
        }
    }

    @Test fun aTeamSharesItsArenaAndAnotherPaysItsOwnTotem() {
        TestUtils.getMockPlayer("six-a").use { a -> TestUtils.getMockPlayer("six-b").use { b -> TestUtils.getMockPlayer("six-c").use { c ->
            val seat = RiseOfTheSix.open()
            a.inventory.add(Item(RiseOfTheSix.TOTEM))
            val f = RiseOfTheSix.enter(a)!!
            try {
                Assertions.assertNull(RiseOfTheSix.enter(c), "a stranger needs a totem of their own")
                for ((x, y) in listOf(a to b, b to a)) x.communication.contacts[y.name] = core.game.system.communication.Contact(y.name)
                Assertions.assertSame(f, RiseOfTheSix.enter(b), "a friend follows without one")
                Assertions.assertTrue(seat.players.isEmpty() && seat.alive.isEmpty(), "an opened arena is no one's but its opener's")
            } finally { f.end(); seat.end() }
        } } }
    }

    @Test fun theSpinAndTheSoakReadAsDangerAndShield() = withFight("six-marks") { p, f ->
        val guthan = f.alive.getValue(RiseOfTheSix.GUTHAN)
        p.location = guthan.location.transform(1, 0, 0)
        f.spin(guthan)
        Assertions.assertTrue(f.marks().any { it.covers(p.location) && it.max == RiseOfTheSix.SPIN_MAX }, "beside a spinning brother")
        val dharok = f.alive.getValue(RiseOfTheSix.DHAROK)
        Assertions.assertFalse(f.shielded(dharok))
        f.dharok(dharok)
        Assertions.assertTrue(f.shielded(dharok), "soaking")
    }

    @Test fun guthansSpearIsHeardAsItHits() = withFight("six-heard") { p, f ->
        val heard = ArrayList<Int>()
        val ear = content.boss.BossHitListener { n, who, _, dmg, _, _ -> if (who === p && n.id == RiseOfTheSix.GUTHAN) heard += dmg }
        content.boss.BossHits.listeners += ear
        try {
            p.location = f.local(30, 30)
            f.guthan(f.alive.getValue(RiseOfTheSix.GUTHAN))
            Assertions.assertSame(p, f.speared)
            f.tick()
            Assertions.assertEquals(listOf(RiseOfTheSix.SPEAR_TICK), heard)
        } finally { content.boss.BossHits.listeners -= ear }
    }

    @Test fun theBarrowsChestGivesTheTotem() {
        TestUtils.getMockPlayer("six-chest-totem").use { p ->
            for (i in 0..5) p.savedData.activityData.barrowBrothers[i] = true
            core.tools.RandomFunction.RANDOM.setSeed(5)
            var totems = 0
            repeat(40) {
                content.minigame.barrows.RewardChest.reward(p)
                totems += p.inventory.getAmount(RiseOfTheSix.TOTEM)
                p.inventory.clear()
            }
            Assertions.assertTrue(totems in 15..140, "1-5 at 1 in 14 a roll, seven rolls a chest: $totems in 40 chests")
        }
    }

    @Test fun aDeathInTheArenaLeavesItsGraveInTheGraveyardAndASeatsIsSafe() {
        TestUtils.getMockPlayer("six-dies", rights = Rights.REGULAR_PLAYER).use { p -> TestUtils.getMockPlayer("six-seat-dies", rights = Rights.REGULAR_PLAYER).use { q ->
            p.inventory.add(Item(RiseOfTheSix.TOTEM))
            val f = RiseOfTheSix.enter(p)!!
            val seat = RiseOfTheSix.open()
            try {
                seat.join(q)
                f.join(p)
                TestUtils.advanceTicks(1, false)
                p.location = f.local(33, 30); q.location = seat.local(33, 30)
                for (x in listOf(p, q)) repeat(4) { x.inventory.add(Item(Items.ABYSSAL_WHIP_4151)) }
                p.finalizeDeath(NPC(1, p.location))
                Assertions.assertEquals(3, p.inventory.getAmount(Items.ABYSSAL_WHIP_4151), "an ordinary death: three kept")
                Assertions.assertEquals(f.dungeon!!.grave, GraveController.activeGraves[p.details.uid]?.location, "the grave in the team's graveyard, not in the arena")
                Assertions.assertNotEquals(RiseOfTheSix.OUTSIDE, p.properties.teleportLocation, "the player wakes where they respawn")
                q.finalizeDeath(NPC(1, q.location))
                Assertions.assertEquals(4, q.inventory.getAmount(Items.ABYSSAL_WHIP_4151), "an RL seat's death is safe")
                Assertions.assertEquals(RiseOfTheSix.OUTSIDE, q.properties.teleportLocation)
            } finally { f.end(); seat.end(); GraveController.activeGraves[p.details.uid]?.collapse() }
        } }
    }

    /**
     * The way in, as 2013's: the well drops the team at the corridor's rope, a pressure pad passes a player through its
     * barrier into the arena and the brothers rise five ticks later; a death leaves its grave in the graveyard, which the
     * well's Enter-graveyard reaches without a totem; and when the instance ends (its last player gone) the grave stands
     * again by the well, its time and items kept, so it outlives the instance.
     */
    @Test fun theGraveOutlivesTheInstance() {
        TestUtils.getMockPlayer("six-grave-stays", rights = Rights.REGULAR_PLAYER).use { p ->
            p.inventory.add(Item(RiseOfTheSix.TOTEM))
            val f = RiseOfTheSix.enter(p)!!
            try {
                val d = f.dungeon!!
                Assertions.assertTrue(p in f.below && p !in f.players, "down the well into the dungeon, not the arena")
                p.location = d.pads.entries.first { it.value }.key // on a pad of the west barrier
                TestUtils.advanceTicks(1, false)
                Assertions.assertTrue(p in f.players && p !in f.below, "the pad lets them through")
                p.location = f.local(33, 30)
                TestUtils.advanceTicks(6, false)
                Assertions.assertTrue(f.started, "the brothers rise")
                repeat(4) { p.inventory.add(Item(Items.ABYSSAL_WHIP_4151)) }
                p.finalizeDeath(NPC(1, p.location))
                val dead = GraveController.activeGraves[p.details.uid]
                Assertions.assertEquals(d.grave, dead?.location, "the grave in the graveyard")
                Assertions.assertTrue(RiseOfTheSix.inGraveyard(dead!!.location))
                p.location = RiseOfTheSix.OUTSIDE // out of the arena, as a respawn puts them
                Assertions.assertSame(f, RiseOfTheSix.graveyard(p), "the well's Enter-graveyard leads to it")
                Assertions.assertTrue(p in f.below)
                p.location = RiseOfTheSix.OUTSIDE // and they climb out again
                TestUtils.advanceTicks(2, false)
                Assertions.assertTrue(f.over, "nobody in it: the instance ends")
                val grave = GraveController.activeGraves[p.details.uid]
                Assertions.assertTrue(grave != null && grave.isActive, "the grave still stands")
                Assertions.assertEquals(RiseOfTheSix.OUTSIDE, grave!!.location, "by the well")
                Assertions.assertTrue(grave.ticksRemaining in 1 until dead.ticksRemaining + 1 && grave.ticksRemaining > dead.ticksRemaining - 10, "its time kept")
                Assertions.assertTrue(grave.getItems().size == dead.getItems().size && grave.getItems().all { !it.isRemoved && it.location == RiseOfTheSix.OUTSIDE }, "its items with it")
                Assertions.assertTrue(dead.getItems().none { it in core.game.node.item.GroundItemManager.getItems() }, "none left in the graveyard")
            } finally { f.end(); GraveController.activeGraves[p.details.uid]?.collapse() }
        }
    }

    /**
     * An ended instance gives its copies back: after lairs, seats' fights and a team's fight (its corridor and graveyard
     * with it) end and their players are out, RegionManager holds none of their copies.
     */
    @Test fun endedInstancesLeaveNoCopiesBehind() {
        val before = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<core.game.world.map.Region, Boolean>())
        before += core.game.world.map.RegionManager.regionCache.values
        TestUtils.getMockPlayer("six-copies").use { p ->
            val lairs = (1..3).map { content.boss.kalphiteking.KalphiteKing.open() }
            val seats = (1..3).map { RiseOfTheSix.open() }
            p.inventory.add(Item(RiseOfTheSix.TOTEM))
            val team = RiseOfTheSix.enter(p)!!
            p.location = team.dungeon!!.start // at the corridor's rope (a test's player is not moved by the teleport)
            val made = core.game.world.map.RegionManager.regionCache.values.filter { it is core.game.world.map.build.DynamicRegion && it !in before } // copies, not the templates they load
            Assertions.assertTrue(made.any { it.id == team.dungeon!!.graveyard.id } && made.size >= 3 * 2 + 3, "the copies are made (${made.size})")
            lairs.forEach { it.end() }; seats.forEach { it.end() }
            TestUtils.advanceTicks(2, false)
            Assertions.assertTrue(made.any { core.game.world.map.RegionManager.regionCache[it.id] === it }, "the team's copies stand while its player is in them")
            p.location = RiseOfTheSix.OUTSIDE // out of the dungeon: the fight ends itself
            TestUtils.advanceTicks(3, false)
            Assertions.assertTrue(team.over)
            val left = made.filter { core.game.world.map.RegionManager.regionCache[it.id] === it }
            Assertions.assertTrue(left.isEmpty(), "no copy of an ended instance stays: ${left.map { it.id }}")
        }
    }

    @Test fun aLogoutLandsByTheWellAndTheLastOneOutEndsTheFight() {
        TestUtils.getMockPlayer("six-out-a").use { a -> TestUtils.getMockPlayer("six-out-b").use { b ->
            for ((x, y) in listOf(a to b, b to a)) x.communication.contacts[y.name] = core.game.system.communication.Contact(y.name)
            a.inventory.add(Item(RiseOfTheSix.TOTEM))
            val f = RiseOfTheSix.enter(a)!!
            try {
                Assertions.assertSame(f, RiseOfTheSix.enter(b))
                f.join(a); f.join(b) // as their pads do
                a.location = f.local(33, 30); b.location = f.local(52, 30)
                TestUtils.advanceTicks(6, false)
                Assertions.assertTrue(f.started)
                a.logoutListeners.values.toList().forEach { it(a) } // as Player.finishClear, before the logout's save
                Assertions.assertEquals(RiseOfTheSix.OUTSIDE, a.location, "saved by the well, so a relog lands there")
                Assertions.assertNull(RiseOfTheSix.fight(a))
                Assertions.assertFalse(f.over, "the team fights on")
                b.location = RiseOfTheSix.OUTSIDE
                TestUtils.advanceTicks(2, false)
                Assertions.assertTrue(f.over, "nobody in it: the fight ends")
                Assertions.assertNull(RiseOfTheSix.fight(b))
            } finally { f.end() }
        } }
    }

    @Test fun itIsListedInTheGroupFinderWithItsWayIn() {
        val a = content.system.groupfinder.Activities.get("rots")!!
        Assertions.assertEquals(content.system.groupfinder.Activities.BOSSES, a.tab)
        Assertions.assertEquals(RiseOfTheSix.OUTSIDE, a.at)
    }

    @Test fun eachDayPutsItsOwnThreeWestOfTheRift() {
        val days = (0L until 30L).map { RiseOfTheSix.west(it) }
        for (w in days) Assertions.assertTrue(w.size == 3 && w.toSet().size == 3 && w.all { it in RiseOfTheSix.BROTHERS })
        Assertions.assertEquals(RiseOfTheSix.west(7), RiseOfTheSix.west(7), "a day's sides hold all day")
        Assertions.assertTrue(days.map { it.toSet() }.toSet().size > 5, "and change from day to day")
        val f = RiseOfTheSix.open()
        try {
            f.west = listOf(RiseOfTheSix.KARIL, RiseOfTheSix.VERAC, RiseOfTheSix.AHRIM)
            f.begin()
            for (id in RiseOfTheSix.BROTHERS) Assertions.assertEquals(id in f.west, f.westOf(f.alive.getValue(id).location), RiseOfTheSix.name(id))
        } finally { f.end() }
    }

    @Test fun theChestRollsFourTimesAndTheSixthKillLeavesIt() = withFight("six-chest") { p, f ->
        for (id in RiseOfTheSix.BROTHERS) f.killed(f.alive.getValue(id))
        Assertions.assertTrue(f.over)
        Assertions.assertNotNull(f.chest)
        f.open(p)
        val loot = f.loot.getValue(p)
        Assertions.assertEquals(RiseOfTheSix.ROLLS + 2, loot.size)
        Assertions.assertTrue(loot[RiseOfTheSix.ROLLS].id in setOf(12159, 12160, 12163) && loot[RiseOfTheSix.ROLLS].amount == 4, "four charms")
        Assertions.assertTrue(loot.last().id == content.item.tier90.Tier90.UNSTABLE_ENERGY && loot.last().amount in 1..2, "and 1-2 unstable malevolent energy")
        Assertions.assertTrue(f.tunnel!!.players.contains(p))
    }

    /** The chest's rolls are 2013's table: noted stacks of its commons and now and then a kiteshield; no coins, runes or Barrows armour. */
    @Test fun theChestRollsTwoThousandThirteensTable() {
        val commons = setOf(1128, 1514, 1748, 9342, 1392, 452, 218, 2486, 5316, 5303, core.cache.def.impl.ItemDefinition.forId(16528).noteId)
        fun rolls(n: Int, oneIn: Int) = try {
            platform.scaling.Preset.apply(com.moandjiezana.toml.Toml().read("[world]\nkiteshield_one_in = $oneIn"))
            (1..n).map { RiseOfTheSix.roll() }
        } finally { platform.scaling.Preset.apply(core.game.system.config.ServerConfigParser.tomlData!!) }
        val rolls = rolls(2000, 45)
        val off = rolls.filter { it.id !in commons && it.id !in RiseOfTheSix.REWARDS }.map { it.id }.distinct()
        Assertions.assertEquals(emptyList<Int>(), off, "every roll is on 2013's table")
        val shields = rolls.count { it.id in RiseOfTheSix.REWARDS }
        Assertions.assertTrue(shields in 15..80, "a kiteshield about one roll in 45 ($shields in 2000)")
        val rare = rolls(20_000, 320).count { it.id in RiseOfTheSix.REWARDS }
        Assertions.assertTrue(rare in 30..100, "a kiteshield as rare as the world's dial says ($rare in 20000 at 1 in 320)")
        Assertions.assertTrue(rolls.filter { it.id == 1514 }.all { it.amount in 190..210 }, "magic logs 190-210, noted")
    }

    /**
     * The brothers are 2013's models on 530's skeleton (tools/cache's RiseOfTheSix.kt): a face across two labels is
     * pulled apart when they move apart (a robe panel drawn out to the staff hand), so each face of the body lies wholly
     * on one label, and the weapon (each brother's one: Torag's a two-handed hammer) wholly on the held weapon's (50),
     * none of the body on it.
     */
    @Test fun theBrothersMoveInRigidPiecesTheWeaponInTheHand() {
        for (id in RiseOfTheSix.BROTHERS) {
            val name = RiseOfTheSix.name(id)
            val (body, weapon) = core.cache.def.impl.NPCDefinition.forId(id).anIntArray868.map(::labelledFaces)
            Assertions.assertEquals(0, body.count { it.toSet().size > 1 }, "$name: body faces across two labels")
            Assertions.assertTrue(body.none { 50 in it }, "$name: body on the weapon's label")
            Assertions.assertEquals(setOf(50), weapon.flatten().toSet(), "$name: the weapon's labels")
        }
    }

    /** Model [id]'s faces as their corners' vertex labels (RT4's new format, untextured, as tools/cache writes it). */
    private fun labelledFaces(id: Int): List<List<Int>> {
        val b = core.cache.Cache.getIndexes()[7].getFileData(id, 0)
        fun u8(i: Int) = b[i].toInt() and 0xff
        fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
        Assertions.assertTrue(u8(b.size - 2) == 0xff && u8(b.size - 1) == 0xff, "model $id: the new format")
        val f = b.size - 23
        val (vertices, faces) = u16(f) to u16(f + 2)
        Assertions.assertTrue(u8(f + 4) == 0 && u8(f + 9) == 0 && u8(f + 10) == 1, "model $id: untextured, labelled")
        // vertex flags, render types, face index types, priorities, face labels, vertex labels, alphas, face indices
        var at = vertices + (if (u8(f + 5) == 1) faces else 0)
        val types = at; at += faces
        if (u8(f + 6) == 255) at += faces
        if (u8(f + 8) == 1) at += faces
        val labels = at; at += vertices
        if (u8(f + 7) == 1) at += faces
        var last = 0
        fun next(): Int { val v = if (u8(at) < 128) u8(at++) - 64 else u16(at).also { at += 2 } - 49152; last += v; return last }
        var (x, y, z) = Triple(0, 0, 0)
        return List(faces) { i ->
            when (u8(types + i)) {
                1 -> { x = next(); y = next(); z = next() }
                2 -> { y = z; z = next() }
                3 -> { x = z; z = next() }
                else -> { x = y.also { y = x }; z = next() }
            }
            listOf(x, y, z).map { u8(labels + it) }
        }
    }
}
