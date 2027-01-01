package tests

import MockSession
import TestUtils
import core.api.getAttribute
import core.api.openDialogue
import core.api.setAttribute
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.RangeSwingHandler
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.system.config.ItemConfigParser
import core.game.system.config.RangedConfigLoader
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import content.boss.nex.FrozenDoor
import content.boss.nex.NexFight
import content.boss.nex.NexIds
import content.boss.nex.NexItems
import content.boss.nex.NexLoot
import content.boss.nex.Prison
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Nex and The Frozen Door (content.boss.nex). The cache must hold server/tools/cache Edits.kt (`just cache-edit`). */
class NexTest {
    companion object { init { TestUtils.preTestSetup(); NexItems.configure(); Prison.configure() } }

    @Test fun keyPiecesComeOnlyAfterTheLetterIsRead() {
        val player = TestUtils.getMockPlayer("nex-pieces")
        val graardor = NPC(6260, Location.create(2870, 5360, 2))
        GroundItemManager.getItems().clear()
        FrozenDoor.generalKilled(player, graardor)
        assertTrue(GroundItemManager.getItems().none { it.id == NexIds.PIECE_BANDOS })
        setAttribute(player, NexIds.ATTR_LETTER, 2)
        FrozenDoor.generalKilled(player, graardor)
        assertEquals(1, GroundItemManager.getItems().count { it.id == NexIds.PIECE_BANDOS })
        player.inventory.add(Item(NexIds.PIECE_BANDOS))
        GroundItemManager.getItems().clear()
        FrozenDoor.generalKilled(player, graardor)
        assertTrue(GroundItemManager.getItems().isEmpty()) // one piece each
    }

    @Test fun theMessengerWaitsTillATalkIsOver() {
        val player = TestUtils.getMockPlayer("nex-messenger")
        core.api.setQuestStage(player, content.data.Quests.DESERT_TREASURE, 100)
        assertTrue(FrozenDoor.owesLetter(player))
        core.api.sendNPCDialogue(player, 0, "A long story.")
        val talk = player.interfaceManager.chatbox
        FrozenDoor.scheduleMessenger(player)
        TestUtils.advanceTicks(60, false)
        assertTrue(player.interfaceManager.chatbox === talk, "still in their talk")
        assertFalse(player.inventory.contains(NexIds.LETTER, 1))
        player.interfaceManager.closeChatbox()
        player.setAttribute("combat-time", platform.clock.GameClock.millis() + 600_000)
        TestUtils.advanceTicks(5, false)
        assertFalse(player.inventory.contains(NexIds.LETTER, 1), "nor in a fight")
        player.removeAttribute("combat-time")
        TestUtils.advanceTicks(2, false)
        assertTrue(player.inventory.contains(NexIds.LETTER, 1), "and then he comes")
    }

    @Test fun fourPiecesAssembleTheKey() {
        val player = TestUtils.getMockPlayer("nex-assemble")
        NexIds.PIECES.dropLast(1).forEach { player.inventory.add(Item(it)) }
        NexItems.assemble(player)
        assertFalse(player.inventory.contains(NexIds.FROZEN_KEY, 1))
        player.inventory.add(Item(NexIds.PIECES.last()))
        NexItems.assemble(player)
        assertTrue(player.inventory.contains(NexIds.FROZEN_KEY, 1))
        assertTrue(NexIds.PIECES.none { player.inventory.contains(it, 1) })
    }

    @Test fun theKeyOpensTheDoorForGood() {
        val player = TestUtils.getMockPlayer("nex-door")
        player.inventory.add(Item(NexIds.FROZEN_KEY))
        FrozenDoor.openFromDungeon(player)
        player.pulseManager.clear() // a monster's hit as the key turns
        TestUtils.advanceTicks(3, false)
        assertEquals(NexIds.ARRIVAL, player.properties.teleportLocation ?: player.location)
        assertTrue(NexIds.doorOpen(player))
        assertFalse(player.inventory.contains(NexIds.FROZEN_KEY, 1))
    }

