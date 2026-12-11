package content.quest.insearchofthemyreque

import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.AT_HOLLOWS
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.BOAT_FIXED
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.DOORS_OPEN
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.FIGHT
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.HOUND_DEAD
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.IN_HIDEOUT
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.KNOW_WALL
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.MET_ALL
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.THROUGH_WALL
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.UP_LADDER
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.VARBIT_INTRODUCED
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.VARBIT_RUNGS
import core.api.*
import core.game.component.Component
import core.game.dialogue.DialogueLabeller
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/**
 * The places of In Search of the Myreque: Cyreg's boat between Mort'ton and the Hollows, the tree and rope bridge, the
 * doors behind Curpile's tree, the caves under the swamp, the Myreque's hideout, the moving wall, the ladder and the
 * trapdoor behind the Hair of the Dog. The talk-to listeners of the quest's people are here; their lines are in
 * [MyrequeDialogues.kt].
 *
 * The same objects were open to everyone before the quest was built (BarrowsTunnelShortcut and BarrowsBoatPlugin, which
 * these listeners now run ahead of).
 */
class MyrequeListeners : InteractionListener {

    companion object {
        val MORTTON: Location = Location.create(3522, 3285, 0)
        val HOLLOWS: Location = Location.create(3500, 3380, 0)
        val BRIDGE_SOUTH: Location = Location.create(3502, 3427, 0)   // the sound rung beside the southern tree
        val BRIDGE_NORTH: Location = Location.create(3502, 3430, 0)   // the third broken rung, beside the northern tree
        val SOUTH_OF_BRIDGE: Location = Location.create(3502, 3425, 0)
        val NORTH_OF_BRIDGE: Location = Location.create(3503, 3431, 0)
        val INSIDE_DOORS: Location = Location.create(3500, 9812, 0)
        val OUTSIDE_DOORS: Location = Location.create(3509, 3448, 0)
        val BASEMENT: Location = Location.create(3477, 9845, 0)
        val BEHIND_TAVERN: Location = Location.create(3496, 3465, 0)

        /** The hidden entrance in the corridor's eastern alcove, the stalagmite before it, and the hideout's own way out. */
        val HIDEOUT_OUTSIDE: Location = Location.create(3492, 9823, 0)
        val STALAGMITE: Location = Location.create(3492, 9824, 0)
        const val HIDEOUT_X = 3505
        const val HIDEOUT_Y = 9831
        /** The cache has the hideout twice: on plane 2 with all six Myreque, on plane 0 with the four who live. */
        const val PLANE_BEFORE = 2
        const val PLANE_AFTER = 0
        val HIDEOUT = ZoneBorders(3502, 9829, 3515, 9846)

        /** The fairy ring's cave (DLS) on plane 3. Where its way out lands is a guess: by the doors to the Hollows. */
        val FAIRY_CAVE_EXIT: Location = Location.create(3501, 9818, 3)

        /**
         * The corridor's other cave mouths and the side rooms they open on (rats, spiders, goblins). The cache does not
         * say which mouth leads where; these pairs are by position, north to south.
         */
        val SIDE_CAVES: Map<Location, Location> = listOf(
            Location.create(3480, 9824, 0) to Location.create(3467, 9820, 0),
            Location.create(3488, 9814, 0) to Location.create(3476, 9806, 0),
            Location.create(3492, 9808, 0) to Location.create(3478, 9799, 0)
        ).flatMap { (a, b) -> listOf(a to b, b to a) }.toMap()

        const val ATTR_HOUND = "myreque:hound"
        const val ATTR_OWNER = "myreque:owner"
        const val ATTR_BRIDGE_SEEN = "/save:myreque:bridge-broke"

        private fun gone(player: Player) = InSearchOfTheMyreque.stage(player) >= FIGHT

        /** A tile beside [loc] that can be stood on: the open side of a cave mouth set in a wall. */
        fun beside(loc: Location): Location {
            for ((dx, dy) in listOf(0 to 1, 0 to -1, -1 to 0, 1 to 0, -1 to 1, 1 to 1, -1 to -1, 1 to -1)) {
                val tile = loc.transform(dx, dy, 0)
                if (!RegionManager.isClipped(tile)) return tile
            }
            return loc
        }

        fun rungFixed(player: Player, rung: Int) = InSearchOfTheMyreque.unlocked(player) || getVarbit(player, VARBIT_RUNGS[rung]) == 1
        fun bridgeMended(player: Player) = VARBIT_RUNGS.indices.all { rungFixed(player, it) }
        fun onBridge(entity: Entity) = entity.location.x == BRIDGE_SOUTH.x && entity.location.z == 0 && entity.location.y in BRIDGE_SOUTH.y..BRIDGE_NORTH.y

        /** The rung under bridge tile [y], or -1 for the sound one beside the southern tree. */
        private fun rungAt(y: Int) = y - BRIDGE_SOUTH.y - 1

        /** One of the five has been spoken to; all five move the quest on. */
        fun introduce(player: Player, bit: Int) {
            val met = getVarbit(player, VARBIT_INTRODUCED) or (1 shl bit)
            setVarbit(player, VARBIT_INTRODUCED, met, true)
            setAttribute(player, "/save:myreque:met-$bit", true) // the step guide reads these: it cannot test one bit of a varbit
            if (met == 0b11111) InSearchOfTheMyreque.setStage(player, MET_ALL)
        }

        /** Veliaf takes the weapons, and Vanstrom walks in behind the player. */
        fun giveWeapons(player: Player) {
            if (InSearchOfTheMyreque.stage(player) != MET_ALL || !InSearchOfTheMyreque.hasWeapons(player)) return
            InSearchOfTheMyreque.WEAPONS.forEach { (id, amount) -> removeItem(player, Item(id, amount)) }
            InSearchOfTheMyreque.setStage(player, FIGHT)
            closeDialogue(player)
            VanstromCutscene(player).start()
        }

        /** Curpile's answer to a failed quiz: the player wakes beside Cyreg's boat. */
        fun knockOut(player: Player, curpile: NPC) {
            closeDialogue(player)
            animate(curpile, 422)
            animate(player, 836)
            lock(player, 8)
            openOverlay(player, Components.FADE_TO_BLACK_120)
            sendDialogue(player, "Curpile knocks you out.")
            queueScript(player, 5) {
                teleport(player, MORTTON)
                animate(player, -1)
                closeOverlay(player)
                openInterface(player, Components.FADE_FROM_BLACK_170)
                sendDialogue(player, "Curpile knocks you out. You wake up back in Mort'ton.")
                return@queueScript stopExecuting(player)
            }
        }

        /** The boat ride, as it has always looked here: the journey screen, then the far bank. */
        fun sail(player: Player, dest: Location, arrival: String) {
            closeDialogue(player)
            lock(player, 8)
            player.interfaceManager.open(Component(Components.SWAMP_BOATJOURNEY_321))
            queueScript(player, 7) {
                teleport(player, dest)
                player.interfaceManager.close()
                if (dest == HOLLOWS && InSearchOfTheMyreque.stage(player) == BOAT_FIXED) InSearchOfTheMyreque.setStage(player, AT_HOLLOWS)
                sendDialogue(player, arrival)
                return@queueScript stopExecuting(player)
            }
        }

        /** Ten coins to Cyreg, as in 2009; the Ring of Charos (a) rides free. */
        fun payFare(player: Player): Boolean {
            if (inEquipment(player, Items.RING_OF_CHAROSA_6465)) return true
            if (removeItem(player, Item(Items.COINS_995, 10))) return true
            sendMessage(player, "You need 10 coins to pay for the boat.")
            return false
        }

        /** Boarding at Mort'ton. */
        fun boardAtMortton(player: Player, payNow: Boolean) {
            val stage = InSearchOfTheMyreque.stage(player)
            if (!InSearchOfTheMyreque.unlocked(player)) {
                if (stage < BOAT_FIXED) {
                    sendNPCDialogue(player, NPCs.CYREG_PADDLEHORN_1567, "Hey, hands off my boat!")
                    return
                }
                val missing = CyregPaddlehornDialogue.unprepared(player)
                if (missing != null) {
                    sendNPCDialogue(player, NPCs.CYREG_PADDLEHORN_1567, missing)
                    return
                }
            }
            if (payNow) {
                if (payFare(player)) sail(player, HOLLOWS, "You arrive at the Hollows.")
                return
            }
            sendDialogueOptions(player, "Do you want to take the boat journey?", "Yes", "No")
            addDialogueAction(player) { p, button ->
                if (button == 2 && payFare(p)) sail(p, HOLLOWS, "You arrive at the Hollows.") else closeDialogue(p)
            }
        }

        /** Into the Myreque's cave: the room with all six until Vanstrom has been, the room with four after. */
        fun enterHideout(player: Player) {
            val plane = if (gone(player)) PLANE_AFTER else PLANE_BEFORE
            teleport(player, beside(Location.create(HIDEOUT_X, HIDEOUT_Y, plane)))
            if (InSearchOfTheMyreque.stage(player) == DOORS_OPEN) InSearchOfTheMyreque.setStage(player, IN_HIDEOUT)
            ensureHound(player)
        }

        /** The hellhound waits in the hideout for as long as it is owed a fight; it comes back if the player left it. */
        fun ensureHound(player: Player) {
            if (InSearchOfTheMyreque.stage(player) != FIGHT) return
            val old = getAttribute<NPC?>(player, ATTR_HOUND, null)
            if (old != null && old.isActive) return
            val hound = NPC.create(NPCs.SKELETON_HELLHOUND_1575, Location.create(3505, 9834, PLANE_AFTER))
            hound.isRespawn = false
            hound.isAggressive = true
            setAttribute(hound, ATTR_OWNER, player)
            hound.init()
            setAttribute(player, ATTR_HOUND, hound)
            hound.attack(player)
        }
    }

