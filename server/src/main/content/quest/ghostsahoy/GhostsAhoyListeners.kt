package content.quest.ghostsahoy

import content.item.SpadeDigListener
import content.skill.agility.AgilityHandler
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as Obj
import content.quest.ghostsahoy.GhostsAhoy as G

/**
 * Ghosts Ahoy's objects, items and people: the talk-to of everyone the quest speaks through (people with an older
 * dialogue keep it outside the quest), the shipwreck west of Port Phasmatys (model ship, flag, mast and wind, the old
 * man's key, three chests, the giant lobster, the gangplank and the rocks), the treasure map and Dragontooth Island, the
 * bedsheet disguise and the petition, Necrovarus's coffin room, and the boat trips.
 */
class GhostsAhoyListeners : InteractionListener {

    companion object {
        /** The NPCs whose talk-to this quest owns; PhasmatysZone leaves them to it. */
        @JvmField
        val OWNED_NPCS: Set<Int> = setOf(
            NPCs.VELORINA_1683, NPCs.NECROVARUS_1684, NPCs.GRAVINGAS_1685, NPCs.AK_HARANU_1688, NPCs.ROBIN_1694,
            NPCs.OLD_CRONE_1695, NPCs.OLD_MAN_1696, NPCs.GHOST_VILLAGER_1697, NPCs.GHOST_INNKEEPER_1700,
            NPCs.GHOST_CAPTAIN_1704, NPCs.GHOST_CAPTAIN_1705)

        val CAPTAINS_CHEST: Location = Location.create(3619, 3545, 1)
        val LOBSTER_CHEST: Location = Location.create(3618, 3542, 0)
        val ROCKS_CHEST: Location = Location.create(3606, 3564, 0)
        val LOBSTER_SPAWN: Location = Location.create(3617, 3543, 0)
        val COFFIN_DOOR: Location = Location.create(3656, 3514, 1)
        val COFFIN: Location = Location.create(3659, 3513, 1)
        val DECK_PLANK: Location = Location.create(3605, 3545, 1)
        val ROCKS_PLANK: Location = Location.create(3605, 3548, 0)
        /** The Book of Haricanto: the only grass-less square in the clearing and its neighbours, the wiki's four tiles. */
        val DIG: List<Location> = listOf(Location.create(3803, 3530, 0), Location.create(3804, 3530, 0),
            Location.create(3803, 3529, 0), Location.create(3804, 3529, 0))
        val DRAGONTOOTH_LANDING: Location = Location.create(3793, 3560, 0)
        val PHASMATYS_LANDING: Location = Location.create(3702, 3487, 0)
        val DRAGONTOOTH = ZoneBorders(3775, 3520, 3836, 3581)
        val UPPER_DECK = ZoneBorders(3616, 3541, 3622, 3545)

        private const val ATTR_LOBSTER = "ahoy:lobster"
        const val ATTR_WIND_LOW = "ahoy:wind-low"
        private val JUMP = Animation(769)

        /** Still looking for the map's pieces: the book is neither found nor handed over. */
        fun wantsMap(player: Player) = G.stage(player) == G.GATHER && !G.has(player, G.MAP) && !G.has(player, G.BOOK) &&
            G.vb(player, G.VB_GIVEN_BOOK) == 0

        fun dropBoneKey(player: Player, npc: NPC) {
            if (G.has(player, G.BONE_KEY) || G.vb(player, G.VB_DOOR) == 1) return
            produceGroundItem(player, G.BONE_KEY, 1, player.location)
        }

        fun amuletBeam(player: Player, npc: NPC) {
            face(player, npc, 3)
            face(npc, player, 3)
        }

        fun enchant(player: Player, npc: NPC) {
            if (inEquipment(player, G.AMULET)) {
                val slot = player.equipment.getSlot(Item(G.AMULET))
                player.equipment.replace(Item(G.ENCHANTED_AMULET), slot)
            } else if (removeItem(player, G.AMULET)) {
                addItemOrDrop(player, G.ENCHANTED_AMULET)
            } else return
            face(npc, player, 3)
            G.setStage(player, G.ENCHANTED)
        }

        /** Necrovarus commanded: the enchantment works only once, so the amulet worn is a plain ghostspeak amulet again. */
        fun discharge(player: Player) {
            val slot = player.equipment.getSlot(Item(G.ENCHANTED_AMULET))
            if (slot >= 0) player.equipment.replace(Item(G.AMULET), slot)
        }

        /** The rowing boat between the docks and Dragontooth Island, behind interface 7's blackout. */
        fun sail(player: Player, out: Boolean) {
            closeDialogue(player)
            lock(player, 7)
            openOverlay(player, Components.AHOY_BLACKOUT_7)
            setInterfaceText(player, if (out) "After a long boat trip you arrive at Dragontooth Island."
                else "After a long boat trip you arrive at Port Phasmatys.", Components.AHOY_BLACKOUT_7, 1)
            runWorldTask(4) { teleport(player, if (out) DRAGONTOOTH_LANDING else PHASMATYS_LANDING) }
            runWorldTask(7) { closeOverlay(player) }
        }

        fun flagLine(part: Int, colour: String) = when (part) {
            0 -> "The top half of the flag is coloured $colour."
            1 -> "The bottom half of the flag is coloured $colour."
            else -> "The skull emblem is coloured $colour."
        }

        fun searchMast(player: Player) {
            if (!getAttribute(player, ATTR_WIND_LOW, false)) {
                sendDialogue(player, "You can see a tattered flag blowing in the wind. The wind is blowing too hard to make out any details.")
                return
            }
            val part = (0..2).random()
            sendDialogue(player, "You can see a tattered flag blowing in the wind. " + flagLine(part, G.flag(player)[part]))
        }

        fun searchLobsterChest(player: Player) {
            if (!wantsMap(player) || G.has(player, G.SCRAP_LOBSTER)) {
                sendMessage(player, "You search the chest but find nothing.")
                return
            }
            if (G.vb(player, G.VB_LOBSTER) == 1) {
                addItemOrDrop(player, G.SCRAP_LOBSTER)
                sendItemDialogue(player, G.SCRAP_LOBSTER, "You find a piece of a map inside the chest.")
                return
            }
            val alive = getAttribute<NPC?>(player, ATTR_LOBSTER, null)
            if (alive != null && alive.isActive) return
            sendMessage(player, "You are attacked by a giant lobster!")
            val lobster = NPC.create(NPCs.GIANT_LOBSTER_1693, LOBSTER_SPAWN)
            lobster.setRespawn(false)
            setAttribute(lobster, "owner", player)
            setAttribute(lobster, "spawned-at", GameWorld.ticks)
            lobster.init()
            setAttribute(player, ATTR_LOBSTER, lobster)
            lobster.attack(player)
        }

        fun inspectShip(player: Player) {
            val m = G.model(player)
            sendItemDialogue(player, G.REPAIRED_SHIP, "The top of the flag is ${m[0]}. The skull emblem is ${m[2]}. The bottom of the flag is ${m[1]}.")
        }

        fun dye(player: Player, dye: Int) {
            val colour = G.DYES[dye] ?: return
            sendDialogueOptions(player, "Which part of the flag do you want to dye?", "Top half", "Bottom half", "Skull emblem")
            addDialogueAction(player) { p, button ->
                val part = when (button) { 2 -> 0; 3 -> 1; 4 -> 2; else -> return@addDialogueAction }
                if (!removeItem(p, dye)) return@addDialogueAction
                G.setModel(p, part, colour)
                sendItemDialogue(p, G.REPAIRED_SHIP, when (part) {
                    0 -> "You dye the top of the flag $colour."
                    1 -> "You dye the bottom of the flag $colour."
                    else -> "You dye the skull emblem $colour."
                })
            }
        }

        fun repairShip(player: Player) {
            if (!inInventory(player, Items.SILK_950) || !inInventory(player, Items.NEEDLE_1733) ||
                !inInventory(player, Items.THREAD_1734) || !inInventory(player, Items.KNIFE_946)) {
                sendDialogue(player, "You need some silk to replace the flag, something to sew it to the boat, and something to cut the flag to the right size.")
                return
            }
            if (removeItem(player, Items.SILK_950) && removeItem(player, Items.THREAD_1734) && removeItem(player, G.MODEL_SHIP)) {
                addItem(player, G.REPAIRED_SHIP)
                setAttribute(player, G.ATTR_MODEL, "white,white,white")
                G.flag(player)
                sendItemDialogue(player, G.REPAIRED_SHIP, "You replace the toy boat's missing flag.")
            }
        }

        /** One step of the map's walk on Dragontooth Island. */
        fun followMap(player: Player) {
            if (!inBorders(player, DRAGONTOOTH)) {
                sendDialogue(player, "This map is for use elsewhere.")
                return
            }
            sendDialogueOptions(player, "Which direction do you wish to walk?", "North", "East", "South", "West")
            addDialogueAction(player) { p, button ->
                val dir = when (button) { 2 -> Direction.NORTH; 3 -> Direction.EAST; 4 -> Direction.SOUTH; 5 -> Direction.WEST; else -> return@addDialogueAction }
                runTask(p, 1) {
                    sendDialogueOptions(p, "How far do you wish to walk?", "1 pace", "2 paces", "4 paces", "10 paces")
                    addDialogueAction(p) { q, b ->
                        val paces = when (b) { 2 -> 1; 3 -> 2; 4 -> 4; 5 -> 10; else -> return@addDialogueAction }
                        closeDialogue(q)
                        forceWalk(q, q.location.transform(dir.stepX * paces, dir.stepY * paces, 0), "smart")
                    }
                }
            }
        }

        fun dig(player: Player) {
            if (inInventory(player, G.MAP) && G.stage(player) == G.GATHER && !G.has(player, G.BOOK) && G.vb(player, G.VB_GIVEN_BOOK) == 0) {
                addItemOrDrop(player, G.BOOK)
                sendItemDialogue(player, G.BOOK, "You unearth the Book of Haricanto.")
            } else {
                sendMessage(player, "Nothing interesting happens.")
            }
        }

        fun jumpRock(player: Player, rock: Scenery) {
            if (getStatLevel(player, core.game.node.entity.skill.Skills.AGILITY) < 25) {
                sendMessage(player, "You need an Agility level of 25 to jump across these rocks.")
                return
            }
            val from = player.location
            val to = rock.location
            if (from == to || from.getDistance(to) > 3.0) return
            player.settings.updateRunEnergy(player.settings.runEnergy * 0.05)
            if (AgilityHandler.hasFailed(player, 25, 0.25)) {
                AgilityHandler.forceWalk(player, -1, from, to, JUMP, 10, 0.0, null)
                runTask(player, 2) {
                    animate(player, Animation(767))
                    impact(player, (1..3).random())
                    sendMessage(player, "You slip and fall onto the rock.")
                }
            } else {
                AgilityHandler.forceWalk(player, -1, from, to, JUMP, 10, 10.0, null)
            }
        }
    }

