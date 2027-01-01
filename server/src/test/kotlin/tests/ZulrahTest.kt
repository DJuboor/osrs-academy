package tests

import TestUtils
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.skill.Skills
import core.api.registerTimer
import core.api.spawnTimer
import core.game.node.item.Item
import content.boss.zulrah.Venom
import content.boss.zulrah.ZulAndra
import content.boss.zulrah.Zulrah
import content.boss.zulrah.ZulrahRotation
import content.boss.zulrah.ZulrahRotation.Act
import content.boss.zulrah.ZulrahRotation.Form
import content.boss.zulrah.ZulrahRotation.Spot
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Zulrah (content.boss.zulrah): the rotations as OSRS's guide gives them, venom, the priestess's keeping. */
class ZulrahTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun scalesStackAndDartsLoadIntoAChargedBlowpipeAnotherKindSwappedIn() {
        Assertions.assertTrue(core.cache.def.impl.ItemDefinition.forId(content.boss.zulrah.ZulrahItems.SCALES).isStackable, "Zulrah's scales don't stack")
        content.boss.zulrah.ZulrahItems.Listener().defineListeners()
        TestUtils.getMockPlayer("blowpipedarts").use { p ->
            val z = content.boss.zulrah.ZulrahItems
            p.inventory.add(Item(z.BLOWPIPE, 1, 500), Item(Items.ADAMANT_DART_810, 100), Item(Items.RUNE_DART_811, 50))
            core.game.interaction.InteractionListeners.run(p.inventory[1], p.inventory[0], core.game.interaction.IntType.ITEM, p)
            Assertions.assertEquals(Items.ADAMANT_DART_810 to 100, z.loadedDart(p), "darts used on a charged blowpipe")
            core.game.interaction.InteractionListeners.run(p.inventory.toArray().first { it?.id == Items.RUNE_DART_811 }!!, p.inventory[0], core.game.interaction.IntType.ITEM, p)
            Assertions.assertEquals(Items.RUNE_DART_811 to 50, z.loadedDart(p), "another kind swaps in")
            Assertions.assertEquals(100, p.inventory.getAmount(Items.ADAMANT_DART_810), "the darts it held come back")
        }
    }

    @Test fun theChestIsReachedFromInsideItsHut() {
        val at = core.game.world.map.Location.create(2196, 3052, 0)
        val chest = (-3..3).flatMap { x -> (-3..3).map { y -> at.transform(x, y, 0) } }
            .firstNotNullOf { core.game.world.map.RegionManager.getObject(it)?.takeIf { s -> s.id == ZulAndra.CHEST } }
        TestUtils.getMockPlayer("zul-chest").use { p ->
            p.location = at
            val path = core.game.world.map.path.Pathfinder.find(p, chest)
            Assertions.assertTrue(path.isSuccessful && !path.isMoveNear, "chest ${chest.location} turned ${chest.rotation}")
        }
    }

    @Test fun theItemsThisWorldAddsAreNotedAndTheirTeleportsStack() {
        val def = { id: Int -> core.cache.def.impl.ItemDefinition.forId(id) }
        for (id in 15710..15717) { // the anti-venoms
            val note = def(def(id).noteId)
            Assertions.assertTrue(note.isStackable && !note.isUnnoted && note.isTradeable && note.noteId == id && note.name == def(id).name, "$id's note")
        }
        TestUtils.getMockPlayer("antivenom-notes").use { p ->
            p.bank.add(Item(15714, 101))
            Assertions.assertEquals(101, Item(15714, 101).let { p.inventory.add(Item(it.noteChange, it.amount)); p.inventory.getAmount(def(15714).noteId) })
            Assertions.assertEquals(27, p.inventory.freeSlots())
        }
        for (id in listOf(15664, 15720)) Assertions.assertTrue(def(id).isStackable, def(id).name) // Trollheim's tablet, Zul-Andra's scroll
    }

    /** A pack and a bank saved with the scrolls one to a slot come back with one stack that holds them all, and it is used and banked as one. */
    @Test fun scrollsSavedOneToASlotComeBackAsAStack() {
        fun saved(vararg slots: Pair<Int, Item>) = org.json.simple.JSONArray().apply {
            for ((slot, item) in slots) add(org.json.simple.JSONObject(mapOf("slot" to "$slot", "id" to "${item.id}", "amount" to "${item.amount}", "charge" to "${item.charge}")))
        }
        val scroll = content.boss.zulrah.ZulrahItems.ZUL_ANDRA_TELEPORT
        TestUtils.getMockPlayer("scrolls").use { p ->
            p.inventory.parse(saved(2 to Item(scroll), 5 to Item(4151), 6 to Item(scroll), 9 to Item(scroll), 11 to Item(4151)))
            Assertions.assertEquals(listOf(3, 1, 1), p.inventory.toArray().filterNotNull().map { it.amount }, "one stack of three; whips stay one to a slot")
            p.bank.parse(saved(0 to Item(995, 7), 1 to Item(scroll, 2), 2 to Item(4151), 3 to Item(scroll), 4 to Item(995 + 1000)))
            Assertions.assertEquals(3, p.bank.getAmount(scroll))
            Assertions.assertTrue(p.inventory.remove(Item(scroll)))
            p.bank.addItem(2, 28)
            Assertions.assertEquals(0 to 5, p.inventory.getAmount(scroll) to p.bank.getAmount(scroll), "none lost, none made")
            p.bank.takeItem(p.bank.getSlot(Item(scroll)), 5)
            Assertions.assertEquals(5 to 0, p.inventory.getAmount(scroll) to p.bank.getAmount(scroll))
            Assertions.assertEquals(listOf(995, 4151, 1995), p.bank.toArray().filterNotNull().map { it.id }, "the rest of the bank closed up in its order")
        }
    }

    @Test fun theFourRotationsHaveOsrssPhases() {
        Assertions.assertEquals(listOf(11, 11, 12, 13), ZulrahRotation.ROTATIONS.map { it.size })
        for (r in ZulrahRotation.ROTATIONS) {
            Assertions.assertEquals(ZulrahRotation.Phase(Form.GREEN, Spot.MIDDLE, listOf(Act.Clouds(4))), r.first(), "every rotation opens green in the middle with four barrages")
            Assertions.assertEquals(Form.GREEN, r.last().form)
            Assertions.assertEquals(Spot.MIDDLE, r.last().spot)
        }
        Assertions.assertEquals(Form.RED, ZulrahRotation.ROTATIONS[0][1].form, "Crimson A: red second")
        Assertions.assertEquals(Form.GREEN, ZulrahRotation.ROTATIONS[2][1].form, "Serp: green second")
        Assertions.assertEquals(Form.BLUE, ZulrahRotation.ROTATIONS[3][1].form, "Tanz: blue second")
    }

    @Test fun theJadPhasesAlternateFromTheRightSide() {
        Assertions.assertEquals(Act.Jad(10, rangedFirst = true), ZulrahRotation.ROTATIONS[0][8].acts[0])
        Assertions.assertEquals(Spot.WEST, ZulrahRotation.ROTATIONS[1][8].spot)
        Assertions.assertEquals(Act.Jad(10, rangedFirst = false), ZulrahRotation.ROTATIONS[2][9].acts[0])
        Assertions.assertEquals(Act.Jad(8, rangedFirst = false), ZulrahRotation.ROTATIONS[3][10].acts[0])
    }

    @Test fun afterTheLastPhaseTheRotationGoesOnFromItsSecond() {
        Assertions.assertEquals(1, ZulrahRotation.next(0, 10))
        Assertions.assertEquals(5, ZulrahRotation.next(3, 4))
    }

    @Test fun venomHitsSixThenTwoMoreEachTimeToTwenty() {
        TestUtils.getMockPlayer("zulrah-venom").use { p ->
            val venom = Venom.Active()
            venom.source = p
            registerTimer(p, venom)
            val hits = (1..10).map { val d = venom.damage; venom.run(p); d }
            Assertions.assertEquals(listOf(6, 8, 10, 12, 14, 16, 18, 20, 20, 20), hits)
        }
    }

    @Test fun antiVenomCuresAndKeepsVenomOffAWhile() {
        TestUtils.getMockPlayer("zulrah-antivenom").use { p ->
            Venom.apply(p, p)
            Assertions.assertTrue(Venom.isVenomed(p))
            Venom.cure(p, 45)
            Assertions.assertFalse(Venom.isVenomed(p))
            Venom.apply(p, p)
            Assertions.assertFalse(Venom.isVenomed(p), "immune for 45 seconds")
            Assertions.assertTrue(Venom.immunityLeft(p) > 0)
        }
    }

    @Test fun anAntipoisonDrunkWhileEnvenomedEndsTheVenom() {
        TestUtils.getMockPlayer("zulrah-antipoison").use { p ->
            val venom = Venom.Active()
            venom.source = p
            registerTimer(p, venom)
            Assertions.assertTrue(venom.run(p), "venom runs on")
            registerTimer(p, core.game.system.timer.impl.PoisonImmunity().getTimer(100)) // the test registry has no poison:immunity to spawn
            Assertions.assertFalse(venom.run(p), "the antipoison turns it away")
        }
    }

    @Test fun nothingToObserveOutsideTheShrine() {
        TestUtils.getMockPlayer("zulrah-observe").use { p ->
            Assertions.assertNull(ZulrahRotation.observe(p))
            Assertions.assertEquals(0, ZulrahRotation.observeEntries(p).size)
        }
    }

    @Test fun thePriestessKeepsWhatADeathLeftWithHer() {
        TestUtils.getMockPlayer("zulrah-held").use { p ->
            Zulrah.setHeld(p, listOf(Item(4151, 1, 1000), Item(995, 5000, 1000)))
            Assertions.assertEquals(listOf(4151 to 1, 995 to 5000), Zulrah.heldItems(p).map { it.id to it.amount })
            Zulrah.setHeld(p, emptyList())
            Assertions.assertTrue(Zulrah.heldItems(p).isEmpty())
        }
    }

    @Test fun theShrineIsOsrsUOfLandInTheSwamp() {
        for (r in listOf(7720, 7721)) core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(r))
        Assertions.assertTrue(core.game.world.map.RegionManager.isTeleportPermitted(Zulrah.ARRIVE), "the boat lands on the U's base")
        Assertions.assertTrue(core.game.world.map.RegionManager.isTeleportPermitted(core.game.world.map.Location.create(1943, 2629, 0)), "the west arm")
        Assertions.assertFalse(core.game.world.map.RegionManager.isTeleportPermitted(core.game.world.map.Location.create(1948, 2627, 0)), "the swamp between the arms")
    }

    /**
     * Zulrah could not be attacked in about half of her forms. Wherever Zulrah surfaces, darts (5
     * tiles, as the blowpipe) reach her from the island; the east, west and south spots stood six tiles south of OSRS's
     * and darts reached the south one from nowhere.
     */
    @Test fun dartsReachZulrahFromTheIslandAtEverySpot() {
        for (r in listOf(7720, 7721)) core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(r))
        val island = (1940..1956).flatMap { x -> (2618..2632).map { y -> core.game.world.map.Location.create(x, y, 0) } }
            .filter { core.game.world.map.RegionManager.isTeleportPermitted(it) }
        TestUtils.getMockPlayer("zulrah-darts").use { p ->
            p.equipment.replace(Item(org.rs09.consts.Items.DRAGON_DARTP_PLUS_PLUS_11234, 100), core.api.EquipmentSlot.WEAPON.ordinal)
            val from = Spot.values().associateWith { spot ->
                val z = core.game.node.entity.npc.NPC.create(Form.GREEN.npc, core.game.world.map.Location.create(Zulrah.MIDDLE.x + spot.dx, Zulrah.MIDDLE.y + spot.dy, 0))
                z.init()
                try {
                    island.count { t -> p.location = t; p.getSwingHandler(true).canSwing(p, z) != core.game.node.entity.combat.InteractionType.NO_INTERACT }
                } finally { z.clear() }
            }
            Assertions.assertTrue(from.values.all { it >= 6 }, "island tiles (of ${island.size}) darts reach Zulrah from, by spot: $from")
        }
    }

    @Test fun zulAndraIsOsrssVillageSouthOfPortTyras() {
        for (r in listOf(8751, 8495, 8496)) core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(r))
        Assertions.assertEquals(ZulAndra.BOAT, core.game.world.map.RegionManager.getObject(2214, 3056, 0, ZulAndra.BOAT)?.id, "the sacrificial boat at the pier's end")
        Assertions.assertEquals(ZulAndra.CHEST, core.game.world.map.RegionManager.getObject(2196, 3051, 0, ZulAndra.CHEST)?.id, "the deposit chest")
        Assertions.assertTrue(core.game.world.map.RegionManager.isTeleportPermitted(ZulAndra.SHORE), "the teleport's tile")
        for ((x, y) in listOf(2150 to 3050, 2200 to 3040)) Assertions.assertFalse(core.game.world.map.RegionManager.isTeleportPermitted(core.game.world.map.Location.create(x, y, 0)),
            "the water round the village at $x,$y (OSRS's map leaves it unblocked)")
        val spawns = core.game.system.config.NPCSpawner.spawns().filter { it.id == ZulAndra.PRIESTESS || it.id == ZulAndra.HIGH_PRIESTESS }
        Assertions.assertEquals(mapOf(ZulAndra.PRIESTESS to core.game.world.map.Location.create(2212, 3057, 0), ZulAndra.HIGH_PRIESTESS to core.game.world.map.Location.create(2192, 3055, 0)),
            spawns.associate { it.id to it.location }, "OSRS's spawn tiles, once each")
        // the High Priestess sits on a blocked tile, as in OSRS: each is talked to from a tile beside her
        for (s in spawns) Assertions.assertTrue((-1..1).any { dx -> (-1..1).any { dy -> core.game.world.map.RegionManager.isTeleportPermitted(s.location.transform(dx, dy, 0)) } },
            "nowhere to stand beside ${s.id} at ${s.location}")
        for ((x, y) in listOf(2151 to 3115, 2158 to 3122)) Assertions.assertNull(
            listOf(ZulAndra.BOAT, ZulAndra.CHEST).firstNotNullOfOrNull { core.game.world.map.RegionManager.getObject(x, y, 0, it) }, "the old shore's stand-in at $x,$y")
    }

    @Test fun quickBoardFromThePierShowsTheSerpentAndReturnsADeadPlayer() {
        for (b in listOf(Zulrah.Behavior(), Zulrah.SnakelingBehavior()))
            core.game.node.entity.npc.NPCBehavior.register(b.ids, b)
        ZulAndra.Listener().defineListeners()
        TestUtils.getMockPlayer("zul-pier", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
            p.location = core.game.world.map.Location.create(2212, 3056, 0)
            core.api.setAttribute(p, Zulrah.OFFERED, true)
            TestUtils.advanceTicks(1, false)
            val view = ClientView.watch(p)
            TestUtils.advanceTicks(2, false)
            val boat = core.game.world.map.RegionManager.getObject(2214, 3056, 0, ZulAndra.BOAT)!!
            TestUtils.simulateInteraction(p, boat, 1)
            TestUtils.advanceTicks(12, false)
            val f = requireNotNull(Zulrah.fight(p)) { "Quick-Board failed from ${p.location}" }
            try {
                Assertions.assertTrue(f.inShrine(p))
                val z = requireNotNull(f.zulrah)
                Assertions.assertTrue(z in p.renderInfo.localNPCs)
                Assertions.assertTrue(view.differences().isEmpty(), view.differences().take(5).toString())
                p.skills.lifepoints = 1
                for (i in 1..160) {
                    TestUtils.advanceTicks(1, false)
                    if (Zulrah.fight(p) == null) break
                }
                TestUtils.advanceTicks(10, false)
                Assertions.assertNull(Zulrah.fight(p))
                Assertions.assertEquals(ZulAndra.SHORE, p.location)
                Assertions.assertFalse(z.isActive)
                Assertions.assertEquals(0, core.api.getVarp(p, Zulrah.VARP_PHASE))
            } finally { f.end() }
        }
    }

    @Test fun theBoatRowsFromTheVillageToTheShrineAndADeathThereWakesInTheVillage() {
        TestUtils.getMockPlayer("zulrah-boat").use { p ->
            p.location = ZulAndra.SHORE
            core.api.setAttribute(p, Zulrah.OFFERED, true)
            ZulAndra.board(p)
            val fight = Zulrah.fight(p)
            Assertions.assertNotNull(fight)
            Assertions.assertEquals(fight!!.local(Zulrah.ARRIVE), p.properties.teleportLocation, "rowed to the U's base in their own shrine")
            Zulrah.died(p)
            Assertions.assertNull(Zulrah.fight(p))
            Assertions.assertEquals(ZulAndra.SHORE, p.properties.teleportLocation, "back in the village")
        }
    }

    @Test fun regicidesPoisonedLakeIsStill530s() {
        core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(9008))
        val tar = (2262..2264).mapNotNull { core.game.world.map.RegionManager.getObject(it, 3127, 0) }
        Assertions.assertTrue(tar.any { it.definition.name.equals("Tar", true) }, "the coal tar on the lake's north shore: $tar")
    }

    /** The vertex labels model [id] has (the RT4 client's RawModel: the new format, ending ff ff, or the old). */
    internal fun labels(id: Int): Set<Int> {
        val b = core.cache.Cache.getIndexes()[7].getFileData(id, 0)
        fun u8(i: Int) = b[i].toInt() and 0xff
        val new = u8(b.size - 2) == 0xff && u8(b.size - 1) == 0xff
        val f = b.size - if (new) 23 else 18
        val vertices = (u8(f) shl 8) or u8(f + 1)
        val faces = (u8(f + 2) shl 8) or u8(f + 3)
        if (u8(f + if (new) 10 else 9) != 1) return emptySet()
        // the sections before the vertex labels: (texture types and) vertex flags, render types, face index types, priorities, face labels
        val sections = if (new) listOf(u8(f + 4) + vertices to true, faces to (u8(f + 5) == 1), faces to true, faces to (u8(f + 6) == 255), faces to (u8(f + 8) == 1))
            else listOf(vertices + faces to true, faces to (u8(f + 6) == 255), faces to (u8(f + 8) == 1), faces to (u8(f + 5) == 1))
        val at = sections.sumOf { (n, present) -> if (present) n else 0 }
        return (at until at + vertices).map(::u8).toSet()
    }

    /**
     * The vertex labels seq [id] moves: each frame's transforms (but an origin, type 0) as its framebase's bones. Null
     * when the cache lacks the seq, a frame of it or its framebase, as the client then draws the model still.
     */
    internal fun moves(id: Int): Set<Int>? {
        val idx = core.cache.Cache.getIndexes()
        val seq = java.nio.ByteBuffer.wrap(idx[20].getFileData(id ushr 7, id and 0x7f) ?: return null)
        // SeqType's opcodes that may come before the frames (1): replay offset (2), interleave (3), stretch (4), priorities and replay counts (5, 8-11)
        while (true) when (val op = seq.get().toInt()) { 1 -> break; 2 -> seq.short; 3 -> repeat(seq.get().toInt() and 0xff) { seq.get() }; 4 -> Unit; 5, 8, 9, 10, 11 -> seq.get(); else -> Assertions.fail<Unit>("seq $id: opcode $op before its frames") }
        val n = seq.short.toInt() and 0xffff
        repeat(n) { seq.short }
        val files = List(n) { seq.short.toInt() and 0xffff }
        val moved = HashSet<Int>()
        for (file in files) {
            val frame = idx[0].getFileData(seq.short.toInt() and 0xffff, file) ?: return null
            val base = idx[1].getFileData(((frame[0].toInt() and 0xff) shl 8) or (frame[1].toInt() and 0xff), 0) ?: return null
            val count = base[0].toInt() and 0xff
            // 530's framebase: count, types, shadow flags, part masks (2 bytes each), bone counts, bones
            var at = 1 + 5 * count
            val bones = List(count) { t -> base[1 + 4 * count + t].toInt() and 0xff }.map { c -> (at until at + c).map { base[it].toInt() and 0xff }.also { at += c } }
            for (t in 0 until (frame[2].toInt() and 0xff)) if (frame[3 + t].toInt() != 0 && base[1 + t].toInt() != 0) moved += bones[t]
        }
        return moved
    }

    @Test fun zulAndrasFiresSmokeAndPriestessesAnimate() {
        val placed = listOf(8751, 8495).flatMap { r ->
            val region = core.game.world.map.RegionManager.forId(r)
            core.game.world.map.Region.load(region)
            region.chunks.flatMap { it.flatMap { it.toList() } }.flatMap { c -> (0..7).flatMap { x -> (0..7).flatMap { y -> c.getObjects(x, y).filterNotNull() } } }
        }
        for (name in listOf("Fire", "Torch")) {
            val those = placed.filter { it.definition.name == name }
            Assertions.assertTrue(those.isNotEmpty() && those.all { it.definition.animationId != -1 }, "every $name animates: ${those.map { "${it.location} ${it.definition.animationId}" }}")
        }
        // every OSRS loc the map ports animate (OsrsMap.kt's 46000-46599), the unnamed the server never places among
        // them (the swamp's bubbles, the water's ripples): OSRS's 26, each seq in the cache whole and moving its models
        val animated = (46000..46599).map(core.cache.def.impl.SceneryDefinition::forId).filter { it.animationId != -1 }
        Assertions.assertEquals(26, animated.size, "animated ports: ${animated.map { "${it.id} ${it.name} ${it.animationId}" }}")
        for (def in animated) {
            val moved = moves(def.animationId)
            Assertions.assertNotNull(moved, "loc ${def.id}'s seq ${def.animationId} with its frames and framebase")
            // a model with no labels at all (the shrine's torch, OSRS's model 5013) is as still in OSRS
            val models = def.modelIds.map(::labels)
            Assertions.assertTrue(models.all { it.isEmpty() } || models.any { it.any { l -> l in moved!! } }, "loc ${def.id}'s seq ${def.animationId} moves none of its models' labels")
        }
        // the priestesses stand and walk by their render animation, which moves their OSRS models
        for (npc in listOf(ZulAndra.PRIESTESS, ZulAndra.HIGH_PRIESTESS)) {
            val def = core.cache.def.impl.NPCDefinition.forId(npc)
            val bas = java.nio.ByteBuffer.wrap(core.cache.Cache.getIndexes()[2].getFileData(32, def.renderAnimationId))
            Assertions.assertEquals(1, bas.get().toInt(), "render animation ${def.renderAnimationId} opens with stand and walk")
            val model = def.anIntArray868.flatMap(::labels).toSet()
            for (seq in List(2) { bas.short.toInt() and 0xffff }) {
                val moved = moves(seq)
                Assertions.assertTrue(moved != null && moved.any { it in model }, "npc $npc's seq $seq moves none of its labels")
            }
        }
    }

    @Test fun observationsDoNotDiscloseTheUnseenForkOrNextRotation() {
        for (r in 0..1) {
            Assertions.assertNull(ZulrahRotation.visibleRotation(r, 2))
            Assertions.assertNull(ZulrahRotation.visibleNext(r, 2))
            Assertions.assertNotNull(ZulrahRotation.visibleRotation(r, 3))
        }
        for ((r, phases) in ZulrahRotation.ROTATIONS.withIndex()) {
            Assertions.assertNull(ZulrahRotation.visibleNext(r, phases.lastIndex))
            Assertions.assertTrue(ZulrahRotation.prayer(phases.single { it.acts.first() is Act.Jad }).startsWith("alternate"))
        }
    }

    @Test fun aLiveShrineSurfacesAtEveryPhaseAndWraps() {
        // The lightweight test world skips ClassScanner. Install the production behaviours.
        for (b in listOf(Zulrah.Behavior(), Zulrah.SnakelingBehavior()))
            core.game.node.entity.npc.NPCBehavior.register(b.ids, b)
        for (rotation in ZulrahRotation.ROTATIONS.indices) exerciseRotation(rotation)
    }

    private fun exerciseRotation(rotation: Int) {
        TestUtils.getMockPlayer("zul-tick$rotation").use { p ->
            p.location = ZulAndra.SHORE
            core.api.setAttribute(p, Zulrah.OFFERED, true)
            var draws = 0
            Zulrah.enter(p) { (rotation + draws++) % ZulrahRotation.ROTATIONS.size }
            val fight = Zulrah.fight(p)!!
            try {
                val expected = ZulrahRotation.ROTATIONS[fight.rotation].indices.toSet()
                val seen = mutableSetOf<Int>()
                var clouds = false
                var snakes = false
                for (tick in 0..900) {
                    p.skills.lifepoints = 1000
                    TestUtils.advanceTicks(1, false)
                    // The mock session omits the client viewport. Keep adjacent regions awake as the client does.
                    if (fight.inShrine(p)) {
                        p.playerFlags.lastSceneGraph = p.location
                        core.game.world.update.MapChunkRenderer.render(p, false)
                    }
                    val z = fight.zulrah ?: continue
                    val state = core.api.getVarp(p, Zulrah.VARP_PHASE)
                    Assertions.assertEquals(fight.phase, state shr 4)
                    Assertions.assertTrue((state and (1 shl fight.rotation)) != 0)
                    if (fight.phase == 0) Assertions.assertEquals(15, state)
                    if (tick > 8) {
                        Assertions.assertTrue(z.isActive, "despawned at tick $tick, phase ${fight.phase}, hp ${z.skills.lifepoints}")
                        Assertions.assertTrue(z in core.game.world.repository.Repository.renderableNpcs, "off-list tick $tick, position ${z.location}, active ${z.location.region.isActive}")
                        Assertions.assertTrue(z.behavior is Zulrah.Behavior, "wrong behavior ${z.behavior}")
                        Assertions.assertTrue(z.location.region.isActive, "asleep at ${z.location}, player ${p.location}, active ${p.location.region.isActive}")
                        Assertions.assertTrue(fight.inShrine(p), "player still at ${p.location}")
                    }
                    Assertions.assertFalse(fight.over, "fight ended on tick $tick")
                    if (fight.diving) {
                        // Simulate a new player action replacing the current movement/combat pulse.
                        p.pulseManager.clear()
                        continue
                    }
                    val phase = ZulrahRotation.ROTATIONS[fight.rotation][fight.phase]
                    Assertions.assertEquals(phase.form.npc, z.id, "form on tick $tick")
                    Assertions.assertEquals(fight.spot(phase.spot), z.location, "position on tick $tick")
                    seen.add(fight.phase)
                    clouds = clouds || fight.clouds.isNotEmpty()
                    snakes = snakes || fight.snakelings.any { it.isActive }
                    if (fight.cycles > 0) break
                }
                Assertions.assertEquals(expected, seen)
                Assertions.assertTrue(clouds && snakes)
                Assertions.assertEquals(1, fight.cycles)
                Assertions.assertEquals(2, draws)
                Assertions.assertEquals((rotation + 1) % 4, fight.rotation)
                Assertions.assertEquals(1, fight.phase)
            } finally {
                fight.end()
            }
        }
    }

    @Test fun theWestFormIsVisibleFromTheEastArmWithExtendedNpcOffsets() {
        for (b in listOf(Zulrah.Behavior(), Zulrah.SnakelingBehavior()))
            core.game.node.entity.npc.NPCBehavior.register(b.ids, b)
        TestUtils.getMockPlayer("zul-east").use { p ->
            p.location = ZulAndra.SHORE
            TestUtils.advanceTicks(1, false)
            val view = ClientView.watch(p)
            TestUtils.advanceTicks(2, false)
            Zulrah.enter(p) { 3 }
            val fight = requireNotNull(Zulrah.fight(p))
            try {
                TestUtils.advanceTicks(8, false)
                val z = requireNotNull(fight.zulrah)
                core.api.teleport(p, fight.local(1953, 2623))
                TestUtils.advanceTicks(2, false)
                core.api.teleport(z, fight.spot(Spot.WEST))
                TestUtils.advanceTicks(2, false)
                Assertions.assertEquals(-17, z.location.x - p.location.x)
                Assertions.assertNull(view.npcTile(z.index))
                p.session.clientInfo = core.game.node.entity.player.info.ClientInfo(0, 0, 765, 503).also { it.capabilities = "Z" }
                repeat(3) {
                    TestUtils.advanceTicks(1, false)
                    Assertions.assertEquals(z.location.x to z.location.y, view.npcTile(z.index))
                }
                core.api.teleport(z, fight.spot(Spot.EAST))
                TestUtils.advanceTicks(2, false)
                Assertions.assertEquals(z.location.x to z.location.y, view.npcTile(z.index))
                Assertions.assertTrue(view.found.isEmpty(), view.found.values.take(4).toString())
            } finally { fight.end() }
        }
    }

    @Test fun aSnakelingCannotLockThePlayerOutOfAttackingZulrah() {
        for (b in listOf(Zulrah.Behavior(), Zulrah.SnakelingBehavior()))
            core.game.node.entity.npc.NPCBehavior.register(b.ids, b)
        TestUtils.getMockPlayer("zul-snake").use { p ->
            p.location = ZulAndra.SHORE
            p.properties.isRetaliating = false
            TestUtils.advanceTicks(1, false)
            ClientView.watch(p)
            TestUtils.advanceTicks(2, false)
            Zulrah.enter(p) { 3 }
            val fight = Zulrah.fight(p)!!
            try {
                for (tick in 0..180) {
                    p.skills.lifepoints = 1000
                    TestUtils.advanceTicks(1, false)
                    if (fight.snakelings.any { it.isActive }) break
                }
                val snake = fight.snakelings.first { it.isActive }
                val boss = fight.zulrah!!
                core.api.setAttribute(p, "combat-attacker", snake)
                core.api.setAttribute(p, "combat-time", platform.clock.GameClock.millis() + 6000L)
                Assertions.assertTrue(core.game.world.map.zone.MapZone.checkMulti(p, boss, false))
                Assertions.assertTrue(Zulrah.ShrineZone.ignoreMultiBoundaries(snake, p))
                val stranger = core.game.node.entity.npc.NPC(boss.id, boss.location)
                Assertions.assertFalse(Zulrah.ShrineZone.ignoreMultiBoundaries(p, stranger))
                core.api.setAttribute(p, "combat-attacker", boss)
                Assertions.assertTrue(core.game.world.map.zone.MapZone.checkMulti(p, snake, false))
                fight.end()
                Assertions.assertFalse(Zulrah.ShrineZone.ignoreMultiBoundaries(p, boss))
            } finally { if (!fight.over) fight.end() }
        }
    }

    @Test fun aFamiliarFightsZulrahAndItsSnakelingsForItsOwnerAlone() {
        for (b in listOf(Zulrah.Behavior(), Zulrah.SnakelingBehavior()))
            core.game.node.entity.npc.NPCBehavior.register(b.ids, b)
        class Hydra(owner: core.game.node.entity.player.Player) : content.skill.summoning.Familiar(owner, 6811, 4900, 12025, 6) {
            override fun construct(owner: core.game.node.entity.player.Player, id: Int) = Hydra(owner)
            override fun specialMove(special: content.skill.summoning.FamiliarSpecial) = false
            override fun getIds() = intArrayOf(6811)
        }
        TestUtils.getMockPlayer("zul-familiar").use { p -> TestUtils.getMockPlayer("zul-other").use { other ->
            p.location = ZulAndra.SHORE
            p.properties.isRetaliating = false
            TestUtils.advanceTicks(1, false)
            ClientView.watch(p)
            TestUtils.advanceTicks(2, false)
            Zulrah.enter(p) { 3 }
            val fight = Zulrah.fight(p)!!
            try {
                for (tick in 0..180) {
                    p.skills.lifepoints = 1000
                    TestUtils.advanceTicks(1, false)
                    if (fight.snakelings.any { it.isActive }) break
                }
                val (mine, strangers) = Hydra(p) to Hydra(other)
                for (foe in listOf(fight.zulrah!!, fight.snakelings.first { it.isActive })) {
                    Assertions.assertTrue(foe.behavior.canBeAttackedBy(foe, mine, core.game.node.entity.combat.CombatStyle.MAGIC, false), "${foe.name}")
                    Assertions.assertTrue(Zulrah.ShrineZone.ignoreMultiBoundaries(mine, foe))
                    Assertions.assertFalse(Zulrah.ShrineZone.ignoreMultiBoundaries(strangers, foe))
                }
                Assertions.assertFalse(fight.zulrah!!.behavior.canBeAttackedBy(fight.zulrah!!, strangers, core.game.node.entity.combat.CombatStyle.MAGIC, false))
                Assertions.assertFalse(Zulrah.ShrineZone.ignoreMultiBoundaries(mine, p), "never its owner")
            } finally { fight.end() }
        } }
    }

    @Test fun aKillLeavesTheScrollOnlyWhereTheWorldHasIt() {
        val saved = core.ServerConstants.ZULRAH_EXIT_SCROLL
        try {
            for (on in listOf(true, false)) {
                core.ServerConstants.ZULRAH_EXIT_SCROLL = on
                TestUtils.getMockPlayer("zul-scroll-$on").use { p ->
                    p.location = ZulAndra.SHORE
                    Zulrah.enter(p) { 0 }
                    val fight = Zulrah.fight(p)!!
                    TestUtils.advanceTicks(8, false)
                    Assertions.assertTrue(fight.inShrine(p))
                    fight.killed()
                    val scrolls = (-5..5).flatMap { x -> (-5..5).map { y -> p.location.transform(x, y, 0) } }
                        .count { core.game.world.map.RegionManager.getObject(it)?.id == Zulrah.EXIT_SCROLL }
                    Assertions.assertEquals(if (on) 1 else 0, scrolls, "world.zulrah_exit_scroll $on")
                    Assertions.assertEquals(1, Zulrah.killCount(p), "the kill counts either way")
                    Assertions.assertTrue(p.zoneMonitor.teleport(0, null), "their own teleport works on the island")
                    fight.end()
                }
            }
        } finally { core.ServerConstants.ZULRAH_EXIT_SCROLL = saved }
    }

    @Test fun aPlayerCanFinishTheFightWithARuneCrossbow() {
        for (b in listOf(Zulrah.Behavior(), Zulrah.SnakelingBehavior()))
            core.game.node.entity.npc.NPCBehavior.register(b.ids, b)
        content.skill.AttackListener().defineListeners()
        TestUtils.getMockPlayer("zul-bolts", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
            p.location = ZulAndra.SHORE
            p.skills.setStaticLevel(Skills.RANGE, 99)
            p.skills.setStaticLevel(Skills.HITPOINTS, 99)
            p.properties.isRetaliating = false
            p.equipment.replace(Item(Items.RUNE_CROSSBOW_9185), EquipmentContainer.SLOT_WEAPON)
            // Fixed combat rolls isolate the crossbow's reach from runs of missed shots.
            platform.rl.Rolls.group(listOf(p), 0L, 0)
            p.equipment.replace(Item(9144, 1000), EquipmentContainer.SLOT_ARROWS)
            EquipmentContainer.updateBonuses(p)
            Assertions.assertEquals(0, Zulrah.killCount(p))
            TestUtils.advanceTicks(1, false)
            val view = ClientView.watch(p)
            TestUtils.advanceTicks(2, false)
            Zulrah.enter(p) { 0 }
            val fight = Zulrah.fight(p)!!
            try {
                // Isolate reachability and damage from eating and prayer policy.
                for (tick in 0..1800) {
                    p.skills.lifepoints = 1000
                    TestUtils.advanceTicks(1, false)
                    if (fight.over) break
                    val z = fight.zulrah ?: continue
                    val state = core.api.getVarp(p, Zulrah.VARP_PHASE)
                    Assertions.assertEquals(fight.phase, state shr 4)
                    Assertions.assertTrue((state and (1 shl fight.rotation)) != 0)
                    if (fight.phase == 0) Assertions.assertEquals(15, state)
                    val pulse = p.properties.combatPulse
                    if (!fight.diving && z in p.renderInfo.localNPCs && (pulse.getVictim() !== z || !pulse.isAttacking)) {
                        val option = z.interaction.options.indexOfFirst { it != null && it.name.equals("Attack", true) }
                        Assertions.assertTrue(option >= 0, "No Attack option on Zulrah")
                        core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.NpcAction(p, option, z.clientIndex))
                    }
                }
                TestUtils.advanceTicks(32, false) // finish the death animation and drops
                Assertions.assertEquals(1, Zulrah.killCount(p), "hp=${fight.zulrah?.skills?.lifepoints} phase=${fight.phase} bolts=${p.equipment.getNew(EquipmentContainer.SLOT_ARROWS).amount}")
                Assertions.assertTrue(fight.snakelings.isEmpty() && fight.clouds.isEmpty())
                Assertions.assertTrue(view.found.isEmpty(), view.found.values.take(4).toString())
                // the scroll beside the player takes them back to the village
                ZulAndra.Listener().defineListeners()
                val scroll = (-1..1).flatMap { x -> (-1..1).map { y -> p.location.transform(x, y, 0) } }
                    .firstNotNullOf { core.game.world.map.RegionManager.getObject(it)?.takeIf { s -> s.id == Zulrah.EXIT_SCROLL } }
                TestUtils.simulateInteraction(p, scroll, scroll.definition.options.indexOf("Teleport"))
                TestUtils.advanceTicks(12, false)
                Assertions.assertEquals(ZulAndra.SHORE, p.location)
                Assertions.assertNull(core.game.world.map.RegionManager.getObject(scroll.location)?.takeIf { it.id == Zulrah.EXIT_SCROLL })
            } finally {
                fight.end()
            }
        }
    }
}
