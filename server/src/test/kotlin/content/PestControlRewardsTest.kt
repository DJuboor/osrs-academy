package content

import MockSession
import TestUtils
import content.minigame.pestcontrol.PCRewardInterface.Reward
import content.minigame.pestcontrol.PestControlActivityPlugin
import content.minigame.pestcontrol.PestControlSession
import content.minigame.pestcontrol.VoidSealPlugin
import content.skill.summoning.VoidFamiliarNPC
import core.cache.def.impl.ItemDefinition
import core.game.activity.ActivityManager
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * What the Void Knights' rewards are worth, against OSRS's cache and wiki and the 2009 to 2012 game's: their bonuses, the
 * set's effects, the seal, the packs and the familiars.
 */
class PestControlRewardsTest {
    companion object {
        private val activity: PestControlActivityPlugin
        init {
            TestUtils.preTestSetup()
            VoidFamiliarNPC().newInstance(null)
            activity = PestControlActivityPlugin().also { ActivityManager.register(it) }
        }
        private const val SPINNER_POUCH = 12780
        private const val SHIFTER_POUCH = 12814
        private val OUTPOST = Location.create(2659, 2658, 0)
    }

    private fun <T> config(id: Int, key: String): T = ItemDefinition.forId(id).getConfiguration<T>(key, null)

    private fun wear(p: Player, helm: Int) {
        for (i in 0..13) p.equipment.replace(null, i)
        for (id in listOf(helm, Items.VOID_KNIGHT_TOP_8839, Items.VOID_KNIGHT_ROBE_8840, Items.VOID_KNIGHT_GLOVES_8842))
            p.equipment.replace(Item(id), config<Int>(id, ItemConfigParser.EQUIP_SLOT))
    }

    @Test
    fun every_piece_has_its_bonuses() {
        // stab, slash, crush, magic, range attack; the same in defence, and summoning's; strength, prayer, -, ranged strength
        val expected = mapOf(
            Items.VOID_KNIGHT_TOP_8839 to listOf(0, 0, 0, 0, 0, 45, 45, 45, 45, 45, 45, 0, 0, 0, 0),
            Items.VOID_KNIGHT_ROBE_8840 to listOf(0, 0, 0, 0, 0, 30, 30, 30, 30, 30, 15, 0, 0, 0, 0),
            Items.VOID_KNIGHT_MACE_8841 to listOf(22, 0, 41, 8, 0, 2, 2, 2, 2, 2, 0, 38, 6, 0, 0),
            Items.VOID_KNIGHT_GLOVES_8842 to listOf(0, 0, 0, 0, 0, 6, 6, 6, 4, 6, 6, 0, 0, 0, 0),
        ) + (Items.VOID_MAGE_HELM_11663..Items.VOID_MELEE_HELM_11665).associateWith { listOf(0, 0, 0, 0, 0, 6, 6, 6, 6, 6, 6, 0, 0, 0, 0) } +
            (Items.VOID_SEAL8_11666..Items.VOID_SEAL1_11673).associateWith { listOf(0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0) }
        for ((id, bonuses) in expected) {
            assertEquals(bonuses, config<IntArray>(id, ItemConfigParser.BONUS).toList(), ItemDefinition.forId(id).name)
            assertTrue(ItemDefinition.forId(id).examine.endsWith("Void Knights."), "$id: ${ItemDefinition.forId(id).examine}")
            assertFalse(ItemDefinition.forId(id).handlers.getOrDefault(ItemConfigParser.DESTROY, false) as Boolean, "$id is dropped, not destroyed")
        }
        assertEquals(listOf(2508, 2508, 2509, 2508), config<Array<core.game.node.entity.player.link.audio.Audio>>(Items.VOID_KNIGHT_MACE_8841, ItemConfigParser.ATTACK_AUDIO).map { it.id })
    }

