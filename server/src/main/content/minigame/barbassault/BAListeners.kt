package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import org.rs09.consts.Sounds

/** Every click in the outpost, the lobby and the arena, and the arena's items. */
class BAListeners : InteractionListener {

    /** Options with a zero-based answer (the interpreter numbers the first option 2). */
    private fun choose(p: Player, title: String, vararg options: String, then: (Int) -> Unit) {
        sendDialogueOptions(p, title, *options)
        addDialogueAction(p) { pl, button -> pl.dialogueInterpreter.close(); then(button - 2) }
    }

    private fun session(p: Player): BASession? = BASessions.of(p)

    private fun needRole(p: Player, role: Role): BASession? {
        val s = session(p) ?: return null
        if (s.role(p) != role) { sendMessage(p, "You need to be the ${role.title.lowercase()} to do that."); return null }
        return s
    }

    private fun give(p: Player, s: BASession, id: Int, n: Int): Int {
        var got = 0
        val stack = itemDefinition(id).isStackable
        if (stack) { if (addItem(p, id, n)) got = n }
        else repeat(n) { if (freeSlots(p) > 0 && addItem(p, id)) got++ }
        if (got > 0 && id !in BarbAssault.GAME_ITEMS) s.given[p]?.merge(id, got, Int::plus)
        if (got == 0) sendMessage(p, "You don't have enough inventory space.")
        return got
    }

