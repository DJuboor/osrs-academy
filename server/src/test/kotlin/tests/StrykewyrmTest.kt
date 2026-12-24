package tests

import MockPlayer
import TestUtils
import content.data.Quests
import content.quest.taleofthemuspah.MuspahCave
import content.quest.taleofthemuspah.MuspahListeners
import content.quest.taleofthemuspah.TaleOfTheMuspah
import content.skill.magic.FireSpell
import content.skill.magic.IceSpells
import content.skill.slayer.Capability
import content.skill.slayer.FullSlayerHelmet
import content.skill.slayer.IceStrykewyrmCave
import content.skill.slayer.Master
import content.skill.slayer.SlayerEquipmentFlags
import content.skill.slayer.SlayerItems
import content.skill.slayer.SlayerManager
import content.skill.slayer.Strykewyrms
import content.skill.slayer.Tasks
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.system.config.NPCSpawner
import core.cache.def.impl.NPCDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** February 2010's strykewyrms, their cave off the Muspah's and the full slayer helmet (content.skill.slayer.Strykewyrms, IceStrykewyrmCave, FullSlayerHelmet). */
class StrykewyrmTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            Strykewyrms().also { it.defineListeners(); NPCBehavior.register(it.ids, it) } // as ClassScanner does
            FullSlayerHelmet().defineListeners()
            IceStrykewyrmCave().defineListeners()
            MuspahListeners().defineListeners()
        }
        val FIELD: Location = Location.create(2972, 3530, 0) // open field
        const val DESERT_WYRM = Strykewyrms.DESERT_MOUND + 1
        const val STAFF_OF_LIGHT = 16329
    }

    private fun slayer(name: String, task: Tasks?): MockPlayer = TestUtils.getMockPlayer(name).also { p ->
        p.setAttribute("slayer-manager", SlayerManager(p))
        p.skills.setStaticLevel(Skills.SLAYER, 99); p.skills.setLevel(Skills.SLAYER, 99)
        p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 99
        if (task != null) SlayerManager.getInstance(p).also { it.task = task; it.amount = 100 }
        p.location = FIELD.transform(1, -1, 0)
    }

    private fun mound(id: Int = Strykewyrms.DESERT_MOUND): NPC = NPC.create(id, FIELD).also { it.isWalks = false; it.isRespawn = false; it.init() }

    @Test fun investigatingOnTaskBringsTheWyrmUpToFightAndOffTaskOnlyAThink() {
        val mound = mound()
        val off = slayer("wyrm-off", Tasks.ABYSSAL_DEMONS)
        val on = slayer("wyrm-on", Tasks.DESERT_STRYKEWYRMS)
        try {
            InteractionListeners.run(mound.id, IntType.NPC, "investigate", off, mound)
            TestUtils.advanceTicks(5, false)
            assertEquals(Strykewyrms.DESERT_MOUND, mound.id, "nothing comes up off task")
            assertFalse(mound.isAttackable(off, CombatStyle.MELEE, false))

            InteractionListeners.run(mound.id, IntType.NPC, "investigate", on, mound)
            assertEquals(Strykewyrms.DESERT_MOUND, mound.id)
            TestUtils.advanceTicks(3, false)
            assertEquals(DESERT_WYRM, mound.id, "bursts out two ticks after the stomp")
            assertEquals(120, mound.skills.lifepoints, "at 2010's 1200 life points")
            TestUtils.advanceTicks(3, false)
            assertEquals(on, mound.properties.combatPulse.getVictim(), "turns on its investigator")
            assertFalse(mound.isAttackable(off, CombatStyle.MELEE, false), "only a player on the task fights one")
            assertTrue(mound.isAttackable(on, CombatStyle.MELEE, false))
        } finally {
            off.close(); on.close(); mound.clear()
        }
    }

    @Test fun aKilledWyrmCountsOffTheTaskAndItsMoundComesBackAtRespawn() {
        val mound = mound()
        val p = slayer("wyrm-kill", null)
        SlayerManager().login(p)
        SlayerManager.getInstance(p).also { it.task = Tasks.DESERT_STRYKEWYRMS; it.amount = 10 }
        try {
            InteractionListeners.run(mound.id, IntType.NPC, "investigate", p, mound)
            TestUtils.advanceTicks(3, false)
            mound.skills.lifepoints = 0; mound.commenceDeath(p); mound.finalizeDeath(p)
            assertEquals(9, SlayerManager.getInstance(p).amount, "the kill counts off the task")
            mound.behavior.onRespawn(mound)
            assertEquals(Strykewyrms.DESERT_MOUND, mound.id, "a mound again once it respawns")
        } finally {
            p.close(); mound.clear()
        }
    }

    @Test fun aWyrmKilledAsItBurrowsStillCountsAsTheWyrm() {
        for (tunnelling in listOf(false, true)) {
            val mound = mound()
            val p = slayer("wyrm-dig-$tunnelling", null)
            SlayerManager().login(p)
            SlayerManager.getInstance(p).also { it.task = Tasks.DESERT_STRYKEWYRMS; it.amount = 10 }
            try {
                InteractionListeners.run(mound.id, IntType.NPC, "investigate", p, mound)
                TestUtils.advanceTicks(3, false)
                Strykewyrms.dig(mound, p, Strykewyrms.kind(mound.id)!!)
                TestUtils.advanceTicks(if (tunnelling) Strykewyrms.BURROW_TICKS + 1 else 1, false)
                assertEquals(if (tunnelling) Strykewyrms.DESERT_MOUND else DESERT_WYRM, mound.id)
                mound.skills.lifepoints = 0
                core.game.node.entity.combat.DeathTask.startDeath(mound, p)
                TestUtils.advanceTicks(20, false)
                assertEquals(DESERT_WYRM, mound.id, "it dies as the wyrm")
                assertEquals(9, SlayerManager.getInstance(p).amount, "the kill counts off the task")
            } finally {
                p.close(); mound.clear()
            }
        }
    }

    @Test fun aWyrmLeftAloneBurrowsBackHealed() {
        val mound = mound()
        val p = slayer("wyrm-left", Tasks.DESERT_STRYKEWYRMS)
        try {
            InteractionListeners.run(mound.id, IntType.NPC, "investigate", p, mound)
            TestUtils.advanceTicks(5, false)
            mound.properties.combatPulse.stop(); p.properties.combatPulse.stop()
            mound.skills.lifepoints = 50
            p.location = FIELD.transform(30, 30, 0)
            p.removeAttribute("combat-time"); mound.removeAttribute("combat-time")
            TestUtils.advanceTicks(Strykewyrms.IDLE_BURROW + 4, false)
            assertEquals(Strykewyrms.DESERT_MOUND, mound.id)
            assertEquals(mound.skills.maximumLifepoints, mound.skills.lifepoints)
        } finally {
            p.close(); mound.clear()
        }
    }

    @Test fun theDesertWyrmTunnelsUpUnderItsTargetForThirtyTwiceUnlessTheyMove() {
        for (move in listOf(false, true)) {
            val wyrm = mound().also { it.transform(DESERT_WYRM); it.fullRestore() }
            val p = slayer("wyrm-dig-$move", Tasks.DESERT_STRYKEWYRMS)
            p.location = FIELD.transform(5, 0, 0)
            try {
                assertTrue(Strykewyrms.clearAround(p.location))
                Strykewyrms.dig(wyrm, p, Strykewyrms.kind(wyrm.id)!!)
                TestUtils.advanceTicks(2, false)
                assertFalse(wyrm.isAttackable(p, CombatStyle.MELEE, false), "under ground")
                if (move) p.location = p.location.transform(3, 0, 0)
                var ticks = 0
                while (wyrm.id == DESERT_WYRM && ticks++ < 4) TestUtils.advanceTicks(1, false)
                assertEquals(Strykewyrms.DESERT_MOUND, wyrm.id, "tunnelling as its mound")
                while (wyrm.id != DESERT_WYRM && ticks++ < 16) TestUtils.advanceTicks(1, false)
                assertEquals(DESERT_WYRM, wyrm.id, "back up")
                TestUtils.advanceTicks(1, false) // the sand's second burst; the wyrm's next swing is three ticks off
                assertEquals(p.location.transform(if (move) -4 else -1, -1, 0), wyrm.location, "centred where they stood")
                assertEquals(if (move) 99 else 99 - 2 * Strykewyrms.DIG_HIT, p.skills.lifepoints)
            } finally {
                p.close(); wyrm.clear()
            }
        }
    }

    @Test fun theTasksAreTheMastersOf2010() {
        assertEquals(listOf(Master.SUMONA, Master.DURADEL), Master.values().filter { m -> m.tasks.any { it.task == Tasks.DESERT_STRYKEWYRMS } })
        assertEquals(listOf(Master.CHAELDAR, Master.SUMONA, Master.DURADEL), Master.values().filter { m -> m.tasks.any { it.task == Tasks.JUNGLE_STRYKEWYRMS } })
        assertEquals(77, Tasks.DESERT_STRYKEWYRMS.levelReq); assertEquals(73, Tasks.JUNGLE_STRYKEWYRMS.levelReq)
        assertEquals(Tasks.DESERT_STRYKEWYRMS, Tasks.forId(DESERT_WYRM))
        assertEquals("Jungle strykewyrm", Tasks.JUNGLE_STRYKEWYRMS.getName())
    }

    @Test fun theSpawnsStandOnOpenGroundAndTheWyrmsDropTheirHelmetPiece() {
        for (n in NPC_SPAWNS) assertFalse(RegionManager.isClipped(n.location), "${n.id} at ${n.location}")
        assertEquals(12, NPC_SPAWNS.count { it.id == Strykewyrms.DESERT_MOUND })
        assertEquals(14, NPC_SPAWNS.count { it.id == Strykewyrms.JUNGLE_MOUND })
        assertTrue(hasItem(DESERT_WYRM, FullSlayerHelmet.FOCUS_SIGHT))
        assertTrue(hasItem(Strykewyrms.JUNGLE_MOUND + 1, FullSlayerHelmet.HEXCREST))
        assertEquals("Desert strykewyrm", NPCDefinition.forId(DESERT_WYRM).name)
        assertEquals(3, NPCDefinition.forId(DESERT_WYRM).size)
    }

    @Test fun theThreePartsMakeTheFullHelmetWhichIsASlayerHelmetAndBack() {
        val p = slayer("full-helm", null)
        try {
            p.inventory.add(Item(Items.SLAYER_HELMET_13263), Item(FullSlayerHelmet.HEXCREST))
            assertTrue(FullSlayerHelmet.combine(p, FullSlayerHelmet.HEXCREST, Items.SLAYER_HELMET_13263))
            assertEquals(1, p.inventory.getAmount(Items.SLAYER_HELMET_13263), "not without the focus sight")
            p.inventory.add(Item(FullSlayerHelmet.FOCUS_SIGHT))
            FullSlayerHelmet.combine(p, FullSlayerHelmet.FOCUS_SIGHT, FullSlayerHelmet.HEXCREST)
            assertEquals(1, p.inventory.getAmount(FullSlayerHelmet.FULL[0]))
            assertTrue(FullSlayerHelmet.PARTS.none { p.inventory.contains(it, 1) })
            assertTrue(FullSlayerHelmet.FULL.all { it in SlayerItems.HELMETS })
            FullSlayerHelmet.disassemble(p)
            assertTrue(FullSlayerHelmet.PARTS.all { p.inventory.contains(it, 1) })
        } finally {
            p.close()
        }
    }

    @Test fun theHexcrestAndFocusSightAddFifteenPercentOnTaskOnly() {
        val wyrm = mound(Strykewyrms.JUNGLE_MOUND).also { it.transform(Strykewyrms.JUNGLE_MOUND + 1); it.fullRestore() }
        val p = slayer("hexcrest", Tasks.JUNGLE_STRYKEWYRMS)
        try {
            p.equipment.replace(Item(FullSlayerHelmet.HEXCREST), core.game.container.impl.EquipmentContainer.SLOT_HAT)
            p.attack(wyrm)
            assertEquals(1.15, SlayerEquipmentFlags.magicDamageBonus(p))
            assertEquals(1.0, SlayerEquipmentFlags.rangedBonus(p))
            p.equipment.replace(Item(FullSlayerHelmet.FOCUS_SIGHT), core.game.container.impl.EquipmentContainer.SLOT_HAT)
            assertEquals(1.15, SlayerEquipmentFlags.rangedBonus(p))
            assertEquals(1.0, SlayerEquipmentFlags.magicDamageBonus(p))
            SlayerManager.getInstance(p).task = Tasks.ABYSSAL_DEMONS
            assertEquals(1.0, SlayerEquipmentFlags.rangedBonus(p), "off task")
        } finally {
            p.properties.combatPulse.stop(); p.close(); wyrm.clear()
        }
    }

    private fun muspah(p: MockPlayer, stage: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_TALE_OF_THE_MUSPAH), stage)
        p.questRepository.syncPoints() // the quest point a finished tale pays, which the requirement counts
    }

    @Test fun iceWyrmsGoToThoseWhoFinishedTheMuspahsTaleWithAFireCapeOrTheBoughtRight() {
        val p = slayer("ice-gate", null)
        val ice = Tasks.ICE_STRYKEWYRMS
        try {
            assertEquals(listOf(Master.DURADEL), Master.values().filter { m -> m.tasks.any { it.task == ice } })
            assertEquals(93, ice.levelReq)
            assertEquals(ice, Tasks.forId(Strykewyrms.ICE_MOUND + 1))
            p.inventory.add(Item(Items.FIRE_CAPE_6570))
            assertFalse(ice.hasQuestRequirements(p), "the Muspah's tale first")
            muspah(p, TaleOfTheMuspah.COMPLETE)
            assertTrue(ice.hasQuestRequirements(p))
            p.inventory.clear()
            assertFalse(ice.hasQuestRequirements(p), "no fire cape")
            p.bank.add(Item(Items.FIRE_CAPE_6570))
            assertTrue(ice.hasQuestRequirements(p), "one in the bank counts")
            p.bank.clear()
            SlayerManager.getInstance(p).slayerPoints = 2000
            assertEquals("You have unlocked Ice strykewyrms.", Capability.ICE_STRYKEWYRMS.buy(p))
            assertEquals(0, SlayerManager.getInstance(p).slayerPoints)
            assertTrue(ice.hasQuestRequirements(p), "the bought right")
        } finally {
            p.close()
        }
    }

    @Test fun fireHurtsTheIceWyrmMoreAndTheAncientsIceHealsIt() {
        val wyrm = mound(Strykewyrms.ICE_MOUND).also { it.transform(Strykewyrms.ICE_MOUND + 1); it.fullRestore() }
        val p = slayer("ice-fire", Tasks.ICE_STRYKEWYRMS)
        val behavior = Strykewyrms()
        fun hit(spell: CombatSpell?, n: Int) = BattleState(p, wyrm).also { it.spell = spell; it.estimatedHit = n; behavior.beforeDamageReceived(wyrm, p, it) }.estimatedHit
        try {
            assertEquals(300, wyrm.skills.lifepoints)
            assertEquals(10, hit(null, 10)); assertEquals(15, hit(FireSpell(), 10))
            p.equipment.replace(Item(Items.FIRE_CAPE_6570), core.game.container.impl.EquipmentContainer.SLOT_CAPE)
            assertEquals(14, hit(null, 10), "the cape adds 4"); assertEquals(24, hit(FireSpell(), 10), "and doubles fire")
            assertEquals(0, hit(null, 0), "a miss stays a miss")
            wyrm.skills.lifepoints = 100
            assertEquals(0, hit(IceSpells(), 20)); assertEquals(120, wyrm.skills.lifepoints)
        } finally {
            p.close(); wyrm.clear()
        }
    }

    @Test fun theIceWyrmsCaveMouthIsWalkedToFromTheEntryCave() {
        val p = slayer("ice-mouth", Tasks.ICE_STRYKEWYRMS)
        try {
            muspah(p, TaleOfTheMuspah.COMPLETE)
            MuspahCave.enter(p); TestUtils.advanceTicks(2, false)
            val run = MuspahCave.current(p)!!
            val cave = RegionManager.getObject(run.local(IceStrykewyrmCave.MOUTH))!!
            // the entry cave's floor south of the mouth, where a player stands once over its stream
            val path = core.game.world.map.path.Pathfinder.find(run.local(Location.create(3444, 5512, 0)), cave)
            val flags = (5517 downTo 5510).joinToString("\n") { y ->
                (3440..3447).joinToString(" ") { x -> Integer.toHexString(RegionManager.getClippingFlag(run.local(Location.create(x, y, 0)))) }
            }
            assertTrue(path.isSuccessful && !path.isMoveNear, "the mouth is walked to; flags x 3440-3447, y 5517 down:\n$flags")
        } finally {
            p.close()
        }
    }

    @Test fun theIceWyrmsCaveOpensFromTheMuspahsOnceTheTaleIsDone() {
        val p = slayer("ice-cave", Tasks.ICE_STRYKEWYRMS)
        try {
            muspah(p, TaleOfTheMuspah.BRIDGE)
            MuspahCave.enter(p); TestUtils.advanceTicks(2, false)
            assertNotEquals(IceStrykewyrmCave.CAVE, RegionManager.getObject(MuspahCave.current(p)!!.local(IceStrykewyrmCave.MOUTH))?.id, "not before the tale is done")
            muspah(p, TaleOfTheMuspah.COMPLETE)
            MuspahCave.enter(p); TestUtils.advanceTicks(2, false)
            val run = MuspahCave.current(p)!!
            val cave = RegionManager.getObject(run.local(IceStrykewyrmCave.MOUTH))!!
            assertEquals(IceStrykewyrmCave.CAVE, cave.id)
            for (w in IceStrykewyrmCave.WALLS) run.local(w).let { assertNull(RegionManager.getObject(it.x, it.y, it.z, -1, 0), "the wall at $w") }
            p.location = run.local(IceStrykewyrmCave.OUTSIDE)
            assertFalse(RegionManager.isClipped(p.location), "the walls' flags gone with them: flag ${Integer.toHexString(RegionManager.getClippingFlag(p.location))}")
            InteractionListeners.run(cave.id, IntType.SCENERY, "enter", p, cave)
            TestUtils.advanceTicks(2, false)
            assertEquals(run.local(IceStrykewyrmCave.OUTSIDE), p.location, "the water stops them")
            run.blocked += MuspahCave.Stream.EAST
            InteractionListeners.run(cave.id, IntType.SCENERY, "enter", p, cave)
            TestUtils.advanceTicks(3, false)
            assertEquals(IceStrykewyrmCave.INSIDE, p.location)
            assertNull(MuspahCave.current(p), "out of the copy")
            assertFalse(RegionManager.isClipped(IceStrykewyrmCave.INSIDE))
            val arch = RegionManager.getObject(3435, 5645, 0, IceStrykewyrmCave.ARCHWAY, -1)!!
            InteractionListeners.run(arch.id, IntType.SCENERY, "enter", p, arch)
            TestUtils.advanceTicks(2, false)
            assertEquals(MuspahCave.current(p)!!.local(IceStrykewyrmCave.OUTSIDE), p.location)
        } finally {
            p.close()
        }
    }

    @Test fun theIceMoundsStandInTheirCaveAndTheWyrmsDropTheStaffOfLight() {
        val mounds = NPCSpawner.spawns().filter { it.id == Strykewyrms.ICE_MOUND }
        assertEquals(22, mounds.size)
        for (n in mounds) { assertEquals(13656, n.location.regionId); assertFalse(RegionManager.isClipped(n.location), "at ${n.location}") }
        val table = NPCDefinition.forId(Strykewyrms.ICE_MOUND + 1).dropTables.table
        val staff = table.first { it.id == STAFF_OF_LIGHT }
        assertEquals(1.0 / 512, staff.weight / table.sumOf { it.weight }, 1e-4)
        assertEquals("Ice strykewyrm", NPCDefinition.forId(Strykewyrms.ICE_MOUND + 1).name)
    }

    private val NPC_SPAWNS get() = NPCSpawner.spawns().filter { it.id == Strykewyrms.DESERT_MOUND || it.id == Strykewyrms.JUNGLE_MOUND }

    private fun hasItem(npc: Int, item: Int): Boolean = NPCDefinition.forId(npc).dropTables.table.any { it.id == item }
}
