package content.quest.asafirstresort

import content.skill.hunter.BoxTrapNode
import content.skill.hunter.HunterManager
import content.skill.hunter.TrapNode
import content.skill.hunter.TrapWrapper
import content.skill.hunter.Traps
import content.quest.asafirstresort.AsAFirstResort.Companion.ATTR_BANDOS
import content.quest.asafirstresort.AsAFirstResort.Companion.ATTR_MUD
import content.quest.asafirstresort.AsAFirstResort.Companion.ATTR_RELEASED
import content.quest.asafirstresort.AsAFirstResort.Companion.ATTR_SALT
import content.quest.asafirstresort.AsAFirstResort.Companion.BIRD_NPCS
import content.quest.asafirstresort.AsAFirstResort.Companion.BUGS_CLEARED
import content.quest.asafirstresort.AsAFirstResort.Companion.CHOMPIES_ON
import content.quest.asafirstresort.AsAFirstResort.Companion.FIRE_LIT
import content.quest.asafirstresort.AsAFirstResort.Companion.FUEL
import content.quest.asafirstresort.AsAFirstResort.Companion.FUEL_NAMES
import content.quest.asafirstresort.AsAFirstResort.Companion.KEBBIT_NPCS
import content.quest.asafirstresort.AsAFirstResort.Companion.MISCHIEF
import content.quest.asafirstresort.AsAFirstResort.Companion.PESTS_CLEARED
import content.quest.asafirstresort.AsAFirstResort.Companion.PLATYPUS_NPCS
import content.quest.asafirstresort.AsAFirstResort.Companion.SEEGUD_MEANING
import content.quest.asafirstresort.AsAFirstResort.Companion.STONES_TOLD
import content.quest.asafirstresort.AsAFirstResort.Companion.SWAPPED
import content.quest.asafirstresort.AsAFirstResort.Companion.TESS_TAUGHT
import content.quest.asafirstresort.AsAFirstResort.Companion.VB_BIRDS
import content.quest.asafirstresort.AsAFirstResort.Companion.VB_KEBBITS
import content.quest.asafirstresort.AsAFirstResort.Companion.VB_PLATYPUS
import content.quest.asafirstresort.AsAFirstResort.Companion.VB_POOLS
import content.quest.asafirstresort.AsAFirstResort.Companion.VB_RELEASED
import content.quest.asafirstresort.AsAFirstResort.Companion.done
import content.quest.asafirstresort.AsAFirstResort.Companion.pitAttr
import content.quest.asafirstresort.AsAFirstResort.Companion.setStage
import content.quest.asafirstresort.AsAFirstResort.Companion.stage
import content.quest.asafirstresort.AsAFirstResort.Companion.stones
import content.quest.asafirstresort.AsAFirstResort.Companion.wanted
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.impl.ForceMovement
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Everything in Oo'glog the player touches for As a First Resort...: who talks, Chargurr's spit and fire, the five
 * pool fires and Seegud's stones, the smouldering lures and the creatures that follow them into traps, the platypus
 * shore, and after the opening the pools themselves, the rock passage over the mud bath and the gangplank.
 */
class AsAFirstResortListeners : InteractionListener, LoginListener {

