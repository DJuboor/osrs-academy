package core.rl

import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Boss
import platform.rl.Env
import platform.rl.Lockstep
import platform.rl.PlayArea
import platform.rl.WayOut
import content.data.EnchantedJewellery
import content.item.TeleTabsListener
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.SkillcapeFunctions
import content.skill.slayer.RewardItems
import content.skill.slayer.SlayerRewards
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.entity.player.link.SpellBookManager

/**
 * env_seat: a player of the world (logged in through the agent layer, kitted as they are) seated in a boss fight where
 * they stand: the episode starts with their own gear and supplies untouched and a kit read from them, the policy's acts
 * fight the boss, the seat's death is the game's own, and an early end returns the fight so far and leaves nothing of
 * the fight on them (their gear still worn: no Boss.clear). Seating outside a chamber, and env_logout on a seat, are refused.
 */
@Suppress("UNCHECKED_CAST")
class BossSeatTest {
    companion object {
        init {
            BossTest // its setup: the generals' NPCs, Warstrike, the dungeon's multi-combat
            // what a world's startup registers and a lean one does not: the spells and tablets a seat's leave casts and breaks
            content.skill.magic.ModernListeners().defineListeners()
            content.item.TeleTabsListener().defineListeners()
            content.skill.magic.AncientTeleportPlugin().newInstance(null)
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "seatboss"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private val heads = Boss.layout(Boss.PVM1_SPACE).heads.keys.toList()
    private fun act(vararg h: Pair<String, Int>) = heads.map { h.toMap()[it] ?: 0 }
    private fun held() = Lockstep.onGame { p().equipment.toArray().filterNotNull().map { it.id to it.amount } to p().inventory.toArray().filterNotNull().map { it.id to it.amount } }.get()

    /** A lean lockstep world with fixtures, Graardor's real chamber made, and a player logged in and kitted at its door. */
    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        try { LockstepTest.lockstep {
            Lockstep.exclusive { Lockstep.upTo(300) { tool("login", "username" to NAME, "password" to "rl-env-character") } }
            Lockstep.onGame { Boss.resetChamber(Boss.START, Boss.GRAARDOR); platform.agent.Fixtures.setup(p(), Boss.fixture(Boss.GRAARDOR, Boss.START)) }.get()
            Lockstep.step(2)
            try { block() } finally {
                if (Env.episode(NAME)?.seat == true) tool("env_seat", "player" to NAME, "end" to true) // a failed test's seat: not the next one's
                Env.call(Tools.all.first { it.name == "logout" }, mapOf("player" to NAME))
                // a player left in combat logs out only once the fight's lock clears: step until gone, so the next test can log in
                var ticks = 0
                while (Lockstep.onGame { core.game.world.repository.Repository.getPlayerByName(NAME) != null }.get() && ticks++ < 200) Lockstep.step(1)
            }
        } } finally { platform.rl.Lean.forced = null }
    }

    @Test fun aSeatFightsInThePlayersOwnKitAndEndsLeavingTheirGearOn() = world {
        val before = held()
        Lockstep.onGame { p().skills.lifepoints = 80 }.get() // hurt before the seat: a seat restores nothing
        val r = tool("env_seat", "player" to NAME)
        val info = r["info"] as Map<String, Any?>
        assertEquals("graardor", info["general"]); assertEquals(true, info["trip"])
        assertEquals(before, held(), "nothing of theirs moved")
        assertEquals(80, p().skills.lifepoints)
        val kit = Env.episode(NAME)!!.fight!!.kit
        assertEquals(listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_DEFENDER_8850), kit.main, "the worn whip and defender")
        assertEquals(Boss.BANDOS.special, kit.special, "the godsword they carry"); assertEquals(Boss.BANDOS.potions, kit.potions)
        assertEquals(1, (r["mask"] as Map<String, List<Int>>)["attack"]!![1], "the main set's attack is open")
        assertThrows<Exception> { tool("env_logout", "players" to listOf(NAME)) } // a seat's player is not the environment's
        assertTrue(Boss.Chamber.startDeath(p(), null), "a seat's death is the game's own")
        var dealt = 0
        // swings land at random against Graardor's defence: attack until the first hit, not for a fixed few swings. The
        // seat is kept alive meanwhile: a seat's death is the game's own and ends its episode, and a run of misses at 80
        // hitpoints in the real chamber died before the first hit (1 run in 6, gate-7)
        for (i in 0 until 200) {
            if (dealt > 0) break
            Lockstep.onGame { p().skills.lifepoints = p().skills.maximumLifepoints }.get()
            val s = tool("env_step", "player" to NAME, "act" to act("attack" to 1, "target" to 1, "prayer" to 3), "ticks" to 1)
            dealt += (s["info"] as Map<String, Any?>)["dealt"] as Int
            assertTrue(s["terminated"] != true, "the seat's fight ended before its first hit: ${s["info"]}")
        }
        assertTrue(dealt > 0, "the boss was hit: $dealt")
        val end = tool("env_seat", "player" to NAME, "end" to true)
        val fight = end["fight"] as Map<String, Any?>
        assertEquals(dealt, fight["dealt_boss"], "the fight so far: $fight")
        assertNull(Env.episode(NAME), "the seat is gone")
        assertFalse(p().getAttribute("rl:boss", false), "no fight attribute left")
        assertTrue(p().equipment.containsItem(core.game.node.item.Item(Items.ABYSSAL_WHIP_4151)), "the whip still worn")
    }