    @Test
    fun the_set_gives_a_tenth_to_melee_and_ranged_and_45_percent_magic_accuracy() {
        TestUtils.getMockPlayer("pcrew-set").use { p ->
            val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
            fun all() = listOf(melee.getSetMultiplier(p, Skills.ATTACK), melee.getSetMultiplier(p, Skills.STRENGTH), range.getSetMultiplier(p, Skills.RANGE), magic.getSetMultiplier(p, Skills.MAGIC))
            wear(p, Items.VOID_MELEE_HELM_11665); assertEquals(listOf(1.1, 1.1, 1.0, 1.0), all())
            wear(p, Items.VOID_RANGER_HELM_11664); assertEquals(listOf(1.0, 1.0, 1.1, 1.0), all())
            wear(p, Items.VOID_MAGE_HELM_11663); assertEquals(listOf(1.0, 1.0, 1.0, 1.45), all())
            p.equipment.replace(null, 9); assertEquals(listOf(1.0, 1.0, 1.0, 1.0), all(), "no gloves, no set")
        }
    }

    @Test
    fun the_mage_helm_adds_accuracy_and_no_damage_to_a_salamander() {
        TestUtils.getMockPlayer("pcrew-sal").use { p ->
            p.skills.setStaticLevel(Skills.MAGIC, 99); p.skills.setLevel(Skills.MAGIC, 99)
            p.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_DEFENSIVE_CAST, WeaponInterface.BONUS_MAGIC)
            val handler = content.item.SalamanderSwingHandler.INSTANCE
            fun most(): Int { p.equipment.replace(Item(Items.BLACK_SALAMANDER_10148), 3); return handler.calculateHit(p, null, 1.0) }
            for (i in 0..13) p.equipment.replace(null, i)
            val bare = most()
            wear(p, Items.VOID_MAGE_HELM_11663)
            assertTrue(p.isWearingVoid(CombatStyle.MAGIC))
            assertEquals(bare, most())
        }
    }

    @Test
    fun the_seal_does_8_to_12_to_every_pest_near() {
        TestUtils.getMockPlayer("pcrew-seal").use { p ->
            activity.waitingPlayers.add(p)
            activity.start()
            TestUtils.advanceTicks(2, false)
            val s = p.getExtension<PestControlSession>(PestControlSession::class.java)!!
            val seal = VoidSealPlugin()
            val seen = HashSet<Int>()
            repeat(200) {
                val pest = s.addNPC(NPC.create(3776, p.location.transform(1, 0, 0)))
                val lp = pest.skills.lifepoints
                p.inventory.clear(); p.inventory.add(Item(Items.VOID_SEAL8_11666))
                seal.handle(p, p.inventory.get(0), "rub")
                TestUtils.advanceTicks(2, false)
                seen.add(lp - pest.skills.lifepoints)
                pest.clear()
                p.fullRestore(); s.squire.fullRestore()
            }
            assertEquals((8..12).toSet(), seen)
            activity.end(s, false)
        }
    }

    /** The Squire names the points that were paid, on a world that multiplies them too, and to a player who can hold but one more. */
    @Test
    fun the_squire_names_what_was_paid() {
        content.minigame.pestcontrol.SquireDialogue().init()
        for (start in listOf(0, 499)) TestUtils.getMockPlayer("pcrew-squire$start").use { p ->
            activity.waitingPlayers.add(p)
            activity.start()
            TestUtils.advanceTicks(2, false)
            p.setAttribute("pc_zeal", 50)
            p.savedData.activityData.increasePestPoints(start)
            val had = p.savedData.activityData.pestPoints
            val session = p.session as MockSession
            session.receivedPackets.clear()
            activity.end(p.getExtension<PestControlSession>(PestControlSession::class.java)!!, true)
            core.net.packet.PacketWriteQueue.flush()
            val paid = p.savedData.activityData.pestPoints - had
            val text = session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
            assertTrue(paid > 0 && "We've awarded you $paid Void Knight Commendation" in text, "$paid: $text")
        }
    }

    @Test
    fun the_packs_hold_what_osrs_puts_in_them() {
        fun note(id: Int) = ItemDefinition.forId(id).noteId
        val herbs = mapOf(205 to 2..4, 207 to 2..3, 3049 to 1..4, 209 to 2..4, 211 to 1..4, 213 to 1..5).mapKeys { note(it.key) }
        val seen = herbs.keys.associateWith { HashSet<Int>() }
        val seeds = HashMap<Int, Int>()
        val amounts = mapOf(5318 to 14, 5320 to 3, 5322 to 6, 5100 to 2, 5319 to 11, 5324 to 9, 5321 to 2, 5323 to 2, 5312 to 1, 5313 to 1, 5295 to 1, 5314 to 1, 5315 to 1, 5316 to 1, 5317 to 1)
        repeat(5000) {
            val pack = Reward.HERB_PACK.constructPack()
            assertEquals(herbs.keys, pack.map { it.id }.toSet()); assertEquals(6, pack.size)
            pack.forEach { seen.getValue(it.id).add(it.amount) }
            assertEquals(listOf(note(453) to 25, note(440) to 18), Reward.MINERAL_PACK.constructPack().map { it.id to it.amount })
            val roll = Reward.SEED_PACK.constructPack()
            assertEquals(3, roll.size)
            roll.forEach { assertEquals(amounts[it.id], it.amount, "seed ${it.id}"); seeds.merge(it.id, 1, Int::plus) }
        }
        for ((id, range) in herbs) assertEquals(range.toSet(), seen.getValue(id), "herb $id")
        assertEquals(0.2, seeds.getValue(5318) / 15000.0, 0.02) // potato seeds, 200 in 1,000
        assertTrue((seeds[5316] ?: 0) + (seeds[5317] ?: 0) < 90, "magic and spirit seeds are 1 in 500 between them: $seeds")
    }

    private fun summoned(p: Player, pouch: Int) {
        p.skills.setStaticLevel(Skills.SUMMONING, 99); p.skills.setLevel(Skills.SUMMONING, 99)
        p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 99
        p.setAttribute("tutorial:complete", true)
        p.inventory.add(Item(pouch))
        p.familiarManager.summon(Item(pouch), false)
        assertTrue(p.familiarManager.hasFamiliar())
    }

    @Test
    fun a_void_spinner_heals_its_owner_a_point_every_15_seconds() {
        TestUtils.getMockPlayer("pcrew-spin").use { p ->
            summoned(p, SPINNER_POUCH)
            val f = p.familiarManager.familiar
            p.skills.lifepoints = 50
            // its own tick, not the player's regeneration
            val tick = f.javaClass.getMethod("handleFamiliarTick").apply { isAccessible = true }
            tick.invoke(f)
            assertEquals(51, p.skills.lifepoints)
            tick.invoke(f)
            assertEquals(51, p.skills.lifepoints, "not again within 15 seconds")
        }
    }

    @Test
    fun a_void_shifter_takes_its_hurt_owner_to_the_outpost() {
        TestUtils.getMockPlayer("pcrew-shift").use { p ->
            summoned(p, SHIFTER_POUCH)
            val from = p.location
            p.impactHandler.manualHit(p, 89, HitsplatType.NORMAL) // to 10 of 99: over a tenth
            assertFalse(p.locks.isTeleportLocked || p.teleporter.currentTeleport?.isRunning == true)
            TestUtils.advanceTicks(8, false)
            assertEquals(from, p.location)
            p.skills.lifepoints = 10
            p.impactHandler.manualHit(p, 2, HitsplatType.NORMAL)
            TestUtils.advanceTicks(8, false)
            assertTrue(p.location.withinDistance(OUTPOST, 3), "still at ${p.location}")
            assertTrue(p.skills.lifepoints in 8..9)
        }
    }

    @Test
    fun a_dead_owner_stays_dead() {
        TestUtils.getMockPlayer("pcrew-dead").use { p ->
            summoned(p, SHIFTER_POUCH)
            p.impactHandler.manualHit(p, 99, HitsplatType.NORMAL)
            assertFalse(p.teleporter.currentTeleport?.isRunning == true, "no teleport for the dead")
        }
    }
}
