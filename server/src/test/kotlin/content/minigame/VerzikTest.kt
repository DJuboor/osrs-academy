package content.minigame

import content.boss.BossHitListener
import content.boss.BossHits
import content.minigame.theatreofblood.Theatre.Mode
import content.minigame.theatreofblood.Verzik
import content.minigame.theatreofblood.Verzik.Doing
import content.minigame.theatreofblood.Verzik.Fight
import core.api.getScenery
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Verzik Vitur (content.minigame.theatreofblood.Verzik): her shield and the pillars, and what she does flying and as a spider. */
class VerzikTest {
    private fun go(n: Int) = TheatreRig.go(n)
    private fun fighting(name: String, mode: Mode = Mode.NORMAL, block: (Player, Fight) -> Unit) = TheatreRig.inRoom<Fight>(name, Verzik.PLACE, mode) { p, f -> f.begin(); block(p, f) }
    private fun map(f: Fight) = TheatreRig.map(f, 14..50, 8..44)

    private fun hits(p: Player, block: () -> Unit): List<Int> {
        val heard = ArrayList<Int>()
        val ear = BossHitListener { _, who, _, damage, _, _ -> if (who === p) heard += damage }
        BossHits.listeners += ear
        try { block() } finally { BossHits.listeners -= ear }
        return heard
    }

    /** She flies, and is about to attack. */
    private fun Fight.fly() { pulsate(raid.party.first(), 9999); go(17); assertEquals(2, phase) }
    private fun Fight.crawl() { fly(); verzik.skills.lifepoints = 1; verzik.impactHandler.manualHit(raid.party.first(), 9, HitsplatType.NORMAL); go(8); assertEquals(3, phase) }
    private fun Player.well() { skills.lifepoints = 99; skills.prayerPoints = 99.0 }

    @Test fun theRoomIsOpenButForThePillarsAndSheWaitsToBeSpokenTo() = TheatreRig.inRoom<Fight>("verz-way", Verzik.PLACE, Mode.NORMAL) { p, f ->
        assertEquals(Verzik.SEATED, f.verzik.id); assertEquals(6, f.pillars.size)
        go(40)
        assertFalse(f.started)
        val way = Pathfinder.find(p, f.verzik)
        assertTrue(way.isSuccessful && !way.isMoveNear, "to her\n${map(f)}")
        for (x in 19..45 step 2) for (y in listOf(16, 22, 28, 33)) if (f.pillars.none { f.gap(it.npc, f.local(x, y)) == 0 })
            assertTrue(Pathfinder.find(p.location, f.local(x, y)).let { it.isSuccessful && !it.isMoveNear }, "$x $y\n${map(f)}")
        f.begin()
        assertEquals(Verzik.THRONED, f.verzik.id); assertEquals(1500, f.verzik.skills.lifepoints)
    }

    @Test fun aPillarTakesTheBoltForWhoeverIsBehindItUntilItFalls() = fighting("verz-pillar") { p, f ->
        p.location = f.local(24, 28)
        val s = f.shelter(p.location)!!
        assertTrue(hits(p) { go(Verzik.FIRST_BOLT + 7) }.isEmpty())
        assertTrue(185 - s.npc.skills.lifepoints in Verzik.BOLT_ON_PILLAR)
        assertTrue(hits(p) { while (s.standing) { p.well(); go(1) } }.single() in 35..70)
        assertNull(f.shelter(f.local(24, 28)))
        p.location = f.local(32, 20)
        p.well(); p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        assertTrue(hits(p) { go(Verzik.BOLT_EVERY) }.single() in 0..68)
    }

    @Test fun herShieldTakesAllButALittleOfAnythingButPulsate() = fighting("verz-shield") { p, f ->
        repeat(40) {
            assertTrue(f.takes(f.verzik, 60, BattleState(p, f.verzik).apply { style = CombatStyle.MELEE }) in 0..10)
            assertTrue(f.takes(f.verzik, 60, BattleState(p, f.verzik).apply { style = CombatStyle.RANGE }) in 0..3)
        }
        f.pulsate(p, 140); go(1)
        assertEquals(1360, f.verzik.skills.lifepoints)
        f.fly()
        assertEquals(Verzik.FLYING, f.verzik.id); assertEquals(2625, f.verzik.skills.lifepoints)
        assertTrue(f.pillars.none { it.standing })
        assertEquals(f.local(31, 25), f.verzik.location)
        assertEquals(Verzik.THRONE_LOC, getScenery(f.local(30, 36))?.id)
    }

    @Test fun theDawnbringersSpecialIsSwitchedOnByTheBarAndGoesThroughHerShield() = fighting("verz-staff") { p, f ->
        content.minigame.theatreofblood.Dawnbringer.configure()
        p.location = f.local(32, 32)
        p.equipment.replace(core.game.node.item.Item(16678), 3)
        p.getExtension<core.game.node.entity.combat.equipment.WeaponInterface>(core.game.node.entity.combat.equipment.WeaponInterface::class.java)!!.updateInterface()
        p.settings.specialEnergy = 100
        content.interfaces.CombatTabInterface().handle(p, core.game.component.Component(90), 155, 10, -1, -1); go(1)
        assertTrue(p.settings.isSpecialToggled)
        val was = f.verzik.skills.lifepoints
        p.attack(f.verzik); go(8)
        assertEquals(65, p.settings.specialEnergy)
        assertTrue(was - f.verzik.skills.lifepoints >= 75, "${was - f.verzik.skills.lifepoints}")
    }

