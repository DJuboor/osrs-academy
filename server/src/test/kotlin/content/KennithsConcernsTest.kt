package content

import TestUtils
import content.data.Quests
import content.quest.kennith.*
import content.quest.slugmenace.SlugMenaceListeners
import core.api.getVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.update.UpdateSequence
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Kennith's Concerns: its varbit follows the stages, rubium burns when carried off, the train, and Ezekial's trade. */
class KennithsConcernsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(KennithsConcerns())
            KennithsConcernsListeners().defineListeners()
            SlugMenaceListeners().defineListeners() // the shrine's ladder and wall, which ask this quest first
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.KENNITHS_CONCERNS), stage)

    @Test
    fun the_first_cavern_is_served_door_wall_by_the_watchers_turns_then_the_lever() {
        TestUtils.getMockPlayer("ken-cavern").use { p ->
            stage(p, KennithsConcerns.IN_MINES)
            KennithMine.enter(p)
            p.location = p.properties.teleportLocation
            val inst = KennithMine.instance(p)!!
            fun move() = KennithMine.cavernMove(p)!!
            fun at(x: Int, y: Int, z: Int = 0) = KennithMine.at(inst, Location.create(x, y, z))
            try {
                // the entry chamber: through the wooden door
                assertEquals(mapOf("option" to "Open"), move()["action"])
                assertEquals(at(2637, 4892).x, (move()["target"] as Map<*, *>)["x"])
                // at the weak wall with every villager down: prospect it
                p.location = at(2644, 4919)
                inst.guards.forEach { it.down = true }
                assertEquals(mapOf("option" to "Prospect"), move()["action"])
                KennithMine.prospectWall(p, core.api.getScenery(KennithMine.at(inst, KennithMine.WEAK_WALL))!!)
                // the north-east watcher up and looking south at the wall: no swing at it
                val ne = inst.guards.single { it.watch == KennithMine.WATCHES[3] }
                ne.down = false; ne.post = 0; ne.wait = 20
                assertTrue(move()["action"] != mapOf("option" to "Mine"), "${move()}")
                // looking north for a while: mine it
                ne.post = 1; ne.wait = 20
                assertEquals(mapOf("option" to "Mine"), move()["action"])
                // a whole north turn from its start (7 ticks) leaves room for a swing
                ne.post = 1; ne.wait = 7
                assertEquals(mapOf("option" to "Mine"), move()["action"])
                // through the hole, in the tunnel: the lever
                p.location = at(2681, 4900)
                assertEquals(mapOf("option" to "Use"), move()["action"])
            } finally { KennithMine.close(p) }
        }
    }

    @Test
    fun following_the_cavern_move_from_the_door_reaches_the_weak_wall_unseen() {
        // the move's own answers played out, the watchers turning: from where the wooden door lets you in to the wall
        TestUtils.getMockPlayer("ken-cross").use { p ->
            UpdateSequence.renderablePlayers.add(p) // twice on the list: he moves twice a tick. At a person's pace the watchers catch him once on the way
            stage(p, KennithsConcerns.IN_MINES)
            KennithMine.enter(p)
            p.location = p.properties.teleportLocation
            val inst = KennithMine.instance(p)!!
            fun at(x: Int, y: Int) = KennithMine.at(inst, Location.create(x, y, 0))
            p.location = at(2629, 4923); p.properties.teleportLocation = null
            p.walkingQueue.isRunning = true
            val start = p.location
            var caught = 0; var reached = false; val log = StringBuilder()
            try {
                var last = p.location
                fun tick(): Boolean { // a tick; true when the villagers threw the player out
                    last = p.location
                    TestUtils.advanceTicks(1, false)
                    if (KennithMine.source(inst, p.location).y >= 4905) return false
                    caught++
                    log.append(" CAUGHT at ${KennithMine.source(inst, last).let { "${it.x},${it.y}" }} watchers ${inst.guards.filter { it.watch.room == KennithMine.Room.CAVERN_ONE }.joinToString(" ") { g -> "${g.watch.npcId}:${g.watch.posts[g.post].face}" }}")
                    p.location = start; p.properties.teleportLocation = null
                    return true
                }
                for (step in 0 until 300) {
                    val m = KennithMine.cavernMove(p) ?: break
                    val action = m["action"] as Map<*, *>
                    val t = m["target"] as Map<*, *>
                    val to = Location.create(t["x"] as Int, t["y"] as Int, 0)
                    if (log.length < 3000) log.append(" ${KennithMine.source(inst, p.location).let { "${it.x},${it.y}" }}:${action.keys.first()}")
                    when {
                        action["option"] == "Prospect" || action["option"] == "Mine" -> { reached = true; break }
                        action["option"] == "Crouch" -> { KennithMine.crouch(p, core.api.getScenery(to) ?: core.game.node.scenery.Scenery(0, to)); tick() }
                        action["travel"] == true -> {
                            val path = core.game.world.map.path.Pathfinder.find(p, to, false, core.game.world.map.path.Pathfinder.SMART)
                            p.walkingQueue.reset(); path.points.forEach { p.walkingQueue.addPath(it.x, it.y) }
                            for (k in 0 until 12) { if (tick() || p.location == to) break }
                        }
                        else -> tick()
                    }
                    if (caught > 5) break
                }
                assertTrue(reached, "never reached the wall (caught $caught times):$log")
                assertEquals(0, caught, "caught on the way:$log")
            } finally { KennithMine.close(p) }
        }
    }

    @Test
    fun the_quest_starts_at_its_first_varbit_value_and_opens_the_shrine_wall() {
        TestUtils.getMockPlayer("kc-start").use { p ->
            p.skills.setStaticLevel(Skills.MINING, 46)
            p.skills.setLevel(Skills.MINING, 46)
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_SLUG_MENACE), 100) // Kennith's other requirement
            p.questRepository.syncPoints() // and its quest point, which the requirement counts
            startQuest(p, Quests.KENNITHS_CONCERNS)
            assertEquals(KennithsConcerns.STARTED, KennithsConcerns.stage(p))
            assertEquals(KennithsConcerns.STARTED, getVarbit(p, KennithsConcerns.VARBIT))
            assertEquals(1, getVarbit(p, KennithsConcerns.VB_WALL_OPENING))
        }
    }

    @Test
    fun every_stage_is_its_own_varbit_value_and_complete_is_100() {
        TestUtils.getMockPlayer("kc-stages").use { p ->
            val stages = intArrayOf(
                KennithsConcerns.SPOKEN_GUARD, KennithsConcerns.TOLD_KENNITH, KennithsConcerns.GOT_NOTE, KennithsConcerns.SPOKEN_KENT,
                KennithsConcerns.LURE_ONE, KennithsConcerns.AT_KENNITH, KennithsConcerns.LURE_TWO, KennithsConcerns.TO_EZEKIAL,
                KennithsConcerns.MEET_EZEKIAL, KennithsConcerns.IN_MINES, KennithsConcerns.LEVER_PULLED, KennithsConcerns.CAVERN_TWO,
                KennithsConcerns.CAVERN_THREE, KennithsConcerns.FIND_KENNITH, KennithsConcerns.FIND_TRAIN
            )
            for (s in stages) {
                stage(p, s)
                p.questRepository.getQuest(Quests.KENNITHS_CONCERNS).updateVarps(p)
                assertEquals(s, getVarbit(p, KennithsConcerns.VARBIT))
            }
            stage(p, KennithsConcerns.COMPLETE)
            p.questRepository.getQuest(Quests.KENNITHS_CONCERNS).updateVarps(p)
            assertEquals(KennithsConcerns.VARBIT_COMPLETE, getVarbit(p, KennithsConcerns.VARBIT))
        }
    }

    @Test
    fun rubium_carried_out_of_a_cavern_combusts_during_the_quest_only() {
        TestUtils.getMockPlayer("kc-rubium").use { p ->
            stage(p, KennithsConcerns.LEVER_PULLED)
            p.inventory.add(Item(KennithsConcerns.RUBIUM, 3))
            KennithMine.combust(p)
            assertEquals(0, p.inventory.getAmount(KennithsConcerns.RUBIUM))
            stage(p, KennithsConcerns.COMPLETE)
            p.inventory.add(Item(KennithsConcerns.RUBIUM, 2))
            KennithMine.combust(p)
            assertEquals(2, p.inventory.getAmount(KennithsConcerns.RUBIUM))
        }
    }

    @Test
    fun the_toy_train_is_picked_up_once_while_looking_for_it() {
        TestUtils.getMockPlayer("kc-train").use { p ->
            stage(p, KennithsConcerns.FIND_TRAIN)
            val spot = Scenery(29812, Location(2704, 3292, 0))
            p.location = Location(2703, 3292, 0) // beside the spot: the option walks to it first
            InteractionListeners.run(29812, IntType.SCENERY, "pick-up", p, spot)
            TestUtils.advanceTicks(3, false)
            InteractionListeners.run(29812, IntType.SCENERY, "pick-up", p, spot)
            TestUtils.advanceTicks(3, false)
            assertEquals(1, p.inventory.getAmount(KennithsConcerns.TRAIN))
        }
    }

    @Test
    fun ezekial_buys_rubium_at_ten_coins_once_the_quest_is_done() {
        TestUtils.getMockPlayer("kc-sell").use { p ->
            stage(p, KennithsConcerns.COMPLETE)
            p.inventory.add(Item(KennithsConcerns.RUBIUM, 4))
            p.location = Location(2731, 3292, 0)
            InteractionListeners.run(Item(KennithsConcerns.RUBIUM), NPC(EZEKIAL_SHOP, Location(2732, 3292, 0)), IntType.NPC, p)
            TestUtils.advanceTicks(3, false) // the walk to Ezekial
            assertEquals(0, p.inventory.getAmount(KennithsConcerns.RUBIUM))
            assertEquals(40, p.inventory.getAmount(Items.COINS_995))
            assertTrue(KennithsConcerns.complete(p))
        }
    }

    @Test
    fun the_helpers_lure_walks_to_each_villager_then_into_the_church_and_out() {
        TestUtils.getMockPlayer("kc-lure").use { p ->
            p.location = Location.create(2714, 3300, 0)
            WitchavenLure.begin(p, NPC(7168, Location.create(2714, 3309, 0)))
            val first = WitchavenLure.move(p)!!
            assertEquals(mapOf("travel" to true), first["action"])
            // each villager in turn, until all four follow
            for (i in 0 until 6) {
                val t = WitchavenLure.move(p)!!["target"] as Map<*, *>
                if (t["x"] == 2728) break
                p.location = Location.create(t["x"] as Int, t["y"] as Int, 0)
                TestUtils.advanceTicks(1, false)
            }
            assertEquals(listOf(2728, 3284), (WitchavenLure.move(p)!!["target"] as Map<*, *>).let { listOf(it["x"], it["y"]) }) // into the church
            p.location = Location.create(2728, 3284, 0)
            TestUtils.advanceTicks(1, false)
            assertEquals(mapOf("wait" to true), WitchavenLure.move(p)!!["action"]) // for the followers still outside
            // the church's doors stop the followers' walk: stuck outside, they come in after the player
            TestUtils.advanceTicks(40, false)
            assertEquals(listOf(2728, 3276), (WitchavenLure.move(p)!!["target"] as Map<*, *>).let { listOf(it["x"], it["y"]) }) // and out
            p.location = Location.create(2728, 3276, 0)
            TestUtils.advanceTicks(2, false)
            assertTrue(WitchavenLure.allTrapped(p))
            assertEquals(null, WitchavenLure.move(p)) // the step's own talk to Kimberly
        }
    }

    @Test
    fun kimberly_sent_to_kenniths_house_from_hers_is_there_after_the_walk() {
        TestUtils.getMockPlayer("kc-kimberly").use { p ->
            p.location = Location.create(2714, 3309, 0) // in her house, its door between her and the street
            WitchavenLure.begin(p, NPC(7168, Location.create(2714, 3309, 0)))
            WitchavenLure.walkKimberly(p, WitchavenLure.KIMBERLY_AT_KENNITH)
            TestUtils.advanceTicks(WitchavenLure.KIMBERLY_WALK_TICKS + 3, false)
            p.location = Location.create(2711, 3282, 0)
            assertTrue(WitchavenLure.kimberlyAtKennith(p))
        }
    }

    @Test
    fun at_kenniths_with_no_lure_going_on_kimberly_is_put_there_by_a_talk() {
        TestUtils.getMockPlayer("kc-nosession").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.KENNITHS_CONCERNS), content.quest.kennith.KennithsConcerns.AT_KENNITH)
            p.location = Location.create(2711, 3282, 0)
            assertFalse(WitchavenLure.kimberlyAtKennith(p)) // a save from before a restart: no lure, no Kimberly here
            WitchavenLure.ensureAtKennith(p) // what talking to her at home, or to Kennith, now does
            assertTrue(WitchavenLure.kimberlyAtKennith(p))
        }
    }

    @Test
    fun kimberly_walked_to_kenniths_and_then_to_ezekials_is_there_each_time() {
        // on the dev world she was gone from both spots after her walk (the step found no one to talk to)
        TestUtils.getMockPlayer("kc-walks").use { p ->
            val quest = p.questRepository.getQuest(Quests.KENNITHS_CONCERNS)
            p.location = Location.create(2715, 3309, 0)                    // at her house, the first lure done
            val home = NPC(content.quest.kennith.KIMBERLY_HOME, Location.create(2714, 3309, 0)).also { it.init() }
            WitchavenLure.begin(p, home)
            p.questRepository.setStageNonmonotonic(quest, KennithsConcerns.AT_KENNITH)
            WitchavenLure.walkKimberly(p, WitchavenLure.KIMBERLY_AT_KENNITH)
            TestUtils.advanceTicks(10, false)
            p.location = Location.create(2711, 3282, 0)                    // the player follows her there
            TestUtils.advanceTicks(WitchavenLure.KIMBERLY_WALK_TICKS + 10, false)
            assertTrue(WitchavenLure.kimberlyAtKennith(p), "not at Kennith's")
            p.questRepository.setStageNonmonotonic(quest, KennithsConcerns.TO_EZEKIAL)
            WitchavenLure.walkKimberly(p, WitchavenLure.KIMBERLY_AT_EZEKIAL)
            TestUtils.advanceTicks(10, false)
            p.location = Location.create(2731, 3292, 0)
            TestUtils.advanceTicks(WitchavenLure.KIMBERLY_WALK_TICKS + 10, false)
            assertTrue(WitchavenLure.kimberlyAtEzekial(p), "not at Ezekial's")
            home.clear()
        }
    }

    @Test
    fun at_ezekials_with_no_lure_going_on_kimberly_is_put_there_by_a_talk() {
        TestUtils.getMockPlayer("kc-noezekial").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.KENNITHS_CONCERNS), content.quest.kennith.KennithsConcerns.TO_EZEKIAL)
            p.location = Location.create(2731, 3292, 0)
            assertFalse(WitchavenLure.kimberlyAtEzekial(p)) // she went missing: Ezekial only said to wait for her
            WitchavenLure.ensureAtEzekial(p) // what talking to him, or to her, now does
            assertTrue(WitchavenLure.kimberlyAtEzekial(p))
        }
    }

    @Test
    fun through_the_second_lure_kimberly_waits_at_kenniths_house() {
        TestUtils.getMockPlayer("kc-lure2").use { p ->
            p.location = Location.create(2714, 3300, 0)
            WitchavenLure.begin(p, NPC(7168, Location.create(2714, 3309, 0)))
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.KENNITHS_CONCERNS), content.quest.kennith.KennithsConcerns.LURE_TWO)
            TestUtils.advanceTicks(3, false)
            p.location = Location.create(2711, 3282, 0)
            assertTrue(WitchavenLure.kimberlyAtKennith(p))
        }
    }

    /** The Slug Menace's handler for a shrine loc's option, run as it is once the player has walked there. */
    private fun click(p: Player, id: Int, at: Location, option: String) {
        InteractionListeners.get(id, IntType.SCENERY.ordinal, option)!!.invoke(p, Scenery(id, at))
    }

    @Test
    fun a_guard_at_the_shrine_wall_turns_you_away_and_the_climb_out_brings_the_rockfall_once() {
        TestUtils.getMockPlayer("kc-guard").use { p ->
            stage(p, KennithsConcerns.STARTED)
            val guard = NPC(GUARD, Location(2700, 9687, 0)).also { it.init() }
            try {
                p.location = Location(2700, 9688, 0)
                click(p, SlugMenaceListeners.FALSE_WALL, Location(2701, 9688, 0), "enter")
                assertTrue(p.dialogueInterpreter.dialogue != null, "the guard's talk did not open")
                assertEquals(null, p.properties.teleportLocation, "the wall let the player into the Slug Menace's shrine")
            } finally { guard.clear() }
            p.dialogueInterpreter.close()

            stage(p, KennithsConcerns.SPOKEN_GUARD)
            p.location = Location(2696, 9683, 0)
            click(p, SlugMenaceListeners.RUIN_EXIT, Location(2696, 9682, 0), "climb-up")
            assertTrue(core.api.getAttribute(p, KennithsConcerns.ATTR_ROCKFALL, false))
            TestUtils.advanceTicks(3, false)
            assertEquals(SlugMenaceListeners.RUIN_UP, p.location)
        }
    }

    @Test
    fun before_the_quest_the_shrine_wall_is_the_slug_menaces_and_after_the_mines_the_guards_ask_again() {
        TestUtils.getMockPlayer("kc-wall").use { p ->
            p.location = Location(2700, 9688, 0)
            p.inventory.add(Item(content.quest.slugmenace.SlugMenace.COMMORB_V2))
            click(p, SlugMenaceListeners.FALSE_WALL, Location(2701, 9688, 0), "enter")
            assertEquals(SlugMenaceListeners.INTO_SHRINE, p.properties.teleportLocation) // Kennith not started: the Slug Menace's wall
            p.properties.teleportLocation = null

            stage(p, KennithsConcerns.IN_MINES)
            val guard = NPC(GUARD, Location(2700, 9689, 0)).also { it.init() }
            try {
                click(p, SlugMenaceListeners.FALSE_WALL, Location(2701, 9688, 0), "enter")
                assertTrue(p.dialogueInterpreter.dialogue != null, "the guard's 'reenter' talk did not open")
                assertEquals(null, p.properties.teleportLocation)
            } finally { guard.clear(); p.dialogueInterpreter.close() }
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("kennithsconc-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.kennith.KennithDialogue() }, "bicker" to "kimberly_asks"))
        }
    }
}
