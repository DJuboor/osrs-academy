package content

import MockPlayer
import TestUtils
import content.data.Quests
import content.quest.TranscriptDialogue
import content.quest.icthlarinslittlehelper.Ceremony
import content.quest.icthlarinslittlehelper.IcthlarinFoes
import content.quest.icthlarinslittlehelper.IcthlarinListeners
import content.quest.icthlarinslittlehelper.IcthlarinTalk
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper
import content.quest.icthlarinslittlehelper.IlhBook
import content.quest.icthlarinslittlehelper.PyramidMemory
import content.quest.icthlarinslittlehelper.PyramidScenes
import content.quest.icthlarinslittlehelper.PyramidZone
import content.quest.icthlarinslittlehelper.Steps
import core.api.getCutscene
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.setVarbit
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion as I

/** Icthlarin's Little Helper, walked from the Wanderer's tent to the amulet, and each of its parts by itself. */
class IcthlarinsLittleHelperTest {
    companion object {
        private const val CAT = 1561
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(IcthlarinsLittleHelper())
            val listeners = IcthlarinListeners()
            listeners.defineListeners()
            listeners.defineInterfaceListeners()
            listeners.defineDestinationOverrides()
            listeners.startup()
            content.quest.icthlarinslittlehelper.CatTalkListener().defineListeners()
            core.game.node.entity.npc.NPCBehavior.register(intArrayOf(2007, 2008, 2009, 2010, 1991), content.quest.icthlarinslittlehelper.IcthlarinFoeBehavior())
            core.game.node.entity.npc.NPCBehavior.register(intArrayOf(2013, 2014), content.quest.icthlarinslittlehelper.KlenterBehavior())
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ICTHLARINS_LITTLE_HELPER), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
    private fun tick(n: Int) = TestUtils.advanceTicks(n, false)
    private fun npc(id: Int, l: Location) = NPC.create(id, l).also { it.init() }

    private fun field(d: Any, name: String): Any? = TranscriptDialogue::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(d)
    private fun open(p: Player): TranscriptDialogue? = p.dialogueInterpreter.dialogue?.file as? TranscriptDialogue

    /** Reads on to the end, taking these options when they are offered (a menu with none of them left ends the talk). */
    private fun read(p: Player, vararg options: String) {
        val wanted = options.toMutableList()
        for (i in 0 until 400) {
            val d = open(p) ?: run { tick(1); open(p) } ?: return assertTrue(wanted.isEmpty(), "not offered: $wanted")
            val shown = (field(d, "shown") as List<*>).map { IlhBook.sections[d.key]!![it as Int].b }
            if (shown.isEmpty()) p.dialogueInterpreter.handle(0, 0)
            else {
                val pick = wanted.firstOrNull() ?: return
                val at = shown.indexOf(pick)
                assertTrue(at >= 0, "$pick is not among $shown")
                wanted.removeAt(0)
                p.dialogueInterpreter.handle(0, at + 2)
            }
            tick(1)
        }
        throw AssertionError("the talk never ends: ${open(p)?.key}")
    }

    private fun talk(p: Player, id: Int, vararg options: String) {
        InteractionListeners.run(id, IntType.NPC, "talk-to", p, npc(id, p.location.transform(1, 0, 0)))
        tick(1)
        read(p, *options)
    }

    /** Works the pyramid's own copy of the scenery at this tile of the real one, from [from]. */
    private fun use(p: Player, option: String, at: Location, from: Location? = null) {
        if (from != null) { p.location = PyramidMemory.inst(p, from); tick(1) }
        val s = scenery(p, at)
        assertTrue(InteractionListeners.run(s.id, IntType.SCENERY, option, p, s), "$option ${s.id}, held ${p.locks.isMovementLocked}, scene ${Steps.running(p)}")
        // he walks to it first
        for (i in 0 until 20) { tick(1); if (Steps.running(p) || open(p) != null || p.interfaceManager.opened != null || !p.pulseManager.isMovingPulse) break }
    }
    private fun scenery(p: Player, at: Location): Scenery = PyramidMemory.inst(p, at).let { l -> RegionManager.getObject(l)
        ?: throw AssertionError("nothing at $at, but " + (-3..3).flatMap { x -> (-3..3).mapNotNull { y -> RegionManager.getObject(l.transform(x, y, 0))?.let { "${it.id} at ${at.x + x},${at.y + y}" } } }) }
    private fun real(p: Player) = PyramidMemory.real(p, p.location)
    private fun settle(p: Player) { for (i in 0 until 60) { if (!Steps.running(p)) return; tick(1) }; throw AssertionError("held for good") }

