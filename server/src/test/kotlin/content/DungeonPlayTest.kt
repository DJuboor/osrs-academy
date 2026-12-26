package content

import MockSession
import TestUtils
import content.minigame.dungeoneering.*
import core.api.inEquipment
import core.api.inInventory
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.InterfaceListeners
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** What a party meets in play on Daemonheim's floors, beyond each piece's own test: what is there, for whom, and that it works. */
class DungeonPlayTest {
    companion object { init { Sweep.boot() } }

    private fun with(tag: String, s: DungeonSettings, level: Int = 1, seed: Long = 1L, party: Int = 1, body: (List<Player>, Dungeon) -> Unit) {
        val ps = (1..party).map { i -> TestUtils.getMockPlayer("dgplay-$tag-$i") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                for (k in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(k, if (k == Skills.HITPOINTS) maxOf(10, level) else level); p.skills.setLevel(k, level) }
                p.skills.updateCombatLevel(); p.skills.lifepoints = p.skills.maximumLifepoints
            }
            val d = Dungeon(s, ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            body(ps, d)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    private fun tiles(d: Dungeon, room: Int) = (0 until 16).flatMap { x -> (0 until 16).map { y -> d.map.roomBase(room).transform(x, y, 0) } }
    private fun lying(d: Dungeon, room: Int) = tiles(d, room).toSet().let { t -> GroundItemManager.getItems().filter { it.location in t } }

    @Test fun the_behemoth_does_not_fight_while_it_eats() {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(9, it) == Boss.GLUTTONOUS_BEHEMOTH }
        with("eat", DungeonSettings(9, 1, DungeonSize.SMALL, 1), 99, seed) { (p), d ->
            d.open(d.layout.boss)
            val b = d.bossMonster!!.fight as Behemoth; val npc = b.npc
            npc.isAggressive = false
            p.properties.isRetaliating = false
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2); TestUtils.advanceTicks(1, false)
            npc.properties.combatPulse.stop()
            npc.skills.lifepoints = npc.skills.maximumLifepoints / 3
            TestUtils.advanceTicks(2, false)
            assertNotNull(b.eating, "it goes to its carcass")
            npc.onImpact(p, BattleState(p, npc))
            assertFalse(npc.properties.combatPulse.isAttacking, "a hit turned it from its meal")
            p.properties.teleportLocation = b.carcasses[0].transform(2, 0, 0); TestUtils.advanceTicks(2, false)
            assertNull(b.eating)
            var walked = 0
            while (npc.location != npc.properties.spawnLocation && walked++ < 15) TestUtils.advanceTicks(1, false)
            assertEquals(npc.properties.spawnLocation, npc.location, "driven off it, it walks back to its spot")
            TestUtils.advanceTicks(1, false)
            npc.properties.combatPulse.stop()
            npc.onImpact(p, BattleState(p, npc))
            assertTrue(npc.properties.combatPulse.isAttacking, "back on its spot, it fights back")
        }
    }