    override fun defineDestinationOverrides() {
        // The bridge hangs over the swamp: a player on it acts from where they stand, one below it from beside the tree.
        setDest(IntType.SCENERY, intArrayOf(SceneryObj.ROPE_BRIDGE_5002), "walk-here", "repair") { entity, _ -> entity.location }
        setDest(IntType.SCENERY, intArrayOf(SceneryObj.TREE_5005), "climb up", "climb down") { entity, node ->
            when {
                onBridge(entity) -> entity.location
                node.location.y > BRIDGE_NORTH.y -> NORTH_OF_BRIDGE
                else -> SOUTH_OF_BRIDGE
            }
        }
    }

    override fun defineListeners() {
        // ---- the people ----
        on(intArrayOf(NPCs.MUMMY_2020, NPCs.VANSTROM_KLAUSE_1577, NPCs.STRANGER_1576), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, if (gone(player)) StrangerDialogue() else VanstromKlauseDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.CYREG_PADDLEHORN_1567, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CyregPaddlehornDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.CURPILE_FYOD_1568, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CurpileFyodDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.VELIAF_HURTZ_1569, IntType.NPC, "talk-to") { player, node ->
            // the later quests of the series are asked first, newest first; each returns false when it has nothing to say
            if (content.quest.legacyofseergaze.SeergazeHooks.talk(player, node as NPC)) return@on true // Legacy of Seergaze
            if (content.quest.darknessofhallowvale.HallowvaleVeliaf.talk(player, node)) return@on true // Darkness of Hallowvale
            if (content.quest.inaidofthemyreque.InAidDialogues.hideout(player, node)) return@on true // In Aid of the Myreque
            DialogueLabeller.open(player, VeliafHurtzDialogue(), node)
            return@on true
        }
        on(MyrequeMemberDialogue.Member.values().map { it.npc }.toIntArray(), IntType.NPC, "talk-to") { player, node ->
            if (content.quest.legacyofseergaze.SeergazeHooks.talk(player, node as NPC)) return@on true // Legacy of Seergaze (Ivan)
            if (node.id in intArrayOf(1572, 1573, 1574) && content.quest.inaidofthemyreque.InAidDialogues.hideout(player, node)) return@on true // In Aid of the Myreque
            DialogueLabeller.open(player, MyrequeMemberDialogue(MyrequeMemberDialogue.Member.of(node.id)!!), node as NPC)
            return@on true
        }

        // ---- Cyreg's boat ----
        on(SceneryObj.SWAMP_BOATY_6969, IntType.SCENERY, "board") { player, _ ->
            boardAtMortton(player, false)
            return@on true
        }
        on(SceneryObj.SWAMP_BOATY_6969, IntType.SCENERY, "board ( pay 10 )") { player, _ ->
            boardAtMortton(player, true)
            return@on true
        }
        on(SceneryObj.SWAMP_BOATY_6970, IntType.SCENERY, "board") { player, _ ->
            sail(player, MORTTON, "You arrive at Mort'ton.")
            return@on true
        }

        // ---- the tree and the rope bridge ----
        on(SceneryObj.TREE_5005, IntType.SCENERY, "climb up") { player, node ->
            val north = node.location.y > BRIDGE_NORTH.y
            when {
                onBridge(player) -> sendMessage(player, "You are already up the tree.")
                north && !rungFixed(player, 2) -> sendMessage(player, "The rope bridge has rotted through on this side. It will have to be mended from the south.")
                else -> ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, if (north) BRIDGE_NORTH else BRIDGE_SOUTH, "You climb up the tree.")
            }
            return@on true
        }
        on(SceneryObj.TREE_5005, IntType.SCENERY, "climb down") { player, node ->
            val north = node.location.y > BRIDGE_NORTH.y
            when {
                !onBridge(player) -> sendMessage(player, "You are not up the tree.")
                player.location != (if (north) BRIDGE_NORTH else BRIDGE_SOUTH) -> sendMessage(player, "You need to cross the bridge to reach that tree.")
                else -> ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, if (north) NORTH_OF_BRIDGE else SOUTH_OF_BRIDGE, "You climb down the tree.")
            }
            return@on true
        }
        on(SceneryObj.ROPE_BRIDGE_5002, IntType.SCENERY, "walk-here") { player, node ->
            if (!onBridge(player)) {
                sendMessage(player, "You can't reach the bridge from down here.")
                return@on true
            }
            // walk as far towards the clicked board as the mended rungs allow
            val step = if (node.location.y > player.location.y) 1 else -1
            var y = player.location.y
            while (y != node.location.y) {
                val rung = rungAt(y + step)
                if (rung >= 0 && !rungFixed(player, rung)) break
                y += step
            }
            if (y != node.location.y) {
                if (!getAttribute(player, ATTR_BRIDGE_SEEN, false)) {
                    setAttribute(player, ATTR_BRIDGE_SEEN, true)
                    sendDialogue(player, "This bridge looks pretty old. The wooden boards break apart beneath your feet.")
                } else sendMessage(player, "The bridge is broken ahead. It needs repairing before you can cross.")
            }
            if (y != player.location.y) {
                val from = player.location
                val to = Location.create(from.x, y, 0)
                forceMove(player, from, to, 0, 30 * Math.abs(y - from.y))
            }
            return@on true
        }
        on(SceneryObj.ROPE_BRIDGE_5002, IntType.SCENERY, "repair") { player, node ->
            val rung = rungAt(node.location.y)
            when {
                rung < 0 -> sendMessage(player, "This bridge rung already looks fixed; that's why you're able to stand on it.")
                rungFixed(player, rung) -> sendMessage(player, "You have already fixed this part of the bridge.")
                !onBridge(player) || Math.abs(player.location.y - node.location.y) != 1 -> sendMessage(player, "You can't reach that part of the bridge from here.")
                !inInventory(player, Items.HAMMER_2347) -> sendMessage(player, "You need a hammer to repair the bridge.")
                !inInventory(player, Items.PLANK_960) || amountInInventory(player, Items.STEEL_NAILS_1539) < 75 ->
                    sendMessage(player, "You need a plank and 75 steel nails to repair this part of the bridge.")
                else -> {
                    lock(player, 3)
                    animate(player, 898)
                    removeItem(player, Item(Items.PLANK_960, 1))
                    removeItem(player, Item(Items.STEEL_NAILS_1539, 75))
                    setVarbit(player, VARBIT_RUNGS[rung], 1, true)
                    sendMessage(player, "You repair the bridge with a plank and some nails.")
                }
            }
            return@on true
        }

        // ---- the doors behind Curpile's tree ----
        on(SceneryObj.WOODEN_DOORS_30265, IntType.SCENERY, "open") { player, _ ->
            if (InSearchOfTheMyreque.stage(player) >= DOORS_OPEN || InSearchOfTheMyreque.unlocked(player)) teleport(player, INSIDE_DOORS)
            else sendDialogue(player, "There seems to be a strange combination on the door. It would take ages to work it out.")
            return@on true
        }
        on(intArrayOf(SceneryObj.WOODEN_DOORS_30261, SceneryObj.WOODEN_DOORS_30262), IntType.SCENERY, "open") { player, _ ->
            teleport(player, OUTSIDE_DOORS)
            return@on true
        }

        // ---- the caves ----
        on(SceneryObj.CAVE_ENTRANCE_5046, IntType.SCENERY, "enter") { player, node ->
            val at = node.location
            val side = SIDE_CAVES[at]
            when {
                at == HIDEOUT_OUTSIDE -> enterHideout(player)
                at.x == HIDEOUT_X && at.y == HIDEOUT_Y -> teleport(player, beside(STALAGMITE))
                at == FAIRY_CAVE_EXIT -> teleport(player, INSIDE_DOORS)
                side != null -> teleport(player, beside(side))
                else -> sendMessage(player, "The cave is choked with fallen rock a little way in.")
            }
            return@on true
        }
        on(SceneryObj.STALAGMITE_5050, IntType.SCENERY, "squeeze-past") { player, _ ->
            sendMessage(player, "You squeeze past the stalagmite.")
            enterHideout(player)
            return@on true
        }
        on(SceneryObj.STALAGMITE_5050, IntType.SCENERY, "look") { player, _ ->
            sendMessage(player, "There is a gap behind the stalagmite, just wide enough to squeeze through.")
            return@on true
        }

        // ---- the way out to Canifis ----
        on(SceneryObj.WALL_5052, IntType.SCENERY, "search") { player, node ->
            if (InSearchOfTheMyreque.stage(player) < KNOW_WALL && !InSearchOfTheMyreque.unlocked(player)) {
                sendMessage(player, "You see nothing interesting about this wall.")
                return@on true
            }
            sendMessage(player, "You search the wall and find the door which Veliaf told you about.")
            sendMessage(player, "You walk through.")
            handleAutowalkDoor(player, node as Scenery)
            if (InSearchOfTheMyreque.stage(player) == KNOW_WALL) InSearchOfTheMyreque.setStage(player, THROUGH_WALL)
            return@on true
        }
        on(SceneryObj.LADDER_5054, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, BEHIND_TAVERN, "You emerge to the south of the 'Hair of the Dog' tavern in Canifis.")
            val stage = InSearchOfTheMyreque.stage(player)
            if (stage == KNOW_WALL || stage == THROUGH_WALL) InSearchOfTheMyreque.setStage(player, UP_LADDER)
            return@on true
        }
        on(SceneryObj.TRAPDOOR_5055, IntType.SCENERY, "open") { player, _ ->
            val stage = InSearchOfTheMyreque.stage(player)
            when {
                stage >= UP_LADDER || InSearchOfTheMyreque.unlocked(player) -> teleport(player, BASEMENT)
                stage >= KNOW_WALL -> sendMessage(player, "This trap door seems to be locked.")
                else -> sendMessage(player, "This trap door seems to be locked. You're not really sure where it would lead to.")
            }
            return@on true
        }
    }
}