    override fun defineListeners() {
        // ---- the outpost and the lobby --------------------------------------------------------------------------
        on(BarbAssault.OUTPOST_LADDER, IntType.SCENERY, "climb-down") { p, _ ->
            if (BarbAssault.tutorial(p) == 0) { sendNPCDialogue(p, BarbAssault.CAIN, "Oi! You there! Report to me before you go sniffing around down there!"); return@on true }
            climb(p, BarbAssault.LOBBY, true)
            return@on true
        }
        on(BarbAssault.LOBBY_LADDER, IntType.SCENERY, "climb-up") { p, _ ->
            BALobby.leaveTeam(p)
            climb(p, BarbAssault.OUTPOST, false)
            return@on true
        }
        on(BarbAssault.ROOM_DOORS, IntType.SCENERY, "pass") { p, node -> passDoor(p, node as Scenery); return@on true }
        on(BarbAssault.ROOM_DOORS[0], IntType.SCENERY, "reset-wave") { p, _ -> resetWave(p); return@on true }
        on(BarbAssault.SCROLL_TABLE, IntType.SCENERY, "take-from") { p, _ ->
            val room = BarbAssault.roomAt(p.location)
            if (room == 0) return@on true
            if (BALobby.teamOf(p)?.let { it.leader !== p } == true) { sendMessage(p, "You are already in someone else's team."); return@on true }
            // one left over from another team is no use: it is written anew
            if (inInventory(p, BarbAssault.SCROLL) && BALobby.teamOf(p) != null) { sendMessage(p, "You already have a recruitment scroll."); return@on true }
            BALobby.takeScroll(p)
            if (addItem(p, BarbAssault.SCROLL)) {
                BALobby.lead(p, room)
                sendMessage(p, "You take a recruitment scroll. Use it on other players to recruit them to your team.")
            }
            return@on true
        }
        on(BarbAssault.WAVE_LADDER, IntType.SCENERY, "climb-down") { p, node -> BALobby.climbDown(p, BarbAssault.roomAt(node.location)); return@on true }
        on(BarbAssault.INFORMATION_SCROLL, IntType.SCENERY, "read") { p, _ ->
            sendDialogue(p, "To form a team, take a scroll from the table in a wave room and use it on the players you want. Each recruit picks a role. The leader climbs down the ladder when ready; any role left empty is filled by a barbarian. In the room marked with an arrow a team is made for you.")
            return@on true
        }
        on(BarbAssault.BLACKBOARD, IntType.SCENERY, "read") { p, _ -> BAInterfaces.status(p); return@on true }
        on(BarbAssault.STATUES, IntType.SCENERY, "inspect") { p, node -> sendDialogue(p, PLAQUES[node.id - 20164]); return@on true }

        // ---- the scroll ------------------------------------------------------------------------------------------
        on(BarbAssault.SCROLL, IntType.ITEM, "read") { p, _ ->
            BALobby.showTeam(p)
            BALobby.teamOf(p)?.takeIf { it.leader === p }?.let { BAInterfaces.leaderScreen(p, it) }
            return@on true
        }
        on(BarbAssault.SCROLL, IntType.ITEM, "write-role") { p, _ ->
            choose(p, "Choose your role", "Attacker", "Defender", "Collector", "Healer") { i -> BALobby.setLeaderRole(p, Role.values()[i]) }
            return@on true
        }
        on(BarbAssault.SCROLL, IntType.ITEM, "clear") { p, _ -> BALobby.clearScroll(p); return@on true }
        onUseWith(IntType.PLAYER, -1, BarbAssault.SCROLL) { p, _, with -> BALobby.recruit(p, with as Player); return@onUseWith true }

        // ---- the arena's ladder out -------------------------------------------------------------------------------
        on(BarbAssault.ARENA_LADDER, IntType.SCENERY, "climb-up") { p, _ ->
            val s = session(p)
            if (s == null) { climb(p, BarbAssault.LOBBY, false); return@on true }
            choose(p, "Leave the wave?", "Yes, leave.", "No, stay.") { i -> if (i == 0) { s.leave(p, false); climb(p, BarbAssault.LOBBY, false) } }
            return@on true
        }

        // ---- the machines -----------------------------------------------------------------------------------------
        on(BarbAssault.ATTACKER_MACHINE, IntType.SCENERY, "take-arrows") { p, node ->
            val s = needRole(p, Role.ATTACKER) ?: return@on true
            choose(p, "Which arrows?", "Bronze arrows", "Iron arrows", "Steel arrows", "Mithril arrows") { i ->
                vend(p, node as Scenery); give(p, s, BarbAssault.ARROWS[i], 30)
            }
            return@on true
        }
        on(BarbAssault.ATTACKER_MACHINE, IntType.SCENERY, "take-runes") { p, node ->
            val s = needRole(p, Role.ATTACKER) ?: return@on true
            choose(p, "Which runes?", "Air runes", "Water runes", "Earth runes", "Fire runes") { i ->
                vend(p, node as Scenery)
                val magic = getStatLevel(p, Skills.MAGIC)
                give(p, s, BarbAssault.ELEMENT_RUNES[i], 100)
                // the catalysts for the best strike, bolt, blast or wave the attacker can cast
                val cat = when { magic >= 62 -> 3; magic >= 41 -> 2; magic >= 17 -> 1; else -> 0 }
                give(p, s, BarbAssault.CATALYSTS[cat], 30)
            }
            return@on true
        }
        on(BarbAssault.DEFENDER_MACHINE, IntType.SCENERY, "take-tofu", "take-worms", "take-crackers", "stock-up") { p, node ->
            val s = needRole(p, Role.DEFENDER) ?: return@on true
            vend(p, node as Scenery)
            when (getUsedOption(p)) {
                "take-tofu" -> give(p, s, BarbAssault.TOFU, 1)
                "take-worms" -> give(p, s, BarbAssault.WORMS, 1)
                "take-crackers" -> give(p, s, BarbAssault.CRACKERS, 1)
                else -> stockUp(p, s, BarbAssault.BAIT)
            }
            return@on true
        }
        on(BarbAssault.HEALER_MACHINE, IntType.SCENERY, "take-vial", "take-tofu", "take-worms", "take-meat", "stock-up") { p, node ->
            val s = needRole(p, Role.HEALER) ?: return@on true
            vend(p, node as Scenery)
            when (getUsedOption(p)) {
                "take-vial" -> if (BarbAssault.VIALS.any { inInventory(p, it) }) sendMessage(p, "You already have a healing vial.") else give(p, s, BarbAssault.VIALS[0], 1)
                "take-tofu" -> give(p, s, BarbAssault.POISON_TOFU, 1)
                "take-worms" -> give(p, s, BarbAssault.POISON_WORMS, 1)
                "take-meat" -> give(p, s, BarbAssault.POISON_MEAT, 1)
                else -> {
                    if (BarbAssault.VIALS.none { inInventory(p, it) }) give(p, s, BarbAssault.VIALS[0], 1)
                    stockUp(p, s, BarbAssault.POISON_FOOD)
                }
            }
            return@on true
        }

        // ---- the healer spring and vial ------------------------------------------------------------------------------
        on(BarbAssault.HEALER_SPRING, IntType.SCENERY, "drink-from") { p, _ ->
            val s = needRole(p, Role.HEALER) ?: return@on true
            animate(p, 5407)
            val lvl = BarbAssault.level(p, Role.HEALER)
            heal(p, lvl + p.skills.maximumLifepoints * lvl / 10)
            p.settings.setRunEnergy(minOf(100.0, p.settings.runEnergy + 15.0 + 5 * lvl))
            curePoison(p)
            sendMessage(p, "You drink from the spring and feel refreshed.")
            s.hud(p)
            return@on true
        }
        on(BarbAssault.HEALER_SPRING, IntType.SCENERY, "take-from") { p, _ -> fillVial(p); return@on true }
        onUseWith(IntType.SCENERY, BarbAssault.VIALS, BarbAssault.HEALER_SPRING) { p, _, _ -> fillVial(p); return@onUseWith true }
        onUseWith(IntType.PLAYER, -1, *BarbAssault.VIALS) { p, used, with ->
            val s = needRole(p, Role.HEALER) ?: return@onUseWith true
            val t = with as Player
            if (s.role(t) == null) { sendMessage(p, "You can only heal your own team."); return@onUseWith true }
            s.heal(p, t, used.id)
            return@onUseWith true
        }

        // ---- horns ---------------------------------------------------------------------------------------------------
        on(BarbAssault.ATTACKER_HORNS, IntType.ITEM, "tell-red", "tell-green", "tell-blue", "medic") { p, _ ->
            horn(p, mapOf("tell-red" to 0, "tell-green" to 1, "tell-blue" to 2)); return@on true
        }
        on(BarbAssault.COLLECTOR_HORN, IntType.ITEM, "tell-style1", "tell-style2", "tell-style3", "tell-style4", "medic") { p, _ ->
            horn(p, mapOf("tell-style1" to 0, "tell-style2" to 1, "tell-style3" to 2, "tell-style4" to 3)); return@on true
        }
        on(BarbAssault.HEALER_HORNS, IntType.ITEM, "tell-tofu", "tell-crackers", "tell-worms", "medic") { p, _ ->
            horn(p, mapOf("tell-tofu" to 0, "tell-worms" to 1, "tell-crackers" to 2)); return@on true
        }
        on(BarbAssault.DEFENDER_HORN, IntType.ITEM, "tell-tofu", "tell-worms", "tell-meat", "medic") { p, _ ->
            horn(p, mapOf("tell-tofu" to 0, "tell-worms" to 1, "tell-meat" to 2)); return@on true
        }
        on(BarbAssault.HORN_OF_GLORY, IntType.SCENERY, "call") { p, _ ->
            val s = session(p) ?: return@on true
            if (s.queenOut) { sendMessage(p, "There's no need for calls now: the queen is out!"); return@on true }
            BAInterfaces.hornOfGlory(p, s)
            return@on true
        }

        // ---- the collector: eggs, bag, launcher -----------------------------------------------------------------------
        on(BarbAssault.EGGS + intArrayOf(BarbAssault.YELLOW_EGG), IntType.GROUNDITEM, "take") { p, node ->
            val s = session(p) ?: return@on core.game.global.action.PickupHandler.take(p, node as GroundItem)
            s.takeEgg(p, node as GroundItem)
            return@on true
        }
        on(BarbAssault.COLLECTION_BAGS, IntType.ITEM, "look-in") { p, _ -> session(p)?.let { sendMessage(p, it.bagContents(p)) }; return@on true }
        on(BarbAssault.COLLECTION_BAGS, IntType.ITEM, "empty") { p, _ -> session(p)?.emptyBag(p); return@on true }
        on(BarbAssault.EGG_LAUNCHER, IntType.SCENERY, "shoot") { p, _ ->
            val s = session(p) ?: return@on true
            BAInterfaces.launcher(p, s)
            return@on true
        }
        val loadable = BarbAssault.EGGS + intArrayOf(BarbAssault.OMEGA_EGG)
        onUseWith(IntType.SCENERY, loadable, BarbAssault.EGG_LAUNCHER, *BarbAssault.EGG_HOPPERS) { p, used, _ ->
            session(p)?.load(p, used.id); return@onUseWith true
        }
        on(BarbAssault.EGG_HOPPERS, IntType.SCENERY, "load") { p, _ ->
            val s = session(p) ?: return@on true
            for (e in loadable) if (inInventory(p, e)) s.load(p, e)
            return@on true
        }
        on(BarbAssault.EGG_HOPPERS, IntType.SCENERY, "look-in") { p, _ ->
            val s = session(p) ?: return@on true
            sendMessage(p, "The hopper holds ${s.stock[0]} red, ${s.stock[1]} green, ${s.stock[2]} blue and ${s.stock[3]} omega eggs.")
            return@on true
        }

        // ---- the defender: bait, traps, caves ------------------------------------------------------------------------
        on(BarbAssault.BAIT, IntType.ITEM, "drop") { p, node ->
            val s = session(p) ?: return@on false
            if (removeItem(p, Item(node.id))) s.dropBait(p, node.id)
            return@on true
        }
        on(intArrayOf(BarbAssault.RUNNER_TRAPS[1], BarbAssault.RUNNER_TRAPS[2]), IntType.SCENERY, "fix") { p, node ->
            val s = needRole(p, Role.DEFENDER) ?: return@on true
            val t = s.trapAt(node.location)
            if (t < 0) return@on true
            lock(p, 3)
            animate(p, 5416)
            playAudioNearby(p, Sounds.BARBASSAULT_BUILD_TRAPDOOR_3298)
            runTask(p, 3) { s.trapCharges[t] = 2; s.setTrap(t); sendMessage(p, "You repair the trap.") }
            return@on true
        }
        on(BarbAssault.PENANCE_CAVES[0], IntType.SCENERY, "block") { p, node ->
            val s = needRole(p, Role.DEFENDER) ?: return@on true
            lock(p, 4); animate(p, 5417)
            playAudioNearby(p, Sounds.BARBASSAULT_BUILD_3297)
            runTask(p, 4) {
                replaceScenery(node as Scenery, BarbAssault.PENANCE_CAVES[1], -1)
                s.blocked[node.location] = GameWorld.ticks + 100
                sendMessage(p, "You block the cave mouth. The Penance will break it down before long.")
                // the Penance smash the barricade from inside
                runWorldTask(100) { getScenery(node.location)?.let { if (it.id == BarbAssault.PENANCE_CAVES[1]) { animateScenery(it, 5418); playGlobalAudio(it.location, Sounds.BARBASSAULT_SMASH_3306); replaceScenery(it, BarbAssault.PENANCE_CAVES[2], -1) } } }
            }
            return@on true
        }
        on(BarbAssault.PENANCE_CAVES[1], IntType.SCENERY, "demolish") { p, node ->
            val s = session(p) ?: return@on true
            animate(p, 5418)
            playAudioNearby(p, Sounds.BARBASSAULT_SMASH_3306)
            replaceScenery(node as Scenery, BarbAssault.PENANCE_CAVES[0], -1)
            s.blocked.remove(node.location)
            return@on true
        }
        on(BarbAssault.PENANCE_CAVES[2], IntType.SCENERY, "fix") { p, node ->
            val s = needRole(p, Role.DEFENDER) ?: return@on true
            lock(p, 4); animate(p, 5417)
            playAudioNearby(p, Sounds.BARBASSAULT_BUILD_3297)
            runTask(p, 4) { replaceScenery(node as Scenery, BarbAssault.PENANCE_CAVES[1], -1); s.blocked[node.location] = GameWorld.ticks + 100 }
            return@on true
        }

        // ---- the healer: poisoned food ----------------------------------------------------------------------------------
        onUseWith(IntType.NPC, BarbAssault.POISON_FOOD, *BarbAssault.HEALERS) { p, used, with ->
            val s = needRole(p, Role.HEALER) ?: return@onUseWith true
            s.poisonHealer(p, with as NPC, used.id)
            return@onUseWith true
        }

        // ---- the queen's omega eggs (wave 10) ---------------------------------------------------------------------------
        on(BarbAssault.MUSHROOM, IntType.SCENERY, "get-spikes") { p, _ ->
            val s = needRole(p, Role.ATTACKER) ?: return@on true
            animate(p, 827)
            playAudioNearby(p, Sounds.BARBASSAULT_SPIKES_3307)
            give(p, s, BarbAssault.SPIKES, 1)
            return@on true
        }
        onUseWith(IntType.SCENERY, BarbAssault.YELLOW_EGG, *BarbAssault.POISON_CRATERS) { p, _, _ -> dunkPoison(p); return@onUseWith true }
        on(BarbAssault.POISON_CRATERS, IntType.SCENERY, "dunk") { p, _ -> dunkPoison(p); return@on true }
        onUseWith(IntType.ITEM, BarbAssault.SPIKES, BarbAssault.POISONED_EGG) { p, used, with ->
            needRole(p, Role.ATTACKER) ?: return@onUseWith true
            if (removeItem(p, Item(used.id)) && removeItem(p, Item(BarbAssault.POISONED_EGG))) { addItem(p, BarbAssault.SPIKED_EGG); playAudioNearby(p, Sounds.BARBASSAULT_SPIKES_3307); sendMessage(p, "You push the spikes into the poisoned egg.") }
            return@onUseWith true
        }
        on(BarbAssault.LAVA_CRATERS, IntType.SCENERY, "dunk") { p, _ -> dunkLava(p); return@on true }
        onUseWith(IntType.SCENERY, BarbAssault.SPIKED_EGG, *BarbAssault.LAVA_CRATERS) { p, _, _ -> dunkLava(p); return@onUseWith true }
        // passing eggs along the chain: use one on a teammate
        onUseWith(IntType.PLAYER, -1, BarbAssault.YELLOW_EGG, BarbAssault.POISONED_EGG, BarbAssault.SPIKED_EGG, BarbAssault.OMEGA_EGG,
            BarbAssault.RED_EGG, BarbAssault.GREEN_EGG, BarbAssault.BLUE_EGG, BarbAssault.SPIKES) { p, used, with ->
            val s = session(p) ?: return@onUseWith true
            val t = with as Player
            if (s.role(t) == null) return@onUseWith true
            if (!hasSpaceFor(t, Item(used.id))) { sendMessage(p, "${t.username} has no room for it."); return@onUseWith true }
            if (removeItem(p, Item(used.id))) { addItem(t, used.id); sendMessage(p, "You pass the ${getItemName(used.id).lowercase()} to ${t.username}.") }
            return@onUseWith true
        }

        // ---- the barbarians ----------------------------------------------------------------------------------------------
        on(BarbAssault.CAIN, IntType.NPC, "tutorial") { p, npc ->
            if (BarbAssault.tutorial(p) == 0) { sendDialogue(p, "You'd best introduce yourself first!"); return@on true }
            BAInterfaces.tutorial(p)
            return@on true
        }
        on(BarbAssault.CONNAD, IntType.NPC, "get-rewards") { p, _ ->
            if (BarbAssault.tutorial(p) == 0) { sendNPCDialogue(p, BarbAssault.CONNAD, "Sorry soldier, you don't have permission to speak with me yet. Go and talk to the Captain."); return@on true }
            BAInterfaces.shop(p)
            return@on true
        }
        onUseWith(IntType.NPC, BARewards.SELLABLE, BarbAssault.CONNAD) { p, used, _ -> BARewards.sellBack(p, used.id); return@onUseWith true }
        on(BarbAssault.QUEEN_HELP_BOOK, IntType.ITEM, "read") { p, _ ->
            // the book's own pages have no transcript: its advice, from the OSRS wiki's "Killing the queen"
            sendDialogue(p, "Queen Help. Collector: gather her yellow eggs, give them to the healer. Healer: dunk them in a poison crater, give them to the attacker. Attacker: push in spikes from the petrified mushrooms, give them to the defender. Defender: dunk them in a lava crater, give them to the collector. Collector: load the omega eggs and everyone fire!")
            return@on true
        }
        on(BarbAssault.PRIVATES, IntType.NPC, "talk-to") { p, npc ->
            sendNPCDialogue(p, npc.id, PRIVATE_LINES[npc.id - BarbAssault.PRIVATES[0]])
            return@on true
        }
    }