    override fun defineDestinationOverrides() {
        // a rock is jumped to from the one the player stands on: water lies between, so nothing beside it is reached first
        setDest(IntType.SCENERY, intArrayOf(Obj.ROCK_5269), "jump-to") { e, _ -> e.location }
    }

    override fun defineListeners() {
        // ---- people
        on(NPCs.VELORINA_1683, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, VelorinaGhostsDialogue(), node as NPC); true
        }
        on(NPCs.NECROVARUS_1684, IntType.NPC, "talk-to") { player, node ->
            if (G.stage(player) == 0) player.dialogueInterpreter.open(node.id, node)
            else DialogueLabeller.open(player, NecrovarusGhostsDialogue(), node as NPC)
            true
        }
        on(NPCs.GRAVINGAS_1685, IntType.NPC, "talk-to") { player, node ->
            if (G.stage(player) < G.GATHER) player.dialogueInterpreter.open(node.id, node)
            else DialogueLabeller.open(player, GravingasGhostsDialogue(), node as NPC)
            true
        }
        on(NPCs.AK_HARANU_1688, IntType.NPC, "talk-to") { player, node ->
            val s = G.stage(player)
            if (s >= G.GATHER && s < G.COMPLETE) DialogueLabeller.open(player, AkHaranuGhostsDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            true
        }
        on(NPCs.ROBIN_1694, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RobinDialogue(), node as NPC); true
        }
        on(NPCs.OLD_CRONE_1695, IntType.NPC, "talk-to") { player, node ->
            // Animal Magnetism asks her for the crone-made amulet (its stages 16-18, with Ghosts Ahoy already done): that
            // quest's own dialogue plugin speaks then; this listener took her Talk-to from it
            if (getQuestStage(player, content.data.Quests.ANIMAL_MAGNETISM) in 16..18) return@on player.dialogueInterpreter.open(node.id, node)
            DialogueLabeller.open(player, OldCroneDialogue(), node as NPC); true
        }
        on(NPCs.OLD_MAN_1696, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, OldManDialogue(), node as NPC); true
        }
        on(NPCs.GHOST_VILLAGER_1697, IntType.NPC, "talk-to") { player, node ->
            if (G.ghostspeak(player) && G.stage(player) == G.GATHER && inInventory(player, G.PETITION))
                DialogueLabeller.open(player, GhostVillagerPetitionDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            true
        }
        on(NPCs.GHOST_INNKEEPER_1700, IntType.NPC, "talk-to") { player, node ->
            if (G.ghostspeak(player)) DialogueLabeller.open(player, GhostInnkeeperGhostsDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            true
        }
        on(NPCs.GHOST_CAPTAIN_1704, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GhostCaptainDialogue(), node as NPC); true
        }
        on(NPCs.GHOST_CAPTAIN_1705, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, DragontoothCaptainDialogue(), node as NPC); true
        }
        on(Obj.PIRATE_CAPTAIN_5287, IntType.SCENERY, "talk-to") { player, _ ->
            sendDialogue(player, "The pirate captain ignores you and continues to stare lifelessly at nothing, as he has clearly been dead for some time.")
            true
        }

        // ---- the model ship
        on(G.MODEL_SHIP, IntType.ITEM, "repair") { player, _ -> repairShip(player); true }
        onUseWith(IntType.ITEM, intArrayOf(Items.SILK_950, Items.NEEDLE_1733, Items.THREAD_1734, Items.KNIFE_946), G.MODEL_SHIP) { player, _, _ ->
            repairShip(player); true
        }
        on(G.REPAIRED_SHIP, IntType.ITEM, "inspect") { player, _ -> inspectShip(player); true }
        onUseWith(IntType.ITEM, G.DYES.keys.toIntArray(), G.REPAIRED_SHIP) { player, used, _ -> dye(player, used.id); true }

        // ---- the shipwreck
        on(Obj.MAST_5274, IntType.SCENERY, "search") { player, _ -> searchMast(player); true }
        on(Obj.BOXES_5330, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "There is nothing interesting in these boxes."); true
        }
        on(Obj.CLOSED_CHEST_5270, IntType.SCENERY, "open") { player, node ->
            val chest = node.asScenery()
            when {
                chest.location != CAPTAINS_CHEST -> sendMessage(player, if (chest.location.z == 0) "You search the chest but find nothing." else "The chest is locked.")
                G.vb(player, G.VB_BOAT) < 3 -> sendMessage(player, "The chest is locked.")
                wantsMap(player) && !G.has(player, G.SCRAP_CAPTAIN) -> {
                    addItemOrDrop(player, G.SCRAP_CAPTAIN)
                    sendItemDialogue(player, G.SCRAP_CAPTAIN, "You find a piece of a map inside the chest.")
                }
                else -> sendMessage(player, "You search the chest but find nothing.")
            }
            true
        }
        onUseWith(IntType.SCENERY, G.CHEST_KEY, Obj.CLOSED_CHEST_5270) { player, _, with ->
            if (with.location != CAPTAINS_CHEST) {
                sendMessage(player, "Nothing interesting happens.")
            } else if (G.vb(player, G.VB_BOAT) >= 3) {
                sendMessage(player, "The chest is already unlocked.")
            } else if (removeItem(player, G.CHEST_KEY)) {
                G.setVb(player, G.VB_BOAT, 3)
                sendItemDialogue(player, G.CHEST_KEY, "You unlock the chest.")
            }
            true
        }
        on(Obj.CLOSED_CHEST_5272, IntType.SCENERY, "open") { player, node ->
            animate(player, Animation(536))
            replaceScenery(node.asScenery(), Obj.OPEN_CHEST_5273, 100)
            true
        }
        on(Obj.OPEN_CHEST_5273, IntType.SCENERY, "close") { player, node ->
            animate(player, Animation(535))
            replaceScenery(node.asScenery(), Obj.CLOSED_CHEST_5272, -1)
            true
        }
        on(Obj.OPEN_CHEST_5273, IntType.SCENERY, "search") { player, node ->
            when (node.location) {
                LOBSTER_CHEST -> searchLobsterChest(player)
                ROCKS_CHEST -> if (wantsMap(player) && !G.has(player, G.SCRAP_ROCKS)) {
                    addItemOrDrop(player, G.SCRAP_ROCKS)
                    sendItemDialogue(player, G.SCRAP_ROCKS, "You find a piece of a map inside the chest.")
                } else sendMessage(player, "You search the chest but find nothing.")
                else -> sendMessage(player, "You search the chest but find nothing.")
            }
            true
        }
        on(intArrayOf(Obj.GANGPLANK_5285, Obj.GANGPLANK_5286), IntType.SCENERY, "cross") { player, node ->
            val toRocks = node.id == Obj.GANGPLANK_5285
            sendMessage(player, "You cross the gangplank.")
            teleport(player, if (toRocks) ROCKS_PLANK else DECK_PLANK)
            true
        }
        on(Obj.ROCK_5269, IntType.SCENERY, "jump-to") { player, node -> jumpRock(player, node.asScenery()); true }

        // ---- the map and the book
        val scraps = intArrayOf(G.SCRAP_CAPTAIN, G.SCRAP_LOBSTER, G.SCRAP_ROCKS)
        onUseWith(IntType.ITEM, scraps, *scraps) { player, _, _ ->
            if (scraps.all { inInventory(player, it) }) {
                if (scraps.all { removeItem(player, it) }) {
                    addItem(player, G.MAP)
                    sendItemDialogue(player, G.MAP, "You piece the three map scraps together to form a complete map.")
                }
            } else {
                sendDialogue(player, "You don't have all the pieces of the map yet.")
            }
            true
        }
        on(G.MAP, IntType.ITEM, "read") { player, _ -> openInterface(player, Components.AHOY_ISLANDMAP_8); true }
        on(G.MAP, IntType.ITEM, "follow") { player, _ -> followMap(player); true }
        for (tile in DIG) SpadeDigListener.registerListener(tile) { dig(it) }

        // ---- the robes
        onUseWith(IntType.ITEM, Items.BUCKET_OF_SLIME_4286, G.BEDSHEET) { player, used, with ->
            if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                addItem(player, Items.BUCKET_1925)
                addItem(player, G.SLIMY_BEDSHEET)
                sendMessage(player, "You dip the bedsheet in the bucket of ectoplasm.")
            }
            true
        }
        onEquip(intArrayOf(G.BEDSHEET, G.SLIMY_BEDSHEET)) { player, node ->
            if (!G.inTown(player.location)) {
                sendMessage(player, "I'll only wear the bedsheet inside Port Phasmatys!")
                return@onEquip false
            }
            // the disguise: NPCs 1707 (white) and 1708 (green) are the "Ghost (?)" the cache draws a sheeted player as
            val sheet = node.id
            runTask(player, 1) { if (inEquipment(player, sheet)) { player.appearance.transformNPC(if (sheet == G.SLIMY_BEDSHEET) 1708 else 1707); player.appearance.sync() } }
            true
        }
        onUnequip(intArrayOf(G.BEDSHEET, G.SLIMY_BEDSHEET)) { player, _ ->
            player.appearance.transformNPC(-1)
            player.appearance.sync()
            true
        }
        on(G.PETITION, IntType.ITEM, "count") { player, _ ->
            val n = (G.vb(player, G.VB_SIGNATURES) - 1).coerceIn(0, 10)
            sendItemDialogue(player, G.PETITION, "You have obtained $n signature${if (n == 1) "" else "s"} so far.")
            true
        }
        on(G.PETITION, IntType.ITEM, "drop") { player, node ->
            if (removeItem(player, node.asItem())) sendMessage(player, "You drop the petition form; it blows away in the wind.")
            true
        }
        on(Obj.DOOR_5244, IntType.SCENERY, "open") { player, node ->
            val door = node.asScenery()
            if (door.location != COFFIN_DOOR) {
                DoorActionHandler.handleDoor(player, door)
                return@on true
            }
            val entering = DoorActionHandler.getEndLocation(player, door).getDistance(COFFIN) < player.location.getDistance(COFFIN)
            if (!entering || G.vb(player, G.VB_DOOR) == 1) {
                handleAutowalkDoor(player, door)
            } else {
                val disciple = findLocalNPC(player, NPCs.GHOST_DISCIPLE_1686)
                if (disciple != null) DialogueLabeller.open(player, DiscipleDoorDialogue(), disciple)
                else sendMessage(player, "The door is locked.")
            }
            true
        }
        onUseWith(IntType.SCENERY, G.BONE_KEY, Obj.DOOR_5244) { player, _, with ->
            when {
                with.location != COFFIN_DOOR -> sendMessage(player, "Nothing interesting happens.")
                G.vb(player, G.VB_DOOR) == 1 -> sendMessage(player, "The door is already unlocked.")
                else -> {
                    G.setVb(player, G.VB_DOOR, 1)
                    sendMessage(player, "You unlock the door.")
                }
            }
            true
        }
        on(Obj.COFFIN_5278, IntType.SCENERY, "open") { player, node ->
            sendMessage(player, "The coffin creaks open...")
            replaceScenery(node.asScenery(), Obj.COFFIN_5279, 100)
            true
        }
        on(Obj.COFFIN_5279, IntType.SCENERY, "close") { _, node ->
            replaceScenery(node.asScenery(), Obj.COFFIN_5278, -1)
            true
        }
        on(Obj.COFFIN_5279, IntType.SCENERY, "search") { player, _ ->
            if (G.stage(player) == G.GATHER && !G.has(player, G.ROBES) && G.vb(player, G.VB_GIVEN_ROBES) == 0) {
                addItemOrDrop(player, G.ROBES)
                sendItemDialogue(player, G.ROBES, "You take the Robes of Necrovarus from the remains of his mortal body.")
            } else {
                sendMessage(player, "You search the coffin but find nothing.")
            }
            true
        }

        registerMapZone(WindZone, UPPER_DECK)
    }
}

