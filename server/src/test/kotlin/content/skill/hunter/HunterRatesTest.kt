package content.skill.hunter

import TestUtils
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** How often each Hunter creature is caught: the numbers Mod Ash gave and the Old School wiki charts. */
class HunterRatesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
    }

    private fun trap(npc: Int): CatchRate = (Traps.getNode(npc)!![1] as TrapNode).rate

    private fun hunter(name: String, level: Int, body: (Player) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        p.skills.setStaticLevel(Skills.HUNTER, level)
        p.skills.setLevel(Skills.HUNTER, level)
        HunterManager().login(p)
        body(p)
    }

    /** The share of [n] rolls that catch, in percent. */
    private fun share(n: Int = 40_000, roll: () -> Boolean) = (1..n).count { roll() } * 100.0 / n

    @Test fun eachCreatureIsCaughtAsOftenAsJagexSays() {
        // creature, its rate, a level, the chance there in percent (the wiki's words or its chart)
        val said = listOf(
            Triple("crimson swift", trap(5073), 1 to 39.0), Triple("golden warbler", trap(5075), 1 to 36.0),
            Triple("copper longtail", trap(5076), 1 to 33.0), Triple("cerulean twitch", trap(5074), 1 to 32.0),
            Triple("tropical wagtail", trap(5072), 1 to 29.0), Triple("chinchompa", trap(5079), 53 to 57.0),
            Triple("red chinchompa", trap(5080), 99 to 89.0), Triple("swamp lizard", trap(5117), 29 to 55.0),
            Triple("orange salamander", trap(5114), 47 to 56.0), Triple("red salamander", trap(5115), 59 to 56.0),
            Triple("red salamander", trap(5115), 99 to 94.0), Triple("black salamander", trap(5116), 67 to 56.0),
            Triple("black salamander", trap(5116), 99 to 83.0), Triple("imp", trap(708), 99 to 77.0),
            Triple("wild kebbit", trap(5089), 23 to 43.0), Triple("barb-tailed kebbit", trap(5088), 33 to 75.0),
            Triple("prickly kebbit", trap(5086), 37 to 31.0), Triple("sabre-toothed kebbit", trap(5087), 51 to 81.0),
            Triple("spotted kebbit", FalconCatch.SPOTTED_KEBBIT.rate, 1 to 10.0), Triple("dark kebbit", FalconCatch.DARK_KEBBIT.rate, 99 to 99.0),
            Triple("dashing kebbit", FalconCatch.DASHING_KEBBIT.rate, 99 to 80.0), Triple("black warlock", BNetTypes.BLACK_WARLOCK.node.rate, 45 to 57.0),
            Triple("baby impling", BNetTypes.BABY_IMPLING.node.rate, 17 to 52.0), Triple("nature impling", BNetTypes.NATURE_IMPLING.node.rate, 99 to 79.0),
            Triple("magpie impling", BNetTypes.MAGPIE_IMPLING.node.rate, 65 to 47.0), Triple("ninja impling", BNetTypes.NINJA_IMPLING.node.rate, 99 to 59.0),
            Triple("dragon impling", BNetTypes.DRAGON_IMPLING.node.rate, 83 to 41.0), Triple("dragon impling", BNetTypes.DRAGON_IMPLING.node.rate, 99 to 49.0),
        )
        for ((name, rate, at) in said) assertEquals(at.second, rate.percent(at.first), 1.01, "$name at ${at.first}")
        assertEquals(100.0, trap(5117).percent(67), "a swamp lizard after 66")
        assertEquals(100.0, trap(5114).percent(89), "an orange salamander after 88")
    }

    @Test fun everyCreatureCanBeMissedOrCaughtAtItsOwnLevel() {
        for (t in Traps.values()) if (t != Traps.RABBIT_SNARE) for (n in t.nodes)
            assertTrue(n.rate.percent(n.level) in 30.0..85.0, "${n.npcIds[0]} at ${n.level}: ${n.rate.percent(n.level)}")
        for (t in BNetTypes.values()) assertTrue(t.node.rate.percent(t.node.level) in 30.0..85.0, "$t: ${t.node.rate.percent(t.node.level)}")
        for (f in FalconCatch.values()) assertTrue(f.rate.percent(f.level) in 30.0..85.0, "$f")
    }

    @Test fun aTrapRollsItsCreaturesRateWithItsOwnBaitAndSmoke() = hunter("traprates", 63) { p ->
        val red = Traps.getNode(5080)!![1] as TrapNode
        fun trap(bait: Int?, smoked: Boolean) = TrapWrapper(p, Traps.BOX_TRAP, Scenery(19187, p.location, 10, 0)).also { w ->
            if (bait != null) { p.inventory.add(Item(bait)); w.bait(Item(bait)) }
            w.isSmoked = smoked
        }
        val plain = red.rate.percent(63)
        for ((w, bonus) in listOf(trap(null, false) to 0.0, trap(Items.SPICY_MINCED_MEAT_9996, false) to 3.0, trap(Items.SPICY_TOMATO_9994, false) to 0.0,
                                  trap(null, true) to 2.0, trap(Items.SPICY_MINCED_MEAT_9996, true) to 5.0)) {
            assertEquals(bonus, w.getBonus(red))
            assertEquals(plain + bonus, share { w.type.settings.isSuccess(w, red) }, 1.2)
        }
        // camouflage adds nothing (Mod Ash)
        for (id in listOf(10045, 10043, 10041)) p.equipment.add(Item(id), true, false)
        assertEquals(0.0, trap(null, false).getBonus(red))
        // a boost counts
        p.skills.setLevel(Skills.HUNTER, 70)
        val w = trap(null, false)
        assertEquals(red.rate.percent(70), share { w.type.settings.isSuccess(w, red) }, 1.2)
    }

    @Test fun aDeadfallCanMissAndTheBoulderIsReadyAgain() = hunter("deadfall", 23) { p ->
        val at = Location.create(2316, 3523, 0)
        p.location = at.transform(1, 0, 0)
        val manager = HunterManager.getInstance(p)
        val wild = Traps.getNode(5089)!![1] as TrapNode
        var caught = 0; var missed = 0
        repeat(60) {
            val npc = NPC(5089, at.transform(1, 0, 0)).also { n -> n.isWalks = false; n.init() }
            val set = core.game.node.scenery.SceneryBuilder.add(Scenery(19206, at, 10, 0))
            p.inventory.add(Item(Items.LOGS_1511))
            assertTrue(manager.register(Traps.DEAD_FALL, Item(1511), set))
            val w = manager.traps.single()
            Traps.DEAD_FALL.settings.catchNpc(w, wild, npc)
            TestUtils.advanceTicks(6, false)
            if (w.isCaught) { caught++; manager.deregister(w); w.type.settings.clear(w, 1) }
            else {
                missed++
                assertTrue(manager.traps.isEmpty(), "the trap is gone")
                assertEquals(19205, core.game.world.map.RegionManager.getObject(at)?.id, "the boulder can be set again")
            }
            npc.clear()
            p.inventory.clear()
        }
        assertTrue(caught > 8 && missed > 8, "caught $caught, missed $missed")
    }

    @Test fun pawyasComeOnlyToAPapaya() = hunter("pawya", 66) { p ->
        val pawya = Traps.getNode(7012)!![1] as TrapNode
        val npc = NPC(7012, p.location)
        fun trap(bait: Int?) = TrapWrapper(p, Traps.BOX_TRAP, Scenery(19187, p.location, 10, 0)).also { w -> if (bait != null) { p.inventory.add(Item(bait)); w.bait(Item(bait)) } }
        assertFalse(pawya.canCatch(trap(null), npc))
        assertFalse(pawya.canCatch(trap(Items.BANANA_1963), npc))
        assertTrue(pawya.canCatch(trap(Items.PAPAYA_FRUIT_5972), npc))
    }

    @Test fun butterfliesAreCaughtBareHandedAtTheLevelsItTakes() = hunter("barehand", 85) { p ->
        p.skills.setStaticLevel(Skills.AGILITY, 80)
        p.skills.setLevel(Skills.AGILITY, 80)
        val type = BNetTypes.SAPPHIRE_GLACIALIS
        assertTrue(type.node.isBareHand(p))
        val before = p.skills.getExperience(Skills.HUNTER) to p.skills.getExperience(Skills.AGILITY)
        var tries = 0
        while (p.skills.getExperience(Skills.HUNTER) == before.first && tries++ < 20) {
            val npc = NPC(5084, p.location.transform(1, 0, 0)).also { it.isWalks = false; it.init() }
            type.handle(p, npc)
            TestUtils.advanceTicks(6, false)
            npc.clear()
        }
        assertTrue(p.skills.getExperience(Skills.HUNTER) > before.first, "Hunter experience, with no net and no jar")
        assertTrue(p.skills.getExperience(Skills.AGILITY) > before.second, "Agility experience")
        // a net in hand, or too low a level: not bare-handed
        p.equipment.add(Item(Items.BUTTERFLY_NET_10010), true, false)
        assertFalse(type.node.isBareHand(p))
        p.equipment.clear()
        p.skills.setLevel(Skills.AGILITY, 79)
        assertFalse(type.node.isBareHand(p))
    }

    @Test fun aPolarKebbitSlipsOnlyABeginner() {
        val polar = PolarKebbitHunting()
        for ((level, misses) in listOf(1 to 7.0, 2 to 3.5, 3 to 0.0, 50 to 0.0)) hunter("polar$level", level) { p ->
            assertEquals(misses, share { polar.misses(p) }, 0.6, "level $level")
        }
    }
}