    @Test fun aNewcomerReachesAshuelotAndGoesNoFurtherUntilHeardOut() {
        val player = TestUtils.getMockPlayer("nex-ashuelot")
        val path = Pathfinder.find(NexIds.ARRIVAL, Prison.ASHUELOT_DOOR).points.map { Location.create(it.x, it.y, 0) }
        assertTrue(path.isNotEmpty())
        assertTrue(path.filter { it != Prison.ASHUELOT_DOOR }.all { Prison.Zone.move(player, NexIds.ARRIVAL, it) }, "to his side: $path")
        val inside = NexIds.ASHUELOT_SPOT
        val warrior = NPC(NexIds.SPIRITUAL_WARRIOR, NexIds.ARRIVAL)
        assertFalse(Prison.Followers().canSelectTarget(warrior, player), "an attack would close the talk")
        assertFalse(Prison.Zone.move(player, NexIds.ARRIVAL, inside))
        openDialogue(player, Prison.AshuelotDialogue(), NPC(NexIds.ASHUELOT, Prison.ASHUELOT_DOOR))
        repeat(40) { player.dialogueInterpreter.dialogue?.let { player.dialogueInterpreter.handle(0, 0) } }
        assertTrue(getAttribute(player, NexIds.ATTR_MET, false), "his story ends and the miniquest with it")
        assertTrue(Prison.Zone.move(player, NexIds.ARRIVAL, inside))
        assertTrue(Prison.Followers().canSelectTarget(warrior, player))
    }

    @Test fun essenceIsOsrssAndZarosianGearAddsToIt() {
        assertEquals(2, Prison.essence(NexIds.SPIRITUAL_WARRIOR))
        assertEquals(5, Prison.essence(NexIds.SPIRITUAL_MAGE))
        assertEquals(3, Prison.essence(NexIds.BLOOD_REAVER))
        assertEquals(1, Prison.bonusEssence(5))
        assertEquals(0, Prison.bonusEssence(0))
        val player = TestUtils.getMockPlayer("nex-essence")
        Prison.addEssence(player, 7)
        assertEquals(7, getAttribute(player, NexIds.ATTR_KC, 0))
    }

    @Test fun phasesEndAtEachFifth() {
        assertEquals(listOf(2720, 2040, 1360, 680, 0), NexFight.Phase.values().map { it.threshold })
        assertEquals(listOf(NexIds.FUMUS, NexIds.UMBRA, NexIds.CRUOR, NexIds.GLACIES), NexFight.Phase.values().dropLast(1).map { it.mage })
    }