    /** While the player's fight session picks a rare drop up, the policy's click does not go in: it would walk them off it. */
    @Test fun aSeatsClickWaitsWhileARareDropIsPickedUp() = world {
        tool("env_seat", "player" to NAME)
        val e = Env.episode(NAME)!!; val a = Agents.get(NAME)!!
        val s = platform.agent.Fights.Session(NAME, "General Graardor", "General Graardor", platform.agent.Fights.Until(null, null, null, false))
        fun step() { Lockstep.exclusive { Env.paced(e, a, act("attack" to 1, "target" to 1)) } }
        try {
            platform.agent.Fights.sessions[NAME] = s
            s.fetching = true; step()
            assertNull(Lockstep.onGame { p().properties.combatPulse.getVictim() }.get(), "no attack clicked")
            s.fetching = false; Lockstep.step(1); step(); Lockstep.step(1)
            assertTrue(Lockstep.onGame { p().properties.combatPulse.getVictim() != null }.get(), "then it fights on")
        } finally { platform.agent.Fights.sessions.remove(NAME) }
        tool("env_seat", "player" to NAME, "end" to true)
    }

    /** A seat keeps the player's own attack speed (Scaling.ATTACK_SPEED): its episode names none, and taking it off put a
     *  check's player at 2009's swings on a pool world while the simulation fought at the live world's 2. */
    @Test fun aSeatKeepsThePlayersOwnAttackSpeed() = world {
        Lockstep.onGame { p().setAttribute(platform.scaling.Scaling.ATTACK_SPEED, 2.0) }.get()
        tool("env_seat", "player" to NAME)
        assertEquals(2.0, p().getAttribute(platform.scaling.Scaling.ATTACK_SPEED, 0.0))
        tool("env_seat", "player" to NAME, "end" to true)
        assertEquals(2.0, p().getAttribute(platform.scaling.Scaling.ATTACK_SPEED, 0.0), "nor does its end")
    }

    /** boss_trip's policy (boss-trip-2, trained with a pack yak or a unicorn drawn) seated with none: nothing summoned, no
     *  shark of theirs swapped for a pouch. */
    @Test fun aTripSeatSummonsNothingAndMovesNothingOfTheirs() = world {
        val before = held()
        val r = tool("env_seat", "player" to NAME, "task" to Boss.TRIP_TASK)
        assertEquals("graardor", (r["info"] as Map<String, Any?>)["general"])
        assertEquals(before, held(), "nothing of theirs moved")
        assertFalse(Lockstep.onGame { p().familiarManager.hasFamiliar() }.get(), "no familiar summoned")
        assertEquals("graardor", (tool("env_seat", "player" to NAME, "end" to true)["fight"] as Map<String, Any?>)["general"])
    }

