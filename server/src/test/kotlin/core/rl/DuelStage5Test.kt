package core.rl

import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Duel
import kotlin.math.abs

/**
 * Stage 5 of the duel space (one policy for whatever build it is given): the main build, duel_mixed's
 * per-side draws and their bounds, the appended columns that say what each side is, and the old tasks' old columns
 * unchanged.
 */
@Suppress("UNCHECKED_CAST")
class DuelStage5Test {
    companion object {
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            content.item.PunctureSpecialHandler().newInstance(null)
            content.item.JudgementSpecialHandler().newInstance(null); content.item.SliceAndDiceSpecialHandler().newInstance(null)
            content.item.QuickSmashSpecialHandler().newInstance(null)
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            content.skill.magic.IceSpells().newInstance(null); content.skill.magic.BloodSpells().newInstance(null)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val A = "rlfivea"
        private const val B = "rlfiveb"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun act(vararg h: Pair<String, Int>) = Duel.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private val idle = act()
    private fun reset(seed: Long, task: String, rolls: Long? = null) = (tool("env_reset", "players" to listOf(A, B), "task" to task, "seed" to seed, "rolls" to rolls)["agents"] as List<Map<String, Any?>>)
    private fun step(a: List<Int>?, b: List<Int>?, ticks: Int = 1) =
        tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, b), "ticks" to ticks)["agents"] as List<Map<String, Any?>>
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private fun count(p: Player, id: Int) = p.inventory.getAmount(id)
    private fun mask(r: Map<String, Any?>, head: String) = (r["mask"] as Map<String, List<Int>>)[head]!!
    private fun worn(p: Player, id: Int) = p.equipment.containsItem(Item(id))

    /** An observation entry's numbers by column name, from the contract. */
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = ((tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel"]!!["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }

    private fun duel(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    private val combat = listOf("Attack" to Skills.ATTACK, "Strength" to Skills.STRENGTH, "Defence" to Skills.DEFENCE, "Hitpoints" to Skills.HITPOINTS,
        "Ranged" to Skills.RANGE, "Magic" to Skills.MAGIC, "Prayer" to Skills.PRAYER)

    @Test fun theMainStartsAtNinetyNineInItsKitAndSwitchesEverySetWithPiety() = duel {
        val r = reset(5L, "duel_main")
        val a = p(A)
        for ((_, s) in combat) assertEquals(99, a.skills.getStaticLevel(s), Skills.SKILL_NAME[s])
        assertEquals(99, a.skills.lifepoints); assertEquals(99.0, a.skills.prayerPoints)
        for (id in Duel.MAIN.sets[0]) assertTrue(worn(a, id), "${Item(id).name} on at the start")
        assertEquals(100, a.equipment[13]?.amount, "the bolts")
        assertEquals(6, count(a, Items.SHARK_385)); assertEquals(3, count(a, Items.COOKED_KARAMBWAN_3144))
        assertEquals(1, a.inventory.freeSlots(), "a slot for the shield a godsword takes off")
        assertEquals(listOf(1, 0, 1, 1, 1), mask(r[0], "gear"))
        assertEquals(1, mask(r[0], "boost")[2], "Piety"); assertEquals(1, mask(r[0], "protect")[5], "Smite")
        step(act("boost" to 2), idle)
        assertTrue(a.prayer.get(PrayerType.PIETY), "Piety goes on: the Knight Waves are done")
        step(act("gear" to 3), idle)
        assertTrue(worn(a, Items.ARMADYL_GODSWORD_11694) && worn(a, Items.BANDOS_CHESTPLATE_11724) && worn(a, Items.BANDOS_TASSETS_11726), "set 3")
        assertEquals(null, a.equipment[5], "two-handed: no shield")
        step(act("gear" to 4), idle)
        assertTrue(listOf(Items.RUNE_CROSSBOW_9185, Items.BLACK_DHIDE_BODY_2503, Items.BLACK_DHIDE_CHAPS_2497, Items.DRAGONFIRE_SHIELD_11283).all { worn(a, it) }, "set 4")
        step(act("gear" to 3), idle)
        assertTrue(worn(a, Items.ARMADYL_GODSWORD_11694), "back to the godsword with the shield coming off into the free slot")
        step(act("gear" to 2), idle)
        assertTrue(listOf(Items.ABYSSAL_WHIP_4151, Items.DRAGONFIRE_SHIELD_11283).all { worn(a, it) }, "set 2")
        step(act("gear" to 1), idle)
        assertTrue(Duel.MAIN.sets[0].all { worn(a, it) }, "set 1 again")
        val kit = (tool("env_contract")["tasks"] as List<Map<String, Any?>>).first { it["name"] == "duel_main" }["kit"].toString()
        assertTrue("item4: Armadyl godsword" in kit && "item11: Dragonfire shield" in kit, kit)
    }

    /** Every draw stays in its bounds: its stats within the spread of its base and within 99 and its kit's needs, a stat at 1
     *  at 1, its food within its base, a tier down a quarter of the time, each build about a quarter of the draws. */
    @Test fun aDrawsVariationStaysWithinItsBoundsAndCaps() {
        val rng = java.util.Random(1)
        val drawn = (0 until 4000).map { Duel.draw(rng) }
        for (name in Duel.MIXED.map { it.name }) assertTrue(abs(drawn.count { it.name == name } / 4000.0 - 0.25) < 0.04, "$name: ${drawn.count { it.name == name }}")
        assertTrue(abs(drawn.count { it.tierDown } / 4000.0 - Duel.TIER_DOWN_SHARE) < 0.04, "tier downs: ${drawn.count { it.tierDown }}")
        for (d in drawn) {
            val base = Duel.builds[d.name]!!
            val kit = (d.sets.flatten() + d.items).distinct()
            for ((skill, i) in combat) {
                val v = d.stats[skill]!!; val b = base.stats[skill]!!
                if (b == 1) { assertEquals(1, v, "${d.name} $skill"); continue }
                assertTrue(abs(v - b) <= Duel.SPREAD && v <= 99, "${d.name} $skill $v from $b")
                for (id in kit) assertTrue(v >= core.cache.def.impl.ItemDefinition.forId(id).getRequirement(i), "${d.name} $skill $v: ${Item(id).name}")
            }
            assertTrue(d.stats["Prayer"]!! >= (d.boosts + d.styleBoosts + PrayerType.SMITE).maxOf { it.level }, "${d.name}: its prayers open")
            assertTrue(d.foods in base.foods - 3..base.foods && d.combos in base.combos - 1..base.combos, "${d.name} food ${d.foods} ${d.combos}")
            fun swap(id: Int) = if (d.tierDown) Duel.TIER_DOWN[id] ?: id else id
            assertEquals(base.sets.map { s -> s.map(::swap) }, d.sets, "${d.name}: a tier down swaps every piece it can, and nothing else changes")
            assertEquals(base.items.map(::swap), d.items, d.name)
            assertTrue(d.steps && d.smite && d.arenaRules.isEmpty(), "${d.name}: all styles, steps and Smite open")
        }
    }

    /** A drawn build that carries runes keeps the Magic every spell of the cast head asks (ice barrage's 94): a tribrid
     *  drawn at 84 to 93 carried barrage runes it could not cast, and so had no freeze. */
    @Test fun aDrawnCasterKeepsTheMagicItsSpellsAsk() {
        val rng = java.util.Random(1)
        val need = Duel.SPELLS.maxOf { core.game.node.entity.player.link.SpellBookManager.SpellBook.ANCIENT.getSpell(it)!!.level }
        assertEquals(94, need)
        for (d in (0 until 4000).map { Duel.draw(rng) }.filter { it.runes.isNotEmpty() }) assertTrue(d.stats["Magic"]!! >= need, "${d.name} Magic ${d.stats["Magic"]}")
    }

    /** Each side of a duel_mixed pair draws on its own, every episode, is kitted as drawn, and each sees what the other is. */
    @Test fun aMixedPairDrawsEachSidesBuildOnItsOwn() = duel {
        val pairs = ArrayList<Pair<String, String>>()
        for (seed in 1L..8L) {
            val r = reset(seed, "duel_mixed")
            val drew = r.map { (it["info"] as Map<*, *>)["build"] as Map<String, Any?> }
            pairs += drew[0]["build"].toString() to drew[1]["build"].toString()
            for ((k, n) in listOf(A, B).withIndex()) {
                val stats = drew[k]["stats"] as Map<String, Int>
                for ((skill, s) in combat) assertEquals(stats[skill], p(n).skills.getStaticLevel(s), "$n $skill")
                assertEquals(drew[k]["food"], count(p(n), Items.SHARK_385), "$n's sharks")
                val own = cols(r[k], "self"); val seen = cols(r[1 - k], "opponent")
                for ((skill, _) in combat) {
                    val name = skill.lowercase()
                    assertEquals(stats[skill]!! / 99.0, own["${name}_base"]!!, 1e-9, "$n sees its own $skill")
                    assertEquals(stats[skill]!! / 99.0, seen["${name}_base"]!!, 1e-9, "its opponent sees $n's $skill")
                }
                assertEquals(1, mask(r[k], "move")[2], "steps are open for every build")
            }
        }
        assertTrue(pairs.any { it.first != it.second }, "the sides draw apart: $pairs")
        assertTrue(pairs.map { it.first }.toSet().size >= 2 && pairs.map { it.second }.toSet().size >= 2, "each side's draw varies: $pairs")
    }

    /** The new columns for a known kit: the NH's whip, godsword and crossbow by their item heads, its sets, its levels, and
     *  the opponent's weapon as it switches. */
    @Test fun theNewColumnsReadAKnownKit() = duel {
        var r = reset(5L, "duel_nh")
        val s = cols(r[0], "self")
        assertEquals(listOf(75, 99, 1, 90, 99, 94, 52).map { it / 99.0 }, listOf("attack", "strength", "defence", "hitpoints", "ranged", "magic", "prayer").map { s["${it}_base"]!! })
        fun item(k: Int, vararg c: String) = c.map { s["item_${k}_$it"]!! }
        assertEquals(listOf(1.0, 1.0, 0.0, 0.0, 4 / 8.0, 82 / 150.0, 82 / 150.0, 0.5, 0.0, 1.0), item(2, "present", "melee", "ranged", "magic", "speed", "accuracy", "strength", "spec_cost", "two_handed", "slot_weapon"), "the whip")
        assertEquals(listOf(1.0, 6 / 8.0, 1.0, 0.5), item(5, "melee", "speed", "two_handed", "spec_cost"), "the godsword")
        assertEquals(listOf(1.0, 6 / 8.0, 105 / 150.0, 0.0), item(3, "ranged", "speed", "strength", "spec_cost"), "the crossbow, with the bolts' strength")
        assertEquals(listOf(1.0, 0.0, 0.0), item(7, "slot_legs", "slot_weapon", "melee"), "the chaps: legs, no weapon")
        assertEquals(listOf(1.0, 1.0, 6 / 8.0), listOf("present", "two_handed", "speed").map { s["set_3_$it"]!! }, "set 3: the godsword")
        assertEquals(1.0, s["set_1_magic"]!!, "set 1: the staff")
        assertEquals(4 / 8.0, cols(r[1], "opponent")["weapon_speed"]!!, "the staff")
        r = step(idle, act("item2" to 1))
        val o = cols(r[0], "opponent")
        assertEquals(listOf(4 / 8.0, 82 / 150.0, 82 / 150.0, 0.5, 0.0), listOf("speed", "accuracy", "strength", "spec_cost", "two_handed").map { o["weapon_$it"]!! }, "the opponent's whip")
        assertEquals(90 / 99.0, o["hitpoints_now"]!!); assertEquals(1 / 99.0, o["defence_base"]!!)
        // a pure's kit has no item heads: its items are zeros, its sets say what it has
        val pure = cols(reset(5L, "duel_pure")[0], "self")
        assertEquals(0.0, (1..Duel.ITEMS).sumOf { pure["item_${it}_present"]!! })
        assertEquals(listOf(1.0, 1.0, 0.0), listOf("set_1_melee", "set_2_melee", "set_3_present").map { pure[it]!! }, "the whip, the dagger, no third set")
    }

    /** What stage 4 showed a side, in its own columns: self 64, opponent 41, events 7, privileged 21, every mask. */
    private fun old(r: Map<String, Any?>): String {
        val o = r["obs"] as Map<String, List<Double>>
        fun f(l: List<Double>) = l.joinToString(",") { "%.6f".format(it) }
        return f(o["self"]!!.take(64)) + "|" + f(o["opponent"]!!.take(41)) + "|" + f(o["events"]!!) + "|" + f((r["privileged"] as List<Double>).take(21)) + "|" +
            (r["mask"] as Map<String, List<Int>>).entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    private fun sha(s: String) = java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    /** The old tasks see what they saw before stage 5 in every column stage 4 had, step by step through a scripted fight
     *  (sums taken from the tree before stage 5, by this same script). The fight draws from its pair's own rolls: from the
     *  world's generator, which the world's NPCs draw from a hundred times a tick, content merged elsewhere moved the
     *  sums; these were retaken with rolls on a build that held the old sums, and match. */
    @Test fun theOldTasksObservationsAreUnchangedInTheirOldColumns() = duel {
        reset(3L, "duel_pure"); repeat(3) { step(idle, idle) } // a JVM's first episode out of the way
        val script = (0 until 16).map { i ->
            val a = when (i) { 0 -> act("attack" to 1, "protect" to 2, "boost" to 2); 4 -> act("eat" to 1); 6 -> act("gear" to 2); 7 -> act("spec" to 1, "attack" to 1); 10 -> act("drink" to 1); 12 -> act("gear" to 1, "attack" to 1); else -> idle }
            val b = when (i) { 0 -> act("attack" to 1); 3 -> act("protect" to 2); 5 -> act("eat" to 3); 9 -> act("drink" to 2); else -> idle }
            a to b
        }
        val got = listOf("duel_pure", "duel_tribrid", "duel_nh").associateWith { task ->
            val rows = StringBuilder()
            reset(21L, task, KernelGoldenTest.ROLLS).forEach { rows.append(old(it)).append('\n') }
            for ((a, b) in script) step(a, b).forEach { rows.append(old(it)).append('\n') }
            sha(rows.toString())
        }
        assertEquals(mapOf("duel_pure" to "4772c15afb82e2f7", "duel_tribrid" to "a51f59eae81a8c17", "duel_nh" to "8ff3035a643a2cdb"), got)
    }
}
