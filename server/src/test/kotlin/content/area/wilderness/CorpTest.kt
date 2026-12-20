package content.area.wilderness

import TestUtils
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.Weapon
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Corporeal Beast and its dark energy core as they were in 2009 (CorporealBeastNPC's notes name the sources). */
class CorpTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val lair = Location(2990, 4380, 2)

    private fun corp(): Pair<NPC, CorporealBeastNPC> {
        core.game.world.map.Region.load(RegionManager.forId(lair.regionId))
        val behavior = CorporealBeastNPC()
        val npc = NPC(8133, lair)
        npc.behavior = behavior
        npc.isRespawn = false
        npc.init()
        return npc to behavior
    }

    private fun hitBy(p: Player, corp: NPC, behavior: CorporealBeastNPC, style: CombatStyle, weapon: Int?, bonus: Int, hit: Int): Int {
        p.properties.attackStyle = WeaponInterface.AttackStyle(0, bonus)
        val state = BattleState(p, corp).also { it.style = style; it.estimatedHit = hit; if (weapon != null) it.weapon = Weapon(Item(weapon)) }
        behavior.beforeDamageReceived(corp, p, state)
        return state.estimatedHit
    }

    @Test fun onlyASpearOrHalberdsStabLandsWholeMagicAlwaysAndNoHitAboveAHundred() {
        TestUtils.getMockPlayer("corp-damage").use { p ->
            val (npc, corp) = corp()
            val stab = WeaponInterface.BONUS_STAB; val slash = WeaponInterface.BONUS_SLASH
            assertEquals(40, hitBy(p, npc, corp, CombatStyle.MELEE, Items.ZAMORAKIAN_SPEAR_11716, stab, 40), "a spear's stab")
            assertEquals(40, hitBy(p, npc, corp, CombatStyle.MELEE, Items.DRAGON_HALBERD_3204, stab, 40), "a halberd's stab")
            assertEquals(20, hitBy(p, npc, corp, CombatStyle.MELEE, Items.ZAMORAKIAN_SPEAR_11716, slash, 40), "a spear's swipe")
            assertEquals(20, hitBy(p, npc, corp, CombatStyle.MELEE, Items.ABYSSAL_WHIP_4151, slash, 40), "a whip")
            assertEquals(20, hitBy(p, npc, corp, CombatStyle.RANGE, Items.RUNE_CROSSBOW_9185, WeaponInterface.BONUS_RANGE, 40), "a crossbow")
            assertEquals(40, hitBy(p, npc, corp, CombatStyle.MAGIC, null, WeaponInterface.BONUS_MAGIC, 40), "magic")
            assertEquals(100, hitBy(p, npc, corp, CombatStyle.RANGE, Items.RUNE_CROSSBOW_9185, WeaponInterface.BONUS_RANGE, 400), "a ruby bolt's 400 halved and capped")
            npc.clear()
        }
    }

    @Test fun itsMaxHitsLandAndProtectFromMagicTakesFortyPercentOffEveryMagicAttack() {
        TestUtils.getMockPlayer("corp-hits").use { p ->
            val (npc, corp) = corp()
            p.location = lair.transform(-1, 2, 0) // beside him: every attack is open
            p.skills.setStaticLevel(Skills.DEFENCE, 1)
            val handler = corp.getSwingHandlerOverride(npc, npc.getSwingHandler(false)) as CorporealBeastNPC.CombatHandler
            assertEquals(listOf(51, 51, 55, 42, 65), handler.attacks.map { it.maximumHit })
            assertEquals(listOf(CombatStyle.MELEE, CombatStyle.MELEE, CombatStyle.MAGIC, CombatStyle.MAGIC, CombatStyle.MAGIC), handler.attacks.map { it.style })
            val most = HashMap<Int, Int>()
            repeat(4000) {
                val state = BattleState(npc, p)
                if (handler.swing(npc, p, state) > 0 && state.maximumHit > 0) most.merge(state.maximumHit, state.estimatedHit, ::maxOf)
            }
            assertEquals(51, most[51], "melee"); assertEquals(55, most[55], "the draining magic"); assertEquals(65, most[65], "magic")

            p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
            p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            for (magic in listOf(CombatStyle.MAGIC)) {
                val state = BattleState(npc, p).also { it.style = magic }
                assertEquals(30, CorporealBeastNPC.protectedHit(npc, p, state, magic, 50), "40% off")
            }
            p.prayer.reset(); p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
            assertEquals(0, CorporealBeastNPC.protectedHit(npc, p, BattleState(npc, p).also { it.style = CombatStyle.MELEE }, CombatStyle.MELEE, 50), "protect from melee blocks the melee")
            npc.clear()
        }
    }

    @Test fun belowHalfHealthEachSwingRollsForTheCore() {
        TestUtils.getMockPlayer("corp-core-roll").use { p ->
            val (npc, corp) = corp()
            p.location = lair.transform(-8, 2, 0)
            npc.skills.lifepoints = 900 // 45%: above 2009scape's 35% line for one player, below half
            val handler = corp.getSwingHandlerOverride(npc, npc.getSwingHandler(false))
            repeat(200) { if (corp.darkEnergyCore == null) handler.swing(npc, p, BattleState(npc, p)) }
            assertNotNull(corp.darkEnergyCore, "a 1/8 roll a swing comes up within 200")
            corp.darkEnergyCore?.clear()
            npc.clear()
        }
    }

    @Test fun theCoreHas25HitpointsAndLeeches5To13ToTheBeast() {
        TestUtils.getMockPlayer("corp-core").use { p ->
            val (npc, _) = corp()
            p.location = lair.transform(-8, 0, 0)
            p.skills.setStaticLevel(Skills.HITPOINTS, 99)
            val core = DarkEnergyCoreNPC().construct(8127, lair.transform(-7, 0, 0), npc) as DarkEnergyCoreNPC
            core.isActive = true // as the beast's roll sets it before the core lands
            core.init()
            assertEquals(25, core.skills.maximumLifepoints)
            TestUtils.advanceTicks(2, false) // off tick 0, where a stun clock of 0 still reads as stunned
            val leeched = HashSet<Int>()
            repeat(300) {
                p.skills.lifepoints = 99
                npc.skills.lifepoints = 1000
                core.handleTickActions(); core.handleTickActions() // a leech every other tick
                leeched.add(npc.skills.lifepoints - 1000)
            }
            assertEquals((DarkEnergyCoreNPC.MIN_HIT..DarkEnergyCoreNPC.MAX_HIT).toSet(), leeched, "5 to 13, the whole of it to the beast " +
                "(core active ${core.isActive}, invisible ${core.isInvisible}, at ${core.location}, players there ${RegionManager.getLocalPlayers(core.location).map { it.location }}, p at ${p.location})")
            core.clear(); npc.clear()
        }
    }

    @Test fun heCanBePoisoned() {
        val (npc, _) = corp()
        assertTrue(!npc.isPoisonImmune, "2009 wiki: immune to poison: No")
        npc.clear()
    }

    @Test fun theStompHitsWhoeverStandsUnderHim() {
        TestUtils.getMockPlayer("corp-stomp").use { p ->
            val (npc, corp) = corp()
            p.location = lair.transform(2, 2, 0)
            val handler = corp.getSwingHandlerOverride(npc, npc.getSwingHandler(false)) as CorporealBeastNPC.CombatHandler
            assertTrue(handler.doStompAttack(npc))
            npc.clear()
        }
    }

    @Test fun eachBeastHasItsOwnCoreAndNextAttack() {
        core.game.world.map.Region.load(RegionManager.forId(lair.regionId))
        core.game.node.entity.npc.NPCBehavior.register(intArrayOf(8133), CorporealBeastNPC())
        val a = NPC(8133, lair).also { it.isRespawn = false; it.init() }
        val b = NPC(8133, lair.transform(0, 8, 0)).also { it.isRespawn = false; it.init() }
        val (ba, bb) = a.behavior as CorporealBeastNPC to b.behavior as CorporealBeastNPC
        assertTrue(ba !== bb, "one behavior for two beasts: one's live core stops the other's roll")
        assertTrue(a.getSwingHandler(false) !== b.getSwingHandler(false), "one swing handler: one beast's swing picks the other's next attack")
        a.clear(); b.clear()
    }

    @Test fun theSplashsCopiesLandWhereTheFightsOwnRollsSay() {
        TestUtils.getMockPlayer("corp-splash").use { p ->
            // a region of its own (the lair's spawned beast would draw from the fight's generators too), nothing else drawing
            val far = Location(3216, 4380, 2)
            core.game.world.map.Region.load(RegionManager.forId(far.regionId))
            val corp = CorporealBeastNPC()
            val npc = NPC(8133, far).also { it.behavior = corp; it.isRespawn = false; it.init(); it.isWalks = false; it.isAggressive = false }
            p.location = far.transform(-6, 2, 0)
            val handler = corp.getSwingHandlerOverride(npc, npc.getSwingHandler(false))
            val fire = handler.javaClass.getDeclaredMethod("fireLocationBasedAttack", core.game.node.entity.Entity::class.java, Location::class.java).also { it.isAccessible = true }
            // the splash and its four copies from one fight's generators, twice from the same seed
            fun copies(): List<List<Int>> {
                platform.rl.Rolls.pair(p, p, 77L, 0); platform.rl.Rolls.area(listOf(far.regionId), p)
                try {
                    fire.invoke(handler, npc, p.location.transform(0, 5, 0)) // beyond the copies' reach of the player: nothing it does draws meanwhile
                    TestUtils.advanceTicks(12, false)
                    return npc.getAttribute<List<IntArray>>(CorporealBeastNPC.SPLASH, emptyList()).map { it.take(2) }
                } finally { platform.rl.Rolls.clearAreas() }
            }
            val first = copies()
            assertEquals(CorporealBeastNPC.SPLASH_COPIES, first.size)
            assertEquals(first, copies(), "the copies' tiles are the fight's rolls")
            npc.clear()
        }
    }

    @Test fun heIsWholeAgainAtATickWithNoPlayerInHisLairACopysToo() {
        TestUtils.getMockPlayer("corp-empty").use { p ->
            // a copy four regions east of the lair: the same tiles of its region
            val copy = lair.transform(256, 0, 0)
            core.game.world.map.Region.load(RegionManager.forId(copy.regionId))
            val corp = CorporealBeastNPC()
            val npc = NPC(8133, copy).also { it.behavior = corp; it.isRespawn = false; it.init() }
            npc.skills.lifepoints = 500
            p.location = copy.transform(-16, 4, 0) // by the copy's door
            corp.tick(npc)
            assertEquals(500, npc.skills.lifepoints, "a player in his lair")
            p.location = copy.transform(-24, 4, 0) // out in the passage
            corp.tick(npc)
            assertEquals(npc.skills.maximumLifepoints, npc.skills.lifepoints, "nobody in his lair")
            npc.clear()
        }
    }

    @Test fun theCorpFixtureStandsThePlayerOnTheLairsFloor() {
        val at = platform.agent.BossStage.CORP_LAIR
        core.game.world.map.Region.load(RegionManager.forId(at.regionId))
        fun near() = (4390 downTo 4378).joinToString("\n") { y -> (2966..2986).joinToString("") { x -> if (RegionManager.isTeleportPermitted(Location(x, y, at.z))) "." else "#" } }
        assertTrue(RegionManager.isTeleportPermitted(at), "$at is blocked; x 2966-2986, y 4390 down to 4378:\n${near()}")
        assertTrue(CorpAreaController.borders.insideBorder(at), "inside the lair")
    }

    @Test fun aFamiliarInHisLairLastsItsTicksThenHeDevoursItAndHealsAQuarterOfItsHitpoints() {
        content.skill.summoning.PackYakNPC().newInstance(null)
        TestUtils.getMockPlayer("corp-devour").use { p ->
            // Given the beast down 300 hitpoints and a pack yak out beside its owner in his lair
            val (npc, corp) = corp()
            npc.skills.lifepoints -= 300
            p.location = lair.transform(-8, 0, 0)
            p.skills.setStaticLevel(Skills.SUMMONING, 99); p.skills.setLevel(Skills.SUMMONING, 99)
            p.inventory.add(Item(12093, 1)); p.familiarManager.summon(Item(12093), false)
            val yak = p.familiarManager.familiar
            fun tick() { core.game.world.GameWorld.ticks++; corp.tick(npc) }
            // When it leaves his lair before its time is up and comes in again, its count starts over
            repeat(CorporealBeastNPC.DEVOUR_TICKS) { tick() }
            val inside = yak.location
            yak.location = lair.transform(-40, 0, 0); tick()
            yak.location = inside
            // and he ticks DEVOUR_TICKS times, then once more
            repeat(CorporealBeastNPC.DEVOUR_TICKS) { tick() }
            assertTrue(p.familiarManager.hasFamiliar(), "still out after its ticks")
            tick()
            // Then it is gone and he heals a quarter of its hitpoints
            assertTrue(!p.familiarManager.hasFamiliar(), "devoured")
            assertEquals(npc.skills.maximumLifepoints - 300 + yak.skills.lifepoints / 4, npc.skills.lifepoints)
            val landing = lair.transform(9, 0, 0)
            yak.properties.teleportLocation = landing
            assertTrue(yak.walkingQueue.updateTeleport())
            assertTrue(landing.chunk.npcs.none { it === yak }, "a dismissed yak returned to the map")
            // Even if a late movement update leaves the dismissed yak in the spatial index,
            // it cannot heal the beast a second time or dismiss another summon.
            val hp = npc.skills.lifepoints
            val chunk = yak.location.chunk
            chunk.add(yak)
            try {
                assertTrue(RegionManager.getLocalNPCs(npc.location, 64).any { it === yak })
                repeat(CorporealBeastNPC.DEVOUR_TICKS + 2) { tick() }
                assertEquals(hp, npc.skills.lifepoints, "a stale familiar cannot feed the beast again")
            } finally {
                chunk.remove(yak)
            }
            npc.clear()
        }
    }
}