    /** A ruby bolt sets its own hit after the swing's was held at the line, and a recoil is no swing at all. */
    @Test fun nothingHurtsNexBelowAPhasesLine() {
        val nex = NPC(NexIds.NEX, NexIds.CENTRE).also { it.behavior = content.boss.nex.NexBehavior() }; val line = NexFight.phase.threshold
        TestUtils.getMockPlayer("nexline").use { p ->
            nex.skills.lifepoints = line + 30
            nex.impactHandler.handleImpact(p, 100, core.game.node.entity.combat.CombatStyle.RANGE)
            assertEquals(line, nex.skills.lifepoints)
            nex.impactHandler.manualHit(p, 10, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            assertEquals(line, nex.skills.lifepoints)
        }
    }

    /** She shields herself at the line whatever brought her to it; short of it she doesn't. */
    @Test fun aRecoilToThePhasesLineShieldsNex() {
        NexFight.reset()
        val nex = NPC(NexIds.NEX, NexIds.CENTRE).also { it.behavior = content.boss.nex.NexBehavior() }
        TestUtils.getMockPlayer("nexrecoil").use { p ->
            fun recoil(hit: Int) = nex.impactHandler.manualHit(p, hit, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            nex.skills.lifepoints = NexFight.phase.threshold + 30
            recoil(29)
            assertFalse(NexFight.shielded, "a point above the line")
            recoil(10)
            assertTrue(NexFight.shielded, "at the line")
        }
        NexFight.reset()
    }

    @Test fun uniquesAreEarnedGearAndTradeable() {
        repeat(200) { assertTrue(NexLoot.unique() in NexLoot.UNIQUES.map { it.first }) }
        for ((id, _) in NexLoot.UNIQUES) assertTrue(ItemDefinition.forId(id).getConfiguration(ItemConfigParser.TRADEABLE, false), "$id tradeable")
        assertEquals(80, (ItemDefinition.forId(NexIds.TORVA_BODY).getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS) ?: emptyMap())[Skills.DEFENCE])
        assertFalse(ItemDefinition.forId(NexIds.FROZEN_KEY).getConfiguration(ItemConfigParser.TRADEABLE, true))
    }

    /** The world loads the ranged configs after the content (ConfigParser.postPlugin), so a copy
     *  of the rune crossbow's made while the content loaded found nothing, and the crossbow fired nothing. */
    @Test fun theZaryteCrossbowFiresBoltsWhateverLoadsFirst() {
        RangeWeapon.getRangeWeapons().remove(NexIds.ZARYTE_CROSSBOW)
        RangedConfigLoader().load()
        val zaryte = RangeWeapon.get(NexIds.ZARYTE_CROSSBOW)!!
        for (bolt in listOf(9144, 9244, 9245, 4740)) assertEquals(bolt != 4740, bolt in zaryte.ammunition, "$bolt") // no bolt racks
        TestUtils.getMockPlayer("nex-zaryte").use { player ->
            player.equipment.replace(Item(NexIds.ZARYTE_CROSSBOW), EquipmentContainer.SLOT_WEAPON)
            player.equipment.replace(Item(9244, 30), EquipmentContainer.SLOT_ARROWS)
            val state = BattleState(player, player)
            RangeSwingHandler().configureRangeData(player, state)
            assertTrue(RangeSwingHandler.hasAmmo(player, state))
            assertEquals(9244, state.ammunition.itemId)
        }
    }

    @Test fun zarosianGearIsCounted() {
        val player = TestUtils.getMockPlayer("nex-zarosian")
        assertEquals(0, Prison.zarosianWorn(player))
        player.equipment.replace(Item(NexIds.TORVA_HELM), 0)
        player.equipment.replace(Item(4675), 3)
        assertEquals(2, Prison.zarosianWorn(player))
    }

    @Test fun nexsHitsCryOnlyWhenTheyHurt() {
        TestUtils.getMockPlayer("nex-sounds").use { p ->
            p.location = Location.create(2925, 5203, 0)
            p.properties.isRetaliating = false
            for (i in 0..23) p.skills.setStaticLevel(i, 99)
            TestUtils.advanceTicks(2, false)
            fun sounds(): List<Int> {
                core.net.packet.PacketWriteQueue.flush()
                val got = (p.session as MockSession).receivedPackets
                return got.map { it.payload }.filter { it.size == 6 && (it[0].toInt() and 0xff) == 172 }.map { ((it[1].toInt() and 0xff) shl 8) or (it[2].toInt() and 0xff) }.also { got.clear() }
            }
            sounds(); repeat(80) { core.api.playHurtAudio(p) } // one of four at random: all of them heard
            val cries = sounds().toSet()
            assertTrue(cries.isNotEmpty())
            val nex = NPC(NexIds.NEX, p.location.transform(1, 0, 0))
            for (style in core.game.node.entity.combat.CombatStyle.values()) for (delay in 0..2) {
                fun hit(max: Int): Pair<Int, List<Int>> {
                    p.skills.lifepoints = 99; sounds()
                    val d = NexFight.hit(nex, p, max, style, 0.0, delay, accuracy = false)
                    TestUtils.advanceTicks(delay + 1, false)
                    return d to sounds()
                }
                hit(0).let { (d, heard) -> assertEquals(0, d); assertTrue(heard.none { it in cries }, "$style $delay: $heard") }
                repeat(5) { hit(40).let { (d, heard) -> assertEquals(if (d > 0) 1 else 0, heard.count { it in cries }, "$style $delay, $d: $heard") } }
            }
            // and her swing itself leaves the combat's own cry out
            nex.init()
            val state = BattleState(nex, p)
            try { content.boss.nex.NexSwing.swing(nex, p, state) } finally { nex.clear() }
            assertEquals(0, state.estimatedHit)
        }
    }

    @Test fun aTeamFightsNexTogether() {
        core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance())
        val nex = NPC(NexIds.NEX, NexIds.CENTRE)
        val (first, second) = listOf("nexone", "nextwo").map { TestUtils.getMockPlayer(it) }
        fun secondMayAttackAt(at: Location): Boolean {
            for (e in listOf(nex, first, second)) { e.location = at; e.zoneMonitor.updateLocation(at) }
            nex.setAttribute("combat-time", platform.clock.GameClock.millis() + 10_000L); nex.setAttribute("combat-attacker", first)
            return core.game.world.map.zone.MapZone.checkMulti(second, nex, true)
        }
        assertFalse(secondMayAttackAt(Location.create(3222, 3218, 0)), "in single combat she is the first player's")
        assertTrue(secondMayAttackAt(NexIds.CENTRE), "in her chamber a second player attacks her too")
    }