    /** A kit the policy never trained on: lobsters and monkfish eaten best first, regular potions on their kind's head, the
     *  boost the player has unlocked; and no food at all, or Prayer under 37, is refused with the reason. */
    @Test fun aSeatReadsAnyFoodAndPotionsAndRefusesAnUnsafeKit() = world {
        Lockstep.onGame {
            p().inventory.clear()
            p().inventory.add(core.game.node.item.Item(Items.LOBSTER_379, 6), core.game.node.item.Item(Items.MONKFISH_7946, 4),
                core.game.node.item.Item(2428, 1) /* attack potion(4) */, core.game.node.item.Item(Items.PRAYER_POTION4_2434, 2))
            p().skills.setStaticLevel(core.game.node.entity.skill.Skills.PRAYER, 60)
        }.get()
        tool("env_seat", "player" to NAME)
        val kit = Env.episode(NAME)!!.fight!!.kit
        assertEquals(listOf(Items.MONKFISH_7946, Items.LOBSTER_379), kit.eats, "monkfish (16) before lobster (12)")
        assertEquals(10, kit.foods)
        assertEquals(listOf(1, 0, 0, 2, 0, 0, 0, 0), kit.potions, "the attack potion on super attack's head, the prayer potions on prayer's")
        assertTrue(kit.boost != core.game.node.entity.player.link.prayer.PrayerType.PIETY, "Prayer 60: no Piety (${kit.boost})")
        tool("env_seat", "player" to NAME, "end" to true)
        Lockstep.onGame { p().inventory.clear(); p().inventory.add(core.game.node.item.Item(Items.LOBSTER_379, 2)) }.get()
        Lockstep.onGame { p().skills.setStaticLevel(core.game.node.entity.skill.Skills.PRAYER, 30) }.get()
        assertTrue(runCatching { tool("env_seat", "player" to NAME) }.exceptionOrNull()?.message?.contains("protection prayer") == true)
        Lockstep.onGame { p().skills.setStaticLevel(core.game.node.entity.skill.Skills.PRAYER, 70); p().inventory.clear() }.get()
        assertTrue(runCatching { tool("env_seat", "player" to NAME) }.exceptionOrNull()?.message?.contains("no food") == true)
        assertNull(Env.episode(NAME))
    }

    @Test fun aSeatOutsideAChamberOrNamingAnotherBossIsRefused() = world {
        assertTrue(runCatching { tool("env_seat", "player" to NAME, "general" to "kril") }.exceptionOrNull()?.message?.contains("Graardor") == true)
        assertEquals(true, tool("env_seat", "player" to NAME, "where" to "General Graardor")["inside"])
        Lockstep.onGame { p().properties.teleportLocation = Location.create(3222, 3218, 0) }.get()
        Lockstep.step(2)
        assertTrue(runCatching { tool("env_seat", "player" to NAME) }.exceptionOrNull()?.message?.contains("chamber") == true)
        assertNull(Env.episode(NAME))
        // where: the chamber's tile to travel to, seating nothing
        val where = tool("env_seat", "player" to NAME, "where" to "graardor")
        assertEquals(false, where["inside"]); assertEquals(Boss.GRAARDOR.start.x, where["x"]); assertNull(Env.episode(NAME))
        val door = where["door"] as Map<String, Any?>
        assertTrue((door["x"] as Int) in 2860..2866 && door["option"] != null, "Graardor's door, west of the start: $door")
    }

    // ---- a live seat's leave: the character's own teleport (WayOut) ----

    private val seatHeads = Boss.layout(Boss.SEAT_SPACE).heads.keys.toList()
    private fun seatAct(vararg h: Pair<String, Int>) = seatHeads.map { h.toMap()[it] ?: 0 }
    private fun inChamber() = Lockstep.onGame { Boss.inChamber(p(), Boss.GRAARDOR) }.get()
    private fun near(to: Location) = assertTrue(Lockstep.onGame { p().location.withinDistance(to, 8) }.get(), "landed by $to: ${p().location}")

    /** The pack ten sharks and [more]; no amulet, ring or cape worn but [worn]; the rune pouch empty. */
    private fun pack(vararg more: Item, worn: Item? = null) = Lockstep.onGame {
        p().inventory.clear(); repeat(10) { p().inventory.add(Item(Items.SHARK_385)) }; more.forEach { p().inventory.add(it) }
        for (slot in listOf(EquipmentContainer.SLOT_AMULET, EquipmentContainer.SLOT_RING, EquipmentContainer.SLOT_CAPE)) p().equipment.replace(null, slot)
        worn?.let { p().equipment.replace(it, EquipmentContainer.SLOT_AMULET) }
        SlayerRewards.of(p()).pouch.contents.clear()
    }.get()