/** The giant lobster in the shipwreck's chest: its finder's alone, gone after two minutes, and remembered when killed. */
class GiantLobsterBehavior : NPCBehavior(NPCs.GIANT_LOBSTER_1693) {
    private fun owner(self: NPC) = getAttribute<Player?>(self, "owner", null)

    override fun tick(self: NPC): Boolean {
        val owner = owner(self)
        val age = GameWorld.ticks - getAttribute(self, "spawned-at", GameWorld.ticks)
        if (owner == null || !owner.isActive || age > 200) {
            if (self.isActive && self.skills.lifepoints > 0) self.clear()
        }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = owner(self) ?: return true
        if (attacker is Player && attacker != owner) {
            if (shouldSendMessage) sendMessage(attacker, "That lobster is busy with someone else.")
            return false
        }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = owner(self) ?: return
        G.setVb(owner, G.VB_LOBSTER, 1)
    }
}

/**
 * The shipwreck's upper deck: the windspeed overlay (interface 10) and the wind itself, which drops low now and again;
 * only in a low wind does the mast show the flag's colours.
 */
object WindZone : MapZone("Ghosts Ahoy upper deck", true) {
    private const val IFACE = Components.AHOY_WINDSPEED_10
    private const val ATTR_PULSE = "ahoy:wind-pulse"