    companion object {
        /** Pool fire pits (cache wrappers, varbits 4349-4353) in [AsAFirstResort.POOL_KEYS] order. */
        val PITS = intArrayOf(29176, 29177, 29178, 29179, 29180)

        /** Rocks to climb into each pool and the pool's water (upstream MR !2053's borders), in POOL_KEYS order. */
        val POOL_ROCKS = arrayOf(intArrayOf(29004, 29005), intArrayOf(29018), intArrayOf(29057, 29058), intArrayOf(29031, 29032), intArrayOf(29044, 29045))
        val POOL_AREAS = arrayOf(
            ZoneBorders(2592, 2859, 2600, 2862, 0),   // mud bath
            ZoneBorders(2533, 2853, 2542, 2856, 0),   // sulphur spring
            ZoneBorders(2522, 2842, 2527, 2848, 0),   // Bandos pool
            ZoneBorders(2555, 2861, 2559, 2866, 0),   // salt-water spring
            ZoneBorders(2572, 2863, 2577, 2866, 0),   // thermal bath
        )
        private val SWIM = Animation(1139)

        val PLANTS = intArrayOf(Items.FEVER_GRASS_12574, Items.TANSYMUM_12576, Items.LAVENDER_12572)
        val SMOULDERING = intArrayOf(Items.SMOULDERING_FEVER_GRASS_12578, Items.SMOULDERING_TANSYMUM_12580, Items.SMOULDERING_LAVENDER_12579)
        const val ATTR_LURE = "afr:lure"
        private const val ATTR_BOULDER = "afr:boulder"   // the deadfall boulder last seen, for the way back from a kebbit

        private val KEBBIT_NODE: TrapNode by lazy { Traps.DEAD_FALL.nodes.first { 7039 in it.npcIds } }
        private val BIRD_NODE: TrapNode by lazy { Traps.BIRD_SNARE.nodes.first { 7031 in it.npcIds } }
        private val PLATYPUS_NODE: TrapNode by lazy { BoxTrapNode(PLATYPUS_NPCS, 48, 0.0, arrayOf(Item(Items.PLATYPUS_12547)), 1, content.skill.hunter.CatchRate(6, 268)) }

        private enum class React { FOLLOW, ATTACK, FLEE, NONE }

        /**
         * The quest helper's kebbit hunt (puzzle afr-kebbits): one deadfall at a time inside the walls. Check a trap that
         * caught; else at the nearest boulder set the deadfall and bait it, then free a hand and light fever grass beside it
         * while the kebbit follows in. A kebbit beyond the lure's reach of the boulder is fetched first with the grass
         * unlit and lit in its reach. The grass smoulders 50 ticks and a trap stands 100, so neither is started until the
         * other's time is short (on a 100 ms world a trap set before a fetch collapsed, and grass lit before the trap burnt
         * out). Null when all four are caught.
         */
        fun kebbitMove(player: Player): Map<String, Any>? {
            if (VB_KEBBITS.all { getVarbit(player, it) == 1 }) return null
            fun tile(l: Location, name: String) = mapOf("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
            fun travel(l: Location) = mapOf("action" to mapOf("travel" to true), "target" to tile(l, "Oo'glog"))
            val trap = (HunterManager.getInstance(player) as HunterManager?)?.traps?.firstOrNull { it.type == Traps.DEAD_FALL }
            if (trap?.reward != null) return mapOf("action" to mapOf("option" to "Check"), "target" to tile(trap.`object`.location, trap.`object`.name))
            val ids = Traps.DEAD_FALL.settings.nodeIds
            val near = (-15..15).flatMap { dx -> (-15..15).mapNotNull { dy -> getScenery(player.location.transform(dx, dy, 0)) } }
                .filter { it.id in ids }.minByOrNull { it.location.getDistance(player.location) }
            near?.let { setAttribute(player, ATTR_BOULDER, it.location) }
            val boulder = trap?.`object`?.location ?: near?.location ?: getAttribute<Location?>(player, ATTR_BOULDER, null) ?: return null
            val kebbit = core.game.world.map.RegionManager.getLocalNPCs(boulder, 30)
                .filter { it.id in KEBBIT_NPCS && it.isActive && !it.isInvisible && getVarbit(player, bitFor(it.id)) == 0 }
                .minByOrNull { it.location.getDistance(boulder) }
            val lit = inEquipment(player, Items.SMOULDERING_FEVER_GRASS_12578)
            fun light(): Map<String, Any> = getItemFromEquipment(player, EquipmentSlot.WEAPON)?.let { mapOf("action" to mapOf("item" to it.name, "option" to "Remove")) }
                ?: mapOf("action" to mapOf("use" to getItemName(Items.TINDERBOX_590), "on" to getItemName(Items.FEVER_GRASS_12574)))
            // a kebbit farther off than the lure reaches from the boulder: fetched with the grass unlit, lit in its reach
            if (kebbit != null && kebbit.location.getDistance(boulder) > 9 && !lit) {
                if (kebbit.location.getDistance(player.location) > 9) return travel(kebbit.location)
                return light()
            }
            // by the boulder (a kebbit already in reach of it, or led there): the deadfall and its bait, then the grass,
            // which smoulders only 50 ticks against the trap's 100
            if (player.location.getDistance(boulder) > 1.5) {
                // a tile beside the boulder a player can stand on (east of one of them is rock), the nearest
                val beside = (-1..1).flatMap { dx -> (-1..1).map { dy -> boulder.transform(dx, dy, 0) } }
                    .filter { it != boulder && core.game.world.map.RegionManager.isTeleportPermitted(it) }
                    .minByOrNull { it.getDistance(player.location) } ?: boulder.transform(1, 0, 0)
                return travel(beside)
            }
            if (trap == null) return mapOf("action" to mapOf("option" to "Set-trap"), "target" to tile(boulder, getScenery(boulder)?.name ?: "Boulder"))
            if (!trap.isBaited) return mapOf("action" to mapOf("use" to getItemName(Items.FEVER_GRASS_12574)), "target" to tile(boulder, trap.`object`.name))
            if (!lit) return light()
            return mapOf("action" to mapOf("wait" to true), "target" to tile(player.location, "Oo'glog"))
        }

        /**
         * The quest helper's bird and platypus hunts (puzzles afr-birds, afr-platypodes): one trap at a time. Check a trap
         * that caught; else go to the nearest creature still loose, lay the trap beside it, then free a hand and light the
         * plant it follows (tansymum, lavender) and wait while it walks onto the trap. Null when all are caught.
         */
        fun lureMove(player: Player, birds: Boolean): Map<String, Any>? {
            val bits = if (birds) VB_BIRDS else VB_PLATYPUS
            if (bits.all { getVarbit(player, it) == 1 }) return null
            val npcs = if (birds) BIRD_NPCS else PLATYPUS_NPCS
            val type = if (birds) Traps.BIRD_SNARE else Traps.BOX_TRAP
            val plant = if (birds) Items.TANSYMUM_12576 else Items.LAVENDER_12572
            fun tile(l: Location, name: String) = mapOf("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
            val trap = (HunterManager.getInstance(player) as HunterManager?)?.traps?.firstOrNull { it.type == type }
            if (trap?.reward != null) return mapOf("action" to mapOf("option" to "Check"), "target" to tile(trap.`object`.location, trap.`object`.name))
            if (trap == null) {
                val loose = core.game.world.map.RegionManager.getLocalNPCs(player.location, 40)
                    .filter { it.id in npcs && it.isActive && !it.isInvisible && getVarbit(player, bitFor(it.id)) == 0 }
                    .minByOrNull { it.location.getDistance(player.location) } ?: return null
                if (loose.location.getDistance(player.location) > 5) return mapOf("action" to mapOf("travel" to true), "target" to tile(loose.location, "Oo'glog"))
                return mapOf("action" to mapOf("item" to getItemName(if (birds) Items.BIRD_SNARE_10006 else Items.BOX_TRAP_10008), "option" to "Lay"))
            }
            if (player.location.getDistance(trap.`object`.location) > 1.5) return mapOf("action" to mapOf("travel" to true), "target" to tile(trap.`object`.location, "Oo'glog"))
            if (!inEquipment(player, SMOULDERING[PLANTS.indexOf(plant)]))
                return getItemFromEquipment(player, EquipmentSlot.WEAPON)?.let { mapOf("action" to mapOf("item" to it.name, "option" to "Remove")) }
                    ?: mapOf("action" to mapOf("use" to getItemName(Items.TINDERBOX_590), "on" to getItemName(plant)))
            return mapOf("action" to mapOf("wait" to true), "target" to tile(player.location, "Oo'glog"))
        }

        /** Tess's lesson: kebbits love fever grass and bite at tansymum; wimpy birds love tansymum, flee fever grass and peck at lavender; platypodes love lavender and spur at fever grass. */
        private fun react(npcId: Int, lure: Int): React = when (npcId) {
            in KEBBIT_NPCS -> when (lure) { Items.SMOULDERING_FEVER_GRASS_12578 -> React.FOLLOW; Items.SMOULDERING_TANSYMUM_12580 -> React.ATTACK; else -> React.NONE }
            in BIRD_NPCS -> when (lure) { Items.SMOULDERING_TANSYMUM_12580 -> React.FOLLOW; Items.SMOULDERING_FEVER_GRASS_12578 -> React.FLEE; else -> React.ATTACK }
            else -> when (lure) { Items.SMOULDERING_LAVENDER_12579 -> React.FOLLOW; Items.SMOULDERING_FEVER_GRASS_12578 -> React.ATTACK; else -> React.NONE }
        }

        private fun bitFor(npcId: Int): Int = when (npcId) {
            in KEBBIT_NPCS -> VB_KEBBITS[KEBBIT_NPCS.indexOf(npcId)]
            in BIRD_NPCS -> VB_BIRDS[BIRD_NPCS.indexOf(npcId)]
            else -> VB_PLATYPUS[PLATYPUS_NPCS.indexOf(npcId)]
        }

        fun inPool(player: Player): Int = POOL_AREAS.indexOfFirst { it.insideBorder(player) }

        /** All creatures dealt with: the kebbits squashed, the birds snared, the four platypodes at the shore. */
        fun checkPests(player: Player) {
            if (stage(player) >= PESTS_CLEARED) return
            if (VB_KEBBITS.all { getVarbit(player, it) == 1 } && VB_BIRDS.all { getVarbit(player, it) == 1 } && getAttribute(player, ATTR_RELEASED, 0) >= 4)
                setStage(player, PESTS_CLEARED)
        }
    }

    override fun login(player: Player) {
        if (stage(player) > 0) AsAFirstResort.sync(player)
        if (getAttribute(player, ATTR_SALT, 0L) > platform.clock.GameClock.millis()) saltRun(player) // academy: game clock
    }

    override fun defineListeners() {
        // ---- who talks ----
        talk(intArrayOf(7051)) { TessDialogue() }
        talk(intArrayOf(7047)) { BalneaDialogue() }
        talk(intArrayOf(7053, 7054, 7055, 7056)) { ChargurrDialogue() }
        talk(intArrayOf(7057)) { SnurghDialogue() }
        talk(intArrayOf(7058, 7063, 7099, 7102)) { KringkDialogue() }
        talk(intArrayOf(7052)) { SeegudDialogue() }
        talk(intArrayOf(7048)) { FrawdDialogue() }
        talk(intArrayOf(7062)) { MugghDialogue() }
        talk(intArrayOf(7059, 7061, 7100, 7101)) { ThumpDialogue() }
        talk(intArrayOf(7104)) { DawgDialogue() }
        talk(intArrayOf(7077)) { GlumDialogue() }
        // the children: the pool each plays by (0 mud, 1 sulphur, 2 Bandos, 3 salt-water, 4 thermal); Chomp and I'rk swapped the stones
        val children = mapOf(7067 to 2, 7068 to 1, 7069 to 3, 7070 to 4, 7071 to 0, 7072 to 2, 7073 to 1, 7074 to 3, 7075 to 4, 7076 to 0)
        on(children.keys.toIntArray(), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, OgreChildDialogue(children[node.id] ?: 3, node.id == 7074 || node.id == 7071), node as NPC)
            return@on true
        }
        on(intArrayOf(29108, 29106), IntType.SCENERY, "talk-to") { player, _ -> openDialogue(player, GrimechinDialogue(), NPC(7063)); return@on true }
        on(intArrayOf(4105, 29103), IntType.SCENERY, "talk-to") { player, _ -> openDialogue(player, SalonCustomerDialogue(), NPC(7063)); return@on true }

        // ---- Chargurr's cooking fire ----
        onUseWith(IntType.NPC, intArrayOf(Items.ACHEY_TREE_LOGS_2862, Items.EUCALYPTUS_LOGS_12581, Items.RAW_CHOMPY_2876, *AsAFirstResort.SPEARS), 7053, 7055) { player, _, with ->
            DialogueLabeller.open(player, ChargurrDialogue(), with as NPC)
            return@onUseWith true
        }
        on(intArrayOf(29098, 29095), IntType.SCENERY, "light") { player, _ -> lightChargurr(player); return@on true }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, 29098, 29095, 29096) { player, _, _ -> lightChargurr(player); return@onUseWith true }
        on(intArrayOf(29088, 29089), IntType.SCENERY, "chop") { player, _ ->
            sendNPCDialogue(player, 7053, "Hey! You no cut down those treesies! Me needs dem for de spit!")
            return@on true
        }

        // ---- the pool fires ----
        onUseAnyWith(IntType.SCENERY, *PITS) { player, used, with -> usePit(player, used.asItem(), PITS.indexOf(with.id)); return@onUseAnyWith true }
        on(PITS, IntType.SCENERY, "check", "check-contents") { player, node -> checkPit(player, PITS.indexOf(node.id)); return@on true }

        // ---- the smouldering lures ----
        onUseWith(IntType.ITEM, Items.TINDERBOX_590, *PLANTS) { player, _, with -> smoulder(player, with.id); return@onUseWith true }
        on(SMOULDERING, IntType.ITEM, "extinguish") { player, node -> burnOut(player, node.id); return@on true }

        // ---- the platypus shore ----
        onUseWith(IntType.SCENERY, Items.PLATYPUS_12547, 29112) { player, used, _ -> release(player, used.asItem()); return@onUseWith true }

        // ---- the pools ----
        for (pool in POOL_ROCKS.indices) {
            on(POOL_ROCKS[pool], IntType.SCENERY, "climb-over") { player, node -> climbPool(player, node, pool); return@on true }
        }

        // ---- the gangplank (the rock passage, 29 Agility, is content.skill.agility.RockPassageShortcut's) ----
        on(29168, IntType.SCENERY, "cross") { player, _ -> teleport(player, Location(2627, 2857, 1)); return@on true }
        on(29169, IntType.SCENERY, "cross") { player, _ -> teleport(player, Location(2622, 2857, 0)); return@on true }
    }

