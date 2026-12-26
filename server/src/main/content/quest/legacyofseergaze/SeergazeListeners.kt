package content.quest.legacyofseergaze

import content.data.skill.SkillingTool
import content.interfaces.ExperienceInterface
import content.quest.legacyofseergaze.LegacyOfSeergaze.Companion as Q
import content.quest.naturespirit.NSUtils
import core.api.*
import core.game.component.Component
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Legacy of Seergaze's objects, items and places: Paterdomus' top floor and the columbarium, the Meiyerditch
 * hideout's stores, the furnace house in the north of the ghetto, the laboratory's door, the cavern of the strange
 * stones, the parts of the Ivandis flail, the funeral pyres and the Tome of Experience. Messages are the transcript's;
 * where it has none, the line is marked as written here.
 */
class SeergazeListeners : InteractionListener {
    companion object {
        // Paterdomus
        const val TOP_LADDER = 30489
        const val CRUDE_TABLE = 30490
        const val STAIRWAY = 30533
        const val COLUMBARIUM_STAIRS = 30534
        const val WALL_STORAGE = 30535
        const val WALL_STORAGE_EMPTY = 30536
        const val LECTERN = 30567
        val RECESSES = intArrayOf(30537, 30538)
        val COLUMBARIUM_LANDING = Location(3422, 9964, 0)
        val BASEMENT_LANDING = Location(3424, 9899, 0)

        // The hideout
        const val BUNK_BED = 30491
        const val BARREL = 30511
        const val SHELF = 30513
        val TOOL_RACKS = intArrayOf(30515, 30516)
        const val CRATE = 30517
        const val INSTRUCTIONS = 30531

        // The furnace house
        const val POST = 30493
        const val POST_LADDER = 30494
        const val BEAM = 30495
        val FLOORBOARDS = intArrayOf(30496, 30497, 30501, 30502)
        val DAMAGED_WALL = intArrayOf(30498, 30499)
        const val DESTROYED_WALL = 30500
        const val FURNACE_DOOR = 30503
        val DEBRIS = intArrayOf(30505, 30506, 30507)
        const val EMPTY_FURNACE = 30508
        const val COAL_FURNACE = 30509
        const val TROUGH = 30521
        const val COAL_BARREL = 30539

        // The laboratory and the cavern
        val LAB_DOOR = intArrayOf(30522, 30523)
        const val LAB_DOOR_OPEN = 30524
        const val CORPSE = 30566
        const val STRANGE_STONES = 30529

        val POST_TOP = Location(3636, 3318, 1)
        val POST_FOOT = Location(3635, 3317, 0)
        val INSIDE_WALL = Location(3635, 3324, 1)
        val OUTSIDE_WALL = Location(3639, 3324, 1)
        val LAB_SIDE = Location(3630, 9681, 0)
        val TUNNEL_SIDE = Location(3629, 9678, 0)
        val JUTTING_WALL = intArrayOf(30555, 30556, 30557)

        private val JUMP = 3067
    }