    private fun climb(p: Player, to: Location, down: Boolean) {
        lock(p, 2)
        animate(p, if (down) 827 else 828)
        runTask(p, 1) { teleport(p, to) }
    }

    private fun vend(p: Player, machine: Scenery) {
        animate(p, 5419)
        animateScenery(machine, 5420)
        playAudioNearby(p, Sounds.BARBASSAULT_VENDING_3310)
    }

    private fun stockUp(p: Player, s: BASession, ids: IntArray) {
        val each = (freeSlots(p) / ids.size).coerceAtLeast(1)
        for (id in ids) if (freeSlots(p) > 0) give(p, s, id, each)
    }

    private fun fillVial(p: Player) {
        needRole(p, Role.HEALER) ?: return
        val v = BarbAssault.VIALS.firstOrNull { inInventory(p, it) } ?: run { sendMessage(p, "You need a healing vial to fill."); return }
        if (v == BarbAssault.VIALS[4]) { sendMessage(p, "Your vial is already full."); return }
        animate(p, 5400)
        playAudioNearby(p, Sounds.BARBASSAULT_FILL_VIAL_1045)
        replaceSlot(p, p.inventory.getSlot(Item(v)), Item(BarbAssault.VIALS[4]))
        sendMessage(p, "You fill the vial at the spring.")
    }