    private fun talk(ids: IntArray, make: () -> DialogueLabeller) {
        on(ids, IntType.NPC, "talk-to", "talk") { player, node -> DialogueLabeller.open(player, make(), node as NPC); return@on true }
    }

    // ------------------------------------------------------------------ Chargurr

    private fun lightChargurr(player: Player) {
        val s = stage(player)
        if (s < CHOMPIES_ON) { sendNPCDialogue(player, 7053, "Human, what you doing? It not time to start fire yet!"); return }
        if (s >= FIRE_LIT) { sendMessage(player, "The fire is already burning nicely."); return }
        if (!inInventory(player, Items.TINDERBOX_590)) { sendMessage(player, "You need a tinderbox to light the fire."); return }
        animate(player, 733)
        lock(player, 3)
        runTask(player, 3) {
            setStage(player, FIRE_LIT)
            sendMessage(player, "The fire catches and the chompies begin to roast.")
        }
    }

    // ------------------------------------------------------------------ the pool fires

    private fun usePit(player: Player, item: Item, pool: Int) {
        val s = stage(player)
        if (s >= BUGS_CLEARED || getVarbit(player, VB_POOLS[pool]) == 3) { sendMessage(player, "This aromatic fire seems to be an effective insect repellent."); return }
        if (item.id == Items.TINDERBOX_590) { lightPit(player, pool); return }
        val fuel = FUEL.indexOf(item.id)
        if (fuel < 0 || s < STONES_TOLD) { sendPlayerDialogue(player, "I probably shouldn't add items that aren't on Seegud's list."); return }
        if (!removeItem(player, Item(item.id, 1))) return
        animate(player, 827)
        setAttribute(player, pitAttr(pool), getAttribute(player, pitAttr(pool), 0) or (1 shl fuel))
        setVarbit(player, VB_POOLS[pool], 1, true)
        sendMessage(player, "You place the ${FUEL_NAMES[fuel]} in the fire pit.")
    }

