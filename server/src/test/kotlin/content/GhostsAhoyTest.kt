package content

import MockSession
import TestUtils
import content.data.Quests
import content.quest.ghostsahoy.*
import content.quest.ghostsahoy.GhostsAhoy as G
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Ghosts Ahoy: each stage's conversation moves the quest on, the shipwreck's items, and the rewards at the end. */
class GhostsAhoyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(G())
            QuestRepository.register(content.quest.priestinperil.PriestInPeril())
            QuestRepository.register(content.quest.therestlessghost.RestlessGhost())
            GhostsAhoyListeners().defineListeners()
            // a dialogue can be registered once
            for (d in listOf(content.quest.anma.OldCronDialogue(), content.quest.anma.AliceHusbandDialogue(),
                content.quest.therestlessghost.RestlessGhostDialogue(), content.quest.naturespirit.NSTarlockDialogue())) d.init()
        }
    }

    private fun stage(p: Player, stage: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.GHOSTS_AHOY), stage)
        G.sync(p)
    }
    private fun wear(p: Player, id: Int) { p.equipment.replace(Item(id), 2) }
    private fun npc(id: Int, loc: Location): NPC = NPC.create(id, loc).also { it.init() }
    /** Presses continue (0) or picks option [n] (1-based) on the open dialogue, in order, stopping when it has ended. */
    private fun dialogue(p: Player, vararg buttons: Int) {
        for (b in buttons) {
            if (p.dialogueInterpreter.dialogue == null) return
            p.dialogueInterpreter.handle(0, if (b == 0) 0 else b + 1); TestUtils.advanceTicks(2, false)
        }
    }
    private fun talk(p: Player, d: DialogueLabeller, id: Int, loc: Location, vararg buttons: Int) {
        val n = npc(id, loc)
        p.location = loc.transform(1, 0, 0)
        DialogueLabeller.open(p, d, n)
        dialogue(p, *buttons)
    }

    /** Port Phasmatys' barrier tells who comes without two ecto-tokens what it wants; with them it takes the toll. */
    @Test
    fun the_barrier_says_what_the_toll_is() {
        TestUtils.getMockPlayer("ahoy-toll").use { p ->
            val barrier = core.game.node.scenery.Scenery(5259, Location(3659, 3508, 0))
            fun pass() {
                p.location = Location(3659, 3509, 0)
                content.area.phas.PhasmatysZone().interact(p, barrier, core.game.interaction.Option("Pass", 0))
                TestUtils.advanceTicks(1, false)
            }
            for (amulet in listOf(false, true)) {
                if (amulet) wear(p, Items.GHOSTSPEAK_AMULET_552)
                pass()
                assertTrue(p.dialogueInterpreter.dialogue != null, "he answers, amulet: $amulet")
                p.dialogueInterpreter.close()
            }
            p.inventory.add(Item(G.ECTO_TOKEN, 2))
            pass()
            assertEquals(0, p.inventory.getAmount(G.ECTO_TOKEN))
        }
    }

    @Test
    fun a_rock_is_jumped_to_from_where_the_player_stands() {
        // water lies between the shipwreck's rocks: the click must not walk beside the next rock first ("I can't reach that")
        GhostsAhoyListeners().defineDestinationOverrides()
        TestUtils.getMockPlayer("ahoy-rocks").use { p ->
            p.location = Location.create(3604, 3550, 0)
            val rock = core.game.node.scenery.Scenery(org.rs09.consts.Scenery.ROCK_5269, Location.create(3602, 3550, 0))
            assertEquals(p.location, InteractionListeners.getOverride(IntType.SCENERY.ordinal, rock.id, "jump-to")?.invoke(p, rock))
        }
    }

    @Test
    fun the_flags_next_dye_is_named_until_the_model_matches() {
        TestUtils.getMockPlayer("ahoy-dyes").use { p ->
            core.api.setAttribute(p, G.ATTR_FLAG, "red,green,red")
            assertEquals(null, G.flagMove(p)) // no mended ship carried
            p.inventory.add(Item(G.REPAIRED_SHIP))
            assertEquals(mapOf("use" to "Red dye", "on" to "Model ship"), G.flagMove(p)!!["action"])
            assertEquals(listOf("Top half"), G.flagMove(p)!!["dialogue"])
            G.setModel(p, 0, "red")
            assertEquals(mapOf("use" to "Green dye", "on" to "Model ship"), G.flagMove(p)!!["action"])
            G.setModel(p, 1, "green")
            assertEquals(listOf("Skull emblem"), G.flagMove(p)!!["dialogue"])
            G.setModel(p, 2, "red")
            assertEquals(null, G.flagMove(p))
        }
    }

    @Test
    fun velorina_starts_it_and_necrovarus_sends_you_back() {
        TestUtils.getMockPlayer("ahoy-start").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.PRIEST_IN_PERIL), 100)
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_RESTLESS_GHOST), 100)
            p.skills.setStaticLevel(Skills.AGILITY, 25)
            p.skills.setStaticLevel(Skills.COOKING, 20)
            wear(p, Items.GHOSTSPEAK_AMULET_552)
            talk(p, VelorinaGhostsDialogue(), NPCs.VELORINA_1683, Location(3678, 3511, 0), 0, 1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 0, 0, 0)
            assertEquals(G.STARTED, G.stage(p))
            assertEquals(G.STARTED, getVarbit(p, G.VARBIT))
            talk(p, NecrovarusGhostsDialogue(), NPCs.NECROVARUS_1684, Location(3660, 3517, 0), 0, 0, 0, 0, 0, 0)
            assertEquals(G.NECRO_REFUSED, G.stage(p))
            talk(p, VelorinaGhostsDialogue(), NPCs.VELORINA_1683, Location(3678, 3511, 0), 0, 0, 0, 0, 0, 1, 0, 0)
            assertEquals(G.FIND_CRONE, G.stage(p))
        }
    }

    @Test
    fun without_an_amulet_the_ghosts_only_wail() {
        TestUtils.getMockPlayer("ahoy-woooo").use { p ->
            talk(p, VelorinaGhostsDialogue(), NPCs.VELORINA_1683, Location(3678, 3511, 0), 0, 0)
            assertEquals(0, G.stage(p))
        }
    }

    @Test
    fun milky_tea_in_the_special_cup_brings_back_the_crones_memory_and_she_gives_the_model_ship() {
        TestUtils.getMockPlayer("ahoy-crone").use { p ->
            stage(p, G.FIND_CRONE)
            wear(p, Items.GHOSTSPEAK_AMULET_552)
            p.inventory.add(Item(Items.CUP_OF_TEA_4246))
            val presses = IntArray(21) { 0 }
            talk(p, OldCroneDialogue(), NPCs.OLD_CRONE_1695, Location(3461, 3558, 0), *presses)
            assertEquals(G.GATHER, G.stage(p))
            assertFalse(inInventory(p, Items.CUP_OF_TEA_4246))
            dialogue(p, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
            assertTrue(inInventory(p, G.MODEL_SHIP))
            assertEquals(1, G.vb(p, G.VB_BOAT))
        }
    }

    @Test
    fun the_repaired_ship_dyed_to_the_wrecks_flag_gets_the_old_mans_key() {
        TestUtils.getMockPlayer("ahoy-ship").use { p ->
            stage(p, G.GATHER)
            G.setVb(p, G.VB_BOAT, 1)
            p.inventory.add(Item(G.MODEL_SHIP), Item(Items.SILK_950), Item(Items.NEEDLE_1733), Item(Items.THREAD_1734), Item(Items.KNIFE_946))
            InteractionListeners.run(G.MODEL_SHIP, IntType.ITEM, "repair", p, p.inventory.getItem(Item(G.MODEL_SHIP)))
            assertTrue(inInventory(p, G.REPAIRED_SHIP))
            assertFalse(inInventory(p, Items.SILK_950))
            setAttribute(p, G.ATTR_FLAG, "red,blue,yellow")
            assertFalse(G.modelMatches(p))
            p.inventory.add(Item(Items.RED_DYE_1763), Item(Items.BLUE_DYE_1767), Item(Items.YELLOW_DYE_1765))
            for ((dye, button) in listOf(Items.RED_DYE_1763 to 2, Items.BLUE_DYE_1767 to 3, Items.YELLOW_DYE_1765 to 4)) {
                GhostsAhoyListeners.dye(p, dye)
                val action = p.dialogueInterpreter.actions.last()
                p.dialogueInterpreter.actions.clear()
                action.handle(p, button)
            }
            assertTrue(G.modelMatches(p))
            talk(p, OldManDialogue(), NPCs.OLD_MAN_1696, Location(3617, 3544, 1), 3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
            assertTrue(inInventory(p, G.CHEST_KEY))
            assertEquals(2, G.vb(p, G.VB_BOAT))
        }
    }

    @Test
    fun three_scraps_make_the_map_and_the_map_finds_the_book() {
        TestUtils.getMockPlayer("ahoy-map").use { p ->
            stage(p, G.GATHER)
            p.inventory.add(Item(G.SCRAP_CAPTAIN), Item(G.SCRAP_LOBSTER))
            InteractionListeners.run(p.inventory.getItem(Item(G.SCRAP_CAPTAIN)), p.inventory.getItem(Item(G.SCRAP_LOBSTER)), IntType.ITEM, p)
            assertFalse(inInventory(p, G.MAP))
            p.dialogueInterpreter.close()
            p.inventory.add(Item(G.SCRAP_ROCKS))
            InteractionListeners.run(p.inventory.getItem(Item(G.SCRAP_CAPTAIN)), p.inventory.getItem(Item(G.SCRAP_ROCKS)), IntType.ITEM, p)
            assertTrue(inInventory(p, G.MAP))
            p.dialogueInterpreter.close()
            p.location = GhostsAhoyListeners.DIG[0]
            GhostsAhoyListeners.dig(p)
            assertTrue(inInventory(p, G.BOOK))
        }
    }

    @Test
    fun the_crone_takes_the_three_things_and_enchants_the_amulet_you_wear() {
        TestUtils.getMockPlayer("ahoy-enchant").use { p ->
            stage(p, G.GATHER)
            wear(p, Items.GHOSTSPEAK_AMULET_552)
            p.inventory.add(Item(G.BOOK), Item(G.MANUAL), Item(G.ROBES))
            talk(p, OldCroneDialogue(), NPCs.OLD_CRONE_1695, Location(3461, 3558, 0), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
            assertEquals(G.ENCHANTED, G.stage(p))
            assertTrue(inEquipment(p, G.ENCHANTED_AMULET))
            assertFalse(inInventory(p, G.BOOK))
        }
    }

    @Test
    fun the_enchanted_amulet_commands_necrovarus_and_velorina_gives_the_ectophial() {
        TestUtils.getMockPlayer("ahoy-finish").use { p ->
            stage(p, G.ENCHANTED)
            wear(p, G.ENCHANTED_AMULET)
            assertFalse(G.freePassage(p))
            talk(p, NecrovarusGhostsDialogue(), NPCs.NECROVARUS_1684, Location(3660, 3517, 0), 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0)
            assertEquals(G.COMMANDED, G.stage(p))
            assertTrue(G.freePassage(p))
            assertFalse(inEquipment(p, G.ENCHANTED_AMULET), "the enchantment works only once")
            assertTrue(inEquipment(p, G.AMULET))
            val xp = p.skills.getExperience(Skills.PRAYER)
            talk(p, VelorinaGhostsDialogue(), NPCs.VELORINA_1683, Location(3678, 3511, 0), 0, 0, 0, 0, 0, 0, 0)
            assertTrue(isQuestComplete(p, Quests.GHOSTS_AHOY))
            assertEquals(G.VARBIT_COMPLETE, getVarbit(p, G.VARBIT))
            assertTrue(G.has(p, Items.ECTOPHIAL_4251))
            assertTrue(p.skills.getExperience(Skills.PRAYER) > xp)
        }
    }

    @Test
    fun slime_greens_the_bedsheet_and_gravingas_hands_out_the_petition() {
        TestUtils.getMockPlayer("ahoy-petition").use { p ->
            stage(p, G.GATHER)
            wear(p, Items.GHOSTSPEAK_AMULET_552)
            p.inventory.add(Item(G.BEDSHEET), Item(Items.BUCKET_OF_SLIME_4286))
            InteractionListeners.run(p.inventory.getItem(Item(Items.BUCKET_OF_SLIME_4286)), p.inventory.getItem(Item(G.BEDSHEET)), IntType.ITEM, p)
            assertTrue(inInventory(p, G.SLIMY_BEDSHEET))
            assertTrue(inInventory(p, Items.BUCKET_1925))
            talk(p, GravingasGhostsDialogue(), NPCs.GRAVINGAS_1685, Location(3659, 3497, 0), 0, 1, 0, 0)
            assertTrue(inInventory(p, G.PETITION))
            assertEquals(1, G.vb(p, G.VB_SIGNATURES))
            assertTrue(G.inTown(Location(3660, 3497, 0)))
            assertFalse(G.inTown(Location(3640, 3497, 0)))
        }
    }

    @Test
    fun a_game_of_rune_draw_either_pays_robin_or_puts_him_in_debt() {
        TestUtils.getMockPlayer("ahoy-runedraw").use { p ->
            p.inventory.add(Item(Items.COINS_995, 100))
            val robin = npc(NPCs.ROBIN_1694, Location(3673, 3491, 0))
            p.location = Location(3674, 3491, 0)
            RuneDraw.start(p, robin)
            RuneDraw.playerHolds(p)
            TestUtils.advanceTicks(5, false)
            assertTrue(RuneDraw.owes(p) == 25 || amountInInventory(p, Items.COINS_995) == 75)
        }
    }

    /** The Old crone is Animal Magnetism's too: at that quest's stages for her, its own dialogue speaks. */
    @Test
    fun the_old_crone_speaks_for_animal_magnetism_at_its_stages() {
        TestUtils.getMockPlayer("ahoy-crone").use { p ->
            val crone = core.game.node.entity.npc.NPC.create(org.rs09.consts.NPCs.OLD_CRONE_1695, core.game.world.map.Location.create(3461, 3558, 0))
            val talk = core.game.interaction.InteractionListeners.get(org.rs09.consts.NPCs.OLD_CRONE_1695, core.game.interaction.IntType.NPC.ordinal, "talk-to")!!
            talk.invoke(p, crone)
            org.junit.jupiter.api.Assertions.assertFalse(p.dialogueInterpreter.dialogue is content.quest.anma.OldCronDialogue)
            p.dialogueInterpreter.close()
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.ANIMAL_MAGNETISM), 16)
            talk.invoke(p, crone)
            org.junit.jupiter.api.Assertions.assertTrue(p.dialogueInterpreter.dialogue is content.quest.anma.OldCronDialogue)
        }
    }

    @Test
    fun a_joke_does_not_discharge_the_amulet() {
        TestUtils.getMockPlayer("ahoy-joke").use { p ->
            stage(p, G.ENCHANTED)
            wear(p, G.ENCHANTED_AMULET)
            talk(p, NecrovarusGhostsDialogue(), NPCs.NECROVARUS_1684, Location(3660, 3517, 0), 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0)
            assertEquals(G.ENCHANTED, G.stage(p))
            assertTrue(inEquipment(p, G.ENCHANTED_AMULET))
        }
    }

    /** All the text sent to [p] since the last call. */
    private fun sent(p: Player): String {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.details.session as MockSession
        val out = session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
        session.receivedPackets.clear()
        return out
    }

    /** A kept copy of the crone's green amulet is still a ghostspeak amulet to the ghosts of the other quests. */
    @Test
    fun the_green_amulet_speaks_to_every_quests_ghosts() {
        fun plugin(d: core.game.dialogue.DialoguePlugin): (Player) -> Unit = { p -> p.dialogueInterpreter.open(d.ids[0], npc(d.ids[0], p.location)) }
        fun file(d: () -> core.game.dialogue.DialogueFile, id: Int): (Player) -> Unit = { p -> openDialogue(p, d(), npc(id, p.location)) }
        val ghosts = mapOf<String, (Player) -> Unit>(
            "Alice's husband" to plugin(content.quest.anma.AliceHusbandDialogue()),
            "the restless ghost" to { p ->
                plugin(content.quest.therestlessghost.RestlessGhostDialogue())(p)
                dialogue(p, 0)
            },
            "Fenkenstrain's gardener" to file({ content.quest.creatureoffenkenstrain.GardenerGhostDialogueFile() }, NPCs.GARDENER_GHOST_1675),
            "Klenter" to { p -> DialogueLabeller.open(p, content.quest.icthlarinslittlehelper.KlenterDialogue(), npc(NPCs.GARDENER_GHOST_1675, p.location)) },
            "Filliman Tarlock" to { p ->
                p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.NATURE_SPIRIT), 20)
                plugin(content.quest.naturespirit.NSTarlockDialogue())(p)
            },
            "the Nature Spirit" to { p ->
                p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.FAIRYTALE_I_GROWING_PAINS), content.quest.fairytale.FairytaleI.ENCHANT)
                content.quest.fairytale.FairytaleListeners.talkToSpirit(p)
            },
        )
        QuestRepository.register(content.quest.anma.AnimalMagnetism())
        QuestRepository.register(content.quest.creatureoffenkenstrain.CreatureOfFenkenstrain())
        QuestRepository.register(content.quest.naturespirit.NatureSpiritQuest())
        QuestRepository.register(content.quest.fairytale.FairytaleI())
        val wail = Regex("wooo|OooOOO|Ahhrs", RegexOption.IGNORE_CASE)
        for ((i, ghost) in ghosts.entries.withIndex()) for (amulet in listOf(0, G.AMULET, G.ENCHANTED_AMULET)) {
            TestUtils.getMockPlayer("ahoy-green$i-$amulet").use { p ->
                p.location = Location(3240, 3190, 0)
                if (amulet != 0) wear(p, amulet)
                sent(p)
                ghost.value(p)
                TestUtils.advanceTicks(2, false)
                val text = sent(p)
                assertTrue(text.any { it.isLetter() } && p.dialogueInterpreter.dialogue != null || text.contains(wail), "${ghost.key} answers, amulet $amulet")
                assertEquals(amulet == 0, text.contains(wail), "${ghost.key} wails, amulet $amulet: $text")
            }
        }
    }

    /** Animal Magnetism: the crone makes her second amulet from a green one too, worn or carried, and leaves it. */
    @Test
    fun the_crone_makes_alices_amulet_from_the_green_one() {
        QuestRepository.register(content.quest.anma.AnimalMagnetism())
        for (worn in listOf(null, true, false)) TestUtils.getMockPlayer("ahoy-anma-$worn").use { p ->
            val quest = p.questRepository.getQuest(Quests.ANIMAL_MAGNETISM)
            p.questRepository.setStageNonmonotonic(quest, 17)
            if (worn == true) wear(p, G.ENCHANTED_AMULET) else if (worn == false) p.inventory.add(Item(G.ENCHANTED_AMULET))
            p.dialogueInterpreter.open(NPCs.OLD_CRONE_1695, npc(NPCs.OLD_CRONE_1695, Location(3461, 3558, 0)))
            dialogue(p, 0, 0, 0, 0, 0, 0)
            assertEquals(if (worn == null) 17 else 18, quest.getStage(p))
            assertEquals(worn != null, inInventory(p, 10500))
            if (worn != null) assertTrue(G.has(p, G.ENCHANTED_AMULET))
        }
    }
}