    @Test fun urnbombsMissWhoeverMovesAndASlamThrowsWhoeverIsBeside() = fighting("verz-fly", Mode.ENTRY) { p, f ->
        f.fly()
        p.location = f.local(39, 26)
        while (f.urns.isEmpty()) { p.well(); go(1) }
        val at = f.urns.keys.single()
        p.location = f.local(39, 30)
        assertTrue(hits(p) { while (at in f.urns) go(1) }.none { it in 10..16 }, "$at")
        val was = f.local(34, 26)
        p.location = was; p.well()
        assertEquals(1, hits(p) { f.slam(p) }.size)
        go(4)
        assertTrue((p.properties.teleportLocation ?: p.location) != was)
    }

    @Test fun matomenosHealHerByWhatTheyHaveLeft() = fighting("verz-reds") { p, f ->
        f.fly()
        p.location = f.local(44, 17)
        f.callReds(); go(1)
        val r = f.reds.single()
        assertEquals(150, r.npc.skills.lifepoints)
        f.verzik.skills.lifepoints = 500
        assertEquals(0, f.takes(f.verzik, 50, null)); assertEquals(550, f.verzik.skills.lifepoints)
        r.npc.skills.lifepoints = 77
        repeat(Verzik.REDS_FEED - 2) { p.well(); p.location = f.local(44, 17); go(1) }
        val before = f.verzik.skills.lifepoints
        repeat(2) { p.well(); go(1) }
        assertTrue(f.reds.isEmpty()); assertTrue(f.verzik.skills.lifepoints >= before + 77)
    }

    @Test fun aMatomenosKilledIsNoLongerShownNorHealsHer() = fighting("verz-red-dead") { p, f ->
        f.fly()
        p.location = f.local(44, 17)
        f.callReds(); go(1)
        assertEquals(1, (f.observe(p)["matomenos"] as List<*>).size)
        val n = f.reds.single().npc
        n.impactHandler.manualHit(p, 200, HitsplatType.NORMAL)
        repeat(12) { p.well(); go(1) }
        assertFalse(n.isActive)
        assertTrue(f.reds.isEmpty()); assertNull(f.observe(p)["matomenos"])
    }

    @Test fun theSpiderDoesHerFourSpecialsInTurn() = fighting("verz-spider", Mode.ENTRY) { p, f ->
        f.crawl()
        val seen = ArrayList<String>()
        var was = 0; var ticks = 0; var webs = 0; var sheltered = false
        while (seen.size < 4 && ticks++ < 400) {
            p.well()
            if (f.pools.isNotEmpty()) { p.location = f.pools[0]; sheltered = true }
            go(1); webs = maxOf(webs, f.webs.size)
            if (f.special != was) { seen += Verzik.Special.values()[was % 4].name; was = f.special }
        }
        assertEquals(listOf("NYLOCAS", "WEBS", "POOLS", "BALL"), seen)
        assertTrue(webs > 10 && sheltered, "$webs webs")
        p.well()
        assertTrue(hits(p) { while (f.ball != null) { p.skills.lifepoints = 99; go(1) } }.contains(74))
    }

    @Test fun aWebHoldsWhoeverStandsOnItAndSnaps() = fighting("verz-web") { p, f ->
        f.crawl()
        p.well(); p.location = f.local(20, 17); f.nextAt = 9999
        f.web(p.location); go(2)
        assertTrue(p.locks.isMovementLocked)
        assertFalse(f.attackable(f.webs.values.single().npc, p, CombatStyle.RANGE))
        assertTrue(hits(p) { go(Verzik.WEB_TICKS) }.single() in 26..55)
        go(2)
        assertFalse(p.locks.isMovementLocked)
        assertNull(getScenery(f.local(20, 17)))
    }

    @Test fun underAFifthATornadoFollowsEachAndHerDeathOpensTheWay() = fighting("verz-end", Mode.ENTRY) { p, f ->
        f.crawl()
        p.location = f.local(44, 17); p.well()
        f.verzik.skills.lifepoints = f.verzik.skills.maximumLifepoints / 6
        go(2)
        assertTrue(f.enraged)
        val t = f.tornadoes.single()
        assertNotNull(t.npc)
        val before = f.verzik.skills.lifepoints
        repeat(10) { if (t.wait == 0) { p.skills.lifepoints = 80; go(1) } }
        assertTrue(t.wait > 0 && t.npc == null); assertTrue(f.verzik.skills.lifepoints > before)
        f.verzik.impactHandler.manualHit(p, 9999, HitsplatType.NORMAL)
        go(1)
        assertTrue(f.over && f.tornadoes.isEmpty())
        repeat(16) { p.well(); go(1) }
        assertEquals(Verzik.WAY, getScenery(f.local(31, 36))?.id)
        assertEquals("won: walk to wayOn and Enter the ${getScenery(f.local(31, 36))!!.name} to go on", f.observe(p)["fight"])
        val foot = InteractionListeners.getOverride(IntType.SCENERY.ordinal, Verzik.WAY, "enter")!!.invoke(p, getScenery(f.local(31, 36))!!)
        val way = Pathfinder.find(p.location, foot)
        assertTrue(way.isSuccessful && !way.isMoveNear, "to the treasure room\n${map(f)}")
        assertEquals(Doing.NOTHING, f.doing)
    }
}
