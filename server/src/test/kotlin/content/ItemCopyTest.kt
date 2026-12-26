package content

import MockPlayer
import TestUtils
import content.area.falador.ChestViewer
import content.area.seers.RangingGuildPlugin
import content.area.varrock.RomilyWeaklaxDialogue
import content.boss.zulrah.ZulrahItems
import content.data.EnchantedJewellery
import content.quest.dwarfcannon.DMCHandler
import content.quest.ratcatchers.RatPits
import content.skill.construction.Servant
import content.skill.construction.ServantErrands
import content.skill.construction.ServantType
import content.skill.hunter.ImpBoxListener
import content.skill.summoning.BurdenBeast
import content.skill.summoning.BurdenInterfacePlugin
import content.skill.summoning.FamiliarSpecial
import content.skill.summoning.PackYakNPC
import content.skill.summoning.Pets
import content.system.CollectorItems
import content.system.CollectorsSave
import content.system.LootingBag
import content.system.groupironman.GroupIronman
import core.api.amountInInventory
import core.api.dumpContainer
import core.game.container.Container
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.shops.Shops
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** An item that moves while a prompt, a teleport or a spell is under way is still one item, and payouts are for what was handed in. */
class ItemCopyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            PackYakNPC().newInstance(null)
            BurdenInterfacePlugin().newInstance(null)
        }
        private const val YAK_POUCH = 12093
        private const val STORE = 665
        private const val WITHDRAW = 671
        private const val WORN = Items.AHRIMS_HOOD_4708
    }

    private fun player(name: String, vararg pack: Item) = TestUtils.getMockPlayer(name).also { p ->
        p.location = Location.create(3222, 3222, 0)
        p.inventory.clear()
        pack.forEach { p.inventory.add(it) }
    }

    private fun yakOwner(name: String): MockPlayer = player(name, Item(YAK_POUCH)).also { p ->
        p.skills.setStaticLevel(Skills.SUMMONING, 99)
        p.skills.setLevel(Skills.SUMMONING, 99)
        p.familiarManager.summon(Item(YAK_POUCH), false)
        p.inventory.clear()
    }

    private val MockPlayer.beast get() = familiarManager.familiar as BurdenBeast
    private fun MockPlayer.has(id: Int) = amountInInventory(this, id)
    private fun MockPlayer.pack() = inventory.toArray().map { it?.id ?: -1 }

    private fun send(packet: Packet) {
        PacketProcessor.enqueue(packet)
        TestUtils.advanceTicks(1, false)
    }
    private fun click(p: Player, iface: Int, opcode: Int, slot: Int) = send(Packet.IfAction(p, opcode, 0, iface, if (iface == STORE) 0 else 27, slot))

    // ---- a beast of burden's X prompt ---------------------------------------------------------------------------------

    @Test fun storingXAfterTheItemMovedStoresOnlyWhatIsHeld() {
        val p = yakOwner("ic-store")
        repeat(2) { p.inventory.add(Item(Items.SHARK_385)) }
        p.beast.openInterface()
        click(p, STORE, 234, 0)
        click(p, STORE, 155, 0)
        send(Packet.InputPromptResponse(p, "1"))
        assertEquals(0, p.has(Items.SHARK_385))
        assertEquals(2, p.beast.container.getAmount(Items.SHARK_385))
    }

    @Test fun withdrawingXAfterTheItemMovedWithdrawsOnlyWhatIsHeld() {
        val p = yakOwner("ic-withdraw")
        repeat(2) { p.beast.container.add(Item(Items.SHARK_385)) }
        p.beast.openInterface()
        click(p, WITHDRAW, 234, 0)
        click(p, WITHDRAW, 155, 0)
        send(Packet.InputPromptResponse(p, "1"))
        assertEquals(2, p.has(Items.SHARK_385))
        assertEquals(0, p.beast.container.getAmount(Items.SHARK_385))
    }

    @Test fun aSlotThatHoldsAnotherItemByThenKeepsIt() {
        val p = yakOwner("ic-other")
        p.inventory.add(Item(Items.SHARK_385)); p.inventory.add(Item(Items.BUCKET_1925))
        p.beast.openInterface()
        click(p, STORE, 234, 0)
        p.inventory.replace(Item(Items.BUCKET_1925), 0); p.inventory.replace(null, 1)
        send(Packet.InputPromptResponse(p, "1"))
        assertEquals(1, p.has(Items.BUCKET_1925))
        assertEquals(0, p.beast.container.itemCount())
    }

    @Test fun aFamiliarSentAwayTakesNothingMore() {
        val p = yakOwner("ic-gone")
        p.inventory.add(Item(Items.SHARK_385))
        p.beast.openInterface()
        click(p, STORE, 234, 0)
        p.familiarManager.dismiss()
        send(Packet.InputPromptResponse(p, "1"))
        assertEquals(1, p.has(Items.SHARK_385))
    }

    @Test fun aBeastStillMovesOneSomeAndAllAndStacks() {
        val p = yakOwner("ic-plain")
        repeat(10) { p.inventory.add(Item(Items.SHARK_385)) }
        p.inventory.add(Item(Items.FEATHER_314, 1000))
        p.beast.openInterface()
        click(p, STORE, 155, 3); assertEquals(1, p.beast.container.getAmount(Items.SHARK_385))
        click(p, STORE, 196, 4); assertEquals(6, p.beast.container.getAmount(Items.SHARK_385))
        click(p, STORE, 199, p.inventory.getSlot(Item(Items.SHARK_385))); assertEquals(10, p.beast.container.getAmount(Items.SHARK_385))
        click(p, STORE, 234, 10); send(Packet.InputPromptResponse(p, "400"))
        assertEquals(400, p.beast.container.getAmount(Items.FEATHER_314)); assertEquals(600, p.has(Items.FEATHER_314))
        val feathers = p.beast.container.getSlot(Item(Items.FEATHER_314))
        click(p, WITHDRAW, 199, feathers); assertEquals(1000, p.has(Items.FEATHER_314))
        click(p, WITHDRAW, 124, 0)
        assertEquals(10, p.has(Items.SHARK_385)); assertEquals(0, p.beast.container.itemCount())
    }

    @Test fun aBeastDoesNotMendWhatIsWorn() {
        val p = yakOwner("ic-worn")
        p.inventory.add(Item(Items.SHARK_385, 1, 10)); p.inventory.add(Item(Items.SHARK_385))
        p.beast.transfer(p.inventory.get(0), 28, false)
        assertEquals(listOf(10), p.beast.container.toArray().filterNotNull().map { it.charge })
        assertEquals(listOf(1000), p.inventory.toArray().filterNotNull().map { it.charge })
        p.beast.transfer(p.beast.container.get(0), 1, true)
        assertEquals(listOf(10, 1000), p.inventory.toArray().filterNotNull().map { it.charge }.sorted())
    }

    @Test fun depositInventoryStoresWornAndNewCopies() {
        val p = yakOwner("ic-deposit")
        p.inventory.add(Item(Items.SHARK_385, 1, 10)); repeat(3) { p.inventory.add(Item(Items.SHARK_385)) }
        content.interfaces.FamiliarPane.deposit(p)
        assertEquals(0, p.inventory.itemCount())
        assertEquals(listOf(10, 1000, 1000, 1000), p.beast.container.toArray().filterNotNull().map { it.charge }.sorted())
    }

    // ---- teleport jewellery -------------------------------------------------------------------------------------------

    private fun rub(p: MockPlayer, item: Item, worn: Boolean, during: () -> Unit) {
        EnchantedJewellery.AMULET_OF_GLORY.attemptTeleport(p, item, 0, true, worn)
        TestUtils.advanceTicks(1, false)
        during()
        TestUtils.advanceTicks(8, false)
    }

    @Test fun rubbedJewelleryDraggedAsideLosesItsChargeThere() {
        val p = player("ic-rub", Item(Items.AMULET_OF_GLORY4_1712), Item(Items.BUCKET_1925))
        rub(p, p.inventory.get(0), false) {
            send(Packet.SlotSwitchSingleComponent(p, 149, 0, 0, 1, false))
            send(Packet.SlotSwitchSingleComponent(p, 149, 0, 1, 0, false))
        }
        assertEquals(listOf(Items.AMULET_OF_GLORY3_1710, Items.BUCKET_1925), p.pack().take(2))
    }

    @Test fun rubbedJewelleryLeftAloneLosesItsCharge() {
        val p = player("ic-rub2", Item(Items.BUCKET_1925), Item(Items.AMULET_OF_GLORY4_1712))
        rub(p, p.inventory.get(1), false) {}
        assertEquals(listOf(Items.BUCKET_1925, Items.AMULET_OF_GLORY3_1710), p.pack().take(2))
    }

    @Test fun wornJewelleryLosesItsChargeWhereverItIsBy() {
        val p = player("ic-rub3")
        p.equipment.replace(Item(Items.AMULET_OF_GLORY4_1712), 2)
        rub(p, p.equipment.get(2), true) {}
        assertEquals(Items.AMULET_OF_GLORY3_1710, p.equipment.getId(2))
        rub(p, p.equipment.get(2), true) { p.equipment.replace(Item(Items.AMULET_OF_STRENGTH_1725), 2); p.inventory.add(Item(Items.AMULET_OF_GLORY3_1710)) }
        assertEquals(Items.AMULET_OF_STRENGTH_1725, p.equipment.getId(2))
        assertEquals(1, p.has(Items.AMULET_OF_GLORY2_1708)); assertEquals(0, p.has(Items.AMULET_OF_GLORY3_1710))
    }

    @Test fun jewelleryNoLongerHeldTurnsNothingElseIntoItsNextPiece() {
        val p = player("ic-rub4", Item(Items.AMULET_OF_GLORY4_1712))
        rub(p, p.inventory.get(0), false) { p.inventory.replace(Item(Items.BUCKET_1925), 0) }
        assertEquals(Items.BUCKET_1925, p.inventory.getId(0)); assertEquals(1, p.inventory.itemCount())
    }

    // ---- payouts ------------------------------------------------------------------------------------------------------

    @Test fun anItemIsNotUsedOnItself() {
        content.npc.DecantListener().defineListeners()
        val p = player("self-use", Item(Items.PRAYER_POTION2_141), Item(Items.PRAYER_POTION2_141))
        send(Packet.UseWithItem(p, Items.PRAYER_POTION2_141, Items.PRAYER_POTION2_141, 0, 0, 149, 149, 0, 0))
        assertEquals(listOf(Items.PRAYER_POTION2_141, Items.PRAYER_POTION2_141), p.pack().take(2))
        send(Packet.UseWithItem(p, Items.PRAYER_POTION2_141, Items.PRAYER_POTION2_141, 0, 1, 149, 149, 0, 0))
        assertEquals(listOf(Items.VIAL_229, Items.PRAYER_POTION4_2434), p.pack().take(2))
    }

    // ---- a click is acted on a tick later, or once its player has walked there ----------------------------------------

    private fun choose(p: Player, slot: Int, option: String) = p.inventory[slot].let { item ->
        PacketProcessor.enqueue(Packet.ItemAction(p, item.interaction.options.indexOfFirst { it?.name.equals(option, true) }, item.id, slot, 149, 0))
    }
    private fun drag(p: Player, from: Int, to: Int) = PacketProcessor.enqueue(Packet.SlotSwitchSingleComponent(p, 149, 0, from, to, false))

    @Test fun aSecondClickOnAnOptionFindsItsItemChanged() {
        ZulrahItems.Listener().defineListeners()
        val p = player("ic-twice", Item(ZulrahItems.TRIDENT, 1, 100))
        repeat(2) { choose(p, 0, "uncharge") }
        TestUtils.advanceTicks(3, false)
        assertEquals(100, p.has(Items.DEATH_RUNE_560))
        assertEquals(ZulrahItems.TRIDENT_UNCHARGED, p.inventory[0].id)
    }

    @Test fun anItemBankedInTheTickOfItsClickStaysAsItWas() {
        ZulrahItems.Listener().defineListeners()
        val p = player("ic-banked", Item(ZulrahItems.TRIDENT, 1, 100))
        choose(p, 0, "uncharge")
        PacketProcessor.processQueue()
        p.bank.addItem(0, 1)
        TestUtils.advanceTicks(3, false)
        assertEquals(listOf(100), p.bank.toArray().filterNotNull().filter { it.id == ZulrahItems.TRIDENT }.map { it.charge })
        assertEquals(0, p.has(Items.DEATH_RUNE_560))
    }

    @Test fun aNestDraggedAwayFromItsClickIsOneNestStill() {
        content.item.BirdNestScript().defineListeners()
        val p = player("ic-nest")
        p.inventory.replace(Item(Items.BIRDS_NEST_5073), 3)
        choose(p, 3, "search"); drag(p, 3, 10); drag(p, 10, 15)
        TestUtils.advanceTicks(3, false)
        assertEquals(1, p.pack().count { it in Items.BIRDS_NEST_5070..Items.BIRDS_NEST_5075 }, "${p.pack()}")
    }

    @Test fun jewelleryDraggedAsideOnTheWayToTheFountainIsOnePieceStill() {
        content.area.burthorpe.HeroGuildPlugin().newInstance(null)
        val p = player("ic-fountain", Item(Items.AMULET_OF_GLORY_1704))
        for (q in listOf(content.data.Quests.HEROES_QUEST, content.data.Quests.LEGENDS_QUEST)) p.questRepository.getQuest(q).let { p.questRepository.setStage(it, 100) }
        val near = Location.create(2918, 9893, 0)
        fun around(l: Location, r: Int) = (-r..r).flatMap { x -> (-r..r).map { y -> l.transform(x, y, 0) } }
        val fountain = around(near, 15).firstNotNullOf { core.game.world.map.RegionManager.getObject(it)?.takeIf { s -> s.id == 36695 } }
        p.location = around(fountain.location, 7).first { it.getDistance(fountain.location) > 5 && core.game.world.map.path.Pathfinder.find(it, fountain).isSuccessful }
        PacketProcessor.enqueue(Packet.UseWithScenery(p, Items.AMULET_OF_GLORY_1704, 0, fountain.id, fountain.location.x, fountain.location.y))
        drag(p, 0, 5); drag(p, 5, 6)
        TestUtils.advanceTicks(20, false)
        assertEquals(1, p.pack().count { it > 0 }, "${p.pack()}")
    }

    @Test fun theTokenShopsPriceIsOfTheItemOnTheButton() {
        content.area.wiztower.TokenExchangeInterface().defineInterfaceListeners()
        val shop = org.rs09.consts.Components.RCGUILD_REWARDS_779
        val p = player("ic-tokens", Item(Items.RUNECRAFTING_GUILD_TOKEN_13650, 1000))
        p.interfaceManager.open(core.game.component.Component(shop))
        fun button(id: Int, opcode: Int) = send(Packet.IfAction(p, opcode, 0, shop, id, -1))
        button(9, 196) // a cosmic talisman, 125 each: how many?
        button(36, 155) // a blue hat, 1,000
        send(Packet.InputPromptResponse(p, "1"))
        button(163, 155)
        assertEquals(1000 - 125 * p.has(Items.COSMIC_TALISMAN_1454) - 1000 * p.has(Items.RUNECRAFTER_HAT_13625), p.has(Items.RUNECRAFTING_GUILD_TOKEN_13650), "${p.pack()}")
    }

    @Test fun aBankStaysWhereItWasOpened() {
        val p = player("ic-bank")
        TestUtils.advanceTicks(1, false) // it moves from the tick after it came in
        p.bank.open()
        assertTrue(p.bank.isOpen)
        p.properties.teleportLocation = Location.create(3200, 3200, 0)
        TestUtils.advanceTicks(1, false)
        assertFalse(p.bank.isOpen, "a teleport")
        p.bank.open()
        val man = NPC.create(NPCs.MAN_1, p.location.transform(1, 0, 0)).also { it.init() }
        TestUtils.advanceTicks(1, false)
        assertTrue(p.bank.isOpen)
        send(Packet.NpcAction(p, man.interaction.options.indexOfFirst { it?.name == "Talk-to" }, man.index))
        assertFalse(p.bank.isOpen, "a click on somebody")
        man.clear()
    }

    @Test fun aCannonHalfSetUpIsNotALostOne() {
        for (laid in 0..3) {
            val p = player("ic-cannon$laid", Item(6), Item(8), Item(10), Item(12))
            p.location = Location.create(3258, 3270, 0)
            DMCHandler.construct(p)
            TestUtils.advanceTicks(2 * laid, false)
            DMCHandler(p).logout(p)
            assertEquals(listOf(6, 8, 10, 12), p.pack().filter { it > 0 }.sorted(), "$laid laid")
            assertFalse(p.savedData.activityData.isLostCannon, "$laid laid")
            TestUtils.advanceTicks(10, false)
            p.close()
        }
    }

    @Test fun theTicketExchangeBuysNothing() {
        if (Shops.shopsById.isEmpty()) Shops().startup()
        val p = player("ic-tickets", *Array(5) { Item(Items.COIF_1169) }, Item(Items.ARCHERY_TICKET_1464, 5000))
        val shop = Shops.shopsById[210]!!
        shop.openFor(p)
        shop.sell(p, 0, 5)
        assertEquals(5, p.has(Items.COIF_1169)); assertEquals(5000, p.has(Items.ARCHERY_TICKET_1464))
        shop.buy(p, shop.stock.indexOfFirst { it.itemId == Items.GREEN_DHIDE_BODY_1135 }, 1)
        assertEquals(1, p.has(Items.GREEN_DHIDE_BODY_1135)); assertEquals(2600, p.has(Items.ARCHERY_TICKET_1464))
    }

    @Test fun aScoreIsPaidOnce() {
        val p = player("ic-judge", Item(Items.ARCHERY_TICKET_1464, 1000))
        val judge = NPC(NPCs.COMPETITION_JUDGE_693)
        p.archeryTargets = 0; p.archeryTotal = 500
        val talk = RangingGuildPlugin().CompetitionJudge(p)
        talk.open(judge); talk.handle(0, 1)
        val paid = p.has(Items.ARCHERY_TICKET_1464) - 1000
        assertEquals(platform.scaling.Scaling.minigamePoints(50), paid)
        RangingGuildPlugin().CompetitionJudge(p).open(judge)
        assertEquals(1000 + paid, p.has(Items.ARCHERY_TICKET_1464))
    }

    private fun handIn(p: MockPlayer) = RomilyWeaklaxDialogue(p).let { it.open(NPC(NPCs.ROMILY_WEAKLAX_3205)); it.stage = 50; it.handle(0, 1) }

    @Test fun romilyPaysForThePiesAskedAndNoMore() {
        val p = player("ic-romily", *Array(8) { Item(Items.ADMIRAL_PIE_7198) })
        p.setAttribute("romily-weaklax:pie-assigned", Items.ADMIRAL_PIE_7198)
        p.setAttribute("romily-weaklax:pie-amt", 10)
        handIn(p) // 8 of 10
        assertEquals(8 * 387, p.has(Items.COINS_995)); assertEquals(2, p.getAttribute("romily-weaklax:pie-amt", 0))
        repeat(5) { p.inventory.add(Item(Items.ADMIRAL_PIE_7198)) }
        handIn(p) // the other 2
        assertEquals(10 * 387, p.has(Items.COINS_995)); assertEquals(3, p.has(Items.ADMIRAL_PIE_7198))
        assertNull(p.getAttribute<Int>("romily-weaklax:pie-amt"))
    }

    @Test fun theHousesCatFightsAsThePlayersDoes() {
        val pit = RatPits.Pit.VARROCK
        for (tactic in 0..4) repeat(4) { n ->
            val p = player("ic-rats-$tactic-$n", Item(Items.COINS_995, 1000))
            p.location = pit.landing
            p.familiarManager.summon(Item(Pets.CAT.grownItemId), true, false)
            RatPits.wager(p, pit, 100 + n, tactic)
            for (t in 0 until 10) if (RatPits.Match.of(p) == null) TestUtils.advanceTicks(1, false)
            val match = RatPits.Match.of(p)!!
            assertNull(match.b.player); assertEquals(tactic, match.b.tactic)
            TestUtils.advanceTicks(130, false)
            assertNull(RatPits.Match.of(p))
        }
    }

    @Test fun aStaffChangesColourOnlyWhereItStillIs() {
        val p = player("cp-raven", Item(14654))
        val clicked = p.inventory.get(0)
        p.inventory.replace(Item(Items.ABYSSAL_WHIP_4151), 0); p.inventory.replace(Item(14654), 1)
        content.item.StaffOfTheRaven().switchStaff(p, 14655, false, clicked)
        assertEquals(1, p.has(Items.ABYSSAL_WHIP_4151)); assertEquals(1, p.has(14654))
        content.item.StaffOfTheRaven().switchStaff(p, 14655, false, p.inventory.get(1))
        assertEquals(1, p.has(Items.ABYSSAL_WHIP_4151)); assertEquals(1, p.has(14655)); assertEquals(0, p.has(14654))
    }

    // ---- a spell and a chest ------------------------------------------------------------------------------------------

    @Test fun onlyPiesStillHeldAreBaked() {
        val runes = arrayOf(Item(Items.ASTRAL_RUNE_9075, 5), Item(Items.FIRE_RUNE_554, 25), Item(Items.WATER_RUNE_555, 20))
        val p = player("ic-pies", *runes, *Array(5) { Item(Items.RAW_ADMIRAL_PIE_7196) })
        p.skills.setStaticLevel(Skills.COOKING, 99); p.skills.setLevel(Skills.COOKING, 99)
        bake(p)
        TestUtils.advanceTicks(1, false)
        val baked = p.has(Items.ADMIRAL_PIE_7198)
        p.inventory.removeAll(Items.RAW_ADMIRAL_PIE_7196)
        TestUtils.advanceTicks(60, false)
        assertEquals(baked, p.has(Items.ADMIRAL_PIE_7198))

        val q = player("ic-pies2", *runes, *Array(5) { Item(Items.RAW_ADMIRAL_PIE_7196) })
        q.skills.setStaticLevel(Skills.COOKING, 99); q.skills.setLevel(Skills.COOKING, 99)
        bake(q)
        TestUtils.advanceTicks(60, false)
        assertEquals(5, q.has(Items.ADMIRAL_PIE_7198))
    }

    private fun bake(p: Player) = content.skill.magic.LunarListeners::class.java.getDeclaredMethod("bakePie", Player::class.java)
        .apply { isAccessible = true }.invoke(content.skill.magic.LunarListeners(), p)

    @Test fun thePartyChestGivesBackWhatItWasGiven() {
        val p = player("ic-party", Item(WORN, 1, 10), Item(WORN), Item(Items.FEATHER_314, 50))
        val chest = ChestViewer(p).container
        chest.addItem(0, 1); chest.addItem(2, 30)
        assertEquals(listOf(1000), p.inventory.toArray().filterNotNull().filter { it.id == WORN }.map { it.charge })
        assertEquals(20, p.has(Items.FEATHER_314)); assertEquals(30, chest.getAmount(Items.FEATHER_314))
        chest.takeItem(chest.getSlot(Item(WORN)), 1); chest.takeItem(chest.getSlot(Item(Items.FEATHER_314)), 30)
        assertEquals(listOf(10, 1000), p.inventory.toArray().filterNotNull().filter { it.id == WORN }.map { it.charge }.sorted())
        assertEquals(50, p.has(Items.FEATHER_314)); assertEquals(0, chest.itemCount())
    }

    // ---- an item's charge goes where the item goes --------------------------------------------------------------------

    private fun Container.charges(id: Int) = toArray().filterNotNull().filter { it.id == id && it.amount > 0 }.map { it.charge }.sorted()

    @Test fun whatAYakAnImpOrAServantTakesToTheBankIsAsWornThere() {
        ImpBoxListener().defineListeners()
        val p = yakOwner("ic-sent")
        p.inventory.add(Item(Items.WINTER_STORAGE_SCROLL_12435)); p.inventory.add(Item(Items.IMP_IN_A_BOX2_10027))
        fun sent(how: (Item) -> Unit) {
            p.inventory.add(Item(Items.SHARK_385, 1, 10))
            how(p.inventory.get(p.inventory.getSlot(Item(Items.SHARK_385))))
            assertEquals(0, p.has(Items.SHARK_385)); assertEquals(listOf(10), p.bank.charges(Items.SHARK_385))
            p.bank.clear()
        }
        sent { p.beast.executeSpecialMove(FamiliarSpecial(it, -1, -1, it)) }
        val imp = p.inventory.get(p.inventory.getSlot(Item(Items.IMP_IN_A_BOX2_10027)))
        sent { shark -> repeat(200) { if (p.has(Items.SHARK_385) > 0) InteractionListeners.run(shark, imp, IntType.ITEM, p) } } // it refuses one time in ten
        sent { ServantErrands.use(p, Servant(ServantType.BUTLER), it); p.dialogueInterpreter.actions.removeLast().handle(p, 2) }
    }

    @Test fun aLootingBagHoldsWhatIsWornAsWorn() {
        val p = player("ic-bag", Item(CollectorItems.LOOTING_BAG), Item(Items.SHARK_385, 1, 10))
        assertEquals(1, LootingBag.deposit(p, Items.SHARK_385))
        JSONObject().let { save -> CollectorsSave().savePlayer(p, save); CollectorsSave().parsePlayer(p, save) } // a relog
        LootingBag.bank(p)
        assertEquals(listOf(10), p.bank.charges(Items.SHARK_385))
    }

    @Test fun aGroupsStorageKeepsWornAndNewApart() {
        val storage = GroupIronman.Group("ic").storage
        storage.add(Item(Items.SHARK_385, 1, 10)); storage.add(Item(Items.SHARK_385))
        assertEquals(listOf(10, 1000), storage.charges(Items.SHARK_385))
    }

    @Test fun aFullBankLeavesInThePackWhatItHasNoSlotFor() {
        val p = player("ic-full", Item(Items.SHARK_385), Item(Items.SHARK_385, 1, 10))
        p.setAttribute("/save:academy:bank-placeholders", true)
        p.bank.add(Item(Items.SHARK_385)); p.bank.add(Item(Items.LOBSTER_379))
        p.bank.takeItem(1, 1) // its place waits for it
        for (slot in 2 until p.bank.capacity()) p.bank.replace(Item(Items.BUCKET_1925, 1, 2000 + slot), slot, false)
        p.bank.addItem(1, 1); p.bank.addItem(p.inventory.getSlot(Item(Items.LOBSTER_379)), 1)
        assertEquals(listOf(10, 1000), p.inventory.charges(Items.SHARK_385)); assertEquals(1, p.bank.getAmount(Items.LOBSTER_379))
        dumpContainer(p, p.inventory)
        assertEquals(listOf(10), p.inventory.charges(Items.SHARK_385))
        assertEquals(listOf(1000), p.bank.charges(Items.SHARK_385)); assertEquals(2, p.bank.getAmount(Items.SHARK_385))
    }

    @Test fun whatIsLeftOfAStackStaysAsItWas() {
        val p = player("ic-left")
        p.bank.add(Item(Items.SHARK_385, 5, 10))
        p.bank.remove(Item(Items.SHARK_385))
        assertEquals(listOf(10), p.bank.charges(Items.SHARK_385)); assertEquals(4, p.bank.getAmount(Items.SHARK_385))
    }
}
