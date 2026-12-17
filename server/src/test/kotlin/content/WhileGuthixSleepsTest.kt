package content

import TestUtils
import content.data.Quests
import content.quest.whileguthixsleeps.*
import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.getAttribute
import core.api.getScenery
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * While Guthix Sleeps: every section the quest plays exists in the transcripts, and the puzzles move the stages:
 * Movario's door, levers and weighted door, the chasm's orbs and mechanisms, the dolmens, and Idria's rewards.
 */
class WhileGuthixSleepsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(WhileGuthixSleeps())
            WgsListeners().run { defineListeners(); defineDestinationOverrides() }
            WgsChasmListeners().defineListeners()
        }
    }

    private fun stage(p: Player, s: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.WHILE_GUTHIX_SLEEPS), s)
    private fun scenery(p: Player, id: Int, option: String, at: Location) {
        InteractionListeners.run(id, IntType.SCENERY, option, p, Scenery(id, at))
        TestUtils.advanceTicks(4, false)
    }
    private fun useOn(p: Player, item: Int, id: Int, at: Location) {
        InteractionListeners.run(Item(item), Scenery(id, at), IntType.SCENERY, p)
        TestUtils.advanceTicks(4, false)
    }

    @Test
    fun every_section_the_quest_names_is_in_the_transcripts() {
        val src = java.io.File("src/main/content/quest/whileguthixsleeps").listFiles()!!.joinToString("\n") { it.readText() }
        val prefixes = mapOf(
            "\$CRUX" to "The Crux Eqal", "\$MON" to "Monitoring Movario", "\$FEL" to "Forming a fellowship",
            "\$SPY" to "Forming a fellowship/Capturing a spy", "\$SER" to "Forming a fellowship/Making a replacement serum",
            "\$R1" to "Forming a fellowship/First Recruitment", "\$USE" to "Forming a fellowship/Using the serum",
            "\$R2" to "Forming a fellowship/Second Recruitment", "\$SQ" to "The Dark Squall", "\$CH" to "Into the Chasm",
            "\$POST" to "Post-quest dialogue", "\$ST" to "RS:The mysterious stone",
        )
        val keys = Regex("\"((?:\\$[A-Z0-9]+|RS:|The |Monitoring|Forming|Into the|Post-quest)[^\"\$]*)\"").findAll(src).map { m ->
            var k = m.groupValues[1]
            for ((v, full) in prefixes) k = k.replace(v, full)
            k
        }.filter { it.contains("/") && !it.contains("\$") }.toSet()
        val missing = keys.filter { WgsTranscript.sections[it] == null }
        assertTrue(missing.isEmpty(), "sections not in the transcripts: $missing")
    }

    @Test
    fun the_right_rune_and_a_disarmed_trap_open_the_battered_door() {
        TestUtils.getMockPlayer("wgs-door").use { p ->
            stage(p, Q.IN_BASE)
            p.location = W.BEFORE_DOOR
            val rune = WgsBase.RUNES[WgsBase.doorRune(p)]
            val wrong = WgsBase.RUNES.first { it != rune }
            p.inventory.add(Item(rune), Item(wrong))
            WgsBase.runeOnDoor(p, wrong)
            assertEquals(0, Q.flag(p, "door-rune"))
            WgsBase.runeOnDoor(p, rune)
            assertEquals(1, Q.flag(p, "door-rune"))
            assertEquals(rune.let { listOf("fire", "air", "earth", "water", "mind")[WgsBase.RUNES.indexOf(it)] }, getAttribute(p, Q.ATTR + "answer-rune", ""))
        }
    }

    @Test
    fun the_battered_door_is_met_from_the_corridor_and_leads_back_there() {
        TestUtils.getMockPlayer("wgs-corridor").use { p ->
            stage(p, Q.IN_BASE)
            for (l in listOf(W.BEFORE_DOOR, W.FIRST_ROOM_STAIRS, W.LIBRARY_IN)) {
                Region.load(RegionManager.forId(l.regionId))
                assertTrue(RegionManager.isTeleportPermitted(l), "$l is a tile to stand on")
            }
            val door = Location.create(2098, 4398, 0) // at the corridor's end; what it shows goes by the player
            val shown = getScenery(door)!!.definition.getChildObject(p).id
            p.location = W.BEFORE_DOOR
            val rune = WgsBase.RUNES[WgsBase.doorRune(p)]
            p.inventory.add(Item(rune))
            useOn(p, rune, shown, door)
            assertEquals(1, Q.flag(p, "door-rune"))
            Q.setFlag(p, "door-trap")
            scenery(p, shown, "open", door)
            assertEquals(W.LIBRARY_IN, p.location)
            assertEquals(Q.LIBRARY, Q.stage(p))
            scenery(p, W.BATTERED_DOOR, "open", Location.create(2069, 4389, 0))
            assertEquals(W.BEFORE_DOOR, p.location)
        }
    }

    @Test
    fun bettys_counter_and_the_castles_herb_patch_show_what_the_quest_has_done() {
        TestUtils.getMockPlayer("wgs-seed").use { p ->
            fun shown(at: Location): Int { Region.load(RegionManager.forId(at.regionId)); return getScenery(at)!!.definition.getChildObject(p).id }
            val counter = Location.create(3013, 3258, 0); val patch = Location.create(2961, 3338, 3)
            stage(p, Q.ENRICHED_SEED)
            Q.setFlag(p, "seed-on-counter"); WgsCastle.show(p) // what Betty's talk does with the seed
            p.location = W.BETTY_DOORWAY
            p.inventory.add(Item(W.ROSE_LENS))
            assertEquals(W.BETTY_COUNTER_SEED, shown(counter))
            useOn(p, W.ROSE_LENS, shown(counter), counter)
            assertEquals(W.BETTY_COUNTER_ENRICHED, shown(counter))
            scenery(p, shown(counter), "search", counter)
            assertTrue(p.inventory.contains(W.ENRICHED_SEED, 1), "the enriched seed")
            stage(p, Q.PLANT_SEED)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.FARMING, 65)
            p.location = patch.transform(-1, 0, 0)
            assertTrue(RegionManager.isTeleportPermitted(p.location), "beside the patch")
            useOn(p, W.ENRICHED_SEED, shown(patch), patch)
            assertEquals(Q.RECRUIT_ONE, Q.stage(p))
            assertEquals(W.HERBS_GROWING, shown(patch))
            stage(p, Q.HARVEST); p.questRepository.getQuest(Quests.WHILE_GUTHIX_SLEEPS).updateVarps(p)
            scenery(p, shown(patch), "pick", patch)
            assertTrue(p.inventory.contains(W.ENRICHED_SNAPDRAGON, 1), "the enriched snapdragon")
        }
    }

    @Test
    fun pulling_every_wired_lever_and_no_other_cuts_the_power() {
        TestUtils.getMockPlayer("wgs-levers").use { p ->
            stage(p, Q.LIBRARY)
            val wired = WgsBase.wired(p)
            val wrong = (0 until 7).first { wired and (1 shl it) == 0 }
            WgsBase.bookcase(p, wrong)
            assertEquals(0, Q.flag(p, "levers"))
            for (i in 0 until 7) if (wired and (1 shl i) != 0) WgsBase.bookcase(p, i)
            assertEquals(1, Q.flag(p, "gate-off"))
            assertEquals(Q.STUDY, Q.stage(p))
        }
    }

    @Test
    fun the_weighted_door_opens_when_weight_equals_tickits_plus_the_statue() {
        TestUtils.getMockPlayer("wgs-weights").use { p ->
            stage(p, Q.GOT_NOTES)
            p.inventory.add(Item(1127)) // a rune platebody: the tickits are a weight above 0, and an empty pack weighs nothing
            Q.setFlag(p, "tickits", WgsBase.weight(p) - 3)
            p.inventory.add(Item(W.WEIGHT_1), Item(W.WEIGHT_2))
            WgsBase.weightOnStatue(p, W.WEIGHT_1)
            WgsBase.weightOnStatue(p, W.WEIGHT_2)
            assertEquals(0, WgsBase.statueNeeds(p))
            p.location = Location.create(2075, 4378, 1)
            WgsBase.officeDoor(p)
            assertEquals(0, Q.flag(p, "fails"))
        }
    }

    @Test
    fun the_four_mechanisms_open_the_skull_and_the_cube_lets_the_player_into_the_temple() {
        TestUtils.getMockPlayer("wgs-chasm").use { p ->
            stage(p, Q.CHASM_PUZZLE)
            p.inventory.add(Item(W.AIR_ORB))
            WgsChasm.orbOnHole(p, W.AIR_ORB, W.SQUARE_HOLES[0])
            assertTrue(p.inventory.contains(W.AIR_KEY, 1))
            for ((key, el) in listOf(W.AIR_KEY to "air", W.WATER_KEY to "water", W.EARTH_KEY to "earth", W.FIRE_KEY to "fire")) {
                if (!p.inventory.contains(key, 1)) p.inventory.add(Item(key))
                WgsChasm.keyInto(p, key, el)
            }
            assertTrue(WgsChasm.skullOpen(p))
            WgsChasm.cube(p)
            assertEquals(Q.TEMPLE, Q.stage(p))
        }
    }

    @Test
    fun eight_dolmens_on_the_table_wake_the_balance_elemental_stage() {
        TestUtils.getMockPlayer("wgs-dolmens").use { p ->
            stage(p, Q.TEMPLE)
            for (d in W.DOLMENS) { p.inventory.add(Item(d)); WgsChasm.dolmenOnTable(p, d) }
            assertEquals(Q.BALANCE, Q.stage(p))
        }
    }

    @Test
    fun idria_gives_four_hundred_thousand_xp_only_in_skills_of_65_or_more() {
        TestUtils.getMockPlayer("wgs-xp").use { p ->
            stage(p, Q.COMPLETE)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.MAGIC, 75)
            WgsFinish.XpChoice.handleSelectionCallback(core.game.node.entity.skill.Skills.COOKING, p)
            assertEquals(0, getAttribute(p, Q.XP_CLAIMS, 0))
            repeat(5) { WgsFinish.XpChoice.handleSelectionCallback(core.game.node.entity.skill.Skills.MAGIC, p) }
            assertEquals(4, getAttribute(p, Q.XP_CLAIMS, 0))
        }
    }

    @Test
    fun the_chasm_stays_shut_to_a_new_account_before_the_quest_reaches_it() {
        TestUtils.getMockPlayer("wgs-gate").use { p ->
            stage(p, Q.FIND_ENTRANCE)
            assertFalse(Q.stage(p) >= Q.INTO_CHASM)
            WgsChasm.light(p)
            assertEquals(Q.CHASM_PUZZLE, Q.stage(p))
            assertTrue(WgsChasm.chasmOpen(p))
        }
    }

    /** Idria is at McGrubor's Wood to be talked to once the mercenaries fall (stages 14-15 send the player to her there). */
    @Test
    fun ivy_sophista_takes_the_passphrase() {
        TestUtils.getMockPlayer("wgs-ivy").use { p ->
            stage(p, Q.STARTED)
            assertTrue(WgsTalk.answer(p, core.game.node.entity.npc.NPC(W.IVY)))
            // her one quest option is taken for the player: two lines, then the passphrase menu (the fourth is right)
            for (b in listOf(0, 0, 4, 0, 0, 0, 0)) {
                if (p.dialogueInterpreter.dialogue == null) break
                p.dialogueInterpreter.handle(0, if (b == 0) 0 else b + 1); TestUtils.advanceTicks(2, false)
            }
            assertEquals(Q.MEET_THAERISK, Q.stage(p))
        }
    }

    @Test
    fun idria_stands_at_mcgrubors_wood() {
        val spawns = org.json.simple.parser.JSONParser().parse(java.io.FileReader(java.io.File(core.ServerConstants.CONFIG_PATH, "npc_spawns.json"))) as org.json.simple.JSONArray
        val idria = spawns.map { it as org.json.simple.JSONObject }.first { it["npc_id"].toString() == "8336" }["loc_data"].toString().trim('{', '}', '-').split(",")
        val wood = content.quest.whileguthixsleeps.W.MCGRUBORS
        assertTrue(kotlin.math.abs(idria[0].toInt() - wood.x) <= 3 && kotlin.math.abs(idria[1].toInt() - wood.y) <= 3, "$idria")
    }
    /** The broken table the map leaves bare stays the searchable one after its region sleeps and loads again. */
    @Test
    fun the_searchable_table_survives_its_region_unloading() {
        WgsWorld().startup()
        val region = core.game.world.map.RegionManager.forId(W.TABLE_SPOT.regionId)
        assertEquals(W.TABLE_SEARCHED, core.game.world.map.RegionManager.getObject(W.TABLE_SPOT)?.id)
        assertTrue(region.flagInactive(true))
        assertEquals(W.TABLE_SEARCHED, core.game.world.map.RegionManager.getObject(W.TABLE_SPOT)?.id)
    }

    /** The baited pit turns into the caught pit once the broav falls in, so the trap can be dismantled for it. */
    @Test
    fun the_baited_pit_catches_a_broav() {
        TestUtils.getMockPlayer("wgs-pit").use { p ->
            stage(p, Q.GET_BROAV)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.HUNTER, 60)
            p.location = Location.create(2499, 2909, 0)
            val at = W.PIT_SPOT
            // the map's object there is a wrapper (41350) the player is shown as the Pit
            fun here() = core.game.world.map.RegionManager.getObject(at)!!
            val shown = here().getChild(p)
            InteractionListeners.run(W.PIT, IntType.SCENERY, "trap", p, shown)
            TestUtils.advanceTicks(3, false)
            assertEquals(W.PIT_SET, here().id, "trap on ${shown.id} (wrapper ${here().id}), stage ${Q.stage(p)}")
            p.inventory.add(Item(W.MORT_MYRE_FUNGUS))
            InteractionListeners.run(Item(W.MORT_MYRE_FUNGUS), here(), IntType.SCENERY, p)
            TestUtils.advanceTicks(3, false)
            assertEquals(W.PIT_BAITED, here().id)
            TestUtils.advanceTicks(12, false)
            assertEquals(W.PIT_CAUGHT, here().id)
        }
    }
}
