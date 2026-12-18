package core.rl

import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Duel
import platform.rl.DuelMacro
import kotlin.math.abs

/**
 * Stage 6, duel_macro (after Naton1's PvP agents): each macro head does what it says in one step, the masks hold
 * (no move while the attack is ready, no eating at full hitpoints, an overhead always chosen, no head ever all
 * closed), the opponent model reads a scripted fight right, starts are drawn near the middle, and a scripted fight runs
 * through the environment to its end.
 */
@Suppress("UNCHECKED_CAST")
class DuelMacroTest {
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
        private const val A = "rlmacroa"
        private const val B = "rlmacrob"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun act(vararg h: Pair<String, Int>) = DuelMacro.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private val idle = act()
    private fun reset(seed: Long, engage: Boolean = false) = tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro", "seed" to seed,
        "engage" to engage)["agents"] as List<Map<String, Any?>>
    private fun step(a: List<Int>?, b: List<Int>?) = tool("env_step", "players" to listOf(A, B), "acts" to listOf(a, b), "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private fun worn(p: Player, id: Int) = p.equipment.containsItem(Item(id))
    private fun attacking(a: Player, b: Player) = a.properties.combatPulse.let { it.isAttacking && it.getVictim() === b }

    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)["duel_macro"]!! }
    /** An observation entry's numbers by column name. */
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }

    private fun duel(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep(block)
    }

    /** A plain fighter on the masks: prays against the opponent's weapon, attacks with a style it does not protect, eats below half. */
    private fun plan(r: Map<String, Any?>): List<Int> {
        val s = cols(r, "self"); val o = cols(r, "opponent"); val m = mask(r)
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        val theirs = listOf("weapon_melee", "weapon_ranged", "weapon_magic").withIndex().maxByOrNull { o[it.value]!! }!!.index
        a["prayer"] = listOf(listOf(3, 2, 1)[theirs], 1, 2, 3, 4).firstOrNull { ok("prayer", it) } ?: 0
        if (s["hitpoints"]!! < 0.5 * s["max_hitpoints"]!! && ok("food", 1)) a["food"] = 1
        if (s["hitpoints"]!! < 0.34 * s["max_hitpoints"]!! && ok("karambwan", 1)) a["karambwan"] = 1
        for ((attack, head, avoid) in listOf(Triple(1, "mage", "protect_magic"), Triple(2, "", "protect_missiles"), Triple(3, "melee", "protect_melee")))
            if (o[avoid] == 0.0 && ok("attack", attack) && (head.isEmpty() || ok(head, 1))) { a["attack"] = attack; if (head.isNotEmpty()) a[head] = 1; break }
        return DuelMacro.HEADS.keys.map { a[it] ?: 0 }
    }

    /** Melee, then range, then ice barrage: each choice ends its step wearing the style's set with its prayer on, attacking. */
    @Test fun anAttackStyleEndsTheStepInItsSetWithItsPrayerOnAndAttacking() = duel {
        reset(3L)
        val a = p(A); val b = p(B)
        assertTrue(worn(a, Items.ANCIENT_STAFF_4675), "the NH starts in its mage set")
        step(act("attack" to 3, "melee" to 1), idle)
        assertTrue(Duel.NH.sets[1].all { worn(a, it) }, "the melee set on: whip, strength amulet, obsidian cape")
        assertTrue(a.prayer.get(PrayerType.ULTIMATE_STRENGTH) && a.prayer.get(PrayerType.INCREDIBLE_REFLEXES), "the melee boosts on")
        assertTrue(attacking(a, b), "attacking after the wield")
        b.skills.lifepoints = b.skills.maximumLifepoints
        step(act("attack" to 2), idle)
        assertTrue(Duel.NH.sets[3].all { worn(a, it) }, "the range set on: crossbow and chaps")
        assertTrue(a.prayer.get(PrayerType.EAGLE_EYE), "Eagle Eye on"); assertTrue(attacking(a, b), "attacking with range")
        var r = step(idle, idle)
        repeat(20) { if (mask(r[0])["mage"]!![1] == 0) r = step(idle, idle) } // in range and the spell clock ready
        assertEquals(1, mask(r[0])["mage"]!![1], "ice barrage open")
        b.skills.lifepoints = b.skills.maximumLifepoints
        val casts = Duel.log(a).count { it.style == 2 }
        step(act("attack" to 1, "mage" to 1), idle)
        assertTrue(Duel.NH.sets[0].all { worn(a, it) }, "the mage set on"); assertTrue(a.prayer.get(PrayerType.MYSTIC_MIGHT), "Mystic Might on")
        repeat(8) { if (Duel.log(a).count { it.style == 2 } == casts) step(idle, idle) } // it goes out when the swing timer (the bolts') allows
        assertEquals(casts + 1, Duel.log(a).count { it.style == 2 }, "the barrage went out")
    }

    /** A special: the weapon goes on, then its bar (at the step's end, after the wield that would put it off), and the next swing is the special. */
    @Test fun aSpecialGoesOutWithItsWeaponAndBarInOneChoice() = duel {
        val r = reset(4L)
        val m = mask(r[0])["melee"]!!
        assertEquals(listOf(1, 1, 1, 1, 1, 0, 0) + List(23) { 0 }, m, "whip, godsword, claws, maul at full energy; no dragon dagger in the NH's kit; the arms shut")
        val a = p(A)
        step(act("attack" to 3, "melee" to 2), idle)
        assertTrue(worn(a, Items.ARMADYL_GODSWORD_11694) && a.settings.isSpecialToggled, "the godsword on, its bar on")
        repeat(15) { if (Duel.log(a).isEmpty()) step(idle, idle) }
        assertTrue(Duel.log(a).first().special, "the first swing is the special")
        assertEquals(50, a.settings.specialEnergy)
        step(act("attack" to 3, "melee" to 1), idle)
        assertTrue(worn(a, Items.ABYSSAL_WHIP_4151) && !a.settings.isSpecialToggled, "back to the whip, the bar off")
    }

    /** A switch and the attack behind it swing in one tick: a person's Wield and Attack clicks do, and the macro's choice with them. */
    @Test fun aSwitchSwingsInItsOwnTickAsAPersonsClicksDo() = duel {
        content.player.AttackOptionPlugin().newInstance(null)
        for (person in listOf(true, false)) {
            reset(3L)
            val a = p(A); val b = p(B)
            b.interaction.set(core.game.interaction.Option._P_ATTACK)
            b.properties.teleportLocation = a.location.transform(1, 0, 0)
            step(idle, idle)
            assertTrue(Duel.log(a).isEmpty() && a.properties.combatPulse.getNextAttack() <= core.game.world.GameWorld.ticks, "its attack is due")
            val at = core.game.world.GameWorld.ticks
            if (person) {
                assertTrue(Duel.click(Agents.get(A)!!, a, listOf(Items.ABYSSAL_WHIP_4151), "Wield", "Wear"))
                Agents.get(A)!!.send(core.net.packet.`in`.Packet.PlayerAction(a, 0, b.index))
                step(idle, idle)
            } else step(act("attack" to 3, "melee" to 1), idle)
            assertTrue(worn(a, Items.ABYSSAL_WHIP_4151), "the whip on")
            assertEquals(listOf(at), Duel.log(a).map { it.tick }, "the swing went out on the switch's tick (a person's clicks: $person)")
        }
    }

    /** A side in a loadout written out keeps the levels it names through any experience; a kit's gains. */
    @Test fun aWrittenLoadoutKeepsItsLevels() = duel {
        val text = "stats=40,1,40,40,1,43,1;sets=1333;items=;food=385x10;combo=3144x2;pots=0,0,0,0,0,0;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern"
        tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro_mixed", "seed" to 4L, "kits" to listOf(text, "pure"))
        for ((n, held) in listOf(A to true, B to false)) {
            val s = p(n).skills; val skill = core.game.node.entity.skill.Skills.DEFENCE
            val came = s.getStaticLevel(skill)
            s.addExperience(skill, 500_000.0)
            assertEquals(held, s.getStaticLevel(skill) == came, "$n came with $came Defence, has ${s.getStaticLevel(skill)}")
        }
    }

    /** A ring of recoil that shatters closes no set: the melee attack and the dagger's special stay open in the set that wore it. */
    @Test fun aShatteredRingOfRecoilClosesNoSet() = duel {
        val r = tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro_mixed", "seed" to 4L, "kits" to listOf("zerker_budget", "pure"))["agents"] as List<Map<String, Any?>>
        val a = p(A)
        val open = mask(r[0])["melee"]!!
        assertTrue(worn(a, Items.RING_OF_RECOIL_2550) && open[1] == 1 && open[5] == 1, "the set and the dagger's special open with the ring on")
        a.savedData.globalData.recoilDamage = 1
        val hit = core.game.node.entity.combat.BattleState(p(B), a); hit.estimatedHit = 20
        a.onImpact(p(B), hit)
        assertTrue(!worn(a, Items.RING_OF_RECOIL_2550) && !a.inventory.containsItem(Item(Items.RING_OF_RECOIL_2550)), "its last charge shattered it")
        val side = Duel.begin(a, p(B), Duel.kit("zerker_budget")!!, Duel.kit("pure")!!)
        assertEquals(open, DuelMacro.masks(a, side)["melee"], "the same melee options without it")
    }

    /** PvP armour closes no set when a hit wears it: a loadout's Morrigan's fights as its "(deg)" twin, so the ranged set stays held. */
    @Test fun pvpArmourAHitWearsClosesNoSet() = duel {
        content.item.PVPEquipmentRegister().newInstance(null)
        val text = "stats=1,78,1,99,99,70,94;sets=9185,11283,10499,6585,13870,13873,7462,13876,3105,6733;items=;food=385x16;combo=3144x4;pots=0,0,2,1,3,2;boosts=;eagle=1;mystic=0;smite=0;ammo=9244x60;runes=0;book=modern;quests="
        tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro_mixed", "seed" to 4L, "kits" to listOf(text, "pure"))
        val a = p(A)
        val hit = core.game.node.entity.combat.BattleState(p(B), a); hit.estimatedHit = 5
        a.onImpact(p(B), hit)
        assertTrue(worn(a, 13872), "the body worn as a hit leaves it")
        assertEquals(1, DuelMacro.masks(a, Duel.begin(a, p(B), Duel.kit(text)!!, Duel.kit("pure")!!))["attack"]!![2], "the ranged attack open")
    }

    /** Food, a brew and a karambwan in one step (the triple eat's order), and the overhead: what each head names, at once. */
    @Test fun eatingDrinkingAndTheOverheadDoWhatTheySay() = duel {
        val r = reset(5L)
        val m = mask(r[0])
        assertEquals(listOf(1, 0), m["food"], "no food at full hitpoints"); assertEquals(listOf(1, 0), m["karambwan"])
        assertEquals(listOf(1, 1, 0, 1, 1, 1, 0), m["potion"], "brew (defence), no restore, super attack, strength, ranging; no prayer potion carried")
        assertEquals(0, m["prayer"]!![0], "an overhead is always chosen")
        val a = p(A)
        a.skills.lifepoints = 30
        val sharks = a.inventory.getAmount(Items.SHARK_385); val karams = a.inventory.getAmount(Items.COOKED_KARAMBWAN_3144)
        val brews = Duel.NH.potions[4].first.withIndex().sumOf { (i, id) -> a.inventory.getAmount(id) * (4 - i) }
        val r2 = step(act("food" to 1, "potion" to 1, "karambwan" to 1, "prayer" to 3), idle)
        assertEquals(sharks - 1, a.inventory.getAmount(Items.SHARK_385)); assertEquals(karams - 1, a.inventory.getAmount(Items.COOKED_KARAMBWAN_3144))
        assertEquals(brews - 1, Duel.NH.potions[4].first.withIndex().sumOf { (i, id) -> a.inventory.getAmount(id) * (4 - i) })
        assertTrue(a.skills.lifepoints >= 30 + 20 + 18, "a shark, a karambwan and a brew healed: ${a.skills.lifepoints}")
        assertTrue(a.prayer.get(PrayerType.PROTECT_FROM_MELEE), "protect from melee")
        var r3 = r2
        repeat(3) { if (mask(r3[0])["potion"]!![2] == 0) r3 = step(idle, idle) } // the drink clock
        assertEquals(1, mask(r3[0])["potion"]!![2], "a brew drains: a restore is open")
        step(act("prayer" to 1), idle)
        assertTrue(a.prayer.get(PrayerType.PROTECT_FROM_MAGIC) && !a.prayer.get(PrayerType.PROTECT_FROM_MELEE), "protect from magic in its place")
    }

    /** Over two scripted fights (engage on): every head keeps an option, the overhead's 0 opens only when nothing else does, no
     *  move while the attack is ready, no food at full hitpoints, and a due side under engage cannot hold its attack. */
    @Test fun theMasksHoldThroughAFight() = duel {
        for (seed in 6L..7L) {
            var r = reset(seed, engage = true)
            var due = 0; var between = 0
            for (t in 0 until 300) {
                if (r[0]["terminated"] == true || r[0]["truncated"] == true) break
                for (k in 0..1) {
                    val m = mask(r[k]); val s = cols(r[k], "self")
                    for ((h, v) in m) assertTrue(v.any { it == 1 }, "seed $seed tick $t side $k: $h keeps an option")
                    assertEquals(if (m["prayer"]!!.drop(1).any { it == 1 }) 0 else 1, m["prayer"]!![0], "seed $seed tick $t side $k: the overhead")
                    if (s["ticks_to_next_attack"] == 0.0) {
                        due++
                        assertEquals(listOf(0, 0, 0, 0), m["move"]!!.drop(1), "seed $seed tick $t side $k: no move with the attack ready")
                        if (m["attack"]!!.drop(1).any { it == 1 }) assertEquals(0, m["attack"]!![0], "seed $seed tick $t side $k: engage")
                    } else between++
                    if (s["hitpoints"] == s["max_hitpoints"]) assertEquals(0, m["food"]!![1] + m["karambwan"]!![1], "seed $seed tick $t side $k: full")
                }
                r = step(plan(r[0]), plan(r[1]))
            }
            assertTrue(due > 0 && between > 0, "seed $seed: both kinds of tick seen ($due due, $between between)")
        }
    }

    /** The opponent ranges twice into protect from melee: its ranged share, this side's melee prayer share and the hits off
     *  prayer read 1, the recent columns 2 of 5; from its side the mirror; the reward signals count both swings. */
    @Test fun theOpponentModelReadsAScriptedFight() = duel {
        reset(8L)
        p(A).properties.isRetaliating = false // it only prays: its swings would be modelled too
        var r = step(act("prayer" to 3), act("attack" to 2, "prayer" to 1))
        var protectedSum = 0.0; var hitOffSum = 0.0; var inFlight = false
        for (t in 0 until 40) {
            protectedSum += ((r[0]["info"] as Map<String, Any?>)["shape"] as Map<String, Any?>)["protected"] as Double
            hitOffSum += ((r[1]["info"] as Map<String, Any?>)["shape"] as Map<String, Any?>)["hit_off"] as Double
            if (cols(r[1], "fight")["ticks_to_my_hit"]!! > 0) inFlight = true
            if (Duel.log(p(B)).size >= 2) break
            p(A).skills.lifepoints = p(A).skills.maximumLifepoints
            r = step(idle, idle)
        }
        val swings = Duel.log(p(B))
        assertEquals(2, swings.size); assertTrue(swings.all { it.style == 1 && it.prayer == 0 }, "two bolts into protect from melee")
        assertTrue(Duel.log(p(A)).isEmpty())
        val mine = cols(r[0], "fight"); val theirs = cols(r[1], "fight")
        assertEquals(0.1, mine["opp_hit_confidence"]!!, 1e-9)
        assertEquals(listOf(0.0, 1.0, 0.0), listOf("melee", "ranged", "magic").map { mine["opp_hit_$it"]!! })
        assertEquals(1.0, mine["my_pray_melee"]); assertEquals(1.0, mine["opp_hit_off_prayer"]); assertEquals(0.4, mine["recent_opp_hit_ranged"]!!, 1e-9)
        assertEquals(1.0, theirs["my_hit_ranged"]); assertEquals(1.0, theirs["opp_pray_melee"]); assertEquals(0.0, theirs["opp_pray_correct"])
        assertEquals(0.1, theirs["opp_pray_confidence"]!!, 1e-9)
        assertTrue(theirs["opp_ranged_hit_chance"] == 0.0 && mine["opp_ranged_hit_chance"]!! > 0.0, "the opponent's range set as its bolts showed it")
        assertTrue(inFlight, "a bolt on its way is seen by its sender")
        val speed = swings.sumOf { it.speed / 5.0 }
        assertEquals(-speed, protectedSum, 1e-9, "both bolts met the wrong protection"); assertEquals(speed, hitOffSum, 1e-9, "both came off the opponent's")
    }

    /** A kill at a step's end (the maul's special, its bar put on once the step's wield has gone through) ends both sides
     *  of the pair on that step, the killer with its win. Landed between the two sides' outcomes, the first
     *  side's observation fired it, so its scripted partner died alone and the killer's fight went on. */
    @Test fun aKillAtTheStepsEndEndsBothSidesOnThatStep() = duel {
        var kills = 0
        for (seed in 1L..12L) {
            tool("env_reset", "players" to listOf(A, B), "task" to "duel_macro", "seed" to seed,
                "scripted" to listOf(null, mapOf("competence" to "novice", "role" to "main")))
            val a = p(A); val b = p(B)
            b.properties.teleportLocation = a.location.transform(1, 0, 0)
            step(idle, idle) // the scripted side stands next to the learner
            b.inventory.clear(); b.prayer.reset(); b.skills.lifepoints = 1
            val r = step(act("attack" to 3, "melee" to 4), idle) // the maul goes on this step; its special at the step's end
            val died = (r[1]["info"] as Map<String, Any?>)["died"] == true
            if (died) kills++
            assertEquals(r[1]["terminated"], r[0]["terminated"], "seed $seed: both sides end on one step (died $died)")
            if (died) assertEquals(true, (r[0]["info"] as Map<String, Any?>)["success"], "seed $seed: the killer wins")
        }
        assertTrue(kills > 0, "the maul's special killed in some seed")
    }

    /** Each side starts on its own tile within 5 of the middle, drawn per episode from the seed; a scripted fight runs to its end. */
    @Test fun aScriptedFightRunsThroughTheEnvironmentToItsEnd() = duel {
        val starts = (1L..4L).map { seed -> reset(seed); listOf(p(A).location, p(B).location) }
        for ((a, b) in starts) {
            assertNotEquals(a, b)
            for (l in listOf(a, b)) assertTrue(abs(l.x - Duel.ANCHOR.x) <= DuelMacro.SPREAD && abs(l.y - Duel.ANCHOR.y) <= DuelMacro.SPREAD, "$l")
        }
        assertTrue(starts.toSet().size > 1, "another seed, another start")
        reset(2L); assertEquals(starts[1], listOf(p(A).location, p(B).location), "one seed, one start")
        val sizes = (space["observation"] as List<Map<String, Any?>>).associate { it["name"] to ((it["shape"] as List<Int>)[0]) }
        var r = reset(9L)
        var dealt = 0; var steps = 0
        while (r[0]["terminated"] != true && r[0]["truncated"] != true && steps < 1000) {
            r = step(plan(r[0]), plan(r[1])); steps++
            for (x in r) {
                for ((n, k) in sizes) assertEquals(k, (x["obs"] as Map<String, List<Double>>)[n]!!.size, "$n")
                assertTrue(((x["info"] as Map<String, Any?>)["shape"] as Map<String, Any?>).keys.containsAll(listOf("protected", "hit_off", "frozen_me", "frozen_opp", "no_prayer")))
            }
            dealt += r.sumOf { (it["info"] as Map<String, Any?>)["dealt"] as Int }
        }
        assertTrue(r[0]["terminated"] == true, "the fight ended by a death within the budget ($steps steps)")
        assertTrue(dealt > 0 && Duel.log(p(A)).isNotEmpty() && Duel.log(p(B)).isNotEmpty(), "both fought")
        assertEquals(DuelMacro.sizes.first, sizes.values.sum() + Duel.PRIVILEGED.n)
    }
}
