package tests

import TestUtils
import content.skill.fletching.HeadlessArrowCraftScript
import content.skill.herblore.FinishedPotion
import content.skill.herblore.GenericPotion
import content.skill.herblore.HerblorePulse
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.global.Skillcape
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.world.map.Location
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import content.item.ItemOps
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.QuestPointCape
import content.skill.skillcapes.ScrollStore
import content.skill.SkillingItems
import content.skill.skillcapes.CapeEmote
import content.skill.skillcapes.SkillcapeFunctions
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** OSRS's skillcape functions (content.skill.skillcapes), the Summoning cape's scroll store and the Quest point cape's teleport. */
class SkillcapesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            // ItemOptionsTest defines the same listeners when it runs first in this JVM
            if (InteractionListeners.get(Items.ATTACK_CAPE_9747, IntType.ITEM.ordinal, "cyclopes") == null) {
                SkillcapeFunctions.Listener().defineListeners()
                MaxCape.Listener().defineListeners()
            }
        }
    }

    @Test fun capesAndTrimmedCapesMapToTheirSkill() {
        Assertions.assertEquals(Skills.STRENGTH, SkillcapeFunctions.skillOf(Items.STRENGTH_CAPE_9750))
        Assertions.assertEquals(Skills.STRENGTH, SkillcapeFunctions.skillOf(Items.STRENGTH_CAPET_9751))
        Assertions.assertEquals(-1, SkillcapeFunctions.skillOf(Items.STRENGTH_HOOD_9752))
        Assertions.assertEquals(Skills.SUMMONING, SkillcapeFunctions.skillOf(Items.SUMMONING_CAPET_12170))
    }

    @Test fun everyCapeHasTheMaxCapesKindOfMenu() {
        // the cache edit (server/tools/cache Edits.kt) and SkillcapeFunctions.options agree, for both cape versions: the same
        // options in the backpack as worn (less Boost), none left in the obj's own slots, each with its listener
        for (skill in Skillcape.SKILLCAPES.indices) for (id in listOf(Skillcape.SKILLCAPES[skill], Skillcape.SKILLCAPES[skill] + 1)) {
            val name = "$id ${ItemDefinition.forId(id).name}"
            val options = SkillcapeFunctions.options(skill).map { it.first }
            Assertions.assertEquals(options, ItemOps.options(id, ItemOps.BACKPACK), name)
            Assertions.assertEquals(listOf(null, null), ItemDefinition.forId(id).options.toList().subList(2, 4), name)
            Assertions.assertEquals(options.size, options.toSet().size, "$name: no duplicates")
            for (option in options) Assertions.assertNotNull(InteractionListeners.get(id, IntType.ITEM.ordinal, ItemOps.name(option)), "$name $option")
            Assertions.assertTrue(options.filter { "Teleport" in it }.all { it.startsWith("Teleport>") }, "$name: teleports in the sub-menu")
            Assertions.assertNotEquals(1, options.count { it.startsWith("Teleport>") }, "$name: one teleport is its own option, not a sub-menu")
        }
        Assertions.assertEquals(listOf("Boost", "Warriors' Guild", "Effect"), ItemOps.options(Items.STRENGTH_CAPE_9750, ItemOps.WORN))
    }

    @Test fun questPointCapeTeleportsToTheLegendsGuild() {
        Assertions.assertEquals("Teleport", ItemDefinition.forId(Items.QUEST_POINT_CAPE_9813).options[2])
        Assertions.assertFalse("Teleport" in ItemDefinition.forId(Items.QUEST_POINT_HOOD_9814).options.toList(), "OSRS's hood has none")
        QuestPointCape.Listener().defineListeners()
        for (option in listOf("teleport", "operate")) {
            val player = TestUtils.getMockPlayer("questcape-$option")
            player.location = Location.create(3222, 3218, 0)
            player.inventory.add(Item(Items.QUEST_POINT_CAPE_9813))
            InteractionListeners.run(Items.QUEST_POINT_CAPE_9813, IntType.ITEM, option, player, player.inventory[0])
            TestUtils.advanceTicks(10, false)
            Assertions.assertEquals(QuestPointCape.LEGENDS_GUILD, player.location, option)
        }
    }

    @Test fun boostRaisesTheSkillOneAboveItsLevelOnce() {
        val player = TestUtils.getMockPlayer("capeboost")
        player.skills.setStaticLevel(Skills.MINING, 99)
        player.skills.setLevel(Skills.MINING, 95)
        SkillcapeFunctions.boost(player, Skills.MINING)
        Assertions.assertEquals(95, player.skills.getLevel(Skills.MINING), "a lowered skill is not restored")
        player.skills.setLevel(Skills.MINING, 99)
        SkillcapeFunctions.boost(player, Skills.MINING)
        Assertions.assertEquals(100, player.skills.getLevel(Skills.MINING))
        SkillcapeFunctions.boost(player, Skills.MINING)
        Assertions.assertEquals(100, player.skills.getLevel(Skills.MINING))
        player.skills.setLevel(Skills.MINING, 105)
        SkillcapeFunctions.boost(player, Skills.MINING)
        Assertions.assertEquals(105, player.skills.getLevel(Skills.MINING), "a bigger boost is kept")
    }

    @Test fun wornCapeIsWhatTheHooksSee() {
        val player = TestUtils.getMockPlayer("capeworn")
        Assertions.assertFalse(SkillcapeFunctions.wears(player, Skills.COOKING))
        player.equipment.replace(Item(Items.COOKING_CAPET_9802), EquipmentContainer.SLOT_CAPE)
        Assertions.assertTrue(SkillcapeFunctions.wears(player, Skills.COOKING))
        Assertions.assertFalse(SkillcapeFunctions.wears(player, Skills.FISHING))
    }

    @Test fun storeTakesOnlyScrollsUpToAThousandEach() {
        val store = sortedMapOf<Int, Int>()
        Assertions.assertEquals(0, ScrollStore.deposit(store, Items.COINS_995, 10))
        Assertions.assertEquals(900, ScrollStore.deposit(store, Items.HOWL_SCROLL_12425, 900))
        Assertions.assertEquals(100, ScrollStore.deposit(store, Items.HOWL_SCROLL_12425, 500))
        Assertions.assertEquals(0, ScrollStore.deposit(store, Items.HOWL_SCROLL_12425, 1))
        Assertions.assertEquals(1000, ScrollStore.take(store, Items.HOWL_SCROLL_12425, Int.MAX_VALUE))
        Assertions.assertTrue(store.isEmpty())
        Assertions.assertTrue(Items.STEEL_OF_LEGENDS_SCROLL_12825 in ScrollStore.SCROLLS && Items.HOWL_SCROLL_12425 in ScrollStore.SCROLLS, "every scroll type")
    }

    @Test fun aNegativeAmountNeverReachesTheStore() {
        val store = sortedMapOf(Items.HOWL_SCROLL_12425 to 10)
        Assertions.assertEquals(0, ScrollStore.take(store, Items.HOWL_SCROLL_12425, -1_000_000))
        Assertions.assertEquals(10, store[Items.HOWL_SCROLL_12425], "a negative withdrawal adds nothing")
        // a typed (string) reply to a numeric prompt: zero and negatives stop before the prompt's callback
        val player = TestUtils.getMockPlayer("negativeprompt")
        val seen = ArrayList<Any>()
        for (reply in listOf<Any>("-1000000", "0", " -5", -3, "7")) core.net.packet.`in`.RunScript.processInput(player, reply) { seen.add(it) }
        Assertions.assertEquals(listOf<Any>(7), seen)
    }

    @Test fun fillMovesInventoryScrollsAndTheStoreIsSaved() {
        val player = TestUtils.getMockPlayer("scrollstore")
        player.inventory.add(Item(Items.HOWL_SCROLL_12425, 1200), Item(Items.LOBSTER_379, 1))
        ScrollStore.fill(player)
        Assertions.assertEquals(200, player.inventory.getAmount(Items.HOWL_SCROLL_12425))
        Assertions.assertEquals(1, player.inventory.getAmount(Items.LOBSTER_379))
        ScrollStore.withdraw(player, Items.HOWL_SCROLL_12425, 50)
        Assertions.assertEquals(250, player.inventory.getAmount(Items.HOWL_SCROLL_12425))
        val save = org.json.simple.JSONObject().also { ScrollStore.Save().savePlayer(player, it) }
        player.removeAttribute("academy:scroll-store")
        ScrollStore.Save().parsePlayer(player, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as org.json.simple.JSONObject)
        Assertions.assertEquals(mapOf(Items.HOWL_SCROLL_12425 to 950), ScrollStore.of(player).toMap())
    }

    @Test fun moreThanAPageOfScrollTypesEndsInMore() {
        val store = ScrollStore.SCROLLS.take(40).associateWith { 1 }.toSortedMap()
        val first = ScrollStore.page(store, 0)
        Assertions.assertEquals(ScrollStore.PAGE, first.size)
        Assertions.assertEquals(Items.MORE_10165, first.last()!!.id)
        Assertions.assertEquals(11, ScrollStore.page(store, 1).count { it != null && it.id != Items.MORE_10165 })
        Assertions.assertTrue(ScrollStore.page(store.headMap(ScrollStore.SCROLLS.elementAt(30)), 0).none { it?.id == Items.MORE_10165 })
    }

    @Test fun extraPassivesFollowTheWornCape() {
        val player = TestUtils.getMockPlayer("capepassives")
        Assertions.assertEquals(2, SkillcapeFunctions.tokens(player, 2), "no cape, no bonus")
        Assertions.assertEquals(0, SkillcapeFunctions.extra(player, Skills.HITPOINTS, 20, 0.1))
        player.equipment.replace(Item(Items.STRENGTH_CAPET_9751), EquipmentContainer.SLOT_CAPE)
        Assertions.assertEquals(3, SkillcapeFunctions.tokens(player, 2), "Warriors' Guild tokens half again")
        Assertions.assertEquals(100, SkillcapeFunctions.defenderOneIn(player, 100))
        player.equipment.replace(Item(MaxCape.CAPE), EquipmentContainer.SLOT_CAPE) // the Max cape has them all
        Assertions.assertEquals(50, SkillcapeFunctions.defenderOneIn(player, 100), "the defender twice as likely")
        Assertions.assertEquals(2, SkillcapeFunctions.extra(player, Skills.HITPOINTS, 20, 0.1), "a shark heals 10% more")
        Assertions.assertTrue(SkillcapeFunctions.chance(player, Skills.MINING, 100) && !SkillcapeFunctions.chance(player, Skills.MINING, 0))
        // through the engine: a shark eaten heals 20, and 22 with the cape
        player.skills.setStaticLevel(Skills.HITPOINTS, 99)
        player.skills.setLifepoints(10)
        content.data.consumables.Consumables.getConsumableById(Items.SHARK_385).consumable.consume(Item(Items.SHARK_385).also { player.inventory.add(it) }.let { player.inventory[0] }, player)
        Assertions.assertEquals(32, player.skills.lifepoints)
    }

    /** Effect swaps a cape's extra for its 2009scape perk and back; a Max cape keeps the extras; the combat perks are off where players fight. */
    @Test fun effectSwapsTheExtraForItsPerkAndBack() {
        val p = TestUtils.getMockPlayer("capeeffect")
        fun wear(id: Int) { p.equipment.replace(Item(id), EquipmentContainer.SLOT_CAPE); content.skill.skillcapes.SkillcapeEquipmentPlugin.updateCapePerks(p, p.equipment, EquipmentContainer.SLOT_CAPE) }
        val effect = SkillcapeFunctions.options(Skills.STRENGTH).first { it.first == "Effect" }.second
        val perk = content.skill.skillcapes.SkillcapePerks.FINE_ATTUNEMENT
        wear(Items.STRENGTH_CAPE_9750)
        Assertions.assertEquals(3, SkillcapeFunctions.tokens(p, 2))
        effect(p)
        Assertions.assertEquals(2, SkillcapeFunctions.tokens(p, 2), "the extra is off")
        Assertions.assertTrue(content.skill.skillcapes.SkillcapePerks.isActive(perk, p), "its perk is on, the world's switch off")
        p.skullManager.setWilderness(true)
        Assertions.assertFalse(content.skill.skillcapes.SkillcapePerks.isActive(perk, p), "not where players fight")
        p.skullManager.setWilderness(false)
        wear(MaxCape.CAPE)
        Assertions.assertEquals(3, SkillcapeFunctions.tokens(p, 2), "a Max cape keeps this world's extras")
        Assertions.assertFalse(content.skill.skillcapes.SkillcapePerks.isActive(perk, p))
        wear(Items.STRENGTH_CAPE_9750)
        effect(p)
        Assertions.assertEquals(3, SkillcapeFunctions.tokens(p, 2), "back to the extra")
        Assertions.assertFalse(content.skill.skillcapes.SkillcapePerks.isActive(perk, p))
        Assertions.assertFalse(Skills.FARMING in SkillcapeFunctions.SWAPPABLE, "no daily seeds from nothing (E1)")
    }

    @Test fun extraTeleportsGoWhereTheySay() {
        val trips = listOf(
            Triple(Skillcape.SKILLCAPES[Skills.AGILITY] + 1, "Gnome Course", SkillcapeFunctions.GNOME_COURSE),
            Triple(Skillcape.SKILLCAPES[Skills.SLAYER], "Slayer Tower", content.data.EnchantedJewellery.RING_OF_SLAYING.locations[1]),
            Triple(Skillcape.SKILLCAPES[Skills.COOKING], "Cooking Guild", SkillcapeFunctions.COOKING_GUILD),
            Triple(Skillcape.SKILLCAPES[Skills.ATTACK], "Cyclopes", SkillcapeFunctions.CYCLOPES),
            Triple(Skillcape.SKILLCAPES[Skills.RUNECRAFTING], "Wizards' Tower", SkillcapeFunctions.WIZARDS_TOWER),
            Triple(MaxCape.CAPE, "Mining Guild", SkillcapeFunctions.MINING_GUILD),
        )
        for ((cape, option, to) in trips) {
            val player = TestUtils.getMockPlayer("capetrip-$cape")
            player.location = Location.create(3222, 3218, 0)
            player.inventory.add(Item(cape))
            InteractionListeners.run(cape, IntType.ITEM, option, player, player.inventory[0])
            TestUtils.advanceTicks(10, false)
            Assertions.assertEquals(to, player.location, "$cape $option")
        }
    }

    @Test fun dailyEffectsWorkOnceADay() {
        val player = TestUtils.getMockPlayer("capedaily")
        player.skills.setStaticLevel(Skills.PRAYER, 99)
        player.skills.setStaticLevel(Skills.SUMMONING, 99)
        player.equipment.replace(Item(Items.PRAYER_CAPE_9759), EquipmentContainer.SLOT_CAPE)
        val restore = { player.skills.prayerPoints = 1.0; InteractionListeners.run(Items.PRAYER_CAPE_9759, IntType.ITEM, "Restore", player, player.equipment[EquipmentContainer.SLOT_CAPE]) }
        restore()
        Assertions.assertEquals(99.0, player.skills.prayerPoints)
        restore()
        Assertions.assertEquals(1.0, player.skills.prayerPoints, "once a day")
        player.setAttribute("/save:academy:prayer-cape-restored", platform.clock.GameClock.localDate().minusDays(1).toString())
        restore()
        Assertions.assertEquals(99.0, player.skills.prayerPoints, "again the next day")

        player.inventory.add(Item(Items.SUMMONING_CAPE_12169))
        player.skills.setLevel(Skills.SUMMONING, 10)
        InteractionListeners.run(Items.SUMMONING_CAPE_12169, IntType.ITEM, "Renew", player, player.inventory[0])
        Assertions.assertEquals(99, player.skills.getLevel(Skills.SUMMONING))
        player.skills.setLevel(Skills.SUMMONING, 10)
        InteractionListeners.run(Items.SUMMONING_CAPE_12169, IntType.ITEM, "Renew", player, player.inventory[0])
        Assertions.assertEquals(10, player.skills.getLevel(Skills.SUMMONING), "once a day")
    }

    @Test fun herbloreCapeCarriedKeepsTheSecondary() = TestUtils.getMockPlayer("herblore-cape-save").use { p ->
        val potion = GenericPotion.transform(FinishedPotion.ATTACK_POTION)
        p.inventory.add(Item(Items.HERBLORE_CAPE_9774), potion.base, potion.ingredient)
        SkillcapeFunctions.saveRoll = { 0 }
        try {
            HerblorePulse(p, potion.base, 1, potion).handleFinished()
        } finally {
            SkillcapeFunctions.saveRoll = { core.tools.RandomFunction.random(100) }
        }
        Assertions.assertEquals(0, p.inventory.getAmount(potion.base.id), "the potion was made")
        Assertions.assertEquals(1, p.inventory.getAmount(Items.EYE_OF_NEWT_221), "the eye of newt kept")
    }

    @Test fun fletchingCapeKeepsTheFeathers() = TestUtils.getMockPlayer("fletching-cape-save").use { p ->
        p.inventory.add(Item(Items.FLETCHING_CAPE_9783), Item(Items.ARROW_SHAFT_52, 15), Item(Items.FEATHER_314, 15))
        SkillcapeFunctions.saveRoll = { 0 }
        try {
            HeadlessArrowCraftScript(p, Items.FEATHER_314, 1).invoke()
            TestUtils.advanceTicks(5, false)
        } finally {
            SkillcapeFunctions.saveRoll = { core.tools.RandomFunction.random(100) }
        }
        Assertions.assertEquals(15, p.inventory.getAmount(Items.HEADLESS_ARROW_53))
        Assertions.assertEquals(15, p.inventory.getAmount(Items.FEATHER_314), "every feather kept on a forced roll")
    }

    /** The animation the Skillcape emote button (Emotes.SKILLCAPE, button 39) plays wearing [cape], or null. */
    private fun capeEmote(player: Player, cape: Int): Int? {
        player.equipment.replace(Item(cape), EquipmentContainer.SLOT_CAPE)
        Emotes.handle(player, Emotes.SKILLCAPE.buttonId)
        return animation(player)
    }

    private fun animation(player: Player): Int? =
        player.updateMasks.academyFlags().firstOrNull { it.first == EntityFlag.Animate }?.let { (it.second as Animation).id }

    @Test fun everySkillcapeAndItsTrimmedOnePlayItsEmote() {
        for (cape in Skillcape.SKILLCAPES.flatMap { listOf(it, it + 1) } + Items.QUEST_POINT_CAPE_9813) TestUtils.getMockPlayer("capeemote-$cape").use { p ->
            Assertions.assertNotNull(capeEmote(p, cape), "$cape ${ItemDefinition.forId(cape).name}")
        }
        TestUtils.getMockPlayer("capeemote-attack").use { Assertions.assertEquals(4959, capeEmote(it, Items.ATTACK_CAPE_9747)) }
        TestUtils.getMockPlayer("capeemote-attackt").use { Assertions.assertEquals(4959, capeEmote(it, Items.ATTACK_CAPET_9748)) }
    }

    @Test fun maxCapesPlayTheMontage() {
        for (cape in MaxCape.CAPES) TestUtils.getMockPlayer("maxemote-$cape").use { p ->
            Assertions.assertEquals(CapeEmote.MONTAGE[0].second, capeEmote(p, cape), "$cape")
            val played = mutableListOf(p.animator.animation.id)
            repeat(CapeEmote.MONTAGE.size * CapeEmote.STEP + 1) {
                TestUtils.advanceTicks(1, false)
                p.animator.animation.id.let { if (it != played.last()) played.add(it) }
            }
            Assertions.assertEquals(CapeEmote.MONTAGE.map { it.second } + -1, played, "$cape")
        }
    }

    @Test fun skillingMastersCapePlaysTheWoodcuttingEmote() {
        for (cape in listOf(SkillingItems.CAPE, SkillingItems.CAPE_TRIMMED)) TestUtils.getMockPlayer("skillemote-$cape").use { p ->
            Assertions.assertEquals(4957, capeEmote(p, cape), "$cape")
        }
    }
}