/**
 * Vanstrom's "little pet" (level 97). It belongs to the player it was left for, hunts only them, and goes when they leave
 * the hideout; it is there again when they come back. In 2009 it dropped four big bones and two uncut rubies.
 */
class SkeletonHellhoundBehavior : NPCBehavior(NPCs.SKELETON_HELLHOUND_1575) {
    private fun owner(self: NPC) = getAttribute<Player?>(self, MyrequeListeners.ATTR_OWNER, null)

    override fun tick(self: NPC): Boolean {
        val owner = owner(self) ?: return true
        val here = owner.isActive && owner.location.z == MyrequeListeners.PLANE_AFTER && MyrequeListeners.HIDEOUT.insideBorder(owner.location)
        if (!here) {
            if (getAttribute<NPC?>(owner, MyrequeListeners.ATTR_HOUND, null) == self) removeAttribute(owner, MyrequeListeners.ATTR_HOUND)
            self.clear()
            return false
        }
        if (!self.inCombat()) self.attack(owner)
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = owner(self) ?: return true
        if (attacker != owner && shouldSendMessage && attacker is Player) sendMessage(attacker, "That hellhound is hunting someone else.")
        return attacker == owner
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = owner(self).let { it == null || it == target }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = owner(self) ?: return
        removeAttribute(owner, MyrequeListeners.ATTR_HOUND)
        repeat(4) { produceGroundItem(owner, Items.BIG_BONES_532, 1, self.location) }
        repeat(2) { produceGroundItem(owner, Items.UNCUT_RUBY_1619, 1, self.location) }
        if (InSearchOfTheMyreque.stage(owner) == FIGHT) InSearchOfTheMyreque.setStage(owner, HOUND_DEAD)
    }
}