    private fun checkPit(player: Player, pool: Int) {
        if (getVarbit(player, VB_POOLS[pool]) == 3 || stage(player) >= BUGS_CLEARED) { sendMessage(player, "This aromatic fire seems to be an effective insect repellent."); return }
        val inside = getAttribute(player, pitAttr(pool), 0)
        if (inside == 0) { sendMessage(player, "There is nothing but ashes and char in this fire pit."); return }
        sendMessage(player, "You have put the following items into the fire pit:")
        FUEL_NAMES.indices.filter { inside and (1 shl it) != 0 }.forEach { sendMessage(player, FUEL_NAMES[it]) }
    }

    private fun lightPit(player: Player, pool: Int) {
        val s = stage(player)
        val inside = getAttribute(player, pitAttr(pool), 0)
        if (s < STONES_TOLD || inside == 0) { sendMessage(player, "There is nothing but ashes and char in this fire pit."); return }
        animate(player, 733)
        lock(player, 2)
        setAttribute(player, pitAttr(pool), 0)
        setVarbit(player, VB_POOLS[pool], 2, true)
        if (s >= SWAPPED && inside == wanted(pool, stones(player))) {
            setVarbit(player, VB_POOLS[pool], 3, true)
            sendMessage(player, "The pungent smell makes the insects disperse.")
            if (VB_POOLS.all { getVarbit(player, it) == 3 }) setStage(player, BUGS_CLEARED)
            return
        }
        if (s == STONES_TOLD && inside == wanted(pool, SEEGUD_MEANING.let { m -> IntArray(5) { m[it] } })) {
            sendMessage(player, "The fire has a pungent aroma, but it doesn't seem to have any effect on the insects.")
            findLocalNPC(player, 7074)?.let { sendChat(it, "Hee hee hee *snort* hee!") }
            setStage(player, MISCHIEF)
            openDialogue(player, MischiefDialogue(), NPC(7074))
        } else {
            sendMessage(player, "The fire has a pungent aroma, but it doesn't seem to have any effect on the insects. Perhaps I need to try a different combination of materials.")
        }
        runTask(player, 4) {
            if (getVarbit(player, VB_POOLS[pool]) == 2) setVarbit(player, VB_POOLS[pool], 0, true)
            sendMessage(player, "You let the fire die out.")
        }
    }

