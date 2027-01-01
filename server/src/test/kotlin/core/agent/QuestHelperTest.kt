package core.agent

import TestUtils
import core.ServerConstants
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

import platform.agent.QuestHelper
import platform.agent.ToolError
class QuestHelperTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun withDraft(player: String, guide: String, body: () -> Unit) {
        val draft = File(ServerConstants.DATA_PATH, "academy/quest-helper/drafts/$player/ernest-the-chicken.json")
        draft.parentFile.mkdirs()
        draft.writeText(guide)
        try { body() } finally { draft.delete() }
    }

    /** A stage no step names (restarted, or a passing stage in the code) gets the step below it, flagged; it is never left with no step. */
    @Test fun aStageNoStepNamesGetsTheStepBelowIt() {
        TestUtils.getMockPlayer("qhgap").use { p ->
            val steps = listOf(mapOf("id" to "a", "when" to mapOf("stage" to 10L)), mapOf("id" to "b", "when" to mapOf("stage" to 30L)))
            assertEquals(1, QuestHelper.current(p, steps, 30).first)
            assertEquals(0, QuestHelper.current(p, steps, 20).first)
            assertEquals(-1, QuestHelper.current(p, steps, 5).first)
        }
    }

    /** A step can wait on a saved attribute the quest's code keeps. */
    @Test fun aStepCanReadASavedAttribute() {
        TestUtils.getMockPlayer("qhattr").use { p ->
            withDraft("qhattr", """{"steps": [{"id": "first", "text": "A", "when": {"attribute": {"academy:done": false}}}, {"id": "second", "text": "B", "when": {"attribute": {"academy:done": true}}}]}""") {
                assertEquals("first", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
                p.setAttribute("academy:done", true)
                assertEquals("second", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
            }
        }
    }

    /** A step can wait on what lies or stands near: the burnt bones on the ground, the fire they burn in. */
    @Test fun aStepCanReadAnItemOrAnObjectNear() {
        TestUtils.getMockPlayer("qhnear").use { p ->
            fun near(c: Map<String, Any>) = QuestHelper.holds(p, mapOf("near" to c), 0)
            val item = mapOf<String, Any>("item" to 3127L); val fire = mapOf<String, Any>("loc" to "loc/fire", "radius" to 2L)
            assertEquals(listOf(false, false), listOf(near(item), near(fire)))
            core.game.node.item.GroundItemManager.create(Item(3127), p.location, p)
            core.api.addScenery(2732, p.location.transform(1, 0, 0), 0, 10)
            assertEquals(listOf(true, true), listOf(near(item), near(fire)))
        }
    }

    /** null reads an attribute that is not set, apart from one set to 0. */
    @Test fun aNullAttributeIsOneNotSet() {
        TestUtils.getMockPlayer("qhunset").use { p ->
            withDraft("qhunset", """{"steps": [{"id": "ask", "text": "A", "when": {"attribute": {"academy:clue": null}}}, {"id": "zero", "text": "B", "when": {"attribute": {"academy:clue": 0}}}]}""") {
                assertEquals("ask", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
                p.setAttribute("academy:clue", 0)
                assertEquals("zero", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
            }
        }
    }

    /** The Draugen's hiding place, once the talisman chose it, is the hunt step's target. */
    @Test fun theDraugenHidingPlaceIsTheTarget() {
        TestUtils.getMockPlayer("qhdraugen").use { p ->
            withDraft("qhdraugen", """{"steps": [{"id": "hunt", "text": "A", "puzzle": "fremtrials-draugen", "action": {"option": "Locate", "item": "Hunters' talisman"}}]}""") {
                assertEquals(null, (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["target"])
                p.setAttribute("fremtrials:draugen-loc", "2625,3608")
                val t = (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["target"] as Map<*, *>
                assertEquals(listOf(2625, 3608, 0), listOf(t["x"], t["y"], t["z"]))
            }
        }
    }

    /** A live-npc step's target is where the NPC by that name near the written tile stands now. */
    @Test fun aLiveNpcStepTargetsWhereTheNpcStands() {
        TestUtils.getMockPlayer("qhlive").use { p ->
            p.location = core.game.world.map.Location.create(3200, 3200, 0)
            val man = core.game.node.entity.npc.NPC(1, core.game.world.map.Location.create(3204, 3203, 0)).also { it.isWalks = false; it.init() }
            try {
                withDraft("qhlive", """{"steps": [{"id": "talk", "text": "A", "puzzle": "live-npc", "target": {"name": "${man.name}", "x": 3200, "y": 3200, "z": 0}, "action": {"option": "Talk-to"}}]}""") {
                    val t = (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["target"] as Map<*, *>
                    assertEquals(listOf(3204, 3203, true), listOf(t["x"], t["y"], t["exact"]))
                }
            } finally { man.clear() }
        }
    }

    /** A live-npc that is not by the written tile is looked for at the target's `also` tiles. */
    @Test fun aLiveNpcIsLookedForAtItsOtherPlaces() {
        TestUtils.getMockPlayer("qhlive2").use { p ->
            p.location = core.game.world.map.Location.create(3200, 3200, 0)
            val man = core.game.node.entity.npc.NPC(1, core.game.world.map.Location.create(3254, 3253, 0)).also { it.isWalks = false; it.init() }
            try {
                withDraft("qhlive2", """{"steps": [{"id": "talk", "text": "A", "puzzle": "live-npc", "target": {"name": "${man.name}", "x": 3150, "y": 3150, "z": 0, "also": [[3250, 3250, 0]]}, "action": {"option": "Talk-to"}}]}""") {
                    val t = (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["target"] as Map<*, *>
                    assertEquals(listOf(3254, 3253, true), listOf(t["x"], t["y"], t["exact"]))
                }
            } finally { man.clear() }
        }
    }

    /** A step can wait on the Lumbridge Swamp rope, which the game keeps in global data. */
    @Test fun aStepCanReadTheSwampRope() {
        TestUtils.getMockPlayer("qhrope").use { p ->
            withDraft("qhrope", """{"steps": [{"id": "tie", "text": "A", "when": {"swamp_rope": false}}, {"id": "down", "text": "B", "when": {"swamp_rope": true}}]}""") {
                assertEquals("tie", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
                p.savedData.globalData.setLumbridgeRope(true)
                assertEquals("down", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
            }
        }
    }

    /** A step can wait on a pet or familiar following the player. */
    @Test fun aStepCanReadAFollower() {
        TestUtils.getMockPlayer("qhfollower").use { p ->
            withDraft("qhfollower", """{"steps": [{"id": "pickup", "text": "A", "when": {"follower": true}}, {"id": "dive", "text": "B"}]}""") {
                assertEquals("dive", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
                p.familiarManager.summon(core.game.node.item.Item(content.skill.summoning.Pets.CAT.grownItemId), true, false)
                assertEquals("pickup", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
            }
        }
    }

    /** A step can wait on the weight the player carries (whole kilograms, rounded up). */
    @Test fun aStepCanReadTheWeightCarried() {
        TestUtils.getMockPlayer("qhweight").use { p ->
            withDraft("qhweight", """{"steps": [{"id": "bank", "text": "A", "when": {"weight": [28, 1000]}}, {"id": "dive", "text": "B"}]}""") {
                p.inventory.clear(); p.equipment.clear(); p.settings.updateWeight()
                assertEquals("dive", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
                repeat(4) { p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.RUNE_PLATEBODY_1127)) } // about 9 kg each
                p.settings.updateWeight()
                assertEquals("bank", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
            }
        }
    }

    /** Items a puzzle move names are reported like the step's own, so a runner fetches the banked ones. */
    @Test fun aMovesItemsAreReportedWithWhereTheyAre() {
        TestUtils.getMockPlayer("qhmoveitems").use { p ->
            withDraft("qhmoveitems", """{"steps": [{"id": "crate", "text": "C", "puzzle": "scab-crate"}]}""") {
                val scab = content.quest.scabaras.DealingWithScabaras
                p.inventory.add(core.game.node.item.Item(scab.EMPTY_CRATE))
                p.bank.add(core.game.node.item.Item(scab.bronze(p).first, scab.bronzeCount(p)))
                val items = (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["items"] as List<*>
                assertEquals(listOf("bank", "missing"), items.map { (it as Map<*, *>)["status"] }) // the bronze banked, no dung anywhere
            }
        }
    }

    /** A step's text can name the player's own saved answer (Demon Slayer's shuffled incantation). */
    @Test fun aStepNamesTheSavedAnswer() {
        TestUtils.getMockPlayer("qhfill").use { p ->
            withDraft("qhfill", """{"steps": [{"id": "say", "text": "Say {attr:academy:words}", "dialogue": ["{attr:academy:words}"]}]}""") {
                p.setAttribute("academy:words", "Aber Gabindo Purchai")
                val step = QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>
                assertEquals("Say Aber Gabindo Purchai", step["text"])
                assertEquals(listOf("Aber Gabindo Purchai"), step["dialogue"])
            }
        }
    }

    /** A step can wait on a Dragon Slayer flag the quest keeps in QuestData (the Karamja secret wall memorized). */
    @Test fun aStepCanReadADragonSlayerFlag() {
        TestUtils.getMockPlayer("qhds").use { p ->
            // the name as a guide's parsed JSON gives it: a fresh string, not the interned literal QuestData compares against
            val name = StringBuilder("memorized").toString()
            val steps = listOf(mapOf("id" to "open", "when" to mapOf("dragonslayer" to mapOf(name to false))), mapOf("id" to "through"))
            assertEquals(0, QuestHelper.current(p, steps, 40).first)
            p.savedData.questData.setDragonSlayerAttribute("memorized", true)
            assertEquals(1, QuestHelper.current(p, steps, 40).first)
            // the magic door's four things are flags too: the bowl in the door reads true
            p.savedData.questData.dragonSlayerItems[1] = true
            assertEquals(0, QuestHelper.current(p, listOf(mapOf("id" to "door", "when" to mapOf("dragonslayer" to mapOf("bowl" to true)))), 20).first)
        }
    }

    /** A guide's quest-point requirement is reported with what the player has, so a run can be set up to meet it. */
    @Test fun reportsTheQuestPointRequirement() {
        TestUtils.getMockPlayer("qhqp").use { p ->
            withDraft("qhqp", """{"requirements": {"questPoints": 32}, "steps": [{"id": "start", "text": "Start"}]}""") {
                val req = QuestHelper.helper(p, "Ernest the Chicken")["requirements"] as Map<*, *>
                assertEquals(mapOf("need" to 32, "have" to p.questRepository.points, "ok" to (p.questRepository.points >= 32)), req["questPoints"])
            }
        }
    }

    /** The Barcrawl miniquest and unknown names are reported as required quests instead of failing the helper. */
    @Test fun requiredMiniquestsAreReported() {
        TestUtils.getMockPlayer("qhbar").use { p ->
            assertEquals(mapOf("quest" to "Alfred Grimhand's Barcrawl", "state" to "not started"), QuestHelper.requiredQuest(p, "Alfred Grimhand's Barcrawl"))
            assertEquals("unknown", QuestHelper.requiredQuest(p, "No such quest")["state"])
        }
    }

    /** Each required item says whether it is carried, in the bank, or still to be collected. */
    @Test fun requiredItemsSayCarriedBankOrMissing() {
        TestUtils.getMockPlayer("qhstatus").use { p ->
            withDraft("qhstatus", """{"requirements": {"items": [{"item": "Rubber tube", "id": 276}, {"item": "Key", "id": 275}, {"item": "Pressure gauge", "id": 271}]}, "steps": [{"id": "start", "text": "Start"}]}""") {
                p.inventory.add(Item(276))
                p.bank.add(Item(275))
                val items = (QuestHelper.helper(p, "Ernest the Chicken")["requirements"] as Map<*, *>)["items"] as List<*>
                assertEquals(listOf("carried", "bank", "missing"), items.map { (it as Map<*, *>)["status"] })
            }
        }
    }

    /** The Dig Site's own guide: both cups of tea count, a note of it does not, and it is named once. */
    @Test fun eitherCupOfTeaIsCarried() {
        val page = File("../wiki/pages/The Dig Site/Quick guide.wikitext").readText()
        val items = Regex("\\{\\s*\"item\": \"Cup of tea\",\\s*\"id\": 1978,.*?\\]\\s*\\}", RegexOption.DOT_MATCHES_ALL).findAll(page).map { it.value }.toList()
        assertEquals(2, items.size)
        for ((n, item) in items.withIndex()) for ((id, status) in listOf(712 to "carried", 1978 to "carried", 1979 to "missing"))
            TestUtils.getMockPlayer("qhtea$n-$id").use { p ->
                withDraft("qhtea$n-$id", """{"requirements": {"items": [$item]}, "steps": [{"id": "start", "text": "Start"}]}""") {
                    p.inventory.add(Item(id))
                    val it = ((QuestHelper.helper(p, "Ernest the Chicken")["requirements"] as Map<*, *>)["items"] as List<*>).single() as Map<*, *>
                    assertEquals(status, it["status"], "$id")
                    assertEquals(listOf("Nettle tea"), it["or"])
                }
            }
    }

    /** A required item is listed only while a step at or past the player's stage still uses it. */
    @Test fun requiredItemsDropOnceNoLaterStepUsesThem() {
        val steps = listOf(mapOf("id" to "a", "when" to mapOf("stage" to 10L), "items" to listOf(mapOf("item" to "Bucket", "id" to 1925L))),
            mapOf("id" to "b", "when" to mapOf("stage" to 30L), "items" to listOf(mapOf("item" to "Rope", "id" to 954L))))
        assertEquals(10, QuestHelper.neededUntil(mapOf("item" to "Bucket", "id" to 1925L), steps))
        assertEquals(30, QuestHelper.neededUntil(mapOf("item" to "Rope", "id" to 954L), steps))
        assertEquals(Int.MAX_VALUE, QuestHelper.neededUntil(mapOf("item" to "Coins", "id" to 995L), steps))
        assertEquals(5, QuestHelper.neededUntil(mapOf("item" to "Rope", "id" to 954L, "until" to 5L), steps))
    }

    /** Food marked as such counts whatever food the player carries. */
    @Test fun anyFoodCountsForFood() {
        TestUtils.getMockPlayer("qhfood").use { p ->
            withDraft("qhfood", """{"requirements": {"items": [{"item": "Lobster", "id": 379, "count": 2, "food": true}]}, "steps": [{"id": "s", "text": "S"}]}""") {
                p.inventory.add(Item(373, 2))  // swordfish
                val it = ((QuestHelper.helper(p, "Ernest the Chicken")["requirements"] as Map<*, *>)["items"] as List<*>).single() as Map<*, *>
                assertEquals(listOf("Food (Lobster or better)", "carried"), listOf(it["item"], it["status"]))
            }
        }
    }

    /** An item to be worn that is carried unworn says so, rather than reading as missing. */
    @Test fun aWornItemInThePackIsUnworn() {
        TestUtils.getMockPlayer("qhunworn").use { p ->
            withDraft("qhunworn", """{"requirements": {"items": [{"item": "Catspeak amulet", "id": 4677, "worn": true}]}, "steps": [{"id": "s", "text": "S"}]}""") {
                fun status() = (((QuestHelper.helper(p, "Ernest the Chicken")["requirements"] as Map<*, *>)["items"] as List<*>).single() as Map<*, *>)["status"]
                p.bank.add(Item(4677))
                assertEquals("bank", status())
                p.bank.clear(); p.inventory.add(Item(4677))
                assertEquals("unworn", status())
                p.inventory.clear(); p.equipment.replace(Item(4677), core.game.container.impl.EquipmentContainer.SLOT_AMULET)
                assertEquals("carried", status())
            }
        }
    }

    /** "noted": false counts only the unnoted item: noted essence doesn't satisfy Drezel. */
    @Test fun notedFalseIgnoresNotes() {
        TestUtils.getMockPlayer("qhnoted").use { p ->
            withDraft("qhnoted", """{"requirements": {"items": [{"item": "Rune essence", "id": 1436, "count": 5, "noted": false}]}, "steps": [{"id": "s", "text": "S"}]}""") {
                p.inventory.add(Item(1437, 5))  // noted rune essence
                val it = ((QuestHelper.helper(p, "Ernest the Chicken")["requirements"] as Map<*, *>)["items"] as List<*>).single() as Map<*, *>
                assertEquals(listOf(0, "missing"), listOf(it["have"], it["status"]))
            }
        }
    }

    /** A player who already holds a step's items is told so, and where, so an agent does not fetch them again. */
    @Test fun saysWhichItemsThePlayerHoldsAndWhere() {
        TestUtils.getMockPlayer("qhheld").use { p ->
            // Given a guide whose step needs a rubber tube and a key, and a player with the tube in the backpack and the key banked
            val draft = File(ServerConstants.DATA_PATH, "academy/quest-helper/drafts/qhheld/ernest-the-chicken.json")
            draft.parentFile.mkdirs()
            draft.writeText("""{"steps": [{"id": "give", "text": "Give the parts to Oddenstein", "items": ["Rubber tube", "Key", "Pressure gauge"]}]}""")
            try {
                p.inventory.add(Item(276))  // Rubber tube
                p.bank.add(Item(275))  // Key
                // When the helper is asked
                val h = QuestHelper.helper(p, "Ernest the Chicken")
                // Then the held items say where they are, and the one not held is missing
                assertEquals(listOf("Rubber tube: 1 in your inventory or worn", "Key: 1 in your bank"), h["held"])
                assertEquals(listOf("Rubber tube", "Key", "Pressure gauge").size, (h["step"] as Map<*, *>)["items"].let { (it as List<*>).size })
                assertEquals(true, (h["missing"] as List<*>).any { it.toString().startsWith("Key") } && (h["missing"] as List<*>).any { it.toString().startsWith("Pressure gauge") })
            } finally {
                draft.delete()
            }
        }
    }

    private fun withGuide(player: String, slug: String, guide: String, body: () -> Unit) {
        val draft = File(ServerConstants.DATA_PATH, "academy/quest-helper/drafts/$player/$slug.json")
        draft.parentFile.mkdirs()
        draft.writeText(guide)
        try { body() } finally { draft.delete() }
    }

    /** A guide the quest list lacks (a miniquest) is served by its name, from its attributes, and is done when its `complete` holds. */
    @Test fun aGuideOutsideTheQuestListIsServed() {
        TestUtils.getMockPlayer("qhmini").use { p ->
            withGuide("qhmini", "the-hunt-for-surok", """{"quest": "miniquest/the-hunt-for-surok", "name": "The Hunt for Surok", "complete": {"attribute": {"academy:surok": 2}},
                "steps": [{"id": "start", "text": "A", "when": {"attribute": {"academy:surok": 0}}}, {"id": "chase", "text": "B", "when": {"attribute": {"academy:surok": 1}}}]}""") {
                val first = QuestHelper.helper(p, "The Hunt for Surok")
                assertEquals(listOf("The Hunt for Surok", "in progress", "start"), listOf(first["quest"], first["state"], (first["step"] as Map<*, *>)["id"]))
                p.setAttribute("academy:surok", 1)
                assertEquals("chase", (QuestHelper.helper(p, "The Hunt for Surok")["step"] as Map<*, *>)["id"])
                assertEquals("chase", (QuestHelper.step(p, QuestHelper.named("The Hunt for Surok")).second["step"] as Map<*, *>)["id"])
                p.setAttribute("academy:surok", 2)
                assertEquals("done", QuestHelper.helper(p, "The Hunt for Surok")["state"])
            }
            assertEquals("no quest \"No such thing\"", org.junit.jupiter.api.Assertions.assertThrows(ToolError::class.java) { QuestHelper.helper(p, "No such thing") }.message)
        }
    }

    /** An activity's completions are its counter's value now, so a runner counts one each time it rises. */
    @Test fun anActivityReportsItsCompletions() {
        TestUtils.getMockPlayer("qhact").use { p ->
            withGuide("qhact", "token-round", """{"quest": "activity/token-round", "name": "Token round", "activity": "minigame", "counter": {"item": "Fist of guthix token", "id": 12852},
                "steps": [{"id": "join", "text": "Join"}]}""") {
                assertEquals(0, QuestHelper.helper(p, "Token round")["completions"])
                p.bank.add(Item(12852, 3))
                val h = QuestHelper.helper(p, "Token round")
                assertEquals(listOf(3, "in progress", "join"), listOf(h["completions"], h["state"], (h["step"] as Map<*, *>)["id"]))
            }
        }
    }

    /** A step's expect, fight and judgement reach the caller as written, for a script to check and act on. */
    @Test fun aStepCarriesItsExpectedResultAndFight() {
        TestUtils.getMockPlayer("qhexpect").use { p ->
            withDraft("qhexpect", """{"steps": [{"id": "kill", "text": "Kill it", "expect": {"stage": 20}, "judgement": "a timed dodge",
                "fight": {"npc": "Delrith", "id": 879, "appears": "the cutscene", "ends": "death", "requires": {"weapon": "Silverlight"}}}]}""") {
                val step = QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>
                assertEquals(mapOf("stage" to 20L), step["expect"])
                assertEquals(listOf("Delrith", "death", "a timed dodge"), listOf((step["fight"] as Map<*, *>)["npc"], (step["fight"] as Map<*, *>)["ends"], step["judgement"]))
            }
        }
    }

    /** The value for an input box ("Enter amount:") reaches the caller with the step, and with a leg. */
    @Test fun aStepCarriesTheValueForAnInputBox() {
        TestUtils.getMockPlayer("qhinput").use { p ->
            withDraft("qhinput", """{"steps": [{"id": "gamble", "text": "Offer a stake", "action": {"option": "Talk-to"}, "target": {"name": "Harold", "x": 2906, "y": 3540}, "input": 500,
                "route": [{"text": "Bet", "input": "twelve"}]}]}""") {
                val step = QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>
                assertEquals(500L, step["input"])
                assertEquals("twelve", (step["next"] as Map<*, *>)["input"])
            }
        }
    }

    /** `unarmed` holds while nothing worn or carried is something Entrana refuses. */
    @Test fun aConditionCanSayThePlayerIsUnarmed() {
        TestUtils.getMockPlayer("qhunarmed").use { p ->
            assertEquals(true, QuestHelper.holds(p, mapOf("unarmed" to true), 0))
            p.inventory.add(core.game.node.item.Item(1277)) // a bronze sword
            assertEquals(false, QuestHelper.holds(p, mapOf("unarmed" to true), 0))
            assertEquals(true, QuestHelper.holds(p, mapOf("not" to mapOf("unarmed" to true)), 0))
        }
    }

    /** `level` reads a skill's current level, and Prayer's points left: Rum Deal's blessing wants 47 points, not the stat. */
    @Test fun aConditionCanReadPrayerPointsLeft() {
        TestUtils.getMockPlayer("qhlevel").use { p ->
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.PRAYER, 99)
            p.skills.setPrayerPoints(10.0)
            assertEquals(false, QuestHelper.holds(p, mapOf("level" to mapOf("Prayer" to listOf(47, 99))), 0))
            p.skills.setPrayerPoints(99.0)
            assertEquals(true, QuestHelper.holds(p, mapOf("level" to mapOf("Prayer" to listOf(47, 99))), 0))
        }
    }

    /** An expected result can be a diary task done or a dialogue open, beside the forms a step's `when` already had. */
    @Test fun aConditionCanReadADiaryTaskAndAnOpenDialogue() {
        TestUtils.getMockPlayer("qhdiary").use { p ->
            val task = mapOf("diary" to listOf("Lumbridge", 0L, 0L))
            assertEquals(false, QuestHelper.holds(p, task, 0))
            p.achievementDiaryManager.setCompleted(core.game.node.entity.player.link.diary.DiaryType.LUMBRIDGE, 0, 0)
            assertEquals(true, QuestHelper.holds(p, task, 0))
            assertEquals(false, QuestHelper.holds(p, mapOf("diary" to listOf("Lumbridge", 0L)), 0))
            assertEquals(false, QuestHelper.holds(p, mapOf("dialogue" to true), 0))
            p.interfaceManager.openChatbox(241)
            assertEquals(true, QuestHelper.holds(p, mapOf("dialogue" to true), 0))
        }
    }

    /** `loc` reads the object shown at a tile: Watchtower's branch is a Ropeswing once anyone has tied a rope to it. */
    @Test fun aConditionCanReadTheObjectAtATile() {
        TestUtils.getMockPlayer("qhloc").use { p ->
            val at = core.game.world.map.Location.create(2499, 3087, 0)
            val branch = core.game.world.map.RegionManager.getObject(at)!!
            val tied = mapOf("loc" to mapOf("id" to 2325L, "x" to 2499L, "y" to 3087L, "z" to 0L))
            try {
                core.game.node.scenery.SceneryBuilder.replace(branch, branch.transform(2326))
                assertEquals(false, QuestHelper.holds(p, tied, 0))
                core.game.node.scenery.SceneryBuilder.replace(core.game.world.map.RegionManager.getObject(at), branch.transform(2325))
                assertEquals(true, QuestHelper.holds(p, tied, 0))
            } finally { core.game.node.scenery.SceneryBuilder.replace(core.game.world.map.RegionManager.getObject(at), branch) }
        }
    }

    /** The wiki's guides (wiki/pages/<Name>/Quick guide.wikitext) parse, every condition (a step's when and expect, a leg's done,
     *  a fight's end, a guide's complete) uses only keys holds() reads, and holds() evaluates each without choking on its shape. */
    @Test fun shippedGuidesUseOnlyKnownConditions() {
        val known = setOf("stage", "attribute", "varp", "varbit", "varpbit", "has", "lacks", "worn", "area", "near", "any", "not", "dragonslayer", "swamp_rope", "weight", "follower", "dialogue", "diary", "unarmed", "level", "loc")
        fun keys(c: Any?, where: String) {
            when (c) {
                is Map<*, *> -> c.forEach { (k, v) ->
                    assertEquals(true, k in known, "$where: unknown condition \"$k\"")
                    if (k == "not") keys(v, where)
                    if (k == "near") assertEquals(1, (setOf("npc", "loc", "item") intersect (v as Map<*, *>).keys).size, "$where: \"near\" reads an npc, a loc or an item, and a radius; a tile is an \"area\"")
                    if (k == "any") (v as List<*>).forEach { keys(it, where) }
                }
                null -> {}
                else -> throw AssertionError("$where: condition is not an object")
            }
        }
        val pages = File(ServerConstants.DATA_PATH).absoluteFile.parentFile.parentFile.resolve("wiki/pages")
        val files = pages.listFiles().orEmpty().map { it.resolve("Quick guide.wikitext") }.filter { it.isFile }
        assertEquals(true, files.isNotEmpty())
        TestUtils.getMockPlayer("qhshipped").use { p ->
            @Suppress("UNCHECKED_CAST")
            fun check(c: Any?, where: String) {
                keys(c, where)
                try { QuestHelper.holds(p, c as Map<String, Any?>?, 0) } catch (e: Exception) { throw AssertionError("$where: holds() cannot read ${c}: $e") }
            }
            for (f in files) {
                val json = f.readText().substringAfter("<questhelper>").substringBefore("</questhelper>")
                val g = org.json.simple.parser.JSONParser().parse(json) as Map<*, *>
                check(g["complete"], "${f.parentFile.name} complete")
                for (s in g["steps"] as List<*>) {
                    s as Map<*, *>
                    val where = "${f.parentFile.name} ${s["id"]}"
                    check(s["when"], where)
                    check(s["expect"], "$where expect")
                    ((s["fight"] as? Map<*, *>)?.get("ends") as? Map<*, *>)?.let { check(it, "$where fight") }
                    (s["route"] as? List<*>).orEmpty().forEach { check((it as Map<*, *>)["done"], "$where route") }
                }
            }
        }
    }

    /** Recipe for Disaster's own guide, as [player]'s draft: its parts are read from the page the wiki serves. */
    private fun withRecipeForDisaster(player: String, body: () -> Unit) {
        val draft = File(ServerConstants.DATA_PATH, "academy/quest-helper/drafts/$player/recipe-for-disaster.json")
        draft.parentFile.mkdirs()
        draft.writeText(File("../wiki/pages/Recipe for Disaster/Quick guide.wikitext").readText().substringAfter("<questhelper>").substringBefore("</questhelper>"))
        try { body() } finally { draft.delete() }
    }
    private fun stage(p: core.game.node.entity.player.Player, q: content.data.Quests, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), stage)
    private fun rfdRows(p: core.game.node.entity.player.Player) = (QuestHelper.list(p, parts = true)["quests"] as List<*>).map { it as Map<*, *> }.filter { it["of"] == "Recipe for Disaster" }
    private fun names(h: Map<String, Any?>, key: String) = ((h["requirements"] as Map<*, *>)[key] as List<*>).map { (it as Map<*, *>)["item"] ?: it["quest"] }

    /** A quest whose guide is in parts is listed part by part, each with its own state, for the client; the tool's list keeps the quest. */
    @Test fun aQuestInPartsIsListedPartByPart() {
        TestUtils.getMockPlayer("qhparts").use { p ->
            withRecipeForDisaster("qhparts") {
                fun states() = rfdRows(p).map { it["state"] }
                assertEquals("RFD: Another Cook's Quest", rfdRows(p).first()["quest"])
                assertEquals((1..10).toList(), rfdRows(p).map { it["n"] })
                assertEquals(List(10) { "not started" }, states())
                assertEquals(false, (QuestHelper.list(p, parts = true)["quests"] as List<*>).any { (it as Map<*, *>)["quest"] == "Recipe for Disaster" })
                assertEquals(true, (QuestHelper.list(p)["quests"] as List<*>).any { (it as Map<*, *>)["quest"] == "Recipe for Disaster" })
                stage(p, content.data.Quests.RECIPE_FOR_DISASTER, 10)
                assertEquals(listOf("in progress") + List(9) { "not started" }, states())
                stage(p, content.data.Quests.RECIPE_FOR_DISASTER, 30)
                p.setAttribute("rfd:dwarf", 100); p.setAttribute("rfd:goblins", 3)
                assertEquals(listOf("done", "done", "in progress") + List(7) { "not started" }, states())
                stage(p, content.data.Quests.RECIPE_FOR_DISASTER, 40)
                assertEquals(List(9) { "done" } + "in progress", states())
            }
        }
    }

    /** A part answers with its own steps and requirements, whatever else of the quest is under way; the quest's name still answers for all of it. */
    @Test fun aPartHasItsOwnStepsAndRequirements() {
        TestUtils.getMockPlayer("qhpart").use { p ->
            withRecipeForDisaster("qhpart") {
                fun step(h: Map<String, Any?>) = (h["step"] as? Map<*, *>)?.get("id")
                val shut = QuestHelper.helper(p, "RFD: Goblin generals")
                assertEquals(null, step(shut))
                assertEquals(true, "opens once" in shut["note"].toString())
                stage(p, content.data.Quests.RECIPE_FOR_DISASTER, 30)
                p.setAttribute("rfd:dwarf", 1)
                assertEquals("dwarf-secret", step(QuestHelper.helper(p, "RFD: Mountain Dwarf")))
                var g = QuestHelper.helper(p, "rfd: goblin generals")
                assertEquals(listOf("RFD: Goblin generals", "Recipe for Disaster", "not started", "goblins-inspect"), listOf(g["quest"], g["of"], g["state"], step(g)))
                assertEquals(1, (g["step"] as Map<*, *>)["n"])
                assertEquals(listOf("RFD: Another Cook's Quest", "Goblin Diplomacy"), names(g, "quests"))
                assertEquals("done", (((g["requirements"] as Map<*, *>)["quests"] as List<*>).first() as Map<*, *>)["state"])
                assertEquals(listOf("Charcoal", "Orange slices", "Blue dye", "Fishing bait", "Gnome spice", "Bread", "Bucket of water"), names(g, "items"))
                // the charcoal is handed over, and the dye is spent once the slices are dyed
                p.setAttribute("rfd:goblins", 3); p.setAttribute("rfd:goblins-recipe", true)
                p.inventory.add(Item(7514))
                g = QuestHelper.helper(p, "RFD: Goblin generals")
                assertEquals(listOf("Fishing bait", "Gnome spice", "Bread", "Bucket of water"), names(g, "items"))
                assertEquals("in progress", g["state"])
                assertEquals(true, (g["remaining"] as List<*>).none { "Obli" in it.toString() })
                assertEquals("Recipe for Disaster", QuestHelper.helper(p, "Recipe for Disaster")["quest"])
                p.setAttribute("rfd:goblins", 100)
                assertEquals(listOf("done", null), QuestHelper.helper(p, "RFD: Goblin generals").let { listOf(it["state"], step(it)) })
                // Legends' Quest only has to be started
                val legends = { ((QuestHelper.helper(p, "RFD: Sir Amik Varze")["requirements"] as Map<*, *>)["quests"] as List<*>).last() as Map<*, *> }
                assertEquals(listOf("started", false), listOf(legends()["need"], legends()["ok"]))
                stage(p, content.data.Quests.LEGENDS_QUEST, 1)
                assertEquals(true, legends()["ok"])
            }
        }
    }

    /** What each guest's part says it needs is what the game asks for: one with just those levels is let in, and one short of any of it is not. */
    @Test fun aGuestsPartNamesTheSkillsAndQuestsTheGameAsksFor() {
        withRecipeForDisaster("qhguests") {
            for (guest in content.quest.recipefordisaster.Guest.values()) TestUtils.getMockPlayer("qhguests").use { p ->
                val name = QuestHelper.guide("recipe-for-disaster#${guest.key}", "qhguests")!!["name"].toString()
                fun refused() = content.quest.recipefordisaster.InspectGuestDialogue.missingRequirement(p, guest) != null
                fun level(skill: Int, level: Int) { p.skills.setStaticLevel(skill, level); p.skills.setLevel(skill, level) }
                for (s in core.game.node.entity.skill.Skills.SKILL_NAME.indices) level(s, 99)
                for (q in core.game.node.entity.player.link.quest.QuestRepository.getQuests().values) p.questRepository.setStageNonmonotonic(q, 100)
                p.questRepository.incrementPoints(300)
                val req = QuestHelper.helper(p, name)["requirements"] as Map<*, *>
                for (s in req["skills"] as List<*>) { s as Map<*, *>
                    val skill = core.game.node.entity.skill.Skills.SKILL_NAME.indexOfFirst { it.equals(s["skill"].toString(), true) }
                    level(skill, (s["level"] as Number).toInt() - 1)
                    assertEquals(true, refused(), "$name: one short of $s")
                    level(skill, (s["level"] as Number).toInt())
                    assertEquals(false, refused(), "$name: $s")
                }
                for (r in (req["quests"] as List<*>).map { it as Map<*, *> }.filter { !it["quest"].toString().startsWith("RFD: ") }) {
                    val q = QuestHelper.quest(r["quest"].toString())
                    stage(p, q, 0)
                    assertEquals(true, refused(), "$name: without $q")
                    stage(p, q, if (r["need"] == "started") 1 else 100)
                    assertEquals(false, refused(), "$name: with $q")
                }
            }
        }
    }

    /** An item the quest picks for this player and keeps as an id is named in the step's items. */
    @Test fun aStepNamesAnItemKeptAsAnId() {
        TestUtils.getMockPlayer("qhitem").use { p ->
            withDraft("qhitem", """{"steps": [{"id": "give", "text": "Give it", "items": [{"item": "{attr:academy:wanted}"}]}]}""") {
                p.setAttribute("academy:wanted", 1965)
                val items = (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["items"] as List<Map<*, *>>
                assertEquals("Cabbage", items.single()["item"])
                p.inventory.add(Item(1965))
                assertEquals(true, ((QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["items"] as List<Map<*, *>>).single()["ok"])
            }
        }
    }

    /** A step's tile in a map the player stands in a copy of (a per-player instance: Death to the Dorgeshuun's store
     *  rooms) is served as the copy's tile, and an area in it holds there; outside a copy the tiles are the map's own. */
    @Test fun aTargetInACopiedMapIsServedAsTheCopysTile() {
        val copy = core.game.world.map.build.DynamicRegion.copy(12850, core.game.world.map.Location.create(64 shl 6, 3 shl 6, 0))
        TestUtils.getMockPlayer("qhcopy").use { p ->
            withDraft("qhcopy", """{"steps": [{"id": "in", "text": "A", "when": {"area": [3200, 3200, 3230, 3230, 0]}, "target": {"name": "Cook", "x": 3209, "y": 3215, "z": 0}, "repeat": 150},
                {"id": "out", "text": "B", "target": {"name": "Cook", "x": 3209, "y": 3215, "z": 0}}]}""") {
                p.location = core.game.world.map.Location.create(3100, 3100, 0)
                assertEquals("out", (QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>)["id"])
                p.location = copy.baseLocation.transform(3210 - 3200, 3210 - 3200, 0)
                val step = QuestHelper.helper(p, "Ernest the Chicken")["step"] as Map<*, *>
                assertEquals("in", step["id"])
                assertEquals(150L, step["repeat"])  // a step's own repeat budget reaches the runner
                val t = step["target"] as Map<*, *>
                assertEquals(listOf(copy.baseLocation.x + 9, copy.baseLocation.y + 15), listOf(t["x"], t["y"]))
            }
        }
    }

    /** Eagles' Peak's feather caves are served as clicks alone: walking at the locked stone door first only spent time. */
    @Test fun eaglesPeaksServedClicksReplaceTheStepsOwnAction() {
        TestUtils.getMockPlayer("qhep").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.EAGLES_PEAK), 15)
            val draft = File(ServerConstants.DATA_PATH, "academy/quest-helper/drafts/qhep/eagles-peak.json")
            draft.parentFile.mkdirs()
            draft.writeText("""{"steps": [{"id": "feathers", "text": "F", "puzzle": "eagles-peak", "target": {"name": "Stone door", "x": 2003, "y": 4948, "z": 3}, "action": {"use": "Bronze feather"}}]}""")
            try {
                val step = QuestHelper.helper(p, "Eagles' Peak")["step"] as Map<*, *>
                assertEquals(true, (step["clicks"] as List<*>).isNotEmpty())
                assertEquals(listOf(null, null), listOf(step["action"], step["target"]))
            } finally { draft.delete() }
        }
    }

    /** A step on the player's own pet targets it by its present name and tile (RFD's cat becomes a hellcat). */
    @Test fun anOwnPetStepTargetsThePetAsItIsNow() {
        TestUtils.getMockPlayer("qhpet").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.RECIPE_FOR_DISASTER), 30)
            p.familiarManager.summon(core.game.node.item.Item(content.skill.summoning.Pets.HELLCAT.grownItemId), true, false)
            val draft = File(ServerConstants.DATA_PATH, "academy/quest-helper/drafts/qhpet/recipe-for-disaster.json")
            draft.parentFile.mkdirs()
            draft.writeText("""{"steps": [{"id": "spices", "text": "S", "puzzle": "own-pet", "target": {"name": "Cat", "x": 3080, "y": 9885, "z": 0}, "action": {"option": "Interact-with"}}]}""")
            try {
                val f = p.familiarManager.familiar
                val t = (QuestHelper.helper(p, "Recipe for Disaster")["step"] as Map<*, *>)["target"] as Map<*, *>
                assertEquals(listOf(f.name, f.location.x, f.location.y), listOf(t["name"], t["x"], t["y"]))
            } finally { draft.delete() }
        }
    }
}