    /** Seated in boss_seat where they stand: its way out, with the leave head's mask. */
    private fun seat(): Pair<Any?, Int> {
        val r = tool("env_seat", "player" to NAME, "task" to Boss.SEAT_TASK)
        return (r["info"] as Map<String, Any?>)["way_out"] to (r["mask"] as Map<String, List<Int>>)["leave"]!![1]
    }

    /** The leave head chosen on the first step, then stepped until the fight ends: its info.fight. */
    private fun leave(): Map<String, Any?> {
        val did = ArrayList<Any?>()
        for (i in 0 until 30) {
            Lockstep.onGame { p().skills.lifepoints = p().skills.maximumLifepoints }.get()
            val s = tool("env_step", "player" to NAME, "act" to seatAct("leave" to if (i == 0) 1 else 0), "ticks" to 1)
            did.add((s["info"] as Map<String, Any?>)["did"])
            if (s["terminated"] == true || s["truncated"] == true) return (s["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        }
        throw AssertionError("still seated 30 ticks after the leave: ${p().location}, did $did")
    }

    /** Back in the chamber, at its start, the last teleport's lock (12 ticks) run out. */
    private fun back() { Lockstep.onGame { p().properties.teleportLocation = Boss.START }.get(); Lockstep.step(12); assertTrue(inChamber()) }

    /** A player's case: laws and fires in a rune pouch, Trollheim Teleport known, nothing else. */
    @Test fun aLiveSeatsLeaveCastsTrollheimTeleportWithItsRunePouchsRunes() = world {
        pack(Item(RewardItems.RUNE_POUCH))
        Lockstep.onGame {
            p().skills.setStaticLevel(Skills.MAGIC, 70); p().skills.setLevel(Skills.MAGIC, 70)
            platform.agent.Fixtures.setup(p(), mapOf("quests" to mapOf("Eadgar's Ruse" to 100)))
            val pouch = SlayerRewards.of(p()).pouch
            pouch.add(Items.LAW_RUNE_563, 3); pouch.add(Items.FIRE_RUNE_554, 3)
        }.get()
        assertEquals("Trollheim Teleport" to 1, seat(), "the pouch's runes count, the leave head open")
        val fight = leave()
        assertEquals("Trollheim Teleport", fight["left_by"]); assertEquals(true, fight["teleported"])
        assertFalse(inChamber(), "out: ${p().location}")
        val pouch = SlayerRewards.of(p()).pouch
        assertEquals(listOf(1, 1), listOf(pouch.amount(Items.LAW_RUNE_563), pouch.amount(Items.FIRE_RUNE_554)), "one cast's runes, from the pouch")
        assertNull(Env.episode(NAME), "the seat ended with the leave")
    }

    /** The Ancients' teleports outside the Wilderness count, combination runes paying for them; so does a
     *  Construction cape's portal teleport. */
    @Test fun aLiveSeatsLeaveCastsAnAncientTeleportWithCombinationRunesThenTakesAConstructionCape() = world {
        pack(Item(Items.LAW_RUNE_563, 2), Item(Items.SMOKE_RUNE_4697, 1))
        Lockstep.onGame {
            p().skills.setStaticLevel(Skills.MAGIC, 60); p().skills.setLevel(Skills.MAGIC, 60)
            p().spellBookManager.setSpellBook(SpellBookManager.SpellBook.ANCIENT)
        }.get()
        assertEquals("Paddewwa Teleport" to 1, seat(), "two laws and a smoke rune pay for it")
        assertEquals("Paddewwa Teleport", leave()["left_by"])
        near(Location.create(3098, 9882, 0))

        back(); Lockstep.onGame { p().skills.setStaticLevel(Skills.CONSTRUCTION, 99); p().skills.setLevel(Skills.CONSTRUCTION, 99) }.get()
        pack(Item(Items.CONSTRUCT_CAPE_9789))
        val cape = Item(Items.CONSTRUCT_CAPE_9789).name + " (Rimmington)"
        assertEquals(cape to 1, seat(), "no runes: the cape's town portal")
        assertEquals(cape, leave()["left_by"])
        Lockstep.onGame { p().spellBookManager.setSpellBook(SpellBookManager.SpellBook.MODERN) }.get()
    }

    @Test fun aLiveSeatsLeaveRubsItsGloryThenTakesAMaxCapesTeleportThenBreaksATablet() = world {
        val glory = Item(Items.AMULET_OF_GLORY4_1712).name
        pack(Item(MaxCape.CAPE), Item(Items.VARROCK_TELEPORT_8007), worn = Item(Items.AMULET_OF_GLORY4_1712))
        assertEquals(glory to 1, seat(), "no runes: the worn glory first")
        assertEquals(glory, leave()["left_by"])
        assertFalse(inChamber()); near(EnchantedJewellery.AMULET_OF_GLORY.locations[0])
        assertEquals(Items.AMULET_OF_GLORY3_1710, p().equipment[EquipmentContainer.SLOT_AMULET]?.id, "a charge spent")

        back(); Lockstep.onGame { p().equipment.replace(null, EquipmentContainer.SLOT_AMULET) }.get()
        val cape = Item(MaxCape.CAPE).name + " (Warriors' Guild)"
        assertEquals(cape to 1, seat(), "then the Max cape carried")
        assertEquals(cape, leave()["left_by"])
        near(SkillcapeFunctions.WARRIORS_GUILD)

        back(); Lockstep.onGame { p().inventory.remove(Item(MaxCape.CAPE)) }.get()
        val tab = Item(Items.VARROCK_TELEPORT_8007).name
        assertEquals(tab to 1, seat(), "then the tablet")
        assertEquals(tab, leave()["left_by"])
        near(TeleTabsListener.TeleTabs.VARROCK_TELEPORT.location)
        assertEquals(0, p().inventory.getAmount(Items.VARROCK_TELEPORT_8007), "the tablet broken")
    }

    @Test fun aLiveSeatWithNoWayOutHasItsLeaveHeadShutAndFightsOn() = world {
        pack()
        val w = tool("env_seat", "player" to NAME, "where" to "graardor") // what the fight server asks before the walk in
        assertEquals(WayOut.NONE, w["way_out"]); assertTrue((w["has"] as String).contains("Magic"), "says what they have: ${w["has"]}")
        assertEquals(WayOut.NONE to 0, seat())
        val s = tool("env_step", "player" to NAME, "act" to seatAct("leave" to 1), "ticks" to 1)
        assertEquals("no way out", (s["info"] as Map<String, Any?>)["did"]); assertTrue(s["terminated"] != true)
        assertTrue(inChamber())
        tool("env_seat", "player" to NAME, "end" to true)
    }

    /** A seat in a private instance of the chamber (content.boss.instances; a Group Finder member that followed its people
     *  in): inside as `where` says it, anchored on the copy, and its attacks land on the copy's boss, not the real one. */
    @Test fun aSeatInAPrivateInstanceFightsThatInstancesBoss() = world {
        val instances = content.boss.instances.BossInstances
        val inst = Lockstep.onGame { instances.make(instances.room("graardor"), NAME).also { instances.enter(p(), it) } }.get()
        try {
            Lockstep.step(2)
            assertTrue(Lockstep.onGame { inst.inRoom(p().location) }.get(), "in the copy's chamber")
            assertEquals(true, tool("env_seat", "player" to NAME, "where" to "graardor")["inside"])
            assertEquals("graardor", (tool("env_seat", "player" to NAME)["info"] as Map<String, Any?>)["general"])
            val f = Env.episode(NAME)!!.fight!!
            assertEquals(inst.dx, f.dx); assertEquals(inst.dy, f.dy)
            var dealt = 0
            for (i in 0 until 200) {
                if (dealt > 0) break
                Lockstep.onGame { p().skills.lifepoints = p().skills.maximumLifepoints }.get()
                dealt += ((tool("env_step", "player" to NAME, "act" to act("attack" to 1, "target" to 1, "prayer" to 3), "ticks" to 1)["info"] as Map<String, Any?>)["dealt"] as Int)
            }
            assertTrue(dealt > 0, "the boss was hit: $dealt")
            assertTrue(f.npcs[0]!!.location.regionId in inst.regions, "the instance's Graardor: ${f.npcs[0]!!.location}")
            tool("env_seat", "player" to NAME, "end" to true)
        } finally { Lockstep.onGame { instances.leave(p()) }.get(); Lockstep.step(2); Lockstep.onGame { instances.end(inst) }.get() }
    }
}
