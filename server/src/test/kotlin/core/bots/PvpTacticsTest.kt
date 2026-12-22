package core.bots

import MockPlayer
import TestUtils
import content.item.ConsumableListener
import content.item.ItemQuestRequirementListener
import content.item.PunctureSpecialHandler
import content.skill.magic.BindSpell
import content.skill.magic.BloodSpells
import content.skill.magic.FireSpell
import content.skill.magic.IceSpells
import content.skill.magic.WaterSpell
import core.game.container.impl.EquipmentContainer
import core.game.global.action.EquipHandler
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.timer.TimerRegistry
import core.game.system.timer.impl.Frozen
import core.game.system.timer.impl.FrozenImmunity
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.*

/** What the better bots do in a fight against another player, each trick staged on open ground ([Pvp], [Arms], [Footwork]). */
class PvpTacticsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(EquipHandler(), ItemQuestRequirementListener(), ConsumableListener())) ClassScanner.loadContentInterface(c)
            for (s in listOf(IceSpells(), BloodSpells(), FireSpell(), WaterSpell(), BindSpell())) s.newInstance(null)
            PunctureSpecialHandler().newInstance(null)
            for (t in listOf(Frozen(), FrozenImmunity())) TimerRegistry.registerTimer(t)
        }
        private const val LOBSTER = 379
        private const val KARAMBWAN = 3144
        private const val WHIP = 4151
        private const val RUNE_CROSSBOW = 9185
        private const val ANCIENT_STAFF = 4675

        /** The middle of 15 tiles square of open ground, in the desert or the Wilderness. */
        val field: Location by lazy { fields(3150..3500 step 2, 2850..3050 step 2).firstOrNull() ?: fields(2950..3390 step 2, 3530..3950 step 2).first() }
        internal fun fields(xs: Iterable<Int>, ys: Iterable<Int>): Sequence<Location> = ys.asSequence().flatMap { y -> xs.asSequence().map { x -> Location.create(x, y, 0) } }
            .filter { at -> (-7..7).all { x -> (-7..7).all { y -> RegionManager.getClippingFlag(0, at.x + x, at.y + y) == 0 } } }
        private var n = 0
    }

    private class Ring(val bot: MinigameBot, val foe: MockPlayer)

    /** An elite bot (or [c]) in [weapon] and a foe [gap] tiles east of it, both at [level], fighting allowed between them. */
    private fun ring(weapon: Int, gap: Int, c: Competence = Competence.ELITE, level: Int = 99, multi: Boolean = false, body: Ring.() -> Unit) {
        val i = n++
        TestUtils.getMockPlayer("tactic$i", isBot = true).use { p -> TestUtils.getMockPlayer("tacticfoe$i", isBot = true).use { foe ->
            for ((k, x) in listOf(p, foe).withIndex()) {
                x.properties.teleportLocation = field.transform(if (k == 0) 0 else gap, 0, 0)
                for (s in 0..6) { x.skills.setStaticLevel(s, level); x.skills.setLevel(s, level) }
                x.skills.updateCombatLevel(); x.skills.lifepoints = level; x.skills.prayerPoints = level.toDouble()
            }
            TestUtils.advanceTicks(2, false)
            for (x in listOf(p, foe)) { x.skullManager.isWilderness = true; x.properties.isMultiZone = multi }
            p.equipment.replace(Item(weapon), EquipmentContainer.SLOT_WEAPON); p.setAttribute(Gear.MAIN, weapon)
            foe.equipment.replace(Item(WHIP), EquipmentContainer.SLOT_WEAPON)
            Ring(MinigameBot(p, BotProfile("MAIN", emptyMap(), 7, 0.5, c)), foe).body()
        } }
    }

    private fun Ring.held() = bot.player.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id
    private fun Ring.due(ticks: Int) = bot.player.properties.combatPulse.setNextAttack(ticks)
    /** Ice on [p]: a timer counts from the tick after it is set. */
    private fun freeze(p: Player, ticks: Int) { core.api.registerTimer(p, core.api.spawnTimer("frozen", ticks, true)); TestUtils.advanceTicks(1, false) }

    private fun Ring.crossbow() {
        val p = bot.player
        p.inventory.add(Item(RUNE_CROSSBOW))
        p.equipment.replace(Item(9144, 100), EquipmentContainer.SLOT_ARROWS)
        p.setAttribute(Arms.KEY, linkedMapOf(Pvp.Style.MELEE to Arm(Pvp.Style.MELEE, WHIP, hashMapOf()), Pvp.Style.RANGED to Arm(Pvp.Style.RANGED, RUNE_CROSSBOW, hashMapOf())))
    }

    @Test fun the_swing_goes_out_in_the_style_the_foe_does_not_pray_against() = ring(WHIP, 1) {
        crossbow()
        foe.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        Pvp.engage(bot, foe)
        // the swing far off: nothing shows yet
        due(4); Pvp.tick(bot)
        assertEquals(WHIP, held(), "it showed its hand four ticks early")
        due(1); repeat(4) { bot.memory.remove("pvp:swapAt"); Pvp.tick(bot) }
        assertEquals(RUNE_CROSSBOW, held(), "it swung into the prayer")
        foe.prayer.toggle(PrayerType.PROTECT_FROM_MISSILES)
        due(1); repeat(4) { bot.memory.remove("pvp:swapAt"); Pvp.tick(bot) }
        assertEquals(WHIP, held(), "it shot into the prayer")
    }

    @Test fun a_duels_rules_close_a_style_and_a_piece_and_it_is_back_in_its_own_kit_after() = ring(WHIP, 1) {
        crossbow()
        foe.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        Pvp.engage(bot, foe)
        Arms.close(bot, setOf(Pvp.Style.RANGED))
        due(1); repeat(4) { bot.memory.remove("pvp:swapAt"); Pvp.tick(bot) }
        assertEquals(WHIP, held(), "it shot where no one may")
        Pvp.forget(bot); Pvp.engage(bot, foe)
        due(1); repeat(4) { bot.memory.remove("pvp:swapAt"); Pvp.tick(bot) }
        assertEquals(RUNE_CROSSBOW, held())
        Pvp.forget(bot)
        assertEquals(WHIP, held(), "its own weapon after the fight")
    }

    @Test fun a_novice_keeps_to_its_one_weapon() = ring(WHIP, 1, Competence.NOVICE) {
        repeat(40) { Gear.swaps(bot) }
        assertTrue(Arms.of(bot.player).isEmpty())
        assertTrue(Pvp.Trick.values().none { Pvp.knows(bot, it) })
    }

    @Test fun it_prays_against_the_shot_that_is_coming_not_the_blade_that_cannot_reach() = ring(WHIP, 6) {
        val pulse = foe.properties.combatPulse
        // Given a foe that has been shooting it from six tiles off
        foe.equipment.replace(Item(RUNE_CROSSBOW), EquipmentContainer.SLOT_WEAPON); pulse.setNextAttack(0)
        assertEquals(Pvp.Style.RANGED, Pvp.expect(bot, foe))
        pulse.setNextAttack(5); Pvp.expect(bot, foe)
        // When it takes a whip out where it stands, Then the next hit is still a bolt; and beside it, the whip
        foe.equipment.replace(Item(WHIP), EquipmentContainer.SLOT_WEAPON)
        assertEquals(Pvp.Style.RANGED, Pvp.expect(bot, foe))
        bot.player.setLocation(foe.location.transform(-1, 0, 0))
        assertEquals(Pvp.Style.MELEE, Pvp.expect(bot, foe))
    }

    @Test fun ice_holds_a_loose_foe_and_blood_heals_off_a_held_one() = ring(ANCIENT_STAFF, 5) {
        val p = bot.player
        p.spellBookManager.setSpellBook(SpellBook.ANCIENT)
        for (r in intArrayOf(555, 560, 565, 566)) p.inventory.add(Item(r, 500))
        p.skills.lifepoints = 50
        assertEquals(3, Pvp.spell(bot, foe)?.spellId, "ice barrage on a loose foe")
        freeze(foe, 20)
        assertEquals(7, Pvp.spell(bot, foe)?.spellId, "blood barrage on a frozen one")
    }

    @Test fun ancient_spells_go_out_only_from_a_staff_that_autocasts_them() = ring(ANCIENT_STAFF, 5) {
        val p = bot.player
        p.spellBookManager.setSpellBook(SpellBook.ANCIENT)
        p.inventory.add(Item(555, 600), Item(560, 400), Item(565, 200))
        // a special's blade, a Castle Wars standard, an elemental staff, the Slayer's staff, the master wand
        for (held in intArrayOf(WHIP, 4037, 1381, 4170, 6914)) {
            p.equipment.replace(Item(held), EquipmentContainer.SLOT_WEAPON)
            assertFalse(Pvp.cast(bot, foe), "$held casts no ancients")
        }
        for (held in intArrayOf(4710, 13867, ANCIENT_STAFF)) {
            p.equipment.replace(Item(held), EquipmentContainer.SLOT_WEAPON)
            assertTrue(Pvp.cast(bot, foe), "$held casts them")
        }
    }

    @Test fun a_mage_steps_out_of_a_frozen_foes_reach_and_is_back_to_cast() = ring(ANCIENT_STAFF, 1) {
        bot.player.spellBookManager.setSpellBook(SpellBook.ANCIENT)
        for (r in intArrayOf(555, 560, 565)) bot.player.inventory.add(Item(r, 500))
        freeze(foe, 20)
        Pvp.engage(bot, foe); bot.player.pulseManager.clear(); due(5)
        Pvp.tick(bot)
        TestUtils.advanceTicks(2, false)
        assertTrue(Pvp.gap(bot.player.location, foe.location) >= 3, "still ${Pvp.gap(bot.player.location, foe.location)} from the whip")
        due(1); Pvp.tick(bot)
        assertFalse(Footwork.isBusy(bot), "it never came back to the fight")
    }

    @Test fun a_meleer_stands_under_a_frozen_foe_and_steps_out_to_swing() = ring(WHIP, 1) {
        freeze(foe, 20)
        Pvp.engage(bot, foe); bot.player.pulseManager.clear(); due(4)
        Pvp.tick(bot)
        TestUtils.advanceTicks(1, false)
        assertEquals(foe.location, bot.player.location, "not under it")
        due(2); Pvp.tick(bot); TestUtils.advanceTicks(1, false)
        assertEquals(1, Pvp.gap(bot.player.location, foe.location), "not beside it for its swing")
    }

    @Test fun a_karambwan_goes_down_on_top_of_the_fish_only_when_a_hit_would_kill() = ring(WHIP, 1) {
        val p = bot.player
        p.inventory.add(Item(LOBSTER, 5)); p.inventory.add(Item(KARAMBWAN, 2))
        foe.attack(p); bot.memory["pvp:threat"] = foe
        p.skills.lifepoints = Pvp.hardest(foe, Pvp.Style.MELEE) + 1
        Pvp.sustain(bot, LOBSTER)
        assertEquals(4 to 2, p.inventory.getAmount(LOBSTER) to p.inventory.getAmount(KARAMBWAN), "hurt, not dying")
        TestUtils.advanceTicks(4, false)
        p.skills.lifepoints = 8
        Pvp.sustain(bot, LOBSTER)
        assertEquals(3 to 1, p.inventory.getAmount(LOBSTER) to p.inventory.getAmount(KARAMBWAN), "one hit from dead")
    }

    @Test fun a_special_waits_for_a_foe_it_can_finish_and_no_prayer_against_it() = ring(WHIP, 1) {
        val p = bot.player
        p.inventory.add(Item(Gear.DDS)); p.setAttribute(Gear.SPEC, Gear.DDS); p.settings.specialEnergy = 75
        fun spec(): Boolean { p.properties.combatPulse.setVictim(foe); due(0); repeat(30) { Pvp.specials(bot) }; return p.settings.isSpecialToggled }
        assertFalse(spec(), "at a foe with all its hitpoints")
        foe.skills.lifepoints = 40
        foe.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        assertFalse(spec(), "into its prayer")
        foe.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        assertTrue(spec(), "at a foe it can finish")
        assertEquals(Gear.DDS, held())
    }

    @Test fun hurt_with_the_foe_held_it_goes_off_to_eat_and_comes_back() = ring(WHIP, 1) {
        val p = bot.player
        p.inventory.add(Item(LOBSTER, 10))
        freeze(foe, 25)
        Pvp.engage(bot, foe); bot.player.pulseManager.clear()
        p.skills.lifepoints = 30
        assertTrue(Footwork.breakOff(bot, foe, LOBSTER))
        repeat(4) { Pvp.tick(bot); TestUtils.advanceTicks(1, false) }
        assertTrue(Pvp.gap(p.location, foe.location) > 3, "it ate in the foe's reach")
        repeat(20) { Pvp.tick(bot); TestUtils.advanceTicks(1, false) }
        assertFalse(Footwork.isAway(bot), "it never came back")
        assertTrue(p.skills.lifepoints > 60, "it came back at ${p.skills.lifepoints}")
        assertTrue(p.properties.combatPulse.getVictim() === foe, "it came back to nobody")
    }

    @Test fun beside_an_ally_under_a_casters_eye_it_steps_clear() = ring(WHIP, 1, multi = true) {
        TestUtils.getMockPlayer("tactically", isBot = true).use { ally ->
            ally.setLocation(bot.player.location.transform(0, 1, 0))
            foe.equipment.replace(Item(ANCIENT_STAFF), EquipmentContainer.SLOT_WEAPON)
            due(4)
            assertTrue(Footwork.spread(bot, listOf(foe)))
            TestUtils.advanceTicks(2, false)
            assertTrue(Pvp.gap(bot.player.location, ally.location) > 1, "still beside its ally")
        }
    }

    @Test fun every_second_style_is_what_the_bots_levels_wield() {
        val seen = HashSet<Pair<Pvp.Style, Pvp.Style>>()
        for (level in intArrayOf(35, 50, 65, 80, 99)) for (c in listOf(Competence.AVERAGE, Competence.SKILLED, Competence.ELITE)) for (style in Pvp.Style.values()) repeat(6) {
            ring(WHIP, 1, c, level) {
                val p = bot.player
                p.equipment.clear(); p.inventory.clear(); p.spellBookManager.setSpellBook(SpellBook.MODERN)
                val fighter = MinigameBot(p, BotProfile("MAIN", emptyMap(), Levels.tierFor(level, level), 0.5, c))
                Gear.dress(p, fighter.profile.gearTier, ranged = style == Pvp.Style.RANGED, mage = style == Pvp.Style.MAGIC, food = 6)
                Gear.swaps(fighter)
                for (arm in Arms.of(p).values.drop(1)) {
                    seen.add(style to arm.style)
                    for (id in arm.worn.values + arm.weapon) if (id != 0) {
                        assertTrue(p.inventory.containsItem(Item(id)), "${Item(id).name} never packed")
                        val needs = Item(id).definition.getConfiguration<Map<Int, Int>?>(ItemConfigParser.REQUIREMENTS, null) ?: emptyMap()
                        for ((skill, lv) in needs) assertTrue(level >= lv, "${Item(id).name} asks $lv ${Skills.SKILL_NAME[skill]} of a level $level")
                    }
                }
            }
        }
        assertTrue(seen.containsAll(listOf(Pvp.Style.MELEE to Pvp.Style.RANGED, Pvp.Style.MELEE to Pvp.Style.MAGIC, Pvp.Style.RANGED to Pvp.Style.MELEE, Pvp.Style.MAGIC to Pvp.Style.MELEE)), "$seen")
    }
}