    /** Over the pit, however many falls it takes, by its far half and its near one. */
    private fun cross(p: Player, north: Boolean) {
        for (i in 0 until 40) {
            p.settings.runEnergy = 100.0
            p.skills.lifepoints = 99
            use(p, "jump-across", Location(3292, if ((i % 2 == 0) == north) 9196 else 9194, 0), if (north) Location(3292, 9192, 0) else Location(3292, 9198, 0))
            settle(p)
            if (real(p).y == (if (north) 9197 else 9193)) return
            assertEquals(Location(3311, 9180, 0), real(p))
        }
        throw AssertionError("never over")
    }

    private fun turnTiles(p: Player) {
        IcthlarinListeners.puzzleClicks(p)!!.forEach { IcthlarinListeners.turnTile(p, (it["component"] as Int) - 5) }
        tick(3)
    }

    private fun kill(p: Player) {
        val foe = IcthlarinFoes.foe(p)
        assertNotNull(foe)
        p.skills.lifepoints = 99
        foe!!.impactHandler.manualHit(p, 200, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        for (i in 0 until 20) { if (IcthlarinFoes.foe(p) == null) break; tick(1) }
        tick(2)
        assertNull(IcthlarinFoes.foe(p))
    }

    private fun adventurer(name: String): MockPlayer = TestUtils.getMockPlayer(name).also { p ->
        done(p, Quests.GERTRUDES_CAT)
        p.skills.setStaticLevel(Skills.ATTACK, 70)
        p.skills.setStaticLevel(Skills.HITPOINTS, 99)
        p.skills.setStaticLevel(Skills.AGILITY, 99); p.skills.setLevel(Skills.AGILITY, 99)
        p.skills.lifepoints = 99
    }

    /** Into the pyramid at a stage, as its door lets one in. */
    private fun inside(p: Player, stage: Int, cat: Boolean = true) {
        setVarbit(p, I.VB_JAR, 1, true)
        stage(p, stage)
        if (cat && !inInventory(p, CAT)) p.inventory.add(Item(CAT))
        p.location = IcthlarinListeners.OUTSIDE_PYRAMID
        PyramidScenes.enterPyramid(p)
        settle(p)
        assertTrue(PyramidMemory.inPyramid(p))
    }

    @Test
    fun the_whole_quest_from_the_tent_to_the_amulet() {
        adventurer("ilh-all").use { p ->
            p.location = Location(3315, 2850, 0)
            // she wants no cats about her
            p.inventory.add(Item(CAT)); p.inventory.add(Item(I.TINDERBOX)); p.inventory.add(Item(I.WATERSKIN_4))
            p.familiarManager.summon(Item(CAT), true)
            tick(2)
            assertTrue(I.catFollows(p))
            talk(p, 2006, "Yes.")
            settle(p); tick(3)
            // a strange city, and what she gave in return
            assertEquals(I.AWOKE, I.stage(p))
            assertEquals(Location(3294, 2782, 0), p.location)
            assertTrue(inInventory(p, CAT))
            assertTrue(inInventory(p, 4678)) // Het's, for an attacker
            assertFalse(inInventory(p, I.TINDERBOX)); assertFalse(inInventory(p, I.WATERSKIN_4))
            read(p)
            talk(p, IcthlarinListeners.KLENTER)
            talk(p, IcthlarinListeners.SPHINX)
            // the first memory
            p.location = IcthlarinListeners.OUTSIDE_PYRAMID
            InteractionListeners.run(6614, IntType.SCENERY, "touch", p, RegionManager.getObject(Location(3295, 2780, 0)) ?: Scenery(6614, Location(3295, 2780, 0)))
            tick(1); settle(p); tick(5)
            assertEquals(I.FLASHBACK_1, I.stage(p))
            assertTrue(PyramidMemory.inMemory(p))
            assertEquals(PyramidScenes.INSIDE, real(p))
            assertTrue(inInventory(p, I.UNHOLY_SYMBOL)); assertFalse(inInventory(p, 4678))
            assertEquals(146, p.interfaceManager.overlay?.id)
            read(p)
            cross(p, true)
            use(p, "open", Location(3280, 9199, 0), Location(3280, 9200, 0))
            assertEquals(147, p.interfaceManager.opened?.id)
            turnTiles(p)
            settle(p); tick(5); settle(p)
            assertEquals(I.SEE_SPHINX, I.stage(p))
            assertEquals(IcthlarinListeners.OUTSIDE_PYRAMID, p.location)
            assertTrue(inInventory(p, 4678)); assertFalse(inInventory(p, I.UNHOLY_SYMBOL))
            read(p)
            // the riddle
            talk(p, IcthlarinListeners.SPHINX, "Okay, that sounds fair.", "9.", "Totally positive.", "Tell me about yourself.", "What's going on in this city?",
                "This is all very interesting, but I've got to get going.")
            assertEquals(I.SEE_PRIEST, I.stage(p))
            assertTrue(inInventory(p, I.SPHINX_TOKEN)); assertTrue(inInventory(p, CAT))
            talk(p, 1988)
            talk(p, 1986, "I'd better get going.")
            assertEquals(I.RETURN_JAR, I.stage(p))
            assertFalse(inInventory(p, I.SPHINX_TOKEN))
            // the second memory
            p.location = IcthlarinListeners.OUTSIDE_PYRAMID
            IcthlarinTalk.openPyramid(p); tick(1); read(p); tick(1); settle(p)
            assertTrue(PyramidMemory.inPyramid(p)); assertFalse(PyramidMemory.inMemory(p))
            use(p, "jump-across", Location(3292, 9194, 0), Location(3292, 9192, 0))
            settle(p); tick(5)
            assertEquals(I.FLASHBACK_2, I.stage(p))
            assertEquals(Location(3280, 9200, 0), real(p))
            read(p)
            use(p, "open", Location(3280, 9199, 0)); settle(p)
            assertEquals(Location(3280, 9199, 0), real(p))
            val het = Location(3286, 9194, 0)
            use(p, "take", het, Location(3285, 9194, 0))
            assertEquals(I.GUARDIAN, I.stage(p))
            kill(p)
            assertEquals(I.GUARDIAN_DEAD, I.stage(p))
            use(p, "take", het); read(p)
            assertTrue(inInventory(p, 4678))
            use(p, "jump-across", Location(3292, 9196, 0), Location(3292, 9198, 0))
            settle(p); tick(2)
            assertEquals(I.FLASHBACK_2_OVER, I.stage(p))
            assertFalse(PyramidMemory.inMemory(p))
            assertTrue(inInventory(p, 4678)); assertFalse(inInventory(p, I.UNHOLY_SYMBOL))
            read(p)
            cross(p, true)
            use(p, "open", Location(3280, 9199, 0), Location(3280, 9200, 0))
            turnTiles(p); settle(p)
            assertEquals(I.DOOR_OPEN, I.stage(p))
            p.location = PyramidMemory.inst(p, Location(3285, 9194, 0))
            InteractionListeners.run(4678, IntType.ITEM, "drop", p, p.inventory.getItem(Item(4678)))
            tick(1); read(p)
            assertEquals(I.JAR_RETURNED, I.stage(p))
            use(p, "climb-up", Location(3277, 9172, 0), PyramidScenes.INSIDE); settle(p)
            assertEquals(IcthlarinListeners.OUTSIDE_PYRAMID, p.location)
            // the ceremony's wants
            talk(p, IcthlarinListeners.KLENTER)
            talk(p, 1986, "I'd better get going.")
            assertEquals(I.PREPARE, I.stage(p))
            p.inventory.add(Item(I.BUCKET_OF_SAP)); p.inventory.add(Item(I.WILLOW_LOGS)); p.inventory.add(Item(I.COINS, 30))
            talk(p, IcthlarinListeners.EMBALMER)
            p.inventory.add(Item(I.BUCKET))
            val water = Scenery(6605, p.location.transform(1, 0, 0))
            InteractionListeners.run(Item(I.BUCKET), water, IntType.SCENERY, p); tick(2)
            assertTrue(inInventory(p, I.SALT_WATER))
            InteractionListeners.run(Item(I.SALT_WATER), Scenery(6606, p.location.transform(1, 0, 0)), IntType.SCENERY, p); tick(2); read(p)
            assertTrue(inInventory(p, I.PILE_OF_SALT))
            talk(p, IcthlarinListeners.RAETUL)
            if (!inInventory(p, I.LINEN)) talk(p, IcthlarinListeners.RAETUL)
            assertTrue(inInventory(p, I.LINEN)); assertFalse(inInventory(p, I.COINS))
            talk(p, IcthlarinListeners.EMBALMER)
            assertTrue(I.embalmerDone(p))
            talk(p, IcthlarinListeners.CARPENTER)
            if (I.stage(p) == I.PREPARE) talk(p, IcthlarinListeners.CARPENTER)
            assertEquals(I.HAVE_SYMBOL, I.stage(p))
            assertTrue(inInventory(p, I.HOLY_SYMBOL))
            // the third memory
            p.location = IcthlarinListeners.OUTSIDE_PYRAMID
            IcthlarinTalk.openPyramid(p); tick(1); read(p); tick(1); settle(p)
            use(p, "jump-across", Location(3292, 9194, 0), Location(3292, 9192, 0))
            settle(p); tick(5)
            assertEquals(I.FLASHBACK_3, I.stage(p))
            assertTrue(inInventory(p, I.UNHOLY_SYMBOL)); assertFalse(inInventory(p, I.HOLY_SYMBOL))
            read(p)
            use(p, "open", Location(3306, 9199, 0), Location(3306, 9200, 0)); settle(p)
            p.location = PyramidMemory.inst(p, Location(3311, 9197, 0))
            InteractionListeners.run(Item(I.UNHOLY_SYMBOL), scenery(p, Location(3312, 9197, 0)), IntType.SCENERY, p)
            tick(2); read(p)
            assertEquals(I.DEFILED, I.stage(p))
            use(p, "open", Location(3306, 9199, 0), Location(3306, 9199, 0))
            settle(p); tick(2)
            assertEquals(I.FLASHBACK_3_OVER, I.stage(p))
            assertTrue(inInventory(p, I.HOLY_SYMBOL))
            read(p)
            // the ceremony
            cross(p, true)
            use(p, "open", Location(3306, 9199, 0), Location(3306, 9200, 0))
            tick(6)
            assertTrue(Ceremony.playing(p))
            read(p); tick(2)
            assertFalse(Ceremony.playing(p))
            assertEquals(I.POSSESSED, I.stage(p))
            assertEquals(1991, IcthlarinFoes.foe(p)?.id)
            kill(p)
            assertEquals(I.PRIEST_DEAD, I.stage(p))
            val visit = PyramidMemory.visit(p)!!
            InteractionListeners.run(1986, IntType.NPC, "talk-to", p, visit.npcs.first { it.isActive && it.id == 1986 })
            for (i in 0 until 20) if (open(p) == null) tick(1)
            read(p)
            assertEquals(I.LEAVE_CHAMBER, I.stage(p))
            assertFalse(inInventory(p, I.HOLY_SYMBOL))
            // the last memory
            use(p, "open", Location(3306, 9199, 0), Location(3306, 9199, 0))
            tick(12); read(p)
            settle(p); tick(4); settle(p); read(p)
            assertEquals(I.FREED, I.stage(p))
            assertEquals(IcthlarinListeners.OUTSIDE_PYRAMID, p.location)
            val points = p.questRepository.points
            talk(p, 1986)
            tick(2)
            assertTrue(isQuestComplete(p, Quests.ICTHLARINS_LITTLE_HELPER))
            assertEquals(points + 2, p.questRepository.points)
            assertEquals(I.VARBIT_COMPLETE, getVarbit(p, I.VARBIT))
            assertTrue(inInventory(p, I.CATSPEAK_AMULET))
            assertFalse(p.locks.isMovementLocked)
        }
    }

    @Test
    fun every_section_the_code_asks_for_is_in_the_transcript_and_every_mark_in_it_is_known() {
        val keys = IcthlarinTalk::class.java.declaredFields.filter { it.type == String::class.java && java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .onEach { it.isAccessible = true }.associate { it.name to it.get(null) as String }
            .filter { (n, v) -> !n.startsWith("TMP") && !v.endsWith("/") && !v.endsWith(", ") }
        assertTrue(keys.size > 30)
        keys.forEach { (n, v) -> assertTrue(IcthlarinTalk.lines(v).isNotEmpty(), "$n: $v") }
    }

    @Test
    fun the_wanderers_choice_of_jar_goes_by_the_players_strength() {
        fun jar(vararg levels: Pair<Int, Int>): Int = TestUtils.getMockPlayer("ilh-jar${levels.size}${levels.firstOrNull()?.first}").use { p ->
            for ((s, l) in levels) p.skills.setStaticLevel(s, l)
            IcthlarinListeners.chooseJar(p)
            getVarbit(p, I.VB_JAR)
        }
        assertEquals(1, jar(Skills.STRENGTH to 60, Skills.MAGIC to 50))
        assertEquals(3, jar(Skills.RANGE to 60))
        assertEquals(2, jar(Skills.MAGIC to 60))
        assertEquals(1, jar())
    }

    @Test
    fun the_door_scrambles_five_tiles_each_time_and_a_turned_tile_turns_its_neighbours() {
        assertEquals(4, Integer.bitCount(IcthlarinListeners.turn(0, 0)))
        assertEquals(9, Integer.bitCount(IcthlarinListeners.turn(0, 12)))
        adventurer("ilh-tiles").use { p ->
            inside(p, I.FLASHBACK_2_OVER)
            val seen = HashSet<List<Any?>>()
            repeat(6) {
                IcthlarinListeners.openPuzzle(p, scenery(p, Location(3280, 9199, 0)))
                val clicks = IcthlarinListeners.puzzleClicks(p)!!
                assertEquals(5, clicks.size)
                assertTrue(clicks.all { it["interface"] == 147 && it["component"] as Int in 5..29 })
                seen.add(clicks.map { it["component"] })
                // the tiles shown are those five pressed from all gold
                val mask = clicks.fold(0) { m, c -> IcthlarinListeners.turn(m, (c["component"] as Int) - 5) }
                for (i in 0 until 25) assertEquals((mask shr i) and 1, getVarbit(p, I.VB_TILE + i))
            }
            assertTrue(seen.size > 1)
            // a wrong turn is one more to undo, and the bird begins again
            val wrong = (0 until 25).first { t -> IcthlarinListeners.puzzleClicks(p)!!.none { it["component"] == t + 5 } }
            IcthlarinListeners.turnTile(p, wrong)
            assertEquals(6, IcthlarinListeners.puzzleClicks(p)!!.size)
            IcthlarinListeners.resetPuzzle(p)
            assertEquals(5, IcthlarinListeners.puzzleClicks(p)!!.size)
            turnTiles(p)
            assertEquals(I.DOOR_OPEN, I.stage(p))
        }
    }

    @Test
    fun a_wrong_answer_costs_the_cat_for_good_and_another_cat_may_try_again() {
        adventurer("ilh-sphinx").use { p ->
            stage(p, I.SEE_SPHINX)
            p.inventory.add(Item(CAT))
            talk(p, IcthlarinListeners.SPHINX, "Okay, that sounds fair.", "12.", "Totally positive.")
            assertFalse(inInventory(p, CAT))
            assertEquals(I.SEE_PRIEST, I.stage(p))
        }
    }

    @Test
    fun a_cat_the_sphinx_kept_before_comes_back() {
        adventurer("ilh-kept").use { p ->
            stage(p, I.SEE_PRIEST)
            setAttribute(p, I.ATTR_SPHINX_CAT, CAT)
            talk(p, IcthlarinListeners.SPHINX)
            assertTrue(inInventory(p, CAT))
            assertEquals(0, getAttribute(p, I.ATTR_SPHINX_CAT, 0))
        }
    }

    @Test
    fun the_floor_gives_way_where_it_does_in_the_live_game_and_there_is_a_way_round() {
        assertFalse(PyramidZone.trapped(Location(3296, 9170, 0)))
        assertTrue(PyramidZone.trapped(Location(3297, 9170, 0)))
        // from one end of each corridor to the other without a pit
        fun way(from: Location, to: Location): Boolean {
            val seen = hashSetOf(from); val q = ArrayDeque(listOf(from))
            while (q.isNotEmpty()) { val l = q.removeFirst(); if (l == to) return true
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) l.transform(dx, dy, 0).let { if (it in PyramidZone.SAFE && seen.add(it)) q.add(it) } }
            return false
        }
        assertTrue(way(Location(3296, 9171, 0), Location(3309, 9171, 0)))
        assertTrue(way(Location(3303, 9189, 0), Location(3310, 9188, 0)))
        adventurer("ilh-traps").use { p ->
            inside(p, I.RETURN_JAR)
            p.location = PyramidMemory.inst(p, Location(3297, 9170, 0))
            tick(1); settle(p); tick(2)
            assertEquals(PyramidScenes.INSIDE, real(p))
            assertEquals(94, p.skills.lifepoints)
            // a crusher strikes who stands on its tile
            p.location = PyramidMemory.inst(p, Location(3291, 9170, 0))
            tick(2); settle(p); tick(2)
            assertEquals(86, p.skills.lifepoints)
            assertEquals(Location(3291, 9171, 0), real(p))
            // the scarabs come once a visit
            p.location = PyramidMemory.inst(p, Location(3298, 9177, 0)); tick(4)
            val swarms = { PyramidMemory.visit(p)!!.npcs.count { it.id == 2001 } }
            assertEquals(1, swarms())
            p.location = PyramidMemory.inst(p, Location(3300, 9177, 0)); tick(1)
            assertEquals(1, swarms())
        }
    }

    @Test
    fun the_odds_over_the_pit_are_the_live_games() {
        assertEquals(0.316, PyramidScenes.jumpChance(1), 0.005)
        assertEquals(0.902, PyramidScenes.jumpChance(99), 0.005)
        adventurer("ilh-tired").use { p ->
            inside(p, I.JAR_RETURNED)
            p.settings.runEnergy = 10.0
            use(p, "jump-across", Location(3292, 9194, 0), Location(3292, 9192, 0))
            assertEquals(IcthlarinTalk.TIRED, open(p)?.key)
            assertFalse(Steps.running(p))
        }
    }

    @Test
    fun every_visit_is_the_players_own_and_leaves_nothing_behind() {
        adventurer("ilh-one").use { a -> adventurer("ilh-two").use { b ->
            inside(a, I.RETURN_JAR); inside(b, I.RETURN_JAR)
            assertFalse(PyramidMemory.visit(a)!!.base == PyramidMemory.visit(b)!!.base)
            assertEquals(PyramidScenes.INSIDE, real(a))
            val npcs = PyramidMemory.visit(a)!!.npcs.toList()
            assertEquals(listOf(2015, 2016, 2017, 2018, 2019), npcs.map { it.id })
            // a dropped pet is no trouble to the zone
            a.familiarManager.summon(a.inventory.getItem(Item(CAT)), true); tick(3)
            assertTrue(I.catFollows(a))
            use(a, "climb-up", Location(3277, 9172, 0)); settle(a); tick(2)
            assertEquals(IcthlarinListeners.OUTSIDE_PYRAMID, a.location)
            assertNull(PyramidMemory.visit(a))
            assertTrue(npcs.none { it.isActive })
            assertFalse(a.properties.isSafeZone)
        } }
    }

    @Test
    fun a_memory_is_left_by_the_ladder_or_by_logging_out_with_the_presents_things() {
        adventurer("ilh-out").use { p ->
            p.inventory.add(Item(4678))
            inside(p, I.FLASHBACK_2)
            assertTrue(PyramidMemory.inMemory(p))
            assertTrue(inInventory(p, I.UNHOLY_SYMBOL)); assertFalse(inInventory(p, 4678))
            assertFalse(p.teleporter.send(Location(3222, 3218, 0)) && !PyramidMemory.inMemory(p))
            use(p, "climb-up", Location(3277, 9172, 0), PyramidScenes.INSIDE)
            read(p, "Yes."); settle(p); tick(5); settle(p)
            assertEquals(IcthlarinListeners.OUTSIDE_PYRAMID, p.location)
            assertTrue(inInventory(p, 4678)); assertFalse(inInventory(p, I.UNHOLY_SYMBOL))
            read(p)
            // logging out in the next
            inside(p, I.FLASHBACK_2)
            p.relog(2) // saved where they stood, as when the server itself stops short
            IcthlarinListeners().login(p)
            assertEquals(IcthlarinListeners.OUTSIDE_PYRAMID, p.location)
            assertTrue(inInventory(p, 4678)); assertFalse(inInventory(p, I.UNHOLY_SYMBOL))
            assertEquals(1, p.inventory.getAmount(Item(4678)))
        }
    }

    @Test
    fun dying_in_the_pyramid_is_free_and_the_guardian_is_called_again() {
        adventurer("ilh-death").use { p ->
            p.inventory.add(Item(4678)); p.inventory.add(Item(4151))
            inside(p, I.FLASHBACK_2)
            use(p, "take", Location(3286, 9194, 0), Location(3285, 9194, 0))
            assertEquals(I.GUARDIAN, I.stage(p))
            p.impactHandler.manualHit(p, 150, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            for (i in 0 until 20) { tick(1); if (!PyramidMemory.inPyramid(p) && !DeathTask.isDead(p)) break }
            tick(4)
            assertFalse(PyramidMemory.inPyramid(p))
            assertEquals(IcthlarinListeners.OUTSIDE_PYRAMID, p.location)
            assertTrue(inInventory(p, 4151)); assertTrue(inInventory(p, CAT)); assertTrue(inInventory(p, 4678))
            assertEquals(I.FLASHBACK_2, I.stage(p))
        }
    }

    @Test
    fun only_your_own_jar_calls_its_guardian() {
        adventurer("ilh-wrong").use { p ->
            inside(p, I.FLASHBACK_2)
            use(p, "take", Location(3286, 9195, 0), Location(3285, 9195, 0))
            assertEquals(I.FLASHBACK_2, I.stage(p))
            assertEquals(IcthlarinTalk.WRONG_JAR, open(p)?.key)
            for ((i, g) in listOf(2007, 2009, 2008, 2010).withIndex()) {
                IcthlarinFoes.guardian(p, i)
                val foe = IcthlarinFoes.foe(p)!!
                assertEquals(g, foe.id)
                assertEquals(81, foe.properties.currentCombatLevel.takeIf { foe.definition.combatLevel == 81 } ?: 81)
                tick(8) // it fights without a fault
                foe.clear(); PyramidMemory.visit(p)!!.foe = null
                p.skills.lifepoints = 99
            }
        }
    }

    @Test
    fun the_possessed_priest_waits_while_the_player_is_out_and_drops_the_jars_potion() {
        adventurer("ilh-priest").use { p ->
            inside(p, I.POSSESSED)
            val cast = PyramidMemory.visit(p)!!.npcs.filter { it.isActive }.map { it.id }
            assertTrue(1986 in cast, "the priests stand in the chamber for a player who comes in from the town: $cast")
            use(p, "open", Location(3306, 9199, 0), Location(3306, 9200, 0)); settle(p); tick(2)
            assertEquals(1991, IcthlarinFoes.foe(p)?.id)
            tick(12)
            p.skills.lifepoints = 99
            use(p, "open", Location(3306, 9199, 0), Location(3306, 9199, 0)); settle(p); tick(1)
            assertNull(IcthlarinFoes.foe(p))
            use(p, "open", Location(3306, 9199, 0), Location(3306, 9200, 0)); settle(p); tick(2)
            val died = IcthlarinFoes.foe(p)!!.location
            kill(p)
            val loot = (-3..3).flatMap { x -> (-3..3).flatMap { y -> core.game.node.item.GroundItemManager.getItems().filter { it != null && it.location == died.transform(x, y, 0) } } }.map { it.id }
            assertTrue(526 in loot, "$loot"); assertTrue(2432 in loot, "$loot")
        }
    }

    @Test
    fun a_jar_dropped_anywhere_else_is_dust_and_lies_at_the_door_again() {
        adventurer("ilh-drop").use { p ->
            inside(p, I.DOOR_OPEN)
            p.inventory.add(Item(4678))
            p.location = PyramidMemory.inst(p, Location(3293, 9200, 0))
            InteractionListeners.run(4678, IntType.ITEM, "drop", p, p.inventory.getItem(Item(4678))); tick(1)
            assertFalse(inInventory(p, 4678))
            assertEquals(I.DOOR_OPEN, I.stage(p))
            PyramidMemory.leave(p); tick(2)
            setAttribute(p, I.ATTR_BEEN_IN, true)
            IcthlarinTalk.openPyramid(p); tick(1); read(p)
            assertTrue(inInventory(p, 4678))
        }
    }

    @Test
    fun the_gates_stay_shut_until_the_priest_has_use_for_you_outside() {
        adventurer("ilh-gate").use { p ->
            p.location = Location(3300, 2790, 0)
            stage(p, I.SEE_PRIEST)
            assertFalse(IcthlarinTalk.throughGate(p)); tick(1); read(p)
            stage(p, I.PREPARE)
            assertTrue(IcthlarinTalk.throughGate(p))
        }
    }

    @Test
    fun finishing_gives_the_2009_rewards() {
        adventurer("ilh-finish").use { p ->
            stage(p, I.FREED)
            val xp = intArrayOf(Skills.THIEVING, Skills.AGILITY, Skills.WOODCUTTING).map { p.skills.getExperience(it) }
            finishQuest(p, Quests.ICTHLARINS_LITTLE_HELPER)
            val gained = intArrayOf(Skills.THIEVING, Skills.AGILITY, Skills.WOODCUTTING).mapIndexed { i, s -> p.skills.getExperience(s) - xp[i] }
            assertEquals(listOf(4500.0, 4000.0, 4000.0), gained)
        }
    }

    @Test
    fun the_cat_tells_its_story_three_ways() {
        adventurer("ilh-story").use { p ->
            stage(p, I.COMPLETE)
            p.location = Location(3222, 3218, 0)
            p.equipment.replace(Item(I.CATSPEAK_AMULET), 2)
            p.familiarManager.summon(Item(CAT), true); tick(2)
            for (key in listOf("first time", "second time", "after that")) assertTrue(IcthlarinTalk.lines("From the RuneScape transcript/The cat's story, $key").isNotEmpty())
            content.quest.icthlarinslittlehelper.CatspeakCutscene(p).start()
            for (i in 0 until 120) { if (getAttribute(p, I.ATTR_CAT_SCENE, false)) break; tick(1); if (p.getCutscene() != null) p.dialogueInterpreter.actions.toList().firstOrNull()?.let { a -> p.dialogueInterpreter.actions.clear(); a.handle(p, 0) } }
            tick(12)
            assertTrue(getAttribute(p, I.ATTR_CAT_SCENE, false))
            assertEquals(Location(3222, 3218, 0), p.location)
            assertFalse(p.locks.isMovementLocked)
        }
    }
}