    // ------------------------------------------------------------------ the smouldering lures

    private fun smoulder(player: Player, plant: Int) {
        val lit = SMOULDERING[PLANTS.indexOf(plant)]
        if (getItemFromEquipment(player, EquipmentSlot.WEAPON) != null) {
            sendMessage(player, "You need a free hand to hold the smouldering ${getItemName(plant).lowercase()}.")
            return
        }
        if (!removeItem(player, Item(plant, 1))) return
        player.equipment.replace(Item(lit), EquipmentSlot.WEAPON.ordinal)
        player.appearance.sync()
        sendMessage(player, "You light the ${getItemName(plant).lowercase()} and it begins to smoulder.")
        val token = getWorldTicks()
        setAttribute(player, ATTR_LURE, token)
        GameWorld.Pulser.submit(object : Pulse(2, player) {
            var cycles = 0
            override fun pulse(): Boolean {
                if (getAttribute(player, ATTR_LURE, -1) != token || !player.isActive) return true
                if (!inEquipment(player, lit) && !inInventory(player, lit)) return true
                if (++cycles >= 25) { burnOut(player, lit); return true }
                if (inEquipment(player, lit)) lure(player, lit)
                return false
            }
        })
    }

    private fun burnOut(player: Player, lit: Int) {
        removeAttribute(player, ATTR_LURE)
        val gone = if (inEquipment(player, lit)) removeItem(player, Item(lit, 1), Container.EQUIPMENT) else removeItem(player, Item(lit, 1))
        if (!gone) return
        player.appearance.sync()
        addItemOrDrop(player, Items.ASHES_592)
        sendMessage(player, "Your ${getItemName(lit).lowercase()} disintegrates to ashes.")
    }

