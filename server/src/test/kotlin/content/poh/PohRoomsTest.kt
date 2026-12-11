package content.poh

import MockPlayer
import TestUtils
import content.skill.construction.BuildHotspot
import content.skill.construction.BuildOptionPlugin
import content.skill.construction.HouseLocation
import content.skill.construction.HouseManager
import content.skill.construction.RemovalDialogue
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import content.skill.construction.BuildingUtils
import core.game.interaction.IntType
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import content.skill.construction.CombatRoom
import content.skill.construction.CombatRoomListener
import content.skill.construction.DungeonTraps
import content.skill.construction.GamesRoom
import content.skill.construction.GamesRoomListener
import content.skill.construction.HouseChests
import content.skill.construction.HouseGuards
import content.skill.construction.Poh
import content.skill.construction.RoomOptionsDialogue
class PohRoomsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            CombatRoomListener().apply { defineListeners(); defineDestinationOverrides() } // the test world loads no listeners
            GamesRoomListener().apply { defineListeners(); defineDestinationOverrides() }
        }
    }

    /** A house with [rooms] (z, x, y, room) built on, each spot set by [decorate]. */
    private fun house(owner: Player, vararg rooms: Pair<IntArray, RoomProperties>, decorate: (Room) -> Unit = {}): HouseManager {
        val h = owner.houseManager
        h.createNewHouseAt(HouseLocation.RIMMINGTON)
        for ((at, props) in rooms) {
            val r = Room.create(owner, props)
            r.rotation = Direction.NORTH
            decorate(r)
            h.rooms[at[0]][at[1]][at[2]] = r
            if (at[0] == 3) h.setHasDungeon(true)
        }
        return h
    }

    /**
     * A mock player for a house test; its house logout listener is dropped before close (it edits the map close
     * iterates), and his house is taken down after.
     */
    private fun <T> player(name: String, block: (MockPlayer) -> T): T {
        val p = TestUtils.getMockPlayer(name)
        try { return block(p) } finally {
            core.api.clearLogoutListener(p, "houselogout")
            p.close()
            // take the test's house instances down, so their zone doesn't claim the low coordinates other tests use
            val h = p.houseManager
            HouseGuards.clear(h)
            for ((id, region) in core.game.world.map.RegionManager.regionCache.entries.toList()) {
                if (region.regionZones.none { it.zone === h.zone }) continue
                h.zone.unregisterRegion(id)
                core.game.world.map.RegionManager.removeRegion(id)
            }
        }
    }

    private fun objects(region: DynamicRegion, cx: Int, cy: Int, z: Int = 0): List<Scenery> {
        val chunk = region.chunks[cx][cy][z]
        val list = ArrayList<Scenery>()
        for (x in 0 until 8) for (y in 0 until 8) chunk.getObjects(x, y).filterNotNullTo(list)
        return list
    }

    private fun <T> guest(name: String, h: HouseManager, at: Location, block: (MockPlayer) -> T): T = player(name) { g ->
        g.setAttribute("poh_entry", h)
        g.location = at
        block(g)
    }

    /** A chapel's Zarosian altar, built, stands in the house each time it is entered, and its space stays. */
    @Test fun zarosianAltarStandsInTheChapelOnEveryEntry() {
        player("pohzaros") { owner ->
            val zaros = BuildHotspot.ALTAR.decorations.indexOf(content.skill.construction.Decoration.ZAROSIAN_ALTAR)
            val h = house(owner, intArrayOf(0, 4, 4) to RoomProperties.CHAPEL) { it.getHotspot(BuildHotspot.ALTAR).decorationIndex = zaros }
            for (entry in 1..2) {
                h.preEnter(owner, false)
                val ids = objects(h.houseRegion, 4, 4).map { it.id }
                assertTrue(content.skill.construction.ZarosianAltar.ALTAR in ids, "entry $entry: no altar among ${ids.sorted()}")
                assertEquals(zaros, h.rooms[0][4][4].getHotspot(BuildHotspot.ALTAR).decorationIndex, "entry $entry: the altar space lost its altar")
            }
        }
    }

    @Test fun dungeonGuardSpawnsAndAttacksGuestsNotTheOwner() {
        player("pohguardowner") { owner ->
            val h = house(owner, intArrayOf(3, 4, 4) to RoomProperties.DUNGEON_CORRIDOR) {
                it.getHotspot(BuildHotspot.DUNGEON_GUARD).decorationIndex = 1 // guard dog
            }
            h.preEnter(owner, true)
            assertTrue(Poh.state(h).npcs.isEmpty(), "a guard spawned in building mode")
            h.preEnter(owner, false)
            val dog = Poh.state(h).npcs.singleOrNull { it.id == 3582 }
            assertNotNull(dog, "the guard dog wasn't spawned: ${Poh.state(h).npcs.map { it.id }}")
            assertEquals(h.dungeonRegion.id, dog!!.location.regionId)
            owner.location = dog.location.transform(0, 1, 0)
            guest("pohguardguest", h, dog.location.transform(1, 0, 0)) { g ->
                assertTrue(HouseGuards.GUESTS_ONLY.canSelectTarget(dog, g), "the guard won't attack a guest")
                assertFalse(HouseGuards.GUESTS_ONLY.canSelectTarget(dog, owner), "the guard would attack its owner")
            }
            HouseGuards.clear(h)
        }
    }

    @Test fun dungeonTrapSpringsOnAGuest() {
        player("pohtrapowner") { owner ->
            val h = house(owner, intArrayOf(3, 4, 4) to RoomProperties.DUNGEON_CORRIDOR) {
                it.setAllDecorationIndex(0, BuildHotspot.DUNGEON_TRAP) // spike trap
            }
            h.preEnter(owner, false)
            val dungeon = h.dungeonRegion as DynamicRegion
            val trap = objects(dungeon, 4, 4).firstOrNull { it.id == DungeonTraps.Trap.SPIKE.hidden }
            assertNotNull(trap, "no hidden spike trap: ${objects(dungeon, 4, 4).map { it.id }}")
            owner.location = trap!!.location
            DungeonTraps.step(owner, h)
            guest("pohtrapguest", h, trap.location) { g ->
                val hp = g.skills.lifepoints
                DungeonTraps.spring(g, h, DungeonTraps.Trap.SPIKE, trap, roll = 0.999)
                TestUtils.advanceTicks(3, false)
                assertTrue(g.skills.lifepoints < hp, "the spike trap did no damage")
                val xp = g.skills.getExperience(Skills.AGILITY)
                DungeonTraps.spring(g, h, DungeonTraps.Trap.SPIKE, trap, roll = 0.0)
                assertTrue(g.skills.getExperience(Skills.AGILITY) > xp, "dodging gave no Agility xp")
                assertNull(DungeonTraps.trapAt(trap.location), "a dodged trap stayed armed")
            }
            HouseGuards.clear(h)
        }
    }

    @Test fun dungeonRoomCanBeRemoved() {
        player("pohremove") { owner ->
            core.plugin.ClassScanner.definePlugin(RemovalDialogue()) // the test world doesn't load dialogue plugins
            val h = house(owner, intArrayOf(3, 4, 3) to RoomProperties.DUNGEON_STAIRS, intArrayOf(3, 4, 4) to RoomProperties.DUNGEON_CORRIDOR)
            h.preEnter(owner, true)
            val dungeon = h.dungeonRegion as DynamicRegion
            // standing in the stairs room, the door hotspot on its north edge leads to the corridor
            val door = objects(dungeon, 4, 3).filter { BuildingUtils.isDoorHotspot(it) }.maxByOrNull { it.location.y }
            assertNotNull(door, "no door hotspot in the dungeon room: ${objects(dungeon, 4, 3).map { it.id }}")
            owner.location = door!!.location.transform(0, -1, 0)
            core.plugin.ClassScanner.definePlugin(RoomOptionsDialogue())
            BuildOptionPlugin().handle(owner, door, "build")
            val opts = owner.dialogueInterpreter.dialogue
            assertTrue(opts is RoomOptionsDialogue, "the door hotspot didn't offer the room's options: $opts")
            opts.handle(0, 4) // Remove
            val dlg = owner.dialogueInterpreter.dialogue
            assertTrue(dlg is RemovalDialogue, "the door hotspot didn't offer to remove the room: $dlg; door ${door.location} rot ${door.rotation}, " +
                "owner ${owner.location}, inDungeon ${HouseManager.isInDungeon(owner)}, exists ${BuildingUtils.roomExists(owner, door)?.toList()}, " +
                "iface ${owner.interfaceManager.opened?.id} chat ${owner.interfaceManager.chatbox?.id}")
            dlg.handle(0, 1)
            assertNull(h.rooms[3][4][4], "the corridor is still there")
            assertNotNull(h.rooms[3][4][3])
            // the room he stands in, from its stairs' "This Room": gone, and he is put in the room above
            owner.location = (h.dungeonRegion as DynamicRegion).baseLocation.transform(4 * 8 + 2, 3 * 8 + 3, 0)
            owner.dialogueInterpreter.open("con:remove", null, intArrayOf(4, 3), 3)
            owner.dialogueInterpreter.dialogue.handle(0, 1)
            assertNull(h.rooms[3][4][3], "the stairs room is still there")
            assertEquals(h.houseRegion.id, owner.properties.teleportLocation?.regionId, "he was left in the dungeon")
        }
    }

    @Test fun combatRingClimbInAndOut() {
        player("pohring") { owner ->
            val h = house(owner, intArrayOf(0, 5, 3) to RoomProperties.COMBAT_ROOM) { r ->
                for (hs in r.hotspots) if (hs.hotspot.name.startsWith("CR_")) hs.decorationIndex = 2 // combat ring
            }
            h.preEnter(owner, false)
            val ropes = objects(h.houseRegion, 5, 3).filter { it.id == CombatRoom.COMBAT_ROPE }
            val rope = ropes.firstOrNull { it.location.chunkOffsetY == 1 && it.location.chunkOffsetX in 2..5 }
            assertNotNull(rope, "no combat ring rope on the south side: ${ropes.map { it.location }}")
            // the rope is a wall on its tile's inner edge: the tile is outside the ring, the next one in is inside
            val outside = rope!!.location
            val inside = CombatRoom.across(outside, rope)
            owner.location = outside
            TestUtils.advanceTicks(2, false) // entering the house locks him for a tick
            TestUtils.simulateInteraction(owner, rope, 0)
            TestUtils.advanceTicks(10, false)
            assertEquals(CombatRoom.Ring.COMBAT, CombatRoom.ringOf(owner), "climbing over didn't put him in the ring: at ${owner.location}, rope ${rope.location} " +
                "type ${rope.type} rot ${rope.rotation}, house ${Poh.houseAt(owner)}, out ${owner.getAttribute<Any?>(CombatRoom.OUT, null)}")
            assertEquals(inside, owner.location)
            assertTrue(owner.skullManager.isWilderness)
            TestUtils.simulateInteraction(owner, rope, 0)
            TestUtils.advanceTicks(10, false)
            assertNull(CombatRoom.ringOf(owner), "climbing back didn't take him out of the ring")
            assertEquals(outside, owner.location)
            assertFalse(owner.skullManager.isWilderness)
            // a beaten fighter stays in the house, outside the ropes, unharmed
            CombatRoom.enter(owner, CombatRoom.Ring.BOXING, inside)
            assertTrue(CombatRoom.beaten(owner))
            assertNull(CombatRoom.ringOf(owner))
        }
    }

    /** A games room, its owner standing in the middle. */
    private fun gamesRoom(owner: Player): HouseManager {
        val h = house(owner, intArrayOf(0, 5, 3) to RoomProperties.GAMES_ROOM)
        h.preEnter(owner, false)
        owner.location = h.houseRegion.baseLocation.transform(5 * 8 + 4, 3 * 8 + 4, 0)
        TestUtils.advanceTicks(2, false)
        return h
    }

    @Test fun hangmanGuessedWordWinsAPrizeKeyThatOpensTheChest() {
        player("pohhangman") { owner ->
            val h = gamesRoom(owner)
            guest("pohhangguest", h, owner.location.transform(1, 0, 0)) { g ->
                owner.setAttribute(HouseChests.PRIZES, 300)
                val gallows = Scenery(13404, owner.location.transform(-2, -2, 0))
                val game = GamesRoom.activateHangman(owner, h, gallows, "VARROCK")
                assertFalse(GamesRoom.guess(g, h, "z"))
                assertEquals(GamesRoom.HANGMAN_NPC + 1, game.npc.id, "a miss didn't add a piece to the gallows")
                assertFalse(GamesRoom.guess(g, h, "vax"), "a several-letter guess with a wrong letter counted")
                assertEquals("_ _ _ _ _ _ _", GamesRoom.shown(game), "a wrong several-letter guess showed letters")
                for (c in "varock") GamesRoom.guess(g, h, c.toString())
                assertEquals(1, g.inventory.getAmount(GamesRoom.PRIZE_KEY), "guessing the word didn't win a prize key")
                assertTrue(core.api.removeItem(g, core.game.node.item.Item(GamesRoom.PRIZE_KEY)))
                assertEquals(300, HouseChests.withdraw(owner, HouseChests.PRIZES, Int.MAX_VALUE, g))
            }
            HouseGuards.clear(h)
        }
    }

    @Test fun archeryIsShotFromTheOcheWithTheGamesBowAndArrow() {
        player("poharchery") { owner ->
            // the test cache has no games room map, so the target stands at the ranging-game hotspot's tile, (1, 0), of an
            // empty combat room
            val h = house(owner, intArrayOf(0, 5, 3) to RoomProperties.COMBAT_ROOM)
            h.preEnter(owner, false)
            TestUtils.advanceTicks(2, false)
            val target = Scenery(GamesRoom.RangeGame.ARCHERY.built, h.houseRegion.baseLocation.transform(5 * 8 + 1, 3 * 8, 0), 10, 0)
            core.game.node.scenery.SceneryBuilder.add(target)
            val oche = GamesRoom.oche(target, GamesRoom.RangeGame.ARCHERY.distance)
            assertEquals(6, target.location.getDistance(oche).toInt(), "the oche isn't six tiles back")
            // Shoot-at walks him back to the oche, where he shoots with 530's bow-and-arrow animation
            val dest = core.game.interaction.InteractionListeners.getOverride(IntType.SCENERY.ordinal, target.id, "shoot-at")
            assertEquals(oche, dest?.invoke(owner, target), "Shoot-at doesn't walk him to the oche")
            owner.location = oche
            GamesRoom.play(owner, h, target)
            assertEquals(GamesRoom.RangeGame.ARCHERY.anim, owner.animator.animation?.id ?: -1, "no bow-and-arrow animation")
            val range = Poh.state(h).games["range:ARCHERY"] as GamesRoom.Range
            assertTrue((range.shots[owner.username] ?: 0) >= 1, "no shot was taken from the oche")
            // standing at the target itself, he can't play
            owner.pulseManager.clear()
            owner.location = target.location.transform(0, 1, 0)
            range.shots.clear()
            GamesRoom.play(owner, h, target)
            assertNull(range.shots[owner.username], "he shot from right in front of the target")
            // archery scores up to 10, darts up to 3
            assertEquals(10, GamesRoom.points(GamesRoom.RangeGame.ARCHERY, 99, 0.999))
            assertEquals(3, GamesRoom.points(GamesRoom.RangeGame.DARTS, 99, 0.999))
            assertEquals(0, GamesRoom.points(GamesRoom.RangeGame.DARTS, 1, 0.0))
            HouseGuards.clear(h)
        }
    }

    @Test fun attackStoneWearsByStyleAndBreaks() {
        player("pohstone") { owner ->
            val h = gamesRoom(owner)
            val stone = GamesRoom.setUpStone(owner, h, Scenery(13392, owner.location.transform(1, 1, 0)))
            assertEquals(3957, stone.npc.id, "the clay stone isn't 530's intact clay stone")
            owner.location = stone.npc.location.transform(-1, 0, 0)
            assertEquals(20, GamesRoom.hitStone(owner, h, roll = 20, chip = false))
            assertTrue(stone.npc.id != 3957, "a hit didn't wear the stone")
            assertEquals(20, GamesRoom.hitStone(owner, h, roll = 30, chip = false), "the last hit went past the stone's hitpoints")
            assertEquals(GamesRoom.STONE_BROKEN[0], stone.npc.id, "the stone didn't break")
            // marble is its own recoloured set
            val marble = GamesRoom.setUpStone(owner, h, Scenery(13394, owner.location.transform(1, 1, 0)))
            assertEquals(4162, marble.npc.id)
            HouseGuards.clear(h)
        }
    }

    @Test fun elementalBalanceGlowsByElementAndWhiteWins() {
        player("pohbalance") { owner ->
            val h = gamesRoom(owner)
            val b = GamesRoom.activateBalance(owner, h, Scenery(13395, owner.location.transform(1, 1, 0)), fw = 3, ae = -1)
            assertEquals(GamesRoom.BALANCE_NPC + 1 + 2, b.npc.id, "fire 3 isn't the third fire shade")
            GamesRoom.push(owner, h, 27) // water blast: fire 3 to 0, earth 1 shows
            assertEquals(GamesRoom.BALANCE_NPC + 1 + 2 * 6, b.npc.id, "earth 1 isn't the first earth shade")
            assertTrue(GamesRoom.push(owner, h, 1), "air strike didn't balance it") // air strike: earth 1 to 0
            assertEquals(GamesRoom.BALANCE_NPC, b.npc.id, "the balanced orb isn't white")
            HouseGuards.clear(h)
        }
    }

    @Test fun treasureHuntStoneLeadsToTheFairy() {
        player("pohhunt") { owner ->
            val h = gamesRoom(owner)
            val spot = owner.location.transform(2, 2, 0)
            val hunt = GamesRoom.activateHunt(owner, h, Scenery(13379, owner.location.transform(-3, -3, 0)), spot)
            assertNotNull(hunt)
            assertEquals(1, owner.inventory.getAmount(GamesRoom.TREASURE_STONE), "the fairy gave no treasure stone")
            owner.location = spot.transform(-6, 0, 0)
            assertFalse(GamesRoom.feel(owner, h))
            owner.location = spot.transform(-1, -1, 0)
            assertTrue(GamesRoom.feel(owner, h), "feeling the stone beside the fairy didn't find her")
            assertEquals(0, owner.inventory.getAmount(GamesRoom.TREASURE_STONE), "the stones weren't taken back")
            HouseGuards.clear(h)
        }
    }

    @Test fun balanceBeamPutsTwoPugelFightersFaceToFaceAndKnocksTheLoserOff() {
        player("pohbeam") { owner ->
            val h = house(owner, intArrayOf(0, 5, 3) to RoomProperties.COMBAT_ROOM) { r ->
                for (hs in r.hotspots) if (hs.hotspot.name.startsWith("CR_")) hs.decorationIndex = 3 // balance beam
            }
            h.preEnter(owner, false)
            val beams = objects(h.houseRegion, 5, 3).filter { it.id in CombatRoom.BEAM }.sortedWith(compareBy({ it.location.x }, { it.location.y }))
            assertEquals(4, beams.size, "the beam isn't four tiles: ${beams.map { it.location }}")
            val left = beams.first()
            val right = beams.last()
            owner.location = left.location.transform(0, -2, 0)
            TestUtils.advanceTicks(2, false)
            // without a pugel he can't get on
            TestUtils.simulateInteraction(owner, left, 0)
            TestUtils.advanceTicks(8, false)
            assertNull(CombatRoom.ringOf(owner), "he got on the beam without a pugel")
            owner.inventory.add(core.game.node.item.Item(CombatRoom.PUGEL))
            owner.equipment.replace(core.game.node.item.Item(1277), core.game.container.impl.EquipmentContainer.SLOT_WEAPON) // a bronze sword
            TestUtils.simulateInteraction(owner, left, 0)
            TestUtils.advanceTicks(10, false)
            assertEquals(CombatRoom.Ring.BEAM, CombatRoom.ringOf(owner), "stand-on didn't put him on the beam: at ${owner.location}")
            assertEquals(beams[1].location, owner.location, "he isn't on the left middle tile")
            assertEquals(CombatRoom.PUGEL, owner.equipment.get(core.game.container.impl.EquipmentContainer.SLOT_WEAPON)?.id, "he isn't wielding the pugel")
            assertEquals(1, owner.inventory.getAmount(1277), "his sword wasn't put away")
            assertEquals(CombatRoom.PUGEL_RENDER, owner.appearance.renderAnimation, "he isn't in the beam's balancing stance")
            // he can't walk off the beam
            assertFalse(h.zone.move(owner, owner.location, owner.location.transform(0, -1, 0)), "he walked off the beam")
            guest("pohbeamguest", h, right.location.transform(0, 2, 0)) { g ->
                TestUtils.advanceTicks(2, false)
                g.inventory.add(core.game.node.item.Item(CombatRoom.PUGEL))
                TestUtils.simulateInteraction(g, right, 0)
                TestUtils.advanceTicks(10, false)
                assertEquals(beams[2].location, g.location, "the second fighter isn't on the right middle tile")
                assertTrue(CombatRoom.allows(owner, g, core.game.node.entity.combat.CombatStyle.MELEE, false) == true, "pugel fighters can't fight on the beam")
                // the loser is knocked off, healed, and gets his own sword back
                CombatRoom.beaten(owner)
                TestUtils.advanceTicks(6, false)
                assertNull(CombatRoom.ringOf(owner))
                assertTrue(owner.location !in beams.map { it.location }, "he's still on the beam")
                assertEquals(1277, owner.equipment.get(core.game.container.impl.EquipmentContainer.SLOT_WEAPON)?.id, "his sword didn't go back on")
                assertEquals(1, owner.inventory.getAmount(CombatRoom.PUGEL), "the rack's pugel didn't stay in his pack")
            }
        }
    }
}
