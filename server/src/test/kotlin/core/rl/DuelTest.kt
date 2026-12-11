package core.rl

import core.game.interaction.Clocks
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import org.rs09.consts.Items
import platform.agent.Tools
import platform.rl.Duel

/**
 * The duel task: a pair of melee pures fights in its zone east of the Duel Arena. The mechanics a fight turns on, to the tick (eating
 * and its cost to the next swing, the combo eat, the whip's speed, the dragon dagger's spec, protection in PvP), a death
 * ending both episodes without the death sequence, the pair starting over together, and one seed replaying.
 */
@Suppress("UNCHECKED_CAST")
class DuelTest {
    companion object {
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            content.item.PunctureSpecialHandler().newInstance(null) // the dragon dagger's spec (a plugin the class scan registers)
            content.item.JudgementSpecialHandler().newInstance(null); content.item.SliceAndDiceSpecialHandler().newInstance(null) // the NH build's: godsword, claws,
            content.item.QuickSmashSpecialHandler().newInstance(null) // and the granite maul
            core.game.global.action.EquipHandler().defineListeners() // a gear switch is the client's Wield click
            content.item.ItemQuestRequirementListener().defineListeners() // the dragon dagger wants Lost City (the build has it)
            content.skill.magic.IceSpells().newInstance(null); content.skill.magic.BloodSpells().newInstance(null) // the tribrid's Ancient spells
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen()) // the ice's timers (the class scan registers them)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val A = "rlduela"
        private const val B = "rlduelb"
        private var arenaUp = false // the Duel Arena's zones, registered once (a lean world has no class scan)
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun act(vararg h: Pair<String, Int>) = Duel.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private val idle = act()
    private fun reset(seed: Long = 11L, task: String = "duel_pure") = (tool("env_reset", "players" to listOf(A, B), "task" to task, "seed" to seed)["agents"] as List<Map<String, Any?>>)
    private fun obs(r: Map<String, Any?>, entry: String) = (r["obs"] as Map<String, List<Double>>)[entry]!!
    private fun step(a: List<Int>?, b: List<Int>?, ticks: Int = 1) =
        tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, b), "ticks" to ticks)["agents"] as List<Map<String, Any?>>
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private fun count(p: Player, id: Int) = p.inventory.getAmount(id)
    private fun mask(r: Map<String, Any?>, head: String) = (r["mask"] as Map<String, List<Int>>)[head]!!

    private fun duel(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    @Test fun aPairStartsDressedSideBySideInTheZone() = duel {
        val r = reset()
        val a = p(A); val b = p(B)
        assertEquals(Duel.ANCHOR, a.location); assertEquals(Duel.ANCHOR.transform(1, 0, 0), b.location)
        assertEquals(Items.ABYSSAL_WHIP_4151, a.equipment[3]?.id)
        assertEquals(19, count(a, Items.SHARK_385)); assertEquals(4, count(a, Items.COOKED_KARAMBWAN_3144)); assertEquals(1, count(a, Items.DRAGON_DAGGERP_PLUS_PLUS_5698))
        assertEquals(90, a.skills.lifepoints); assertEquals(52.0, a.skills.prayerPoints); assertEquals(100, a.settings.specialEnergy)
        assertTrue(a.skullManager.isWilderness, "the zone lets players fight")
        val c = (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel"]!!
        for (e in c["observation"] as List<Map<String, Any?>>) assertEquals((e["shape"] as List<Int>)[0], ((r[0]["obs"] as Map<*, *>)[e["name"]] as List<*>).size, "${e["name"]}")
        for (m in c["masks"] as List<Map<String, Any?>>) assertEquals((m["shape"] as List<Int>)[0], mask(r[0], m["name"].toString()).size, "${m["name"]}")
        assertEquals(1, mask(r[0], "attack")[1], "the opponent can be attacked")
        assertEquals(0, mask(r[0], "gear")[1], "set 1 is worn already"); assertEquals(1, mask(r[0], "gear")[2], "the dagger can be wielded")
    }

    @Test fun eatingCostsTheNextSwingItsTicksEvenAfterStandingIdle() = duel {
        reset()
        step(idle, idle, 5) // the attack timer is long due
        val a = p(A)
        val at = GameWorld.ticks
        val r = step(act("eat" to 1), idle)
        assertEquals(18, count(a, Items.SHARK_385))
        assertTrue(a.properties.combatPulse.getNextAttack() >= at + 3, "next attack ${a.properties.combatPulse.getNextAttack()} after eating at $at")
        // the food clock: two ticks barred, the third open
        assertEquals(0, mask(r[0], "eat")[1])
        assertEquals(0, mask(step(idle, idle)[0], "eat")[1])
        assertEquals(1, mask(step(idle, idle)[0], "eat")[1])
    }

    @Test fun aComboEatTakesASharkAndAKarambwanAndAPotionInOneTick() = duel {
        reset()
        val a = p(A)
        val r = step(act("eat" to 3, "drink" to 1), idle)
        assertEquals(18, count(a, Items.SHARK_385)); assertEquals(3, count(a, Items.COOKED_KARAMBWAN_3144)); assertEquals(1, count(a, Items.SUPER_ATTACK3_145))
        assertEquals(listOf(1, 0, 0, 0), mask(r[0], "eat"), "after a combo eat, nothing more to eat for now")
        assertTrue(a.clocks[Clocks.NEXT_CONSUME] >= GameWorld.ticks)
    }

    @Test fun theWhipSwingsEveryFourTicksAndTheDaggerSpecsForAQuarterBar() = duel {
        reset()
        val a = p(A)
        step(act("attack" to 1), act("protect" to 2)) // the opponent prays melee so it lives through the swings
        val swings = ArrayList<Int>()
        var last = a.properties.combatPulse.getNextAttack()
        repeat(14) {
            step(idle, idle)
            val n = a.properties.combatPulse.getNextAttack()
            if (n != last) { swings.add(n); last = n }
        }
        assertTrue(swings.size >= 3, "swings $swings")
        assertEquals(List(swings.size - 1) { 4 }, swings.zipWithNext { x, y -> y - x }, "the whip: one swing every 4 ticks ($swings)")
        step(act("gear" to 2), idle)
        step(act("spec" to 1, "attack" to 1), idle, 5)
        assertEquals(Items.DRAGON_DAGGERP_PLUS_PLUS_5698, a.equipment[3]?.id)
        assertEquals(75, a.settings.specialEnergy, "a dragon dagger's spec costs 25")
        assertFalse(a.settings.isSpecialToggled, "the bar goes off once spent")
    }

    /** A weapon switch mid-fight keeps the attack going and the next swing where it was: the engine's item click clears
     *  the attack, which left the policy standing idle after most of its six switches a fight (seen in replays). */
    @Test fun aWeaponSwitchMidFightKeepsTheAttackAndItsTiming() = duel {
        reset()
        val a = p(A); val b = p(B)
        step(act("attack" to 1), act("protect" to 2), 3)
        val due = a.properties.combatPulse.getNextAttack()
        val seen = ArrayList<String>()
        fun state(t: String) = seen.add("$t: weapon ${a.equipment[3]?.id} attacking ${a.properties.combatPulse.isAttacking} next ${a.properties.combatPulse.getNextAttack()} now ${GameWorld.ticks}")
        step(act("gear" to 2), idle); state("dagger")
        assertTrue(a.properties.combatPulse.isAttacking && a.properties.combatPulse.getVictim() === b, "still attacking after a switch: $seen")
        step(act("gear" to 1), idle); state("whip")
        assertEquals(Items.ABYSSAL_WHIP_4151, a.equipment[3]?.id)
        assertTrue(a.properties.combatPulse.isAttacking && a.properties.combatPulse.getVictim() === b, "still attacking after the switch back: $seen")
        assertTrue(a.properties.combatPulse.getNextAttack() <= maxOf(due, GameWorld.ticks + 4), "next swing ${a.properties.combatPulse.getNextAttack()}, due $due, now ${GameWorld.ticks}")
    }

    @Test fun aTribridPairStartsKittedOnTheAncientSpellbookWithEverySetAndTheRunes() = duel {
        val r = reset(task = "duel_tribrid")
        val a = p(A)
        assertEquals(Items.ANCIENT_STAFF_4675, a.equipment[3]?.id)
        assertEquals(Items.DIAMOND_BOLTS_E_9243, a.equipment[13]?.id); assertEquals(100, a.equipment[13]?.amount)
        assertEquals(core.game.node.entity.player.link.SpellBookManager.SpellBook.ANCIENT.interfaceId, a.spellBookManager.spellBook)
        for (id in Duel.TRIBRID.sets.flatten()) assertTrue(a.equipment.containsItem(Item(id)) || a.inventory.containsItem(Item(id)), "${Item(id).name} carried")
        assertEquals(0, a.inventory.freeSlots(), "28 slots filled")
        assertEquals(listOf(120, 80, 120, 10), listOf(Items.DEATH_RUNE_560, Items.BLOOD_RUNE_565, Items.WATER_RUNE_555, Items.SOUL_RUNE_566).map { count(a, it) })
        val c = (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel"]!!
        for (e in c["observation"] as List<Map<String, Any?>>) assertEquals((e["shape"] as List<Int>)[0], obs(r[0], e["name"].toString()).size, "${e["name"]}")
        assertEquals(listOf(1, 1, 1, 1), mask(r[0], "cast"), "every spell castable")
        assertEquals(listOf(1, 0, 1, 1, 1), mask(r[0], "gear"), "the mage set on, the other three to hand")
        assertEquals(1, mask(r[0], "drink")[4], "the ranging potion"); assertEquals(listOf(1, 1, 1, 1, 1), mask(r[0], "move"))
        val s = obs(r[0], "self")
        assertEquals(listOf(20 / 28.0, 10 / 28.0, 40 / 28.0, 1.0), s.subList(31, 35), "casts left of each spell, the Ancient book")
        assertEquals(listOf(0.0, 0.0, 1.0), s.subList(35, 38), "a staff: magic")
        assertEquals(listOf(0.0, 0.0, 1.0), obs(r[0], "opponent").subList(16, 19))
    }

    @Test fun anIceBarrageFromTheCastHeadHitsAndFreezesAndTheFrozenCannotStep() = duel {
        reset(task = "duel_tribrid")
        val b = p(B)
        b.skills.setLevel(core.game.node.entity.skill.Skills.MAGIC, 1) // a low magic defence, so the barrage lands (a miss freezes nobody)
        val hits = ArrayList<Int>()
        var r = step(act("cast" to 1), idle)
        var n = 0
        while (!core.api.hasTimerActive(b, "frozen") && n++ < 20) {
            hits += (r[1]["info"] as Map<*, *>)["hits"] as List<Int>
            r = step(if (mask(r[0], "cast")[1] == 1) act("cast" to 1) else idle, idle)
        }
        assertTrue(core.api.hasTimerActive(b, "frozen"), "frozen after the barrages that hit: $hits")
        // the ice sets on the cast; its hit lands a few ticks after
        repeat(4) { hits += (r[1]["info"] as Map<*, *>)["hits"] as List<Int>; r = step(idle, idle) }
        assertTrue(hits.isNotEmpty(), "the barrage's hit came back")
        assertEquals(listOf(1, 0, 0, 0, 0), mask(r[1], "move"), "the frozen cannot step")
        assertEquals(1, mask(r[0], "move")[1], "the caster can")
        assertTrue(obs(r[1], "self")[30] > 0 && obs(r[0], "opponent")[15] > 0, "both see the ice: ${obs(r[1], "self")[30]} ${obs(r[0], "opponent")[15]}")
    }

    @Test fun aSwitchToTheRangeSetAndAnAttackFiresTheCrossbow() = duel {
        reset(task = "duel_tribrid")
        val a = p(A)
        var r = step(act("gear" to 4, "attack" to 1), idle)
        repeat(8) { r = step(idle, idle) }
        assertEquals(Items.RUNE_CROSSBOW_9185, a.equipment[3]?.id); assertEquals(Items.AMULET_OF_GLORY4_1712, a.equipment[2]?.id)
        assertTrue((a.equipment[13]?.amount ?: 0) < 100, "bolts fired: ${a.equipment[13]?.amount}")
        assertEquals(1.0, obs(r[0], "self")[26], "set 4 worn")
        assertEquals(listOf(0.0, 1.0, 0.0), obs(r[0], "self").subList(35, 38), "a crossbow: ranged")
        assertEquals(listOf(0.0, 1.0, 0.0), obs(r[1], "opponent").subList(16, 19), "and its opponent sees it")
    }

    @Test fun thePuresNewHeadsAndOptionsAreMaskedToNone() = duel {
        for (side in reset()) {
            assertEquals(listOf(1, 0, 0, 0, 0), mask(side, "move")); assertEquals(listOf(1, 0, 0, 0), mask(side, "cast"))
            assertEquals(0, mask(side, "gear")[4]); assertEquals(listOf(0, 0, 0), mask(side, "drink").subList(4, 7))
            assertEquals(0, mask(side, "protect")[5], "Smite: the pure has 52 Prayer but fights without it")
        }
    }

    /** Stage 4 leaves the pure and the tribrid the masks their policies were trained under: every new option and head is
     *  closed, the item columns are 0, and the special bar opens at 25 whatever is worn. */
    @Test fun stageFourLeavesThePuresAndTheTribridsMasksAsTheyWere() = duel {
        val before = mapOf(
            "duel_pure" to listOf(listOf(1, 1), listOf(1, 1), listOf(1, 0, 1, 0, 0), listOf(1, 1, 1, 1), listOf(1, 1, 1, 1, 0, 0, 0), listOf(1, 0, 1, 1, 1, 0), listOf(1, 0, 1), listOf(1, 0, 0, 0, 0), listOf(1, 0, 0, 0)),
            "duel_tribrid" to listOf(listOf(1, 1), listOf(1, 1), listOf(1, 0, 1, 1, 1), listOf(1, 1, 1, 1), listOf(1, 1, 1, 1, 1, 1, 1), listOf(1, 0, 1, 1, 1, 1), listOf(1, 0, 1), listOf(1, 1, 1, 1, 1), listOf(1, 1, 1, 1)))
        for ((task, masks) in before) {
            val first = reset(task = task)[0]
            val old = listOf("attack", "spec", "gear", "eat", "drink", "protect", "boost", "move", "cast")
            assertEquals(masks, old.mapIndexed { i, h -> mask(first, h).take(masks[i].size) }, "$task: the masks stage 3 gave")
            p(A).settings.specialEnergy = 30
            for (side in step(idle, idle)) {
                assertEquals(listOf(0, 0), mask(side, "boost").subList(3, 5), "$task: no Eagle Eye, no Mystic Might")
                for (k in 1..Duel.ITEMS) assertEquals(listOf(1, 0), mask(side, "item$k"), "$task item$k")
                assertEquals(List(14) { 0.0 }, obs(side, "self").subList(50, 64), "$task: the two prayers and the worn items")
                assertEquals(List(12) { 0.0 }, obs(side, "opponent").subList(29, 41), "$task: the opponent's worn items")
            }
            assertEquals(1, mask(step(idle, idle)[0], "spec")[1], "$task: the bar opens at 25, whatever is worn")
        }
    }

    @Test fun anNhPairCarriesItsKitInTwentyEightSlotsAndWearsEveryItemByItsOwnHead() = duel {
        val r = reset(task = "duel_nh")
        val a = p(A); val items = Duel.NH.items
        assertEquals(0, a.inventory.freeSlots(), "28 slots filled")
        assertEquals(listOf(1, 1, 0, 1, 2, 1), Duel.NH.potions.map { count(a, it.first[0]) }, "the tribrid's kinds by their numbers, no prayer potion")
        assertEquals(100, a.equipment[13]?.amount, "the bolts")
        assertEquals(listOf(1, 0, 1, 1, 1), mask(r[0], "gear"), "the mage set on, the other three to hand")
        // the item heads are open for what is in the inventory, and the worn columns say what is on
        val worn = items.map { a.equipment.containsItem(Item(it)) }
        assertEquals(listOf(0, 7, 8, 10), worn.indices.filter { worn[it] }, "the staff, the robe bottom, the glory and the Zamorak cape are on")
        assertEquals(worn.map { if (it) 0 else 1 }, (1..Duel.ITEMS).map { mask(r[0], "item$it")[1] })
        assertEquals(worn.map { if (it) 1.0 else 0.0 }, obs(r[0], "self").subList(52, 64)); assertEquals(obs(r[0], "self").subList(52, 64), obs(r[1], "opponent").subList(29, 41))
        val kit = (tool("env_contract")["tasks"] as List<Map<String, Any?>>).first { it["name"] == "duel_nh" }["kit"].toString()
        assertTrue("item4: Granite maul" in kit && "gear 3: Armadyl godsword" in kit, kit)
        // every item goes on through the game's own click (its requirements: 1 Defence wears it all), what was on last
        for (k in items.indices.sortedBy { worn[it] }) {
            step(act("item${k + 1}" to 1), idle)
            assertTrue(a.equipment.containsItem(Item(items[k])), "${Item(items[k]).name} worn")
        }
    }

    /** One item is one click: the whip alone leaves the mage's cape and amulet on, two more clicks in one tick finish the
     *  switch, and the attack goes on through both as through the gear head. */
    @Test fun anItemHeadIsAPartialSwitchAndTheAttackGoesOnThroughIt() = duel {
        reset(task = "duel_nh")
        val a = p(A); val b = p(B)
        step(act("item2" to 1, "attack" to 1), act("protect" to 2))
        assertEquals(listOf(Items.ABYSSAL_WHIP_4151, Items.AMULET_OF_GLORY4_1712, Items.ZAMORAK_CAPE_2414), listOf(3, 2, 1).map { a.equipment[it]?.id }, "the whip alone")
        step(idle, idle, 3)
        val due = a.properties.combatPulse.getNextAttack()
        val r = step(act("item10" to 1, "item12" to 1), idle)
        assertEquals(listOf(Items.ABYSSAL_WHIP_4151, Items.AMULET_OF_STRENGTH_1725, Items.OBSIDIAN_CAPE_6568, Items.ZAMORAK_ROBE_1033), listOf(3, 2, 1, 7).map { a.equipment[it]?.id })
        assertTrue(a.properties.combatPulse.isAttacking && a.properties.combatPulse.getVictim() === b, "still attacking after the clicks")
        assertTrue(a.properties.combatPulse.getNextAttack() <= maxOf(due, GameWorld.ticks + 4), "next swing ${a.properties.combatPulse.getNextAttack()}, due $due, now ${GameWorld.ticks}")
        assertEquals(listOf(0.0, 1.0), obs(r[1], "opponent").subList(29, 31), "its opponent sees the whip where the staff was")
    }

    @Test fun eagleEyeAndMysticMightAreBoostOptionsAndTheGamePutsOffWhatTheyConflictWith() = duel {
        var r = reset(task = "duel_nh")
        val a = p(A)
        assertEquals(listOf(1, 0, 1, 1, 1), mask(r[0], "boost"))
        step(act("boost" to 2), idle)
        r = step(act("boost" to 3), idle)
        assertTrue(a.prayer.get(PrayerType.EAGLE_EYE)); assertFalse(a.prayer.get(PrayerType.ULTIMATE_STRENGTH) || a.prayer.get(PrayerType.INCREDIBLE_REFLEXES), "the melee boosts went off")
        assertEquals(listOf(1.0, 0.0), obs(r[0], "self").subList(50, 52)); assertEquals(0.0, obs(r[0], "self")[13])
        assertEquals(listOf(1, 1, 1, 0, 1), mask(r[0], "boost"))
        r = step(act("boost" to 4), idle)
        assertTrue(a.prayer.get(PrayerType.MYSTIC_MIGHT)); assertFalse(a.prayer.get(PrayerType.EAGLE_EYE), "one of the two")
        assertEquals(listOf(0.0, 1.0), obs(r[0], "self").subList(50, 52))
        r = step(act("boost" to 1), idle)
        assertFalse(a.prayer.get(PrayerType.MYSTIC_MIGHT), "off takes it off"); assertEquals(listOf(1, 0, 1, 1, 1), mask(r[0], "boost"))
    }

    @Test fun theSpecHeadOpensAtTheWornWeaponsOwnCost() = duel {
        var r = reset(task = "duel_nh")
        val a = p(A)
        assertEquals(0, mask(r[0], "spec")[1], "a staff has no special")
        r = step(act("item5" to 1), idle)
        assertEquals(1, mask(r[0], "spec")[1], "the godsword and a full bar")
        a.settings.specialEnergy = 49
        assertEquals(0, mask(step(idle, idle)[0], "spec")[1], "its special costs 50")
    }

    /** The godsword's and the claws' specials go out as the next swing for half the bar; the opponent sees the attack, its
     *  style and that it was a special, has the attack timer the critic has, and the hit on its way a tick before it lands. */
    @Test fun aSpecialGoesOutForHalfTheBarAndTheOpponentSeesItAndTheHitOnItsWay() = duel {
        for ((item, splats) in listOf(5 to 1, 6 to 4)) {
            reset(task = "duel_nh")
            val a = p(A)
            step(act("item$item" to 1), idle)
            var r = step(act("spec" to 1, "attack" to 1), act("protect" to 2))
            var n = 0
            while (obs(r[1], "opponent")[20] == 0.0 && n++ < 3) r = step(idle, idle)
            assertEquals(listOf(1.0, 1.0, 0.0, 0.0, 1.0), obs(r[1], "opponent").subList(20, 25), "item$item: an attack, melee, a special")
            assertEquals(50, a.settings.specialEnergy, "item$item")
            assertEquals(listOf(1 / 8.0, 1.0, 0.0, 0.0), obs(r[1], "self").subList(43, 47), "its hit lands in the coming tick")
            assertEquals((r[1]["privileged"] as List<Double>)[3], obs(r[1], "opponent")[25], "the opponent's attack timer")
            assertTrue(obs(r[1], "opponent")[25] > 0, "a swing just gone: the next is ticks off")
            r = step(idle, idle)
            assertEquals(splats, hitsOn(r, 1).size, "item$item's hitsplats")
            assertEquals(0.0, obs(r[1], "opponent")[20], "no new attack this tick"); assertEquals(0.0, obs(r[1], "self")[43], "nothing more on its way")
        }
    }

    /** The granite maul's special is the bar's click itself, as the combat tab does it: with an attack under way from
     *  beside the opponent the hit lands on the click for half the bar, and the next swing keeps its time. */
    @Test fun aGraniteMaulsSpecialLandsOnTheBarsClick() = duel {
        reset(task = "duel_nh")
        val a = p(A)
        step(act("item4" to 1, "attack" to 1), act("protect" to 2))
        step(idle, idle, 3) // its first swing has gone out and landed
        val due = a.properties.combatPulse.getNextAttack()
        assertTrue(due > GameWorld.ticks + 1, "no swing due on the click's tick: $due at ${GameWorld.ticks}")
        val r = step(act("spec" to 1), idle)
        assertEquals(50, a.settings.specialEnergy); assertFalse(a.settings.isSpecialToggled, "spent on the click")
        assertEquals(1, hitsOn(r, 1).size, "the special's hit, on the click's own tick")
        assertEquals(due, a.properties.combatPulse.getNextAttack(), "the swing's timer is untouched")
        assertEquals(listOf(1.0, 1.0, 0.0, 0.0, 1.0), obs(r[1], "opponent").subList(20, 25), "the opponent sees it: an attack, melee, a special")
    }

    /** A crossbow bolt from the next tile flies two ticks: the one it flies at sees the ticks until it lands and its style,
     *  and the hit comes on the tick the count said. */
    @Test fun aHitOnItsWayShowsItsTicksAndStyleUntilItLands() = duel {
        reset(task = "duel_nh")
        var r = step(act("item3" to 1, "attack" to 1), idle)
        var n = 0
        while (obs(r[1], "self")[43] == 0.0 && n++ < 4) { assertEquals(emptyList<Int>(), hitsOn(r, 1)); r = step(idle, idle) }
        assertEquals(listOf(2 / 8.0, 0.0, 1.0, 0.0), obs(r[1], "self").subList(43, 47), "two ticks off, ranged")
        assertEquals(listOf(1.0, 0.0, 1.0, 0.0, 0.0), obs(r[1], "opponent").subList(20, 25), "and the shot was seen: an attack, ranged, no special")
        r = step(idle, idle)
        assertEquals(1 / 8.0, obs(r[1], "self")[43]); assertEquals(emptyList<Int>(), hitsOn(r, 1), "still in the air")
        assertEquals(0.0, obs(r[1], "opponent")[20], "no new attack")
        r = step(idle, idle)
        assertEquals(1, hitsOn(r, 1).size, "it lands on the tick it was due"); assertEquals(0.0, obs(r[1], "self")[43])
    }

    /** The engine has no PID: attacks run in the order their combat pulses were started (the world's pulse queue), so the
     *  first to attack swings first, and a weapon switch's re-attack goes to the back. */
    @Test fun theFirstToAttackActsFirstUntilASwitchPutsItsAttackBehind() = duel {
        var r = reset()
        assertEquals(listOf(0.0, 0.0), r.map { obs(it, "self")[47] }, "nobody attacks yet")
        r = step(act("attack" to 1), act("attack" to 1))
        assertEquals(listOf(1.0, 0.0), r.map { obs(it, "self")[47] }, "the first to attack")
        r = step(act("gear" to 2), idle)
        assertEquals(listOf(0.0, 1.0), r.map { obs(it, "self")[47] }, "its attack, begun again after the wield, runs after the opponent's")
    }

    /** What a fight adds up to: damage dealt and taken so far on each side, and what the opponent has eaten and drunk. */
    @Test fun aFightsTotalsAddUpTheDamageAndWhatTheOpponentHasUsed() = duel {
        reset()
        var dealt = 0; var taken = 0
        var r = step(act("attack" to 1), idle)
        repeat(13) {
            dealt += (r[0]["info"] as Map<*, *>)["dealt"] as Int; taken += (r[1]["info"] as Map<*, *>)["taken"] as Int
            if (it < 12) r = step(idle, when (it) { 3 -> act("eat" to 3, "drink" to 1); 8 -> act("eat" to 1); else -> idle })
        }
        assertTrue(dealt > 0, "the whip hit")
        assertEquals(dealt / 200.0, obs(r[0], "self")[48], "dealt so far"); assertEquals(taken / 200.0, obs(r[1], "self")[49], "taken so far")
        assertEquals(listOf(2 / 28.0, 1 / 28.0, 1 / 24.0), obs(r[0], "opponent").subList(26, 29), "two sharks, a karambwan, a dose")
    }

    private fun freeze(q: Player) = core.api.registerTimer(q, core.api.spawnTimer("frozen", 32, true))
    private fun hitsOn(r: List<Map<String, Any?>>, side: Int) = (r[side]["info"] as Map<*, *>)["hits"] as List<Int>

    /** Under a frozen opponent (on its tile) it cannot swing its whip at all; a step off, beside it, and it swings. */
    @Test fun aStepUnderAFrozenOpponentDeniesItsMelee() = duel {
        reset(task = "duel_tribrid")
        val a = p(A); val b = p(B)
        freeze(b)
        var r = step(act("move" to 3), idle)
        assertEquals(b.location, a.location, "on the opponent's tile")
        assertEquals(1.0, obs(r[0], "self")[41], "under, in the observation"); assertEquals(0, mask(r[0], "move")[3], "already under")
        val taken = ArrayList<Int>()
        r = step(idle, act("gear" to 2, "attack" to 1)); taken += hitsOn(r, 0)
        repeat(8) { r = step(idle, idle); taken += hitsOn(r, 0) }
        assertEquals(Items.ABYSSAL_WHIP_4151, b.equipment[3]?.id)
        assertEquals(emptyList<Int>(), taken, "no swing from under (a miss would come back as 0)")
        r = step(act("move" to 1), act("attack" to 1))
        repeat(6) { taken += hitsOn(r, 0); r = step(idle, idle) }
        assertTrue(taken.isNotEmpty(), "a step off and the frozen whip swings")
    }

    @Test fun aFarcastWalkKeepsSevenTilesFromTheOpponent() = duel {
        reset(task = "duel_tribrid")
        val a = p(A); val b = p(B)
        val was = a.location.getDistance(b.location)
        var r = step(act("move" to 4), idle)
        repeat(8) { r = step(idle, idle) }
        assertTrue(a.location.getDistance(b.location) > was)
        assertEquals(Duel.FARCAST, maxOf(kotlin.math.abs(a.location.x - b.location.x), kotlin.math.abs(a.location.y - b.location.y)), "${a.location} ${b.location}")
        assertEquals(1, mask(r[0], "cast")[1], "a barrage still reaches")
    }

    /** A brew lowers attack, strength, magic and ranged and raises defence and hitpoints past the maximum; a super restore
     *  puts the lowered levels back and restores prayer. Both are counted in the observations. */
    @Test fun aBrewAndASuperRestoreChangeTheStatsTheEngineSays() = duel {
        var r = reset(task = "duel_tribrid")
        val a = p(A)
        assertEquals(listOf(1.0, 0.5), obs(r[0], "self").subList(38, 40), "two brews, one restore")
        r = step(act("drink" to 5), idle)
        assertTrue(a.skills.getLevel(Skills.ATTACK) < 75 && a.skills.getLevel(Skills.STRENGTH) < 99 && a.skills.getLevel(Skills.MAGIC) < 94 && a.skills.getLevel(Skills.RANGE) < 99, "lowered")
        assertTrue(a.skills.getLevel(Skills.DEFENCE) > 1 && a.skills.lifepoints > 90, "defence ${a.skills.getLevel(Skills.DEFENCE)}, hitpoints ${a.skills.lifepoints}")
        assertEquals(7 / 8.0, obs(r[0], "self")[38]); assertEquals(7 / 8.0, (r[1]["privileged"] as List<Double>)[18], "the critic sees the opponent's brews")
        assertEquals(a.skills.getLevel(Skills.DEFENCE) / 99.0, obs(r[0], "self")[42])
        assertEquals(listOf(1, 0, 0, 1), mask(r[0], "cast"), "brewed below 94 and 92 Magic: no barrages, the blitz (82) still")
        a.skills.prayerPoints = 10.0
        repeat(3) { r = step(idle, idle) } // the drink clock
        r = step(act("drink" to 6), idle)
        assertEquals(listOf(75, 99, 94, 99), listOf(Skills.ATTACK, Skills.STRENGTH, Skills.MAGIC, Skills.RANGE).map { a.skills.getLevel(it) })
        assertEquals(10.0 + 8 + 52 / 4, a.skills.prayerPoints, "8 + a quarter of 52")
        assertEquals(3 / 8.0, obs(r[0], "self")[39])
        assertEquals(listOf(1, 1, 1, 1), mask(r[0], "cast"), "restored: the barrages are back")
    }

    @Test fun smiteDrainsAQuarterOfEachHitFromTheOpponentsPrayer() = duel {
        reset(task = "duel_tribrid")
        val a = p(A); val b = p(B)
        var r = step(act("protect" to 5, "gear" to 2, "attack" to 1), idle)
        assertTrue(a.prayer.get(PrayerType.SMITE)); assertEquals(1.0, obs(r[0], "self")[40]); assertEquals(1.0, obs(r[1], "opponent")[19], "its overhead shows")
        assertEquals(1, mask(r[0], "protect")[1], "off is open"); assertEquals(0, mask(r[0], "protect")[5])
        val hits = ArrayList<Int>()
        var n = 0
        while (hits.none { it > 0 } && n++ < 30) { r = step(idle, idle); hits += hitsOn(r, 1) }
        assertTrue(hits.any { it > 0 }, "a whip hit landed: $hits")
        assertEquals(52.0 - hits.sum() * 0.25, b.skills.prayerPoints, 1e-6)
        step(act("protect" to 1), idle)
        assertFalse(a.prayer.get(PrayerType.SMITE), "off takes Smite off too")
    }

    /** Frozen, a player still eats, drinks, prays, casts and switches; only its steps are closed. */
    @Test fun aFrozenPlayerStillEatsDrinksPraysCastsAndSwitches() = duel {
        reset(task = "duel_tribrid")
        val b = p(B)
        freeze(b)
        var r = step(idle, idle)
        assertEquals(listOf(1, 0, 0, 0, 0), mask(r[1], "move"))
        assertEquals(1, mask(r[1], "eat")[1]); assertEquals(1, mask(r[1], "drink")[5]); assertEquals(1, mask(r[1], "protect")[5]); assertEquals(1, mask(r[1], "cast")[1])
        val water = count(b, Items.WATER_RUNE_555)
        step(idle, act("cast" to 1))
        repeat(3) { step(idle, idle) }
        assertEquals(water - 6, count(b, Items.WATER_RUNE_555), "the barrage went out")
        step(idle, act("eat" to 1, "drink" to 5, "protect" to 5))
        assertEquals(6, count(b, Items.SHARK_385)); assertEquals(7, Duel.TRIBRID.potions[4].first.withIndex().sumOf { (i, id) -> count(b, id) * (4 - i) })
        assertTrue(b.prayer.get(PrayerType.SMITE))
        step(idle, act("gear" to 4))
        assertEquals(Items.RUNE_CROSSBOW_9185, b.equipment[3]?.id)
        assertTrue(core.api.hasTimerActive(b, "frozen"))
    }

    @Test fun protectionFromMeleeInPvpTakesFortyPercentOff() = duel {
        reset()
        val a = p(A); val b = p(B)
        b.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        val s = BattleState(a, b).also { it.style = CombatStyle.MELEE }
        assertEquals(18.0, b.getFormattedHit(s, 30), 1e-9)
    }

    @Test fun aDeathEndsBothEpisodesWithoutTheDeathSequenceAndThePairStartsOverTogether() = duel {
        reset()
        val b = p(B)
        b.skills.lifepoints = 1
        var r = step(act("attack" to 1), idle)
        var n = 0
        while (r[0]["terminated"] != true && n++ < 40) r = step(idle, act("eat" to 0))
        assertEquals(true, r[0]["terminated"]); assertEquals(true, r[1]["terminated"], "both end on the death's step")
        assertTrue((r[0]["reward"] as Double) > 1.0, "the survivor: 1 + the margin (${r[0]["reward"]})")
        assertEquals(-1.0, r[1]["reward"] as Double)
        assertEquals(true, (r[0]["info"] as Map<*, *>)["success"])
        assertTrue(Duel.dead(b))
        // no death sequence: no drop, no trip to a respawn point
        assertEquals(19, count(b, Items.SHARK_385)); assertTrue(b.location.withinDistance(Duel.ANCHOR, 2), "${b.location}")
        val again = step(null, null)
        assertTrue(again.all { (it["info"] as Map<*, *>)["reset"] == true })
        assertFalse(Duel.dead(b)); assertEquals(90, b.skills.lifepoints)
        assertEquals(1, mask(again[0], "attack")[1])
    }

    @Test fun aDuelReplaysFromOneSeedAndOneActionList() = duel {
        fun state() = listOf(A, B).joinToString("|") { n -> val q = p(n); "${q.location}:${q.skills.lifepoints}:${q.skills.prayerPoints}:${q.settings.specialEnergy}:${q.inventory.toArray().count { it != null }}" } + "@" + GameWorld.ticks
        val script = (0 until 120).map { i ->
            val a = when { i == 0 -> act("attack" to 1, "protect" to 2, "boost" to 2); i % 9 == 4 -> act("eat" to 1); i == 30 -> act("gear" to 2); i == 31 -> act("spec" to 1, "attack" to 1); else -> idle }
            val b = when { i == 0 -> act("attack" to 1, "boost" to 2); i % 7 == 3 -> act("eat" to 1); i == 50 -> act("protect" to 2); else -> idle }
            a to b
        }
        fun run(seed: Long): List<String> {
            reset(seed)
            val trace = ArrayList<String>()
            var over = false
            for ((a, b) in script) {
                val r = step(if (over) null else a, if (over) null else b)
                over = r[0]["terminated"] == true || r[0]["truncated"] == true
                trace.add(state())
            }
            return trace
        }
        val first = run(5L)
        val second = run(5L)
        assertEquals(first.size, second.size)
        first.indices.firstOrNull { first[it] != second[it] }?.let { at -> throw AssertionError("parts at step $at: ${first[at]} vs ${second[at]}") }
        val other = run(6L)
        assertTrue(other != first, "another seed: another fight")
    }

    @Test fun everyHitComesBackInTheStepItLandedMissesAsZero() = duel {
        reset()
        val b = p(B)
        val hits = ArrayList<Int>()
        step(act("attack" to 1), idle).let { hits += (it[1]["info"] as Map<*, *>)["hits"] as List<Int> }
        repeat(14) { hits += (step(idle, idle)[1]["info"] as Map<*, *>)["hits"] as List<Int> }
        assertTrue(hits.size >= 3, "a whip swing every 4 ticks: $hits")
        assertEquals(90 - b.skills.lifepoints, hits.sum(), "the hits add up to what it lost: $hits")
    }

    @Test fun aResetThatKeepsTheWorldStartsOnlyTheCharactersOver() = duel {
        reset()
        step(idle, idle, 20)
        val at = GameWorld.ticks
        tool("env_reset", "players" to listOf(A, B), "task" to "duel_pure", "seed" to 11L, "world" to false)
        assertTrue(GameWorld.ticks >= at, "the clock went on: ${GameWorld.ticks} after $at")
        assertEquals(90, p(A).skills.lifepoints); assertEquals(Duel.ANCHOR, p(A).location)
    }

    @Test fun envLogoutTakesTheEnvironmentsOwnCharactersOnly() = duel {
        reset()
        assertTrue(runCatching { tool("env_logout", "players" to listOf(A, "somebody_else")) }.isFailure, "a name env_reset did not start is refused")
        tool("env_logout", "players" to listOf(A, B))
        repeat(20) { if (core.game.world.repository.Repository.getPlayerByName(A) != null) platform.rl.Lockstep.step(1) }
        assertEquals(null, core.game.world.repository.Repository.getPlayerByName(A)); assertEquals(null, core.game.world.repository.Repository.getPlayerByName(B))
    }

    /** A real friendly duel at the Duel Arena (env_reset duel_arena): the arena's zone takes it from the countdown to the
     *  death, and the death ends both episodes. */
    @Test fun aDuelArenaMatchIsARealDuelThatEndsBothEpisodesOnItsDeath() = duel {
        arena()
        val r = tool("env_reset", "players" to listOf("rl_red", "rl_blue"), "task" to "duel_pure", "seed" to 3L, "world" to false, "duel_arena" to true)["agents"] as List<*>
        val red = p("rl_red"); val blue = p("rl_blue")
        val s = red.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java)
        assertTrue(s != null && s.hasRule(content.minigame.duel.DuelRule.NO_MAGIC), "a session under the melee rules")
        fun stepArena(a: List<Int>, b: List<Int>) = tool("env_step", "players" to listOf("rl_red", "rl_blue"), "acts" to listOf(a, b), "ticks" to 1)["agents"] as List<Map<String, Any?>>
        repeat(18) { stepArena(idle, idle) } // the teleport into an arena, the countdown: 3, 2, 1, FIGHT!
        assertTrue(red.zoneMonitor.zones.any { it.zone is content.minigame.duel.DuelArea }, "in one of the arenas: ${red.location}")
        blue.skills.lifepoints = 1
        core.api.applyPoison(red, blue, 6) // the winner poisoned by the loser's dagger
        var out = stepArena(act("attack" to 1), idle)
        var n = 0
        while (out[0]["terminated"] != true && n++ < 40) out = stepArena(idle, idle)
        assertEquals(true, out[0]["terminated"]); assertEquals(true, out[1]["terminated"])
        assertTrue((out[0]["reward"] as Double) > 1.0); assertEquals(-1.0, out[1]["reward"] as Double)
        assertEquals(r.size, 2)
        // the loser falls in the ring: no death sequence, no trip to the lobby for either
        repeat(12) { platform.rl.Lockstep.step(1) }
        val inRing = { q: Player -> q.zoneMonitor.zones.any { it.zone is content.minigame.duel.DuelArea } }
        assertTrue(inRing(red) && inRing(blue), "both still in the ring: ${red.location} ${blue.location}")
        assertTrue(!core.api.isPoisoned(red), "the match's poison ends with it (each tick of it opened a new fight on the page)")
        val at = listOf(red.location, blue.location)
        // the next fight: the same two characters, kitted again where they stand (no logout, no new character), in that ring
        tool("env_reset", "players" to listOf("rl_red", "rl_blue"), "task" to "duel_pure", "seed" to 4L, "world" to false, "duel_arena" to true, "rearm" to true, "labels" to listOf("u1", "u2"))
        assertTrue(p("rl_red") === red && p("rl_blue") === blue, "the same characters, still online")
        assertEquals(90, blue.skills.lifepoints)
        assertTrue(red.getExtension<Any?>(content.minigame.duel.DuelSession::class.java) != null, "a new duel")
        assertEquals(at, listOf(red.location, blue.location), "started where they stood")
        gone("rl_red", "rl_blue")
    }

    /** Off a fixtures world, with world.rl_arena (the live world), env_reset kits only the arena's duellists. */
    @Test fun anArenaWorldResetsOnlyTheArenasOwnDuellists() = duel {
        arena()
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = false\nrl_arena = true")
        fun refused(vararg a: Pair<String, Any?>) = runCatching { tool("env_reset", *a) }.exceptionOrNull()?.let { (it.cause ?: it).message } ?: "allowed"
        assertTrue("only the RL arena" in refused("players" to listOf("alice", "rl_blue"), "task" to "duel_pure", "world" to false, "duel_arena" to true), "a person's name")
        assertTrue("only the RL arena" in refused("players" to listOf("rl_red", "rl_blue"), "task" to "duel_pure", "duel_arena" to true), "the world reset")
        assertTrue("only the RL arena" in refused("players" to listOf("rl_red", "rl_blue"), "task" to "duel_pure", "world" to false), "the RL zone, not the Duel Arena")
        assertTrue("only the RL arena" in refused("player" to "rl_red", "task" to "cow", "world" to false, "duel_arena" to true), "another task")
        assertEquals("allowed", refused("players" to listOf("rl_red", "rl_blue"), "task" to "duel_pure", "world" to false, "duel_arena" to true))
        assertTrue(platform.live.Actor.of(p("rl_red")) == platform.live.Actor.BOT, "an arena duellist plays as a bot")
        gone("rl_red", "rl_blue")
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
    }

    /** The arena's champion waits in the Duel Arena's lobby; a player's Challenge starts a real duel at once, and the
     *  fight is the champion's episode until one of them dies. */
    @Test fun theChampionTakesAPlayersChallengeAndFightsItOut() = duel {
        arena()
        tool("env_reset", "player" to "rl_champ", "task" to "duel_pure", "world" to false, "champion" to true, "label" to "u100")
        val champ = p("rl_champ")
        fun champStep(a: List<Int>) = tool("env_step", "player" to "rl_champ", "act" to a, "ticks" to 1)
        assertEquals(true, (champStep(idle)["info"] as Map<*, *>)["waiting"], "it waits for a challenge")
        assertEquals(platform.live.Actor.BOT, platform.live.Actor.of(champ), "a bot while it waits, too")
        val person = TestUtils.getMockPlayer("rlchallenger").also { it.session.lastPing = Long.MAX_VALUE; it.setAttribute("tutorial:complete", true) }
        person.location = champ.location.transform(1, 0, 0)
        content.minigame.duel.ChallengeOptionPlugin().handle(person, champ, "challenge")
        person.dialogueInterpreter.actions.removeLast().handle(person, 3) // a person chooses: their own kit (SeatTest)
        assertTrue(person.getExtension<Any?>(content.minigame.duel.DuelSession::class.java) != null, "the challenge became a duel at once")
        repeat(18) { champStep(idle) } // into the arena, the countdown
        person.skills.lifepoints = 1
        var r = champStep(act("attack" to 1))
        var n = 0
        while (r["terminated"] != true && n++ < 40) r = champStep(idle)
        assertEquals(true, r["terminated"]); assertTrue((r["reward"] as Double) > 1.0, "the champion won")
        assertEquals("rlchallenger", (r["info"] as Map<*, *>)["opponent"].toString().lowercase())
        assertEquals(null, person.getAttribute<Any?>("rl:duel-partner", null), "the challenger is nobody's partner after")
        // the arena resets its champion at once; the person who died falls to the Duel Arena, not to Lumbridge
        tool("env_reset", "player" to "rl_champ", "task" to "duel_pure", "world" to false, "champion" to true, "label" to "u100", "rearm" to true)
        repeat(20) { platform.rl.Lockstep.step(1) }
        assertTrue(content.minigame.duel.DuelArea.RESPAWN_LOCATIONS.any { it.getDistance(person.location) <= 6 }, "back at the Duel Arena: ${person.location}")
        // and out of the arena again, nobody is offered a Challenge
        person.teleport(core.game.world.map.Location.create(3222, 3218, 0)); repeat(5) { platform.rl.Lockstep.step(1) }
        assertTrue(person.interaction.options.none { it?.name == "Challenge" }, "no Challenge outside the arena: ${person.interaction.options.filterNotNull().map { it.name }}")
        assertEquals(core.ServerConstants.HOME_LOCATION, person.properties.spawnLocation, "home is its respawn again")
        // a person who asks while it fights goes first: a bot's challenge after that is turned away
        tool("env_reset", "players" to listOf("rl_champ"), "task" to "duel_pure", "world" to false, "champion" to true)
        val bot = TestUtils.getMockPlayer("rlbotchal", isBot = true).also { it.session.lastPing = Long.MAX_VALUE }
        val next = TestUtils.getMockPlayer("rlnextchal").also { it.session.lastPing = Long.MAX_VALUE; it.setAttribute("tutorial:complete", true) }
        content.minigame.duel.ChallengeOptionPlugin().handle(bot, p("rl_champ"), "challenge")
        assertTrue(bot.getExtension<Any?>(content.minigame.duel.DuelSession::class.java) != null, "a bot may fight it when nobody waits")
        content.minigame.duel.ChallengeOptionPlugin().handle(next, p("rl_champ"), "challenge") // busy: next is promised
        assertEquals(null, next.getExtension<Any?>(content.minigame.duel.DuelSession::class.java))
        core.game.world.repository.Repository.removePlayer(bot); core.game.world.repository.Repository.removePlayer(next)
        gone("rl_champ")
        core.game.world.repository.Repository.removePlayer(person)
    }

    private fun scripted(spec: Any?, seed: Long = 11L, task: String = "duel_pure") =
        tool("env_reset", "players" to listOf(A, B), "task" to task, "seed" to seed, "scripted" to listOf(null, spec))["agents"] as List<Map<String, Any?>>
    private fun drew(r: Map<String, Any?>) = (r["info"] as Map<*, *>)["scripted"] as Map<String, Any?>

    /** A scripted opponent starts in a Duel Arena bot's kit, drawn per seed from the roles the task's rules allow, beside
     *  a learner in the task's own kit. */
    @Test fun aScriptedOpponentIsKittedAsADuelArenaBotUnderTheTasksRules() = duel {
        val roles = HashSet<String>()
        for (seed in 1L..8L) {
            val r = scripted(true, seed)
            assertEquals(Items.ABYSSAL_WHIP_4151, p(A).equipment[3]?.id, "the learner in the task's kit"); assertEquals(19, count(p(A), Items.SHARK_385))
            val d = drew(r[1]); roles += d["role"].toString()
            assertTrue(d["role"] in listOf("main", "pure", "tank"), "the pure's rules (no ranged, no magic) allow melee only: $d")
            assertEquals(platform.bots.minigames.Pvp.Style.MELEE, platform.bots.minigames.Pvp.kit(p(B)), "$d")
            assertTrue(platform.bots.minigames.Gear.FOOD.any { count(p(B), it) > 0 }, "it carries its tier's food: $d")
            assertEquals(null, (r[0]["info"] as Map<*, *>)["scripted"], "the learner's row is no scripted one")
        }
        assertTrue(roles.size >= 2, "the role is drawn: $roles")
        assertEquals("ranger", drew(scripted(mapOf("role" to "ranger"), task = "duel_tribrid")[1])["role"])
        assertEquals(platform.bots.minigames.Pvp.Style.RANGED, platform.bots.minigames.Pvp.kit(p(B)), "a tribrid's rules allow a ranger")
        val refused = runCatching { scripted(mapOf("role" to "mage")) }.exceptionOrNull()?.let { (it.cause ?: it).message } ?: "allowed"
        assertTrue("no weapon" in refused, refused)
    }

    /** It fights as its competence says: an elite one attacks a learner that does nothing until the fight ends, prays
     *  against the learner's style and eats when hurt; the pair then starts over with a new draw. */
    @Test fun aScriptedOpponentAttacksPraysAndEatsUntilTheFightEnds() = duel {
        scripted(mapOf("competence" to "elite", "role" to "main"))
        val a = p(A); val b = p(B)
        var r = step(idle, idle)
        var prayed = false
        var n = 0
        while (r[0]["terminated"] != true && r[0]["truncated"] != true && n++ < 1100) {
            if (n == 20) b.skills.lifepoints = b.skills.maximumLifepoints / 4 // hurt: it eats before it swings again
            val food = platform.bots.minigames.Gear.FOOD.sumOf { count(b, it) }
            r = step(idle, idle)
            prayed = prayed || b.prayer.get(PrayerType.PROTECT_FROM_MELEE)
            if (n == 20) assertTrue(platform.bots.minigames.Gear.FOOD.sumOf { count(b, it) } < food || b.skills.lifepoints > b.skills.maximumLifepoints / 4, "it ate")
        }
        assertTrue(r[0]["terminated"] == true || r[0]["truncated"] == true, "the fight ended by a death or the budget")
        assertTrue(a.skills.lifepoints < 90 || Duel.dead(a), "it dealt damage to a learner that did nothing: ${a.skills.lifepoints}")
        if (b.skills.getStaticLevel(Skills.PRAYER) >= PrayerType.PROTECT_FROM_MELEE.level) assertTrue(prayed, "an elite prays against the learner's melee")
        val again = step(null, null)
        assertTrue(again.all { (it["info"] as Map<*, *>)["reset"] == true })
        assertFalse(Duel.dead(a)); assertFalse(Duel.dead(b)); assertEquals(b.skills.maximumLifepoints, b.skills.lifepoints)
        assertEquals(Items.ABYSSAL_WHIP_4151, a.equipment[3]?.id, "the learner in its kit again")
        assertEquals(platform.bots.minigames.Pvp.Style.MELEE, platform.bots.minigames.Pvp.kit(b), "the opponent kitted again")
        assertTrue(platform.bots.minigames.Gear.FOOD.any { count(b, it) > 0 })
    }

    /** env_step's acts for the scripted side are ignored: the server plays it. */
    @Test fun envStepIgnoresTheScriptedSidesActs() = duel {
        scripted(mapOf("competence" to "elite"))
        val b = p(B)
        val food = platform.bots.minigames.Gear.FOOD.sumOf { count(b, it) }
        val weapon = b.equipment[3]?.id
        val r = step(idle, act("eat" to 1, "protect" to 3, "gear" to 2, "move" to 1))
        assertEquals(2, r.size); assertTrue(r.all { it["obs"] != null }, "both rows come back")
        assertEquals(food, platform.bots.minigames.Gear.FOOD.sumOf { count(b, it) }, "no eat at full hitpoints")
        assertFalse(b.prayer.get(PrayerType.PROTECT_FROM_MISSILES), "no protect from missiles against a meleer")
        assertEquals(weapon, b.equipment[3]?.id, "no gear switch")
    }

    /** Logs [names] out and steps until they are gone: a logout still landing would draw from the next test's generators. */
    private fun gone(vararg names: String) {
        tool("env_logout", "players" to names.toList())
        repeat(40) { if (names.any { core.game.world.repository.Repository.getPlayerByName(it) != null }) platform.rl.Lockstep.step(1) }
        platform.rl.Lockstep.step(5)
    }

    private fun arena() { if (!arenaUp) { core.game.world.map.zone.ZoneBuilder.configure(content.minigame.duel.DuelArenaActivity()); arenaUp = true } }

    /** Each duel task's champion stands on its own lobby tile, one a player can stand on. */
    @Test fun theChampionsStandApartInTheLobby() {
        val spots = listOf("duel_pure", "duel_tribrid", "duel_nh").map { platform.rl.Gallery.spot(it, 0) }
        assertEquals(3, spots.toSet().size, "$spots")
        for (l in spots) assertTrue(core.game.world.map.RegionManager.isTeleportPermitted(l), "$l can be stood on")
    }
}