    /** One lure tick: the quest's creatures near the player follow, flee or attack, and a follower stepping onto a set trap is caught. */
    private fun lure(player: Player, lit: Int) {
        val s = stage(player)
        if (s < TESS_TAUGHT || s >= PESTS_CLEARED) return
        for (npc in findLocalNPCs(player, KEBBIT_NPCS + BIRD_NPCS + PLATYPUS_NPCS, 10)) {
            if (getVarbit(player, bitFor(npc.id)) == 1 || npc.isInvisible) continue
            when (react(npc.id, lit)) {
                React.FOLLOW -> {
                    if (!catchAtTrap(player, npc)) forceWalk(npc, player.location, "smart")
                }
                React.ATTACK -> {
                    if (npc.location.getDistance(player.location) <= 1.5) strike(player, npc)
                    else forceWalk(npc, player.location, "smart")
                }
                React.FLEE -> {
                    val dx = Integer.signum(npc.location.x - player.location.x) * 4
                    val dy = Integer.signum(npc.location.y - player.location.y) * 4
                    forceWalk(npc, npc.location.transform(dx, dy, 0), "smart")
                }
                React.NONE -> {}
            }
        }
    }

    private fun strike(player: Player, npc: NPC) {
        face(npc, player, 2)
        when (npc.id) {
            in KEBBIT_NPCS -> {
                impact(player, RandomFunction.random(1, 3))
                if (RandomFunction.random(4) == 0) registerTimer(player, spawnTimer("disease", 5))
            }
            in BIRD_NPCS -> impact(player, RandomFunction.random(1, 4))
            else -> applyPoison(player, npc, 28)
        }
    }