    private fun dunkPoison(p: Player) {
        needRole(p, Role.HEALER) ?: return
        if (!removeItem(p, Item(BarbAssault.YELLOW_EGG))) { sendMessage(p, "You need a yellow egg to dunk in the crater."); return }
        animate(p, 5401)
        playAudioNearby(p, Sounds.BARBASSAULT_EGG_DIPPING_3299)
        addItem(p, BarbAssault.POISONED_EGG)
        sendMessage(p, "You dunk the egg in the poison crater.")
    }

    private fun dunkLava(p: Player) {
        needRole(p, Role.DEFENDER) ?: return
        if (!removeItem(p, Item(BarbAssault.SPIKED_EGG))) { sendMessage(p, "You need a spiked, poisoned egg to dunk in the lava."); return }
        animate(p, 5401)
        playAudioNearby(p, Sounds.BARBASSAULT_EGG_DIPPING_3299)
        addItem(p, BarbAssault.OMEGA_EGG)
        sendMessage(p, "You dunk the egg in the lava. It glows with a fearsome power: an omega egg!")
    }

    /** The horn's options: [choices] maps each tell- option to its channel value; "medic" calls the healer. */
    private fun horn(p: Player, choices: Map<String, Int>) {
        val s = session(p) ?: run { sendMessage(p, "There's nobody to call to out here."); return }
        val role = s.role(p) ?: return
        val opt = getUsedOption(p)
        if (opt == "medic") { s.medic(p); return }
        val v = choices[opt] ?: return
        s.call(p, role.calls, v)
    }

