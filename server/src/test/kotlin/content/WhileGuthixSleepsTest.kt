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
import core.game.node.entity.skill.Skills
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

    /** Whoever the quest has something to say through stands somewhere in the world under that id (Juna is scenery). */
    @Test
    fun the_people_the_quest_needs_are_spawned() {
        val spawned = Regex("\"npc_id\": *\"(\\d+)\"").findAll(java.io.File("data/configs/npc_spawns.json").readText()).map { it.groupValues[1].toInt() }.toSet()
        val needed = with(W) { listOf(RADIMUS, HUNTING_EXPERT, BARMAN, BETTY, TURAEL, MAZCHNA, DURADEL, GHOMMAL, HARRALLAK, SLOANE, HAZELMERE, SIR_TIFFY) }
        assertEquals(emptyList<Int>(), needed.filter { it !in spawned })
    }

    /** Cyrisus joins by NPC Contact alone: the spell's window lists him while he is being recruited, Dream Mentor long done. */
    @Test
    fun cyrisus_answers_npc_contact_while_he_is_recruited() {
        content.interfaces.NPCContactInterface().defineInterfaceListeners()
        TestUtils.getMockPlayer("wgs-cyrisus").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DREAM_MENTOR), 100)
            stage(p, Q.RECRUIT_ONE - 1)
            core.game.interaction.InterfaceListeners.run(p, core.game.component.Component(429), 155, 32, -1, -1)
            assertTrue(p.dialogueInterpreter.dialogue == null, "not before Idria asks")
            stage(p, Q.RECRUIT_ONE)
            core.game.interaction.InterfaceListeners.run(p, core.game.component.Component(429), 155, 32, -1, -1)
            repeat(60) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 2) }
            assertEquals(1, Q.flag(p, "recruit-cyrisus"))
        }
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
            p.location = W.OFFICE_IN
            WgsBase.officeDoor(p); TestUtils.advanceTicks(2, false)
            assertEquals(0, Q.flag(p, "fails"))
            assertEquals(W.OFFICE_OUT, p.location)
            WgsBase.officeDoor(p); TestUtils.advanceTicks(2, false)
            assertEquals(W.OFFICE_OUT, p.location, "shut from that side until the quest is done")
        }
    }

    /** The tiles a walk from [from] comes to, doors shut. */
    private fun walk(from: Location): Set<Location> {
        fun flag(l: Location): Int { Region.load(RegionManager.forId(l.regionId)); return RegionManager.getClippingFlag(l.z, l.x, l.y) }
        val out = hashSetOf(from); val next = ArrayDeque(listOf(from))
        while (next.isNotEmpty()) { val at = next.removeFirst()
            for ((dx, dy, side) in listOf(Triple(1, 0, 0x80), Triple(-1, 0, 0x8), Triple(0, 1, 0x20), Triple(0, -1, 0x2))) {
                val to = at.transform(dx, dy, 0)
                if (to !in out && flag(to) and (0x1280100 or side) == 0) { out.add(to); next.add(to) }
            }
        }
        return out
    }

    @Test
    fun every_object_of_the_chasm_and_the_temple_stands_on_a_way_the_player_can_walk() {
        WgsWorld().startup()
        TestUtils.getMockPlayer("wgs-map").use { p ->
            for (f in W::class.java.declaredFields) { f.isAccessible = true
                val l = f.get(W) as? Location ?: continue
                if (f.name in listOf("PIT_SPOT", "TABLE_SPOT", "BKF_BASEMENT_TILE", "STONE_AT")) continue // an object's own tile
                Region.load(RegionManager.forId(l.regionId))
                assertTrue(RegionManager.isTeleportPermitted(l), "${f.name} $l is a tile to stand on")
            }
            val (west, middle, east) = listOf(W.CAVITY_WEST, W.CAVITY_MIDDLE, W.CAVITY_EAST).map { WgsChasm.TUNNELS[it]!! }
            val landing = Location.create(2538, 5881, 0) // the light creature's
            val places = listOf(
                landing to mapOf(W.REMAINS[0] to (2531 to 5880), W.REMAINS[1] to (2531 to 5882), W.SKELETON to (2534 to 5886), W.ROCKS[0] to (2536 to 5884),
                    W.ROCKS[1] to (2520 to 5882), W.BRAZIERS[0] to (2517 to 5869), W.BRAZIERS[1] to (2537 to 5868), W.RECESS_WEST to (2520 to 5837),
                    W.RECESS_EAST to (2532 to 5837), W.RECESS_MIDDLE to (2526 to 5834), W.CAVITY_WEST to (2521 to 5839), W.CAVITY_MIDDLE to (2527 to 5836), W.CAVITY_EAST to (2533 to 5839)),
                west.first to mapOf(W.LOCK_EARTH to (2604 to 5862), W.TUNNEL_EXIT to (2607 to 5871)),
                middle.first to mapOf(W.LOCK_WATER to (2574 to 5839), W.TUNNEL_EXIT to (2590 to 5849)),
                east.first to mapOf(W.LOCK_AIR to (2584 to 5863), W.TUNNEL_EXIT to (2573 to 5881)),
                Location.create(2524, 5832, 2) to mapOf(41300 to (2527 to 5832)), // up the walls: the stone cube, which changes
                Location.create(2525, 5810, 0) to mapOf(41299 to (2539 to 5780), W.MYSTERIOUS_STONE to (W.STONE_AT.x to W.STONE_AT.y)), // the temple: the stone table, which changes
            )
            for ((from, objects) in places) {
                val way = walk(from)
                for ((id, at) in objects) {
                    val there = getScenery(at.first, at.second, from.z)
                    assertEquals(id, there?.id, "at $at")
                    val near = (-1..there!!.definition.sizeX).flatMap { dx -> (-1..there.definition.sizeY).map { dy -> there.location.transform(dx, dy, 0) } }
                    assertTrue(near.any { it in way }, "$id ${there.name} $at can be walked to from $from")
                }
                if (from == landing) for (t in WgsChasm.TUNNELS.values) assertTrue(t.second in way, "out of a tunnel at ${t.second}")
                if (from.y == 5810) {
                    assertTrue(W.BESIDE_STONE in way)
                    val spawns = org.json.simple.parser.JSONParser().parse(java.io.FileReader(java.io.File(core.ServerConstants.CONFIG_PATH, "npc_spawns.json"))) as org.json.simple.JSONArray
                    for (id in W.DRUID_SPIRITS) {
                        val (x, y) = spawns.map { it as org.json.simple.JSONObject }.first { it["npc_id"] == "$id" }["loc_data"].toString().trim('{').split(",").take(2).map { it.toInt() }
                        assertTrue(Location.create(x, y, 0) in way, "druid spirit $id at $x,$y")
                    }
                }
            }
        }
    }

    @Test
    fun the_orbs_free_the_keys_the_locks_take_them_and_the_cube_opens_the_skull() {
        TestUtils.getMockPlayer("wgs-chasm").use { p ->
            stage(p, Q.CHASM_PUZZLE)
            fun at(x: Int, y: Int, z: Int = 0): Location { Region.load(RegionManager.forId(Location.create(x, y, z).regionId)); return Location.create(x, y, z) }
            for (tool in listOf(W.SPADE, W.HAMMER, W.CHISEL)) p.inventory.add(Item(tool))
            for ((rocks, orb) in listOf(W.ROCKS[0] to W.FIRE_ORB, W.ROCKS[1] to W.EARTH_ORB)) {
                WgsChasm.rocks(p, rocks)
                while (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 2)
                assertTrue(p.inventory.remove(Item(orb)), "levered and chiselled, the rocks give their orb")
            }
            for ((orb, key, recess) in listOf(Triple(W.EARTH_ORB, W.EARTH_KEY, W.RECESS_WEST), Triple(W.AIR_ORB, W.AIR_KEY, W.RECESS_EAST), Triple(W.FIRE_ORB, W.FIRE_KEY, W.RECESS_MIDDLE), Triple(W.WATER_ORB, W.WATER_KEY, W.SKULL_MOUTH))) {
                p.inventory.add(Item(orb)); WgsChasm.orbOnHole(p, orb, recess)
                assertTrue(p.inventory.contains(key, 1), "the key of $recess")
            }
            for ((cavity, key, lock) in listOf(Triple(at(2521, 5839), W.EARTH_KEY, at(2604, 5862)), Triple(at(2527, 5836), W.WATER_KEY, at(2574, 5839)), Triple(at(2533, 5839), W.AIR_KEY, at(2584, 5863)))) {
                val id = getScenery(cavity)!!.id
                p.location = WgsChasm.TUNNELS[id]!!.second
                scenery(p, id, "enter", cavity)
                assertEquals(WgsChasm.TUNNELS[id]!!.first, p.location)
                WgsChasm.keyInto(p, key, WgsChasm.LOCK_OF[getScenery(lock)!!.id]!!)
                assertFalse(p.inventory.contains(key, 1), "$key is in its lock")
                scenery(p, W.TUNNEL_EXIT, "exit", p.location.transform(0, 1, 0))
                assertEquals(WgsChasm.TUNNELS[id]!!.second, p.location)
            }
            val cube = at(2527, 5832, 2)
            assertFalse(getScenery(cube)!!.definition.getChildObject(p).id == W.STONE_CUBE, "the cube waits for the fourth key")
            WgsChasm.keyInto(p, W.FIRE_KEY, "fire")
            p.location = at(2526, 5832, 2)
            scenery(p, getScenery(cube)!!.definition.getChildObject(p).id, "search", cube)
            assertEquals(Q.TEMPLE, Q.stage(p))
        }
    }

    @Test
    fun the_spirits_dolmens_on_the_table_wake_the_balance_elemental_stage() {
        TestUtils.getMockPlayer("wgs-dolmens").use { p ->
            stage(p, Q.TEMPLE)
            p.inventory.add(Item(W.DRUID_POUCH))
            for (s in W.DRUID_SPIRITS) WgsChasm.spirit(p, core.game.node.entity.npc.NPC(s))
            p.inventory.remove(Item(W.DOLMENS[0]))
            WgsChasm.spirit(p, core.game.node.entity.npc.NPC(W.DRUID_SPIRITS[0])) // a lost dolmen can be had again
            val table = Location.create(2539, 5780, 0)
            Region.load(RegionManager.forId(table.regionId))
            p.location = table.transform(-1, 1, 0)
            for ((laid, d) in W.DOLMENS.withIndex()) {
                val shown = getScenery(table)!!.definition.getChildObject(p).id
                assertEquals(W.STONE_TABLE[laid], shown)
                useOn(p, d, shown, table)
            }
            assertEquals(Q.BALANCE, Q.stage(p))
        }
    }

    @Test
    fun the_balance_elemental_keeps_its_wounds_when_it_changes_form() {
        TestUtils.getMockPlayer("wgs-elemental").use { p ->
            stage(p, Q.BALANCE)
            Region.load(RegionManager.forId(W.BESIDE_STONE.regionId))
            p.location = W.BESIDE_STONE.transform(-3, 0, 0)
            WgsFights.balance(p)
            val e = RegionManager.getLocalNPCs(W.BESIDE_STONE, 10).first { it.id in W.BALANCE_ELEMENTAL && WgsFights.ownedBy(it, p) }
            e.skills.lifepoints -= 5
            val (form, left) = e.id to e.skills.lifepoints
            val changes = BalanceElementalBehavior()
            p.location = W.BESIDE_STONE
            assertEquals("Protect from Missiles", WgsFights.nextBlow(p, mapOf("melee" to "Rune scimitar"))!!["pray"])
            repeat(20) { changes.tick(e) }
            assertTrue(e.id != form, "another form")
            assertEquals("Protect from Melee", WgsFights.nextBlow(p, mapOf("melee" to "Rune scimitar"))!!["pray"])
            assertEquals(left, e.skills.lifepoints)
            e.clear()
        }
    }

    /** Click on what stands on a tile, and through what it says (the first option of a menu), from a tile beside it that [from] can walk to. */
    private fun click(p: Player, id: Int, option: String, at: Location) {
        val there = getScenery(at)!!
        val shown = there.definition.getChildObject(p).id
        assertEquals(id, shown, "at $at")
        val way = walk(p.location)
        val near = (0 until there.sizeX).flatMap { dx -> (0 until there.sizeY).map { dy -> at.transform(dx, dy, 0) } }
        val beside = way.firstOrNull { it in near } ?: way.firstOrNull { w -> near.any { it.getDistance(w) <= 1.0 } }
        assertTrue(beside != null, "$id at $at can be walked to from ${p.location}")
        p.location = beside!!
        assertTrue(InteractionListeners.run(shown, IntType.SCENERY, option, p, Scenery(shown, at, there.type, there.rotation)), "$option on $id does something")
        TestUtils.advanceTicks(6, false)
        while (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 2)
    }

    private fun talk(p: Player, npc: core.game.node.entity.npc.NPC) {
        InteractionListeners.run(npc.id, IntType.NPC, "talk-to", p, npc)
        TestUtils.advanceTicks(6, false) // up to him
        var lines = 0
        while (p.dialogueInterpreter.dialogue != null && lines++ < 80) p.dialogueInterpreter.handle(0, 2)
        TestUtils.advanceTicks(3, false)
    }

    @Test
    fun a_charge_orb_spell_on_the_carved_tile_opens_the_catacombs() {
        TestUtils.getMockPlayer("wgs-tile").use { p ->
            WgsSpells().defineListeners()
            stage(p, Q.CHARGE_TILE)
            Region.load(RegionManager.forId(W.BKF_BASEMENT_TILE.regionId))
            WgsWorld().startup()
            p.location = W.BKF_BASEMENT_TILE.transform(-1, 0, 0)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.MAGIC, 99); p.skills.setLevel(core.game.node.entity.skill.Skills.MAGIC, 99)
            p.inventory.add(Item(567), Item(555, 30), Item(564, 3))
            val tile = getScenery(W.BKF_BASEMENT_TILE)!!
            content.skill.magic.SpellListeners.run(content.skill.magic.Modern.CHARGE_WATER_ORB, content.skill.magic.SpellListener.OBJECT, "modern", p, tile)
            TestUtils.advanceTicks(4, false)
            assertEquals(Q.CATACOMBS, Q.stage(p), "cast on ${tile.id}, seen as ${tile.getChild(p).id}")
        }
    }

    @Test
    fun the_castles_talks_lead_from_the_enriched_seed_to_the_fortress_and_on_to_the_chasm() {
        TestUtils.getMockPlayer("wgs-castle").use { p ->
            for (skill in intArrayOf(core.game.node.entity.skill.Skills.FARMING, core.game.node.entity.skill.Skills.HERBLORE)) p.skills.setStaticLevel(skill, 99)
            fun ask(id: Int, option: Int = 1, until: () -> Boolean = { false }) {
                assertTrue(WgsTalk.answer(p, core.game.node.entity.npc.NPC(id)), "$id answers at ${Q.stage(p)}")
                var lines = 0
                while (p.dialogueInterpreter.dialogue != null && !until() && lines++ < 120) p.dialogueInterpreter.handle(0, option + 1)
            }
            stage(p, Q.ENRICHED_SEED)
            p.inventory.add(Item(W.ENRICHED_SEED))
            ask(W.THAERISK_CASTLE) { Q.stage(p) == Q.PLANT_SEED }
            WgsCastle.plant(p)
            for (who in listOf("turael", "mazchna", "duradel", "cyrisus")) Q.setFlag(p, "recruit-$who")
            ask(W.IDRIA_CASTLE) { Q.stage(p) == Q.HARVEST }
            WgsCastle.harvest(p)
            ask(W.THAERISK_CASTLE) { Q.stage(p) == Q.MAKE_SERUM }
            WgsCastle.mixSerum(p)
            assertTrue(p.inventory.containsAtLeastOneItem(W.SUPER_SERUM), "the herb went into the serum, not to Thaerisk")
            WgsCastle.serumOnSpy(p)
            p.location = W.CELL_INSIDE
            p.inventory.add(Item(W.CHARCOAL), Item(W.PAPYRUS))
            WgsCastle.sketch(p)
            ask(W.IDRIA_CASTLE) { Q.stage(p) == Q.RECRUIT_TWO }
            for (who in listOf("ghommal", "harrallak", "sloane")) Q.setFlag(p, "recruit-$who")
            val stood = p.location
            ask(W.AKRISAE, 2) // "No." to his teleport
            TestUtils.advanceTicks(8, false)
            assertEquals(Q.CHARGE_TILE, Q.stage(p), "the one talk is enough")
            assertEquals(stood, p.location)
            stage(p, Q.BRIEFING)
            ask(W.AKRISAE)
            TestUtils.advanceTicks(8, false)
            assertEquals(Q.CHARGE_TILE, Q.stage(p))
            assertEquals(Location.create(3016, 3513, 0), p.location)
            for ((from, to) in listOf(Q.SUROK_CAUGHT to Q.SQUALL_DISGUISE, Q.AFTER_TEMPLE to Q.FIND_ENTRANCE)) {
                stage(p, from)
                var heard = 0
                ask(W.AKRISAE) { heard++ > 6 } // walks off halfway
                p.dialogueInterpreter.close()
                ask(W.AKRISAE) { Q.stage(p) == to }
                assertEquals(to, Q.stage(p), "asked again after walking off at $from")
            }
        }
    }

    @Test
    fun betty_takes_the_seed_from_a_player_who_first_walked_off_from_her() {
        TestUtils.getMockPlayer("wgs-betty").use { p ->
            stage(p, Q.ENRICHED_SEED)
            val betty = core.game.node.entity.npc.NPC(W.BETTY)
            assertTrue(WgsTalk.answer(p, betty))
            p.dialogueInterpreter.close()
            p.inventory.add(Item(W.SNAPDRAGON_SEED))
            WgsTalk.answer(p, betty)
            repeat(20) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 3) } // her second option
            assertEquals(1, Q.flag(p, "seed-on-counter"))
        }
    }

    @Test
    fun the_chest_in_movarios_bed_is_searched_where_the_bed_stands() {
        TestUtils.getMockPlayer("wgs-bed").use { p ->
            stage(p, Q.BEDROOM)
            Region.load(RegionManager.forId(W.BEDROOM.regionId))
            p.location = W.BEDROOM
            val bed = Location.create(2067, 4378, 2)
            click(p, W.BED, "search", bed)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.THIEVING, 99) // a practised hand never slips
            click(p, W.BED_CHEST, "search", bed)
            assertEquals(1, Q.flag(p, "chest-trap"))
        }
    }

    @Test
    fun the_catacombs_are_crossed_and_silif_is_led_from_his_cell_to_the_maps_and_surok_tagged() {
        TestUtils.getMockPlayer("wgs-silif").use { p ->
            stage(p, Q.CATACOMBS)
            for (x in 45..48) for (y in 153..158) Region.load(RegionManager.forId((x shl 8) or y))
            p.location = W.CATACOMBS_ARRIVAL
            click(p, W.CATACOMB_BRIDGE, "jump-to", Location.create(3024, 9945, 1))
            click(p, W.CATACOMB_WALL, "climb-up", Location.create(3045, 9973, 1))
            val hq = Location.create(3016, 10047, 2); val out = Location.create(3025, 10089, 1)
            click(p, W.SOLID_DOOR_NORTH, "open", hq)
            p.inventory.add(Item(W.LOBSTER, 28))
            click(p, W.KEY_RACK, "search", Location.create(3035, 10104, 1))
            click(p, 41278, "search", Location.create(3036, 10099, 1))
            assertEquals(0, Q.flag(p, "hq-food"), "a full pack leaves the desk as it was")
            WgsCatacombs.squallWardrobe(p)
            assertFalse(core.game.node.item.GroundItemManager.getItems().any { it.id == W.CELL_KEY || it.id == W.SQUALL_TOP }, "and drops no key and no robes")
            p.inventory.clear()
            click(p, W.KEY_RACK, "search", Location.create(3035, 10104, 1))
            click(p, 41278, "search", Location.create(3036, 10099, 1))
            assertTrue(p.inventory.containsAtLeastOneItem(W.LOBSTER) && p.inventory.containsAtLeastOneItem(W.RESTORE))
            click(p, W.WARDROBE_ELITE, "open", Location.create(3031, 10105, 1))
            click(p, W.WARDROBE_ELITE_OPEN, "search", Location.create(3031, 10105, 1))
            assertTrue(W.ELITE.all { p.inventory.getAmount(it) == 1 }, "the wardrobe holds a suit")
            val drops = ArrayList<Item>()
            repeat(4) { EliteBlackKnightBehavior().onDropTableRolled(core.game.node.entity.npc.NPC(W.ELITE_KNIGHTS[0]), p, drops) }
            assertEquals(W.ELITE.toSet(), drops.map { it.id }.toSet(), "three knights leave the other")
            W.ELITE.zip(listOf(0, 4, 7)).forEach { (piece, slot) -> p.equipment.replace(Item(piece), slot) }
            click(p, W.SOLID_DOOR_HQ, "open", out)
            val cell = Location.create(3044, 10039, 2)
            click(p, W.CATACOMB_CELL, "open", cell)
            val jailed = core.game.node.entity.npc.NPC(W.SILIF_JAIL, W.SILIF_CELL)
            repeat(3) { if (WgsSilif.of(p) == null) talk(p, jailed) }
            val silif = WgsSilif.of(p)
            assertTrue(silif != null, "fed, restored and dressed, Silif follows")
            click(p, W.CATACOMB_CELL, "open", cell)
            click(p, W.SOLID_DOOR_NORTH, "open", hq)
            assertTrue(silif!!.location.z == 1 && silif.location.withinDistance(p.location, 12), "Silif came along: ${silif.location}")
            talk(p, silif)
            assertFalse(p.inventory.containsAtLeastOneItem(W.TELEORB), "he is not at the maps yet")
            p.location = W.SQUALL_MAPS
            talk(p, silif)
            assertTrue(p.inventory.containsAtLeastOneItem(W.TELEORB), "by the maps Silif hands over his teleorb")
            fun mine(id: Int) = RegionManager.getLocalNPCs(W.SQUALL_SPOT, 12).firstOrNull { it.id == id && WgsFights.ownedBy(it, p) }
            content.area.wilderness.BorkNPC().newInstance(null) // Bork's lair has a Surok of its own, whom nobody can strike
            click(p, W.HQ_LADDER_UP, "climb-up", Location.create(3054, 10103, 1))
            TestUtils.advanceTicks(6, false)
            assertTrue(mine(W.SUROK_FIGHT)!!.isAttackable(p, core.game.node.entity.combat.CombatStyle.MAGIC, false), "a spell can be cast at Surok")
            mine(W.SUROK_FIGHT)!!.clear()
            TestUtils.advanceTicks(4, false)
            mine(W.SUROK_CAUGHT)!!.clear()
            click(p, W.HQ_LADDER_DOWN, "climb-down", Location.create(3054, 10103, 2))
            click(p, W.HQ_LADDER_UP, "climb-up", Location.create(3054, 10103, 1))
            InteractionListeners.run(Item(W.TELEORB), mine(W.SUROK_CAUGHT)!!, IntType.NPC, p)
            TestUtils.advanceTicks(10, false) // up to him
            assertEquals(Q.SUROK_CAUGHT, Q.stage(p), "a player who climbed down before tagging Surok finds him where he fell")
        }
    }

    /** The southern wardrobe, a varbit object clicked by the form it shows, opens every time: left to shut or closed. */
    @Test
    fun the_squall_wardrobe_opens_every_time() {
        TestUtils.getMockPlayer("wgs-wardrobe").use { p ->
            val at = Location.create(3035, 10089, 1)
            Region.load(RegionManager.forId(at.regionId))
            p.location = Location.create(3034, 10089, 1)
            fun shown() = getScenery(at)!!.let { it.getChild(p) ?: it }
            fun use(option: String): Int {
                val s = shown()
                InteractionListeners.run(s.id, IntType.SCENERY, option, p, s)
                TestUtils.advanceTicks(4, false)
                return shown().id
            }
            repeat(3) {
                assertEquals(W.WARDROBE_SQUALL_OPEN, use("open"), "opened time ${it + 1}")
                TestUtils.advanceTicks(100, false)
                assertEquals(W.WARDROBE_SQUALL, shown().id, "and shut again")
            }
            use("open")
            assertEquals(W.WARDROBE_SQUALL, use("close"))
            assertEquals(W.WARDROBE_SQUALL_OPEN, use("open"))
        }
    }

    /** Beaten, Surok lies where he fell however long the player takes over the teleorb, and goes once they leave the room. */
    @Test
    fun fallen_surok_waits_while_the_player_is_in_the_room() {
        TestUtils.getMockPlayer("wgs-fallen").use { p ->
            fun fallen() = RegionManager.getLocalNPCs(W.SQUALL_SPOT, 10).firstOrNull { it.id == W.SUROK_CAUGHT && WgsFights.ownedBy(it, p) }
            Region.load(RegionManager.forId(W.SQUALL_SPOT.regionId))
            p.location = W.SQUALL_ROOM
            WgsFights.fallen(p)
            TestUtils.advanceTicks(500, false)
            assertTrue(fallen()?.isActive == true, "he is still there")
            p.location = Location.create(3054, 10104, 1)
            TestUtils.advanceTicks(6, false)
            assertTrue(fallen() == null, "and gone once the player climbed down")
        }
    }

    @Test
    fun a_player_the_demons_killed_meets_them_again_at_the_stone() {
        TestUtils.getMockPlayer("wgs-demons").use { p ->
            fun mine() = RegionManager.getLocalNPCs(W.BESIDE_STONE, 10).filter { it.id == W.TORMENTED_DEMON && WgsFights.ownedBy(it, p) }
            stage(p, Q.DEMONS)
            Region.load(RegionManager.forId(W.BESIDE_STONE.regionId))
            p.location = W.BESIDE_STONE
            WgsChasm.mysteriousStone(p)
            assertEquals(2, mine().size)
            TestUtils.advanceTicks(5, false)
            assertEquals(WgsFights.JAS_LEVEL, p.skills.getLevel(Skills.STRENGTH), "the Stone of Jas' power")
            assertEquals(WgsFights.JAS_LEVEL, p.skills.lifepoints)
            p.location = Location.create(3222, 3218, 0) // where a death puts him
            TestUtils.advanceTicks(8, false)
            assertEquals(0, mine().size)
            assertEquals(p.skills.getStaticLevel(Skills.STRENGTH), p.skills.getLevel(Skills.STRENGTH), "left behind with the fight")
            assertTrue(p.skills.lifepoints <= p.skills.maximumLifepoints)
            p.location = W.BESIDE_STONE
            WgsChasm.mysteriousStone(p)
            assertEquals(2, mine().size)
        }
    }

    @Test
    fun the_transcripts_stand_ins_are_the_players_name_and_sex() {
        TestUtils.getMockPlayer("wgs-name").use { p ->
            assertEquals("Who's this? Wgs-name! He's over there", WgsTranscript.name(p, "Who's this? Player! [He's/She's] over there"))
        }
    }

    @Test
    fun movario_and_darve_wait_behind_the_player_at_the_stone_of_jas() {
        TestUtils.getMockPlayer("wgs-finders").use { p ->
            fun two() = RegionManager.getLocalNPCs(W.BESIDE_STONE, 10).filter { it.id in intArrayOf(W.MOVARIO_STONE, W.DARVE_STONE) && WgsFights.ownedBy(it, p) }
            stage(p, Q.STONE_OF_JAS)
            Region.load(RegionManager.forId(W.BESIDE_STONE.regionId))
            p.location = W.BESIDE_STONE
            WgsChasm.mysteriousStone(p)
            WgsChasm.mysteriousStone(p) // touched again: the same two
            assertEquals(2, two().size)
            assertTrue(two().none { RegionManager.isClipped(it.location) }, "on open ground")
            assertTrue(two().all { WgsTalk.answer(p, it) }, "each answers")
            stage(p, Q.DEMONS)
            TestUtils.advanceTicks(5, false)
            assertEquals(0, two().size)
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
            assertFalse(WgsChasm.chasmOpen(p), "Movario has not agreed to cast his light yet")
            Q.setFlag(p, "movario")
            assertTrue(WgsChasm.chasmOpen(p))
            WgsChasm.light(p)
            assertEquals(Q.CHASM_PUZZLE, Q.stage(p))
            assertTrue(WgsChasm.chasmOpen(p))
        }
    }

    /** Movario, Darve, two goblins and the rope are at the chasm's north edge, on the ground, for that part of the quest only. */
    @Test
    fun movario_searches_from_the_chasms_edge_only_while_the_quest_is_there() {
        val people = core.game.system.config.NPCSpawner.spawns().filter { it.location.regionId == 12948 && it.id != 2021 }
        assertEquals(listOf(8471, 8472, 8473, 8473), people.map { it.id }.sorted())
        assertEquals(Location.create(3228, 9527, 2), people.first { it.id == 8471 }.location)
        for (s in people) {
            RegionManager.forId(s.location.regionId).also { Region.load(it) }
            assertEquals(0, RegionManager.getClippingFlag(s.location.z, s.location.x, s.location.y) and 0x1280100, "${s.id} stands on open ground at ${s.location}")
        }
        val rock = getScenery(Location.create(3225, 9527, 2))!!
        val shownAs = mapOf(8471 to W.MOVARIO, 8472 to W.DARVE, 8473 to W.CAVE_GOBLIN)
        val npcs = shownAs.keys.associateWith { core.game.node.entity.npc.NPC.create(it, Location.create(3228, 9527, 2)).also { n -> n.init() } }
        TestUtils.getMockPlayer("wgs-movario").use { p ->
            for (s in listOf(0, Q.AFTER_TEMPLE, Q.FIND_ENTRANCE, Q.CHASM_PUZZLE, Q.BALANCE, Q.STONE_OF_JAS, Q.COMPLETE)) {
                stage(p, s)
                WgsChasm.show(p)
                val there = s in Q.FIND_ENTRANCE..Q.BALANCE
                for ((id, shown) in shownAs) assertEquals(if (there) shown else id, npcs[id]!!.getShownNPC(p).id, "npc $id at stage $s")
                assertEquals(if (there) "Rock" else rock.name, rock.getChild(p).name, "the rope's rock at stage $s")
                if (there) for (npc in npcs.values) {
                    assertTrue(WgsTalk.answer(p, npc), "${npc.id} talks at stage $s")
                    p.dialogueInterpreter.close()
                }
            }
        }
        npcs.values.forEach { it.clear() }
    }

    /** The cave needs no light source (the light creatures and the tears light it): a little dim, and no insects. */
    @Test
    fun the_tears_of_guthix_cave_is_dim_but_never_dark() {
        val zone = core.game.world.map.zone.impl.DarkZone.tearsOfGuthix()
        assertFalse(core.game.world.map.zone.impl.DarkZone.isDark(3228, 9527, 2))
        assertTrue(core.game.world.map.zone.impl.DarkZone.isDark(3226, 9542, 0))
        TestUtils.getMockPlayer("tog-dim").use { p ->
            for ((light, overlay) in listOf(null to 97, 33 to 97, 4524 to 97, 4702 to null)) {
                p.inventory.clear()
                light?.let { p.inventory.add(Item(it)) }
                zone.enter(p)
                assertEquals(overlay, p.interfaceManager.overlay?.id, "the overlay with light $light")
                zone.updateOverlay(p)
                assertEquals(overlay, p.interfaceManager.overlay?.id, "the overlay after a change with light $light")
                zone.leave(p, false)
                assertEquals(null, p.interfaceManager.overlay)
            }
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

    @Test
    fun the_temples_cave_opening_is_there_again_after_the_empty_area_unloads() {
        content.area.lumbridge.LumbridgeBasementPlugin().newInstance(null)
        val at = core.game.world.map.Location.create(2526, 5828, 2)
        val region = core.game.world.map.RegionManager.forId(at.regionId)
        assertTrue(region.unload(true))
        core.game.world.map.Region.load(region)
        assertEquals(40260, core.api.getScenery(at)?.id)
    }
}