    private fun catchAtTrap(player: Player, npc: NPC): Boolean {
        val type = when (npc.id) { in KEBBIT_NPCS -> Traps.DEAD_FALL; in BIRD_NPCS -> Traps.BIRD_SNARE; else -> Traps.BOX_TRAP }
        val reach = if (type == Traps.DEAD_FALL) 2.5 else 1.5
        val wrapper: TrapWrapper = HunterManager.getInstance(player).traps.firstOrNull {
            it.type == type && !it.isCaught && !it.isBusy && it.reward == null &&
                it.`object`.location.getDistance(npc.location) <= reach && (type != Traps.DEAD_FALL || it.isBaited)
        } ?: return false
        val node = when (type) { Traps.DEAD_FALL -> KEBBIT_NODE; Traps.BIRD_SNARE -> BIRD_NODE; else -> PLATYPUS_NODE }
        if (type == Traps.DEAD_FALL) type.settings.canCatch(wrapper, npc)   // sets which way the deadfall drops
        npc.lock(3)
        npc.walkingQueue.reset()
        npc.pulseManager.clear()
        wrapper.busyTicks = 3
        wrapper.ticks = wrapper.ticks + 4
        GameWorld.Pulser.submit(type.settings.getCatchPulse(wrapper, node, npc, true))
        setVarbit(player, bitFor(npc.id), 1, true)
        when {
            npc.id in KEBBIT_NPCS && VB_KEBBITS.all { getVarbit(player, it) == 1 } -> sendMessage(player, "You have now cleared all 4 diseased kebbits from Oo'glog.")
            npc.id in BIRD_NPCS && VB_BIRDS.all { getVarbit(player, it) == 1 } -> sendMessage(player, "You have now cleared all 5 wimpy birds from Oo'glog.")
        }
        checkPests(player)
        return true
    }

    // ------------------------------------------------------------------ the platypus shore

    private fun release(player: Player, item: Item) {
        val released = getAttribute(player, ATTR_RELEASED, 0)
        if (released >= 4 || !AsAFirstResort.RELEASE_SPOT.insideBorder(player)) { sendMessage(player, "Nothing interesting happens."); return }
        if (!removeItem(player, Item(item.id, 1))) return
        lock(player, 3)
        animate(player, 827)
        setAttribute(player, ATTR_RELEASED, released + 1)
        setVarbit(player, VB_RELEASED[released], 1, true)
        sendMessage(player, "The platypus seems grateful to be released in such a lovely location.")
        runTask(player, 2) {
            AsAFirstResort.platypusGift(player)
            if (released + 1 == 4) sendMessage(player, "You have relocated all 4 platypodes.")
            checkPests(player)
        }
    }