    private fun onDeck(p: Player) = p.location.z == 2 && UPPER.insideBorder(p.location)
    private val UPPER = ZoneBorders(3616, 3541, 3622, 3545)

    override fun enter(e: Entity): Boolean {
        if (e is Player) update(e)
        return super.enter(e)
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) hide(e)
        return super.leave(e, logout)
    }

    override fun locationUpdate(e: Entity, last: Location?) {
        if (e is Player) update(e)
    }

    private fun update(p: Player) {
        if (!onDeck(p)) return hide(p)
        if (getAttribute(p, ATTR_PULSE, false)) return
        setAttribute(p, ATTR_PULSE, true)
        openOverlay(p, IFACE)
        show(p)
        GameWorld.Pulser.submit(object : Pulse(5) {
            override fun pulse(): Boolean {
                if (!p.isActive || !onDeck(p)) { hide(p); return true }
                // a low wind comes about one blow in three and lasts a blow
                setAttribute(p, GhostsAhoyListeners.ATTR_WIND_LOW, (1..3).random() == 1)
                show(p)
                return false
            }
        })
    }

    private fun show(p: Player) = setInterfaceText(p, if (getAttribute(p, GhostsAhoyListeners.ATTR_WIND_LOW, false)) "low" else "high", IFACE, 2)

    private fun hide(p: Player) {
        if (!getAttribute(p, ATTR_PULSE, false)) return
        removeAttribute(p, ATTR_PULSE)
        removeAttribute(p, GhostsAhoyListeners.ATTR_WIND_LOW)
        closeOverlay(p)
    }

    override fun configure() {}
}