    /** OSRS: "Ironmen are eligible for drops from Nex when defeating it alongside other players." */
    @Test fun anIronmanWhoHitHerHardestCostsNobodyTheirShare() {
        val iron = TestUtils.getMockPlayer("nexiron", core.game.node.entity.player.link.IronmanMode.STANDARD); val mate = TestUtils.getMockPlayer("nexmate")
        val nex = NPC(NexIds.NEX, NexIds.CENTRE).also { it.behavior = content.boss.nex.NexBehavior() } // as ClassScanner registers it
        try {
            nex.impactHandler.playerImpactLog[iron.details.uid] = 2000
            nex.impactHandler.playerImpactLog[mate.details.uid] = 1400
            GroundItemManager.getItems().clear()
            nex.handleDrops(iron, iron)
            for (p in listOf(iron, mate)) assertTrue(GroundItemManager.getItems().any { it.dropper === p }, "${p.name}'s share")
        } finally { GroundItemManager.getItems().clear(); iron.close(); mate.close() }
    }

    @Test fun aDeathToNexLeavesTheGraveInTheSafeRoom() {
        TestUtils.getMockPlayer("nexgrave").use { p ->
            fun grave(at: Location) = core.game.node.entity.combat.graves.GraveController.graveLocation(p, at)
            for (at in listOf(NexIds.CENTRE, NexIds.ALTAR_SPOT, Location.create(2933, 5212, 0))) assertEquals(NexIds.ALTAR_EXIT, grave(at), "$at")
            assertTrue(NexIds.SAFE_ROOM.insideBorder(NexIds.ALTAR_EXIT), "west of the barrier, so no essence is asked")
            val corridor = Location.create(2885, 5225, 0)
            assertEquals(corridor, grave(corridor), "elsewhere in the prison it stands where they fell")
        }
    }

    @Test fun thePrisonIsOsrsMapWithItsBarrierAndAltarWhereTheContentLooks() {
        core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(11601))
        assertEquals(NexIds.BARRIER, core.game.world.map.RegionManager.getObject(2909, 5202, 0)?.id, "the ancient barrier, the lobby's east wall")
        assertEquals(NexIds.ALTAR, core.game.world.map.RegionManager.getObject(2939, 5202, 0)?.id, "the altar, the chamber's east end")
        for (at in listOf(NexIds.ARRIVAL, NexIds.ASHUELOT_SPOT, NexIds.ALTAR_EXIT, NexIds.NEX_SPAWN, NexIds.CENTRE) + NexIds.MAGE_SPOTS.values)
            assertTrue(core.game.world.map.RegionManager.isTeleportPermitted(at), "$at is floor")
    }
}