    // ------------------------------------------------------------------ the pools

    private fun climbPool(player: Player, node: Node, pool: Int) {
        val inside = inPool(player) == pool
        if (!inside) {
            if (!done(player)) { sendMessage(player, "You won't be able to enter the pool until Oo'glog is open for business."); return }
            if (player.familiarManager.hasFamiliar()) { sendMessage(player, "You can't take a follower into the pool with you."); return }
        }
        lock(player, 3)
        val dest = node.location.transform(Location.getDelta(player.location, node.location))
        val direction = Direction.getDirection(player.location, node.location)
        if (inside) {
            ForceMovement.run(player, node.location, dest, Animation(8694), Animation(8694), direction, 8)
            player.appearance.setDefaultAnimations()
            player.appearance.sync()
            runTask(player, 2) { soak(player, pool) }
        } else {
            ForceMovement.run(player, player.location, dest, Animation(8698), Animation(8698), direction, 13)
            player.appearance.setAnimations(SWIM)
            player.appearance.sync()
            sendMessage(player, when (pool) {
                0 -> "You climb into the warm, glorious mud."
                else -> "You jump into the limpid waters."
            })
        }
    }

    /** What each pool does as you climb out (the 2009 wiki's Spa page). */
    private fun soak(player: Player, pool: Int) {
        val now = platform.clock.GameClock.millis() // academy: game clock
        when (pool) {
            0 -> {
                val hunter = getStatLevel(player, Skills.HUNTER)
                setTempLevel(player, Skills.HUNTER, hunter + maxOf(1, hunter / 10))
                setAttribute(player, ATTR_MUD, now + 20 * 60_000L)
                sendMessage(player, "After a bath in such luxuriant mud, you feel your Hunter skills are extra keen.")
            }
            1 -> {
                val prayer = getStatLevel(player, Skills.PRAYER)
                player.skills.setPrayerPoints((prayer + maxOf(1, prayer / 10)).toDouble())
                sendMessage(player, "Your soul feels serene after your rest. Your Prayer points have been restored.")
            }
            2 -> {
                setAttribute(player, ATTR_BANDOS, now + 20 * 60_000L)
                sendMessage(player, "You feel the favour of Bandos wash over you.")
            }
            3 -> {
                val minutes = 10 + 15 * getStatLevel(player, Skills.AGILITY) / 99
                setAttribute(player, ATTR_SALT, now + minutes * 60_000L)
                player.settings.setRunEnergy(100.0)
                saltRun(player)
                sendMessage(player, "You feel energised and hastened after your relaxing soak.")
            }
            4 -> {
                curePoison(player)
                removeTimer(player, "disease")
                registerTimer(player, spawnTimer("poison:immunity", 1000))
                val max = player.skills.maximumLifepoints
                player.skills.setLifepoints(maxOf(player.skills.lifepoints, max + max / 10))
                sendMessage(player, "You feel restored and invigorated.")
            }
        }
    }

    /** The salt-water spring: run energy stays full until the soak wears off. */
    private fun saltRun(player: Player) {
        if (getAttribute(player, "afr:salt-running", false)) return
        setAttribute(player, "afr:salt-running", true)
        GameWorld.Pulser.submit(object : Pulse(2, player) {
            override fun pulse(): Boolean {
                if (!player.isActive) { removeAttribute(player, "afr:salt-running"); return true }
                if (getAttribute(player, ATTR_SALT, 0L) <= platform.clock.GameClock.millis()) { // academy: game clock
                    removeAttribute(player, "afr:salt-running")
                    sendMessage(player, "The effects of the salt-water spring have worn off.")
                    return true
                }
                player.settings.setRunEnergy(100.0)
                return false
            }
        })
    }
}
