package tests

import MockPlayer
import TestUtils
import content.area.morulrek.MorUlRek
import content.boss.nex.NexIds
import content.boss.nex.ZaryteCrossbowSpecial
import content.data.consumables.Consumables
import content.minigame.inferno.Inferno
import content.minigame.inferno.InfernoWaves
import content.minigame.inferno.InfernoWaves.Kind
import content.minigame.inferno.Jal
import content.minigame.inferno.ZukFight
import core.api.getAttribute
import core.api.setAttribute
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.update.UpdateSequence
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/**
 * The Inferno (content.minigame.inferno): the wiki's wave table, the Tokkul, Ket-Keh's gate, the supports, the glyph,
 * and TzKal-Zuk fought out, seeded, by a 99 in Morrigan's with a crystal bow, brews, restores and ranging potions. The
 * player is scripted (a fixture: none of this is play for skills, commons or training): one plays the mechanics (behind
 * the glyph when Zuk fires, the sets and Jad killed on the right prayer, the healers tagged), the other shoots Zuk from
 * where it stands. The first must win every fight and the second lose every one. `-Dinferno.n=` sets the fights a side.
 */
class InfernoTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (b in listOf(Jal.Behavior(), Jal.SupportBehavior(), ZukFight.Behavior(), ZukFight.GlyphBehavior(), ZukFight.MejJakBehavior()))
                NPCBehavior.register(b.ids, b) // as ClassScanner does
            if (CombatStyle.RANGE.swingHandler.getSpecial(NexIds.ZARYTE_CROSSBOW) == null) ZaryteCrossbowSpecial().newInstance(null) // Evoke, as the plugin loader registers it
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.SkillRestore()) // a world's own: stats, hitpoints and special energy come back
        }
        /** Zuk fights a side: a played fight turns on its rolls (OSRS's own players lose some), so the claim is a rate. */
        val FIGHTS: Int = Integer.getInteger("inferno.n", 30)
    }

    @Test fun wavesFollowTheWikisTable() {
        val nibs = List(3) { Kind.NIB }
        Assertions.assertEquals(listOf(Kind.BAT) + nibs, InfernoWaves.monsters(1))
        Assertions.assertEquals(List(6) { Kind.NIB }, InfernoWaves.monsters(3), "a nibbler wave")
        Assertions.assertEquals(listOf(Kind.BLOB) + nibs, InfernoWaves.monsters(4))
        Assertions.assertEquals(listOf(Kind.MELEE) + nibs, InfernoWaves.monsters(9))
        Assertions.assertEquals(listOf(Kind.RANGER, Kind.MELEE, Kind.MELEE) + nibs, InfernoWaves.monsters(32))
        Assertions.assertEquals(listOf(Kind.MAGER, Kind.RANGER) + nibs, InfernoWaves.monsters(50))
        Assertions.assertEquals(listOf(Kind.MAGER, Kind.RANGER, Kind.RANGER) + nibs, InfernoWaves.monsters(65))
        Assertions.assertEquals(listOf(Kind.MAGER, Kind.MAGER) + nibs, InfernoWaves.monsters(66))
        Assertions.assertEquals(listOf(Kind.JAD), InfernoWaves.monsters(67))
        Assertions.assertEquals(List(3) { Kind.JAD }, InfernoWaves.monsters(68))
        Assertions.assertEquals(listOf(Kind.ZUK), InfernoWaves.monsters(69))
    }

    @Test fun aWholeRunPays16440Tokkul() {
        Assertions.assertEquals(16_440, InfernoWaves.tokkul(InfernoWaves.LAST, killedZuk = true))
        Assertions.assertEquals(0, InfernoWaves.tokkul(1))
        Assertions.assertTrue(InfernoWaves.tokkul(69) < 16_440)
    }

    @Test fun theMouthOpensOnlyToAFireCapeGivenToKetKeh() {
        TestUtils.getMockPlayer("inferno-gate").use { p ->
            p.location = Inferno.OUTSIDE
            MorUlRek.jumpIn(p)
            Assertions.assertNull(Inferno.run(p), "no cape given: no way in")
            setAttribute(p, Inferno.SACRIFICED, true)
            MorUlRek.jumpIn(p)
            val r = Inferno.run(p)
            Assertions.assertNotNull(r)
            Assertions.assertEquals(r!!.local(Inferno.START.x, Inferno.START.y), p.properties.teleportLocation, "in their own arena")
            Assertions.assertEquals(3, r.supports.size, "three rocky supports")
            r.died()
            Assertions.assertNull(Inferno.run(p))
            Assertions.assertEquals(Inferno.OUTSIDE, p.properties.teleportLocation, "a death wakes at the mouth")
        }
    }

    /** The mouth is a pool nobody can stand beside: Jump-in is made from the ledge, which is walked to from where a
     *  player arrives; and a cape shown at a vent door once passes that player from then on, the way back out too. */
    @Test fun theMouthAndTheVentDoorsAreReachedOnFoot() {
        MorUlRek.Listener().defineListeners()
        Assertions.assertEquals(MorUlRek.LEDGE, core.game.interaction.InteractionListeners.getOverride(core.game.interaction.IntType.SCENERY.ordinal, Inferno.MOUTH, "jump-in")?.invoke(core.game.node.entity.npc.NPC(1), core.game.node.entity.npc.NPC(1)))
        val walk = core.game.world.map.path.Pathfinder.find(Inferno.OUTSIDE, MorUlRek.LEDGE)
        Assertions.assertTrue(walk.isSuccessful && !walk.isMoveNear, "the ledge is walked to from where a death wakes")
        TestUtils.getMockPlayer("inferno-vent").use { p ->
            val door = core.game.world.map.Location.create(2500, 5100, 0)
            p.location = door.transform(-1, 0, 0)
            MorUlRek.passVent(p, door)
            Assertions.assertNull(p.properties.teleportLocation, "no cape ever shown: the heat turns them back")
            p.inventory.add(core.game.node.item.Item(Inferno.FIRE_CAPE))
            MorUlRek.passVent(p, door)
            Assertions.assertEquals(door.transform(1, 0, 0), p.properties.teleportLocation)
            p.inventory.clear(); p.properties.teleportLocation = null
            p.location = door.transform(1, 0, 0)
            MorUlRek.passVent(p, door)
            Assertions.assertEquals(door.transform(-1, 0, 0), p.properties.teleportLocation, "the cape given away since: still let out")
        }
    }

    @Test fun aFallingSupportTakesHalfTheHitpointsBesideIt() {
        TestUtils.getMockPlayer("inferno-support").use { p ->
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 98
            val r = Inferno.enter(p)
            val s = r.supports.first()
            p.location = s.sw.transform(-1, 0, 0)
            r.collapse(s, true)
            TestUtils.advanceTicks(2, false)
            Assertions.assertEquals(49, p.skills.lifepoints)
            Assertions.assertEquals(2, r.supports.size)
            r.end()
        }
    }

    @Test fun theGlyphTakesZuksBlast() {
        TestUtils.getMockPlayer("inferno-glyph").use { p ->
            val r = Inferno.enter(p, InfernoWaves.ZUK_WAVE)
            TestUtils.advanceTicks(Inferno.WAVE_DELAY + 5, false)
            val f = r.zuk!!
            val g = f.glyph!!
            p.location = Location.create(g.location.x + 1, r.local(0, ZukFight.SHIELD_Y.last).y, 0)
            Assertions.assertTrue(f.shielded())
            p.location = r.local(Inferno.START.x, Inferno.START.y)
            Assertions.assertFalse(f.shielded())
            r.end()
        }
    }

    @Test fun zuksSetAndJadComeAtOsrsDistancesFromTheCorners() {
        TestUtils.getMockPlayer("inferno-spawns").use { p ->
            val r = Inferno.enter(p, InfernoWaves.ZUK_WAVE)
            TestUtils.advanceTicks(Inferno.WAVE_DELAY + 5, false)
            p.skills.lifepoints = 100_000
            val f = r.zuk!!
            f.zuk!!.skills.lifepoints = 480
            TestUtils.advanceTicks(1, false)
            val (west, east) = ZukFight.CORNERS.map { r.local(it.first, it.second) }
            fun at(id: Int) = (f.minions + r.monsters).first { it.id == id }
            fun tiles(from: Location, n: NPC) = maxOf(maxOf(n.location.x - from.x, 0, from.x - (n.location.x + n.size() - 1)),
                maxOf(n.location.y - from.y, 0, from.y - (n.location.y + n.size() - 1)))
            // OSRS wiki, Inferno/Strategies: "Attack ranges"
            Assertions.assertEquals(10, tiles(west, at(Inferno.ZUK_JAD)))
            Assertions.assertEquals(8, tiles(east, at(Inferno.ZUK_JAD)))
            TestUtils.advanceTicks(f.setAt - GameWorld.ticks + 1, false)
            Assertions.assertEquals(6, tiles(west, at(Inferno.ZUK_ZEK)))
            Assertions.assertEquals(5, tiles(east, at(Inferno.ZUK_XIL)))
            r.end()
        }
    }

    @Test fun zuksSetTimerStandsStillFrom600UntilJad() {
        TestUtils.getMockPlayer("inferno-set-timer").use { p ->
            val r = Inferno.enter(p, InfernoWaves.ZUK_WAVE)
            TestUtils.advanceTicks(Inferno.WAVE_DELAY + 5, false)
            p.skills.lifepoints = 100_000 // Zuk's blasts aside
            val f = r.zuk!!
            val z = f.zuk!!
            val before = f.setAt
            z.skills.lifepoints = 600
            TestUtils.advanceTicks(1, false)
            Assertions.assertTrue(f.setPaused)
            Assertions.assertEquals(before + 175, f.setAt)
            TestUtils.advanceTicks(100, false)
            z.skills.lifepoints = 480
            TestUtils.advanceTicks(1, false)
            Assertions.assertTrue(f.jadCalled)
            // OSRS wiki (Inferno/Strategies): paused at 600, gaining 105 seconds, and unpaused at 480
            Assertions.assertEquals(before + 175 + 101, f.setAt)
            r.end()
        }
    }

    @Test fun aJalZeksMagicLandsAsOsrsDoes() {
        TestUtils.getMockPlayer("inferno-zek-delay").use { p ->
            val r = Inferno.enter(p, InfernoWaves.ZUK_WAVE)
            p.location = r.local(2270, 5340)
            for (d in listOf(4, 12)) {
                val zek = r.spawn(Inferno.ZUK_ZEK, p.location.transform(-d - 10, 0, 0), null)
                zek.location = p.location.transform(-d - zek.size() + 1, 0, 0) // its east edge d tiles off
                // OSRS wiki, Hit delay: magic lands 1 + (1 + distance) / 3 ticks on
                Assertions.assertEquals(1 + (1 + d) / 3, Jal.swing(zek).swing(zek, p, BattleState(zek, p)))
                zek.clear()
            }
            r.end()
        }
    }

    /** JalTok-Jad's ranged and magic: the prayer is read 3 ticks after he starts them, as his rock falls or his fireball leaves
     *  him, and they land a tick later. */
    /** On Express's 400 ms tick a Jad's prayer is read once his fireball leaves (1.8 s on), as at 600 ms, and it lands with its hit. */
    @Test fun onAFasterTickAJadsPrayerIsReadAsTheFireballLeaves() {
        val was = core.ServerConstants.TICK_MS
        val fire = Jal.attack(Inferno.JAD, core.game.node.entity.combat.CombatStyle.MAGIC)!!
        try {
            for ((ms, lands, cycles) in listOf(Triple(600L, 4, 90 to 150), Triple(400L, 6, 90 to 140), Triple(100L, 4, 90 to 150))) {
                core.ServerConstants.TICK_MS = ms
                assertEquals(lands, fire.lands(5), "at $ms ms")
                assertEquals(cycles, fire.flight(5), "its fireball's first and last client cycle at $ms ms")
            }
        } finally { core.ServerConstants.TICK_MS = was }
    }

    @Test fun jadsPrayerIsReadAsHisRockFallsAndItLandsATickLater() {
        TestUtils.getMockPlayer("inferno-jad-reads").use { p ->
            val r = Inferno.enter(p, 67)
            p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
            p.skills.setStaticLevel(Skills.HITPOINTS, 99)
            // the overhead on for the third tick alone, then for every tick but it
            for (right in listOf(true, false)) {
                val jad = r.spawn(Inferno.ZUK_JAD, r.local(2262, 5340), null)
                p.location = r.local(2272, 5342)
                p.skills.lifepoints = 200
                p.properties.combatPulse.stop()
                val swing = Jal.swing(jad)
                do { // his ranged, one that would hurt
                    val s = BattleState(jad, p)
                    val lands = swing.swing(jad, p, s)
                    if (s.style == CombatStyle.RANGE && s.estimatedHit > 0) {
                        Assertions.assertEquals(4, lands)
                        p.prayer.reset()
                        for (t in 1..lands) {
                            if ((t == Jal.JAD_READS) == right) { if (!p.prayer.get(PrayerType.PROTECT_FROM_MISSILES)) p.prayer.toggle(PrayerType.PROTECT_FROM_MISSILES) } else p.prayer.reset()
                            TestUtils.advanceTicks(1, false)
                        }
                        swing.impact(jad, p, s)
                        break
                    }
                    TestUtils.advanceTicks(Jal.JAD_READS + 1, false)
                } while (true)
                Assertions.assertEquals(right, p.impactHandler.impactQueue.none { it.amount > 0 } && p.skills.lifepoints == 200, "the overhead ${if (right) "on" else "off"} as the rock falls")
                p.impactHandler.impactQueue.clear()
                jad.clear()
            }
            r.end()
        }
    }

    @Test fun aJalXilsSpinesLandTwoTicksLateFromEitherShoulder() {
        TestUtils.getMockPlayer("inferno-xil-delay").use { p ->
            val r = Inferno.enter(p, InfernoWaves.ZUK_WAVE)
            p.location = r.local(2270, 5340)
            val xil = r.spawn(Inferno.ZUK_XIL, p.location.transform(-8, 0, 0), null) // its east edge 6 tiles off
            Assertions.assertEquals(1 + (3 + 6) / 6 + 2, Jal.swing(xil).swing(xil, p, BattleState(xil, p)))
            r.end()
        }
    }

    // ---- TzKal-Zuk fought out ----

    /**
     * What players bring to Zuk, as near as this world has it: a zaryte crossbow with ruby dragon bolts (e) on longrange
     * (OSRS's Zuk kit, where a ruby takes a fifth of his hitpoints up to 110, and Evoke makes it certain) and the best
     * ranged armour (Morrigan's), with Ava's, a fury, zaryte vambraces, ranger boots, an archers' ring and an elysian, under
     * Rigour: InfernoHitChanceTest's ZCB kit, the one the monsters' stats are set against. A toxic blowpipe with dragon
     * darts is carried for the set's ranger and the healers, as OSRS's Inferno/Strategies has it, wherever one is in its
     * reach (5 tiles on rapid, 7 on longrange).
     */
    private val GEAR = listOf(13876 to EquipmentContainer.SLOT_HAT, 13870 to EquipmentContainer.SLOT_CHEST, 13873 to EquipmentContainer.SLOT_LEGS,
        NexIds.ZARYTE_CROSSBOW to EquipmentContainer.SLOT_WEAPON, 6585 to EquipmentContainer.SLOT_AMULET,
        10499 to EquipmentContainer.SLOT_CAPE, 16013 to EquipmentContainer.SLOT_HANDS, 2577 to EquipmentContainer.SLOT_FEET, 6733 to EquipmentContainer.SLOT_RING,
        13742 to EquipmentContainer.SLOT_SHIELD)
    private val RUBY_DRAGON_BOLTS_E = 16038
    /** The zaryte crossbow's reach on longrange, a tile past other crossbows' as in OSRS. */
    private val RANGE = 10
    private val ELYSIAN = 13742
    private val BLOWPIPE = 15703
    private val DRAGON_DART = 11230
    /** The blowpipe's reach on rapid and on longrange. */
    private val PIPE_RAPID = 5
    private val PIPE_LONG = 7
    /** What players carry to Zuk: Saradomin brews, super restores and ranging potions, every dose the game's own. */
    private val BREW = intArrayOf(6685, 6687, 6689, 6691)
    private val RESTORE = intArrayOf(3024, 3026, 3028, 3030)
    private val RANGING = intArrayOf(2444, 169, 171, 173)

    private fun fighter(name: String): MockPlayer {
        val p = TestUtils.getMockPlayer(name)
        UpdateSequence.renderablePlayers.add(p) // twice on the list: he moves twice a tick. At a person's pace this play loses to Zuk at once
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.HITPOINTS, Skills.AGILITY)) p.skills.setStaticLevel(s, 99)
        p.skills.lifepoints = 99
        p.skills.prayerPoints = 99.0
        for ((id, slot) in GEAR) p.equipment.replace(Item(id), slot)
        p.equipment.replace(Item(RUBY_DRAGON_BOLTS_E, 2000), EquipmentContainer.SLOT_ARROWS)
        EquipmentContainer.updateBonuses(p)
        p.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_LONG_RANGE, WeaponInterface.BONUS_RANGE)
        p.inventory.add(Item(BREW[0], 14))
        p.inventory.add(Item(RESTORE[0], 10))
        p.inventory.add(Item(RANGING[0], 4))
        p.settings.isRunToggled = true
        setAttribute(p, "/save:prayer:rigor", true) // the dexterous scroll read
        setAttribute(p, "/save:academy:zulrah:blowpipe-darts", "$DRAGON_DART:2000")
        p.properties.isRetaliating = false
        return p
    }

    private class State { var nextSip = 0; var brews = 0 }

    /** A sip of the first of [doses] carried, by the game's own potion. */
    /** Doses of [ids] (4-dose first) carried. */
    private fun doses(p: MockPlayer, ids: IntArray) = ids.indices.sumOf { (4 - it) * p.inventory.getAmount(ids[it]) }

    private fun sip(p: MockPlayer, doses: IntArray): Boolean {
        val id = doses.firstOrNull { p.inventory.getAmount(it) > 0 } ?: return false
        Consumables.getConsumableById(id)!!.consumable.consume(p.inventory.get(p.inventory.getSlot(Item(id))), p)
        return true
    }

    /**
     * One sip each 3 ticks: a brew at 80 hitpoints or below (Jad's 97 never meets less than 17 unprayed), a restore below 25 prayer or after three brews (their drain), a
     * ranging potion once its boost is gone; Rigour and [protect] up.
     */
    private fun upkeep(p: MockPlayer, s: State, t: Int, protect: PrayerType?) {
        if (t >= s.nextSip && p.skills.lifepoints > 0) {
            val sipped = when {
                p.skills.lifepoints <= 80 && sip(p, BREW) -> { s.brews++; true }
                (p.skills.prayerPoints < 25 || s.brews >= 3) && sip(p, RESTORE) -> { s.brews = 0; true }
                p.skills.getLevel(Skills.RANGE) <= p.skills.getStaticLevel(Skills.RANGE) && sip(p, RANGING) -> true
                else -> false
            }
            if (sipped) s.nextSip = t + 3
        }
        for (pr in listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (pr != protect && p.prayer.get(pr)) p.prayer.toggle(pr)
        for (pr in listOfNotNull(PrayerType.RIGOR, protect)) if (!p.prayer.get(pr) && p.skills.prayerPoints > 0) p.prayer.toggle(pr)
    }

    /** The crossbow and elysian, or the blowpipe (two-handed), on rapid or longrange: a switch as players make it. */
    private fun wield(p: MockPlayer, pipe: Boolean, long: Boolean = true) {
        val w = p.equipment[EquipmentContainer.SLOT_WEAPON]?.id
        if (pipe && w != BLOWPIPE) {
            p.equipment.replace(Item(BLOWPIPE, 1, 16383), EquipmentContainer.SLOT_WEAPON)
            p.equipment.replace(null, EquipmentContainer.SLOT_SHIELD)
        } else if (!pipe && w != NexIds.ZARYTE_CROSSBOW) {
            p.equipment.replace(Item(NexIds.ZARYTE_CROSSBOW), EquipmentContainer.SLOT_WEAPON)
            p.equipment.replace(Item(ELYSIAN), EquipmentContainer.SLOT_SHIELD)
        }
        if (w != p.equipment[EquipmentContainer.SLOT_WEAPON]?.id) EquipmentContainer.updateBonuses(p)
        p.properties.attackStyle = WeaponInterface.AttackStyle(if (long) WeaponInterface.STYLE_LONG_RANGE else WeaponInterface.STYLE_RAPID, WeaponInterface.BONUS_RANGE)
    }

    /**
     * The fastest weapon and style that reach [n] from where the player stands: for a ranger or healer the blowpipe on
     * rapid, then on longrange; else (and for them out of its reach) the crossbow on rapid, then on longrange.
     */
    private fun arm(p: MockPlayer, n: NPC) {
        val ways = if (n.id in PIPED) listOf(true to false, true to true, false to false) else listOf(false to false)
        for ((pipe, long) in ways) { wield(p, pipe, long); if (inReach(p, n)) return }
        wield(p, false, true)
    }

    /** The worn weapon's reach in its style: the blowpipe 5 (7 on longrange), the zaryte crossbow 8 (10). */
    private fun weaponReach(p: MockPlayer): Int {
        val long = p.properties.attackStyle.style == WeaponInterface.STYLE_LONG_RANGE
        return if (p.equipment[EquipmentContainer.SLOT_WEAPON]?.id == BLOWPIPE) (if (long) PIPE_LONG else PIPE_RAPID) else if (long) RANGE else RANGE - 2
    }

    private fun swingAt(p: MockPlayer, target: NPC?) {
        val pulse = p.properties.combatPulse
        if (target == null) { pulse.stop(); return }
        if (pulse.getVictim() !== target || !pulse.isAttacking) p.attack(target)
    }

    private fun dist(a: Location, b: Location) = maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y))

    /** Whether the crossbow reaches [n] from where [p] stands, without a step. */
    private fun inReach(p: MockPlayer, n: NPC) = CombatStyle.RANGE.swingHandler.canSwing(p, n) == InteractionType.STILL_INTERACT

    /** Tiles from [p] to the nearest tile [n] stands on (Chebyshev). */
    private fun reach(p: MockPlayer, n: NPC): Int {
        val s = n.size()
        val dx = maxOf(n.location.x - p.location.x, 0, p.location.x - (n.location.x + s - 1))
        val dy = maxOf(n.location.y - p.location.y, 0, p.location.y - (n.location.y + s - 1))
        return maxOf(dx, dy)
    }

    private fun prayerFor(style: CombatStyle?) = when (style) {
        CombatStyle.MELEE -> PrayerType.PROTECT_FROM_MELEE
        CombatStyle.RANGE -> PrayerType.PROTECT_FROM_MISSILES
        else -> PrayerType.PROTECT_FROM_MAGIC
    }

    /** Who the blowpipe is for: the set's ranger and the healers (Jad's and Zuk's). */
    private val PIPED = setOf(Inferno.ZUK_XIL, Inferno.ZUK_HURKOT, Inferno.MEJJAK)

    /** Ticks a Jad (and his healers) is given before a set may join him. */
    private val JAD_WINDOW = 330
    /** The most one shot takes off Zuk: a ruby's cap from the zaryte crossbow. */
    private val ZUK_SHOT = 110

    /**
     * Whether to shoot Zuk, as OSRS's Inferno/Strategies plays him: never with a ranger, Jad or a healer of Jad's standing.
     * A set's mager stays tagged on the player (Protect from Magic) while Zuk is shot, but is killed before Zuk reaches
     * 480 (Jad) or 240 (the healers). At 600 the set timer gains 175 ticks and stands still until Jad comes, so without a
     * set up 600 is crossed only when what is left of it then gives Jad his window before the set; otherwise Zuk waits
     * above 600 for the set. After Jad, Zuk is held above 240 until the next set has come ([setAfterJad]).
     */
    private fun zukOpen(f: ZukFight, z: NPC, live: List<NPC>, now: Int, setAfterJad: Boolean): Boolean {
        if (live.any { it.id == Inferno.ZUK_XIL || it.id == Inferno.ZUK_JAD || it.id == Inferno.ZUK_HURKOT }) return false
        val after = z.skills.lifepoints - ZUK_SHOT
        val window = f.setPaused || after > 600 || f.setAt + 175 - now >= JAD_WINDOW
        if (live.any { it.id == Inferno.ZUK_ZEK }) return after > 240 && (f.jadCalled || after > 480 && window)
        if (f.jadCalled) return after > 240 || setAfterJad
        return window
    }

    internal data class Result(val won: Boolean, val ticks: Int, val detail: String) {
        override fun toString() = "${if (won) "won" else "LOST"} t$ticks $detail"
    }

    /** One TzKal-Zuk fight. */
    internal fun zuk(seed: Long, plays: Boolean): Result {
        platform.rl.Seed.seed(seed)
        val p = fighter("zuk-${if (plays) "p" else "i"}$seed")
        val s = State()
        val r = Inferno.enter(p, InfernoWaves.ZUK_WAVE)
        var t = 0
        val trace = StringBuilder()
        var open = 0
        var lastZ = -1
        var lastHp = p.skills.lifepoints
        val hits = ArrayDeque<String>()
        val dealt = IntArray(2)
        val spent = IntArray(2)
        var rubies = 0
        var lastSet = -1
        var lastJad = -1
        var jadSeen: content.minigame.inferno.JalAttack? = null
        var jadAt = 0
        var sets = ""
        var evokes = 0
        var lastSpec = p.settings.specialEnergy
        var setAfterJad = false
        var piped = 0
        val seen = BooleanArray(5)
        try {
            while (t < 4000 && !r.over && p.skills.lifepoints > 0) {
                TestUtils.advanceTicks(1, false)
                t++
                val f = r.zuk ?: continue
                val z = f.zuk ?: continue
                if (!f.alive(z)) break
                if (t % 100 == 0) trace.append(" z${z.skills.lifepoints}g${f.glyph?.skills?.lifepoints}@$t")
                // the fight's turns: 600 (P), Jad called (J), a set's ranger (X) and mager (K), Zuk's healers healing (M), in
                // and out (lower case)
                val events = listOf('P' to f.setPaused, 'J' to f.jadCalled,
                    'X' to (f.minions + r.monsters).any { f.alive(it) && it.id == Inferno.ZUK_XIL }, 'K' to (f.minions + r.monsters).any { f.alive(it) && it.id == Inferno.ZUK_ZEK },
                    'M' to r.monsters.any { f.alive(it) && it.id == Inferno.MEJJAK && f.isHealing(it) })
                for ((i, e) in events.withIndex()) if (e.second != seen[i]) { seen[i] = e.second; trace.append(" ${if (e.second) e.first else e.first.lowercaseChar()}@$t") }
                // Zuk reads the player where the last tick left him, against the glyph a step on: a blast due next tick
                if (f.nextAttack == GameWorld.ticks) {
                    val g = f.glyph
                    val gx = f.glyphXIn(0)
                    val row = r.local(0, ZukFight.SHIELD_Y.first).y
                    if (g == null || !f.alive(g) || p.location.x - gx !in -1..3 || p.location.y - row !in 0..2) { open++; trace.append(" OPEN@$t") }
                }
                // stamina potions: the run never runs out
                p.settings.runEnergy = 100.0
                if (!p.settings.isRunToggled) p.settings.isRunToggled = true
                if (!plays) { upkeep(p, s, t, null); swingAt(p, z); continue }
                val now = GameWorld.ticks
                // Zuk's minions and Jad's healers (the run's, not the fight's)
                val live = (f.minions + r.monsters).distinct().filter { f.alive(it) && it !== z && it !== f.glyph }
                if (live.any { it.id == Inferno.ZUK_JAD } && lastJad < 0) lastJad = t
                if (live.none { it.id == Inferno.ZUK_JAD } && lastJad >= 0) { sets += " jad${t - lastJad}t"; lastJad = -1 }
                if (live.any { it.id == Inferno.ZUK_ZEK } && lastSet < 0) { lastSet = t; if (f.jadCalled) setAfterJad = true }
                if (live.none { it.id == Inferno.ZUK_ZEK || it.id == Inferno.ZUK_XIL } && lastSet >= 0) { sets += " set${t - lastSet}t"; lastSet = -1 }
                val busy = if (live.isEmpty()) 0 else 1
                if (lastZ >= 0) {
                    dealt[busy] += maxOf(0, lastZ - z.skills.lifepoints); spent[busy]++
                    // a ruby's proc on Zuk takes exactly a fifth of what he had, a tenth stronger, up to 110
                    val ruby = minOf(110, (lastZ * 0.20 * 1.1).toInt())
                    if (ruby > 0 && lastZ - z.skills.lifepoints == ruby) rubies++
                }
                lastZ = z.skills.lifepoints
                if (p.settings.specialEnergy < lastSpec) evokes++
                lastSpec = p.settings.specialEnergy
                if (p.equipment[EquipmentContainer.SLOT_WEAPON]?.id == BLOWPIPE) piped++
                // the last few hits taken, for a death: how much, who was on the player, whether the glyph covered him
                if (p.skills.lifepoints < lastHp) {
                    hits.addLast("t$t -${lastHp - p.skills.lifepoints}${live.filter { it.properties.combatPulse.getVictim() === p }.map { it.id - 9000 }} ${if (f.shielded()) "c" else "o"} p${p.skills.prayerPoints.toInt()}${listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC).filter { p.prayer.get(it) }.map { it.name.substring(13, 16) }}")
                    if (hits.size > 6) hits.removeFirst()
                }
                lastHp = p.skills.lifepoints
                // pray against what is on the player: a Jad's last swing, else a Zek's magic, else a Xil's missiles
                val on = live.filter { it.properties.combatPulse.getVictim() === p }
                val jad = on.firstOrNull { it.id == Inferno.ZUK_JAD }
                upkeep(p, s, t, when {
                    // Jad's magic and range are read 3 ticks after he starts them: pray what he just threw; between throws,
                    // beside him, melee (read as it goes out, no time to see it)
                    jad != null -> {
                        val a = Jal.swing(jad).current
                        if (a !== jadSeen) { jadSeen = a; jadAt = t }
                        if (a != null && a.told && t - jadAt <= Jal.JAD_READS) prayerFor(a.style)
                        else if (CombatStyle.MELEE.swingHandler.canSwing(jad, p) == InteractionType.STILL_INTERACT) PrayerType.PROTECT_FROM_MELEE
                        else prayerFor(a?.style)
                    }
                    on.any { it.id == Inferno.ZUK_ZEK } -> PrayerType.PROTECT_FROM_MAGIC
                    on.any { it.id == Inferno.ZUK_XIL } -> PrayerType.PROTECT_FROM_MISSILES
                    on.isNotEmpty() -> PrayerType.PROTECT_FROM_MELEE
                    else -> PrayerType.PROTECT_FROM_MAGIC
                })
                // players' order: a healer still healing (a tag stops it), anything still on the glyph (the one in reach, else
                // the nearest), Jad's tagged healers, Jad, the Xil, Zuk's tagged healers, Zuk, and last the tagged Zek
                fun healing(n: NPC) = if (n.id == Inferno.MEJJAK) f.isHealing(n) else n.id == Inferno.ZUK_HURKOT && getAttribute<NPC?>(n, Jal.HEALING, null) != null
                val order = listOfNotNull(
                    live.filter { healing(it) }.minByOrNull { reach(p, it) },
                    // what is on the glyph: whichever the weapon reaches now, else the nearest
                    live.filter { it.id != Inferno.MEJJAK && it.id != Inferno.ZUK_HURKOT && it.properties.combatPulse.getVictim() !== p }.let { on -> on.firstOrNull { inReach(p, it) } ?: on.minByOrNull { reach(p, it) } },
                    // a tagged healer left alive goes back to its Jad once the glyph has taken the player off, and Zuk's rain lava
                    live.filter { it.id == Inferno.ZUK_HURKOT }.minByOrNull { reach(p, it) },
                    live.firstOrNull { it.id == Inferno.ZUK_JAD }, live.firstOrNull { it.id == Inferno.ZUK_XIL },
                    live.filter { it.id == Inferno.MEJJAK }.minByOrNull { reach(p, it) }, z.takeIf { zukOpen(f, z, live, now, setAfterJad) },
                    live.firstOrNull { it.id == Inferno.ZUK_ZEK })
                val g = f.glyph
                if (g == null || !f.alive(g)) {
                    order.firstOrNull()?.let { arm(p, it) }
                    if (!p.walkingQueue.hasPath()) swingAt(p, order.firstOrNull())
                    continue
                }
                if (order.isEmpty()) { // holding Zuk for the set: behind the glyph
                    p.properties.combatPulse.stop()
                    wield(p, false)
                    if (p.settings.isSpecialToggled) p.settings.setSpecialToggled(true)
                    val dt = maxOf(0, f.nextAttack - now)
                    val home = Location.create(f.glyphXIn(dt) + 1, r.local(0, ZukFight.SHIELD_Y.first).y + 2, 0)
                    if (p.location != home && !p.walkingQueue.hasPath()) Pathfinder.find(p, home).walk(p)
                    continue
                }
                // behind the glyph for each of Zuk's blasts, as OSRS's guide has it ("never worth it to get in an extra
                // hit if it means risking a Zuk hit"): the player stands in the 5x3 the glyph will cover when Zuk next
                // fires, on its tile nearest what he shoots, and shoots only what his weapon reaches from where he stands;
                // he never chases a target out of that cover
                val dt = maxOf(0, f.nextAttack - now) // Zuk reads where this tick leaves the player and the glyph once it reaches 0
                val gx = f.glyphXIn(dt)
                val want = order.first()
                val far = reach(p, want)
                arm(p, want)
                val row = r.local(0, ZukFight.SHIELD_Y.first).y
                // a set coming: on the cover's side nearest where its mager comes, to tag it first
                val setSoon = want === z && !f.setPaused && f.setAt - now in 0..12
                val aimX = if (setSoon) r.local(ZukFight.ZEK_AT.first, ZukFight.ZEK_AT.second).x else want.centerLocation.x
                val home = Location.create(aimX.coerceIn(gx - 1, gx + 3), if (want.location.y > row + 2) row + 2 else row, 0)
                val safe = p.location.x - gx in -1..3 && p.location.y - row in 0..2
                val back = (dist(p.location, home) + 1) / 2
                // a shot where he stands if it keeps him covered, or leaves time to get back before the blast; out of the
                // cover only to tag what is on the glyph or stop a healer, and only when the run out, the wait for the
                // weapon, the shot and the run back fit before Zuk fires. A tag still to make keeps the weapon ready: no
                // other shot while one is owed
                val tag = (want.id != Inferno.MEJJAK && want.properties.combatPulse.getVictim() !== p) || healing(want)
                val out = if (inReach(p, want)) 0 else maxOf(1, far - weaponReach(p))
                val ready = maxOf(0, p.properties.combatPulse.getNextAttack() - now)
                val trip = maxOf((out + 1) / 2, ready) + 1 + (dist(p.location, home) + out + 1) / 2 + 1
                val target = when {
                    !safe && dt <= back + 2 -> null
                    want === z && !f.setPaused && f.setAt - now in 0..5 -> null // the crossbow ready for the set's first tag
                    out == 0 -> want
                    tag && trip <= dt -> want
                    tag -> null
                    else -> order.firstOrNull { inReach(p, it) }
                }
                (p.properties.combatPulse.getVictim() as? NPC)?.let { v -> if (v !== target) p.properties.combatPulse.stop() }
                if (target == null) {
                    p.properties.combatPulse.stop()
                    if (p.location != home && (!p.walkingQueue.hasPath() || !safe)) Pathfinder.find(p, home).walk(p)
                }
                // Evoke on Zuk whenever the bar holds it (75%): his ruby certain
                if ((target === z && p.settings.specialEnergy >= 75) != p.settings.isSpecialToggled) p.settings.setSpecialToggled(true)
                if (target != null) swingAt(p, target)
            }
            val won = Inferno.killCount(p) > 0
            return Result(won, t, "zuk ${r.zuk?.zuk?.skills?.lifepoints} hp ${p.skills.lifepoints} brew doses ${doses(p, BREW)}/56 restore doses ${doses(p, RESTORE)}/40 open $open dealt ${dealt[0]}/${spent[0]}t alone ${dealt[1]}/${spent[1]}t with minions rubies $rubies evokes $evokes piped ${piped}t$sets$trace${if (won) "" else " last $hits"}")
        } finally {
            r.end()
            p.close()
        }
    }

    /**
     * Played, Zuk falls in at least a third of the fights; ignored, never. The bot wins about 2 in 3 (20 of 30).
     * A fight does not replay exactly from its seed in a JVM's first fights, so the bar sits near 3 sigma under.
     */
    @Test fun aPlayerPlayingZuksMechanicsWinsAndOneIgnoringThemLoses() {
        val played = (1..FIGHTS).map { zuk(it.toLong(), true) }
        val ignored = (1..FIGHTS).map { zuk(it.toLong(), false) }
        println("Zuk played: $played")
        println("Zuk ignored: $ignored")
        Assertions.assertTrue(played.count { it.won } * 3 >= FIGHTS, "played: $played")
        Assertions.assertTrue(ignored.none { it.won }, "ignored: $ignored")
    }
}
