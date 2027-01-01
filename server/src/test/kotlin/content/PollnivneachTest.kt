package content

import MockPlayer
import MockSession
import TestUtils
import content.area.desert.KhardianInteractionPlugin
import content.quest.ratcatchers.RatcatchersFlute
import content.quest.ratcatchers.RatcatchersListeners
import content.quest.thefeud.FeudHooks
import content.quest.thefeud.FeudListeners
import content.quest.thefeud.TheFeud
import content.skill.thieving.Pickpockets
import content.skill.thieving.ThievingListeners
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.RenderAnimationDefinition
import core.game.component.Component
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.InterfaceListeners
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.NPCSpawner
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Pollnivneach's people walk, fight and are robbed with their own animations and sounds, and The Feud is heard. */
class PollnivneachTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            content.quest.thefeud.TheFeud().let { core.game.node.entity.player.link.quest.QuestRepository.register(it) }
            FeudListeners().defineListeners()
            RatcatchersFlute().defineInterfaceListeners()
            ThievingListeners().defineListeners()
        }
        private const val BANDIT = 1879
        private const val THUG = 1903
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.THE_FEUD), stage)

    /** The sound effects sent since the last call (AudioPacket writes them raw, opcode 172 first). */
    private fun sounds(p: MockPlayer): List<Int> {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.session as MockSession
        val out = session.receivedPackets.map { it.payload }.filter { it.size == 6 && (it[0].toInt() and 0xff) == 172 }
            .map { ((it[1].toInt() and 0xff) shl 8) or (it[2].toInt() and 0xff) }
        session.receivedPackets.clear()
        return out
    }
    private fun tick(p: Player, n: Int) = repeat(n) { RegionManager.forId(p.location.regionId).flagActive(); TestUtils.advanceTicks(1, false) }
    private fun ani(e: Entity) = e.animator.animation?.id ?: -1
    private fun npc(id: Int, at: Location) = NPC(id, at).also { it.isWalks = false; it.init() }
    private fun option(p: Player, n: NPC, name: String) = // the click landed
        (InteractionListeners.get(n.getShownNPC(p).id, IntType.NPC.ordinal, name) ?: InteractionListeners.get(name, IntType.NPC.ordinal)!!).invoke(p, n)

    /** The client walks an npc with the walk set of the form it shows, else the spawned one's own: with neither it glides. */
    @Test fun everyone_who_walks_in_pollnivneach_has_a_walk() {
        val here = NPCSpawner.spawns().filter { it.walks && it.location.x in 3320..3390 && it.location.y in 2935..3010 }
        assertTrue(here.size > 40, "${here.size}")
        fun walks(id: Int) = NPCDefinition.forId(id).renderAnimationId.let { it > 0 && RenderAnimationDefinition.forId(it).walkAnimationId > 0 }
        val gliders = here.filter { s -> !walks(s.id) }.map { "${it.id} at ${it.location}" }
        assertEquals(emptyList<String>(), gliders)
        assertEquals(9, here.count { it.id == BANDIT }, "the nine beardless bandits")
        assertEquals(0, here.count { it.id == 1880 || it.id == 1881 }, "the inner forms have no walk of their own")
    }

    /** The same for the whole world. What may slide: blocks of ice, and things with no name that nobody sees. */
    @Test fun everyone_who_walks_anywhere_has_a_walk() {
        val crushers = setOf(5456, 5457, 5458, 5459)              // Cold War's ice blocks sweep the water
        val unseen = setOf(6065, 6066, 6205, 6262, 6264, 6266)    // Puro-Puro's impling places, the God Wars rooms' markers
        val gliders = NPCSpawner.spawns().filter { it.walks && it.id !in crushers && it.id !in unseen }
            .filter { s -> NPCDefinition.forId(s.id).renderAnimationId.let { it <= 0 || RenderAnimationDefinition.forId(it).walkAnimationId <= 0 } }
            .map { "${it.id} ${NPCDefinition.forId(it.id).name} at ${it.location}" }
        assertEquals(emptyList<String>(), gliders)
        for ((id, stance) in listOf(NPCs.RADIMUS_ERKLE_400 to 4, NPCs.HAZELMERE_669 to 108, 7672 to 721)) // tools/cache NPC_STANCES
            assertEquals(stance, NPCDefinition.forId(id).renderAnimationId, "npc $id")
        for (id in listOf(3559, 3560, 3561, 3562, 4729, 4730, 4744, 4745, 6190) + (7144..7150)) // sit, huddle, pose or sleep
            assertTrue(NPCSpawner.spawns().filter { it.id == id }.let { at -> at.isNotEmpty() && at.none { it.walks } }, "npc $id")
        assertEquals(17, NPCSpawner.spawns().count { it.id == 7012 && it.walks }, "pawyas")
    }

    @Test fun bandits_and_thugs_are_robbed_through_the_shell_they_stand_in() {
        assertEquals(Pickpockets.POLLNIVNIAN_BANDIT, Pickpockets.forID(1880))
        for ((id, level) in listOf(BANDIT to 55, THUG to 65)) TestUtils.getMockPlayer("polln-pick$id").use { p ->
            p.location = Location.create(3358, 2990, 0)
            stage(p, 100)
            setVarbit(p, TheFeud.VB_NPC_MULTI, 2) // Pickpocket, Lure and Knock-Out
            val n = npc(id, Location.create(3359, 2990, 0))
            try {
                assertEquals(level, Pickpockets.forID(n.getShownNPC(p).id)!!.requiredLevel)
                p.skills.setStaticLevel(Skills.THIEVING, 99); p.skills.setLevel(Skills.THIEVING, 99)
                assertTrue(option(p, n, "pickpocket"))
                tick(p, 1)
                assertTrue(p.skills.getExperience(Skills.THIEVING) > 0)
                sounds(p)
            } finally { n.clear() }
        }
    }

    @Test fun a_knocked_out_bandit_falls_sleeps_and_wakes() {
        TestUtils.getMockPlayer("polln-ko").use { p ->
            p.location = Location.create(3330, 3100, 0)
            stage(p, 100)
            setVarbit(p, TheFeud.VB_NPC_MULTI, 2) // Pickpocket, Lure and Knock-Out
            p.skills.setStaticLevel(Skills.THIEVING, 99); p.skills.setLevel(Skills.THIEVING, 99)
            p.equipment.replace(Item(TheFeud.OAK_BLACKJACK), 3)
            var slept = false; var missed = false
            for (i in 0 until 200) {
                if (slept && missed) break
                val n = npc(BANDIT, Location.create(3331, 3100, 0))
                try {
                    sounds(p)
                    assertTrue(option(p, n, "knock-out"))
                    assertEquals(401, ani(p))
                    assertTrue(FeudListeners.CUDGEL in sounds(p))
                    if (FeudListeners.knockedOutBy(n, p)) {
                        tick(p, 2)
                        assertEquals(838, ani(n))
                        option(p, n, "pickpocket")
                        assertTrue(2581 in sounds(p))
                        if (!slept) { tick(p, 10); assertEquals(808, ani(n)) }
                        slept = true
                    } else { assertFalse(n.properties.combatPulse.isAttacking, "a tick later"); tick(p, 1); assertTrue(n.properties.combatPulse.isAttacking); missed = true }
                } finally { n.clear(); tick(p, 1); p.properties.combatPulse.stop(); removeAttribute(p, "combat-time"); removeAttribute(p, "combat-attacker") }
            }
            assertTrue(slept && missed, "$slept $missed")
        }
    }

    private fun press(p: Player, iface: Int, vararg buttons: Int) { for (b in buttons) InterfaceListeners.run(p, Component(iface), 155, b, -1, -1) }

    @Test fun the_snake_dances_and_goes_into_the_basket_or_bites() {
        TestUtils.getMockPlayer("polln-snake").use { p ->
            val at = Location.create(3330, 2955, 0)
            p.location = at
            stage(p, TheFeud.TRAITOR_FOUND)
            p.skills.setLevel(Skills.AGILITY, 99)
            p.inventory.add(Item(TheFeud.SNAKE_CHARM))
            fun play(n: NPC) = InteractionListeners.get(TheFeud.SNAKE_CHARM, n.id, IntType.NPC.ordinal)!!.invoke(p, Item(TheFeud.SNAKE_CHARM), n)
            // no basket: it turns on the player
            var n = npc(1874, at.transform(1, 0, 0))
            assertTrue(play(n)); assertEquals(1878, ani(p)); assertEquals(1900, ani(n)); sounds(p)
            tick(p, 12)
            assertTrue(FeudListeners.SNAKE_HISS in sounds(p))
            n.clear()
            p.inventory.add(Item(TheFeud.SNAKE_BASKET))
            for (i in 0 until 60) {
                if (inInventory(p, TheFeud.SNAKE_BASKET_FULL)) break
                tick(p, 15); p.properties.combatPulse.stop(); p.location = at
                removeAttribute(p, "combat-time"); closeDialogue(p)
                n = npc(1874, at.transform(1, 0, 0))
                play(n); tick(p, 15)
                if (inInventory(p, TheFeud.SNAKE_BASKET_FULL)) assertTrue(n.isInvisible, "the snake is in the basket")
                n.clear()
            }
            assertTrue(inInventory(p, TheFeud.SNAKE_BASKET_FULL))
            assertFalse(inInventory(p, TheFeud.SNAKE_BASKET))
        }
    }

    @Test fun the_poison_is_poured_and_heard() {
        TestUtils.getMockPlayer("polln-poison").use { p ->
            stage(p, TheFeud.POISON)
            p.location = Location.create(3356, 2956, 0)
            p.inventory.add(Item(TheFeud.POISON_ITEM))
            InteractionListeners.get(TheFeud.POISON_ITEM, 6246, IntType.SCENERY.ordinal)!!.invoke(p, Item(TheFeud.POISON_ITEM), Scenery(6246, Location.create(3356, 2957, 0)))
            assertEquals(1894, ani(p)); assertTrue(FeudListeners.DRIPS in sounds(p))
            assertEquals(TheFeud.POISON, TheFeud.stage(p))
            tick(p, 6)
            assertEquals(TheFeud.POISONED, TheFeud.stage(p))
            assertFalse(inInventory(p, TheFeud.POISON_ITEM))
        }
    }

    @Test fun the_snake_charm_sounds_its_notes() {
        TestUtils.getMockPlayer("polln-flute").use { p ->
            openInterface(p, RatcatchersListeners.FLUTE); sounds(p)
            press(p, RatcatchersListeners.FLUTE, 13, 12, 13)
            assertEquals(listOf(1836, 1824), sounds(p))
            press(p, RatcatchersListeners.FLUTE, 25, 16, 21)
            assertEquals(listOf(1841, 1824), sounds(p), "the second page's G, then PLAY starts with the first page's high D")
            tick(p, 3)
            assertEquals(listOf(1841), sounds(p))
        }
    }

    @Test fun cutting_a_cactus_is_heard() {
        TestUtils.getMockPlayer("polln-cactus").use { p ->
            p.inventory.add(Item(Items.KNIFE_946)); sounds(p)
            p.location = Location.create(3400, 3000, 0)
            KhardianInteractionPlugin().handle(p, Scenery(2670, Location.create(3401, 3000, 0)), "cut")
            assertEquals(911, ani(p)); assertTrue(2500 in sounds(p))
        }
    }

    @Test fun the_sauce_brings_the_camel_to_the_trough() {
        TestUtils.getMockPlayer("polln-camel").use { p ->
            p.location = Location.create(3343, 2960, 0)
            tick(p, 2) // Ali's own camels are there
            FeudListeners.pourSauce(p)
            assertEquals(1895, ani(p))
            var ate = false
            for (i in 0 until 14) { tick(p, 1); ate = ate || findLocalNPCs(p.location, 10).any { it.id == 1873 && ani(it) == 1896 && it.location.getDistance(Location.create(3342, 2962, 0)) < 1.5 } }
            assertTrue(ate)
        }
    }
}