    /** The wave 1 door's "Reset-wave" (OSRS, 11 September 2014), asked as Captain Cain asks it. */
    private fun resetWave(p: Player) {
        val wave = BarbAssault.wave(p)
        if (wave == 1) { sendMessage(p, "You are already on wave one."); return }
        choose(p, "Reset your current wave to one?", "Yes, reset my wave to one.", "No, I want to stay on wave $wave.") { i ->
            if (i != 0) return@choose
            BarbAssault.setWave(p, 1)
            sendDialogue(p, "Your current Barbarian Assault wave is now: 1")
        }
    }

    private fun passDoor(p: Player, door: Scenery) {
        val i = door.id - BarbAssault.ROOM_DOORS[0]
        val wave = if (i in 0..9) i + 1 else 0
        // the door is on its tile's north edge: the tile itself is the room's, the one north of it the corridor's
        val inside = p.location.y <= door.location.y
        if (!inside) {
            if (BarbAssault.tutorial(p) < 2) { sendMessage(p, "You should finish Captain Cain's training before you join a wave."); return }
            if (wave > 0 && BarbAssault.wave(p) < wave) { sendMessage(p, "You haven't reached wave $wave yet. You are on wave ${BarbAssault.wave(p)}."); return }
        }
        val to = Location(door.location.x, door.location.y + if (inside) 1 else 0, 0)
        p.walkingQueue.reset()
        teleport(p, to) // the lobby's tick shows or shuts the room's overlays once the move is made (BALobby.rooms)
    }

    companion object {
        /** The statues' plaques, Fighter, Healer, Runner, Ranger, Queen spawn (written from the OSRS wiki's monster table). */
        val PLAQUES = arrayOf(
            "Penance Fighter. Fights at close quarters. Only the attacker may strike it, and only in the style the collector calls.",
            "Penance Healer. Poisons with its touch and heals the runners. The healer kills it with the poisoned food the defender calls.",
            "Penance Runner. Cannot be fought. It runs for the lure cave; the defender lures it onto a trap with the bait the healer calls.",
            "Penance Ranger. Strikes from afar and hits harder than a fighter. Only the attacker may strike it, in the called style.",
            "Queen spawn. The Penance Queen's guard. Anyone may fight it, in any style.")
        val PRIVATE_LINES = arrayOf(
            "Ready for the Penance, soldier? Talk to the Captain if you need training.",
            "The rewards are with Commander Connad. Earn your honour first!",
            "Pick a wave room and take a scroll from the table to lead a team.",
            "Remember: call to your partner every time the Penance change. Calling is everything down there.")
    }
}