    @Test fun a_hit_from_beyond_a_door_starts_no_fight_back() = with("beyond", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { (p), d ->
        val room = d.layout.rooms.first { d.layout.role[it] == RoomRole.NORMAL && d.layout.parent[it] == d.layout.start }
        val side = Side.values().first { d.layout.neighbour(d.layout.start, it) == room }
        d.open(room)
        d.guards[room].orEmpty().forEach { it.clear() }
        val m = DungeonMonster(Monsters.pick("Giant rat", 5)!!, d.front(room, side.opposite), d, room).also { it.init() }
        p.properties.isRetaliating = true
        p.properties.teleportLocation = d.front(d.layout.start, side); TestUtils.advanceTicks(1, false)
        val stood = p.location
        p.onImpact(m, BattleState(m, p))
        assertFalse(p.properties.combatPulse.isAttacking, "a monster beyond the door set the player walking at the wall")
        TestUtils.advanceTicks(3, false)
        assertEquals(stood, p.location)
        p.properties.teleportLocation = d.map.tile(room, 8, 8); TestUtils.advanceTicks(2, false)
        p.properties.combatPulse.stop()
        p.onImpact(m, BattleState(m, p))
        assertTrue(p.properties.combatPulse.isAttacking, "in its room it is fought back")
        m.clear()
    }

    /** 601's spit (spot 1488) is modelled 30 to 95 units off the ground already: the usual start height drew it over the hydra's head. */
    @Test fun a_hydra_spits_from_its_own_head() {
        val hydras = Monsters.byName.getValue("Hydra")
        assertTrue(hydras.size > 5)
        for ((id, _) in hydras) assertEquals(0, NPCDefinition.forId(id).getConfiguration<Int>(core.game.system.config.NPCConfigParser.PROJECTILE_HEIGHT, 42), "hydra $id")
    }

    @Test fun a_floors_monsters_sound_as_their_surface_kinds_do() = with("sounds", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { _, d ->
        val room = d.layout.start
        for ((name, attack) in listOf("Giant rat" to org.rs09.consts.Sounds.RAT_ATTACK_710, "Hydra" to org.rs09.consts.Sounds.BIG_SEASNAKE_ATTACK_791)) {
            val m = DungeonMonster(Monsters.byName.getValue(name).first().first, d.map.tile(room, 8, 8), d, room).also { it.init() }
            assertEquals(attack, m.getAudio(0)?.id, name)
            for (i in 1..2) assertNotNull(m.getAudio(i), "$name $i")
            m.clear()
        }
    }

    /** Daemonheim's own creatures make 2010's sounds with their animations: nothing is played over one of those. */
    @Test fun a_monster_whose_animation_sounds_has_no_stand_in_over_it() = with("voiced", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { _, d ->
        val room = d.layout.start
        fun m(name: String) = DungeonMonster(Monsters.byName.getValue(name).first().first, d.map.tile(room, 8, 8), d, room).also { it.init() }
        val ram = m("Rammernaut"); val elemental = m("Ice elemental"); val rat = m("Giant rat")
        for (m in listOf(ram, elemental)) for (i in 0..2) assertNull(m.getAudio(i), "${m.name} $i: its animation's own")
        ram.animator.animate(ram.properties.attackAnimation)
        assertNull(ram.getAttackAudio(core.game.node.entity.combat.CombatStyle.MELEE), "its swing sounds by itself")
        assertFalse(MonsterSounds.voiced(rat.properties.attackAnimation), "a rat's doesn't: the surface rat's sounds are played")
        // every sound a floor's animation names is in the cache
        val sounds = core.cache.Cache.getIndexes()[4]
        for (m in listOf(ram, elemental)) for (a in listOf(m.properties.attackAnimation, m.properties.defenceAnimation, m.properties.deathAnimation))
            for (s in core.cache.def.impl.AnimationDefinition.forId(a.id).handledSounds.filterNotNull()) assertNotNull(sounds.getFileData(s[0] shr 8, 0), "sound ${s[0] shr 8}")
        listOf(ram, elemental, rat).forEach { it.clear() }
    }

    /** Each kind swings at its own rate (the wiki's Attack rate page); a spell or a shot has no melee grunt before it. */
    @Test fun a_kind_swings_at_its_own_rate_and_sound() = with("rate", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { _, d ->
        val room = d.layout.start
        fun m(name: String) = DungeonMonster(Monsters.byName.getValue(name).first().first, d.map.tile(room, 8, 8), d, room).also { it.init() }
        val mage = m("Forgotten mage"); val ranger = m("Forgotten ranger"); val rat = m("Giant rat")
        assertEquals(5, mage.properties.attackSpeed)
        assertNull(Monsters.attackTicks("Giant rat"), "the config's 4")
        assertNull(Monsters.attackTicks("Unholy cursebearer"), "his configs' own, by level")
        assertNull(mage.getAttackAudio(core.game.node.entity.combat.CombatStyle.MAGIC))
        assertEquals(MonsterSounds.BOW_SHOT, ranger.getAttackAudio(core.game.node.entity.combat.CombatStyle.RANGE)?.id)
        assertEquals(rat.getAudio(0)?.id, rat.getAttackAudio(core.game.node.entity.combat.CombatStyle.MELEE)?.id)
        listOf(mage, ranger, rat).forEach { it.clear() }
    }

    /** A forgotten warrior's swing and its sound are his weapon's: Jagex's own for swords and mauls, 2004's for the rest. */
    @Test fun a_forgotten_warrior_swings_and_sounds_as_his_weapon_does() = with("warriors", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { _, d ->
        val melee = core.game.node.entity.combat.CombatStyle.MELEE
        val sounds = core.cache.Cache.getIndexes()[4]
        val own = mapOf(ForgottenWeapon.LONGSWORD to setOf(7050, 7051, 7052, 7054), ForgottenWeapon.RAPIER to setOf(7050, 7051, 7052, 7054),
            ForgottenWeapon.TWO_HANDED_SWORD to (6977..6989).toSet() - 6987, ForgottenWeapon.MAUL to setOf(9206, 9208, 9214, 9219, 9220))
        val warriors = Monsters.byName.getValue("Forgotten warrior")
        for ((id, _) in warriors) assertNotNull(ForgottenWeapon.of(id), "warrior $id's weapon")
        assertEquals(231, warriors.size)
        for (w in ForgottenWeapon.values()) {
            val m = DungeonMonster(warriors.first { ForgottenWeapon.of(it.first) == w }.first, d.map.tile(d.layout.start, 8, 8), d, d.layout.start).also { it.init() }
            m.animator.animate(m.properties.attackAnimation)
            val named = core.cache.def.impl.AnimationDefinition.forId(m.properties.attackAnimation.id).handledSounds?.filterNotNull().orEmpty()
                .flatMap { s -> listOf(s[0] shr 8) + s.drop(1) }.toSet()
            val heard = own[w]
            if (heard != null) { assertEquals(heard, named, "$w"); assertNull(m.getAttackAudio(melee), "$w: its swing's own") }
            else { assertTrue(named.isEmpty(), "$w"); assertEquals(w.sound, m.getAttackAudio(melee)?.id, "$w") }
            for (s in heard ?: setOf(w.sound!!)) assertNotNull(sounds.getFileData(s, 0), "$w sound $s")
            for (i in 1..2) assertNotNull(m.getAudio(i), "$w $i")
            m.clear()
        }
        assertNull(ForgottenWeapon.of(Monsters.byName.getValue("Forgotten ranger").first().first))
    }

    /** Earth warriors and spiritual guardians hit with the mace and hammer they hold, not with a grunt; a reborn warrior's swing carries its own sounds. */
    @Test fun monsters_with_a_hammer_sound_like_one() = with("hammers", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { _, d ->
        for (name in listOf("Earth warrior", "Reborn warrior", "Spiritual guardian")) for ((id, _) in Monsters.byName.getValue(name)) {
            val m = DungeonMonster(id, d.map.tile(d.layout.start, 8, 8), d, d.layout.start).also { it.init() }
            m.animator.animate(m.properties.attackAnimation)
            val sound = m.getAttackAudio(core.game.node.entity.combat.CombatStyle.MELEE)?.id
            if (name == "Reborn warrior") {
                assertNull(sound, "$name $id")
                val own = core.cache.def.impl.AnimationDefinition.forId(m.properties.attackAnimation.id).handledSounds.filterNotNull().flatMap { s -> listOf(s[0] shr 8) + s.drop(1) }
                for (s in own) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(s, 0), "$name sound $s")
            } else assertEquals(org.rs09.consts.Sounds.WARHAMMER_CRUSH_2567, sound, "$name $id")
            if (name != "Reborn warrior") for (i in 1..2) assertNotNull(m.getAudio(i), "$name $id $i")
            m.clear()
        }
    }

    /** From inside the boss room the way back out is the floor's plain door, not a black gap. */
    @Test fun the_boss_room_shows_its_way_out() = with("bossdoor", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { _, d ->
        val boss = d.layout.boss
        d.open(boss)
        val side = Side.values().first { d.layout.neighbour(boss, it) == d.layout.parent[boss] }
        assertEquals(d.loc(Dungeon.PLAIN_DOOR), d.door(boss, side)?.id)
    }

    /** A bound elemental staff is endless runes of its element as its staff is; Frozen's and Warped's statue bridges have their laid-out twins. */
    @Test fun a_bound_staff_is_endless_runes_and_the_bridges_lie_out() {
        val p = TestUtils.getMockPlayer("dgplay-staff")
        try {
            p.equipment.replace(Item(17563), 3) // Water staff (b)
            assertEquals(true, DgSpellbook.staff(p, 19181)); assertEquals(false, DgSpellbook.staff(p, 19180))
        } finally { p.close() }
        for (id in StatueBridge.STILL_BRIDGES.values) assertEquals("Bridge", core.cache.def.impl.SceneryDefinition.forId(id).name, "loc $id")
    }

    /** The toxin maze hurts the living only: one dying there, or woken and not yet moved out, is spared the hit that lands after they wake. */
    @Test fun the_toxin_hurts_only_the_living() = with("toxin", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { (p), d ->
        assertTrue(ToxinMaze.breathes(p))
        p.properties.teleportLocation = d.map.tile(d.layout.start, 7, 7)
        assertFalse(ToxinMaze.breathes(p), "on the way out to the start room")
        p.properties.teleportLocation = null
        p.skills.lifepoints = 0
        assertFalse(ToxinMaze.breathes(p), "dying")
        p.skills.lifepoints = p.skills.maximumLifepoints
    }

    /**
     * Floors and rooms as 2010 had them: the whole floor multi-combat; the ghosts room three ghosts and one a member, at
     * most eight, at half their kind's life points and harmless by magic; a ferret's run; the pond's middle.
     */
    @Test fun floors_and_rooms_play_as_in_2010() = with("2010", DungeonSettings(1, 1, DungeonSize.SMALL, 1)) { (p), d ->
        assertTrue(d.map.regions.all { it.isMulticombat }, "the whole floor is multi-combat")
        var n = 0
        val near = { _: Int, _: Int -> n++; 1 + n % 14 to 1 + n / 14 }
        assertEquals(4, GhostsPuzzle.spots(GhostsPuzzle.SPOTS, 1, near).size)
        assertEquals(8, GhostsPuzzle.spots(GhostsPuzzle.SPOTS, 5, near).size)
        assertEquals(8, GhostsPuzzle.spots(GhostsPuzzle.SPOTS, 5) { _, _ -> 7 to 7 }.size, "a crowded room still gets its ghosts")
        val g = GhostsPuzzle(d, d.layout.start)
        val ghost = DungeonMonster(Monsters.pick("Ghost", 1)!!, d.map.tile(d.layout.start, 8, 8), d, d.layout.start).also { it.init() }
        val full = ghost.skills.maximumLifepoints
        val fight = g.GhostFight(ghost)
        fight.spawned()
        assertEquals(maxOf(1, full / 2), ghost.skills.lifepoints)
        assertEquals(0.0, fight.formatHit(BattleState(ghost, p).also { it.style = core.game.node.entity.combat.CombatStyle.MAGIC }, 5.0))
        assertEquals(5.0, fight.formatHit(BattleState(ghost, p).also { it.style = core.game.node.entity.combat.CombatStyle.MELEE }, 5.0))
        ghost.clear()
        // a ferret waits two ticks, then runs two tiles straight away, diagonally from a diagonal, round what blocks it
        val w = ColouredFerrets.Watch()
        assertNull(ColouredFerrets.watched(w, 5 to 5, listOf(9 to 9)), "out of sight")
        assertNull(ColouredFerrets.watched(w, 5 to 5, listOf(6 to 5)), "seen")
        assertNull(ColouredFerrets.watched(w, 5 to 5, listOf(6 to 5)), "a tick later")
        assertEquals(6 to 5, ColouredFerrets.watched(w, 5 to 5, listOf(6 to 5)))
        assertEquals(listOf(4 to 5, 3 to 5), ColouredFerrets.path(5 to 5, 6 to 5, 2) { true })
        assertEquals(listOf(4 to 4, 3 to 3), ColouredFerrets.path(5 to 5, 6 to 6, 2) { true })
        assertEquals(listOf(4 to 5), ColouredFerrets.path(5 to 5, 5 to 4, 1) { it != (5 to 6) }, "blocked: west first")
        assertEquals(listOf(7 to 7, 8 to 7, 7 to 8, 8 to 8), Pondskaters.middleOf(listOf(4 to 9, 6 to 4, 8 to 11, 11 to 6, 11 to 8)), "the key's south-west")
    }

    @Test fun the_floors_tools_go_in_the_pack() = with("tools", DungeonSettings(1, 3, DungeonSize.SMALL, 1)) { (p), _ ->
        val pick = Supplies.byName.getValue("Novite pickaxe")
        assertFalse(inEquipment(p, pick), "a pickaxe in hand for a weapon")
        assertTrue(p.inventory.contains(pick, 1), "it is in the pack")
        assertTrue(inEquipment(p, Supplies.byName.getValue("Novite platebody")), "the armour is worn")
    }

    @Test fun the_smuggler_values_what_he_buys_and_keeps_it_in_its_own_tab() = with("value", DungeonSettings(1, 5, DungeonSize.SMALL, 1)) { (p), d ->
        p.inventory.clear()
        val pick = Dg.obj(16295)
        p.inventory.add(Item(pick))
        Smuggler.trade(p, d) // opens on his Resources
        PacketWriteQueue.flush(); (p.details.session as MockSession).clear()
        InterfaceListeners.run(p, core.game.component.Component(621), 155, 0, p.inventory.getSlot(Item(pick)), pick)
        PacketWriteQueue.flush()
        val said = (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1).filter { c -> c in ' '..'~' } }
        assertTrue(said.any { "will buy this item for ${Smuggler.pays(pick)} coins" in it }, "$said")
        val tools = d.smuggler.first { s -> s.stock.any { it.itemId == pick } }
        val had = tools.getContainer(p).getAmount(pick)
        d.smuggler.first().sell(p, p.inventory.getSlot(Item(pick)), 1)
        assertEquals(had + 1, tools.getContainer(p).getAmount(pick), "among his tools, not his ores")
    }

    /** The prices the client shows on a floor (/api/prices' "smuggler") are what a sale there pays, item by item; one he won't take has none. */
    @Test fun the_smugglers_price_list_is_what_he_pays() = with("pricelist", DungeonSettings(1, 5, DungeonSize.SMALL, 1)) { (p), d ->
        val list = Smuggler.prices
        val shop = d.smuggler.first()
        Smuggler.trade(p, d)
        val wrong = (Dg.DUNGEON_OBJS + Dg.objs634.values).filter { core.cache.def.impl.ItemDefinition.forId(it).isUnnoted }.mapNotNull { id ->
            p.inventory.clear(); p.inventory.add(Item(id))
            val slot = p.inventory.getSlot(Item(id)).takeIf { it >= 0 } ?: return@mapNotNull null
            val offer = shop.getSellPrice(p, slot).second
            val pays = if (offer.id == Smuggler.COINS && offer.amount > 0) offer.amount else null
            if (pays == list[id]) null else "$id ${Item(id).name}: pays $pays, listed ${list[id]}"
        }
        assertEquals(emptyList<String>(), wrong)
        assertTrue(list.size > 500, "${list.size} priced")
        val staff = Supplies.byName.getValue("Fire staff")
        p.inventory.clear(); p.inventory.add(Item(staff))
        shop.sell(p, 0, 1)
        assertEquals(list[staff], p.inventory.getAmount(Smuggler.COINS), "the coins a sale puts in the pack")
    }

    /** No room on the way to the boss or a key asks a level past the party; none asks Prayer past 99. */
    @Test fun a_puzzle_on_the_way_to_a_key_is_of_the_partys_level() {
        var checked = 0
        for (seed in 1L..60L) with("way-$seed", DungeonSettings(48, 6, DungeonSize.MEDIUM, 1), 12, seed) { _, d ->
            d.layout.rooms.filter { d.layout.role[it] == RoomRole.PUZZLE }.forEach { d.open(it) }
            val needed = (d.layout.doors.values.filterIsInstance<Door.Key>().flatMap { d.layout.pathTo(it.keyRoom).dropLast(1) } + d.layout.criticalPath).toSet()
            for ((room, z) in d.puzzles) for (s in 0 until Skills.NUM_SKILLS) {
                if (room in needed) { checked++; assertTrue(z.level(s) <= 12, "seed $seed: ${z.javaClass.simpleName} asks ${z.level(s)} on the way") }
                assertTrue(s != Skills.PRAYER || z.level(s) <= 99, "Prayer ${z.level(s)}")
            }
        }
        assertTrue(checked > 500)
    }

    /** A floor whose plan has a [puzzle] room, opened. */
    private fun puzzle(puzzle: Puzzle, party: Int = 1, level: Int = 50, body: (List<Player>, Dungeon, Int) -> Unit) {
        for (seed in 1L..400L) {
            var found = false
            with("pz-$puzzle-$seed", DungeonSettings(48, 6, DungeonSize.MEDIUM, party), level, seed, party) { ps, d ->
                val room = d.layout.rooms.firstOrNull { Puzzle.of(d.plan.getValue(it).template) == puzzle } ?: return@with
                found = true; d.open(room); body(ps, d, room)
            }
            if (found) return
        }
        fail<Unit>("no seed has $puzzle")
    }

    /** A puzzle's one crystal, ring or chisel stays on the floor when its bearer goes, and a room for two is done by the one left. */
    @Test fun a_member_who_leaves_does_not_shut_a_puzzle() {
        puzzle(Puzzle.LODESTONE_POWER, party = 2) { (a, b), d, room ->
            val crystal = Dg.obj(LodestonePower.CRYSTAL)
            lying(d, room).single { it.id == crystal }.let { GroundItemManager.destroy(it) }
            a.inventory.add(Item(crystal)); a.location = d.map.tile(room, 7, 2)
            assertEquals(-1, Smuggler.pays(crystal), "nor is it sold")
            d.leave(a, false)
            assertTrue(lying(d, room).any { it.id == crystal }, "the crystal went with its bearer")
            assertSame(d, Dungeon.of(b))
        }
        puzzle(Puzzle.FOLLOW_THE_LEADER, party = 2) { (a, b), d, room ->
            val r = d.puzzles.getValue(room) as FollowTheLeader
            assertEquals(2, r.active)
            d.leave(a, false)
            b.location = r.tile(FollowTheLeader.PADS[0].first, FollowTheLeader.PADS[0].second)
            TestUtils.advanceTicks(3, false)
            assertNotNull(r.asked, "the statues wait for a second who is gone")
        }
    }

    @Test fun the_statue_goes_only_onto_its_plate() = puzzle(Puzzle.STATUE_BRIDGE) { (p), d, room ->
        val r = d.puzzles.getValue(room) as StatueBridge
        core.api.addItem(p, Dg.obj634(StatueBridge.LUMP))
        r.use(p, r.locs(StatueBridge.BROKEN).first(), "repair")
        val s: NPC = r.statue!!; val at = s.location; val plate = r.locs(StatueBridge.PLATE).first().location
        for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            if (at.transform(dx, dy, 0) == plate) continue
            p.location = at.transform(-dx, -dy, 0)
            r.push(p, s); TestUtils.advanceTicks(2, false)
            assertEquals(at, s.location, "pushed where nothing brings it back")
        }
    }

    @Test fun a_floor_grows_only_what_its_party_can_work() {
        for (level in listOf(1, 35, 99)) for (seed in 1L..4L) with("grow-$level-$seed", DungeonSettings(1, 6, DungeonSize.MEDIUM, 1), level, seed) { _, d ->
            d.layout.rooms.forEach { d.open(it) }
            for (room in d.layout.rooms) if (d.layout.role[room] == RoomRole.NORMAL) for (l in tiles(d, room)) for (o in RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY)) {
                val (kind, tier) = o?.let { Resource.of(it.id) } ?: continue
                assertTrue(kind.level(tier) <= level, "level $level meets $kind of level ${kind.level(tier)}")
            }
            assertTrue(d.resources.tiers.values.all { Resource.CHEST.level(it) <= level }, "chests ${d.resources.tiers.values}")
        }
    }

    @Test fun a_marked_monster_wears_the_partys_arrow_till_it_dies() = with("mark", DungeonSettings(1, 1, DungeonSize.SMALL, 2), party = 2) { ps, d ->
        val room = d.layout.rooms.first { d.layout.role[it] == RoomRole.NORMAL }
        d.open(room)
        val m = DungeonMonster(Monsters.pick("Giant rat", 5)!!, d.map.tile(room, 7, 7), d, room).also { it.init() }
        assertTrue(InteractionListeners.run(m.id, IntType.NPC, "mark", ps[0], m)); TestUtils.advanceTicks(2, false)
        assertSame(m, d.marked)
        assertTrue(ps.all { it.hintIconManager.getIcon(0) != null }, "every member sees it")
        m.finalizeDeath(ps[0])
        assertNull(d.marked)
        assertTrue(ps.all { it.hintIconManager.getIcon(0) == null })
    }

    /** The same page: a level 100 at complexity 1 "will rarely encounter a monster with a level higher than, say, 60"; a lone one is "say 100 for a level 95
     *  player"; "a level 3 player won't encounter a level 100 zombie". And the main page (2010 and 2011): the higher the floor, the stronger. */
    @Test fun a_floors_monsters_are_of_the_partys_level() {
        fun lone(best: Int, floor: Int, c: Int, size: DungeonSize = DungeonSize.SMALL, n: Int = 1) = Monsters.level(best, DungeonSettings(floor, c, size, n)) * 3 / 2
        assertTrue(lone(100, 1, 1) in 45..60, "level 100, floor 1, complexity 1: ${lone(100, 1, 1)}")
        assertTrue(lone(95, 35, 6, DungeonSize.MEDIUM) in 90..105, "level 95, floor 35: ${lone(95, 35, 6, DungeonSize.MEDIUM)}")
        assertTrue(lone(3, 60, 6, DungeonSize.LARGE, 5) < 10)
        for (f in 1 until 60) assertTrue(lone(120, f + 1, 6) >= lone(120, f, 6), "floor ${f + 1} no weaker than $f")
        assertTrue(lone(120, 60, 6) > lone(120, 1, 6))
        assertTrue(lone(120, 20, 6, DungeonSize.LARGE) > lone(120, 20, 6))
        assertTrue(lone(120, 20, 6, n = 5) > lone(120, 20, 6))
    }

    /** The wiki's Dungeoneering/Monsters, 23 November 2011: "a maximum of three monsters in a room", one more for each further member. */
    @Test fun a_room_holds_three_alone_and_one_more_a_member() {
        val rnd = Random(3)
        for (party in 1..5) assertEquals(party + 2, (0 until 600).maxOf { Monsters.room(Theme.FROZEN, 40, true, rnd, party = party).size }, "a party of $party")
        with("count", DungeonSettings(1, 1, DungeonSize.MEDIUM, 1)) { _, d ->
            d.layout.rooms.forEach { d.open(it) }
            assertTrue(d.guards.values.all { it.size <= 3 }, "alone: ${d.guards.values.map { it.size }}")
        }
    }

    /** RuneHQ's guide, 15 February 2012: "a small selection of weapons" on the resource tables from complexity 3, "weapons and armor" from 4;
     *  below 4 the side tables hold a tier-1 set of each style as well (StartRoom), so tier-1 arms and armour lie there at every complexity. */
    @Test fun the_start_rooms_tables_hold_weapons_and_armour() {
        for (floor in listOf(1, 12, 18, 36, 48)) for (c in 1..6) with("tables-$floor-$c", DungeonSettings(floor, c, DungeonSize.SMALL, 1), seed = floor * 10L + c) { (p), d ->
            val there = lying(d, d.layout.start).filter { Supplies.tier(it.id) == 1 }
            val (worn, arms) = there.partition { i -> core.api.equipSlot(i.id).let { it != null && it.ordinal != 3 } && !i.name.endsWith("arrows") }
            assertTrue(arms.isNotEmpty(), "floor $floor complexity $c weapons: ${arms.map { it.name }}")
            assertTrue(worn.isNotEmpty(), "floor $floor complexity $c armour: ${worn.map { it.name }}")
            for (i in there) {
                assertTrue(RegionManager.getRegionChunk(i.location).getObjects(i.location.chunkOffsetX, i.location.chunkOffsetY).any { it?.name == "Table" } || (-2..0).any { dx -> (-2..0).any { dy ->
                    i.location.transform(dx, dy, 0).let { l -> RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY).any { it?.name == "Table" } } } }, "${i.name} on a table")
                assertTrue(Pathfinder.find(d.home, i).let { it.isSuccessful && !it.isMoveNear }, "floor $floor: ${i.name} can be reached")
            }
            if (floor == 1) { val i = arms.first(); InteractionListeners.run(i.id, IntType.GROUNDITEM, "take", p, i).let { if (!it) i.interaction.handle(p, i.interaction[2]) }
                TestUtils.advanceTicks(15, false); assertTrue(inInventory(p, i.id), "${i.name} taken from its table") }
        }
    }

    /** What the start room's tables hold lies on their tops, spread over them, in every theme and however the room is turned: a side table's two ends are pillars. */
    @Test fun the_start_rooms_things_lie_on_table_tops_and_not_on_their_pillars() {
        for (floor in listOf(1, 12, 18, 36, 48)) for (c in listOf(6, 3, 1)) {
            val turns = HashSet<Int>()
            for (seed in 1L..40L) {
                if (turns.size == 4) break
                with("tops-$floor-$c-$seed", DungeonSettings(floor, c, DungeonSize.SMALL, 1), 99, seed) { _, d ->
                    if (!turns.add(d.plan.getValue(d.layout.start).turns and 3)) return@with
                    val at = tiles(d, d.layout.start)
                    fun table(l: core.game.world.map.Location) = RegionManager.getObject(l.x, l.y, l.z, -1, 10)?.takeIf { it.name == "Table" }
                    // a side table is four one-tile locs in a row, its tops the two with table on either side; the middle one is a loc of 3 by 2
                    val side = at.filter { l -> table(l)?.definition?.sizeX == 1 && listOf(1 to 0, 0 to 1).any { (x, y) -> table(l.transform(x, y, 0)) != null && table(l.transform(-x, -y, 0)) != null } }
                    val middle = at.mapNotNull { l -> table(l)?.takeIf { it.definition.sizeX > 1 } }.map { it.location }.distinct().single().let { sw ->
                        val across = d.plan.getValue(d.layout.start).turns and 1 == 0
                        (0 until if (across) 3 else 2).flatMap { x -> (0 until if (across) 2 else 3).map { y -> sw.transform(x, y, 0) } } }
                    val things = lying(d, d.layout.start).filter { "key" !in it.name.lowercase() }
                    val off = things.filter { it.location !in side && it.location !in middle }
                    assertEquals(4, side.size); assertTrue(things.isNotEmpty())
                    assertEquals(emptyList<String>(), off.map { it.name }, "floor $floor complexity $c seed $seed: off the tables' tops")
                    val piles = things.groupBy { it.location }
                    assertTrue(piles.values.all { it.size <= 3 }, "floor $floor complexity $c seed $seed: ${piles.values.map { p -> p.map { it.name } }}")
                    if (c <= 3) assertTrue(side.all { it in piles }, "floor $floor complexity $c seed $seed: a side table's top is bare")
                }
            }
            assertEquals(setOf(0, 1, 2, 3), turns, "every way round the start room stands")
        }
    }

    /** The middle table's fish, nine below complexity 4 and seven from it; from 4 the side table's coins; every pile is a floor obj. */
    @Test fun the_start_rooms_tables_hold_fish_and_from_complexity_4_coins() {
        for (c in listOf(2, 5)) with("fish-$c", DungeonSettings(12, c, DungeonSize.SMALL, 1), seed = 40L + c) { _, d ->
            val there = lying(d, d.layout.start)
            assertEquals(if (c <= 3) 9 else 7, there.filter { it.name in StartRoom.FISH }.sumOf { it.amount }, "complexity $c fish")
            assertEquals(c >= 4, there.any { it.id == Smuggler.COINS }, "complexity $c coins")
        }
        for (seed in 0 until 50) for (pile in StartRoom.sets(Random(seed)) + listOf(StartRoom.tools(StartRoom.Needs(true, true, true), 99, 99, Random(seed))))
            for ((n, _) in pile) assertTrue(n == StartRoom.COINS || n in Supplies.byName, "$n is a floor obj")
    }

    /** The wiki's Rooms page: the tables' equipment is at most the skill's level less 20, and "up to tier 8". */
    @Test fun the_start_rooms_tables_follow_the_partys_levels() {
        for ((level, most) in listOf(1 to 1, 29 to 1, 45 to 3, 99 to 8)) {
            val tiers = (1L..40L).flatMap { seed -> Supplies.table(6, 5, Random(seed)) { level }.flatten() }.filter { !it.first.endsWith("rune") }
                .map { (name, _) -> Supplies.tier(DungeonDrops.id(name)) ?: fail("$name has no tier") }.toSet()
            assertEquals((1..most).toSet(), tiers, "level $level")
        }
        // a caster with no Defence finds staves of his level, and only robes he can wear
        val mage = (1L..40L).flatMap { seed -> Supplies.table(6, 5, Random(seed)) { if (it == Skills.MAGIC) 99 else 1 }.map { it.first().first } }
        assertEquals(8, mage.filter { it.endsWith("staff") }.maxOf { Supplies.tier(DungeonDrops.id(it))!! })
        assertEquals(1, mage.filter { it.endsWith("hood") || it.endsWith("robe top") }.maxOf { Supplies.tier(DungeonDrops.id(it))!! })
    }

    /** The end screen's own script (634's 3273 to 3275): -7.6%, which RuneHQ's guide of 15 February 2012 gives as "an experience penalty of 7%". */
    @Test fun a_dungeon_made_for_fewer_costs_what_the_end_screen_says() =
        assertEquals(-0.076, Floors.breakdown(FloorResult(5, 0, false, DungeonSize.SMALL, 6, 1, 2, 1.0, 1.0, 1.0, 0, true)).difficulty, 1e-9)

    /** The puzzles' locs are what their rooms need in every theme's look: the vial shelves, the mining rock, the bridges, the anvils. */
    @Test fun every_themes_puzzle_locs_have_their_options() {
        val wrong = ArrayList<String>()
        for (theme in Theme.values()) for ((id, option) in listOf(ColouredRecess.SHELVES to "take-bottle", StatueBridge.ROCK to "mine", StatueBridge.BROKEN to "repair",
            WinchBridge.BRIDGE to "grapple", WinchBridge.WINCH to "operate", HookRoom.ANVIL to "smith", AgilityMaze.GROOVES to "step-onto", UnhappyGhost.COFFIN to "unlock",
            KeystoneBridge.ROCK to "mine", GrappleTightrope.CHASM to "grapple", LodestonePower.GAP to "jump-over")) {
            val d = core.cache.def.impl.SceneryDefinition.forId(Dg.loc(id, theme))
            if (d.options.orEmpty().none { it.equals(option, true) }) wrong += "$theme ${Dg.loc(id, theme)} (601's $id): ${d.name} ${d.options?.toList()} lacks $option"
        }
        assertEquals(emptyList<String>(), wrong)
        // some of Warped's rooms hold a second door and a second last groove in place of their theme's own
        for ((id, other) in listOf(MagicalConstruct.DOOR to 35281, SuspiciousGrooves.GROOVES.last() to 33921)) { assertEquals(id, Dg.loc601(Dg.loc(other))); assertTrue(Dg.loc(other) in Dg.locs(id)) }
    }

    @Test fun no_creature_or_puzzles_guard_is_far_over_its_floor() {
        val rnd = Random(5)
        for (theme in Theme.values()) for (level in listOf(5, 20, 40, 80)) for (id in (0 until 2000).flatMap { Monsters.room(theme, level, true, rnd, slayer = 99) }) {
            val n = NPCDefinition.forId(id)
            assertTrue(n.combatLevel <= level * 9 / 4 + 3, "$theme, level $level: ${n.name} ${n.combatLevel}")
        }
        // the ramokee familiars are 51 at their weakest, the mercenary leader 9
        for (seed in 0L until 150L) with("weak-$seed", DungeonSettings(1, 6, DungeonSize.MEDIUM, 1), 10, seed) { _, d ->
            val puzzles = d.layout.rooms.mapNotNull { Puzzle.of(d.plan.getValue(it).template) }
            assertFalse(Puzzle.RAMOKEE_FAMILIARS in puzzles, "seed $seed: the ramokee familiars on a level ${d.monsterLevel} floor")
        }
    }

    private fun nearby(d: Dungeon, room: Int) = d.layout.rooms.first { it == d.layout.parent[room] }.let { parent -> Side.values().first { d.layout.neighbour(room, it) == parent } }

    /** Some rooms have closets shut by an inner door: it opens, and no monster a guardian door waits on starts behind one. */
    @Test fun a_rooms_inner_doors_open_and_its_monsters_stand_on_the_near_side() {
        var doors = 0
        for (floor in listOf(1, 12, 18, 36, 48)) for (seed in 1L..3L) with("inner-$floor-$seed", DungeonSettings(floor, 6, DungeonSize.MEDIUM, 1), 99, seed) { (p), d ->
            d.layout.rooms.forEach { d.open(it) }
            for (room in d.layout.rooms) if (d.layout.role[room] == RoomRole.NORMAL) {
                val from = d.front(room, nearby(d, room))
                for (m in d.guards[room].orEmpty()) assertTrue(Pathfinder.find(from, m).let { it.isSuccessful && !it.isMoveNear },
                    "floor $floor seed $seed, template ${d.plan.getValue(room).template.x},${d.plan.getValue(room).template.y}: ${m.name} can't be reached")
                if (floor != 1 || doors > 0) continue
                val door = tiles(d, room).firstNotNullOfOrNull { l -> RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY).firstOrNull { o -> o != null && Dg.loc601(o.id) == 51258 } } ?: continue
                val way = listOf(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH)[door.rotation]
                val beyond = door.location.transform(way)
                fun open() = way.canMove(beyond)
                d.guards[room].orEmpty().forEach { it.clear() }
                assertFalse(open(), "shut to begin with")
                p.properties.teleportLocation = if (Pathfinder.find(from, beyond).let { it.isSuccessful && !it.isMoveNear }) beyond else door.location
                TestUtils.advanceTicks(1, false)
                InteractionListeners.run(door.id, IntType.SCENERY, "open", p, door); TestUtils.advanceTicks(6, false)
                assertTrue(open(), "the door let nobody through"); doors++
            }
        }
        assertTrue(doors > 0, "no inner door tried")
    }

    /** The wiki's Rooms page, July 2010 and February 2012: "One or two keys" a room; each lies on its own tile, where it can be walked to. */
    @Test fun a_rooms_keys_are_two_at_most_and_lie_apart() {
        val rules = Floors.rules(DungeonSettings(20, 6, DungeonSize.LARGE, 3)) { 99 }
        val piled = (1L..300L).count { seed -> DungeonGenerator.generate(rules, seed).doors.values.filterIsInstance<Door.Key>().groupingBy { it.keyRoom }.eachCount().values.any { it > 2 } }
        assertTrue(piled < 75, "$piled floors of 300 pile three keys in a room") // a third only where no room behind keys is left either
        for (size in DungeonSize.values()) for (c in 1..6) for (seed in 0L until 60L) {
            val l = DungeonGenerator.generate(Floors.rules(DungeonSettings(1, c, size, size.minParty)) { 60 }, seed)
            assertTrue(DungeonGenerator.solvable(l.rooms, l.parent, l.doors.filterValues { it !is Door.Skill }), "$size c$c seed $seed: a key behind its own door")
        }
        var pairs = 0
        for (seed in 1L..40L) with("keys-$seed", DungeonSettings(1, 6, DungeonSize.MEDIUM, 1), 60, seed) { _, d ->
            for ((room, keys) in d.layout.doors.values.filterIsInstance<Door.Key>().groupBy { it.keyRoom }) if (keys.size > 1 && pairs < 8) {
                d.open(room)
                val at = lying(d, room).filter { i -> keys.any { it.obj == i.id } }.map { it.location }
                assertEquals(keys.size, at.distinct().size, "seed $seed: keys on one tile"); pairs++
            }
        }
        assertTrue(pairs > 0, "no room with two keys")
    }

    /** An instance that goes to sleep by itself takes what lay in it off the world's list of items too. */
    @Test fun a_copy_gone_idle_keeps_no_items() {
        val copy = core.game.world.map.build.DynamicRegion.create(12850)
        val item = GroundItemManager.create(core.game.node.item.GroundItem(Item(995, 5), copy.baseLocation.transform(20, 20, 0), 100_000, null))
        assertTrue(GroundItemManager.getItems().any { it === item })
        assertTrue(copy.flagInactive(false))
        assertFalse(GroundItemManager.getItems().any { it === item }, "kept for good, on no tile")
    }

    /** A floor deeper, bigger, more complex or better done is worth more, and a death or a floor left less; tokens follow. */
    @Test fun a_floors_worth_rises_with_what_was_done() {
        val base = FloorResult(20, 10, false, DungeonSize.MEDIUM, 4, 2, 2, 1.0, 0.5, 0.5, 1, true)
        val xp = Floors.xp(base)
        for (f in 1 until Floors.LAST) assertTrue(Floors.xp(base.copy(floor = f + 1)) > Floors.xp(base.copy(floor = f)), "floor ${f + 1}")
        for (c in 1..5) assertTrue(Floors.xp(base.copy(complexity = c + 1)) > Floors.xp(base.copy(complexity = c)), "complexity ${c + 1}")
        for (better in listOf(base.copy(size = DungeonSize.LARGE), base.copy(prestige = 11), base.copy(bonusOpened = 1.0), base.copy(killed = 0.75), base.copy(deaths = 0)))
            assertTrue(Floors.xp(better) > xp, "$better")
        for (worse in listOf(base.copy(finished = false), base.copy(deaths = 2), base.copy(guide = true), base.copy(difficulty = 1), base.copy(repeat = true), base.copy(size = DungeonSize.SMALL)))
            assertTrue(Floors.xp(worse) < xp, "$worse")
        for (n in 0..200 step 10) assertEquals(n, Floors.tokens(10 * n))
    }
}
