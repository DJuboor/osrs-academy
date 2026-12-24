package content.area.tzhaar

import TestUtils
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatPulse
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The TzHaar Fight Cave as it was in 2009 (TzhaarFightCaveNPC's and TzhaarFightCavesPlugin's notes name the sources). */
class FightCavesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val level = mapOf(2734 to 22, 2735 to 22, 2736 to 45, 2737 to 45, 2738 to 22, 2739 to 90, 2740 to 90, 2741 to 180, 2742 to 180,
        2743 to 360, 2744 to 360, TzhaarFightCavesPlugin.PALE_KET_ZEK to 360, 2745 to 702, 2746 to 108)

    /** The 2009 wiki's wave breakdown (TzHaar_Fight_Cave~1802), with the 45, 22, 22 its list drops at wave 5. */
    private val waves2009 = listOf("22", "22,22", "45", "45,22", "45,22,22", "45,45", "90", "90,22", "90,22,22", "90,45", "90,45,22", "90,45,22,22",
        "90,45,45", "90,90", "180", "180,22", "180,22,22", "180,45", "180,45,22", "180,45,22,22", "180,45,45", "180,90", "180,90,22", "180,90,22,22",
        "180,90,45", "180,90,45,22", "180,90,45,22,22", "180,90,45,45", "180,90,90", "180,180", "360", "360,22", "360,22,22", "360,45", "360,45,22",
        "360,45,22,22", "360,45,45", "360,90", "360,90,22", "360,90,22,22", "360,90,45", "360,90,45,22", "360,90,45,22,22", "360,90,45,45", "360,90,90",
        "360,180", "360,180,22", "360,180,22,22", "360,180,45", "360,180,45,22", "360,180,45,22,22", "360,180,45,45", "360,180,90", "360,180,90,22",
        "360,180,90,22,22", "360,180,90,45", "360,180,90,45,22", "360,180,90,45,22,22", "360,180,90,45,45", "360,180,90,90", "360,180,180", "360,360", "702")

    private fun npc(id: Int, at: Location, cave: TzhaarFightCavesPlugin? = null) =
        TzhaarFightCaveNPC(id, at, cave).also { it.isRespawn = false; it.init() }

    private fun fighter(p: Player, at: Location) {
        p.location = at
        p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 99
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
    }

    @Test fun everyWaveIsThe2009Breakdown() {
        assertEquals(63, waves2009.size)
        for (w in 0 until 63) assertEquals(waves2009[w], TzhaarFightCavesPlugin.waveNpcs(w).joinToString(",") { level[it].toString() }, "wave ${w + 1}")
    }

    @Test fun eachMonsterHasIts2009MaxHitAndSpeed() {
        TestUtils.getMockPlayer("fc-maxhits").use { p ->
            val max = mapOf(2734 to 4, 2736 to 7, 2738 to 4, 2739 to 13, 2741 to 25, 2743 to 49, 2745 to 97, 2746 to 14)
            for ((id, hit) in max) {
                val n = npc(id, Location(3110, 3505, 0))
                assertEquals(hit, n.getSwingHandler(true).calculateHit(n, p, 1.0), "${n.name} ($id) max hit")
                assertEquals(if (id == 2745) 8 else 4, n.properties.attackSpeed, "${n.name} ($id) attack speed")
                n.clear()
            }
            val healer = npc(2746, Location(3110, 3505, 0))
            assertEquals(60, healer.skills.maximumLifepoints, "Yt-HurKot's hitpoints")
            healer.clear()
        }
    }

    @Test fun tzKihDrainsTheDamagePlusOnePrayerEvenOnANought() {
        TestUtils.getMockPlayer("fc-kih").use { p ->
            fighter(p, Location(3101, 3500, 0))
            val kih = npc(2734, Location(3100, 3500, 0))
            for ((hit, left) in listOf(3 to 95.0, 0 to 94.0)) {
                val state = BattleState(kih, p).also { it.style = CombatStyle.MELEE; it.estimatedHit = hit }
                kih.getSwingHandler(true).impact(kih, p, state)
                assertEquals(left, p.skills.prayerPoints, 0.01, "a hit of $hit")
            }
            kih.clear()
        }
    }

    @Test fun tzKekRecoilsOneOnAMeleeHitAndSplitsInTwoOnDeath() {
        TestUtils.getMockPlayer("fc-kek").use { p ->
            fighter(p, Location(3100, 3512, 0))
            val cave = TzhaarFightCavesPlugin(p)
            val kek = npc(2736, Location(3100, 3500, 0), cave)
            kek.onImpact(p, BattleState(p, kek).also { it.style = CombatStyle.MELEE; it.estimatedHit = 15 })
            TestUtils.advanceTicks(2, false)
            assertEquals(98, p.skills.lifepoints, "one hitpoint of recoil, whatever the hit")
            cave.death(kek, p)
            assertEquals(listOf(2738, 2738), cave.activeNPCs.map { it.id }, "two level-22 Tz-Keks in its place")
            cave.activeNPCs.forEach { it.clear() }
        }
    }

    @Test fun jadsRangedAndMagicLandAFixedTelegraphAfterTheAnimationWhereverThePlayerStands() {
        TestUtils.getMockPlayer("fc-jad-delay").use { p ->
            val jad = npc(2745, Location(3100, 3500, 0))
            for (at in listOf(Location(3098, 3500, 0), Location(3100, 3515, 0))) {
                fighter(p, at)
                repeat(10) {
                    val state = BattleState(jad, p)
                    val ticks = jad.getSwingHandler(true).swing(jad, p, state)
                    assertTrue(state.style == CombatStyle.RANGE || state.style == CombatStyle.MAGIC, "out of melee reach: ranged or magic")
                    assertEquals(TzhaarFightCaveNPC.JAD_HIT_DELAY, ticks, "from $at")
                }
            }
            jad.clear()
        }
    }

    /** A world of shorter ticks (Express, 400 ms) hurries neither his animation nor the fireball: the hit waits for them. */
    @Test fun onAFasterTickJadsHitStillWaitsForTheFireball() {
        val was = core.ServerConstants.TICK_MS
        TestUtils.getMockPlayer("fc-jad-tick").use { p ->
            fighter(p, Location(3098, 3500, 0))
            val jad = npc(2745, Location(3100, 3500, 0))
            try {
                for ((ms, ticks) in listOf(600L to 4, 400L to 6, 100L to 4)) { // 100: a research world, where programs play by the tick
                    core.ServerConstants.TICK_MS = ms
                    assertEquals(ticks, jad.getSwingHandler(true).swing(jad, p, BattleState(jad, p)), "at $ms ms")
                }
            } finally { core.ServerConstants.TICK_MS = was; jad.clear() }
        }
    }

    /** The rock falls for longer than the tick it comes before its hit: the fireball's flames (157) never take its place. */
    @Test fun onlyJadsFireballBurstsIntoFlamesOnThePlayer() {
        TestUtils.getMockPlayer("fc-jad-rock").use { p ->
            fighter(p, Location(3098, 3500, 0))
            val jad = npc(2745, Location(3100, 3500, 0))
            val handler = jad.getSwingHandler(true)
            for ((style, spot) in listOf(CombatStyle.RANGE to 451, CombatStyle.MAGIC to 157)) {
                p.skills.lifepoints = 99
                val state = BattleState(jad, p)
                do handler.swing(jad, p, state) while (state.style != style)
                state.estimatedHit = 20
                handler.visualizeImpact(jad, p, state)
                handler.impact(jad, p, state)
                assertEquals(spot, p.animator.graphics?.id, "on a player hurt by his $style")
            }
            jad.clear()
        }
    }

    /** Kiting in the open buys nothing: a player walking in his sight and range is swung at as often as one standing still. */
    @Test fun jadSwingsAsOftenAtAPlayerWalkingInTheOpenAsAtOneStandingStill() {
        val base = Location(2368, 5056, 0) // region 9551, the cave's floor
        RegionManager.forId(9551).also { core.game.world.map.Region.load(it) }
        fun swings(walk: Boolean): Int = TestUtils.getMockPlayer("fc-jad-${if (walk) "walk" else "still"}").use { p ->
            val start = base.transform(26, 20, 0) // open floor, seven tiles south of him: in range and in sight
            fighter(p, start); p.skills.setStaticLevel(Skills.HITPOINTS, 990); p.properties.isRetaliating = false
            val jad = npc(2745, base.transform(26, 27, 0))
            jad.isWalks = false; jad.attack(p)
            val out = HashSet<Int>()
            for (t in 0 until 400) {
                p.skills.lifepoints = 990
                if (walk && t % 2 == 0) { p.walkingQueue.reset(); p.walkingQueue.addPath(start.x + (t / 2) % 4 - 1, start.y) }
                TestUtils.advanceTicks(1, false)
                jad.getAttribute<IntArray?>(TzhaarFightCaveNPC.SWING, null)?.let { out.add(it[0]) }
            }
            jad.clear()
            out.size
        }
        val still = swings(false); val walking = swings(walk = true)
        assertTrue(still >= 45, "Jad swings every 8 ticks at a still player: $still in 400")
        assertTrue(walking >= still - 2, "a walking player is swung at as often: $walking against $still")
    }

    /** What an agent does: see the animation (9276 ranged, 9300 magic), switch the overhead, take nothing. */
    @Test fun aPrayerSwitchedThreeTicksAfterJadsAnimationBlocksTheHitAndALateOneDoesNot() {
        TestUtils.getMockPlayer("fc-jad-pray").use { p ->
            fighter(p, Location(3098, 3500, 0)) // two tiles west of him: out of his melee
            val jad = npc(2745, Location(3100, 3500, 0))
            // both stay put (a wander or the player's retaliation would bring them adjacent, and his melee in), and only the test swings
            jad.isWalks = false; jad.locks.lockMovement(10000); jad.properties.isRetaliating = false
            p.locks.lockMovement(10000); p.properties.isRetaliating = false
            val handler = jad.getSwingHandler(true)
            fun damageSwitchingAfter(k: Int): Int {
                var taken = 0
                repeat(25) {
                    p.prayer.reset(); p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
                    assertTrue(CombatPulse.swing(jad, p, handler))
                    val anim = jad.animator.animation?.id
                    assertTrue(anim == 9276 || anim == 9300, "a ranged or magic animation, not $anim")
                    TestUtils.advanceTicks(k, false)
                    p.prayer.toggle(if (anim == 9300) PrayerType.PROTECT_FROM_MAGIC else PrayerType.PROTECT_FROM_MISSILES)
                    TestUtils.advanceTicks(TzhaarFightCaveNPC.JAD_HIT_DELAY + 2 - k, false)
                    taken += 99 - p.skills.lifepoints
                }
                return taken
            }
            assertEquals(0, damageSwitchingAfter(TzhaarFightCaveNPC.JAD_HIT_DELAY - 1), "the right overhead three ticks after the animation blocks it all")
            assertTrue(damageSwitchingAfter(TzhaarFightCaveNPC.JAD_HIT_DELAY + 1) > 0, "after the hit has landed it is too late")
            jad.clear()
        }
    }

    @Test fun healersComeAtHalfHealJadFiveAndAHitTurnsThemOnThePlayer() {
        TestUtils.getMockPlayer("fc-healers").use { p ->
            fighter(p, Location(3100, 3515, 0))
            val cave = TzhaarFightCavesPlugin(p).also { it.configure() }
            val jad = npc(2745, cave.base.transform(28, 28, 0), cave)
            fun healers() = cave.activeNPCs.filter { it.id == 2746 }
            jad.skills.lifepoints = 100
            jad.onImpact(p, BattleState(p, jad).also { it.style = CombatStyle.RANGE })
            assertEquals(4, healers().size, "four at half health")
            healers().take(2).forEach { cave.activeNPCs.remove(it); it.clear() }
            jad.heal(60) // back above half (160 of 250), not to full
            jad.skills.lifepoints = 100
            jad.onImpact(p, BattleState(p, jad).also { it.style = CombatStyle.RANGE })
            assertEquals(4, healers().size, "killed while he was back above half, they come again")

            val healer = healers().first() as TzhaarFightCaveNPC
            val heal = BattleState(healer, jad)
            healer.getSwingHandler(true).swing(healer, jad, heal)
            assertNull(heal.style, "an undistracted healer heals")
            healer.getSwingHandler(true).impact(healer, p, heal)
            assertEquals(105, jad.skills.lifepoints, "five a swing, to Jad")

            healer.onImpact(p, BattleState(p, healer).also { it.style = CombatStyle.RANGE })
            assertTrue(healer.distracted())
            val swing = BattleState(healer, jad)
            healer.getSwingHandler(true).swing(healer, jad, swing)
            assertEquals(CombatStyle.MELEE, swing.style, "a distracted healer fights instead of healing")
            cave.activeNPCs.toList().forEach { it.clear() }
        }
    }

    @Test fun ytMejKotHealsAHurtNeighbourEveryOtherSwing() {
        TestUtils.getMockPlayer("fc-mejkot").use { p ->
            fighter(p, Location(3104, 3500, 0))
            val cave = TzhaarFightCavesPlugin(p)
            val mej = npc(2741, Location(3100, 3500, 0), cave)
            val kih = npc(2734, Location(3099, 3500, 0), cave)
            assertNull(mej.mejKotHealTarget(), "nobody below half: it attacks")
            kih.skills.lifepoints = 4
            assertEquals(kih, mej.mejKotHealTarget(), "the Tz-Kih beside it, below half")
            assertNull(mej.mejKotHealTarget(), "not two swings running")
            val heal = BattleState(mej, p)
            assertEquals(kih, mej.mejKotHealTarget())
            heal.victim = kih; heal.style = null; heal.estimatedHit = 5
            mej.getSwingHandler(true).impact(mej, p, heal)
            assertEquals(9, kih.skills.lifepoints, "the heal lands on the neighbour, not on the player's target")
            kih.clear(); mej.clear()
        }
    }

    @Test fun eachWavesStrongestSpawnsAtTheNextPlaceInTheCycleAndJadWhereWaveThreesTzKekAndWave62sSecondKetZekDid() {
        // the OSRS wiki's example: wave 7's ranger at SE; wave 8 ranger SW, bat C; wave 9 ranger C, bats NW and SW; wave 10 ranger NW, blob SW
        val r = 9 // a run whose wave 7 starts at the cycle's SE
        val (nw, c, sw, se) = listOf(0, 1, 2, 3)
        assertEquals(se, TzhaarFightCavesPlugin.spawnSpot(r, 6, 0))
        assertEquals(listOf(sw, c), (0..1).map { TzhaarFightCavesPlugin.spawnSpot(r, 7, it) })
        assertEquals(listOf(c, nw, sw), (0..2).map { TzhaarFightCavesPlugin.spawnSpot(r, 8, it) })
        assertEquals(listOf(nw, sw), (0..1).map { TzhaarFightCavesPlugin.spawnSpot(r, 9, it) })
        // OSRS wiki: Jad spawns where the first Tz-Kek (wave 3) and the off-coloured Ket-Zek (wave 62, its second) did
        for (rot in 0 until 15) {
            assertEquals(TzhaarFightCavesPlugin.spawnSpot(rot, 2, 0), TzhaarFightCavesPlugin.spawnSpot(rot, 62, 0), "rotation $rot: wave 3's Tz-Kek")
            assertEquals(TzhaarFightCavesPlugin.spawnSpot(rot, 61, 1), TzhaarFightCavesPlugin.spawnSpot(rot, 62, 0), "rotation $rot: wave 62's second Ket-Zek")
        }
    }

    /** From 2009 play: Jad spawned where the yellower mage, Ket-Zek, spawned the wave before. */
    @Test fun jadSpawnsWhereWave62sLighterKetZekDidFromEveryStartingPlace() {
        // the lighter Ket-Zek: 2743's model, each of its colours lighter (lightness: the low 7 bits of the packed HSL), hue and
        // saturation kept; 2743 and 2744 draw the model's own colours
        val pale = TzhaarFightCavesPlugin.PALE_KET_ZEK
        val def = core.cache.def.impl.NPCDefinition.forId(pale)
        val zek = core.cache.def.impl.NPCDefinition.forId(2743)
        assertEquals("Ket-Zek", def.name)
        assertEquals(zek.anIntArray868.toList(), def.anIntArray868.toList(), "2743's model")
        assertNull(zek.getaShortArray859(), "2743 recolours nothing")
        assertNull(core.cache.def.impl.NPCDefinition.forId(2744).getaShortArray859(), "2744 recolours nothing")
        val from = def.getaShortArray896()!!.map { it.toInt() and 0xFFFF }
        val to = def.getaShortArray859()!!.map { it.toInt() and 0xFFFF }
        assertTrue(from.isNotEmpty() && from.size == to.size, "$pale recolours its model")
        for ((f, t) in from.zip(to)) {
            assertEquals(f and 0xFF80, t and 0xFF80, "$f -> $t keeps hue and saturation")
            assertTrue((t and 0x7F) > (f and 0x7F), "$f -> $t is lighter")
        }
        assertTrue(to.none { it in from }, "no colour it makes is one it replaces")
        val wave62 = TzhaarFightCavesPlugin.waveNpcs(61)
        assertEquals(listOf(2744, pale), wave62, "wave 62: a Ket-Zek, then the lighter one")
        for (rot in 0 until 15)
            assertEquals(TzhaarFightCavesPlugin.spawnSpot(rot, 62, 0), TzhaarFightCavesPlugin.spawnSpot(rot, 61, wave62.indexOf(pale)),
                "rotation $rot: Jad where wave 62's lighter Ket-Zek spawned")
        assertTrue((0 until 63).filter { it != 61 }.none { pale in TzhaarFightCavesPlugin.waveNpcs(it) }, "only wave 62 has it")
    }

    @Test fun twoOfAWaveOnOneSpawnPlaceWalkApart() {
        // wave 60 from a cycle place of SW: Ket-Zek at SW, the second Tok-Xil at SW again (the cycle's 1st and 4th)
        assertEquals(TzhaarFightCavesPlugin.spawnSpot(1, 0, 0), TzhaarFightCavesPlugin.spawnSpot(1, 0, 3))
        val at = Location(2400, 5100, 0)
        val zek = npc(2743, at); val xil = npc(2739, at)
        assertFalse(zek.shouldPreventStacking(xil), "the one standing over it does not block its step")
        assertFalse(xil.shouldPreventStacking(zek))
        xil.location = at.transform(6, 0, 0)
        assertTrue(zek.shouldPreventStacking(xil), "apart, they block each other as before")
        listOf(zek, xil).forEach { it.clear() }
    }

    @Test fun everySpawnPlaceHoldsJad() {
        val base = Location(2368, 5056, 0) // region 9551, which each run's cave copies
        RegionManager.forId(9551).also { core.game.world.map.Region.load(it) }
        fun map() = (63 downTo 0).joinToString("\n") { y -> (0..63).joinToString("") { x -> if (RegionManager.isTeleportPermitted(base.transform(x, y, 0))) "." else "#" } }
        for (spot in TzhaarFightCavesPlugin.SPAWN_LOCATIONS)
            for (dx in 0 until 5) for (dy in 0 until 5)
                assertTrue(RegionManager.isTeleportPermitted(base.transform(spot).transform(dx, dy, 0)), "spawn place $spot is blocked at +$dx,+$dy\n${map()}")
    }

    @Test fun aRunPaysNTimesNPlusOneTokkulAndJadFourThousandMore() {
        assertEquals(0, TzhaarFightCavesPlugin.tokkul(0))
        assertEquals(3906, TzhaarFightCavesPlugin.tokkul(62))
        assertEquals(8032, TzhaarFightCavesPlugin.tokkul(63))
        TestUtils.getMockPlayer("fc-tokkul").use { p ->
            TzhaarFightCavesPlugin(p).leave(p, 10)
            assertEquals(110, p.inventory.getAmount(Items.TOKKUL_6529), "ten waves")
        }
    }

    @Test fun aLogoutAskedForMidWaveWaitsForTheWaveToEndAndSavesTheNext() {
        TestUtils.getMockPlayer("fc-logout").use { p ->
            fighter(p, Location(3100, 3512, 0))
            val cave = TzhaarFightCavesPlugin(p)
            p.setAttribute("fc_wave", 10)
            assertFalse(cave.canLogout(p), "the first request waits for the wave")
            assertTrue(p.getAttribute("fc_safe_logout", false))
            val kih = npc(2734, Location(3100, 3500, 0), cave)
            cave.death(kih, p)
            assertEquals(11, p.getAttribute("fc_wave", -1), "the next wave is kept for the login")
        }
    }
}