    override fun defineListeners() {
        // ---- Paterdomus ----
        on(TOP_LADDER, IntType.SCENERY, "climb-up") { player, node ->
            if (Q.stage(player) == Q.STARTED) {
                sendMessage(player, "Perhaps you should check in with Drezel before checking out the temple. He should at least know that there are strangers about.")
            }
            ClimbActionHandler.climbLadder(player, node as Scenery, "climb-up")
            SeergazeScenes.climbedToTop(player)
            return@on true
        }

        on(CRUDE_TABLE, IntType.SCENERY, "search") { player, _ ->
            val at = Q.stage(player)
            when {
                at == Q.AMBUSH || SeergazeScenes.guardsFighting(player) -> {
                    findLocalNPCs(player, SeergazeCombat.GUARD_IDS, 10).firstOrNull()?.let { sendChat(it, "Grr, get the demonikin away from that, you scum!") }
                    sendMessage(player, "The bodyguard prevents you from searching that.")
                }
                at != Q.SEARCH_TABLE -> sendMessage(player, "You search but find nothing useful.")
                inInventory(player, Q.GLOVE) && inInventory(player, Q.BOOK_PAGE) ->
                    sendDialogue(player, "You find nothing interesting on this makeshift table, but you remember finding the page of a book and a white glove on this table. You most likely kept them somewhere for safe keeping.")
                else -> {
                    val glove = !inInventory(player, Q.GLOVE)
                    val page = !inInventory(player, Q.BOOK_PAGE)
                    if (freeSlots(player) < (if (glove) 1 else 0) + (if (page) 1 else 0)) {
                        sendMessage(player, "You don't have enough room in your backpack.")
                        return@on true
                    }
                    if (glove) addItem(player, Q.GLOVE)
                    if (page) addItem(player, Q.BOOK_PAGE)
                    setAttribute(player, Q.ATTR_EVIDENCE, true)
                    sendDialogue(player, when {
                        glove && page -> "You find a page from a book and a white glove and put them into your inventory."
                        glove -> "You find a white glove and put it into your inventory."
                        else -> "You find a page from a book and put it into your inventory."
                    })
                }
            }
            return@on true
        }
        on(Q.GLOVE, IntType.ITEM, "inspect") { player, _ ->
            sendMessage(player, "It looks like a plain white glove with a small Saradomin symbol stitched into it.")
            return@on true
        }
        on(Q.BOOK_PAGE, IntType.ITEM, "inspect") { player, _ ->
            sendMessage(player, "A page torn from a book. The page depicts a map of Misthalin, and highlights specific religious centres. It has a faint outline of the symbol of Zamorak on it.")
            return@on true
        }

        on(STAIRWAY, IntType.SCENERY, "climb-down") { player, _ ->
            sendMessage(player, "You tramp down the stairs...")
            fadeTeleport(player, COLUMBARIUM_LANDING)
            return@on true
        }
        on(COLUMBARIUM_STAIRS, IntType.SCENERY, "climb-up") { player, _ ->
            sendMessage(player, "You tramp up the stairs...")
            fadeTeleport(player, BASEMENT_LANDING)
            return@on true
        }

        on(WALL_STORAGE, IntType.SCENERY, "search") { player, _ ->
            if (Q.stage(player) >= Q.GOT_TALISMAN) {
                sendMessage(player, "You search but see nothing useful.")
                return@on true
            }
            sendMessage(player, "You search the wall recess, and see something interesting behind.")
            setAttribute(player, Q.ATTR_TALISMAN_SEEN, true)
            SeergazeScenes.showTalisman(player)
            return@on true
        }
        on(WALL_STORAGE, IntType.SCENERY, "open") { player, _ ->
            openStorage(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, Q.ORNATE_KEY, WALL_STORAGE) { player, _, _ ->
            openStorage(player)
            return@onUseWith true
        }
        on(WALL_STORAGE_EMPTY, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search but see nothing useful.")
            return@on true
        }

        // ---- The Meiyerditch hideout ----
        on(BUNK_BED, IntType.SCENERY, "search") { player, _ ->
            if (Q.stage(player) == Q.RESEARCH && !Q.owns(player, Q.COMBAT_BOOK)) {
                addItemOrDrop(player, Q.COMBAT_BOOK)
                sendItemDialogue(player, Q.COMBAT_BOOK, "You find a curious book about different weapons and combat techniques.")
            } else {
                sendMessage(player, "You find nothing in the bed.")
            }
            return@on true
        }
        on(Q.COMBAT_BOOK, IntType.ITEM, "read") { player, _ ->
            sendDialogue(player, "You begin to read the book on combat, it seems quite worn. You skip past spears on page 74 and hammers on page 72, but you enjoy reading a little about ranged weapons on page 78. The entry on flails at page 77 is quite brief - taking note of the importance of correct posture on page 80 and suitable armour options on page 82, you realise that the flail is probably the weapon you're looking for. Reading briefly, you realise the flail is a difficult weapon to master. Many quotes from eminent warriors attest to the weapon's 'strange handling' and 'unwieldy manner of attack'.")
            return@on true
        }
        on(Q.CRATE, IntType.ITEM, "inspect") { player, _ ->
            sendMessage(player, "You inspect the crate. It's filled with a variety of handy items.")
            return@on true
        }

        on(BARREL, IntType.SCENERY, "search") { player, _ ->
            if (getAttribute(player, Q.ATTR_BARS, false)) { // bars lost are the player's own to replace: any will do
                sendMessage(player, "You've already taken your allotted number of bars from this barrel.")
            } else if (freeSlots(player) < 4) {
                sendMessage(player, "You don't have enough room in your backpack.")
            } else {
                addItem(player, Items.SILVER_BAR_2355, 2)
                addItem(player, Items.MITHRIL_BAR_2359, 2)
                setAttribute(player, Q.ATTR_BARS, true)
                sendMessage(player, "You take a selection of silver and mithril bars.")
            }
            return@on true
        }
        on(SHELF, IntType.SCENERY, "search") { player, _ ->
            val sickles = intArrayOf(Q.SICKLE_B, Q.SICKLE_EMERALD, Q.SICKLE_ENCHANTED)
            if (getAttribute(player, Q.ATTR_SICKLE, false) && (Q.stage(player) >= Q.GAVE_PARTS || sickles.any { Q.owns(player, it) })) {
                sendMessage(player, "You've already taken your allotted number of sickles from this shelf.")
            } else {
                addItemOrDrop(player, Q.SICKLE_B)
                setAttribute(player, Q.ATTR_SICKLE, true)
                sendMessage(player, "You take a blessed siver sickle from the shelf.")
            }
            return@on true
        }
        on(TOOL_RACKS, IntType.SCENERY, "search") { player, _ ->
            // written here: the transcript has no lines for the rack, only that a saw and a chisel come from it
            sendDialogueOptions(player, "Take a tool from the rack?", "Saw", "Chisel", "Hammer", "Nothing")
            addDialogueAction(player) { p, button ->
                val tool = when (button) { 2 -> Items.SAW_8794; 3 -> Items.CHISEL_1755; 4 -> Items.HAMMER_2347; else -> -1 }
                if (tool == -1) return@addDialogueAction
                if (inInventory(p, tool)) sendMessage(p, "You already have one of those.")
                else if (addItem(p, tool)) sendMessage(p, "You take a ${itemDefinition(tool).name.lowercase()} from the tool rack.")
            }
            return@on true
        }
        on(CRATE, IntType.SCENERY, "search") { player, _ ->
            if (Q.stage(player) < Q.MAKE_CHAIN) {
                sendMessage(player, "You search the crate but find nothing of interest.") // written here
            } else if (inInventory(player, Q.CHAIN_MOULD)) {
                sendMessage(player, "You search around and find a chain-ring mould, but you already have one in your inventory, so you think better of taking a second one.")
            } else {
                addItemOrDrop(player, Q.CHAIN_MOULD)
                sendMessage(player, "You find a mould with what looks like many ring-shaped impressions. You feel certain this is used to make a short length of chain.")
            }
            return@on true
        }
        on(INSTRUCTIONS, IntType.SCENERY, "look-at") { player, _ ->
            sendMessage(player, "It looks like some hastily-written ideas about how to construct something called the 'Ivandis Flail'.")
            return@on true
        }
        on(INSTRUCTIONS, IntType.SCENERY, "read") { player, _ ->
            sendMessage(player, "It looks like some hastily-written ideas about how to construct something called the 'Ivandis Flail'.")
            sendDialogueLines(player, "Ivandis flail requires silvthril chain to connect blessed silver sickle to. However,",
                "to increase charges for the flail, need to add an emerald to the sickle before chain",
                "is attached. Find it difficult to make big hole for emerald to fit in sickle and am",
                "just frustrated. More effort to make this work is just crazy, why won't it just work??")
            runTask(player, 1) {
                addDialogueAction(player) { p, _ ->
                    sendPlayerDialogue(p, "Hmm, it looks like the researcher has had enough of this particular problem. I wonder if I can work it out for myself and give the poor guy a break.")
                }
            }
            return@on true
        }

        // ---- The furnace house ----
        onUseWith(IntType.SCENERY, intArrayOf(Items.STEEL_NAILS_1539, Items.HAMMER_2347), POST) { player, _, _ ->
            makeLadder(player)
            return@onUseWith true
        }
        on(POST_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, POST_TOP)
            return@on true
        }
        on(BEAM, IntType.SCENERY, "climb-down") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, POST_FOOT)
            return@on true
        }
        on(FLOORBOARDS, IntType.SCENERY, "jump-to") { player, node ->
            jumpFloorboard(player, node as Scenery)
            return@on true
        }
        on(DAMAGED_WALL, IntType.SCENERY, "jump-onto") { player, _ ->
            jumpWall(player)
            return@on true
        }
        on(DESTROYED_WALL, IntType.SCENERY, "jump-thru") { player, _ ->
            jumpWall(player)
            return@on true
        }
        on(TROUGH, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "This trough looks like it belonged to a furnace at one point. You dare to peer over the edge of the hole in the floor.")
            addDialogueAction(player) { p, _ ->
                sendDialogue(p, "You spot the funnel of the furnace under the pile of debris, perhaps you can still get to it if you can clear that debris off?")
            }
            if (Q.furnace(player) == 0 && Q.stage(player) >= Q.FIND_FURNACE) Q.setFurnace(player, 1)
            return@on true
        }
        on(COAL_BARREL, IntType.SCENERY, "search") { player, _ ->
            if (inInventory(player, Items.COAL_453)) {
                sendMessage(player, "You search the barrel but find nothing more of use.") // written here
            } else if (addItem(player, Items.COAL_453)) {
                sendMessage(player, "You find a heap of coal in the barrel.")
            }
            return@on true
        }
        on(DEBRIS, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "This looks like a pile of debris, but you notice a funnel coming out of the top.")
            return@on true
        }
        on(DEBRIS, IntType.SCENERY, "excavate") { player, _ ->
            excavate(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.COAL_453, EMPTY_FURNACE) { player, _, _ ->
            if (removeItem(player, Items.COAL_453)) {
                Q.setFurnace(player, 5)
                sendMessage(player, "You place the coal into the wonky furnace.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, COAL_FURNACE) { player, _, _ ->
            player.animate(Animation(733))
            runTask(player, 2) {
                Q.setFurnace(player, 6)
                sendMessage(player, "You manage to light the furnace.")
                if (Q.stage(player) == Q.FIND_FURNACE) Q.setStage(player, Q.FURNACE_LIT)
            }
            return@onUseWith true
        }
        on(FURNACE_DOOR, IntType.SCENERY, "open") { player, node ->
            val inside = player.location.x >= node.location.x // the door is on its own tile's west edge, so the furnace room starts at the door
            if (inside || Q.furnace(player) >= 4) {
                core.game.global.action.DoorActionHandler.handleDoor(player, node as Scenery)
            } else {
                sendMessage(player, "The door is jammed shut from the other side.") // written here
            }
            return@on true
        }

        // ---- The laboratory's door and the tunnels ----
        on(LAB_DOOR, IntType.SCENERY, "search") { player, _ ->
            searchLabDoor(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.SAW_8794, *LAB_DOOR) { player, _, _ ->
            sawDoor(player)
            return@onUseWith true
        }
        on(LAB_DOOR_OPEN, IntType.SCENERY, "climb-thru") { player, _ ->
            val fromLab = player.location.y >= 9681
            player.animate(Animation(2589))
            ClimbActionHandler.climb(player, Animation(2589), if (fromLab) TUNNEL_SIDE else LAB_SIDE)
            if (fromLab) runTask(player, 3) { SeergazeScenes.throughDoor(player) }
            return@on true
        }
        on(CORPSE, IntType.SCENERY, "look-at") { player, _ ->
            sendMessage(player, if (getAttribute(player, Q.ATTR_RUNES, false)) "Looks like a corpse." else "It seems like he just died here and fell on top of his pack of supplies.")
            return@on true
        }
        on(CORPSE, IntType.SCENERY, "search") { player, _ ->
            if (getAttribute(player, Q.ATTR_RUNES, false)) {
                sendMessage(player, "Seems like someone died here, but the corpse has been disturbed and their pack has been emptied.")
            } else {
                addItemOrDrop(player, Items.COSMIC_RUNE_564, 1)
                addItemOrDrop(player, Items.LAW_RUNE_563, 1)
                addItemOrDrop(player, Items.AIR_RUNE_556, 3)
                addItemOrDrop(player, Items.FIRE_RUNE_554, 5)
                setAttribute(player, Q.ATTR_RUNES, true)
                sendMessage(player, "You find a selection of runes in a pack under the corpse.")
            }
            return@on true
        }
        on(STRANGE_STONES, IntType.SCENERY, "search") { player, _ ->
            player.animate(Animation(832))
            sendMessage(player, "You search the strange, skull-shaped rock.")
            sendDialogue(player, "You search the strange, skull-shaped rock. It seems familiar to you, but at the same time somehow strange. You can certainly sense a foreboding magical energy. After some time, you think you've discovered all you can about this thing.")
            if (Q.stage(player) == Q.MET_UP) {
                Q.setStage(player, Q.STONES_SEARCHED)
                addDialogueAction(player) { p, _ ->
                    sendPlayerDialogue(p, "What does this thing remind me of? Somehow familiar? Hmm, I should probably report back to Safalaan.")
                }
            }
            return@on true
        }

        // ---- The Ivandis flail ----
        onUseWith(IntType.ITEM, Items.EMERALD_1605, Q.SICKLE_B) { player, used, with ->
            setEmerald(player, used, with)
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Q.CHAIN, Q.SICKLE_ENCHANTED, *Q.RODS) { player, _, _ ->
            assembleFlail(player)
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Q.SICKLE_ENCHANTED, *Q.RODS) { player, _, _ ->
            assembleFlail(player)
            return@onUseWith true
        }
        on(Q.FLAILS + intArrayOf(Q.SICKLE_EMERALD, Q.SICKLE_ENCHANTED), IntType.ITEM, "cast bloom") { player, _ ->
            if (isQuestComplete(player, content.data.Quests.NATURE_SPIRIT)) {
                player.animate(Animation(9021))
                NSUtils.castBloom(player)
            } else {
                sendDialogue(player, "You must complete Nature Spirit to use this.")
            }
            return@on true
        }

        // ---- The funeral pyres and the recesses ----
        onUseWith(IntType.SCENERY, SeergazePyres.LOGS.map { it.item }.toIntArray(), SeergazePyres.STAND) { player, used, with ->
            SeergazePyres.layLogs(player, used.asItem(), with as Scenery)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, intArrayOf(Items.PYRE_LOGS_3438, 3440, 3442), SeergazePyres.STAND) { player, _, _ ->
            sendMessage(player, "These pyre logs won't burn hot enough to cremate a Vyrewatch.") // written here: teak or better
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Q.VYRE_CORPSE, *SeergazePyres.LOADED) { player, _, with ->
            SeergazePyres.layCorpse(player, with as Scenery)
            return@onUseWith true
        }
        on(SeergazePyres.WITH_CORPSE, IntType.SCENERY, "light") { player, node ->
            SeergazePyres.light(player, node as Scenery)
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, *SeergazePyres.WITH_CORPSE) { player, _, with ->
            SeergazePyres.light(player, with as Scenery)
            return@onUseWith true
        }
        on(RECESSES, IntType.SCENERY, "open") { player, _ ->
            SeergazePyres.openRecess(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, Q.COLUMBARIUM_KEY, *RECESSES) { player, _, _ ->
            SeergazePyres.openRecess(player)
            return@onUseWith true
        }
        on(LECTERN, IntType.SCENERY, "search") { player, _ ->
            val n = getAttribute(player, Q.ATTR_CREMATIONS, 0)
            // written here: the 2009 wiki says the lectern keeps the count, not its words
            sendMessage(player, "The lectern's record shows you have laid $n Vyrewatch ${if (n == 1) "spirit" else "spirits"} to rest.")
            return@on true
        }

        // ---- The Tome of Experience, 2nd Edition ----
        on(intArrayOf(Q.TOME_3, Q.TOME_2, Q.TOME_1), IntType.ITEM, "read") { player, node ->
            val tome = node.id
            setAttribute(player, "caller") { skill: Int, p: Player -> readTome(p, tome, skill) }
            p_open(player)
            return@on true
        }

        // ---- The jutting wall in the Meiyerditch tunnels (a reward: Canifis to Meiyerditch past the blood altar) ----
        on(JUTTING_WALL, IntType.SCENERY, "squeeze-past") { player, node ->
            if (!hasRequirement(player, content.data.Quests.LEGACY_OF_SEERGAZE)) return@on true
            if (getStatLevel(player, Skills.AGILITY) < 65) {
                sendMessage(player, "You need an Agility level of 65 to squeeze past the jutting wall.") // written here
                return@on true
            }
            // guessed: the wall runs east-west across the tunnel at y 9826, so the squeeze is north-south
            val north = player.location.y > node.location.y
            val to = Location(node.location.x, node.location.y + if (north) -1 else 1, node.location.z)
            forceMove(player, player.location, to, 0, 60, if (north) Direction.SOUTH else Direction.NORTH, 2240) {
                player.animate(Animation(-1))
                rewardXP(player, Skills.AGILITY, 6.0) // guessed
            }
            return@on true
        }

        // ---- Places ----
        registerMapZone(object : MapZone("Paterdomus top floor (Seergaze)", true) {
            override fun leave(e: Entity, logout: Boolean): Boolean {
                if (e is Player) SeergazeScenes.clearGuards(e)
                return super.leave(e, logout)
            }
        }, SeergazeScenes.TEMPLE_TOP)
        registerMapZone(object : MapZone("Meiyerditch laboratory (Seergaze)", true) {
            override fun enter(e: Entity): Boolean {
                if (e is Player) runTask(e, 1) { if (inBorders(e, SeergazeScenes.LAB)) SeergazeScenes.enteredLab(e) }
                return super.enter(e)
            }
            override fun leave(e: Entity, logout: Boolean): Boolean {
                if (e is Player) SeergazeScenes.leftArea(e)
                return super.leave(e, logout)
            }
        }, SeergazeScenes.LAB)
        registerMapZone(object : MapZone("Strange stones cavern (Seergaze)", true) {
            override fun enter(e: Entity): Boolean {
                if (e is Player) runTask(e, 1) { if (inBorders(e, SeergazeScenes.CAVERN)) SeergazeScenes.enteredCavern(e) }
                return super.enter(e)
            }
            override fun leave(e: Entity, logout: Boolean): Boolean {
                if (e is Player) SeergazeScenes.leftArea(e)
                return super.leave(e, logout)
            }
        }, SeergazeScenes.CAVERN)
    }

    private fun p_open(player: Player) {
        player.interfaceManager.open(Component(ExperienceInterface.COMPONENT_ID))
    }

    private fun fadeTeleport(player: Player, to: Location) {
        player.lock(10)
        SeergazeScenes.fadeOut(player)
        runTask(player, 6) {
            teleport(player, to)
            SeergazeScenes.fadeIn(player)
        }
    }

    private fun openStorage(player: Player) {
        if (Q.stage(player) != Q.GOT_KEY || !inInventory(player, Q.ORNATE_KEY)) {
            sendMessage(player, if (Q.stage(player) >= Q.GOT_TALISMAN) "You search but see nothing useful." else "The wall storage is locked.") // locked: written here
            return
        }
        if (freeSlots(player) < 1) {
            sendMessage(player, "You don't have enough room in your backpack.")
            return
        }
        if (!removeItem(player, Q.ORNATE_KEY)) return
        sendMessage(player, "The key disappears into the lock.")
        addItem(player, Items.BLOOD_TALISMAN_1450)
        sendItemDialogue(player, Items.BLOOD_TALISMAN_1450, "You find a blood talisman in the locker.")
        Q.setStage(player, Q.GOT_TALISMAN)
        runTask(player, 2) { SeergazeScenes.drezelBlessing(player) }
    }

    private fun makeLadder(player: Player) {
        if (getAttribute(player, Q.ATTR_POST, false) || Q.complete(player)) return
        if (!inInventory(player, Items.HAMMER_2347) || amountInInventory(player, Items.STEEL_NAILS_1539) < 10) {
            sendMessage(player, "You need a hammer and 10 nails to do that.")
            return
        }
        if (getStatLevel(player, Skills.CONSTRUCTION) < 20) {
            sendMessage(player, "You need a Construction level of 20 to do that.") // written here: the quest's Construction requirement
            return
        }
        player.animate(Animation(898))
        if (removeItem(player, Item(Items.STEEL_NAILS_1539, 10))) {
            setAttribute(player, Q.ATTR_POST, true)
            Q.sync(player)
            sendMessage(player, "You hammer the nails to the rooftop.")
        }
    }

    /** Across the floorboards: each jump lands on the board clicked, or back on the one behind. */
    private fun jumpFloorboard(player: Player, board: Scenery) {
        if (getStatLevel(player, Skills.AGILITY) < 29) {
            sendMessage(player, "You need an Agility level of 29 to jump across.") // written here
            return
        }
        val here = player.location
        val target = when (board.id) {
            30502 -> if (here.x >= 3637) Location(3636, 3318, 1) else Location(3637, 3318, 1)
            30496 -> if (here.x >= 3639) Location(3637, 3318, 1) else Location(3639, 3318, 1)
            30497 -> if (here.y >= 3320) Location(3639, 3318, 1) else Location(3639, 3320, 1)
            else -> if (here.y >= 3324) Location(3639, 3321, 1) else Location(3639, 3324, 1)
        }
        forceMove(player, here, target, 0, 30, null, JUMP)
    }

    /** Through the damaged wall into the furnace house (the first jump knocks it through for good). */
    private fun jumpWall(player: Player) {
        val fromOutside = player.location.x >= 3637
        val target = if (fromOutside) INSIDE_WALL else OUTSIDE_WALL
        forceMove(player, player.location, target, 0, 40, null, JUMP) {
            if (getAttribute(player, Q.ATTR_WALL, 0) < 2) {
                setAttribute(player, Q.ATTR_WALL, 2)
                Q.sync(player)
            }
        }
    }

    private fun excavate(player: Player) {
        val state = Q.furnace(player)
        if (state !in 1..3) return
        val pick = SkillingTool.getPickaxe(player)
        if (pick == null) {
            sendMessage(player, "You need a pickaxe to clear the debris.") // written here
            return
        }
        if (getStatLevel(player, Skills.MINING) < 35) {
            sendMessage(player, "You need a Mining level of 35 to clear the debris.") // written here
            return
        }
        player.animate(pick.animation)
        player.lock(4)
        runTask(player, 4) {
            player.animate(Animation(-1))
            Q.setFurnace(player, state + 1)
            if (state + 1 == 4) sendMessage(player, "You clear the last of the debris from the furnace.") // written here
            else sendMessage(player, "You clear some of the debris.") // written here
        }
    }

    private fun searchLabDoor(player: Player) {
        if (Q.stage(player) < Q.EXPEDITION) {
            sendMessage(player, "The door seems to be well-made, good construction, but there is a thin gap between the doors into which a bladed tool might be inserted.")
            return
        }
        sendMessage(player, "The door seems to be well-made, good construction, but there is a thin gap between the doors into which a bladed tool might be inserted.")
        sendDialogueOptions(player, "Which object will you use to try and unhook the latch?", "Knife", "Blessed silver sickle", "Saw")
        addDialogueAction(player) { p, button ->
            when (button) {
                2 -> if (inInventory(p, Items.KNIFE_946)) sendMessage(p, "The knife doesn't seem to have the edge required to get through the well-constructed door.") else sendMessage(p, "You don't have a knife.")
                3 -> if (inInventory(p, Q.SICKLE_B)) sendMessage(p, "The blessed silver sickle doesn't seem to have the edge required to get through the well-constructed door.") else sendMessage(p, "You don't have a blessed silver sickle.")
                4 -> sawDoor(p)
            }
        }
    }

    private fun sawDoor(player: Player) {
        if (Q.stage(player) != Q.EXPEDITION) return
        if (!inInventory(player, Items.SAW_8794)) {
            sendMessage(player, "You don't have a saw.")
            return
        }
        sendMessage(player, "You start sawing the door.")
        player.animate(Animation(898))
        player.lock(5)
        runTask(player, 5) {
            player.animate(Animation(-1))
            Q.setStage(player, Q.DOOR_SAWN)
        }
    }

    private fun setEmerald(player: Player, used: Node, with: Node) {
        if (Q.stage(player) < Q.MAKE_FLAIL) {
            sendMessage(player, "Nothing interesting happens.")
            return
        }
        if (!inInventory(player, Items.CHISEL_1755)) {
            sendMessage(player, "You need a chisel to set the emerald into the sickle.") // written here
            return
        }
        if (getStatLevel(player, Skills.CRAFTING) < 47) {
            sendMessage(player, "You need a Crafting level of 47 to do that.") // written here
            return
        }
        if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
            addItem(player, Q.SICKLE_EMERALD)
            rewardXP(player, Skills.CRAFTING, 20.0)
            sendMessage(player, "You carefully and skilfully construct an emerald-adorned blessed silver sickle .")
        }
    }

    /** The enchanted sickle on the silvthril chain, and the chain onto the Rod of Ivandis: the flail. */
    private fun assembleFlail(player: Player) {
        val rod = Q.RODS.firstOrNull { inInventory(player, it) }
        if (!inInventory(player, Q.SICKLE_ENCHANTED) || !inInventory(player, Q.CHAIN) || rod == null) {
            sendMessage(player, "You need the enchanted sickle, the silvthril chain and a Rod of Ivandis to make the flail.") // written here
            return
        }
        if (!inInventory(player, Items.CHISEL_1755)) {
            sendMessage(player, "You need a chisel to do that.") // written here
            return
        }
        if (removeItem(player, Q.SICKLE_ENCHANTED) && removeItem(player, Q.CHAIN) && removeItem(player, rod)) {
            rewardXP(player, Skills.CRAFTING, 20.0)
            sendMessage(player, "You carefully and skillfully construct an emerald-adorned blessed silver sickle.")
            rewardXP(player, Skills.CRAFTING, 20.0)
            addItem(player, Q.FLAIL_30)
            sendItemDialogue(player, Q.FLAIL_30, "You construct a wonderfully attractive Ivandis Flail.")
        }
    }

    private fun readTome(player: Player, tome: Int, skill: Int) {
        if (!inInventory(player, tome)) return
        if (getStatLevel(player, skill) < 35) {
            sendMessage(player, "You need at least level 35 in that skill to understand this chapter.") // written here: the 2009 wiki's level 35 rule
            return
        }
        val next = when (tome) { Q.TOME_3 -> Q.TOME_2; Q.TOME_2 -> Q.TOME_1; else -> -1 }
        if (!removeItem(player, tome)) return
        val read = getAttribute(player, "/save:seergaze:chapters", 0)
        if (read >= 3) { sendMessage(player, "You have read every chapter of this tome. It crumbles away."); return }
        setAttribute(player, "/save:seergaze:chapters", read + 1)
        if (next != -1) addItem(player, next)
        setAttribute(player, "/save:seergaze:tome-read", true)
        rewardXP(player, skill, 2500.0)
        sendMessage(player, if (next == -1) "You read the last chapter and the tome crumbles away." else "You read a chapter of the tome.") // written here
    }
}

/**
 * The columbarium's funeral pyres: teak or better pyre logs on a stone stand, a Vyrewatch corpse on the logs, a
 * tinderbox, and the freed spirit leaves a key on the stand. Which loaded pyre (30470-30477) each log type draws is a
 * guess in cache order; the levels and Firemaking XP for logs the 2009 wiki doesn't give are guesses too.
 */
object SeergazePyres {
    const val STAND = 30488
    class Logs(val item: Int, val level: Int, val xp: Double, val loaded: Int)

    val LOGS = arrayOf(
        Logs(Items.TEAK_PYRE_LOGS_6211, 40, 105.0, 30470),
        Logs(Items.MAPLE_PYRE_LOGS_3444, 50, 175.0, 30471),
        Logs(Items.ARCTIC_PYRE_LOGS_10808, 47, 125.0, 30472),
        Logs(Items.EUCALYPTUS_PYRE_LOGS_12583, 63, 193.5, 30473),
        Logs(Items.YEW_PYRE_LOGS_3446, 65, 255.0, 30474),
        Logs(Items.MAGIC_PYRE_LOGS_3448, 80, 404.5, 30475)
    )
    val LOADED = (30470..30477).toList().toIntArray()
    val WITH_CORPSE = (30478..30485).toList().toIntArray()
    private const val BURNING = 30486
    private const val PYRE_TICKS = 100

    private class Pyre(val owner: String, val logs: Logs, val stand: Location)
    private val pyres = HashMap<Location, Pyre>()

    fun layLogs(player: Player, item: Item, stand: Scenery) {
        val logs = LOGS.firstOrNull { it.item == item.id } ?: return
        if (getStatLevel(player, Skills.FIREMAKING) < logs.level) {
            sendMessage(player, "You need a Firemaking level of ${logs.level} to use these pyre logs.")
            return
        }
        if (!removeItem(player, item.id)) return
        player.animate(Animation(827))
        replaceScenery(stand, logs.loaded, PYRE_TICKS)
        pyres[stand.location] = Pyre(player.username, logs, stand.location)
        sendMessage(player, "You place the pyre logs on the funeral pyre.") // written here
    }

    private fun mine(player: Player, pyre: Scenery): Pyre? {
        val p = pyres[pyre.location] ?: return null
        if (p.owner != player.username) {
            sendMessage(player, "This isn't your pyre.") // written here
            return null
        }
        return p
    }

    fun layCorpse(player: Player, pyre: Scenery) {
        val p = mine(player, pyre) ?: return
        if (Q.stage(player) < Q.CREMATE) {
            sendMessage(player, "You don't know what you should do with this corpse yet.") // written here
            return
        }
        if (!removeItem(player, Q.VYRE_CORPSE)) return
        player.animate(Animation(827))
        replaceScenery(pyre, p.logs.loaded + 8, PYRE_TICKS)
        sendMessage(player, "You place the Vyrewatch corpse on the pyre.") // written here
    }

    fun light(player: Player, pyre: Scenery) {
        val p = mine(player, pyre) ?: return
        if (!inInventory(player, Items.TINDERBOX_590)) {
            sendMessage(player, "You need a tinderbox to light the pyre.") // written here
            return
        }
        player.animate(Animation(733))
        player.lock(8)
        pyres.remove(pyre.location)
        replaceScenery(pyre, BURNING, 8)
        rewardXP(player, Skills.FIREMAKING, p.logs.xp)
        runTask(player, 8) {
            player.musicPlayer.unlock(514, true) // The Columbarium
            val n = getAttribute(player, Q.ATTR_CREMATIONS, 0) + 1
            setAttribute(player, Q.ATTR_CREMATIONS, n)
            val key = if (Q.stage(player) == Q.CREMATE) Q.ORNATE_KEY else Q.COLUMBARIUM_KEY
            if (Q.stage(player) == Q.CREMATE) Q.setStage(player, Q.GOT_KEY)
            produceGroundItem(player, key, 1, p.stand)
            sendMessage(player, "A very special key appears on the pedestal.")
            if (n % SeergazeCombat.KILLS_PER_BONUS == 0) sendMessage(player, "You feel more experienced with the Ivandis Flail.")
        }
    }

    /** The recesses' rewards, from the 2009 wiki's list of what columbarium keys had given (amounts as listed). */
    private val REWARDS: List<Pair<Int, IntRange>> = listOf(
        995 to 1041..1500, 1623 to 1..1, 985 to 1..1, 987 to 1..1, 886 to 40..100,
        2587 to 1..1, 2583 to 1..1, 2591 to 1..1, 2597 to 1..1, 1355 to 1..1, 449 to 1..1, 1073 to 1..1, 829 to 1..22,
        890 to 1..29, 1247 to 1..1, 1079 to 1..1, 3480 to 1..1, 2661 to 1..1, 3478 to 1..1, 2625 to 1..1, 3479 to 1..1,
        1147 to 1..1, 830 to 1..12, 1213 to 1..1, 2363 to 1..1, 892 to 1..11, 1249 to 1..1, 2503 to 1..1, 2497 to 1..1,
        2491 to 1..1, 205 to 1..3, 219 to 1..1, 5280 to 1..1, 5100 to 1..1, 5299 to 1..1, 5297 to 1..1, 5300 to 1..1, 5303 to 1..1,
        3827 to 1..1, 3835 to 1..1, 3831 to 1..1, 1462 to 1..1, 557 to 64..122, 561 to 9..15, 563 to 7..13, 562 to 10..17,
        560 to 8..15, 565 to 7..10, 12158 to 1..1, 12160 to 1..3, 12163 to 1..3, 2357 to 1..12, 1450 to 1..1
    )

    fun openRecess(player: Player) {
        if (!inInventory(player, Q.COLUMBARIUM_KEY)) {
            sendMessage(player, "The recess is locked. It needs a special key.") // written here
            return
        }
        if (!removeItem(player, Q.COLUMBARIUM_KEY)) return
        sendMessage(player, "The key disappears into the lock.")
        val rolls = 1 + RandomFunction.random(3)
        repeat(rolls) {
            val (id, amount) = REWARDS[RandomFunction.random(REWARDS.size)]
            addItemOrDrop(player, id, RandomFunction.random(amount.first, amount.last + 1))
        }
        sendMessage(player, "You find some treasure in the recess.") // written here
    }
}
