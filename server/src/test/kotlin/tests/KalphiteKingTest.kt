package tests

import TestUtils
import content.boss.kalphiteking.KalphiteKing
import content.boss.kalphiteking.KalphiteKing.Move
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.graves.GraveController
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.NPCConfigParser
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Kalphite King (content.boss.kalphiteking): his places, stances and specials. */
class KalphiteKingTest {
    companion object { init { TestUtils.preTestSetup(); KalphiteKing.configure() } }

    @Test fun replayCastsUseTheExileRigAndNeverOverrideDeath() {
        Assertions.assertEquals(11439, KalphiteKing.replayAnimation(KalphiteKing.MARAUDER, "attack", false))
        Assertions.assertEquals(11430, KalphiteKing.replayAnimation(KalphiteKing.MARAUDER, "attack", true))
        Assertions.assertEquals(11406, KalphiteKing.replayAnimation(KalphiteKing.RANGED, "attack", false))
        Assertions.assertEquals(11419, KalphiteKing.replayAnimation(KalphiteKing.RANGED, "attack", true))
    }

    private fun walkable(l: Location) = RegionManager.isTeleportPermitted(l)

    @Test fun theWayInIsASpikeInTheDesertAndAHiveBelow() {
        for (r in listOf(12844, 7714, 7715)) Region.load(RegionManager.forId(r))
        Assertions.assertTrue(walkable(KalphiteKing.OUTSIDE), "the tile south of the spike")
        Assertions.assertFalse(walkable(Location.create(3222, 2870, 0)), "the spike is solid")
        Assertions.assertTrue(walkable(KalphiteKing.HIVE_ARRIVE), "beside the hive's ramp")
        Assertions.assertTrue(walkable(KalphiteKing.HIVE_TUNNEL_SIDE), "beside the King's pit")
        Assertions.assertTrue(walkable(KalphiteKing.LAIR_ARRIVE), "the lair's rope foot")
        val k = KalphiteKing.KING_SPAWN
        Assertions.assertTrue((0..4).all { dx -> (0..4).all { dy -> walkable(k.transform(dx, dy, 0)) } }, "the King's 5x5")
    }

