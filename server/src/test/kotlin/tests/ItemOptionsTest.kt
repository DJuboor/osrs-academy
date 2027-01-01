package tests

import TestUtils
import content.data.EnchantedJewellery
import content.skill.slayer.Master
import content.skill.slayer.SlayerManager
import content.skill.slayer.Tasks
import content.skill.slayer.SlayerHelmetRing
import content.skill.slayer.SuperiorItems
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.game.container.impl.EquipmentContainer
import core.game.global.Skillcape
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import content.item.DragonfireShieldListener
import content.system.CollectorItems
import content.item.ItemOps
import content.item.JewelleryOptions
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.SkillcapeFunctions
import content.skill.slayer.RewardItems
import content.skill.slayer.SlayerItems
import content.skill.slayer.SlayerRewardsInterface
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * Items' options past 530's own (content.item.ItemOps): teleport jewellery's destinations, the gem's and slayer helmet's
 * Check and Get new task, and the Max cape. The cache must hold server/tools/cache Edits.kt (`just cache-edit`).
 */
class ItemOptionsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            JewelleryOptions.Listener().defineListeners()
            SlayerItems.Listener().defineListeners()
            MaxCape.Listener().defineListeners()
            SkillcapeFunctions.Listener().defineListeners()
            DragonfireShieldListener().defineListeners()
        }
        /** IF button opcodes for ops 1..8, as the client sends option n. */
        val OPCODES = intArrayOf(155, 196, 124, 199, 234, 168, 166, 64)
    }

    /** Mirrors Edits.kt's worn options for every other worn obj with an Operate handler: its options, and the one that runs Operate. */
    private val OPERATED: Map<Int, Pair<List<String>, String?>> =
        mapOf(Items.DRAGONFIRE_SHIELD_11283 to (listOf("Activate", "Inspect") to "Activate"), Items.DRAGONFIRE_SHIELD_11284 to (listOf("Inspect") to null)) +
        listOf(Items.AVAS_ATTRACTOR_10498, Items.AVAS_ACCUMULATOR_10499).associateWith { listOf("Toggle") to "Toggle" } +
        listOf(13615, 13616, 13620, 13621, 13625, 13626).associateWith { listOf("Goggles") to "Goggles" } +
        listOf(9044, 9046, 9048).associateWith { listOf("Teleport") to null } +
        mapOf(14652 to (listOf("Teleport") to "Teleport"), Items.BRACELET_OF_CLAY_11074 to (listOf("Check") to "Check"),
            Items.RING_OF_FORGING_2568 to (listOf("Check") to "Check"), 12645 to (listOf("Emote") to "Emote"), 10507 to (listOf("Emote") to "Emote"),
            12844 to (listOf("Fly") to null), 4566 to (listOf("Dance") to null), 2963 to (listOf("Cast Bloom") to null),
            13562 to (listOf("Cabbage-port") to null), 11014 to (listOf("Summon") to null),
            14572 to (listOf("Charge lyre") to "Charge lyre"), 14573 to (listOf("Charge lyre") to "Charge lyre"), 11140 to (listOf("Gem mine") to "Gem mine")) +
        listOf(14577, 14578, 14579).associateWith { listOf("Prayer-restore", "Emote") to "Emote" } +
        listOf(14654, 14655, 14656).associateWith { listOf("Recolour") to "Recolour" }

    private fun opcode(itemId: Int, base: Int, name: String) = OPCODES[(0 until 8).first { ItemOps.option(itemId, base, it) == name }]

    /** Clicks the option [name] as the client sends it: op n % 8, with n / 8 in the slot's high byte. */
    private fun click(player: core.game.node.entity.player.Player, worn: Boolean, itemId: Int, name: String, slot: Int) {
        val base = if (worn) ItemOps.WORN else ItemOps.BACKPACK
        val n = (0 until ItemOps.OPS).first { ItemOps.option(itemId, base, it) == name }
        Assertions.assertTrue(ItemOps.click(player, if (worn) player.equipment else player.inventory, base, OPCODES[n % 8], n / 8 shl 8 or slot))
    }

    @Test fun everyJewelleryOptionInTheCacheIsAPlace() {
        // Edits.kt and JewelleryOptions.PLACES must agree worn, for every charged piece; in the backpack only the ring of
        // slaying lists its places (Teleport >), the rest leave them to Rub, as OSRS's
        for ((jewellery, places) in JewelleryOptions.PLACES) for (id in JewelleryOptions.charged(jewellery)) {
            val name = "$id ${ItemDefinition.forId(id).name}"
            Assertions.assertEquals(places.toSet(), (ItemOps.options(id, ItemOps.WORN).map(ItemOps::name) - "Check" - "Get new task").toSet(), name) // the ring of slaying also gets new tasks
            val backpack = ItemOps.options(id, ItemOps.BACKPACK)
            if (jewellery == EnchantedJewellery.RING_OF_SLAYING) Assertions.assertEquals(places.map { "Teleport>$it" } + "Check" + "Get new task", backpack, name) // Get new task: added 2026-11
            else Assertions.assertEquals(emptyList<String>(), backpack, name)
        }
        Assertions.assertTrue(ItemOps.options(Items.AMULET_OF_GLORY_1704, ItemOps.WORN).isEmpty(), "an uncharged glory has none")
        Assertions.assertEquals(listOf("Wear", "Rub", "Use", "Drop"), menu(Items.GAMES_NECKLACE8_3853))
        Assertions.assertEquals(listOf("Wear", "Rub", "Teleport", "Check", "Get new task", "Use", "Drop"), menu(Items.RING_OF_SLAYING8_13281))
    }

    /** The backpack's right-click menu as the academy client lists it, less Examine: its first three, ours (a sub-menu once), Use, its last two. */
    private fun menu(id: Int): List<String> {
        val options = ItemDefinition.forId(id).options.toList()
        val ours = ItemOps.options(id, ItemOps.BACKPACK).map { it.substringBefore('>') }.distinct()
        return (options.take(3) + ours + "Use" + options.drop(3)).filterNotNull().map { it.replaceFirstChar(Char::uppercase) }
    }

    @Test fun containersHaveOsrsOptions() {
        // OSRS's sets less Open where nothing auto-collects, and Drop for Destroy; 530's Use after the first three
        Assertions.assertEquals(listOf("Open", "Empty", "Configure", "Use", "Drop"), menu(RewardItems.RUNE_POUCH))
        Assertions.assertEquals(listOf("Fill", "Empty", "Check", "Use", "Drop"), menu(RewardItems.SEED_BOX))
        Assertions.assertEquals(listOf("Fill", "Empty", "Check", "Use", "Drop"), menu(RewardItems.HERB_SACK))
        Assertions.assertEquals(listOf("Fill", "Check", "Empty", "Use", "Drop"), menu(CollectorItems.MINING_BAG))
        Assertions.assertEquals(listOf("Check", "Activity", "Wear", "Use", "Drop"), menu(CollectorItems.BONECRUSHER))
        Assertions.assertEquals(listOf("Check", "Empty", "Use", "Drop"), menu(CollectorItems.CHARM_COLLECTOR))
        Assertions.assertEquals(listOf("Open", "Check", "Deposit", "Use", "Destroy"), menu(CollectorItems.LOOTING_BAG))
    }

    @Test fun newObjsAreMembersOnly() {
        // server/tools/cache NewObj writes opcode 16; the base obj's flag isn't copied
        for (id in listOf(content.item.DragonPickaxe.ID, 14702)) Assertions.assertTrue(ItemDefinition.forId(id).isMembersOnly, "obj $id ${ItemDefinition.forId(id).name}")
    }

    @Test fun onlyTheEditedObjsHaveTheseParams() {
        // the client lists params 451-458 and 9451-9458 of any obj, so no 530 obj may have them by accident
        val capes = Skillcape.SKILLCAPES.flatMap { listOf(it, it + 1) }
        val edited = JewelleryOptions.PLACES.keys.flatMap { JewelleryOptions.charged(it) } + SlayerItems.GEM_AND_HELMETS.toList() + MaxCape.CAPES.toList() + content.skill.skillcapes.MaxHood.HOODS.toList() + content.skill.slayer.SlayerHelmetRing.HELM + capes +
            Items.QUEST_POINT_CAPE_9813 + content.item.ToolbeltListeners.OPS.flatMap { it.ids.toList() } + content.skill.Satchel.CAPES.toList() + content.skill.Satchel.ID +
            OPERATED.keys + content.minigame.dungeoneering.Dg.obj(content.minigame.dungeoneering.Dungeon.RING_OF_KINSHIP) +
            content.minigame.dungeoneering.KinshipClasses.Kin.values().map { it.ring } +
            content.item.tier90.Tier90.DEGRADABLE.toList() + content.skill.slayer.SuperiorItems.ETERNAL_RING + // worn Check; the eternal ring's places
            content.skill.SkillingRing.RINGS.toList() + content.skill.SkillingRing.ETERNAL + // the gatherer's ring (SkillingRingTest)
            (16724..16725) + 16734 + (16738..16741) + 16744 + 16745 // the early bosses' (EarlyBossesTest): a staff's Check, a Fedora's Tip, slippers' Swap, a cowbell's Ring
        for ((id, def) in ItemDefinition.getDefinitions()) {
            val keys = def.clientScriptData?.keys ?: continue
            if (id in edited) continue
            Assertions.assertTrue(keys.none { it in 449..458 || it in 9451..9458 || it in 9460..9507 }, "obj $id ${def.name}: $keys")
        }
    }

    /** OSRS's eternal slayer ring: the eternal gem, a gold bar and a ring mould at a furnace; its teleports use no charge. */
    @Test fun theEternalGemMakesTheEternalSlayerRingWhoseTeleportsAreFree() {
        content.skill.slayer.SuperiorItems.Listener().defineListeners()
        val ring = content.skill.slayer.SuperiorItems.ETERNAL_RING
        val gem = content.skill.slayer.SuperiorItems.ETERNAL_GEM
        val places = JewelleryOptions.PLACES.getValue(EnchantedJewellery.RING_OF_SLAYING)
        Assertions.assertEquals(listOf("Wear", "Check", "Teleport", "Use", "Get new task", "Drop"), menu(ring))
        Assertions.assertEquals(places.map { "Teleport>$it" }, ItemOps.options(ring, ItemOps.BACKPACK))
        Assertions.assertEquals(listOf("Check", "Get new task") + places, ItemOps.options(ring, ItemOps.WORN))

        val player = TestUtils.getMockPlayer("eternal-ring")
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.skills.setStaticLevel(Skills.CRAFTING, 75)
        player.skills.setLevel(Skills.CRAFTING, 75)
        player.inventory.add(Item(Items.RING_MOULD_1592), Item(Items.GOLD_BAR_2357, 2), Item(gem), Item(Items.ENCHANTED_GEM_4155))
        fun make() {
            content.interfaces.JewelleryInterface().handle(player, core.game.component.Component(446), 155, 35, -1, -1) // Make 1, the slayer ring's slot
            TestUtils.advanceTicks(10, false)
        }
        make()
        Assertions.assertEquals(0, player.inventory.getAmount(Items.RING_OF_SLAYING8_13281) + player.inventory.getAmount(ring), "not before Ring bling")
        SlayerManager.getInstance(player).flags.unlockRing()
        make()
        Assertions.assertEquals(1, player.inventory.getAmount(Items.RING_OF_SLAYING8_13281), "with an enchanted gem carried, the ordinary ring")
        Assertions.assertEquals(1, player.inventory.getAmount(gem))
        make()
        Assertions.assertEquals(1, player.inventory.getAmount(ring))
        Assertions.assertEquals(0, player.inventory.getAmount(gem) + player.inventory.getAmount(Items.GOLD_BAR_2357))

        player.location = Location.create(3222, 3218, 0)
        click(player, false, ring, "Teleport>Slayer Tower", player.inventory.getSlot(Item(ring)))
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(EnchantedJewellery.RING_OF_SLAYING.locations[1], player.location)
        Assertions.assertEquals(1, player.inventory.getAmount(ring), "no charge to use up")
        Assertions.assertTrue(content.item.KeptOnDeath.isAlwaysKept(ring))
    }

    @Test fun backpackOptionTeleportsAndUsesACharge() {
        val player = TestUtils.getMockPlayer("slaying-backpack")
        player.location = Location.create(3222, 3218, 0)
        player.inventory.add(Item(Items.RING_OF_SLAYING8_13281))
        Assertions.assertTrue(ItemOps.click(player, player.inventory, ItemOps.BACKPACK, opcode(Items.RING_OF_SLAYING8_13281, ItemOps.BACKPACK, "Teleport>Slayer Tower"), 0))
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(EnchantedJewellery.RING_OF_SLAYING.locations[1], player.location)
        Assertions.assertEquals(Items.RING_OF_SLAYING7_13282, player.inventory[0].id)
    }

    @Test fun wornOptionTeleportsAndUsesTheWornCharge() {
        val player = TestUtils.getMockPlayer("dueling-worn")
        player.location = Location.create(3222, 3218, 0)
        player.equipment.replace(Item(Items.RING_OF_DUELLING8_2552), EquipmentContainer.SLOT_RING)
        player.inventory.add(Item(Items.RING_OF_DUELLING8_2552))
        ItemOps.click(player, player.equipment, ItemOps.WORN, opcode(Items.RING_OF_DUELLING8_2552, ItemOps.WORN, "Castle Wars"), EquipmentContainer.SLOT_RING)
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(EnchantedJewellery.RING_OF_DUELING.locations[1], player.location)
        Assertions.assertEquals(Items.RING_OF_DUELLING7_2554, player.equipment[EquipmentContainer.SLOT_RING].id)
        Assertions.assertEquals(Items.RING_OF_DUELLING8_2552, player.inventory[0].id, "the backpack's ring is another")
    }

    @Test fun gemAndHelmetHaveCheckAndGetNewTask() {
        Assertions.assertEquals(listOf("Activate", "Check", "Get new task"), ItemDefinition.forId(Items.ENCHANTED_GEM_4155).options.take(3))
        Assertions.assertEquals("Check", ItemDefinition.forId(Items.SLAYER_HELMET_13263).options[2])
        Assertions.assertEquals(listOf("Get new task", "Teleport>Task master", "Remove gem"), ItemOps.options(Items.SLAYER_HELMET_13263, ItemOps.BACKPACK))
        Assertions.assertEquals(listOf("Check", "Get new task", "Task master"), ItemOps.options(Items.SLAYER_HELMET_13263, ItemOps.WORN))
    }

    @Test fun noItemGivesATaskWhereTheyComeOnlyFromTheMasters() {
        Assertions.assertFalse(ServerConstants.TASKS_IN_PERSON, "off unless a host asks for it")
        val player = TestUtils.getMockPlayer("in-person-task")
        val slayer = SlayerManager(player).also { player.setAttribute("slayer-manager", it) }
        slayer.flags.completedTasks = 3
        slayer.master = Master.VANNAKA
        for (skill in 0 until Skills.NUM_SKILLS) player.skills.setStaticLevel(skill, 99)
        player.properties.combatLevel = 126
        val bit = { SuperiorItems.sendHeld(player); core.api.getVarp(player, SuperiorItems.VARP) and SuperiorItems.IN_PERSON_BIT }
        Assertions.assertEquals(0, bit(), "the client lists Get new task")
        try {
            ServerConstants.TASKS_IN_PERSON = true
            Assertions.assertEquals(SuperiorItems.IN_PERSON_BIT, bit(), "the client lists it no more")
            for (id in SlayerItems.GEM_AND_HELMETS + SlayerItems.RINGS + intArrayOf(SlayerHelmetRing.HELM, SuperiorItems.ETERNAL_GEM, SuperiorItems.ETERNAL_RING)) {
                player.inventory.clear()
                player.inventory.add(Item(id))
                InteractionListeners.run(id, IntType.ITEM, "Get new task", player, player.inventory[0])
                Assertions.assertFalse(slayer.hasTask(), "item $id")
            }
            Assertions.assertEquals(SlayerItems.Assignment.ASSIGNED, SlayerItems.assign(player, Master.VANNAKA), "the master still does")
        } finally {
            ServerConstants.TASKS_IN_PERSON = false
        }
    }

    @Test fun getNewTaskFollowsTheMastersRule() {
        val player = TestUtils.getMockPlayer("remote-task")
        val slayer = SlayerManager(player).also { player.setAttribute("slayer-manager", it) }
        slayer.flags.completedTasks = 3
        slayer.master = Master.VANNAKA
        slayer.task = Tasks.COWS
        slayer.amount = 10
        player.inventory.add(Item(Items.ENCHANTED_GEM_4155))
        for (skill in 0 until Skills.NUM_SKILLS) player.skills.setStaticLevel(skill, 99)
        player.properties.combatLevel = 126

        InteractionListeners.run(Items.ENCHANTED_GEM_4155, IntType.ITEM, "Get new task", player, player.inventory[0])
        Assertions.assertEquals(Tasks.COWS, slayer.task, "still hunting: as the master, no new task")
        Assertions.assertEquals(10, slayer.amount)

        slayer.amount = 0
        InteractionListeners.run(Items.ENCHANTED_GEM_4155, IntType.ITEM, "Get new task", player, player.inventory[0])
        Assertions.assertTrue(slayer.hasTask(), "a new task once the last is done")
        Assertions.assertEquals(Master.VANNAKA, slayer.master, "from the same master")
        Assertions.assertTrue(Master.VANNAKA.tasks.any { it.task == slayer.task }, "from that master's list")

        slayer.amount = 0
        player.properties.combatLevel = 3
        Assertions.assertEquals(SlayerItems.Assignment.TOO_WEAK, SlayerItems.assign(player, Master.VANNAKA), "the master's combat requirement")
    }

    @Test fun everySlayerMastersAssignmentGivesANewTask() {
        for (m in Master.values()) {
            Assertions.assertTrue(NPCDefinition.forId(m.npc).options.toList().containsAll(listOf("Assignment", "Rewards")), "${m.name}: ${NPCDefinition.forId(m.npc).options.toList()}")
        }
        content.skill.slayer.SlayerMasterDialogue().init()
        val player = TestUtils.getMockPlayer("master-assignment")
        val slayer = SlayerManager(player).also { player.setAttribute("slayer-manager", it) }
        slayer.flags.completedTasks = 3
        slayer.master = Master.VANNAKA
        for (skill in 0 until Skills.NUM_SKILLS) player.skills.setStaticLevel(skill, 99)
        player.properties.combatLevel = 126
        InteractionListeners.get(Master.VANNAKA.npc, IntType.NPC.ordinal, "assignment")!!.invoke(player, NPC(Master.VANNAKA.npc)) // at the master: no walk
        player.dialogueInterpreter.handle(0, 1) // past "I need another assignment."
        Assertions.assertTrue(slayer.hasTask(), "the dialogue's answer, without its menus")
        Assertions.assertTrue(Master.VANNAKA.tasks.any { it.task == slayer.task })
    }

    @Test fun wornSkillcapesHaveTheirFunctions() {
        // Edits.kt and SkillcapeFunctions.wornMenu must agree; each option runs a listener, the hoods have the Max hood's (content.skill.skillcapes.MaxHood)
        for ((skill, cape) in Skillcape.SKILLCAPES.withIndex()) {
            for (id in listOf(cape, cape + 1)) {
                Assertions.assertEquals(SkillcapeFunctions.wornMenu(skill), ItemOps.options(id, ItemOps.WORN), "$id ${ItemDefinition.forId(id).name}")
                for (option in ItemOps.options(id, ItemOps.WORN)) {
                    Assertions.assertNotNull(InteractionListeners.get(id, IntType.ITEM.ordinal, ItemOps.name(option)), "$id $option")
                }
            }
            Assertions.assertEquals(ItemOps.options(MaxCape.HOOD, ItemOps.WORN), ItemOps.options(cape + 2, ItemOps.WORN), "hood $cape")
            Assertions.assertEquals(ItemOps.options(MaxCape.HOOD, ItemOps.BACKPACK), ItemOps.options(cape + 2, ItemOps.BACKPACK), "hood $cape")
        }
        Assertions.assertEquals(listOf("Teleport>Gnome Course", "Teleport>Brimhaven Arena", "Effect"), ItemOps.options(Items.AGILITY_CAPE_9771, ItemOps.WORN), "OSRS's Agility cape has no Boost")
        Assertions.assertEquals(listOf("Boost", "Teleport>Home", "Teleport>Rimmington", "Teleport>Taverley", "Teleport>Pollnivneach", "Teleport>Rellekka",
            "Teleport>Brimhaven", "Teleport>Yanille"), ItemOps.options(Items.CONSTRUCT_CAPE_9789, ItemOps.WORN))
    }

    @Test fun wornConstructionCapeTeleportsToAHousePortal() {
        val player = TestUtils.getMockPlayer("construction-cape")
        player.location = Location.create(3222, 3218, 0)
        player.equipment.replace(Item(Items.CONSTRUCT_CAPET_9790), EquipmentContainer.SLOT_CAPE)
        ItemOps.click(player, player.equipment, ItemOps.WORN, opcode(Items.CONSTRUCT_CAPET_9790, ItemOps.WORN, "Teleport>Taverley"), EquipmentContainer.SLOT_CAPE)
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(SkillcapeFunctions.PORTALS[1].exitLocation, player.location)
    }

    @Test fun maxCapeNeedsEverySkillAt99() {
        val player = TestUtils.getMockPlayer("maxcape")
        for (skill in 0 until Skills.NUM_SKILLS) player.skills.setStaticLevel(skill, 99)
        Assertions.assertTrue(MaxCape.qualifies(player))
        Assertions.assertTrue(ItemDefinition.forId(MaxCape.CAPE).hasRequirement(player, true, false))
        player.skills.setStaticLevel(Skills.DUNGEONEERING, 98) // Dungeoneering counts too
        Assertions.assertFalse(MaxCape.qualifies(player))
        Assertions.assertFalse(ItemDefinition.forId(MaxCape.CAPE).hasRequirement(player, true, false))
        Assertions.assertFalse(ItemDefinition.forId(MaxCape.HOOD).hasRequirement(player, true, false))
        Assertions.assertEquals(EquipmentContainer.SLOT_CAPE, ItemDefinition.forId(MaxCape.CAPE).getConfiguration("equipment_slot", -1))
    }

    @Test fun maxCapeHasTheSkillcapesFunctions() {
        Assertions.assertEquals("Max cape", ItemDefinition.forId(MaxCape.CAPE).name)
        // every colour and the Fire max cape: the cache's options, worn and in the backpack, are MaxCape's, each with its
        // function, and worn it counts as every skillcape
        for (id in MaxCape.CAPES) {
            Assertions.assertEquals(MaxCape.options(id), ItemOps.options(id, ItemOps.WORN), "$id")
            Assertions.assertEquals(MaxCape.options(id), ItemOps.options(id, ItemOps.BACKPACK), "$id")
            Assertions.assertEquals(listOf("Wear", null, null, null, "Drop"), ItemDefinition.forId(id).options.toList(), "$id")
            for (name in MaxCape.options(id).map(ItemOps::name)) Assertions.assertNotNull(InteractionListeners.get(id, IntType.ITEM.ordinal, name), "$id $name")
            val player = TestUtils.getMockPlayer("maxcape-worn-$id")
            player.equipment.replace(Item(id), EquipmentContainer.SLOT_CAPE)
            Assertions.assertTrue(SkillcapeFunctions.wears(player, Skills.COOKING) && SkillcapeFunctions.wears(player, Skills.DEFENCE), "$id")
        }
        Assertions.assertEquals(listOf("Recolour>Blue", "Recolour>Green", "Recolour>Black", "Recolour>Rainbow"), MaxCape.options(MaxCape.CAPE).takeLast(4))
    }

    /** Every Max cape's and hood's and every skillcape hood's options in the cache, worn and in the backpack, as intended: a list that loses one fails. */
    @Test fun maxCapeAndHoodOptionListsAreTheIntendedOnes() {
        val teleports = listOf("Home & POH>Home", "Home & POH>Rimmington", "Home & POH>Taverley", "Home & POH>Pollnivneach", "Home & POH>Rellekka",
            "Home & POH>Brimhaven", "Home & POH>Yanille", "Guilds>Warriors' Guild", "Guilds>Fishing Guild", "Guilds>Crafting Guild", "Guilds>Mining Guild",
            "Skilling areas>Otto's Grotto", "Skilling areas>Catherby patches", "Skilling areas>Carnivorous chinchompas", "Misc>Wizards' Tower").map { "Teleport>$it" }
        val features = listOf("Spellbook>Standard", "Spellbook>Ancient", "Spellbook>Lunar", "Ring of Life", "Scrolls>Fill", "Scrolls>Check", "Invigorate", "Remove heart")
        val colours = listOf("Red", "Blue", "Green", "Black", "Rainbow")
        for ((family, fire) in listOf(MaxCape.COLOURS to emptyList(), MaxCape.FIRE_COLOURS to listOf("Remove fire cape"))) for ((colour, id) in family) {
            val intended = teleports + features + fire + (colours - colour).map { "Recolour>$it" }
            Assertions.assertEquals(intended, ItemOps.options(id, ItemOps.WORN), "$id $colour worn")
            Assertions.assertEquals(intended, ItemOps.options(id, ItemOps.BACKPACK), "$id $colour backpack")
        }
        val helmet = listOf("Teleport>Task master", "Teleport>Slayer Tower", "Teleport>Fremennik Dungeon", "Teleport>Tarn's Lair")
        for (hood in content.skill.skillcapes.MaxHood.HOODS) {
            Assertions.assertEquals(listOf("Check", "Get new task") + helmet.map { it.removePrefix("Teleport>") } + "Remove helmet", ItemOps.options(hood, ItemOps.WORN), "$hood worn: places listed flat")
            Assertions.assertEquals(listOf("Check") + helmet + listOf("Get new task", "Remove helmet", "Remove gem"), ItemOps.options(hood, ItemOps.BACKPACK), "$hood backpack")
        }
    }

    @Test fun everyWornItemWithAnOperateHandlerNamesWhatItDoes() {
        // the academy client lists no worn item's Operate (rt4.AcademyItemOps): an item that does something worn lists it by name,
        // and the one named in param 449 runs its Operate handler
        for ((id, options) in OPERATED) {
            val name = "$id ${ItemDefinition.forId(id).name}"
            Assertions.assertEquals(options.first, ItemOps.options(id, ItemOps.WORN), name)
            Assertions.assertEquals(options.second, ItemOps.operateAs(id), name)
        }
        Assertions.assertEquals(listOf("Edgeville", "Karamja", "Draynor Village", "Al Kharid"), ItemOps.options(Items.AMULET_OF_GLORY4_1712, ItemOps.WORN), "places, no sub-menu")
        Assertions.assertEquals(listOf("Duel Arena", "Castle Wars", "Fist of Guthix"), ItemOps.options(Items.RING_OF_DUELLING8_2552, ItemOps.WORN))
        Assertions.assertEquals(listOf("Check", "Get new task", "Sumona", "Slayer Tower", "Fremennik Dungeon", "Tarn's Lair"), ItemOps.options(Items.RING_OF_SLAYING8_13281, ItemOps.WORN))
        Assertions.assertEquals(MaxCape.options(MaxCape.CAPE), ItemOps.options(MaxCape.CAPE, ItemOps.WORN), "the Max cape: its own options only")
        Assertions.assertEquals(listOf("Teleport"), ItemOps.options(Items.QUEST_POINT_CAPE_9813, ItemOps.WORN))
        for (id in listOf(Items.RUNE_PLATEBODY_1127, Items.ABYSSAL_WHIP_4151, Items.AMULET_OF_GLORY4_1712, MaxCape.CAPE)) {
            Assertions.assertNull(ItemOps.operateAs(id), "$id runs no Operate")
        }
        Assertions.assertTrue(ItemOps.options(Items.RUNE_PLATEBODY_1127, ItemOps.WORN).isEmpty() && ItemOps.options(Items.ABYSSAL_WHIP_4151, ItemOps.WORN).isEmpty(), "plain armour: Remove only")
    }

    @Test fun aNamedWornOptionRunsTheOperateHandler() {
        val player = TestUtils.getMockPlayer("dfs-activate")
        player.equipment.replace(Item(Items.DRAGONFIRE_SHIELD_11283, 1, 1000), EquipmentContainer.SLOT_SHIELD)
        click(player, true, Items.DRAGONFIRE_SHIELD_11283, "Activate", EquipmentContainer.SLOT_SHIELD)
        Assertions.assertTrue(player.getAttribute("dfs_spec", false), "Activate readies the shield's fire, as Operate did")
    }

    @Test fun maxCapeTeleportsFromItsSubMenusWornAndInTheBackpack() {
        val player = TestUtils.getMockPlayer("maxcape-teleports")
        player.location = Location.create(3222, 3218, 0)
        player.inventory.add(Item(MaxCape.CAPE))
        click(player, false, MaxCape.CAPE, "Teleport>Guilds>Fishing Guild", 0)
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(SkillcapeFunctions.FISHING_GUILD, player.location)
        // Wizards' Tower is the 15th option: past the eighth, sent with its page in the slot's high byte
        player.equipment.replace(Item(MaxCape.FIRE_CAPE), EquipmentContainer.SLOT_CAPE)
        click(player, true, MaxCape.FIRE_CAPE, "Teleport>Misc>Wizards' Tower", EquipmentContainer.SLOT_CAPE)
        TestUtils.advanceTicks(10, false)
        Assertions.assertEquals(SkillcapeFunctions.WIZARDS_TOWER, player.location)
    }

    @Test fun recolourSwapsTheCapeWhereItIsAndTheHoodWithIt() {
        val player = TestUtils.getMockPlayer("maxcape-recolour")
        player.equipment.replace(Item(MaxCape.CAPE), EquipmentContainer.SLOT_CAPE)
        player.inventory.add(Item(MaxCape.HOOD))
        click(player, true, MaxCape.CAPE, "Recolour>Blue", EquipmentContainer.SLOT_CAPE)
        val blue = MaxCape.COLOURS.getValue("Blue")
        Assertions.assertEquals(blue, player.equipment[EquipmentContainer.SLOT_CAPE]?.id)
        Assertions.assertEquals(blue + 1, player.inventory[0]?.id)
    }

    @Test fun anImbuedHeartFusedInTheMaxCapeInvigoratesAndComesBackOut() {
        val player = TestUtils.getMockPlayer("maxcape-heart")
        for (skill in 0 until Skills.NUM_SKILLS) player.skills.setStaticLevel(skill, 99)
        player.skills.setLevel(Skills.MAGIC, 99)
        player.inventory.add(Item(content.skill.slayer.SuperiorItems.IMBUED_HEART))
        player.equipment.replace(Item(MaxCape.FIRE_CAPE), EquipmentContainer.SLOT_CAPE)
        click(player, true, MaxCape.FIRE_CAPE, "Invigorate", EquipmentContainer.SLOT_CAPE)
        Assertions.assertEquals(99, player.skills.getLevel(Skills.MAGIC), "no heart in it yet")
        content.skill.slayer.SuperiorItems.setHeart(player, player.inventory[0])
        Assertions.assertNull(player.inventory[0])
        click(player, true, MaxCape.FIRE_CAPE, "Invigorate", EquipmentContainer.SLOT_CAPE)
        Assertions.assertEquals(109, player.skills.getLevel(Skills.MAGIC), "the heart's 1 + 10%")
        click(player, true, MaxCape.FIRE_CAPE, "Remove heart", EquipmentContainer.SLOT_CAPE)
        Assertions.assertEquals(content.skill.slayer.SuperiorItems.IMBUED_HEART, player.inventory[0]?.id)
        // the heart shares the cape's cooldown
        player.skills.setLevel(Skills.MAGIC, 99)
        content.skill.slayer.SuperiorItems.invigorate(player)
        Assertions.assertEquals(99, player.skills.getLevel(Skills.MAGIC), "still drained from the cape's Invigorate")
    }

    @Test fun aFireCapeOnTheMaxCapeMakesTheFireMaxCapeAndHoodInItsColour() {
        val player = TestUtils.getMockPlayer("maxcape-fire")
        player.inventory.add(Item(Items.FIRE_CAPE_6570), Item(MaxCape.COLOURS.getValue("Green")), Item(MaxCape.COLOURS.getValue("Green") + 1))
        Assertions.assertTrue(InteractionListeners.run(player.inventory[0], player.inventory[1], IntType.ITEM, player))
        val green = MaxCape.FIRE_COLOURS.getValue("Green")
        Assertions.assertEquals(listOf(green, green + 1), player.inventory.toArray().filterNotNull().map { it.id })
        Assertions.assertArrayEquals(MaxCape.CAPE_BONUS, ItemDefinition.forId(green).getConfiguration<IntArray>("bonuses"))
    }

    @Test fun theFireMaxCapeGivesTheFireCapeBack() {
        val player = TestUtils.getMockPlayer("maxcape-unfire")
        player.equipment.replace(Item(MaxCape.FIRE_CAPE), EquipmentContainer.SLOT_CAPE)
        player.equipment.replace(Item(MaxCape.FIRE_HOOD, 1, 2000), EquipmentContainer.SLOT_HAT)
        click(player, true, MaxCape.FIRE_CAPE, "Remove fire cape", EquipmentContainer.SLOT_CAPE)
        Assertions.assertEquals(Items.FIRE_CAPE_6570, player.inventory[0]?.id)
        Assertions.assertEquals(MaxCape.CAPE, player.equipment[EquipmentContainer.SLOT_CAPE]?.id, "the Max cape in its colour, still worn")
        Assertions.assertEquals(MaxCape.HOOD, player.equipment[EquipmentContainer.SLOT_HAT]?.id)
        Assertions.assertEquals(2000, player.equipment[EquipmentContainer.SLOT_HAT]?.charge, "the hood keeps its helmet")
        // a recoloured one in the backpack: back to the Max cape in that colour
        val blueFire = MaxCape.FIRE_COLOURS.getValue("Blue")
        player.inventory.replace(Item(blueFire), 0)
        click(player, false, blueFire, "Remove fire cape", 0)
        Assertions.assertEquals(listOf(MaxCape.COLOURS.getValue("Blue"), Items.FIRE_CAPE_6570), player.inventory.toArray().filterNotNull().map { it.id })
    }

    @Test fun aRecolouredFireMaxCapeKeepsItsFire() {
        val player = TestUtils.getMockPlayer("maxcape-fire-recolour")
        player.equipment.replace(Item(MaxCape.FIRE_CAPE), EquipmentContainer.SLOT_CAPE)
        player.inventory.add(Item(MaxCape.FIRE_HOOD))
        click(player, true, MaxCape.FIRE_CAPE, "Recolour>Blue", EquipmentContainer.SLOT_CAPE)
        val blue = MaxCape.FIRE_COLOURS.getValue("Blue")
        Assertions.assertEquals(blue, player.equipment[EquipmentContainer.SLOT_CAPE]?.id)
        Assertions.assertEquals(blue + 1, player.inventory[0]?.id)
        // every fire colour is the Fire max cape's lava model, the lava (colour 127, textured) left out of its recolours
        val fire = ItemDefinition.forId(MaxCape.FIRE_CAPE)
        for ((colour, id) in MaxCape.FIRE_COLOURS) for (def in listOf(ItemDefinition.forId(id) to fire, ItemDefinition.forId(id + 1) to ItemDefinition.forId(MaxCape.FIRE_HOOD))) {
            val (ours, osrs) = def
            Assertions.assertEquals(osrs.name, ours.name, colour)
            Assertions.assertEquals(listOf(osrs.interfaceModelId, osrs.maleWornModelId1, osrs.femaleWornModelId1), listOf(ours.interfaceModelId, ours.maleWornModelId1, ours.femaleWornModelId1), "$colour ${ours.name}")
            Assertions.assertFalse(ours.originalModelColors?.contains(127.toShort()) ?: false, "$colour ${ours.name}: the lava isn't recoloured")
            if (colour != "Red") Assertions.assertTrue(ours.originalModelColors!!.contains(0.toShort()), "$colour ${ours.name}: its black body is")
        }
    }

    @Test fun getNewTaskMidTaskCancelsForPointsAndAssignsANewOne() {
        val player = TestUtils.getMockPlayer("replace-task")
        val slayer = SlayerManager(player).also { player.setAttribute("slayer-manager", it) }
        slayer.flags.completedTasks = 3
        slayer.master = Master.VANNAKA
        slayer.task = Tasks.COWS
        slayer.amount = 10
        slayer.slayerPoints = SlayerRewardsInterface.CANCEL_PRICE - 1
        player.inventory.add(Item(Items.ENCHANTED_GEM_4155))
        for (skill in 0 until Skills.NUM_SKILLS) player.skills.setStaticLevel(skill, 99)
        player.properties.combatLevel = 126

        InteractionListeners.run(Items.ENCHANTED_GEM_4155, IntType.ITEM, "Get new task", player, player.inventory[0])
        Assertions.assertEquals(Tasks.COWS, slayer.task, "too few points: the task stays")

        slayer.slayerPoints = SlayerRewardsInterface.CANCEL_PRICE + 5
        InteractionListeners.run(Items.ENCHANTED_GEM_4155, IntType.ITEM, "Get new task", player, player.inventory[0])
        Assertions.assertEquals(Tasks.COWS, slayer.task, "offered, not yet chosen")
        player.dialogueInterpreter.handle(0, 2) // "Cancel Cows for 30 points and get a new task"
        Assertions.assertEquals(5, slayer.slayerPoints, "the Tasks tab's Cancel price")
        Assertions.assertTrue(slayer.hasTask())
        Assertions.assertTrue(Master.VANNAKA.tasks.any { it.task == slayer.task }, "a new task from the same master (Vannaka gives no cows)")
    }
}