    /** The whole way: the spire down into the hive, the tunnel through its wall, the pit down to the King, his tunnel back out and the ramp up. */
    @Test fun theWayRunsFromTheSpireDownToTheKingAndBackOut() {
        for (r in listOf(12844, 7714, 7715)) Region.load(RegionManager.forId(r))
        KalphiteKing.Listeners().defineListeners()
        fun click(p: Player, id: Int, option: String, at: Location) {
            val loc = RegionManager.getObject(at)
            Assertions.assertEquals(id, loc?.id, "the loc at $at")
            Assertions.assertTrue(loc!!.definition.hasAction(option), "$id offers $option")
            // its handler as it runs once the player has walked up (a mock player is not ticked, so its walk and teleports are done here)
            Assertions.assertTrue(InteractionListeners.get(id, IntType.SCENERY.ordinal, option)!!.invoke(p, loc), "$id's $option is wired")
            TestUtils.advanceTicks(1, false)
            p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
        }
        fun walks(from: Location, to: Location) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }
        TestUtils.getMockPlayer("kk-way").use { p ->
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 99 // the guardians round the pit bite
            p.location = KalphiteKing.OUTSIDE
            click(p, KalphiteKing.SPIKE, "enter", Location.create(3222, 2870, 0))
            Assertions.assertEquals(KalphiteKing.HIVE_ARRIVE, p.location, "down the spire, beside the ramp")
            Assertions.assertTrue(walks(p.location, KalphiteKing.SQUEEZE_WEST), "a walk from the ramp to the wall's tunnel")
            p.location = KalphiteKing.SQUEEZE_WEST
            click(p, KalphiteKing.HIVE_SQUEEZE, "squeeze-through", Location.create(1938, 2234, 0))
            Assertions.assertEquals(KalphiteKing.SQUEEZE_EAST, p.location, "through the wall to the pit's cave")
            Assertions.assertTrue(walks(p.location, KalphiteKing.HIVE_TUNNEL_SIDE), "a walk on to the pit")
            p.location = KalphiteKing.HIVE_TUNNEL_SIDE
            click(p, KalphiteKing.HIVE_PIT, "enter", Location.create(1945, 2233, 0))
            val lair = KalphiteKing.lair(p)
            Assertions.assertNotNull(lair, "down the pit: a lair")
            try {
                Assertions.assertEquals(lair!!.local(KalphiteKing.LAIR_ARRIVE), p.location, "inside, north of his tunnel")
                click(p, KalphiteKing.LAIR_EXIT, "exit", lair.local(1948, 2253))
            } finally { lair?.end() }
            Assertions.assertEquals(KalphiteKing.HIVE_TUNNEL_SIDE, p.location, "out by his tunnel, beside the pit")
            Assertions.assertNull(KalphiteKing.lair(p), "and out of the lair")
            p.location = KalphiteKing.SQUEEZE_EAST
            click(p, KalphiteKing.HIVE_SQUEEZE, "squeeze-through", Location.create(1938, 2234, 0))
            Assertions.assertEquals(KalphiteKing.SQUEEZE_WEST, p.location, "back through the wall")
            click(p, KalphiteKing.HIVE_EXIT, "climb-up", Location.create(1920, 2233, 0))
            Assertions.assertEquals(KalphiteKing.OUTSIDE, p.location, "and up the ramp to the desert")
        }
    }

    /** The hive's small obelisk (2013's loc 58904) is taken by the obelisks' own handler, by its option's name. */
    @Test fun theHivesSmallObeliskRenewsSummoningPoints() {
        Region.load(RegionManager.forId(7714))
        content.skill.summoning.ObeliskOptionPlugin().newInstance(null)
        val obelisk = RegionManager.getObject(Location.create(1934, 2237, 0))
        Assertions.assertEquals(58904, obelisk?.id, "the small obelisk")
        Assertions.assertTrue(obelisk!!.definition.hasAction("renew-points"))
        TestUtils.getMockPlayer("kk-obelisk").use { p ->
            p.skills.setStaticLevel(Skills.SUMMONING, 99)
            p.skills.setLevel(Skills.SUMMONING, 10)
            Assertions.assertTrue(SceneryDefinition.getOptionHandler(58904, "renew-points").handle(p, obelisk, "renew-points"))
            Assertions.assertEquals(99, p.skills.getLevel(Skills.SUMMONING), "renewed")
        }
    }

    @Test fun eachStanceIsWeakToItsOwnStyle() {
        fun bonuses(id: Int) = NPCDefinition.forId(id).handlers[NPCConfigParser.BONUSES] as IntArray
        Assertions.assertEquals(40, bonuses(KalphiteKing.MELEE)[8], "melee: magic")
        Assertions.assertEquals(40, bonuses(KalphiteKing.RANGED)[5], "ranged: stab")
        Assertions.assertEquals(40, bonuses(KalphiteKing.MAGIC)[9], "magic: ranged")
        for (id in KalphiteKing.STANCES) Assertions.assertEquals(KalphiteKing.HITPOINTS, NPCDefinition.forId(id).handlers[NPCConfigParser.LIFEPOINTS])
    }

    /** The Hit chance page's chances for a 99 in Torva with Piety: 62% in melee, 45% ranged, 85% by magic, his marauders' 79%. */
    @Test fun heHitsATorvaPlayerAsOftenAsIn2013() {
        TestUtils.getMockPlayer("kk-accuracy").use { p ->
            TorvaPlayer.dress(p)
            val at = Location.create(3200, 3200, 0)
            for ((id, style, want) in listOf(Triple(KalphiteKing.MELEE, CombatStyle.MELEE, 0.62), Triple(KalphiteKing.RANGED, CombatStyle.RANGE, 0.45),
                Triple(KalphiteKing.MAGIC, CombatStyle.MAGIC, 0.85), Triple(KalphiteKing.MARAUDER, CombatStyle.MAGIC, 0.79)))
                Assertions.assertEquals(want, TorvaPlayer.hitBy(NPC.create(id, at).also { it.initConfig(); it.configure() }, p, style), 0.02, "$style")
        }
    }

    @Test fun aPlayerAloneTurnsTheGoosBlowWithTheirOwnPrayer() {
        TestUtils.getMockPlayer("kk-alone").use { p ->
            val lair = KalphiteKing.open()
            val heard = ArrayList<Int>()
            val ear = content.boss.BossHitListener { _, who, _, dmg, _, max -> if (who === p && max == KalphiteKing.GOO_IMPALE) heard += dmg }
            content.boss.BossHits.listeners += ear
            try {
                lair.join(p)
                lair.begin()
                p.location = lair.local(KalphiteKing.LAIR_ARRIVE)
                p.skills.setStaticLevel(core.game.node.entity.skill.Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
                for (pray in listOf(true, false)) {
                    if (p.prayer.get(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE) != pray) p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE)
                    lair.goo = p
                    lair.gooEnds = core.game.world.GameWorld.ticks
                    lair.tick()
                }
                Assertions.assertEquals(listOf(0, KalphiteKing.GOO_IMPALE), heard)
            } finally { content.boss.BossHits.listeners -= ear; lair.end() }
        }
    }

    /** Two players stood together take both their orbs; one's pair of Wild magic is one burst. */
    @Test fun everyOrbThatCatchesAPlayerHitsThem() {
        TestUtils.getMockPlayer("kk-orb").use { p -> TestUtils.getMockPlayer("kk-orb2").use { q ->
            val lair = KalphiteKing.open()
            val heard = ArrayList<Int>()
            val ear = content.boss.BossHitListener { _, who, _, _, _, max -> if (who === p) heard += max }
            content.boss.BossHits.listeners += ear
            try {
                lair.join(p); lair.join(q)
                lair.begin()
                for (x in listOf(p, q)) { x.location = lair.local(KalphiteKing.LAIR_ARRIVE); x.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99); x.skills.lifepoints = 99 }
                lair.act(Move.WRACK)
                TestUtils.advanceTicks(KalphiteKing.ORB_TICKS, false); lair.tick()
                Assertions.assertEquals(listOf(KalphiteKing.ORB_MAX, KalphiteKing.ORB_MAX), heard, "both orbs")
                heard.clear()
                p.skills.lifepoints = 99
                q.location = p.location.transform(0, 12, 0)
                lair.act(Move.WILD)
                TestUtils.advanceTicks(KalphiteKing.ORB_TICKS, false); lair.tick()
                Assertions.assertEquals(listOf(KalphiteKing.WILD_MAX), heard, "the pair on their own tile, once")
            } finally { content.boss.BossHits.listeners -= ear; lair.end() }
        } }
    }

    @Test fun eachStanceRunsTwoThousandThirteensRotation() {
        Assertions.assertEquals(Move.GOO, KalphiteKing.ROTATION.getValue(KalphiteKing.MELEE).last(), "melee ends on Beetlejuice")
        Assertions.assertEquals(Move.DIG, KalphiteKing.ROTATION.getValue(KalphiteKing.RANGED).last(), "ranged on Dig")
        Assertions.assertEquals(Move.CHARGE, KalphiteKing.ROTATION.getValue(KalphiteKing.MAGIC).last(), "magic on Charge")
        Assertions.assertFalse(Move.DIG in KalphiteKing.ROTATION.getValue(KalphiteKing.MELEE), "no dig in melee")
    }

    @Test fun theTeamDrawsHimOffTheGooAndTheGreenAuraHealsHim() {
        TestUtils.getMockPlayer("kk-goo").use { p -> TestUtils.getMockPlayer("kk-goo2").use { q ->
            val lair = KalphiteKing.open()
            try {
                lair.join(p); lair.join(q)
                lair.begin()
                val k = lair.king!!
                lair.goo = p
                repeat(KalphiteKing.GOO_SWINGS) { lair.damaged(p, 0) }
                Assertions.assertSame(p, lair.goo, "the stuck player's own swings don't count")
                repeat(KalphiteKing.GOO_SWINGS - 1) { lair.damaged(q, 0) }
                Assertions.assertSame(p, lair.goo, "one short is not enough")
                q.skills.setStaticLevel(core.game.node.entity.skill.Skills.PRAYER, 99); q.skills.prayerPoints = 99.0
                q.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE)
                lair.damaged(q, 0)
                Assertions.assertNull(lair.goo, "a teammate's swings, hit or miss, break it")
                TestUtils.advanceTicks(2, false)
                Assertions.assertTrue(q.skills.lifepoints > 0, "and Protect from Melee turns his blow")
                k.skills.lifepoints = 1000
                lair.aura(KalphiteKing.AURA_GREEN)
                lair.damaged(q, 40)
                Assertions.assertEquals(1030, k.skills.lifepoints, "75% of 40")
            } finally { lair.end() }
        } }
    }

    /** Twice 2009's attack speed: his hitpoints twice over through a change of stance, and so all that goes by them. */
    @Test fun hisHitpointsAnswerHowFastHisPlayersAttack() {
        TestUtils.getMockPlayer("kk-fast").use { p ->
            p.setAttribute(platform.scaling.Scaling.ATTACK_SPEED, 2.0)
            val lair = KalphiteKing.open()
            try {
                lair.join(p)
                lair.begin()
                p.location = lair.local(KalphiteKing.LAIR_ARRIVE)
                val k = lair.king!!
                Assertions.assertEquals(5200 to 5200, k.skills.lifepoints to k.skills.maximumLifepoints)
                k.skills.lifepoints = 4000
                lair.switch(KalphiteKing.STANCES.first { it != lair.stance })
                TestUtils.advanceTicks(3, false)
                Assertions.assertEquals(4000 to 5200, k.skills.lifepoints to k.skills.maximumLifepoints, "the new stance's maximum is his own")
                lair.marauders()
                Assertions.assertTrue(lair.marauders.all { it.skills.lifepoints == 2 * KalphiteKing.MARAUDER_HP })
                k.skills.lifepoints = 2 * KalphiteKing.REVIVE_BELOW
                Assertions.assertTrue((1..200).any { lair.cheatsDeath(1000) }, "low enough to cheat death")
                Assertions.assertEquals(2 * KalphiteKing.REVIVE_TO, k.skills.lifepoints)
            } finally { lair.end() }
        }
    }

    @Test fun marauderWavesComeFiveThenTen() {
        TestUtils.getMockPlayer("kk-marauders").use { p ->
            val lair = KalphiteKing.enter(p)
            try {
                lair.begin()
                p.location = lair.local(KalphiteKing.LAIR_ARRIVE)
                lair.act(Move.MARAUDERS)
                Assertions.assertEquals(5, lair.marauders.size)
                Assertions.assertTrue(lair.marauders.all { it.id == KalphiteKing.MARAUDER && it.skills.lifepoints == KalphiteKing.MARAUDER_HP })
                Assertions.assertEquals(1, lair.waves)
                lair.act(Move.MARAUDERS)
                Assertions.assertEquals(15, lair.marauders.size, "then ten")
            } finally { lair.end() }
        }
    }

    @Test fun heCheatsDeathOnlyLowAndOnlyOnce() {
        TestUtils.getMockPlayer("kk-revive").use { p ->
            val lair = KalphiteKing.enter(p)
            try {
                lair.begin()
                val k = lair.king!!
                k.skills.lifepoints = 400
                repeat(100) { Assertions.assertFalse(lair.cheatsDeath(500), "never above 300") }
                k.skills.lifepoints = 200
                Assertions.assertTrue((1..200).any { lair.cheatsDeath(500) })
                Assertions.assertEquals(KalphiteKing.REVIVE_TO, k.skills.lifepoints)
                k.skills.lifepoints = 200
                repeat(100) { Assertions.assertFalse(lair.cheatsDeath(500), "once a fight") }
            } finally { lair.end() }
        }
    }

    @Test fun aTeamSharesItsLairAndAnotherGetsItsOwn() {
        TestUtils.getMockPlayer("kk-a").use { a -> TestUtils.getMockPlayer("kk-b").use { b -> TestUtils.getMockPlayer("kk-c").use { c ->
            val seat = KalphiteKing.open()
            val lair = KalphiteKing.enter(a)
            val other = KalphiteKing.enter(c)
            try {
                Assertions.assertNotSame(lair, other, "a stranger gets a lair of their own")
                for ((x, y) in listOf(a to b, b to a)) x.communication.contacts[y.name] = core.game.system.communication.Contact(y.name)
                Assertions.assertSame(lair, KalphiteKing.enter(b), "a friend joins")
                Assertions.assertTrue(seat.players.isEmpty() && seat.king == null, "an opened lair is no one's but its opener's")
            } finally { lair.end(); other.end(); seat.end() }
        } } }
    }

    @Test fun theFloorsDangersAndWhatHoldsOrShieldsReadAsOne() {
        TestUtils.getMockPlayer("kk-marks").use { p ->
            val lair = KalphiteKing.open()
            try {
                lair.join(p)
                lair.begin()
                p.location = lair.local(KalphiteKing.LAIR_ARRIVE)
                lair.act(Move.WRACK)
                val orb = lair.marks().single()
                Assertions.assertTrue(orb.covers(p.location) && orb.radius == 2 && orb.max == KalphiteKing.ORB_MAX)
                lair.goo = p
                Assertions.assertTrue(lair.held(p))
                Assertions.assertFalse(lair.shielded(lair.king!!))
                lair.aura(KalphiteKing.AURA_GREEN)
                Assertions.assertTrue(lair.shielded(lair.king!!), "the green aura")
            } finally { lair.end() }
        }
    }

    @Test fun everyHitHeRollsIsHeardBeforeItLands() {
        TestUtils.getMockPlayer("kk-heard").use { p ->
            val lair = KalphiteKing.open()
            val heard = ArrayList<Triple<core.game.node.entity.combat.CombatStyle?, Int, Int>>()
            val ear = content.boss.BossHitListener { _, who, style, _, _, max -> if (who === p) heard += Triple(style, max, 0) }
            content.boss.BossHits.listeners += ear
            try {
                lair.join(p)
                lair.begin()
                p.location = lair.local(KalphiteKing.LAIR_ARRIVE)
                lair.act(Move.RANGED)
                Assertions.assertEquals(listOf(Triple(core.game.node.entity.combat.CombatStyle.RANGE, KalphiteKing.RANGED_MAX, 0)), heard)
            } finally { content.boss.BossHits.listeners -= ear; lair.end() }
        }
    }

    /** The agents' hit events name who dealt the damage: the King's own hits (manualHit) never set the combat pulse's attacker, so they named the guardian last fought. */
    @Test fun everyoneWhoHitHimRollsHisTableWithADrygoreByShare() {
        TestUtils.getMockPlayer("kk-loot-a").use { a -> TestUtils.getMockPlayer("kk-loot-b").use { b -> TestUtils.getMockPlayer("kk-loot-c").use { c ->
            val lair = KalphiteKing.open()
            try {
                for (p in listOf(a, b, c)) lair.join(p)
                lair.begin()
                val k = lair.king!!
                k.behavior = KalphiteKing.Behavior() // as ClassScanner registers it
                k.impactHandler.playerImpactLog[a.details.uid] = 1950
                k.impactHandler.playerImpactLog[b.details.uid] = 650
                Assertions.assertEquals(mapOf(a to 0.75, b to 0.25), lair.shares(), "c never hit him")
                lair.killed()
                Assertions.assertEquals(1, core.api.getAttribute(a, KalphiteKing.KC, 0), "the kill counts")
                GroundItemManager.getItems().clear()
                core.tools.RandomFunction.RANDOM.setSeed(3)
                // enough kills that the band is the binomial's own: at 600 one seed's 1-in-168 share sat 2.9 sigma out
                // once his chitin drew from the same stream, at the rate the share gives
                val kills = 6000
                repeat(kills) { lair.loot(k, a, ArrayList()) }
                fun got(p: Player) = GroundItemManager.getItems().filter { it.dropper === p }
                val table = setOf(386, 220, 218, 2486, 3052, 214, 5304, 5302, 5303, 5300, 5316, 5289, 5315, 2364, 9245, 1748, 3025, 1441, 21621)
                for (p in listOf(a, b)) Assertions.assertEquals(kills, got(p).count { it.id in table }, "one roll of his table a kill for each who hit him")
                Assertions.assertTrue(got(c).isEmpty(), "and none for who never did")
                fun drygores(p: Player) = got(p).count { it.id in KalphiteKing.DRYGORES }.toDouble()
                val chance = { share: Double -> platform.scaling.Drops.chance((KalphiteKing.DRYGORE_ONE_IN / share).toInt()) }
                for ((p, share) in listOf(a to 0.75, b to 0.25)) {
                    val q = chance(share)
                    Assertions.assertEquals(kills * q, drygores(p), 4 * Math.sqrt(kills * q * (1 - q)), "a drygore at 1 in 42 over the share, by the drop dials")
                }
            } finally { lair.end(); GroundItemManager.getItems().clear() }
        } } }
    }

    @Test fun anIronmanWhoHitHimHardestCostsNobodyTheirRoll() {
        TestUtils.getMockPlayer("kk-iron", core.game.node.entity.player.link.IronmanMode.STANDARD).use { iron -> TestUtils.getMockPlayer("kk-mate").use { mate ->
            val lair = KalphiteKing.open()
            try {
                for (p in listOf(iron, mate)) lair.join(p)
                lair.begin()
                val k = lair.king!!
                k.behavior = KalphiteKing.Behavior() // as ClassScanner registers it
                k.impactHandler.playerImpactLog[iron.details.uid] = 1950
                k.impactHandler.playerImpactLog[mate.details.uid] = 650
                GroundItemManager.getItems().clear()
                k.handleDrops(iron, iron)
                for (p in listOf(iron, mate)) Assertions.assertTrue(GroundItemManager.getItems().any { it.dropper === p }, "${p.name}'s roll")
            } finally { lair.end(); GroundItemManager.getItems().clear() }
        } }
    }

    @Test fun aDeathInTheLairLeavesItsGraveInTheHivesGraveyardAndASeatsIsSafe() {
        TestUtils.getMockPlayer("kk-dies", rights = Rights.REGULAR_PLAYER).use { p -> TestUtils.getMockPlayer("kk-seat-dies", rights = Rights.REGULAR_PLAYER).use { q ->
            val lair = KalphiteKing.enter(p)
            val seat = KalphiteKing.open()
            try {
                seat.join(q)
                TestUtils.advanceTicks(1, false)
                p.location = lair.local(KalphiteKing.LAIR_ARRIVE); q.location = seat.local(KalphiteKing.LAIR_ARRIVE)
                for (x in listOf(p, q)) repeat(4) { x.inventory.add(Item(Items.ABYSSAL_WHIP_4151)) }
                p.finalizeDeath(NPC(1, p.location))
                Assertions.assertEquals(3, p.inventory.getAmount(Items.ABYSSAL_WHIP_4151), "an ordinary death: three kept")
                Assertions.assertEquals(KalphiteKing.GRAVEYARD, GraveController.activeGraves[p.details.uid]?.location, "the grave in the hive's graveyard, not in the lair")
                Assertions.assertNotEquals(KalphiteKing.GRAVEYARD, p.properties.teleportLocation, "the player wakes where they respawn")
                q.finalizeDeath(NPC(1, q.location))
                Assertions.assertEquals(4, q.inventory.getAmount(Items.ABYSSAL_WHIP_4151), "an RL seat's death is safe")
                Assertions.assertEquals(KalphiteKing.OUTSIDE, q.properties.teleportLocation)
                Assertions.assertNull(KalphiteKing.lair(q))
            } finally { lair.end(); seat.end() }
        } }
    }

    /** The hive graveyard's marauders guard it for good, with no lair; a lair's go when their King's lair ends. */
    @Test fun aMaraudersSpellHitsNoMoreThanItsCap() {
        val behavior = KalphiteKing.MarauderBehavior()
        val m = NPC(KalphiteKing.MARAUDER, KalphiteKing.GRAVEYARD_MARAUDERS[0]).apply { init() }
        TestUtils.getMockPlayer("kk-marauder-cap").use { p ->
            try {
                p.location = m.location.transform(3, 0, 0)
                p.skills.setStaticLevel(Skills.DEFENCE, 1)
                var top = 0
                repeat(500) {
                    val s = core.game.node.entity.combat.BattleState(m, p)
                    m.getSwingHandler(true).swing(m, p, s)
                    behavior.beforeAttackFinalized(m, p, s)
                    top = maxOf(top, (s.targets ?: arrayOf(s)).maxOf { it.estimatedHit })
                }
                Assertions.assertTrue(top in 1..KalphiteKing.MARAUDER_MAX, "its spells land, none above ${KalphiteKing.MARAUDER_MAX}: $top")
            } finally { m.clear() }
        }
    }

    @Test fun protectFromMagicTurnsHalfHisOwnMaraudersSpell() {
        TestUtils.getMockPlayer("kk-exile").use { p ->
            p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
            p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC)
            val m = KalphiteKing.Exile(Location.create(3200, 3200, 0))
            Assertions.assertEquals(4.0, m.getFormattedHit(core.game.node.entity.combat.BattleState(m, p).apply { style = CombatStyle.MAGIC }, 8))
        }
    }

    @Test fun theGraveyardsMaraudersStayAndALairsGo() {
        val behavior = KalphiteKing.MarauderBehavior()
        val guard = NPC(KalphiteKing.MARAUDER, KalphiteKing.GRAVEYARD_MARAUDERS[0]).apply { init() }
        try {
            Assertions.assertTrue(behavior.tick(guard) && guard.isActive, "a guard of the graveyard stays")
        } finally { guard.clear() }
        TestUtils.getMockPlayer("kk-marauders-go").use { p ->
            val lair = KalphiteKing.enter(p)
            lair.begin()
            p.location = lair.local(KalphiteKing.LAIR_ARRIVE)
            lair.act(Move.MARAUDERS)
            val m = lair.marauders.first()
            Assertions.assertTrue(behavior.tick(m), "while the lair lasts")
            lair.end()
            Assertions.assertFalse(behavior.tick(m) || m.isActive, "gone with it")
        }
    }

    /**
     * The exiles drop 2013's tables (data/configs/drop_tables.json, the wiki's of early 2014); the hive's marauders never
     * the two potions dropped only at the King, and his own marauders only those and sharks.
     */
    @Test fun theExilesDropTheirTables() {
        fun drops(id: Int) = NPCDefinition.forId(id).dropTables.table.map { it.id }.toSet()
        // earth runes 557, shark 385, desert goat horn 9735, choc-ice 6794, fire runes 554, adamant scimitar 1331, coins 995,
        // clue scroll (hard) 12070; prayer potion (3) 139, super restore (4) 3024
        for ((id, has) in mapOf(KalphiteKing.MARAUDER to listOf(557, 385), KalphiteKing.GUARDIAN to listOf(557), KalphiteKing.WORKER to listOf(9735, 6794),
            KalphiteKing.SOLDIER to listOf(554, 1331), KalphiteKing.PARAGON to listOf(995, 12070)))
            Assertions.assertTrue(drops(id).containsAll(has), "npc $id drops $has (it has ${drops(id)})")
        val behavior = KalphiteKing.MarauderBehavior()
        fun rolled() = arrayListOf(Item(385), Item(139), Item(3024), Item(557, 120))
        val hive = NPC(KalphiteKing.MARAUDER, KalphiteKing.GRAVEYARD_MARAUDERS[0])
        Assertions.assertEquals(listOf(385, 557), rolled().also { behavior.onDropTableRolled(hive, hive, it) }.map { it.id })
        TestUtils.getMockPlayer("kk-marauder-drops").use { p ->
            val lair = KalphiteKing.enter(p)
            try {
                lair.begin()
                p.location = lair.local(KalphiteKing.LAIR_ARRIVE)
                lair.act(Move.MARAUDERS)
                val m = lair.marauders.first()
                Assertions.assertEquals(listOf(385, 139, 3024),
                    rolled().also { behavior.onDropTableRolled(m, p, it) }.map { it.id })
            } finally { lair.end() }
        }
    }

    /** The grave stands in the shared hive, so the lair ending (its last player gone) leaves it and its items where they were. */
    @Test fun theGraveOutlivesTheLair() {
        TestUtils.getMockPlayer("kk-grave-stays", rights = Rights.REGULAR_PLAYER).use { p ->
            val lair = KalphiteKing.enter(p)
            try {
                TestUtils.advanceTicks(5, false)
                Assertions.assertNotNull(lair.king)
                p.location = lair.local(KalphiteKing.LAIR_ARRIVE)
                repeat(4) { p.inventory.add(Item(Items.ABYSSAL_WHIP_4151)) }
                p.finalizeDeath(NPC(1, p.location))
                p.location = KalphiteKing.OUTSIDE // out of the lair, as a respawn puts them
                TestUtils.advanceTicks(2, false)
                Assertions.assertTrue(lair.over, "nobody in it: the lair ends")
                val grave = GraveController.activeGraves[p.details.uid]
                Assertions.assertTrue(grave != null && grave.isActive, "the grave still stands")
                Assertions.assertEquals(KalphiteKing.GRAVEYARD, grave!!.location)
                Assertions.assertTrue(grave.getItems().isNotEmpty() && grave.getItems().all { !it.isRemoved && it.location == KalphiteKing.GRAVEYARD }, "its items with it")
            } finally { lair.end(); GraveController.activeGraves[p.details.uid]?.collapse() }
        }
    }

    @Test fun aLogoutLandsOutsideTheSpikeAndTheLastOneOutEndsTheLair() {
        TestUtils.getMockPlayer("kk-out-a").use { a -> TestUtils.getMockPlayer("kk-out-b").use { b ->
            for ((x, y) in listOf(a to b, b to a)) x.communication.contacts[y.name] = core.game.system.communication.Contact(y.name)
            val lair = KalphiteKing.enter(a)
            try {
                Assertions.assertSame(lair, KalphiteKing.enter(b))
                TestUtils.advanceTicks(5, false)
                Assertions.assertNotNull(lair.king)
                a.logoutListeners.values.toList().forEach { it(a) } // as Player.finishClear, before the logout's save
                Assertions.assertEquals(KalphiteKing.OUTSIDE, a.location, "saved outside the spike, so a relog lands there")
                Assertions.assertNull(KalphiteKing.lair(a))
                Assertions.assertFalse(lair.over, "the team fights on")
                b.location = KalphiteKing.HIVE_TUNNEL_SIDE
                TestUtils.advanceTicks(2, false)
                Assertions.assertTrue(lair.over, "nobody in it: the lair ends")
                Assertions.assertNull(KalphiteKing.lair(b))
            } finally { lair.end() }
        } }
    }

    @Test fun heIsListedInTheGroupFinderWithItsWayIn() {
        val a = content.system.groupfinder.Activities.get("kk")!!
        Assertions.assertEquals(content.system.groupfinder.Activities.BOSSES, a.tab)
        Assertions.assertEquals(KalphiteKing.OUTSIDE, a.at)
    }

    @Test fun aHitIsNamedForWhoDealtItNotWhoLastSwung() {
        TestUtils.getMockPlayer("kk-hitby").use { p ->
            val lair = KalphiteKing.enter(p)
            try {
                lair.begin()
                p.setAttribute("combat-attacker", core.game.node.entity.npc.NPC(KalphiteKing.GUARDIAN, p.location))
                p.impactHandler.manualHit(lair.king!!, 10, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
                Assertions.assertEquals(lair.king!!.name, platform.agent.Agents.hitBy(p))
            } finally { lair.end() }
        }
    }
}
