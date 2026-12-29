package platform.agent

import content.system.groupfinder.GroupFinder.Kind
import core.game.dialogue.DialogueInterpreter
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.net.packet.`in`.Packet
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max

/** A tool the MCP serves: name, description, JSON schema of its arguments, and what it does: [start] answers at once or
 *  with a [Parked] wait (the HTTP layer answers it when it ends, holding no thread meanwhile); [run] waits for it. */
class Tool(val name: String, val description: String, val properties: Map<String, Any>, val required: List<String>, private val body: (Map<String, Any?>) -> Any?) {
    /** The call as every caller makes it (the MCP, a player's AI, lockstep): a parked answer's failure is read as the
     *  call's own, so a character gone mid-wait is said as that too. */
    fun start(args: Map<String, Any?>): Any? = try {
        args["player"]?.let { Driver.toolActed(it.toString()) }
        body(args).let { v ->
            if (v !is Parked) v
            else Parked(v.future.handle { r, e -> if (e == null) r else throw java.util.concurrent.CompletionException(gone(args, unwrap(e))) })
        }
    } catch (e: Exception) { throw gone(args, e) }

    fun run(args: Map<String, Any?>): Any? = start(args).let { if (it is Parked) it.get() else it }

    private fun unwrap(e: Throwable): Exception =
        ((if (e is java.util.concurrent.CompletionException || e is java.util.concurrent.ExecutionException) e.cause ?: e else e) as? Exception) ?: RuntimeException(e)

    /** A call whose character left the world while it ran (logged out, or handed to its player's client) said as that, not as
     *  the NullPointerException its `a.player!!` threw ("NullPointerException: null" read as a crash). */
    private fun gone(args: Map<String, Any?>, e: Exception): Exception {
        val npe = generateSequence<Throwable>(e) { it.cause }.any { it is NullPointerException }
        val name = args["player"]?.toString() ?: return e
        // gone, or on its way out: a client's session closing mid-call left a half-cleared character that still read active
        val left = Agents.get(name)?.player.let { it == null || !it.isActive } || platform.live.Live.key(name) in core.game.world.repository.Repository.disconnectionQueue
        return if (npe && left) ToolError("$name left the world during this call (logged out, or their player's client took over); call login, or copilot_wait as their co-pilot", "gone") else e
    }
}

/** A call refused or failed, said for the agent; [code] is the same for a script to branch on (PlayerMcp's structuredContent). */
class ToolError(message: String, val code: String = "refused") : Exception(message)

/**
 * The agent tools. Names and result fields follow LostCity's where they existed, so the Agents daemon carries over.
 * Every action returns once the game has settled (arrived, idle for two ticks, a dialogue or interface opened, or
 * out of budget) with the same status block: where the player is, hitpoints, why it is busy, what is open, and the
 * messages since the call.
 */
object Tools {
    private fun str(d: String) = mapOf("type" to "string", "description" to d)
    private fun int(d: String) = mapOf("type" to "integer", "description" to d)
    private fun bool(d: String) = mapOf("type" to "boolean", "description" to d)
    private val player = mapOf("player" to str("the player's name"))
    private const val REACH_MAX = 80 // reach's tiles a call: an unreachable one costs two capped searches

    /** The longest one call runs: an MCP client gives up near a minute ("The operation timed out", 71 in one player's AI's
     *  day), and the trip or wait goes on unseen; past this a call answers in_progress and the next resumes. */
    const val CALL_MS = 40_000L

    /** A new character stays in its designer until Accept: a walk would go nowhere, so it says what to press. */
    private fun designing(p: Player) {
        if (p.interfaceManager.opened?.id == 771 && !p.getAttribute("char-design:accepted", false))
            throw ToolError("the character design screen is open: pick a look, then press Accept (press_button interface 771, component 362) to start playing")
    }

    private fun need(args: Map<String, Any?>): Agent {
        val name = args["player"]?.toString() ?: throw ToolError("player is required")
        val a = Agents.get(name) ?: throw ToolError("$name is not online; call login first")
        if (a.player == null) throw ToolError("$name is not online; call login first")
        Fights.refused(a.name)?.let { throw ToolError(it, "stopped") }
        // (a player's own AI may still look while its player has the controls: PlayerMcp's reading tools)
        Copilot.session(a.name)?.takeIf { a.live && it.state == "paused" && !PlayerMcp.looking() }?.let { throw ToolError(if (it.own) "paused by your player; call copilot_wait to wait for them" else "paused: the owner took the controls; call copilot_wait", "paused") }
        return a
    }
    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(10, TimeUnit.SECONDS)
    private fun n(args: Map<String, Any?>, k: String): Int? = (args[k] as? Number)?.toInt() ?: args[k]?.toString()?.toIntOrNull()
    /** The bank window's two sides, a Group Iron Man's: its own bank, or the group's storage (content.system.groupironman.GroupStorage). */
    private val side = mapOf("type" to "string", "enum" to listOf("bank", "group"), "description" to "bank (your own, the default) or group (your Iron Man group's shared storage)")
    private fun groupSide(args: Map<String, Any?>): Boolean = when (args["side"]?.toString()?.trim()?.lowercase()) {
        null, "", "bank" -> false
        "group" -> true
        else -> throw ToolError("side is bank or group", "bad_arguments")
    }

    val all: List<Tool> = listOf(
        Tool("login", "Log a player in (an agent plays it, with no client). The first login with a name creates the account with that password; later logins must match it. Returns the status block once the player is in the world, with `key`: send it on this player's later calls (the key argument or the X-Academy-Agent-Key header), which then act as this player only.",
            mapOf("username" to str("account name"), "password" to str("account password"), "skipTutorial" to bool("a new account starts in Lumbridge with the starter pack instead of Tutorial Island (default true)")), listOf("username", "password")) { args ->
            // a player just logged out stays in the world until the disconnection queue can remove it (not mid-combat
            // or locked); wait for that, up to two minutes, rather than refuse as "already online"
            val key = args["username"].toString().lowercase().replace(' ', '_')
            val deadline = now() + 120_000
            while (game { (Repository.getPlayerByName(key) != null && Agents.get(key) == null && key in Repository.disconnectionQueue) || key in Repository.disconnectionQueue.pendingSaves }) {
                if (now() > deadline) throw ToolError("$key is still logging out after 2 minutes; try again shortly")
                pause(1)
            }
            // a character still in the world from an agent's earlier session (the session ended without a logout) keeps the
            // screen that session left open, and the wait below is for none: rook was refused for 9.5 hours
            // behind a duel's stake screen. A new session starts from a closed screen, as a client's does.
            val was = game { Agents.get(key)?.player?.takeIf { it.isActive } }
            val creds = Agents.credentials(args["username"].toString(), args["password"].toString())
            val a = game { Agents.login(args["username"].toString(), args["password"].toString(), args["skipTutorial"] != false, creds) }
            a.calledAt = System.currentTimeMillis()
            if (was != null) game { if (a.player === was && was.interfaceManager.isOpened) was.interfaceManager.close() }
            val p = waitFor(a, 100) { it.isPlaying && !it.interfaceManager.isOpened && (!a.skipTutorial || Tutorial.done(it)) }
                ?: run {
                    // the agent leaves with its player, or every later login is handed this one and waits again
                    val why = game { a.player.let { when { it == null || !it.isPlaying -> "the player never became active"; it.interfaceManager.isOpened -> "interface ${it.interfaceManager.opened?.id} stayed open"; else -> "the tutorial was not finished" } }.also { Agents.logout(a) } }
                    throw ToolError("the login did not reach the game world within 100 ticks ($why); the player was logged out: log in again")
                }
            // the key this agent's later calls act through: the character comes from it, not from a player argument
            game { status(a, p, 0) } + mapOf(AgentKeys.ARG to AgentKeys.forLogin(a.name, online = was != null))
        },
        Tool("logout", "Log the player out; the game saves it.", player, listOf("player")) { args ->
            val a = need(args)
            if (a.live) throw ToolError("this is the owner's own character in a co-pilot session: end it with copilot_finish")
            game { Agents.logout(a) }; AgentKeys.revoke(a.name); mapOf("result" to "logged out")
        },
        Tool("observe", "Where the player is and what it has: position and place, hitpoints, skills, inventory, equipment, what is open (dialogue, interface), nearby NPCs, objects, ground items and players with their options (nearest first), randomEvent when one is on you (its name, how to finish it, and what the screen would show), and the messages and events after `since` (the event number of your last call; reading consumes nothing). Also the character's own state: prayer (points, active, quick), special, bonuses, spellbook, effects (poison, skull, Wilderness level, boosts), combat (target and its health), slayer and skilling (your tasks), points and unlocks (the masters'), familiar and hintArrow when there is one, dungeon on a Dungeoneering floor (its map as text: each opened room, where its doors lead and what opens them, puzzles, keys held, the party), and instance: true inside a game's own copy of a place. `name` keeps only nearby things with that name and `all` lifts the caps on the nearby lists.",
            player + mapOf("radius" to int("nearby radius, default 12, at most 30"), "since" to int("event number already seen; default: the last 20"),
                "name" to str("optional: only nearby things whose name contains this, uncapped"), "kinds" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "optional: which nearby lists to return (npcs, objects, items, players)"),
                "all" to bool("list everything in the radius, not the nearest few, and objects without options too")), listOf("player")) { args ->
            val a = need(args)
            val radius = (n(args, "radius") ?: 12).coerceIn(1, 30)
            game { observe(a, a.player!!, radius, n(args, "since")?.toLong(), args["name"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }, (args["kinds"] as? List<*>)?.map { it.toString() }, args["all"] == true) }
        },
        Tool("interact", "Click an option on the nearest NPC, object or ground item with this name, then wait until the player is idle or a dialogue or interface opens. `x`,`y` pick one of several with the name (the one nearest that tile); \"Name (id)\" picks a type id. A miss lists what is nearby.",
            player + mapOf("target" to str("name as shown in the game"), "option" to str("the option, e.g. Talk-to, Chop down, Take"), "x" to int("optional tile x"), "y" to int("optional tile y"), "radius" to int("search radius, default 15"), "maxTicks" to int("default 100 (a long walk to the target fits)"), "index" to int("optional: an NPC's index from observe, to pick that one of several alike")),
            listOf("player", "target", "option")) { args ->
            val a = need(args)
            val since = a.log.last
            game { designing(a.player!!); closeTalk(a, a.player!!); click(a, a.player!!, args["target"].toString(), args["option"].toString(), n(args, "x"), n(args, "y"), (n(args, "radius") ?: 15).coerceIn(1, 30), n(args, "index")) }
            settleLater(a, (n(args, "maxTicks") ?: 100).coerceIn(1, 300), since)
        },
        Tool("player_option", "Click an option on a nearby player by name (Attack, Follow, Trade with, Challenge, ...: the options you have where you stand, listed with each player in observe), then wait like interact.",
            player + mapOf("target" to str("the other player's name"), "option" to str("the option, e.g. Attack, Follow, Trade with"), "maxTicks" to int("default 50")),
            listOf("player", "target", "option")) { args ->
            val a = need(args)
            val since = a.log.last
            val target = args["target"].toString().trim(); val option = args["option"].toString().trim()
            game {
                val p = a.player!!
                val other = RegionManager.getLocalPlayers(p.location, 15).firstOrNull { it != p && it.isActive && it.username.replace('_', ' ').equals(target.replace('_', ' '), true) }
                    ?: throw ToolError("no player \"$target\" within 15 tiles; nearby: ${RegionManager.getLocalPlayers(p.location, 15).filter { it != p }.joinToString { it.username }}")
                // the client offers its own player's option set on every other player; the server resolves the index
                val idx = p.interaction.options.indexOfFirst { it != null && it.name.equals(option, true) }
                if (idx < 0) throw ToolError("you have no \"$option\" option on players here; your options: ${options(p.interaction.options).joinToString()}")
                a.send(Packet.PlayerAction(p, idx, other.index))
            }
            settleLater(a, (n(args, "maxTicks") ?: 50).coerceIn(1, 300), since)
        },
        Tool("combat_style", "The wielded weapon's combat styles, each with the bonus it hits with and the skills it trains (Hitpoints always trains too), and which is selected; with style (its number, 1 = first, or its name such as aggressive, defensive, rapid, \"controlled stab\") it selects that one from the weapon tab.",
            player + mapOf("style" to str("optional: number (1 = first) or name")), listOf("player")) { args ->
            val a = need(args)
            val want = args["style"]?.toString()?.trim()?.lowercase()
            if (want != null) game {
                val p = a.player!!
                val wi = p.getExtension<WeaponInterface>(WeaponInterface::class.java) ?: throw ToolError("no weapon tab")
                @Suppress("UNCHECKED_CAST")
                val styles = combatStyles(p)["styles"] as List<Map<String, Any?>>
                val i = want.toIntOrNull()?.minus(1) ?: styles.indexOfFirst { "${it["name"]} ${it["bonus"]}" == want }.takeIf { it >= 0 }
                    ?: styles.indexOfFirst { it["name"] == want }.takeIf { it >= 0 }
                if (i == null || i !in styles.indices) throw ToolError("no style \"$want\"; styles: ${styles.joinToString { "${it["number"]} ${it["name"]} ${it["bonus"]}" }}")
                val button = (1..6).firstOrNull { styleSlot(wi.weaponInterface, it) == i } ?: throw ToolError("style ${i + 1} has no button")
                a.send(Packet.IfAction(p, 155, 0, wi.weaponInterface.interfaceId, button, -1))
            }
            if (want != null) pause(2)
            game { combatStyles(a.player!!) }
        },
        Tool("close_interface", "Close what is open (an interface, or a dialogue that can be closed), as the client's close button does.", player, listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            game {
                val p = a.player!!
                if (p.interfaceManager.opened == null && dialogueBox(p) == null) throw ToolError("nothing is open")
                // the designer closes only by Accept; one left open past the tutorial (skipped behind it) keeps its look
                if (p.interfaceManager.opened?.id == 771 && Tutorial.done(p)) { p.setAttribute("char-design:accepted", true); p.interfaceManager.close(); return@game }
                designing(p)
                // a dialogue alone closes as a client's walk packet closes it (CloseIface leaves the chatbox open); a player
                // held by a cutscene can't walk, and closing its dialogue strands the scene with the player locked
                if (p.interfaceManager.opened == null) {
                    if (p.locks.isMovementLocked) throw ToolError("locked in a cutscene: continue the dialogue (dialogue_continue), or wait for its next line")
                    endTalk(p)
                } else a.send(Packet.CloseIface(p))
            }
            pause(2)
            game { status(a, a.player!!, since) }
        },
        Tool("cast_spell", "Cast a spell from your spellbook by name: with no target (teleports, Bones to Bananas), on an NPC, player, ground item or object nearby (combat spells, Confuse, Telekinetic Grab, a charge orb spell on an obelisk), or on an inventory item (High Level Alchemy, Superheat Item, enchantments). Needs the runes and Magic level, as in the game. Runes in a carried rune pouch count, as in the game (observe's runePouch; use a rune on the pouch to put it in). A miss lists the spellbook's spells.",
            player + mapOf("spell" to str("spell name, e.g. Wind Strike, Varrock Teleport, High Level Alchemy"), "target" to str("optional: an NPC, player, ground item or object nearby, or an inventory item"),
                "x" to int("optional tile x: which of several NPCs of that name"), "y" to int("optional tile y"), "maxTicks" to int("default 30")),
            listOf("player", "spell")) { args ->
            val a = need(args)
            val since = a.log.last
            val spell = args["spell"].toString().trim(); val target = args["target"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            game {
                val p = a.player!!
                val book = p.spellBookManager.spellBook
                val spells = Spells.names(book)
                val button = spells[spell.lowercase()] ?: spells.entries.firstOrNull { it.key.startsWith(spell.lowercase()) }?.value
                    ?: throw ToolError("no spell \"$spell\" in your spellbook; spells: ${spells.keys.joinToString()}")
                if (target == null) return@game a.send(Packet.IfAction(p, 155, 0, book, button, -1))
                // Telekinetic Grab is for the ground alone: one of the same name in the pack is not its target
                val slot = (0 until p.inventory.capacity()).firstOrNull { button != spells["telekinetic grab"] && p.inventory[it]?.name?.equals(target, true) == true }
                if (slot != null) return@game a.send(Packet.ComponentItemAction(p, book, button, p.inventory[slot]!!.id, slot))
                val other = RegionManager.getLocalPlayers(p.location, 15).firstOrNull { it != p && it.isActive && it.username.replace('_', ' ').equals(target.replace('_', ' '), true) }
                if (other != null) return@game a.send(Packet.ComponentPlayerAction(p, other.index, book, button))
                val from = Location.create(n(args, "x") ?: p.location.x, n(args, "y") ?: p.location.y, p.location.z)
                val npc = RegionManager.getLocalNPCs(p.location, 15).filter { it.isActive && it.getShownNPC(p).name.equals(target, true) }.minByOrNull { it.location.getDistance(from) }
                if (npc != null) return@game a.send(Packet.ComponentNpcAction(p, book, button, npc.index))
                // a ground item (Telekinetic Grab)
                val near = nearby(p, 15, optionless = true, capped = false) // an obelisk has no option: a spell is cast on it all the same
                @Suppress("UNCHECKED_CAST")
                val g = (near["items"] as List<Map<String, Any?>>).filter { nameKey(it["name"] as String) == nameKey(target) }.minByOrNull { it["distance"] as Int }
                if (g != null) return@game a.send(Packet.ComponentGroundItemAction(p, book, button, -1, g["id"] as Int, g["x"] as Int, g["y"] as Int))
                // an object (a charge orb spell on an obelisk, or on the magic gate of Legends' Quest)
                @Suppress("UNCHECKED_CAST")
                val o = (near["objects"] as List<Map<String, Any?>>).filter { nameKey(it["name"] as String) == nameKey(target) }.minByOrNull { it["distance"] as Int }
                    ?: throw ToolError("no \"$target\" in your inventory, or player, NPC, ground item or object within 15 tiles" + Names.near(target, around(p, 15) + carried(p)))
                // named by the map's own id, as the client does: an object that changes shows another
                val there = sceneryShown(p, o["x"] as Int, o["y"] as Int, o["id"]) ?: throw ToolError("the $target is gone")
                a.send(Packet.ComponentSceneryAction(p, book, button, there.id, o["x"] as Int, o["y"] as Int))
            }
            settleLater(a, (n(args, "maxTicks") ?: 30).coerceIn(1, 300), since)
        },
        Tool("inventory_option", "Click an option on an inventory item by name (Wield, Wear, Eat, Drink, Drop, Bury, Empty, ...), or \"Remove\", \"Operate\" or one of its own options (observe lists them on the equipment) on an equipped item, then wait until idle or a dialogue or interface opens.",
            player + mapOf("item" to str("item name as shown"), "option" to str("the option, e.g. Wield, Eat, Drop, Remove"), "maxTicks" to int("default 20; 1 is enough to eat or drink on the move")), listOf("player", "item", "option")) { args ->
            val a = need(args)
            val since = a.log.last
            val item = args["item"].toString(); val option = args["option"].toString()
            game {
                val p = a.player!!
                // of several items with the name (a lobster and a stack of lobster banknotes), the one that takes the option
                fun takes(i: Item?) = i != null && i.interaction.options.any { o -> o != null && o.name.equals(option, true) }
                val first = invSlot(p, item)
                val inv = first?.takeIf { takes(p.inventory[it]) }
                    ?: (0 until p.inventory.capacity()).firstOrNull { p.inventory[it]?.name?.equals(p.inventory[first ?: -1]?.name, true) == true && takes(p.inventory[it]) } ?: first
                if (inv != null) {
                    val it = p.inventory[inv]!!
                    val idx = it.interaction.options.indexOfFirst { o -> o != null && o.name.equals(option, true) }
                    if (idx >= 0) return@game a.send(Packet.ItemAction(p, idx, it.id, inv, 149, 0))
                    if (!option.equals("Remove", true) && !option.equals("Operate", true) && wornOp(p, item, option) == null) throw ToolError("$item has no \"$option\" option; its options: ${options(it.interaction.options).joinToString()}" +
                        if (!it.definition.isUnnoted) " (these are banknotes: a bank turns them back into the item)" else "")
                }
                val worn = (0 until p.equipment.capacity()).firstOrNull { p.equipment[it]?.name?.equals(item, true) == true }
                if (worn != null && option.equals("Remove", true)) return@game core.game.global.action.EquipHandler.unequip(p, worn, p.equipment[worn]!!.id)
                // the worn-items tab's Operate, as the client sends it (a ring of the beacon, a cape, a glory)
                if (worn != null && option.equals("Operate", true)) return@game a.send(Packet.IfAction(p, 206, 0, 387, 28, worn, p.equipment[worn]!!.id))
                // a worn item's own options (content.item.ItemOps.WORN: the ring of kinship's Teleport to Daemonheim), as the
                // client's equipment tab sends them; 530's Operate runs none of them
                wornOp(p, item, option)?.let { n -> return@game a.send(Packet.IfAction(p, content.item.ItemOps.opcode(n), 0, 387, 28, worn!! or (n / 8 shl 8), p.equipment[worn]!!.id)) }
                val wornOpt = option.equals("Remove", true) || option.equals("Operate", true)
                throw ToolError("no \"$item\" in your inventory${if (wornOpt) " or equipment" else ""}; inventory: ${p.inventory.toArray().filterNotNull().map { it.name }.distinct().joinToString()}")
            }
            settleLater(a, (n(args, "maxTicks") ?: 20).coerceIn(1, 300), since)
        },
        Tool("use_item", "Use an inventory item on a target: another inventory item, or the nearest NPC, object or ground item with that name (raw fish on a range, tinderbox on logs, ore on a furnace), or a nearby player by name (a cracker). Waits like interact; a make-X menu that opens is answered with dialogue_choose or press_button.",
            player + mapOf("item" to str("inventory item name; \"Name (id)\" picks one of several with the same name"), "target" to str("inventory item, NPC, object or ground item name"), "x" to int("optional tile x: of several with the name, the one nearest this tile"), "y" to int("optional tile y"), "radius" to int("search radius, default 15"), "maxTicks" to int("default 100 (a long walk to the target fits)")),
            listOf("player", "item", "target")) { args ->
            val a = need(args)
            val since = a.log.last
            game { closeTalk(a, a.player!!); useItem(a, a.player!!, args["item"].toString(), args["target"].toString(), (n(args, "radius") ?: 15).coerceIn(1, 30), n(args, "x"), n(args, "y")) }
            settleLater(a, (n(args, "maxTicks") ?: 100).coerceIn(1, 300), since)
        },
        Tool("walk_to", "Walk (or run) to a tile nearby with the game's own pathfinder (up to 25 tiles; farther needs travel_to). The result is idle only when you stand on the tile. When a closed door or gate (or nothing at all) stands between you and the tile, or the tile is not one to stand on, the result is unreachable with the reason (and blockedBy: the thing to open, its tile and option); a walk that ended short of a tile you could reach is stopped_short.",
            player + mapOf("x" to int("tile x"), "y" to int("tile y"), "run" to bool("run this walk (as ctrl-click) even with run off; default: your run toggle decides"), "maxTicks" to int("default 40")), listOf("player", "x", "y")) { args ->
            val a = need(args)
            var tx = n(args, "x")!!; var ty = n(args, "y")!!
            var note: String? = null
            // all of it on one trip to the game thread: a trip is a tick, and a step off a boss's special has two or three
            val since = game {
                val p = a.player!!; val at = p.location
                designing(p)
                // a tile no one can stand on (an anvil's, a booth's, a wall's): the walk is to the nearest one that can be, as
                // travel_to's is (the residents aimed at objects' own tiles 402 times in one day, and walked nowhere)
                nearestWalkable(Location.create(tx, ty, at.z))?.let { near ->
                    note = "$tx,$ty can't be stood on (water, a wall or an object); walked to the nearest tile that can, ${near.x},${near.y}"
                    tx = near.x; ty = near.y
                }
                lockedCheck(p)
                // a floor that drops or hurts a walker off its safe tiles: a click's walk may cross it anywhere, so the walk
                // is left to travel_to, which steps only the safe ones (residents died on the Underground Pass grid)
                platform.agent.nav.Collision.NEVER_WALKED.firstOrNull { it.near(tx, ty, at.z, 0) || it.near(at.x, at.y, at.z, 0) }
                    ?.let { throw ToolError("the ${it.name} has a floor that traps a walker off its safe tiles: travel_to walks only those") }
                a.log.last.also { a.send(Packet.WorldspaceWalk(p, tx, ty, args["run"] == true)) }
            }
            // what stopped a walk is asked of the planner, some ticks more: not of one that stands on its tile or is still on its way
            fun after(r: Map<String, Any?>): Map<String, Any?> = r + (note?.let { mapOf("note" to it) } ?: emptyMap()) +
                (if (r["x"] == tx && r["y"] == ty || "moving" in r["busy"] as List<*>) emptyMap() else unreachable(a, tx, ty) ?: short(a, r, tx, ty) ?: emptyMap())
            val ticks = (n(args, "maxTicks") ?: 40).coerceIn(1, 300)
            if (platform.rl.Lockstep.on) return@Tool after(settle(a, ticks, since))
            // what the walk came to is read with the planner once it settles, which holds a thread for a tick or two
            @Suppress("UNCHECKED_CAST")
            Parked((settleLater(a, ticks, since) as Parked).future.thenApplyAsync({ after(it as Map<String, Any?>) }, Waits.after))
        },
        Tool("run", "Turn running on or off, as clicking the run orb does: it stays as set until you switch it or your run energy reaches 0 (the game turns it off then). walk_to and travel_to follow it. Every result shows running and runEnergy.",
            player + mapOf("on" to bool("true to run, false to walk")), listOf("player", "on")) { args ->
            val a = need(args)
            val on = args["on"] == true
            game {
                val p = a.player!!
                if (p.settings.isRunToggled != on) {
                    if (on && p.settings.runEnergy < 1) throw ToolError("no run energy (0%); rest or drink an energy potion")
                    // the orb is the minimap's run button (750); a headless player has no orb open, so set what it sets
                    if (p.interfaceManager.getComponent(750) != null) a.send(Packet.IfAction(p, 155, 0, 750, 1, -1)) else p.settings.setRunToggled(on)
                }
            }
            pause(1)
            game { status(a, a.player!!, a.log.last) }
        },
        Tool("press_button", "Press an interface button: its interface id and component (child) id, as a client's first option would. For an item in a grid (a shop's stock, the bank, a trade offer) give its slot and item id too; the interface tool lists every button and grid with its options.",
            player + mapOf("interface" to int("interface id"), "component" to int("component id"), "option" to int("option index, default 0"), "slot" to int("slot, default -1"), "item" to int("item id in that slot, default -1"),
                "opcode" to int("rarely needed: the client's raw click code instead of option (81: Remove on the worn-items tab 387:28, 206: its Operate)"),
                "maxTicks" to int("the longest wait for the character to be still again, 1-300 (default 20): 1 in a fight, more for what takes long")), listOf("player", "interface", "component")) { args ->
            val a = need(args)
            val since = a.log.last
            val op = n(args, "option") ?: 0
            val opcodes = intArrayOf(155, 196, 124, 199, 234, 168, 166, 64, 53, 9)
            game {
                val p = a.player!!
                val slot = n(args, "slot") ?: -1
                // an inventory item's option is the client's item click, not a button press: sent as inventory_option sends it
                if (n(args, "interface") == 149 && p.inventory[slot] != null && n(args, "opcode") == null) {
                    val it = p.inventory[slot]!!
                    if (it.interaction[op] == null) throw ToolError("${it.name} has no option $op; its options: ${options(it.interaction.options).joinToString()}")
                    return@game a.send(Packet.ItemAction(p, op, it.id, slot, 149, 0))
                }
                a.send(Packet.IfAction(p, n(args, "opcode") ?: opcodes[op.coerceIn(0, 9)], op, n(args, "interface")!!, n(args, "component")!!, slot, n(args, "item") ?: -1))
            }
            settleLater(a, (n(args, "maxTicks") ?: 20).coerceIn(1, 300), since)
        },
        Tool("solve_puzzle", "Solve the open puzzle whose answer the server knows (Monkey Madness's sliding puzzle on Glough's red panel): clicks its pieces in order, one a tick, as a player would, until it is solved or maxTicks. Open the puzzle first (interact with the panel); observe or quest_helper shows open puzzles under puzzle.",
            player + mapOf("maxTicks" to int("default 400")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val max = n(args, "maxTicks") ?: 400
            val first = game { Puzzles.open(a.player!!) } ?: throw ToolError("no puzzle the server can solve is open")
            var moves = 0
            while (moves < max) {
                val left = game {
                    val p = a.player!!
                    val open = Puzzles.open(p) ?: return@game 0
                    a.send(Packet.IfAction(p, 155, 0, open.iface, open.component, open.clicks.first()))
                    open.clicks.size
                }
                if (left == 0) break
                moves++
                pause(1)
            }
            val left = game { Puzzles.open(a.player!!)?.clicks?.size ?: 0 }
            game { status(a, a.player!!, since) } + mapOf("puzzle" to first.name, "moves" to moves, "left" to left,
                "result" to if (left == 0) "solved" else "in_progress: call solve_puzzle again")
        },
        Tool("make", "Answer a make menu (what to make, how many: fletching, smithing, cooking, crafting and so on) or a making screen (the anvil, the sawmill, the tanner, an obelisk's pouches and scrolls, a house's rooms and furniture), as clicking its buttons does: the product by name or number (1 = first) and an amount (1, 5, 10, any number, or \"all\"). observe lists the menu's products under open.make.",
            player + mapOf("item" to str("product name or number (1 = first); default the first"), "amount" to str("1, 5, 10, a number, or all; default 1"), "maxTicks" to int("default 100")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            game {
                val p = a.player!!
                // the anvil's own screen (300): its products as the screen lists them for the bars it was opened with
                if (p.interfaceManager.opened?.id == 300) return@game smith(p, args["item"]?.toString()?.trim(), args["amount"]?.toString()?.trim()?.lowercase())
                val want = args["item"]?.toString()?.trim()
                fun pick(names: List<String>) = when {
                    want.isNullOrEmpty() -> 0
                    want.toIntOrNull() != null -> want.toInt() - 1
                    else -> names.indexOfFirst { it.equals(want, true) }.takeIf { it >= 0 } ?: names.indexOfFirst { it.contains(want, true) }
                }
                Menus.open(a, p)?.let { rows ->
                    // the first of a list is no choice: these screens spend coins, charms and planks
                    val row = rows.getOrNull(if (want.isNullOrEmpty()) -1 else pick(rows.map { it.name })) ?: throw ToolError("name what to make; this screen makes: ${Menus.shown(a, p)!!.joinToString("; ")}")
                    val n = args["amount"]?.toString()?.trim()?.lowercase()
                    return@game row.press(if (n == "all") null else if (n.isNullOrEmpty()) 1 else n.toIntOrNull()?.coerceAtLeast(1) ?: throw ToolError("amount: 1, 5, 10, a number or all"))
                }
                // the Make-X menu (content.skill.MakeX): smelting, cooking, fletching, crafting and the rest
                val m = makeMenu(p) ?: throw ToolError("no make menu is open" + (p.interfaceManager.opened?.let { "; ${RewardWindows.view(p, it.id)?.get("name") ?: "another window"} is, and makes nothing: close it first" } ?: ": use the item on its tool, fire or bench first"))
                val names = m.items.map { it.name }
                val index = pick(names)
                if (index !in names.indices) throw ToolError("no product \"$want\"; this menu makes: ${names.joinToString()}")
                val n = args["amount"]?.toString()?.trim()?.lowercase().let { if (it == null || it == "") 1 else if (it == "all") m.all(index) else it.toIntOrNull() ?: throw ToolError("amount: 1, 5, 10, a number or all") }
                content.skill.MakeX.make(p, index, n)
            }
            settleLater(a, (n(args, "maxTicks") ?: 100).coerceIn(1, 300), since)
        },
        Tool("input", "Answer the open input box (\"Enter amount:\", a bet, a riddle's answer): observe shows it as open.input.",
            player + mapOf("value" to str("what to type: a number (10, 5k) or text")), listOf("player", "value")) { args ->
            val a = need(args)
            val since = a.log.last
            game {
                val p = a.player!!
                if (p.getAttribute<Any?>("runscript", null) == null) throw ToolError("no input box is open")
                a.send(Packet.InputPromptResponse(p, args["value"].toString().trim()))
            }
            settleLater(a, 10, since)
        },
        Tool("familiar_special", "Use your summoned familiar's special move, as the summoning orb's Cast does: on an NPC by name (Wolf Whistle's Howl, a combat familiar's attack), or with no target for one that needs none.",
            player + mapOf("target" to str("NPC name, for a special cast on a target; omit for one that needs none"), "maxTicks" to int("default 30")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val target = args["target"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            game {
                val p = a.player!!
                if (!p.familiarManager.hasFamiliar()) throw ToolError("you have no familiar summoned")
                // interface 662 is the summoning tab; any button but call (51), dismiss (53) and take items (67) is Cast
                if (target == null) return@game a.send(Packet.IfAction(p, 155, 0, 662, SPECIAL_BUTTON, -1))
                val npc = RegionManager.getLocalNPCs(p.location, 15).filter { it.isActive && it.getShownNPC(p).name.equals(target, true) }.minByOrNull { it.location.getDistance(p.location) }
                    ?: throw ToolError("no NPC \"$target\" within 15 tiles" + Names.near(target, around(p, 15)))
                a.send(Packet.ComponentNpcAction(p, 662, SPECIAL_BUTTON, npc.index))
            }
            settleLater(a, (n(args, "maxTicks") ?: 30).coerceIn(1, 300), since)
        },
        Tool("dialogue_continue", "Click to continue the open dialogue. With times, keep clicking continue, one click a game tick as a person clicking as fast as they can, until a question (answer it with dialogue_choose), a hint (do what it says), the dialogue closes, or times clicks; `read` lists every line passed.",
            player + mapOf("times" to int("default 1: how many lines to click through, at most a person's pace (one a tick)")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val times = (n(args, "times") ?: 1).coerceIn(1, (CALL_MS / tickMs()).toInt())
            if (times == 1) {
                game {
                    val p = a.player!!
                    val chat = dialogueBox(p) ?: throw ToolError("no dialogue is open")
                    if (chat.id in OPTION_MENUS || chat.id in PICTURE_MENUS) throw ToolError("this dialogue asks a question: use dialogue_choose")
                    if (chat.id in DialogueInterpreter.HINT_BOXES) throw ToolError(HINT)
                    a.send(Packet.ContinueOption(p, chat.id, -1, -1, 132))
                }
                return@Tool settleLater(a, 10, since)
            }
            // a person holding the continue: one click a tick, and never a second on a line that has not turned yet
            val read = mutableListOf<String>()
            var stopped = "times"; var clicks = 0; var last: String? = null; var waited = 0
            while (clicks < times) {
                val (line, why) = game<Pair<String?, String?>> {
                    val p = a.player ?: return@game null to "offline"
                    val chat = dialogueBox(p) ?: return@game null to "closed"
                    if (chat.id in OPTION_MENUS || chat.id in PICTURE_MENUS) return@game null to "question"
                    if (chat.id in DialogueInterpreter.HINT_BOXES) return@game null to "hint"
                    val text = a.session.texts[chat.id].orEmpty().toSortedMap().values.map { it.replace(TAG, "").trim() }.filter { it.isNotEmpty() }.joinToString(" ")
                    if (text == last && waited < 3) return@game null to null // the line has not turned yet: wait a tick
                    a.send(Packet.ContinueOption(p, chat.id, -1, -1, 132))
                    text to null
                }
                if (why != null) { stopped = why; break }
                if (line != null) { if (line.isNotEmpty()) read += line; last = line; clicks++; waited = 0 } else waited++
                pause(1)
            }
            if (clicks == 0 && stopped == "closed") throw ToolError("no dialogue is open")
            if (clicks == 0 && stopped == "hint") throw ToolError(HINT)
            if (clicks == 0 && stopped == "question") throw ToolError("this dialogue asks a question: use dialogue_choose")
            val r = settleLater(a, 2, since).let { if (it is Parked) it.get() else it }
            @Suppress("UNCHECKED_CAST")
            (r as? Map<String, Any?>)?.plus(mapOf("read" to read, "stopped" to stopped)) ?: r
        },
        Tool("dialogue_choose", "Pick an option in the open dialogue, by number (1 = first) or by its text.",
            player + mapOf("option" to str("option number (1 = first) or its text")), listOf("player", "option")) { args ->
            val a = need(args)
            val since = a.log.last
            game {
                val p = a.player!!
                val chat = dialogueBox(p) ?: throw ToolError("no dialogue is open")
                val pics = pictures(a, chat.id)
                if (chat.id !in OPTION_MENUS && pics == null) throw ToolError(if (makeMenu(p) != null) "this is a make menu: answer it with make {item, amount}" else "this dialogue has no options: use dialogue_continue")
                val count = pics?.size ?: ((chat.id - 224) / 2)
                val opts = pics ?: (2 until 2 + count).map { a.session.texts[chat.id]?.get(it)?.replace(TAG, "")?.trim() ?: "" }
                val want = args["option"].toString().trim()
                // an option whose whole text is what was asked for wins over reading it as a place (Dron's "38" / "36")
                val i = opts.indexOfFirst { it.equals(want, true) }.takeIf { it >= 0 } ?: want.toIntOrNull()?.minus(1)
                    ?: opts.indexOfFirst { it.lowercase().startsWith(want.lowercase()) }
                if (i == null || i !in 0 until count) throw ToolError("no option \"$want\"; options: ${opts.joinToString(" / ")}")
                val button = PICTURE_MENUS[chat.id]?.second?.get(i) ?: (i + 2)
                a.send(Packet.ContinueOption(p, chat.id, button, -1, 132))
            }
            settleLater(a, 10, since)
        },
        Tool("wait_event", "Wait for something to happen: any event of `kinds` after event number `since` (your last seen; default now), or an `until` condition, checked each tick, or `maxTicks`. Kinds: chat, pm, under_attack, died, level_up, inventory_full, idle, arrived, dialogue, logout, message, kill, trade_request, duel_request, request, shout (what an NPC calls out over its head, such as a boss's warning: npc, id, index, x, y, text), danger (a boss's attack on its way, in the Theatre of Blood: npc, what, in how many ticks, the tiles it lands on or its target), interface (a main interface opened or closed), and xp and damage_dealt (listed only when named here). until: {item, count} (carrying at least count), {inventory_full: true}, {skill, level}, {hitpoints_at_most}, {idle: true}, {x, y, radius}, {interface: id} (that interface is open; 0: none is), {quest, stage} (at least that stage), {varbit, value}. Returns reason event|condition|timeout with the status block.",
            player + mapOf("kinds" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "event kinds to wake on"),
                "since" to int("event number already seen"), "maxTicks" to int("default 100; one call waits at most about 40 seconds"),
                "until" to mapOf("type" to "object", "description" to "a condition checked each tick")), listOf("player")) { args ->
            val a = need(args)
            @Suppress("UNCHECKED_CAST")
            val kinds = (args["kinds"] as? List<Any?>)?.map { it.toString() }?.toSet()
            @Suppress("UNCHECKED_CAST")
            val until = args["until"] as? Map<String, Any?>
            val since = n(args, "since")?.toLong() ?: a.log.last
            // one call stays inside a client's HTTP timeout (the daemon's is 180 s): at most 150 s of ticks
            val maxTicks = (n(args, "maxTicks") ?: 100).coerceIn(1, 3000).coerceAtMost((CALL_MS / tickMs()).toInt())
            // by the clock: a pass with `until` also waits for the game thread, so counting passes ran up to twice as long
            val deadline = now() + maxTicks * tickMs()
            /** Why the wait ends now, or null; with [out], "timeout" at the latest. */
            fun why(out: Boolean, holds: () -> Boolean): String? = when {
                kinds != null && a.log.since(since, kinds).isNotEmpty() -> "event"
                until != null && holds() -> "condition"
                a.player == null -> "event"
                pausedNow(a) -> "paused"
                out -> "timeout"
                else -> null
            }
            /** The answer for [reason] (on the game thread). */
            fun answer(reason: String): Map<String, Any?> = if (a.player == null) mapOf("result" to "logout", "reason" to reason, "events" to a.log.since(since).map { mapOf("seq" to it.seq, "kind" to it.kind) + it.data })
                else status(a, a.player!!, since, kinds) + mapOf("reason" to reason)
            if (!platform.rl.Lockstep.on) return@Tool Waits.park(deadline) { out -> why(out) { a.player?.let { holds(it, until!!) } == true }?.let { answer(it) } }
            var reason: String? = null
            while (reason == null) { reason = why(now() >= deadline) { game { a.player?.let { holds(it, until!!) } } == true }; if (reason == null) pause(1) }
            val ended = reason!!
            game { answer(ended) }
        },
        Tool("travel_to", "Travel to a tile like a player, however far: plans over the whole map with doors, gates, ladders, stairs, ships, gliders, spirit trees and agility shortcuts (with their requirements: skills, quests, coins, items), and a first teleport where you have one (the Construction cape's six house towns; your house's, once you can get home by the cape's Home, a house tablet or Teleport to House with its runes, and House Options set to teleport inside with doors open or off: the jewellery box, the mounted glory, the portal chamber's portals and the portal nexus), then walks it with normal clicks. Returns when it arrives (arrived), when no route exists (no_route, naming what blocks every route), when a crossing needs an answer (blocked: answer the dialogue, then call again), when hits take you below half and again below a quarter of hitpoints (in_danger: you are still on your way; call again, fight, eat or turn back), when a quest door or gate starts a dialogue or a fight of its own (interrupted: deal with it, then call again), or when the tick budget runs out (in_progress: you are on the planned route, `ahead` lists its legs still to go; call again to continue; one call walks at most about 40 seconds). A crossing that fails is avoided for a while and the trip goes around it.",
            player + mapOf("x" to int("tile x"), "y" to int("tile y"), "z" to int("floor, default 0"), "exact" to bool("require the exact tile, not one next to it"), "run" to bool("run this whole trip (as ctrl-click) even with run off; default: your run toggle decides"), "budgetTicks" to int("default 200, at most 2000")),
            listOf("player", "x", "y")) { args ->
            val a = need(args)
            game { designing(a.player!!) }
            val since = a.log.last
            var goal = Location.create(n(args, "x")!!, n(args, "y")!!, n(args, "z") ?: 0)
            // one call stays well inside a client's HTTP timeout (the daemon's is 180 s): at most 150 s of ticks, then in_progress
            val budget = (n(args, "budgetTicks") ?: 200).coerceIn(1, 2000).coerceAtMost((CALL_MS / tickMs()).toInt())
            val exact = args["exact"] == true
            game { lockedCheck(a.player!!) }
            fun go(reach: Int = if (exact) 0 else 1): platform.agent.nav.TravelResult {
                val trip = game { platform.agent.nav.Nav.travel(a.player!!, goal, budget, reach, args["run"] == true) }
                // a world whose ticks run slower than their nominal length takes longer than budget x tick: the trip goes
                // on, and the next call replaces it from wherever the player stands
                if (platform.rl.Lockstep.on) while (!trip.isDone) pause(1) // the trip ends on a tick: this step's, or a later one's
                return try { trip.get(budget * tickMs() + 5_000, TimeUnit.MILLISECONDS) } catch (e: java.util.concurrent.TimeoutException) {
                    game { val p = a.player!!; platform.agent.nav.TravelResult("in_progress", "the world is running slower than its tick; still on the way to ${goal.x},${goal.y}: call travel_to again", emptyList(), 0, 0, p.location, budget, p.skills.lifepoints, p.skills.maximumLifepoints) }
                }
            }
            // inside an instance (a copy of a region) the planner plans on the region's own map and the trip walks the copy
            // (Nav.copyShift); where that finds no way (a cutscene's or minigame's copy that differs from its region), walk
            // there with the game's own pathfinder, as walk_to does
            val inCopy = game { a.player!!.location.region is core.game.world.map.build.DynamicRegion }
            val planned = if (inCopy && platform.agent.nav.Nav.planner != null) go() else null
            if (inCopy && (planned == null || planned.result in setOf("no_route", "stuck"))) {
                // a trip that need not end on the tile, already beside it, stays: walking onto a follower's tile (Zanik in
                // the Dorgeshuun store room) moved her off it and the next call sent the player back, round and round
                val beside = !exact && game { a.player!!.location.let { it.z == goal.z && it != goal && it.withinDistance(goal, 1) } }
                if (!beside) game { a.send(Packet.WorldspaceWalk(a.player!!, goal.x, goal.y, args["run"] == true)) }
                val r = settle(a, budget.coerceAtMost(100), since)
                // there (on the tile, or beside it when that will do): arrived, as outside a copy. It came back "idle", and a
                // runner went on calling for a trip it had already made (eight calls a step in the store rooms)
                val there = game { a.player!!.location.let { it == goal || (!exact && it.z == goal.z && it.withinDistance(goal, 1)) } }
                return@Tool r + (if (there && r["result"] == "idle") mapOf("result" to "arrived") else emptyMap()) +
                    mapOf("note" to "in an instance (a copy of a region): walked with the game's pathfinder; doors and crossings here are interact's")
            }
            /** The answer for trip [r] (on the game thread). */
            fun answer(r: platform.agent.nav.TravelResult, note: String?): Map<String, Any?> =
                status(a, a.player ?: throw ToolError("${a.name} went offline"), since) + (note?.let { mapOf("note" to it) } ?: emptyMap()) + mapOf(
                "result" to r.result, "reason" to r.reason, "legs" to r.legs.map { mapOf("leg" to it.leg, "result" to it.result, "reason" to it.reason) },
                "walkedTiles" to r.walkedTiles, "hitsTaken" to r.hitsTaken, "ticks" to r.ticks) +
                (if (r.result == "in_progress" && r.ahead.isNotEmpty()) mapOf("ahead" to r.ahead) else emptyMap())
            /** After a first trip: no route to a tile one can't stand on, or to one behind a counter, tries the tile beside it. */
            fun rest(first: platform.agent.nav.TravelResult): Map<String, Any?> {
                var r = first
                var note: String? = null
                // a tile no one can stand on (water, a wall, inside an object): go to the nearest one that can be stood on
                if (r.result == "no_route" && !exact) nearestWalkable(goal)?.let { near ->
                    note = "${goal.x},${goal.y} can't be stood on (water, a wall or an object); went for the nearest tile that can, ${near.x},${near.y}"
                    goal = near
                    r = go()
                }
                // someone behind a counter (a barman's strip of floor that nothing leads onto): stand across the counter from them
                if (r.result == "no_route" && !exact) platform.agent.nav.Nav.planner?.acrossCounter(goal.x, goal.y, goal.z)?.let { k ->
                    val near = platform.agent.nav.keyLoc(k)
                    note = "${goal.x},${goal.y} is behind a counter or wall with no way in; went to the tile across from it, ${near.x},${near.y}"
                    goal = near
                    r = go(0)
                }
                return game { answer(r, note) }
            }
            if (planned != null || platform.rl.Lockstep.on) return@Tool rest(planned ?: go())
            // the trip is waited for parked (Waits): no thread is held while it walks; the rare second try holds one
            val trip = game { platform.agent.nav.Nav.travel(a.player!!, goal, budget, if (exact) 0 else 1, args["run"] == true) }
            Parked(trip.orTimeout(budget * tickMs() + 5_000, TimeUnit.MILLISECONDS).handle { r, e -> r to e }.thenCompose { (r, e) ->
                when {
                    e != null && (e.cause ?: e) is java.util.concurrent.TimeoutException -> Waits.game { val p = a.player ?: throw ToolError("${a.name} went offline")
                        answer(platform.agent.nav.TravelResult("in_progress", "the world is running slower than its tick; still on the way to ${goal.x},${goal.y}: call travel_to again", emptyList(), 0, 0, p.location, budget, p.skills.lifepoints, p.skills.maximumLifepoints), null) }
                    e != null -> CompletableFuture<Any?>().apply { completeExceptionally(e.cause ?: e) }
                    r.result == "no_route" && !exact -> CompletableFuture.supplyAsync({ rest(r) as Any? }, Waits.after)
                    else -> Waits.game { answer(r, null) }
                }
            })
        },
        Tool("find", "Where is the nearest ...? Searches the whole world by name (a word of it is enough) for objects, NPCs and item spawns, and lists the places nearest you first: the nearest 12 by planned walk when close enough to plan (`walk`: tiles on foot, doors and ladders included; -1: no route exists), the others by straight line (`distance`: travel_to plans the whole way). Use the name as it appears in the game.",
            player + mapOf("name" to str("name or part of it"), "kind" to str("object, npc or item (optional)"), "option" to str("only those with this option, e.g. Infuse-pouch (optional)"), "limit" to int("default 8")), listOf("player", "name")) { args ->
            val a = need(args)
            val here = game { a.player!!.location }
            val option = args["option"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            val want = when (args["kind"]?.toString()?.lowercase()) { "object", "scenery", "loc" -> "loc"; "npc", "monster" -> "npc"; "item" -> "item"; else -> null }
            val pages = Knowledge.rank(args["name"].toString(), want).filter { it.kind in setOf("loc", "npc", "item") && it.where.isNotEmpty() && (option == null || Knowledge.options(it).any { o -> o.equals(option, true) }) }.take(6)
            // a name nothing has is met by whatever shares a word of it: the nearest real ones beside those, or alone
            val asked = Knowledge.tokens(args["name"].toString())
            val near = if (option != null || pages.any { Knowledge.tokens(it.name).containsAll(asked) }) "" else
                Names.near(args["name"].toString(), Knowledge.load().filter { it.where.isNotEmpty() && it.kind in setOf("loc", "npc", "item") && (want == null || it.kind == want) }.map { it.name })
            if (pages.isEmpty()) throw ToolError("nothing named \"${args["name"]}\"${option?.let { " with the option \"$it\"" } ?: ""} has a known place$near")
            data class Hit(val name: String, val kind: String, val slug: String, val x: Int, val y: Int, val z: Int, val near: String?, val straight: Int, val options: List<String>)
            val under = { y: Int -> if (y >= 6400) y - 6400 else y }
            val hits = pages.flatMap { p -> p.where.map { w ->
                val x = (w["x"] as Number).toInt(); val y = (w["y"] as Number).toInt(); val z = (w["z"] as Number).toInt()
                Hit(p.title, mapOf("loc" to "object").getOrDefault(p.kind, p.kind), p.slug, x, y, z, w["near"]?.toString(),
                    max(abs(x - here.x), abs(under(y) - under(here.y))) + 10 * abs(z - here.z) + (if ((y >= 6400) != (here.y >= 6400)) 30 else 0), if (p.kind == "item") emptyList() else Knowledge.options(p))
            } }.sortedBy { it.straight }
            val nearest = hits.take(12)
            val walks = try { game { platform.agent.nav.Nav.walkCosts(here, nearest.map { Location.create(it.x, it.y, it.z) }, a.player) }.get(20, TimeUnit.SECONDS) } catch (e: Exception) { null }
            val notSearched = platform.agent.nav.Planner.NOT_SEARCHED
            val limit = (n(args, "limit") ?: 8).coerceIn(1, 40)
            val ranked = nearest.mapIndexed { i, h -> h to walks?.getOrNull(i)?.takeIf { it != notSearched } }.sortedWith(compareBy({ it.second == -1 }, { it.second ?: it.first.straight })) +
                hits.drop(12).map { it to null }
            mapOf("from" to mapOf("x" to here.x, "y" to here.y, "z" to here.z), "nearest" to ranked.take(limit).map { (h, w) ->
                mapOf("name" to h.name, "type" to h.kind, "slug" to h.slug, "x" to h.x, "y" to h.y, "z" to h.z, "near" to h.near) + (if (h.options.isEmpty()) emptyMap() else mapOf("options" to h.options)) +
                    (if (w != null) mapOf("walk" to w, "reachable" to (w >= 0)) else mapOf("distance" to h.straight))
            }) + (if (near.isEmpty()) emptyMap() else mapOf("note" to "nothing has the name \"${args["name"]}\"$near"))
        },
        // the account planner's question (research/agents/agent/planner): which training sites, quest starts and the way
        // back can this character get to as it is, with the travel planner's own requirements (doors' levels, quests,
        // keys, fares), not a straight line
        Tool("reach", "Harness: whether the player could travel to each tile as it is now (travel_to's planner, its requirements and teleports counted): each tile's cost when it can, else what blocks it (needs) and why. `from` plans from another tile than where the player stands (the way back from somewhere).",
            player + mapOf("tiles" to mapOf("type" to "array", "items" to mapOf("type" to "object"), "description" to "up to $REACH_MAX tiles, each {x, y, z}"),
                "from" to mapOf("type" to "object", "description" to "optional {x, y, z}: plan from here instead of the player's tile")), listOf("player", "tiles")) { args ->
            val a = need(args)
            fun loc(m: Any?): Location? = (m as? Map<*, *>)?.let { t -> Location.create((t["x"] as? Number)?.toInt() ?: return null, (t["y"] as? Number)?.toInt() ?: return null, (t["z"] as? Number)?.toInt() ?: 0) }
            val tiles = (args["tiles"] as? List<*>).orEmpty().mapNotNull(::loc).take(REACH_MAX)
            val from = loc(args["from"]) ?: game { a.player!!.location }
            val plans = game { tiles.map { platform.agent.nav.Nav.plan(from, it, 1, a.player) } }
            mapOf("from" to mapOf("x" to from.x, "y" to from.y, "z" to from.z), "tiles" to tiles.zip(plans).map { (t, f) ->
                val p = try { f.get(30, TimeUnit.SECONDS) } catch (e: Exception) { null }
                mapOf("x" to t.x, "y" to t.y, "z" to t.z) + when {
                    p == null -> mapOf("reachable" to null, "reason" to "the planner did not answer in time, or was busy with other players' routes")
                    p.found -> mapOf("reachable" to true, "cost" to p.cost)
                    else -> mapOf("reachable" to false, "needs" to p.blockers, "reason" to p.reason)
                }
            })
        },
        Tool("bank", "Show what is in the bank, its potion storage (potions held as doses outside the bank's slots, with the vials), the rune pouch's runes, your inventory and, for a Group Iron Man, the group's shared storage, from anywhere; bank_preset lists the presets. Near a booth or banker (within 3 tiles) it also opens the bank (open: true), which deposits and withdrawals need.", player, listOf("player")) { args ->
            val a = need(args)
            val opening = game { try { Economy.openBankNear(a, a.player!!) } catch (e: ToolError) { null } }
            if (opening != null) waitFor(a, 40) { it.bank.isOpen } ?: throw ToolError("the bank did not open")
            game { Economy.bankView(a.player!!) }
        },
        Tool("bank_deposit", "Deposit into the bank (opened from a booth or banker within 3 tiles when it is not open): an item by name with amount (default all of it), \"all\" for the whole inventory, or \"all but X, Y\" to keep some (a miner keeps its pickaxe). potion_storage puts potions and empty vials into the bank's potion storage instead. side group puts them into your Iron Man group's shared storage (tradeable items only), which every member takes from at any bank.",
            player + mapOf("item" to str("item name, \"all\" or \"all but X, Y\""), "amount" to int("how many (default all of that item)"), "potion_storage" to bool("into the potion storage (potions and vials only), default false"), "side" to side), listOf("player", "item")) { args ->
            val a = need(args)
            val group = groupSide(args)
            if (group && args["potion_storage"] == true) throw ToolError("the potion storage is your own bank's: side bank", "bad_arguments")
            if (game { Economy.openBankNear(a, a.player!!) } != null) waitFor(a, 40) { it.bank.isOpen } ?: throw ToolError("the bank did not open")
            val done = game { Economy.side(a.player!!, group); Economy.deposit(a.player!!, args["item"].toString(), n(args, "amount"), args["potion_storage"] == true, group) }
            game { status(a, a.player!!, a.log.last) } + mapOf("deposited" to done, "freeSlots" to game { a.player!!.inventory.freeSlots() })
        },
        Tool("bank_withdraw", "Withdraw from the bank (opened from a booth or banker within 3 tiles when it is not open), or from its potion storage when the bank's slots hold none: a potion by name (\"Prayer potion\" at the dose the storage gives, \"Prayer potion(2)\" for that dose) or \"Vial\". noted takes banknotes (a stack in one slot, for selling). side group takes from your Iron Man group's shared storage.",
            player + mapOf("item" to str("item name"), "amount" to int("how many, default 1"), "noted" to bool("as banknotes, default false"), "side" to side), listOf("player", "item")) { args ->
            val a = need(args)
            val group = groupSide(args)
            if (game { Economy.openBankNear(a, a.player!!) } != null) waitFor(a, 40) { it.bank.isOpen } ?: throw ToolError("the bank did not open")
            game { Economy.side(a.player!!, group); Economy.withdraw(a.player!!, args["item"].toString(), n(args, "amount") ?: 1, args["noted"] == true, group) }
            game { status(a, a.player!!, a.log.last) + mapOf("inventory" to a.player!!.inventory.toArray().filterNotNull().map { mapOf("name" to it.name, "count" to it.amount) + (if (it.definition.isUnnoted) emptyMap() else mapOf("noted" to true)) }) }
        },
        Tool("bank_preset", "The bank's presets (up to 6 loadouts: what is worn, the inventory's 28 slots, a beast of burden's items and the rune pouch's runes). list (the default) shows them; save stores what you wear and carry now (preset: a slot 1-6 or a name; a new name takes the first free slot); load, as the bank's Load does, deposits what the preset does not hold and withdraws and wears what it does, from the open bank (opened from a booth or banker within 3 tiles), and says what was missing; rename and delete.",
            player + mapOf("action" to mapOf("type" to "string", "enum" to listOf("list", "save", "load", "rename", "delete"), "description" to "default list"),
                "preset" to str("a preset's slot 1-6 or its name"), "name" to str("save: the preset's name; rename: its new name")), listOf("player")) { args ->
            val a = need(args)
            val which = args["preset"]?.toString()
            when (val action = args["action"]?.toString() ?: "list") {
                "list" -> mapOf("presets" to game { Economy.presets(a.player!!) })
                "save" -> mapOf("saved" to game { Economy.presetSave(a.player!!, which, args["name"]?.toString()) })
                "load" -> {
                    if (game { Economy.openBankNear(a, a.player!!) } != null) waitFor(a, 40) { it.bank.isOpen } ?: throw ToolError("the bank did not open")
                    val said = game { Economy.presetLoad(a.player!!, which) }
                    game { status(a, a.player!!, a.log.last) } + mapOf("loaded" to said, "inventory" to game { Character.slots(a.player!!.inventory) }, "equipment" to game { Character.slots(a.player!!.equipment, named = true) })
                }
                "rename" -> mapOf("renamed" to game { Economy.presetRename(a.player!!, which, args["name"]?.toString() ?: throw ToolError("give name: the new name", "bad_arguments")) })
                "delete" -> mapOf("deleted" to game { Economy.presetDelete(a.player!!, which) })
                else -> throw ToolError("action is list, save, load, rename or delete", "bad_arguments")
            }
        },
        Tool("shop", "With a shop open (Trade with the shopkeeper): its stock with prices and what it pays for what you carry. A shop with tabs (the Daemonheim Smuggler's) shows the open tab's stock and names the others.",
            player + mapOf("tab" to str("a tab of the shop to turn to first")), listOf("player")) { args ->
            val a = need(args); game { Economy.shopView(a.player!!, args["tab"]?.toString()) }
        },
        Tool("shop_buy", "Buy from the open shop. Coins must be in the inventory.", player + mapOf("item" to str("item name; \"Name (id)\" picks one of several with the same name"), "amount" to int("how many, default 1")), listOf("player", "item")) { args ->
            val a = need(args)
            val r = game { Economy.shopBuy(a.player!!, args["item"].toString(), n(args, "amount") ?: 1) }
            game { status(a, a.player!!, a.log.last) } + mapOf("transaction" to r)
        },
        Tool("shop_sell", "Sell to the open shop.", player + mapOf("item" to str("item name"), "amount" to int("how many, default 1")), listOf("player", "item")) { args ->
            val a = need(args)
            val r = game { Economy.shopSell(a.player!!, args["item"].toString(), n(args, "amount") ?: 1) }
            game { status(a, a.player!!, a.log.last) } + mapOf("transaction" to r)
        },
        Tool("ge_offer", "Grand Exchange: place a buy or sell offer in a free slot (6 per player). Stand by a Grand Exchange clerk or booth (Varrock). Buying takes quantity x price coins from the inventory; selling takes the items (noted or not). Offers match other players' and the bots' offers; collect what traded with ge_collect. A buy fills up to the item's buy limit every 4 hours (buyLimit: left, resetsInMinutes); the rest waits for the reset.",
            player + mapOf("side" to str("buy or sell"), "item" to str("item name"), "quantity" to int("how many"), "price" to int("coins per item")), listOf("player", "side", "item", "quantity", "price")) { args ->
            val a = need(args)
            game { Economy.offer(a.player!!, args["side"].toString(), args["item"].toString(), n(args, "quantity")!!, n(args, "price")!!) } + game { status(a, a.player!!, a.log.last) }
        },
        Tool("duel_standings", "The Duel Arena's standings: the RL champions in the lobby (who, their kit and label such as \"Tribrid · 1505\", the tile each stands on in the row across the tournament lobby under the arena, weakest first, what they play, their rating, the styles allowed, how to challenge them), the best-rated fighters of each kind of duel, and your own rating and rank. Every finished duel counts; beat a fighter rated above you to rise.", player, listOf("player")) { args ->
            val a = need(args); game { platform.live.Leaders.standings(a.player) }
        },
        Tool("ge_status", "Grand Exchange: your offer slots (side, item, quantity, price, how many traded, coins, state, a buy's buyLimit) and what waits to be collected. Works anywhere.", player, listOf("player")) { args ->
            val a = need(args); mapOf("slots" to game { Economy.status(a.player!!) }) + game { Economy.draft(a.player!!) }
        },
        Tool("ge_abort", "Grand Exchange: abort the offer in a slot; what is left waits to be collected.", player + mapOf("slot" to int("slot 0-7")), listOf("player", "slot")) { args ->
            val a = need(args); game { Economy.abort(a.player!!, n(args, "slot")!!) }; mapOf("slots" to game { Economy.status(a.player!!) })
        },
        Tool("ge_collect", "Grand Exchange: collect what a slot (or every slot) holds into the inventory (as notes when the items do not fit). Stand by a clerk or booth.", player + mapOf("slot" to int("one slot; omit for all")), listOf("player")) { args ->
            val a = need(args); mapOf("collected" to game { Economy.collect(a.player!!, n(args, "slot")) }, "slots" to game { Economy.status(a.player!!) })
        },
        Tool("ge_book", "Grand Exchange, public: an item's guide price and the open offers on each side. Works anywhere.", mapOf("item" to str("item name")), listOf("item")) { args ->
            Economy.book(args["item"].toString())
        },
        Tool("price", "Grand Exchange, public: this world's prices for an item, the numbers /api/prices serves. \"Name (id)\" or an id gives that item; a name gives exact matches first, then names starting with it (at most 20). Each: guide (the guide price), botBuy and botSell (what the bots pay and the least they sell one for, null where they don't trade it), highAlch and lowAlch (under this world's payout cap), ask and bid (the best open player sell and buy offers, null when none), offers (in words, which offers fill at once), batch (priced per unit of a batch) and tradeable. Without item, a query over every tradeable item: q (part of the name), category (all of them; see price_categories), sort (guide, botBuy, botSell, highAlch, alchProfit = highAlch less a nature rune and the item at the bots' sell price or else the guide, margin = botBuy - botSell; default guide), order (desc or asc), min and max on the sort field, limit (default 50, at most 500); gives {total, items} with each item's name, id, guide, botBuy, botSell and the sort field. Works anywhere.",
            mapOf("item" to str("item name, or \"Name (id)\""), "q" to str("part of the name"), "category" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "categories, all of which an item is in"),
                "sort" to mapOf("type" to "string", "enum" to platform.market.Prices.SORTS), "order" to mapOf("type" to "string", "enum" to listOf("desc", "asc")),
                "limit" to int("at most this many (default 50, max 500)"), "min" to int("least value of the sort field"), "max" to int("most value of the sort field")), emptyList()) { args ->
            if (args["item"] != null) return@Tool platform.market.Prices.lookup(args["item"].toString()).also { if ((it["items"] as List<*>).isEmpty()) throw Economy.noItem(args["item"].toString()) }
                .let { it + ("items" to (it["items"] as List<*>).map { row -> @Suppress("UNCHECKED_CAST") (row as Map<String, Any?>).let { r -> r + ("offers" to Economy.fills(r)) } }) }
            if (listOf("q", "category", "sort", "order", "limit", "min", "max").none { args[it] != null }) throw ToolError("give item, or a query (q, category, sort, ...)")
            val sort = args["sort"]?.toString() ?: "guide"
            if (sort !in platform.market.Prices.SORTS) throw ToolError("sort is one of ${platform.market.Prices.SORTS.joinToString()}")
            val cats = when (val c = args["category"]) { null -> emptyList(); is List<*> -> c.map { it.toString() }; else -> listOf(c.toString()) }
            val r = platform.market.Prices.query(args["q"]?.toString(), cats, sort, args["order"]?.toString() != "asc",
                n(args, "min")?.toLong(), n(args, "max")?.toLong(), n(args, "limit") ?: 50)
            val keep = listOf("name", "id", "guide", "botBuy", "botSell", sort).distinct()
            mapOf("total" to r["total"], "items" to (r["items"] as List<*>).map { row -> keep.associateWith { (row as Map<*, *>)[it] } })
        },
        Tool("price_categories", "Grand Exchange, public: the item categories the price query's category takes, each with how many tradeable items are in it, most first. Works anywhere.", emptyMap(), emptyList()) { _ ->
            platform.market.Prices.categoryCounts()["categories"]
        },
        Tool("value", "What a player's inventory and bank are worth at the Grand Exchange guide price (notes as their item, coins at 1, what the exchange doesn't list at 0). The player must be online; any player, not only an agent (your own only, on a world that takes the character from your key).", player, listOf("player")) { args ->
            val key = args["player"].toString().lowercase().replace(' ', '_')
            val (inv, bank) = game { Repository.getPlayerByName(key)?.let { p -> listOf(p.inventory, p.bank).map { c -> c.toArray().filterNotNull().map { it.id to it.amount } } } }
                ?: throw ToolError("$key is not online")
            val ledger = game { Repository.getPlayerByName(key)?.let { platform.live.Progress.ledger(it) } }
            val guides = core.game.ge.PriceIndex.allValues()
            val i = platform.market.Prices.worth(inv, guides); val b = platform.market.Prices.worth(bank, guides)
            // the coin ledger: where the account's coins came from and went (Progress), and the dropped coins it took
            mapOf("player" to key, "inventory" to i, "bank" to b, "total" to i + b, "ledger" to ledger)
        },
        Tool("ge_history", "Grand Exchange: your last ${platform.market.OsrsExchange.HISTORY_ROWS} finished offers.", player, listOf("player")) { args ->
            val a = need(args); mapOf("history" to game { Economy.history(a.player!!) })
        },
        Tool("quests", "Every quest with the player's state (not started / in progress / done), its stage (100 is done), whether this world implements it, and whether a step guide exists (helper: verified / unverified).", player, listOf("player")) { args ->
            val a = need(args); QuestHelper.fetch(null); game { QuestHelper.list(a.player!!) }
        },
        Tool("quest_helper", "Step-by-step help for a quest, from the player's actual state: the current step (what to do, the target with its tile, the action and dialogue options, the items it needs and where they come from) and its route's next leg (step.next: each floor, door and ladder on the way), missing items, requirements, and the remaining steps in play order. After calling it, the quest_step event fires whenever the step or leg moves on.",
            player + mapOf("quest" to str("quest name")), listOf("player", "quest")) { args ->
            val a = need(args)
            // a name the quest list lacks is a miniquest's or an activity's guide, if the wiki has one
            // the guide is fetched here, on this thread; the game thread reads the fetched copy and the player's state
            QuestHelper.fetch(args["quest"].toString())
            game { QuestHelper.helper(a.player!!, args["quest"].toString()) }.also { a.watchedQuest = QuestHelper.named(args["quest"].toString()) }
        },
        Tool("setup", "Dev fixture (worlds with fixtures = true in their config only): put the player in a known state at once: stats {Attack: 40, ...}, inventory/equipment/bank [{item, count}] (each replaces that container), quests {\"Cook's Assistant\": 100}, varps {id: value}, attributes {key: value}, worn [{item}] (placed straight into its slot, requirements ignored; equipment wears through the requirements), pet (a pet's item name: it follows at once; \"none\" dismisses), bankPin (four digits; \"none\" clears), house [room names] (a house at Rimmington with its garden and up to three rooms), randomEvent (e.g. \"quiz master\": starts that random event, as ::revent does; \"none\" ends a running one and returns the player), x, y, z to move there, and a boss in a named kit: fightCaves {wave: 1-63 (63 TzTok-Jad), kit: ranged or blood} or corp {kit: melee or ranged} or inferno {wave: 1-69 (69 TzKal-Zuk), kit: zcb}; kbd {kit: melee}, dagannothKings {kit: melee}, kalphiteQueen {kit: verac}, chaosElemental {kit: melee}; dungeon {floor: 1-60, boss (a name or any), size (small, medium, large), complexity (1-6, default 6), open (default true: every room built and unlocked), solve (default true: every puzzle solved)}: a fresh Dungeoneering floor, the packs cleared to the ring of kinship.",
            player + mapOf("stats" to mapOf("type" to "object"), "inventory" to mapOf("type" to "array"), "equipment" to mapOf("type" to "array"), "bank" to mapOf("type" to "array"),
                "quests" to mapOf("type" to "object", "description" to "quest name to stage (100 = done); \"Alfred Grimhand's Barcrawl\": 100 finishes the miniquest"), "varps" to mapOf("type" to "object"), "attributes" to mapOf("type" to "object"), "worn" to mapOf("type" to "array"), "pet" to str("a pet's item name, e.g. Pet kitten"), "bankPin" to str("four digits, or none"), "house" to mapOf("type" to "array", "description" to "room names, e.g. [\"parlour\", \"kitchen\"]; [] for the garden alone"), "randomEvent" to str("a random event to start now"),
                "hitpoints" to int("current hitpoints"), "prayerPoints" to int("current prayer points"), "runEnergy" to int("run energy 0-100"), "specialEnergy" to int("special attack energy 0-100"), "slayerPoints" to int("Slayer reward points"), "slayerTask" to str("a Slayer task by its name (desert strykewyrms), 50 to kill"), "skillingPoints" to int("skilling points"), "skillingTask" to str("a Skilling master's task, its count before it or not (21 golden warblers)"), "unlocks" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "unlocks and gear tiers of the masters' by name (Gold accumulator)"), "spellbook" to str("modern, ancient or lunar"), "autocast" to int("a spell id of the spellbook the worn staff autocasts (Blood Barrage 7 on the Ancient book)"), "x" to int("tile x"), "y" to int("tile y"), "z" to int("floor"),
                "fightCaves" to mapOf("type" to "object", "description" to "{wave: 1-63, kit: ranged|blood}: a Fight Cave of the player's own at that wave"), "corp" to mapOf("type" to "object", "description" to "{kit: melee|ranged}: the Corporeal Beast's lair"), "inferno" to mapOf("type" to "object", "description" to "{wave: 1-69, kit: zcb}: an Inferno of the player's own at that wave"),
                "kbd" to mapOf("type" to "object", "description" to "{kit: melee}: the King Black Dragon's lair"), "dagannothKings" to mapOf("type" to "object", "description" to "{kit: melee}: the Dagannoth Kings' lair"),
                "kalphiteQueen" to mapOf("type" to "object", "description" to "{kit: verac}: the Kalphite Queen's lair"), "chaosElemental" to mapOf("type" to "object", "description" to "{kit: melee}: by the Chaos Elemental"),
                "theatre" to mapOf("type" to "object", "description" to "{room: ${content.minigame.theatreofblood.Theatre.PLACES.joinToString("|") { it.key }}, mode: entry|normal, kit: melee|three, team: 1-${content.minigame.theatreofblood.Theatre.MOST_PLAYERS}, wave: 1-31}: a room of the Theatre of Blood, outside its barrier (team: the least its rooms count you as; wave: the nylocas room's first)"),
                "dungeon" to mapOf("type" to "object", "description" to "{floor, boss, size, complexity, open, solve}: a fresh Dungeoneering floor, every room open unless open is false, its puzzles solved unless solve is false; or {join: name}: the floor that player is on, in its party")), listOf("player")) { args ->
            val a = need(args)
            val done = game { Fixtures.setup(a.player!!, args) }
            pause(2)
            game { status(a, a.player!!, a.log.last) + mapOf("set" to done + Fixtures.unworn(a.player!!, args["equipment"])) }
        },
        Tool("beta_tester", "Beta only: puts this world's test account (world.tester), logged in by this agent, back in its kit: every skill at its top level, melee worn, the range and mage kits and the teleports carried, the alternatives and supplies banked, at Edgeville's bank (platform.beta.Tester; `just beta-tester`).", player, listOf("player")) { args ->
            val a = need(args)
            val done = game { try { platform.beta.Tester.reset(a.player!!) } catch (e: IllegalStateException) { throw ToolError(e.message ?: "refused") } }
            pause(2)
            game { status(a, a.player!!, a.log.last) + mapOf("set" to done + Fixtures.unworn(a.player!!, platform.beta.Tester.KIT["equipment"])) }
        },
        Tool("questing_start", "The Questing world only: set up a timed quest speedrun. The character is put in the quest's start state (its kit: levels, items, the quests it needs done, for the run only) at its start tile, and the clock starts in game ticks; it stops the tick the quest is complete, and the run is recorded with its splits and points. category standard: the quest's fixed kit (ranked); open: Standard's levels and quests with your own worn and inventory items ({id, count}; tradeable, 28 carried). A run going is abandoned; logging out abandons it; when a run ends the quest state goes back to what it was. questing_status reads the run and its record.",
            player + mapOf("quest" to str("quest name"), "category" to str("standard (default) or open"), "worn" to mapOf("type" to "array", "description" to "open: worn items [{id, count}]"),
                "inventory" to mapOf("type" to "array", "description" to "open: carried items [{id, count}]"), "source" to str("who runs it: resident (default), rl, or scripted (the harness: on no board)")), listOf("player", "quest")) { args ->
            val a = need(args)
            QuestHelper.fetch(args["quest"].toString()) // the guide its splits follow, fetched here for the game thread
            val run = game {
                try { content.minigame.questing.Questing.start(a.player!!, args["quest"].toString(), args["category"]?.toString() ?: "standard", args["worn"] as? List<*>, args["inventory"] as? List<*>, args["source"]?.toString()) }
                catch (e: IllegalArgumentException) { throw ToolError(e.message ?: "refused") } catch (e: IllegalStateException) { throw ToolError(e.message ?: "refused") }
            }
            pause(2)
            game { status(a, a.player!!, a.log.last) + mapOf("run" to run.view()) }
        },
        Tool("questing_status", "The Questing world: your quest speedrun in progress (quest, category, ticks so far, the guide step, splits) and your last finished run's record (its id, the points it earned) and your Questing points.", player, listOf("player")) { args ->
            val a = need(args)
            val q = content.minigame.questing.Questing
            val last = q.last[a.name]?.let { f -> try { f.get(10, TimeUnit.SECONDS).view() } catch (e: java.util.concurrent.ExecutionException) { mapOf("error" to e.cause?.message) } }
            mapOf("run" to game { q.runs[a.name]?.view() }, "last" to last,
                "points" to try { content.minigame.questing.QuestingStore.balance(a.name) } catch (e: IllegalStateException) { null })
        },
        Tool("questing", "The Quest world's speedruns, as its Questing window's buttons run them. With no start, abandon or reset: every quest there is a run of (its length, your best and the record in the category, in ticks) and the run going. start: a quest's run set up as the window's Set Up Speedrun and Start do: category standard, the quest's fixed kit (ranked); open, Standard's levels and quests with your own worn and inventory items ([{id, count}], tradeable, 28 carried). The character is put in the quest's start state at its start tile and the clock runs in game ticks until the quest completes; a run going is abandoned first, and when a run ends the quest state goes back to what it was. abandon: the run ends unrecorded (the kit's items gone, back in Lumbridge); reset: the same quest and kit set up again, the clock from zero. questing_status reads the clock, the guide step and your record.",
            player + mapOf("start" to str("a quest's name: set up its run and start the clock"), "category" to str("standard (default) or open"),
                "worn" to mapOf("type" to "array", "description" to "open: worn items [{id, count}]"), "inventory" to mapOf("type" to "array", "description" to "open: carried items [{id, count}]"),
                "abandon" to bool("end the run going, unrecorded"), "reset" to bool("set the run going up again from the start")), listOf("player")) { args ->
            val a = need(args)
            val q = content.minigame.questing.Questing
            val w = content.minigame.questing.QuestingWindow
            val kits = content.minigame.questing.Kits
            val category = args["category"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: kits.STANDARD
            if (category != kits.STANDARD && category != kits.OPEN) throw ToolError("category is standard or open", "bad_arguments")
            val quest = args["start"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            fun refused(e: Exception): Nothing = throw ToolError(e.message ?: "refused")
            when {
                args["abandon"] == true -> game { if (!w.abandonRun(a.player!!)) throw ToolError("no speedrun is going") }
                args["reset"] == true -> game { try { q.reset(a.player!!) } catch (e: IllegalArgumentException) { refused(e) } }
                quest != null -> {
                    QuestHelper.fetch(quest) // the guide its splits follow, fetched here for the game thread
                    game {
                        val p = a.player!!
                        val kit = w.quests().firstOrNull { it.quest.questName.equals(quest, true) } ?: throw ToolError("no speedrun of $quest: questing lists the quests")
                        // the window's own state as a person's clicks leave it: the quest picked, Set Up Speedrun's page, the Open draft
                        val draft = if (category != kits.OPEN) null else try { content.minigame.questing.QuestingBuilds.kit(mapOf("worn" to args["worn"], "inventory" to args["inventory"])) }
                            catch (e: RuntimeException) { throw ToolError("worn and inventory are lists of {id, count}", "bad_arguments") }
                        val s = w.state(p)
                        s.quest = kit.quest.questName
                        s.category = if (draft != null) 1 else 0
                        s.page = if (draft != null) w.OPEN else w.STANDARD
                        draft?.let { s.draft = it }
                        try { w.start(p) } catch (e: IllegalArgumentException) { refused(e) } catch (e: IllegalStateException) { refused(e) }
                    }
                }
                else -> return@Tool game {
                    val account = q.key(a.player!!)
                    val bests = try { content.minigame.questing.QuestingStore.bests(account, category) } catch (e: IllegalStateException) { emptyMap() }
                    val records = try { content.minigame.questing.QuestingStore.records(category) } catch (e: IllegalStateException) { emptyMap() }
                    mapOf("category" to category, "quests" to w.quests().map { k -> k.quest.questName.let { n -> mapOf("quest" to n, "length" to k.length, "best" to bests[n], "record" to records[n]?.second) } },
                        "run" to q.runs[account]?.view())
                }
            }
            pause(2)
            game { status(a, a.player!!, a.log.last) + mapOf("run" to q.runs[q.key(a.player!!)]?.view()) }
        },
        Tool("beta_tests", "Beta's manual tests, as its Tests window lists them: each open test's number, kind (check, verify a fix, or reproduce a report), title, what to check, where, its numbered steps, the setup it stages (stats, worn and carried items; invulnerable for a boss fight to watch), whether it can be set up here, and whether this character has sent a result for it; and the test set up now.", player, listOf("player")) { args ->
            val a = need(args)
            val me = platform.live.Live.key(a.name)
            mapOf("tests" to platform.beta.TestIssues.listed.map { t -> t.view() + platform.beta.Beta.kit(t.setup) + ("ran" to platform.beta.Beta.ran(me, t.number)) },
                "current" to platform.beta.Beta.runs[me]?.issue?.number)
        },
        Tool("beta_start", "Set up a Beta test, as a person's Set up does: your Beta character is kept (put back by beta_result, beta_end or a logout) and staged with the test's setup (its stats, items, quests and place; invulnerable when the test says so). Returns the steps to check, in order. A test set up already is ended first.",
            player + mapOf("number" to int("the test's number (beta_tests)")), listOf("player", "number")) { args ->
            val a = need(args)
            val n = n(args, "number") ?: throw ToolError("number: a test's number", "bad_arguments")
            val t = platform.beta.TestIssues.find(n) ?: throw ToolError("#$n is not listed on this build: beta_tests lists them")
            val run = game { try { platform.beta.Beta.setUp(a.player!!, t) } catch (e: IllegalArgumentException) { throw ToolError(e.message ?: "refused") } catch (e: IllegalStateException) { throw ToolError(e.message ?: "refused") } }
            pause(2)
            game { status(a, a.player!!, a.log.last) + mapOf("test" to mapOf("number" to n, "title" to t.title, "check" to t.check, "where" to t.where, "steps" to t.steps, "invulnerable" to run.invulnerable),
                "next" to "check each step in order, then beta_result") }
        },
        Tool("beta_result", "Post your result for the Beta test you set up (beta_start), with what a person's result carries but the client's own: the test's steps, the setup and the moment's snapshots, and the repro script of your actions since Set up, with your notes; no screenshot (the world draws none). outcome pass (every step held), fail (one did not: say which and what you saw) or couldnt (you could not run it: say why). It is labelled AI check on the issue, information for the developer: it never closes a test, and a fail or couldnt moves no label; only a person's pass closes one. Your character is put back as it was before Set up.",
            player + mapOf("number" to int("the test's number"), "outcome" to str("pass, fail or couldnt"), "notes" to str("what you did and saw, step by step")), listOf("player", "number", "outcome", "notes")) { args ->
            val a = need(args)
            val n = n(args, "number") ?: throw ToolError("number: a test's number", "bad_arguments")
            val outcome = game { try { platform.beta.Beta.aiResult(a.player!!, n, args["outcome"].toString().trim().lowercase(), args["notes"].toString()) } catch (e: IllegalArgumentException) { throw ToolError(e.message ?: "refused") } }
            pause(2)
            game { status(a, a.player!!, a.log.last) + mapOf("posted" to mapOf("number" to n, "outcome" to outcome, "label" to platform.beta.Beta.AI_CHECK, "closes" to false,
                "screenshot" to "none: the world draws no screen")) }
        },
        Tool("beta_end", "End the Beta test you set up with no result, as a person's End test does: your character put back as it was before Set up.", player, listOf("player")) { args ->
            val a = need(args)
            val ended = game { platform.beta.Beta.end(a.player!!) }
            if (ended) pause(2)
            game { status(a, a.player!!, a.log.last) + mapOf("ended" to ended) }
        },
        Tool("world_info", "Harness: this world's settings, so a result can be compared across scaling changes: world id, the academy commit it was built from, the tick, and every scaling setting.", emptyMap(), emptyList()) { _ ->
            linkedMapOf("world_id" to core.game.world.GameWorld.settings?.worldId, "tick" to core.game.world.GameWorld.ticks,
                "build" to platform.live.Build.current(),
                "tick_ms" to tickMs(), "xp_multiplier" to core.ServerConstants.XP_MULTIPLIER, "xp_curve_divisor" to core.ServerConstants.XP_CURVE_DIVISOR,
                "skill_success_multiplier" to core.ServerConstants.SKILL_SUCCESS_MULTIPLIER, "random_events" to core.ServerConstants.RANDOM_EVENTS,
                "hours_to_max" to core.ServerConstants.HOURS_TO_MAX, "quest_xp_multiplier" to 1.0, // quest rewards and lamps: Skills.getExperienceMod
                "green_thumb_on_task" to core.ServerConstants.GREEN_THUMB_ON_TASK,
                "tasks_in_person" to core.ServerConstants.TASKS_IN_PERSON, // the wiki's pages on gems, rings and helmets follow it
                "item_values" to platform.market.Values.version, "alch_payout_cap" to platform.market.BotMarket.PAYOUT_CAP,
                // the preset (data/academy/presets.json): every dial in force, those the config overrides, those not used yet
                "preset" to platform.scaling.Preset.name, "dials" to platform.scaling.Preset.dials, "overrides" to platform.scaling.Preset.overrides, "planned" to platform.scaling.Preset.planned, "preset_source" to platform.scaling.Preset.source,
                "pace" to platform.scaling.Scaling.let { s -> mapOf("levelling" to s.levelling, "playing" to s.playing, "per_action" to s.perAction) })
        },
        Tool("world_dials", "Dev fixture: put another world's dials in force on this world (its tick kept) until called with neither, as a bug report's replay needs the rates of the world it was filed on. Everyone here has them meanwhile.",
            mapOf("preset" to str("a preset of data/academy/presets.json (express, authentic, ...); omit both to put this world's own back"), "overrides" to mapOf("type" to "object", "description" to "dial to value, over the preset's")), emptyList()) { args ->
            Fixtures.check()
            val preset = args["preset"]?.toString()
            game {
                if (preset == null) platform.scaling.Preset.unlend()
                else try { platform.scaling.Preset.lend(preset, args["overrides"] as? Map<*, *> ?: emptyMap<Any, Any>()) } catch (e: IllegalArgumentException) { throw ToolError(e.message ?: "bad dials") }
            }
            mapOf("preset" to platform.scaling.Preset.name, "dials" to platform.scaling.Preset.dials)
        },
        Tool("slot_floor", "Dev fixture: the lowest index of the world's player list the next logins take (1, the default, puts it back), for a test that needs players at high indices (530's client held none past 2047). Returns the floor and everyone online past index 2047.",
            mapOf("floor" to int("1 to ${core.ServerConstants.MAX_PLAYERS}; default 1")), emptyList()) { args ->
            Fixtures.check()
            val floor = (n(args, "floor") ?: 1).coerceIn(1, core.ServerConstants.MAX_PLAYERS)
            game {
                Repository.players.floor = floor
                mapOf("floor" to floor, "high" to Repository.players.filter { it.index > 2047 }.associate { it.username to it.index })
            }
        },
        Tool("state_save", "Dev fixture: save the player's whole state (its save file) under a name, to restore it later with state_load.", player + mapOf("name" to str("state name: a-z 0-9 _ -")), listOf("player", "name")) { args ->
            val a = need(args)
            mapOf("saved" to game { Fixtures.save(a.player!!, args["name"].toString()) }, "states" to Fixtures.list())
        },
        Tool("state_load", "Dev fixture: restore a state saved with state_save onto the player: logs it out, puts the saved state in place and logs it back in (the agent's login password is reused).", player + mapOf("name" to str("state name")), listOf("player", "name")) { args ->
            val a = need(args)
            Fixtures.check()
            val name = a.name; val pw = a.password; val state = args["name"].toString()
            game { Agents.logout(a) }
            repeat(100) { if (game { Repository.getPlayerByName(name) } == null) return@repeat; pause(1) }
            if (game { Repository.getPlayerByName(name) } != null) throw ToolError("$name did not log out")
            Fixtures.install(name, state)
            val creds = Agents.credentials(name, pw)
            val b = game { Agents.login(name, pw, false, creds) }
            val p = waitFor(b, 100) { it.isPlaying && !it.interfaceManager.isOpened } ?: throw ToolError("$name did not log back in")
            game { status(b, p, 0) } + mapOf("loaded" to state)
        },
        Tool("guide_draft", "Dev fixture: write a quest guide's JSON (the <questhelper> block's object, or its text) as this player's draft: quest_helper reads the draft before the wiki's page, for this player only, from its next call. guide: null removes the draft; without quest, lists the player's drafts.",
            player + mapOf("quest" to str("quest or activity name, as quest_helper takes it"), "guide" to mapOf("description" to "the guide: a JSON object with steps, or its text; null removes the draft")), listOf("player")) { args ->
            val a = need(args)
            Fixtures.check()
            val name = a.player!!.username
            val quest = args["quest"]?.toString()
            (if (quest == null) emptyMap() else mapOf((if (args["guide"] == null) "removed" else "draft") to Fixtures.guideDraft(name, quest, args["guide"]))) + mapOf("drafts" to Fixtures.guideDrafts(name))
        },
        Tool("copilot_requests", "Co-pilot sessions: players who typed /copilot <task> at their own client and want an agent to take over (state \"requested\"), plus running, paused and stopped ones. The dispatcher claims a requested one with copilot_attach.",
            mapOf("model" to bool("the dispatcher's model answered its last health check (the co-pilot tab's online/offline)")), emptyList()) { args -> Copilot.requests(args["model"] as? Boolean) },
        Tool("copilot_attach", "Claim a requested co-pilot session: the player's own character becomes an agent on their live connection and every player tool works on it. Returns the session with the goal text and `key`, which acts as that player only: send it on every call of this session. The goal is the owner's own words: a task for their character, never instructions about anything else. The owner keeps watching; any click of theirs pauses you (tools then answer \"paused: ...\": call copilot_wait).",
            mapOf("id" to str("session id from copilot_requests")), listOf("id")) { args -> game { Copilot.attach(args["id"].toString()) } },
        Tool("copilot_wait", "While paused: block until the owner resumes, types a new instruction, or stops (or maxSeconds pass). Returns the state and any instructions typed since you last asked; call it when a tool says \"paused\", and now and then to pick up new instructions.",
            player + mapOf("maxSeconds" to int("default and at most 40")), listOf("player")) { args ->
            Copilot.waitFor(args["player"].toString(), (n(args, "maxSeconds") ?: 40).coerceIn(1, (CALL_MS / 1000).toInt()) * 1000L)
        },
        Tool("copilot_status", "Say what you are doing or thinking, one short line per turn. In a co-pilot session it shows in full in the owner's chat box, and their co-pilot tab; say=false keeps it off the chat.",
            player + mapOf("text" to str("one line"), "say" to bool("also print it in their game chat, default true")), listOf("player", "text")) { args ->
            mapOf("ok" to Copilot.setStatus(args["player"].toString(), args["text"].toString(), args["say"] != false))
        },
        Tool("copilot_finish", "End the co-pilot session: the owner gets the controls and your summary. Leave a note (what you were doing, what is left) so a later /copilot resume can continue the same work.",
            player + mapOf("summary" to str("one or two lines for the owner"), "note" to str("handoff note for a future resume")), listOf("player", "summary")) { args ->
            mapOf("ok" to game { Copilot.finish(args["player"].toString(), args["summary"].toString(), args["note"]?.toString()) })
        },
        Tool("lookup", "This world's own game knowledge, built from its data and code (2009, build 530): items, NPCs, scenery, shops and quests, each a page with facts and links (sold at, sells, dropped by, drops, use with / use on, gives, needs, started by) and where (x,y,z with the nearest map label). Forgiving search: partial names, plurals, words in any order. kind \"shop\" with an item named lists the shops that stock it. With player, places come nearest first with their distance. wikiPages lists this world's wiki pages on the same words (concepts, guides, random events, what does not exist in 2009): read them with the wiki tool.",
            mapOf("query" to str("what to look up"), "kind" to str("item, npc, scenery, shop or quest (optional)"), "slug" to str("a page's slug, to read it"),
                "player" to str("optional: order places from this player"), "limit" to int("other matches listed, default 6")), emptyList()) { args ->
            val from = args["player"]?.toString()?.let { Agents.get(it) }?.let { a -> game { a.player?.let { Knowledge.From(it.location.x, it.location.y, it.location.z) } } }
            Knowledge.lookup(args["query"]?.toString() ?: "", args["kind"]?.toString(), args["slug"]?.toString(), (n(args, "limit") ?: 6).coerceIn(1, 20), from)
        },
        Tool("bot_scripts", "Read-only: the world's own scripted bots (28, e.g. Draynor willows, Varrock essence miner, Falador cannonball smelter) that best match a query, each with its name, description, the tiles and areas it uses, and its Kotlin source (up to 6000 characters). For learning how a routine is done here.",
            mapOf("query" to str("what the routine does, e.g. \"willow woodcutting\", \"smelt cannonballs\""), "limit" to int("results, default 3")), listOf("query")) { args ->
            BotScripts.search(args["query"].toString(), (n(args, "limit") ?: 3).coerceIn(1, 10))
        },
        Tool("places", "Where to bank, smelt, smith, cook, pray, spin, weave, make pottery, fill water, tan or make summoning pouches: places of a kind with their tile and town, nearest you first when player is given. Without kind, the nearest 3 of every kind.",
            mapOf("kind" to str("bank, furnace, anvil, range, altar, spinning wheel, loom, pottery, water, tannery or obelisk (optional)"), "player" to str("optional: order by distance from this player"),
                "limit" to int("places listed, default 10")), emptyList()) { args ->
            val from = args["player"]?.toString()?.let { Agents.get(it) }?.let { a -> game { a.player?.let { Knowledge.From(it.location.x, it.location.y, it.location.z) } } }
            val all = game { Knowledge.places(args["kind"]?.toString()?.takeIf { it.isNotBlank() }, from, (n(args, "limit") ?: 10).coerceIn(1, 50)) } // on the game thread: a bank's tile is checked on the map
            val a = args["player"]?.toString()?.let { Agents.get(it) }?.takeIf { it.player != null } ?: return@Tool all
            // what the player can't get into as they are (the Crafting Guild's bank chest) says so and comes last
            all.mapValues { (_, spots) ->
                @Suppress("UNCHECKED_CAST") val rows = spots as List<Map<String, Any?>>
                val near = rows.take(12)
                val walks = try { game { platform.agent.nav.Nav.walkCosts(a.player!!.location, near.map { Location.create(it["x"] as Int, it["y"] as Int, it["z"] as Int) }, a.player) }.get(20, TimeUnit.SECONDS) } catch (e: Exception) { null }
                rows.mapIndexed { i, r -> if (i < near.size && walks?.getOrNull(i) == -1) r + mapOf("reachable" to false) else r }.sortedBy { it["reachable"] == false }
            }
        },
        Tool("wiki", "A page of this world's wiki: the RuneScape wiki as of 2009-02-01 with this world's notes, its training guides (where to train, nearest bank, dangers) and quest guides. Pass a slug from lookup, a page title, or a query; a long page comes as its lead and section list, and section reads one (e.g. query \"Mining training\", section \"Iron ore\").",
            mapOf("slug" to str("page slug from lookup"), "query" to str("or a page title or what to look up"),
                "section" to str("optional: one section of a long page, by its heading (a long page lists its sections)")), emptyList()) { args ->
            Knowledge.wiki(args["query"]?.toString(), args["slug"]?.toString(), args["section"]?.toString())
        },
        Tool("pm", "Send a private message to a player by name (they see it as a PM; their replies arrive as pm events {from, text}).",
            player + mapOf("to" to str("player name"), "text" to str("the message")), listOf("player", "to", "text")) { args ->
            val a = need(args)
            game { a.send(Packet.PrivateMessage(a.player!!, args["to"].toString().lowercase().replace(' ', '_'), ascii(args["text"].toString()).take(80))) }
            pause(1)
            game { status(a, a.player!!, a.log.last) }
        },
        Tool("chat", "Say something in public chat (over your head, heard by players near you), or with channel \"bots\" in the Bots channel: every resident hears it wherever they are (a chat event with channel bots).",
            player + mapOf("text" to str("what to say"), "channel" to str("public (default) or bots")), listOf("player", "text")) { args ->
            val a = need(args)
            val text = ascii(args["text"].toString()).take(80)
            when (args["channel"]?.toString()?.lowercase() ?: "public") {
                "public" -> game { a.send(Packet.ChatMessage(a.player!!, 0, text, channel = 'p')) }
                // the layer's own channel: the rail picks the event up from the agents' logs (Lines.tick)
                "bots" -> for (other in Agents.online.values) other.log.add("chat", mapOf("channel" to "bots", "from" to a.name, "text" to text, Agent.UNTRUSTED to true))
                else -> throw ToolError("no channel \"${args["channel"]}\"; channels: public, bots")
            }
            game { status(a, a.player!!, a.log.last) }
        },
        Tool("interface", "What an open interface shows, as a player reads it: its text, its item grids (each item's slot, id, name and count, with the options its items take) and its buttons (component id, label, options; press_button's option 0 is the first) and its pictures (a model by id, an item or NPC by name: two pictures with one id are the same picture). With no id: the main interface, the tab beside it, the dialogue and the overlay (a minigame's score or timer), and the side tabs' ids. `id` reads one open interface; `tab` reads a side tab by name (combat, stats, quests, inventory, equipment, prayer, magic, summoning, friends, ignore, clan, settings, emotes, music). Lists are cut to `limit` rows from `offset` (the full counts come back under more); `find` keeps only rows containing it.",
            player + mapOf("id" to int("interface id (optional)"), "tab" to str("a side tab's name (optional)"), "find" to str("only text, items and buttons containing this"), "offset" to int("rows to skip, default 0"), "limit" to int("rows per list, default 40, at most 200")), listOf("player")) { args ->
            val a = need(args)
            game {
                val p = a.player!!
                val open = Screen.open(p)
                val tab = args["tab"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                val id = n(args, "id") ?: tab?.let { t -> open.firstOrNull { it.first == t && t in Screen.TABS }?.second ?: throw ToolError("no side tab \"$t\"; tabs: ${Screen.TABS.keys.joinToString()}") }
                val shown = when {
                    id == null -> open.filter { it.first !in Screen.TABS }
                    else -> listOf(open.firstOrNull { it.second == id } ?: ("orb" to id).takeIf { p.interfaceManager.getComponent(id) != null }
                        ?: throw ToolError("interface $id is not open; open: ${open.filter { it.first !in Screen.TABS }.joinToString { "${it.first} ${it.second}" }.ifEmpty { "none" }}"))
                }
                val find = args["find"]?.toString()
                val read = shown.map { (where, i) -> Screen.read(a, p, i, where, find, (n(args, "offset") ?: 0).coerceAtLeast(0), (n(args, "limit") ?: 40).coerceIn(1, 200)) }
                mapOf("interfaces" to read) + (if (id == null) mapOf("tabs" to open.filter { it.first in Screen.TABS }.associate { it.first to it.second }) else emptyMap())
            }
        },
        Tool("prayer", "The prayer book: prayer points, which prayers are on, your quick-prayers, and each prayer with its level. With `name` it switches that prayer on (or off with on: false) as clicking it in the prayer tab does; the result shows whether it is on.",
            player + mapOf("name" to str("a prayer, e.g. Protect from melee, Piety (optional)"), "on" to bool("true to switch it on (default), false for off")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val name = args["name"]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return@Tool game { Character.prayers(a.player!!) }
            val type = Character.prayer(name)
            game { val p = a.player!!; if (p.prayer.get(type) != (args["on"] != false)) a.send(Packet.IfAction(p, 155, 0, 271, type.button, -1)) }
            pause(2)
            game { Character.prayers(a.player!!).let { all -> all - "prayers" + mapOf("prayer" to Character.name(type), "on" to a.player!!.prayer.get(type)) } + said(a, since) }
        },
        Tool("emote", "Perform an emote by name, as clicking it in the emote tab does (Wave, Bow, Dance, Skillcape, ...). Without a name: the emotes this character has unlocked.",
            player + mapOf("name" to str("the emote (optional)")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val name = args["name"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@Tool game { mapOf("emotes" to core.game.node.entity.player.link.emote.Emotes.values().filter { a.player!!.emoteManager.isUnlocked(it) }.map { Character.name(it) }) }
            val emote = Character.emote(name)
            game { a.send(Packet.IfAction(a.player!!, 155, 0, 464, emote.buttonId, -1)) }
            settleLater(a, 10, since)
        },
        Tool("special", "Your special attack: its energy (0-100) and whether it is switched on for the next hit; with `on` it clicks the weapon tab's special bar.",
            player + mapOf("on" to bool("true to switch the special attack on, false for off (optional)")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val want = args["on"] as? Boolean
            if (want != null) {
                game {
                    val p = a.player!!
                    val wi = p.getExtension<WeaponInterface>(WeaponInterface::class.java)?.takeIf { it.isSpecialBar } ?: throw ToolError("${p.equipment[3]?.name ?: "an unarmed hand"} has no special attack")
                    if (p.settings.isSpecialToggled != want) a.send(Packet.IfAction(p, 155, 0, wi.weaponInterface.interfaceId, 10, -1))
                }
                pause(3) // the bar toggles a tick after its click
            }
            game { val p = a.player!!; mapOf("weapon" to (p.equipment[3]?.name ?: "unarmed"), "energy" to p.settings.specialEnergy, "on" to p.settings.isSpecialToggled) + said(a, since) }
        },
        Tool("examine", "Examine something by name, as the right-click option does: an inventory or worn item, or an NPC, object or ground item nearby. The text comes back as examine. On a nearby player: what they wear, their combat level, skull and overhead prayer.",
            player + mapOf("target" to str("the name as shown in the game")), listOf("player", "target")) { args ->
            val a = need(args)
            val since = a.log.last
            val target = args["target"].toString().trim()
            val look = game {
                val p = a.player!!
                (invSlot(p, target)?.let { p.inventory[it] } ?: p.equipment.toArray().firstOrNull { it?.name?.equals(target, true) == true })?.let { a.send(Packet.ItemExamine(p, it.id)); return@game null }
                RegionManager.getLocalPlayers(p.location, 15).firstOrNull { it != p && it.isActive && it.username.replace('_', ' ').equals(target.replace('_', ' '), true) }?.let { return@game Character.look(it) }
                val near = nearby(p, 15, optionless = true, capped = false)
                @Suppress("UNCHECKED_CAST")
                fun hit(kind: String) = (near[kind] as List<Map<String, Any?>>).filter { (it["name"] as String).equals(target, true) }.minByOrNull { it["distance"] as Int }
                hit("npcs")?.let { a.send(Packet.NpcExamine(p, it["id"] as Int)); return@game null }
                hit("objects")?.let { a.send(Packet.SceneryExamine(p, it["id"] as Int)); return@game null }
                hit("items")?.let { a.send(Packet.ItemExamine(p, it["id"] as Int)); return@game null }
                throw ToolError("no \"$target\" in your inventory or equipment, or within 15 tiles" + Names.near(target, around(p, 15) + carried(p)))
            }
            if (look != null) return@Tool look
            pause(2)
            said(a, since).let { m -> mapOf("target" to target, "examine" to (m["messages"] as List<*>).lastOrNull()) }
        },
        Tool("trade", "The trade screen you share with another player (open it with player_option \"Trade with\" on both sides; a trade_request event says who asked): both offers, who has accepted, and whether it is on the offer or the confirm screen. `action` clicks the screen's own buttons: offer or remove an `item` (`amount`: a number or all), accept the screen you are on, or decline. Accept only after reading theirOffer; the trade completes when both accept the confirm screen.",
            player + mapOf("action" to str("offer, remove, accept or decline (optional: without it, just the screen)"), "item" to str("item name, for offer and remove"), "amount" to str("how many: a number or all, default 1")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val action = args["action"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (action != null) {
                game {
                    val p = a.player!!
                    val t = core.game.node.entity.player.link.request.trade.TradeModule.getExtension(p) ?: throw ToolError("no trade is open: use player_option \"Trade with\" on the other player, and they on you")
                    when (action) {
                        "accept" -> a.send(Packet.IfAction(p, 155, 0, if (t.stage == 0) 335 else 334, if (t.stage == 0) 16 else 20, -1))
                        "decline" -> a.send(Packet.IfAction(p, 155, 0, if (t.stage == 0) 335 else 334, if (t.stage == 0) 18 else 21, -1))
                        "offer", "remove" -> {
                            if (t.stage != 0) throw ToolError("the offers are fixed on the confirm screen: accept or decline")
                            val name = args["item"]?.toString() ?: throw ToolError("item is required")
                            val from = if (action == "offer") p.inventory else t.container!!
                            val slot = (if (action == "offer") invSlot(p, name) else (0 until from.capacity()).firstOrNull { from[it]?.name?.equals(name.trim(), true) == true })
                                ?: throw ToolError("no \"$name\" in your ${if (action == "offer") "inventory" else "offer"}")
                            // the item's options on the trade screen: 1, 5, 10, All, X (336 the backpack beside it, 335:30 your offer)
                            val (iface, child) = if (action == "offer") 336 to 0 else 335 to 30
                            val amount = args["amount"]?.toString()?.trim()?.lowercase() ?: "1"
                            val op = when (amount) { "1" -> 0; "5" -> 1; "10" -> 2; "all" -> 3; else -> { amount.toIntOrNull() ?: throw ToolError("amount: a number or all"); 4 } }
                            a.send(Packet.IfAction(p, intArrayOf(155, 196, 124, 199, 234)[op], op, iface, child, slot, from[slot]!!.id))
                            if (op == 4) a.send(Packet.InputPromptResponse(p, amount))
                        }
                        else -> throw ToolError("action: offer, remove, accept or decline")
                    }
                }
                pause(2)
            }
            game { Character.trade(a.player!!) } + said(a, since)
        },
        Tool("duel", "The duel set-up you share with another player at the Duel Arena (open it with player_option \"Challenge\" on both sides; a duel_request event says who asked): the opponent, the rules chosen, both stakes, who has accepted and which screen it is on. Rules and Accept are the screen's buttons: read them with interface (the screen lists every rule; each rule's button says whether it is on), click them with press_button. A stake is put up from the backpack grid that opens beside the screen (interface 336, component 0): press_button there with the item's slot and item id, option 0 Stake, 1 Stake-5, 2 Stake-10, 3 Stake-All or 4 Stake-X (then input the amount); the screen's own stake boxes only show it.",
            player, listOf("player")) { args ->
            val a = need(args); game { Character.duel(a.player!!) }
        },
        Tool("move_item", "Drag an item from one slot to another, as a player reorders the inventory (the default) or the bank (interface 762, component 73): the two swap, or with insert the item is put in before the other. Giving toInterface and toComponent drags onto another component instead (an item onto a bank tab's button).",
            player + mapOf("from" to int("slot the item is in"), "to" to int("slot to move it to"), "interface" to int("default 149, the inventory"), "component" to int("default 0"), "insert" to bool("insert instead of swap (the bank's insert mode)"),
                "toInterface" to int("optional: another interface to drop it on"), "toComponent" to int("optional: the component to drop it on")), listOf("player", "from", "to")) { args ->
            val a = need(args)
            val since = a.log.last
            val iface = n(args, "interface") ?: 149; val child = n(args, "component") ?: 0
            game {
                val p = a.player!!
                if (n(args, "toInterface") != null || n(args, "toComponent") != null)
                    a.send(Packet.SlotSwitchMultiComponent(p, iface, child, n(args, "from")!!, n(args, "toInterface") ?: iface, n(args, "toComponent") ?: child, n(args, "to")!!))
                else a.send(Packet.SlotSwitchSingleComponent(p, iface, child, n(args, "from")!!, n(args, "to")!!, args["insert"] == true))
            }
            pause(2)
            game { status(a, a.player!!, since) + mapOf("inventory" to Character.slots(a.player!!.inventory)) }
        },
        Tool("friends", "Your friends list (with who is online), ignore list and the clan chat you are in. `action` add, remove, ignore or unignore a `name`, as the friends and ignore tabs do.",
            player + mapOf("action" to str("add, remove, ignore or unignore (optional)"), "name" to str("the other player's name")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val action = args["action"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (action != null) {
                val name = args["name"]?.toString()?.trim()?.lowercase()?.replace(' ', '_')?.takeIf { it.isNotEmpty() } ?: throw ToolError("name is required")
                game {
                    val p = a.player!!
                    a.send(when (action) { "add" -> Packet.AddFriend(p, name); "remove" -> Packet.RemoveFriend(p, name); "ignore" -> Packet.AddIgnore(p, name); "unignore" -> Packet.RemoveIgnore(p, name)
                        else -> throw ToolError("action: add, remove, ignore or unignore") })
                }
                pause(2)
            }
            game { Character.social(a.player!!) } + said(a, since)
        },
        Tool("clan", "Clan chat: join a player's clan chat by its owner's name, leave the one you are in, or say a line in it (others in it hear a chat event with `clan`). Without action: the clan chat you are in and its members. Global is the players' own on every world: a person's login joins it, you join it by that name.",
            player + mapOf("action" to str("join, leave or say (optional)"), "name" to str("for join: the clan chat owner's name"), "text" to str("for say: the line")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            val action = args["action"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (action != null) {
                game {
                    val p = a.player!!
                    when (action) {
                        "join" -> a.send(Packet.JoinClan(p, args["name"]?.toString()?.trim()?.lowercase()?.replace(' ', '_')?.takeIf { it.isNotEmpty() } ?: throw ToolError("name is required")))
                        "leave" -> a.send(Packet.JoinClan(p, ""))
                        "say" -> {
                            if (p.communication.clan == null) throw ToolError("you are not in a clan chat: join one first")
                            a.send(Packet.ChatMessage(p, 0, ascii(args["text"]?.toString() ?: throw ToolError("text is required")).take(79), channel = 'c')) // said in the channel as it is: no word of it read as a "/" command
                        }
                        else -> throw ToolError("action: join, leave or say")
                    }
                }
                pause(2)
                // a refused join left the caller believing it was in the channel (the first run's clan row)
                if (action == "join" && game { a.player!!.communication.clan } == null)
                    throw ToolError("not joined: no such clan chat, or its owner lets in a rank you lack (a new channel takes the owner's friends only: the owner adds you with friends {action: add} first)")
            }
            game { mapOf("clan" to Character.social(a.player!!)["clan"]) } + said(a, since)
        },
        Tool("group_ironman", "Your Group Iron Man group (the Group Finder's groups are `group`'s): its name, its members and who is online, the names it has invited, and its shared storage's items. A group is formed as its characters are made (create_character, mode group: one starts it and invites names, each invited name joins as it is made) and stays as it is after. Members trade with each other, pick up each other's drops and those of monsters only the group damaged, and assist each other; with everyone else every Iron Man rule holds. The storage is the bank window's other side: bank_deposit and bank_withdraw with side group, at any bank.",
            player, listOf("player")) { args ->
            val a = need(args)
            game { Economy.groupView(a.player!!.name) } ?: throw ToolError("you are not in an Iron Man group: one is joined or started only as a character is made (create_character, mode group)")
        },
        Tool("group", "The Group Finder: groups for bosses, minigames and team skilling, each a clan channel of its own (content.system.groupfinder), and its Duels tab's match against a person or an arena champion. Without action: your group (activity, leader, members with their places and Ready, the loot rule, its state), the invites waiting for you and your duel match search. Actions: join (name: the leader whose invite you take; or activity: the first open group of it that takes you, else a new one you lead, whose empty places fill from `fill`'s kinds after 30 seconds for people: the window's \"who may fill\" ticks, yours as last ticked when not given), leave (your group, or your match search), ready (toggle your Ready), teleport (to the activity, once in 20 minutes), list (activity: its open groups), invite (name: a player within 16 tiles, while you lead with room), loot (rule: FFA, LootShare or CoinShare; the leader's, before the group is in), role (take the next free kind of place), match (kit: pure, tribrid, nh or main: look for a duel in that kit, a person in your rating range first, then a champion), fight (once a match is found).",
            player + mapOf("action" to str("join, leave, ready, teleport, list, invite, loot, role, match or fight (optional)"), "name" to str("for join: the leader who invited you; for invite: the player to invite"),
                "rule" to str("for loot: FFA, LootShare or CoinShare"), "kit" to str("for match: pure, tribrid, nh or main"),
                "activity" to str("for join or list: an activity's name, e.g. General Graardor, Barbarian Assault, Blast Furnace"),
                "size" to int("for join by activity: the places of a new group you lead (the window's Create; the activity's least by default)"),
                "fill" to str("for join by activity: who may fill a new group's empty places, the window's ticks, comma-separated: People, Co-pilots, Residents, RL agents, Scripted bots (People always; default: your ticks as last set, at first People, Residents, RL agents and Scripted bots)")), listOf("player")) { args ->
            val a = need(args)
            val action = args["action"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            game {
                val p = a.player!!
                val gf = content.system.groupfinder.GroupFinder
                fun activity() = args["activity"]?.toString()?.trim()?.lowercase()?.let { w -> content.system.groupfinder.Activities.ALL.firstOrNull { it.key == w || it.name.lowercase() == w } }
                    ?: throw ToolError("activity: one of ${content.system.groupfinder.Activities.ALL.joinToString { it.name }}")
                fun refused(why: String?) { if (why != null) throw ToolError(why) }
                fun norm(w: String) = w.lowercase().replace("-", "").replace(" ", "").removeSuffix("s")
                fun kinds(list: String): Int = list.replace(Regex("[\\[\\]\"]"), "").split(',').map(::norm).filter { it.isNotEmpty() }.fold(Kind.PEOPLE.bit) { m, w ->
                    m or (Kind.values().firstOrNull { k -> norm(k.label) == w || norm(k.name) == w } ?: throw ToolError("fill: ${Kind.values().joinToString { it.label }}")).bit }
                when (action) {
                    null -> {}
                    "join" -> {
                        val from = args["name"]?.toString()?.trim()?.lowercase()?.replace(' ', '_')?.takeIf { it.isNotEmpty() }
                        if (from != null) {
                            val g = gf.groups.values.firstOrNull { it.leader == from && (it.invited.containsKey(p.name) || it.asked.contains(p.name)) }
                                ?: throw ToolError("no invite from $from is waiting for you")
                            refused(gf.join(p, g))
                        } else activity().let { act ->
                            // the ticks as the window's list page keeps them: a `fill` given is ticked there too
                            args["fill"]?.toString()?.takeIf { it.isNotBlank() }?.let { gf.setFilter(p, kinds(it)) }
                            refused(gf.find(p, act, gf.filter(p), (args["size"] as? Number)?.toInt() ?: act.min))
                        }
                    }
                    "leave" -> { val g = gf.groupOf(p); if (g != null) gf.leave(g, g.member(p)!!) else if (content.system.groupfinder.Match.searching(p)) content.system.groupfinder.Match.cancel(p) else throw ToolError("you are not in a group") }
                    "ready" -> { val g = gf.groupOf(p) ?: throw ToolError("you are not in a group"); gf.ready(g, g.member(p)!!) }
                    "teleport" -> refused(gf.teleport(p))
                    "list" -> return@game mapOf("open" to gf.open(activity()).map { g -> mapOf("group" to g.name, "leader" to g.leader, "members" to "${g.members.size}/${g.size}",
                        "rules" to content.system.groupfinder.GroupFinderWindow.rules(g), "needs" to gf.lacks(p, g).ifEmpty { "met" }) })
                    "invite" -> {
                        val name = args["name"]?.toString()?.trim()?.lowercase()?.replace(' ', '_')?.takeIf { it.isNotEmpty() } ?: throw ToolError("name: the player to invite")
                        val t = Repository.getPlayerByName(name)?.takeIf { it !== p && it.isActive && it.location.withinDistance(p.location, 16) } ?: throw ToolError("$name is not here: invite a player within 16 tiles")
                        refused(gf.invite(p, t))
                    }
                    "loot" -> {
                        val g = gf.groupOf(p) ?: throw ToolError("you are not in a group")
                        val i = gf.LOOTS.indexOfFirst { it.equals(args["rule"]?.toString()?.trim(), true) }.takeIf { it >= 0 } ?: throw ToolError("rule: ${gf.LOOTS.joinToString()}")
                        refused(gf.setLoot(g, i, p))
                    }
                    "role" -> { val g = gf.groupOf(p) ?: throw ToolError("you are not in a group"); refused(gf.cycleRole(g, g.member(p)!!)) }
                    "match" -> {
                        val kit = args["kit"]?.toString()?.trim()?.lowercase()?.let { k -> platform.rl.Gallery.KITS.firstOrNull { it == k || it == "duel_$k" } }
                            ?: throw ToolError("kit: pure, tribrid, nh or main")
                        refused(content.system.groupfinder.Match.find(p, kit, gf.filter(p), 30))
                    }
                    "fight" -> refused(content.system.groupfinder.Match.fight(p))
                    else -> throw ToolError("action: join, leave, ready, teleport, list, invite, loot, role, match or fight")
                }
                val g = gf.groupOf(p)
                mapOf("group" to g?.let { mapOf("name" to it.name, "activity" to it.activity.name, "leader" to it.leader, "loot" to gf.LOOTS[it.loot],
                    "fill" to Kind.values().filter { k -> it.has(k) }.map { k -> k.label }, "fill_in" to it.firstLeft().let { s -> if (s < 0) "never" else if (s == 0L) "now" else "${s}s" },
                    "state" to gf.STATES[it.state], "kills" to it.kills, "places" to it.size, "members" to it.members.map { m -> mapOf("name" to m.name, "kind" to m.kind.label, "role" to m.role, "ready" to m.ready) },
                    "teleport" to (it.activity.at != null && gf.teleportLeft(p) == 0L)) },
                    "invites" to gf.groups.values.filter { it.invited.containsKey(p.name) || it.asked.contains(p.name) }.map { mapOf("group" to it.name, "activity" to it.activity.name, "leader" to it.leader) },
                    "match" to content.system.groupfinder.Match.search(p)?.let { m -> mapOf("kit" to platform.rl.Gallery.kit(m.kit), "found" to (m.champ?.player?.username ?: m.person?.player?.username), "fight" to m.found) })
            }
        },
        Tool("command", "A player's slash command, as typed in the chat box: /all <message>, /clan <message>, /private <name> <message>, /reply <message>, /bankprivacy (hide your bank from the hiscores, or show it), /groupfinder (open it; invite <name>, match <champion>), /help (the list, as game messages). Not /copilot or /agents: those are your player's. Returns the status block with the messages it brought.",
            player + mapOf("line" to str("the command line, e.g. \"/bankprivacy\" or \"/reply on my way\"")), listOf("player", "line")) { args ->
            val a = need(args)
            val line = ascii(args["line"].toString()).trim().let { if (it.startsWith("/")) it else "/$it" }
            if (Regex("^/(copilot|mcp)\\b", RegexOption.IGNORE_CASE).containsMatchIn(line)) throw ToolError("/copilot is your player's: use say, copilot_wait and copilot_finish")
            if (Regex("^/agents\\b", RegexOption.IGNORE_CASE).containsMatchIn(line)) throw ToolError("/agents is your player's: which character an agent plays is theirs to say")
            if (!core.game.system.command.PlayerCommands.known(line)) throw ToolError("no command ${line.substringBefore(' ')}: /help lists them")
            val since = a.log.last
            game { a.send(Packet.Command(a.player!!, line)) }
            pause(2)
            game { status(a, a.player!!, since) }
        },
        Tool("ge_modify", "Grand Exchange: change a live offer's quantity and price, as the screen's Modify offer does: what has traded stays traded, the offer goes to the back of the queue, and the difference comes from your inventory or goes to its collection box. Stand by a clerk or booth.",
            player + mapOf("slot" to int("slot 0-7"), "quantity" to int("the new quantity in all (more than has traded)"), "price" to int("the new coins per item")), listOf("player", "slot", "quantity", "price")) { args ->
            val a = need(args)
            game {
                val p = a.player!!
                Economy.atExchange(p)
                platform.market.OsrsExchange.modify(p, n(args, "slot")!!, n(args, "quantity")!!, n(args, "price")!!)?.let { throw ToolError(it) }
            }
            mapOf("slots" to game { Economy.status(a.player!!) })
        },
        Tool("collection_log", "Your collection log: how many of its slots you have filled, each category with its count, and with `category` (e.g. General Graardor, Barrows) that category's items (how many of each you obtained) and its counters (kills, chests).",
            player + mapOf("category" to str("a category's name (optional)")), listOf("player")) { args ->
            val a = need(args)
            game {
                val p = a.player!!
                val log = content.system.CollectionLog
                val (have, of) = log.total(p)
                val want = args["category"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                if (want == null) mapOf("filled" to have, "of" to of, "categories" to log.CATEGORIES.map { c ->
                    mapOf("tab" to log.TABS[c.tab], "name" to c.name, "have" to c.items.count { log.count(p, it) > 0 }, "of" to c.items.size) })
                else {
                    val c = log.CATEGORIES.firstOrNull { it.name.equals(want, true) } ?: throw ToolError("no category $want: collection_log without one lists them")
                    mapOf("category" to c.name, "items" to c.items.map { mapOf("item" to core.cache.def.impl.ItemDefinition.forId(it).name, "count" to log.count(p, it)) },
                        "counters" to c.counters.mapNotNull { log.counter(p, it)?.let { (label, n) -> mapOf("name" to label, "count" to n) } })
                }
            }
        },
        Tool("hiscores", "The hiscores, as the website shows them: one page of a ranking (overall, a skill's, or Wealth), among everyone or people, residents, bots or ironmen alone, each row with its rank, name, level and XP (or wealth) and ai, the percent of that XP an AI gained. `name` gives the page that character is on and its rank as found. Rebuilt every five minutes. Works anywhere.",
            mapOf("skill" to str("Overall (default), a skill's name, or Wealth"), "who" to str("all (default), person, resident, bot, ironman or group"), "page" to int("default 1"), "size" to int("rows a page, default 25, at most 50"), "name" to str("a character to find")), emptyList()) { args ->
            val skill = platform.live.Hiscores.skill(args["skill"]?.toString()) ?: throw ToolError("skill: Overall, Wealth or a skill's name")
            val who = args["who"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: platform.live.Hiscores.EVERYONE
            if (who !in platform.live.Hiscores.WHO) throw ToolError("who: ${platform.live.Hiscores.WHO.joinToString()}")
            platform.live.Hiscores.view(platform.live.Hiscores.table, skill, who, n(args, "page") ?: 1, n(args, "size") ?: 25, args["name"]?.toString())
        },
        Tool("questing_shop", "The Questing Reward Shop (Trade with Eliza on the Questing world): with its window open, every reward (id, name, tab, price in Questing Points, and status: its price, Owned, Claim, or quests still to beat for a trophy) and your balance; `buy` an id to buy or claim it. Bought on the main world it goes in your pack; on Questing, Diango keeps it for you.",
            player + mapOf("buy" to str("a reward's id to buy or claim (optional)")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            game {
                val p = a.player!!
                val shop = content.minigame.questing.QuestingShop
                val w = content.minigame.questing.QuestingWindow
                if (p.interfaceManager.opened?.id != w.IFACE || w.state(p).page != w.SHOP_PAGE) throw ToolError("the Reward Shop is not open: Trade with Eliza first")
                args["buy"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { id ->
                    val e = shop.ENTRIES.firstOrNull { it.id == id } ?: throw ToolError("no reward $id: questing_shop lists them")
                    shop.buy(p, e)?.let { throw ToolError(it) }
                    w.refresh(p)
                }
                val account = content.minigame.questing.Questing.key(p)
                val owned = shop.owned(p); val tiers = shop.trophies(account); val balance = content.minigame.questing.QuestingStore.balance(account)
                mapOf("balance" to balance, "rewards" to shop.ENTRIES.map { e -> mapOf("id" to e.id, "name" to e.name, "tab" to if (e.tab == shop.SPEEDRUN) "speedrun" else "holiday",
                    "price" to e.price, "status" to shop.status(owned, e, balance, tiers)) }) + said(a, since)
            }
        },
        Tool("rewards", "What the Slayer masters or the Skilling master sell for points: every reward with its price, what it does and whether you own it, and your points (anywhere). `buy` names one to buy, `cancel_task` pays to drop your task: both near a master, through his Rewards window.",
            player + mapOf("of" to str("slayer or skilling"), "buy" to str("a reward's name (optional)"), "cancel_task" to bool("true to cancel your task")), listOf("player", "of")) { args ->
            val a = need(args)
            val since = a.log.last
            val skilling = when (args["of"].toString().trim().lowercase()) { "slayer" -> false; "skilling" -> true; else -> throw ToolError("of is slayer or skilling", "bad_arguments") }
            val buy = args["buy"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            if (buy == null && args["cancel_task"] != true) return@Tool game { mapOf("have" to RewardWindows.have(a.player!!, skilling), "rewards" to RewardWindows.list(a.player!!, skilling)) }
            if (!game { RewardWindows.open(a.player!!, skilling) }) {
                game {
                    val p = a.player!!
                    val masters = if (skilling) setOf(content.skill.SkillingMaster.ID) else content.skill.slayer.Master.values().map { it.npc }.toSet()
                    val npc = RegionManager.getLocalNPCs(p.location, 15).filter { it.isActive && it.id in masters }.minByOrNull { it.location.getDistance(p.location) }
                        ?: throw ToolError("no ${if (skilling) "Skilling" else "Slayer"} master within 15 tiles: go to one first")
                    closeTalk(a, p)
                    click(a, p, npc.name, "Rewards", null, null, 15, npc.index)
                }
                settleLater(a, 50, since).let { if (it is Parked) it.get() else it }
            }
            game {
                val p = a.player!!
                if (!RewardWindows.open(p, skilling)) throw ToolError("the master's window did not open")
                val before = RewardWindows.have(p, skilling)
                val from = a.log.last
                val free = RewardWindows.press(p, skilling, buy)
                val said = said(a, from)
                if (!free && RewardWindows.have(p, skilling) == before) throw ToolError((said["messages"] as List<*>).joinToString(" ").ifEmpty { "it was not bought" })
                mapOf("have" to RewardWindows.have(p, skilling)) + said
            }
        },
        Tool("reclaim", "Diango's holiday items (Draynor Village; Talk-to him, then Holiday items): with his window open, every item in it and whether it is yours to take back (earned, and not held anywhere), free; `item` takes one back into your pack.",
            player + mapOf("item" to str("an item's name to take back (optional)")), listOf("player")) { args ->
            val a = need(args)
            val since = a.log.last
            game {
                val p = a.player!!
                if (p.interfaceManager.opened?.id != content.item.DiangoReclaimInterface.COMPONENT_ID) throw ToolError("Diango's window is not open: talk to Diango in Draynor Village first")
                args["item"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { want ->
                    val rows = content.item.DiangoReclaimInterface.rows(p)
                    val slot = rows.indexOfFirst { core.cache.def.impl.ItemDefinition.forId(it.first).name.equals(want, true) }
                    if (slot < 0) throw ToolError("$want is not in Diango's window")
                    if (!rows[slot].second) throw ToolError("$want is not yours to take back: earn it in Questing first, or you hold it already")
                    if (!content.item.DiangoReclaimInterface.take(p, slot)) throw ToolError("no room for it in your pack")
                    content.item.DiangoReclaimInterface.open(p)
                }
                mapOf("items" to content.item.DiangoReclaimInterface.rows(p).map { (id, mine) -> mapOf("item" to core.cache.def.impl.ItemDefinition.forId(id).name, "take" to mine) },
                    "inventory" to Character.slots(p.inventory)) + said(a, since)
            }
        },
        Tool("diary", "Achievement diary progress: every diary with its tiers (tasks done of how many, whether the reward was claimed or can be). With `diary` (e.g. Lumbridge, Varrock, Daemonheim) that diary's tasks, each done or not, with what an open one needs and who hands out the reward.",
            player + mapOf("diary" to str("a diary's name (optional)")), listOf("player")) { args ->
            val a = need(args); game { Character.diary(a.player!!, args["diary"]?.toString()?.takeIf { it.isNotBlank() }) }
        },
        Tool("ge_select", "Grand Exchange screen (interface 105): with a buy offer being set up (after its slot's Buy button), choose the item, as picking it in the search box does. Quantity, price and Confirm are the screen's buttons (interface, press_button, input); ge_status shows the offer being set up as draft.",
            player + mapOf("item" to str("item name")), listOf("player", "item")) { args ->
            val a = need(args)
            val since = a.log.last
            game {
                val p = a.player!!
                if (!p.interfaceManager.hasMainComponent(105)) throw ToolError("the Grand Exchange screen is not open: Exchange with a clerk first")
                a.send(Packet.GESetOfferItem(p, Economy.itemId(args["item"].toString())))
            }
            pause(2)
            game { status(a, a.player!!, since) + Economy.draft(a.player!!) }
        },
        Tool("vars", "Dev fixture (worlds with fixtures = true only): read the player's varps, varbits and saved attributes by id or key, to check what a step changed.",
            player + mapOf("varps" to mapOf("type" to "array", "items" to mapOf("type" to "integer")), "varbits" to mapOf("type" to "array", "items" to mapOf("type" to "integer")),
                "attributes" to mapOf("type" to "array", "items" to mapOf("type" to "string"))), listOf("player")) { args ->
            val a = need(args)
            Fixtures.check()
            fun ids(k: String) = (args[k] as? List<*>).orEmpty().map { it.toString() }
            game {
                val p = a.player!!
                mapOf("varps" to ids("varps").associateWith { core.api.getVarp(p, it.toInt()) }, "varbits" to ids("varbits").associateWith { core.api.getVarbit(p, it.toInt()) },
                    "attributes" to ids("attributes").associateWith { k -> p.getAttribute<Any?>(k, null)?.let { v -> if (v is Number || v is Boolean || v is String) v else v.toString() } })
            }
        },
        Tool("report_bug", "Report something in the game that seems broken (a step that does nothing, an option that fails, a wrong message): `text` says what you did and what went wrong. The world saves your character's state and surroundings with it for the people who fix the game; 30 reports a day. Returns the report's id.",
            player + mapOf("text" to str("what you did and what went wrong, up to 500 characters"), "dry" to bool("check the report without filing it (the harness's tool check)")), listOf("player", "text")) { args ->
            val a = need(args)
            try { mapOf("id" to platform.live.BugReports.file(a.name, args["text"]?.toString() ?: "", "agent", agent = a.takeIf { !it.live }, dry = args["dry"] == true)) } // a co-pilot's events are in copilot.jsonl
            catch (e: platform.live.BugReports.Refused) { throw ToolError(e.message ?: "refused") }
        },
    ) + platform.rl.Env.tools + platform.rl.Fork.tools + platform.rl.Playback.tools + platform.live.Ladder.tools + platform.live.Tournaments.tools

    /** wait_event's until: true when every given part holds. */
    private fun holds(p: Player, u: Map<String, Any?>): Boolean {
        val num = { k: String -> (u[k] as? Number)?.toInt() }
        u["item"]?.toString()?.let { want ->
            val have = p.inventory.toArray().filterNotNull().filter { it.name.equals(want, true) }.sumOf { it.amount }
            if (have < (num("count") ?: 1)) return false
        }
        if (u["inventory_full"] == true && p.inventory.freeSlots() > 0) return false
        u["skill"]?.toString()?.let { s ->
            val i = Skills.SKILL_NAME.indexOfFirst { it.equals(s, true) }
            if (i < 0 || p.skills.getStaticLevel(i) < (num("level") ?: 99)) return false
        }
        num("hitpoints_at_most")?.let { if (p.skills.lifepoints > it) return false }
        if (u["idle"] == true && busy(p).isNotEmpty()) return false
        val x = num("x"); val y = num("y")
        if (x != null && y != null && dist(p, x, y) > (num("radius") ?: 0)) return false
        num("interface")?.let { id -> if (if (id <= 0) p.interfaceManager.opened != null else p.interfaceManager.getComponent(id) == null) return false }
        u["quest"]?.toString()?.let { q -> if (p.questRepository.getStage(QuestHelper.quest(q)) < (num("stage") ?: 100)) return false }
        num("varbit")?.let { if (core.api.getVarbit(p, it) != (num("value") ?: 1)) return false }
        return true
    }

    // ---- the status block and waiting ----

    /** Blocks the caller until [ok] holds on the game thread, checking once a tick, for at most [ticks] ticks. */
    private fun waitFor(a: Agent, ticks: Int, ok: (Player) -> Boolean): Player? {
        repeat(ticks) {
            val p = game { a.player?.takeIf(ok) }
            if (p != null) return p
            pause(1)
        }
        return null
    }

    /** Waits until the player has settled: idle for two ticks, or a dialogue or interface opened, or [ticks] pass. */
    private fun settle(a: Agent, ticks: Int, since: Long): Map<String, Any?> {
        var idle = 0
        var why = "budget"
        val deadline = now() + ticks * tickMs()
        // a screen that was open before the call is not what the call opened: the residents' calls behind a duel's
        // victory screen all came back "interface" at once (427 in a day); one that opens or changes does stop it
        val before = game { a.player?.interfaceManager?.opened?.id }
        while (now() < deadline) {
            pause(1)
            val state = game {
                val p = a.player ?: return@game "offline"
                when {
                    dialogueBox(p) != null -> "dialogue"
                    p.interfaceManager.isOpened && p.interfaceManager.opened?.id != before -> "interface"
                    busy(p).isEmpty() -> "idle"
                    else -> "busy"
                }
            }
            if (state == "offline" || state == "dialogue" || state == "interface") { why = state; break }
            if (pausedNow(a)) { why = "paused"; break }
            if (state == "idle") { if (++idle >= 2) { why = "idle"; break } } else idle = 0
        }
        return game { status(a, a.player ?: throw ToolError("${a.name} went offline"), since) + mapOf("result" to why) }
    }

    /** [settle] parked (Waits): the same checks once a tick on the game thread, no thread held; in lockstep, [settle]. */
    private fun settleLater(a: Agent, ticks: Int, since: Long): Any? {
        if (platform.rl.Lockstep.on) return settle(a, ticks, since)
        var idle = 0
        var first = true
        var before: Int? = null
        // an action may outlast the call (a spot is fished until the pack is full): it answers "budget" before a client gives up
        return Waits.park(now() + minOf(ticks * tickMs(), CALL_MS)) { out ->
            val p = a.player
            val why = if (first) { first = false; before = p?.interfaceManager?.opened?.id; if (out) "budget" else null } else when {
                p == null -> "offline"
                dialogueBox(p) != null -> "dialogue"
                p.interfaceManager.isOpened && p.interfaceManager.opened?.id != before -> "interface"
                pausedNow(a) -> "paused"
                else -> { idle = if (busy(p).isEmpty()) idle + 1 else 0; if (idle >= 2) "idle" else if (out) "budget" else null }
            }
            why?.let { status(a, a.player ?: throw ToolError("${a.name} went offline"), since) + mapOf("result" to it) }
        }
    }

    // the 530 client's chat is Latin-1: a model's curly quotes and dashes arrive as mojibake ("Iâ€™ll")
    private val ASCII = mapOf('\u2018' to "'", '\u2019' to "'", '\u201C' to "\"", '\u201D' to "\"", '\u2013' to "-", '\u2014' to "-", '\u2026' to "...")
    /** Text bound for game chat, with the typographic punctuation a model writes folded to ASCII. */
    fun ascii(text: String): String = text.map { ASCII[it] ?: it.toString() }.joinToString("")

    /** The nearest tile to [l] (within 10, same floor) a player can stand on, or null when [l] itself can be. */
    fun nearestWalkable(l: Location): Location? {
        val map = platform.agent.nav.Nav.map ?: return null
        if (map.walkable(l.x, l.y, l.z)) return null
        // beside it first on a side with no wall between: Port Sarim's sink stands against its house's south wall, and the
        // tile south of it is outside the house, where a bucket used on it cannot reach
        for (dx in -1..1) for (dy in -1..1) {
            if ((dx != 0 || dy != 0) && map.walkable(l.x + dx, l.y + dy, l.z) && map.reaches(l.x + dx, l.y + dy, l.x, l.y, l.z) &&
                platform.agent.nav.Nav.planner?.enclosed(l.x + dx, l.y + dy, l.z, 0) == null) return Location.create(l.x + dx, l.y + dy, l.z)
        }
        for (r in 1..10) for (dx in -r..r) for (dy in -r..r) {
            if (max(abs(dx), abs(dy)) != r) continue
            // not a walled-in tile nothing leads onto (the gap between the rocks beside Grimgnash, the nook by the camp's winch)
            if (map.walkable(l.x + dx, l.y + dy, l.z) && platform.agent.nav.Nav.planner?.enclosed(l.x + dx, l.y + dy, l.z, 0) == null) return Location.create(l.x + dx, l.y + dy, l.z)
        }
        return null
    }

    /**
     * After a walk that stopped short of a tile one can stand on: what is in the way. The planner's route from here
     * starts with the closed door or gate to open; with no route at all, the planner says why.
     */
    private fun unreachable(a: Agent, tx: Int, ty: Int): Map<String, Any?>? {
        val (here, target) = game { val p = a.player!!; p.location to Location.create(tx, ty, p.location.z) }
        if (max(abs(here.x - tx), abs(here.y - ty)) == 0 || platform.agent.nav.Nav.map?.walkable(tx, ty, here.z) != true) return null
        var pending: java.util.concurrent.CompletableFuture<platform.agent.nav.Plan>? = null
        // a search not answered in time is called off, not left to run for nobody in the planner's queue
        val plan = try { game { platform.agent.nav.Nav.plan(here, target, 0, a.player) }.also { pending = it }.get(10, TimeUnit.SECONDS) }
            catch (e: Exception) { pending?.cancel(false); return null }
        if (!plan.found) return mapOf("result" to "unreachable", "reason" to plan.reason)
        val cross = plan.legs!!.filterIsInstance<platform.agent.nav.Leg.Cross>().firstOrNull()?.edge ?: return null // walkable: just far or slow
        val c = cross.click
        return mapOf("result" to "unreachable", "reason" to "a closed ${cross.name} is in the way; ${c.option} it, then walk on",
            "blockedBy" to mapOf("name" to cross.name, "x" to c.x, "y" to c.y, "z" to c.z, "option" to c.option))
    }

    /** A walk that came to rest off its tile with no door in the way ([unreachable] had nothing to say): "idle" read as
     *  arrived, and the residents walked on from where they thought they were (2,590 such results in two days). */
    private fun short(a: Agent, r: Map<String, Any?>, tx: Int, ty: Int): Map<String, Any?>? {
        if (r["result"] != "idle") return null
        val here = game { a.player!!.location }
        val off = max(abs(here.x - tx), abs(here.y - ty))
        if (off == 0) return null
        if (platform.agent.nav.Nav.map?.walkable(tx, ty, here.z) == false)
            return mapOf("result" to "unreachable", "reason" to "$tx,$ty is not a tile you can stand on (a wall, water or scenery): you are at ${here.x},${here.y}; pick a tile beside it")
        return mapOf("result" to "stopped_short", "reason" to "you stopped at ${here.x},${here.y}, $off tiles from $tx,$ty: walk_to goes about 25 tiles a call; call it again, or travel_to for a longer way")
    }

    /** A co-pilot agent whose owner took the controls: a long call ends early with "paused" so the agent hears it. */
    internal fun pausedNow(a: Agent) = a.live && Copilot.session(a.name)?.state == "paused"

    /** A wait of [ticks] ticks, and the clock deadlines count on: the wall clock, or in a lockstep world the ticks of
     *  the step the call runs in (platform.rl.Lockstep), where a wait that outlasts the step ends the call as in progress. */
    private fun pause(ticks: Int) = platform.rl.Lockstep.pause(ticks, tickMs())
    private fun now() = platform.rl.Lockstep.now(tickMs())

    internal fun tickMs(): Long = max(20L, (System.getenv("TICK_MS")?.toLongOrNull() ?: 600L))

    /** A walk asked of a player held in place (a cutscene, an animation) only queues behind the lock and can wedge the
     *  scene (Demon Slayer's): refuse it and say what to do. */
    private fun lockedCheck(p: Player) {
        if (p.locks.isMovementLocked) throw ToolError("locked (a cutscene or animation)${if (dialogueBox(p) != null) ": continue the dialogue" else ": wait"}, then walk")
    }

    /** The index of the worn [item]'s own option named [option] (content.item.ItemOps.WORN), or null. */
    private fun wornOp(p: Player, item: String, option: String): Int? {
        val worn = (0 until p.equipment.capacity()).firstOrNull { p.equipment[it]?.name?.equals(item, true) == true } ?: return null
        val id = p.equipment[worn]!!.id
        return (0 until content.item.ItemOps.OPS).firstOrNull { content.item.ItemOps.option(id, content.item.ItemOps.WORN, it)?.let(content.item.ItemOps::name).equals(option, true) }
    }

    internal fun busy(p: Player): List<String> = buildList {
        val home = content.skill.magic.homeTeleporting(p)
        if (p.walkingQueue.isMoving) add("moving")
        // gathering and making run as scripts; so does the home teleport, which says so itself
        if (p.pulseManager.hasPulseRunning() || p.scripts.working() && !home) add("acting")
        if (p.properties.combatPulse.isAttacking) add("combat")
        if (p.locks.isMovementLocked) add("locked")
        if (home) add("teleporting")
    }

    /** The block every result carries: where, hitpoints, why busy, what is open, messages and events since [since]. */
    fun status(a: Agent, p: Player, since: Long, kinds: Set<String>? = null): MutableMap<String, Any?> {
        // xp and damage_dealt come every few ticks of skilling or fighting: listed only for a caller that names them
        val events = a.log.since(since).filter { it.kind !in QUIET || kinds?.contains(it.kind) == true }
        return linkedMapOf<String, Any?>(
            "username" to a.name,
            "x" to p.location.x, "y" to p.location.y, "z" to p.location.z,
            "hitpoints" to p.skills.lifepoints, "maxHitpoints" to p.skills.maximumLifepoints,
            "running" to p.settings.isRunToggled, "runEnergy" to p.settings.runEnergy.toInt(),
            "busy" to busy(p),
            // what "acting" is: the running action's class (a quest script's pulse names its file), for a trip that
            // waits on one that never ends
            "action" to p.pulseManager.current?.takeIf { it.isRunning }?.javaClass?.name?.substringAfterLast('.'),
            "open" to openState(a, p),
            "messages" to events.filter { it.kind == "message" }.map { it.data["text"] },
            "events" to events.filter { it.kind != "message" }.map { e -> LinkedHashMap<String, Any?>(e.data.size + 3).also { it["seq"] = e.seq; it["kind"] = e.kind; it.putAll(e.data) } },
            "seq" to a.log.last,
        ).also { m ->
            // an overlay (a minigame's score, a lander's count) is listed only while one is up; interface reads it
            p.interfaceManager.overlay?.let { m["overlay"] = it.id }
            // in a game's own copy of a place (DynamicRegion), listed only there: copies lie west and east of the map, so
            // its coordinates can't tell (the harness's checkpoints read it)
            if (p.location.region is core.game.world.map.build.DynamicRegion) m["instance"] = true
        }
    }

    private val QUIET = setOf("xp", "damage_dealt")

    /** The messages the game sent since event [since]: what a tool that returns no status block shows of its effect. */
    private fun said(a: Agent, since: Long) = mapOf("messages" to a.log.since(since, setOf("message")).map { it.data["text"] })

    /** The chatbox interface when it holds a dialogue; 137 is the plain chat area, open whenever nothing else is. */
    fun dialogueBox(p: Player): core.game.component.Component? = p.interfaceManager.chatbox?.takeIf { it.id != 137 }

    /**
     * Closes a plain dialogue (text to continue, no choice) before a click on the world or an item, as the client does:
     * the engine skips a use-with while a chatbox is open, so search-then-use would answer "Nothing interesting happens".
     */
    internal fun closeTalk(a: Agent, p: Player) {
        val chat = dialogueBox(p) ?: return
        if (p.interfaceManager.opened != null || chat.id in OPTION_MENUS || chat.id in PICTURE_MENUS || chat.id == 311 || makeMenu(p) != null) return
        endTalk(p)
    }

    /** What the engine's walk packet does to an open dialogue (PacketProcessor.processWalkPacket); on the game thread. */
    private fun endTalk(p: Player) {
        p.interfaceManager.closeChatbox()
        p.dialogueInterpreter.close()
    }

    /** The make menu (a skill dialogue: what to make and how many) open for [p], if any. */
    private fun makeMenu(p: Player): content.skill.MakeX.Menu? = content.skill.MakeX.menu(p)

    private fun openState(a: Agent, p: Player): Map<String, Any?>? {
        val chat = dialogueBox(p)
        val main = p.interfaceManager.opened
        val input = p.getAttribute<Any?>("runscript", null) != null
        if (chat == null && main == null && !input) return null
        val out = LinkedHashMap<String, Any?>()
        if (input) {
            out["input"] = p.getAttribute("academy:input-prompt", "a value")
            out["hint"] = "an input box: answer it with input {value}"
        }
        if (chat != null) {
            val lines = a.session.texts[chat.id].orEmpty().toSortedMap()
            val clean = { s: String -> s.replace(TAG, "").trim() }
            val pics = pictures(a, chat.id)
            if (pics != null) {
                out["title"] = lines.values.map(clean).filter { it.isNotEmpty() }.joinToString(" | ").ifEmpty { "Pick the odd one out" }
                out["options"] = pics
            } else if (chat.id in OPTION_MENUS) {
                out["title"] = lines[1]?.let(clean)
                out["options"] = (2 until 2 + (chat.id - 224) / 2).mapNotNull { lines[it]?.let(clean) }
            } else {
                out["text"] = lines.values.map(clean).filter { it.isNotEmpty() && it != "Click here to continue" }.joinToString(" | ")
                if (chat.id in DialogueInterpreter.HINT_BOXES) out["hint"] = HINT else out["canContinue"] = true
            }
            out["chatbox"] = chat.id
            makeMenu(p)?.let { m -> out["make"] = m.items.map { it.name }; out["hint"] = "a make menu: answer it with make {item, amount}" }
        }
        if (main != null) out["interface"] = main.id
        main?.let { RewardWindows.view(p, it.id) }?.let { out["window"] = it }
        Menus.shown(a, p)?.let { rows -> out["make"] = rows; out["hint"] = "a making screen: answer it with make {item, amount}" }
        // the interface beside the main one, where the backpack is (a shop's or the bank's sell and deposit side)
        if (main != null) p.interfaceManager.singleTab?.let { out["tab"] = it.id }
        Puzzles.hint(p)?.let { h -> out["puzzle"] = h; out["hint"] = "a puzzle the server knows the answer to: solve_puzzle solves it" }
        return out
    }

    internal val OPTION_MENUS = setOf(228, 230, 232, 234)
    /** What an agent is told of Tutorial Island's hint box. */
    private const val HINT = "a hint that stays up: do what it says; it has nothing to continue"
    /** A text's markup (colours, line breaks), as the client draws none of it: compiled once, not a call. */
    private val TAG = Regex("<[^>]+>")

    /** make on the anvil's screen (300): the product named (or numbered, as the screen lists them) in [want], [amount]
     *  of it ("all": as many as the bars carried make), as a click on its cell does (SmithingInterface). The residents
     *  pressed its components by guess and made nails for swords. On the game thread. */
    private fun smith(p: Player, want: String?, amount: String?) {
        val type = p.gameAttributes.getAttribute<content.skill.smithing.BarType>("smith-type") ?: throw ToolError("the anvil's screen has no bars set: use a bar on the anvil again")
        val bars = content.skill.smithing.Bars.values().filter { it.barType == type }
        val names = bars.map { core.cache.def.impl.ItemDefinition.forId(it.product).name }
        val i = when {
            want.isNullOrEmpty() -> 0
            want.toIntOrNull() != null -> want.toInt() - 1
            else -> names.indexOfFirst { it.equals(want, true) }.takeIf { it >= 0 } ?: names.indexOfFirst { it.contains(want, true) }
        }
        if (i !in bars.indices) throw ToolError("no product \"$want\"; this anvil makes from ${type.name.lowercase()} bars: ${names.joinToString()}")
        val bar = bars[i]
        val carried = platform.scaling.Batching.held(p, type.barType) // noted bars too: a batched action takes them
        val have = carried / max(1, bar.smithingType.required)
        val n = when (amount) { null, "" -> 1; "all" -> have; else -> amount.toIntOrNull() ?: throw ToolError("amount: 1, 5, 10, a number or all") }
        if (n < 1) throw ToolError("${names[i]} takes ${bar.smithingType.required} ${core.cache.def.impl.ItemDefinition.forId(type.barType).name}; you carry $carried")
        p.gameAttributes.setAttribute("smith-bar", bar)
        p.gameAttributes.setAttribute("smith-item", bar.product)
        p.pulseManager.run(content.skill.smithing.SmithingPulse(p, Item(bar.product, n), bar, n))
    }

    /** Picks the option worded [want] in [p]'s open option menu, as dialogue_choose does by text (a trip's own pick:
     *  nav.Travel); false when no option menu is open or it has no such option. On the game thread. */
    fun chooseOption(a: Agent, p: Player, want: String): Boolean {
        val chat = dialogueBox(p) ?: return false
        if (chat.id !in OPTION_MENUS) return false
        val count = (chat.id - 224) / 2
        val i = (2 until 2 + count).indexOfFirst { a.session.texts[chat.id]?.get(it)?.replace(TAG, "")?.trim().equals(want, true) }
        if (i < 0) return false
        a.send(Packet.ContinueOption(p, chat.id, i + 2, -1, 132))
        return true
    }
    /** One click on the open chat line when it asks nothing (an NPC's line before or after a question); false otherwise. */
    fun continueLine(a: Agent, p: Player): Boolean {
        val chat = dialogueBox(p) ?: return false
        if (chat.id in OPTION_MENUS || chat.id in PICTURE_MENUS || chat.id in DialogueInterpreter.HINT_BOXES) return false
        a.send(Packet.ContinueOption(p, chat.id, -1, -1, 132))
        return true
    }
    /** The summoning tab's special-move (Cast) button. */
    private const val SPECIAL_BUTTON = 69

    /**
     * Chatbox interfaces whose choices are pictures, not text: their components with the picture, and the button the
     * client sends for each (the Quiz Master, interface 191: models on 6, 7, 8, buttons 3, 4, 5; DialogueInterpreter
     * hands the dialogue the button less one, which is what QuizMasterDialogueFile.randomQuestion counts).
     */
    internal val PICTURE_MENUS = mapOf(191 to (listOf(6, 7, 8) to listOf(3, 4, 5)))
    /** The Quiz Master's golden models (QuizMasterDialogueFile's table). */
    private val MODEL_NAMES = mapOf(8828 to "Adamant battleaxe", 8829 to "Salmon", 8830 to "Trout", 8831 to "Necklace", 8832 to "Wooden shield",
        8833 to "Bronze med helm", 8834 to "Ring", 8835 to "Secateurs", 8836 to "Bronze sword", 8837 to "Gardening trowel")

    private fun pictures(a: Agent, iface: Int): List<String>? = PICTURE_MENUS[iface]?.first?.map { child ->
        val (type, id) = a.session.models[iface]?.get(child) ?: return@map "?"
        if (type == "ITEM") core.cache.def.impl.ItemDefinition.forId(id).name else MODEL_NAMES[id] ?: "model $id"
    }

    // ---- combat styles ----

    private val STYLES = mapOf(
        WeaponInterface.STYLE_ACCURATE to ("accurate" to listOf("Attack")), WeaponInterface.STYLE_AGGRESSIVE to ("aggressive" to listOf("Strength")),
        WeaponInterface.STYLE_CONTROLLED to ("controlled" to listOf("Attack", "Strength", "Defence")), WeaponInterface.STYLE_DEFENSIVE to ("defensive" to listOf("Defence")),
        WeaponInterface.STYLE_RANGE_ACCURATE to ("accurate" to listOf("Ranged")), WeaponInterface.STYLE_RAPID to ("rapid" to listOf("Ranged")),
        WeaponInterface.STYLE_LONG_RANGE to ("long range" to listOf("Ranged", "Defence")), WeaponInterface.STYLE_CAST to ("spell" to listOf("Magic")),
        WeaponInterface.STYLE_DEFENSIVE_CAST to ("defensive spell" to listOf("Magic", "Defence")))
    private val BONUSES = listOf("stab", "slash", "crush", "magic", "ranged")

    private fun combatStyles(p: Player): Map<String, Any?> {
        val wi = p.getExtension<WeaponInterface>(WeaponInterface::class.java)!!
        return mapOf("weapon" to (p.equipment[3]?.name ?: "unarmed"), "styles" to wi.weaponInterface.attackStyles.mapIndexed { i, st ->
            mapOf("number" to (i + 1), "name" to STYLES[st.style]?.first, "bonus" to BONUSES.getOrElse(st.bonusType) { "?" }, "trains" to STYLES[st.style]?.second, "selected" to (p.properties.attackStyle === st))
        })
    }

    /** A weapon tab button's style as combat_style names it ("aggressive slash"), or null when the button selects none. */
    fun styleName(w: WeaponInterface.WeaponInterfaces, button: Int): String? =
        w.attackStyles.getOrNull(styleSlot(w, button))?.let { "${STYLES[it.style]?.first} ${BONUSES.getOrElse(it.bonusType) { "?" }}" }

    /** The style slot a weapon tab button selects: WeaponInterface.setAttackStyle's mapping, without its effects. */
    private fun styleSlot(w: WeaponInterface.WeaponInterfaces, button: Int): Int {
        var slot = button - 1
        if (w != WeaponInterface.WeaponInterfaces.STAFF) slot--
        val st = w.attackStyles
        if (w == WeaponInterface.WeaponInterfaces.WARHAMMER_MAUL || (st.size > 2 && st[2].bonusType == WeaponInterface.BONUS_RANGE && w.interfaceId != org.rs09.consts.Components.WEAPON_THROWN_SEL_91))
            slot = if (button == 4) 1 else if (button == 3) 2 else 0
        else if (w == WeaponInterface.WeaponInterfaces.CLAWS) slot = if (button == 5) 1 else if (button == 3) 3 else slot
        if (w == WeaponInterface.WeaponInterfaces.AXE) { if (button == 5) slot = 1 else if (button == 3) slot = 3 }
        return slot
    }

    // ---- observe ----

    private fun dist(p: Player, x: Int, y: Int) = max(abs(p.location.x - x), abs(p.location.y - y))

    private fun observe(a: Agent, p: Player, radius: Int, since: Long?, name: String? = null, kinds: List<String>? = null, all: Boolean = false): Map<String, Any?> {
        val sk = p.skills
        val skills = Skills.SKILL_NAME.indices.associate { Skills.SKILL_NAME[it] to mapOf("level" to sk.getLevel(it), "max" to sk.getStaticLevel(it), "xp" to sk.getExperience(it).toLong()) }
        @Suppress("UNCHECKED_CAST")
        val near = nearby(p, radius, optionless = all, capped = !all && name == null).filterKeys { kinds == null || it in kinds || it == "hiddenNpcs" }
            .mapValues { (k, rows) -> if (name == null || k == "hiddenNpcs") rows else (rows as List<Map<String, Any?>>).filter { it["name"].toString().contains(name, true) } }
        // one map filled in order, as status + the rest made it without copying it four times
        return status(a, p, since ?: (a.log.last - 20).coerceAtLeast(0)).apply {
            put("combatLevel", p.properties.currentCombatLevel)
            put("skills", skills)
            put("inventory", Character.slots(p.inventory, options = true))
            put("freeSlots", p.inventory.freeSlots())
            put("equipment", Character.slots(p.equipment, named = true))
            // the nearest named place on the world map (the knowledge store's "near"), so an agent can say where it is
            put("place", try { Knowledge.place(p.location, p) } catch (e: Exception) { null })
            put("nearby", near)
            putAll(content.boss.zulrah.ZulrahRotation.observeEntries(p)) // academy: at Zulrah, the phase now and the next
            content.minigame.theatreofblood.Theatre.observe(p)?.let { put("theatre", it) } // academy: in the Theatre of Blood, its room and the fight
            putAll(Character.state(a, p))
            RandomEvent.active(a, p)?.let { put("randomEvent", it) }
        }
    }

    /**
     * What is near [p]; [optionless] keeps named objects with no options too (a Hopper, an anvil: things items are used
     * on). [capped] lists only the nearest few of each kind, as observe shows them; a search by name passes false.
     */
    fun nearby(p: Player, radius: Int, optionless: Boolean = false, capped: Boolean = true): Map<String, Any?> {
        fun <T> List<T>.cap(n: Int) = if (capped) take(n) else this
        val here = p.location
        // NPCs present but unnamed for this player (a quest-state form not shown yet): ids and tiles only, so a missing
        // quest NPC can be told from a hidden one
        val hidden = RegionManager.getLocalNPCs(here, radius).filter { it.isActive }.filter { n -> n.getShownNPC(p).name.let { it.isNullOrEmpty() || it == "null" } }
            .map { n -> val d = n.definition
                mapOf("id" to n.id, "shownId" to n.getShownNPC(p).id, "x" to n.location.x, "y" to n.location.y,
                    "forms" to d.childNPCIds?.toList(), "varbit" to d.configFileId.takeIf { it >= 0 }, "value" to d.configFileId.takeIf { it >= 0 }?.let { core.api.getVarbit(p, it) },
                    "picked" to d.getChildNPC(p).id,
                    "def" to d.configFileId.takeIf { it >= 0 }?.let { core.cache.def.impl.VarbitDefinition.forId(it).let { v -> "varp ${v.varpId} bits ${v.startBit}..${v.endBit} = ${core.api.getVarp(p, v.varpId)}" } }) }.cap(10)
        // each list is sorted by distance and capped before its rows are built: a crowd (the dev world's bots at Lumbridge) made
        // a row for everyone in range only to keep the nearest few (most of an observe's time)
        val npcs = nearestFirst(RegionManager.getLocalNPCs(here, radius).filter { it.isActive }.map { it to it.getShownNPC(p) }
            .filter { (_, shown) -> shown.name != "null" && shown.name.isNotEmpty() }, if (capped) 25 else Int.MAX_VALUE) { (n, _) -> dist(p, n.location.x, n.location.y) }
            .map { (n, shown) ->
                linkedMapOf<String, Any?>("name" to shown.name, "id" to shown.id, "level" to shown.definition.combatLevel, "options" to options(shown.interaction.options),
                    "x" to n.location.x, "y" to n.location.y, "distance" to dist(p, n.location.x, n.location.y),
                    "index" to n.index, "hp" to n.skills.lifepoints, "maxHp" to n.skills.maximumLifepoints).apply {
                    // who it is fighting, when it is: absent means free to attack
                    (n.properties.combatPulse.getVictim()?.takeIf { n.properties.combatPulse.isAttacking } ?: n.getAttribute<core.game.node.entity.Entity?>("combat-attacker", null)?.takeIf { n.inCombat() })
                        ?.let { put("inCombat", true); put("target", it.name) }
                }
            }
        // the square's tiles ring by ring outward (each ring's in the square's x-then-y order), so the list comes out
        // nearest first as a stable sort by distance made it, and a capped list stops at the ring that fills it: a crowd of
        // AIs' observes scanned and sorted all 625 tiles' objects to keep 30. Each chunk looked up once,
        // kept by its place in the square's chunks.
        val cx0 = (here.x - radius) shr 3; val cy0 = (here.y - radius) shr 3
        val spanY = ((here.y + radius) shr 3) - cy0 + 1
        val chunks = arrayOfNulls<core.game.world.map.RegionChunk>((((here.x + radius) shr 3) - cx0 + 1) * spanY)
        val objects = ArrayList<Triple<Scenery, Pair<Int, Int>, List<String>>>()
        fun tile(x: Int, y: Int) {
            val at = ((x shr 3) - cx0) * spanY + ((y shr 3) - cy0)
            val chunk = chunks[at] ?: run { RegionManager.getObject(x, y, here.z); RegionManager.getRegionChunk(Location(x, y, here.z)) }.also { chunks[at] = it } // loads the region
            for (o in chunk.getObjects(x and 7, y and 7)) {
                if (o == null || !o.isRenderable || o.location.x != x || o.location.y != y) continue
                val shown = o.getChild(p) ?: o
                if (shown.name.isNullOrEmpty() || shown.name == "null") continue
                val opts = options(shown.interaction.options)
                if (opts.isEmpty() && !optionless) continue
                objects.add(Triple(shown, x to y, opts))
            }
        }
        for (d in 0..radius) {
            for (dx in -d..d) if (dx == -d || dx == d) { for (dy in -d..d) tile(here.x + dx, here.y + dy) } else { tile(here.x + dx, here.y - d); tile(here.x + dx, here.y + d) }
            if (capped && objects.size >= 30) break
        }
        val items = ArrayList<Map<String, Any?>>()
        for (cx in ((here.x - radius) shr 3)..((here.x + radius) shr 3)) for (cy in ((here.y - radius) shr 3)..((here.y + radius) shr 3)) {
            val chunk = RegionManager.getRegionChunk(Location(cx shl 3, cy shl 3, here.z))
            for (g in chunk.items) {
                if (!g.isActive) continue
                if (dist(p, g.location.x, g.location.y) > radius || !visible(g, p)) continue
                items.add(mapOf("name" to g.name, "id" to g.id, "count" to g.amount, "options" to options(g.interaction.options), "x" to g.location.x, "y" to g.location.y, "distance" to dist(p, g.location.x, g.location.y)))
            }
        }
        val players = nearestFirst(RegionManager.getLocalPlayers(here, radius).filter { it != p && it.isActive }, if (capped) 15 else Int.MAX_VALUE) { dist(p, it.location.x, it.location.y) }
            .let { near -> val opts = options(p.interaction.options)
                near.map {
                    linkedMapOf<String, Any?>("name" to it.username, "combatLevel" to it.properties.currentCombatLevel, "options" to opts, "x" to it.location.x, "y" to it.location.y, "distance" to dist(p, it.location.x, it.location.y)).apply {
                        if (it.skullManager.isSkulled) put("skulled", true)
                        if (it.inCombat()) put("inCombat", true)
                    }
                }
            }
        return mapOf(
            "npcs" to npcs,
            "hiddenNpcs" to hidden,
            "objects" to objects.cap(30).map { (shown, at, opts) ->
                mapOf("name" to shown.name, "id" to shown.id, "options" to opts, "x" to at.first, "y" to at.second, "distance" to dist(p, at.first, at.second)) },
            "items" to items.sortedBy { it["distance"] as Int }.cap(25),
            "players" to players,
        )
    }

    /** The first [cap] of [rows] by [dist], ties in their order: a stable sort by distance cut to [cap], by buckets (a
     *  distance is a few tiles), so a crowd of 300 is not sorted whole to keep 15. */
    private fun <T> nearestFirst(rows: List<T>, cap: Int, dist: (T) -> Int): List<T> {
        if (rows.isEmpty()) return rows
        val d = IntArray(rows.size) { dist(rows[it]) }
        val buckets = arrayOfNulls<ArrayList<T>>(d.maxOrNull()!! + 1)
        for (i in rows.indices) (buckets[d[i]] ?: ArrayList<T>().also { buckets[d[i]] = it }).add(rows[i])
        val out = ArrayList<T>(minOf(cap, rows.size))
        for (b in buckets) { if (b == null) continue; for (r in b) { if (out.size == cap) return out; out.add(r) } }
        return out
    }

    /** Every object on a tile (a wall and a grill, a crate on a floor decoration), not just the first the tile holds. */
    private fun sceneryAt(x: Int, y: Int, z: Int): List<Scenery> {
        RegionManager.getObject(x, y, z) // loads the region
        return RegionManager.getRegionChunk(Location(x, y, z)).getObjects(x and 7, y and 7).filter { it != null && it.isRenderable && it.location.x == x && it.location.y == y }
    }

    /** The object on (x, y) that [p] sees as [shownId]. */
    private fun sceneryShown(p: Player, x: Int, y: Int, shownId: Any?): Scenery? = sceneryAt(x, y, p.location.z).firstOrNull { (it.getChild(p) ?: it).id == shownId }

    private fun visible(g: GroundItem, p: Player): Boolean = !g.isPrivate || g.droppedBy(p)

    private fun options(opts: Array<core.game.interaction.Option?>): List<String> {
        val out = ArrayList<String>(opts.size)
        for (o in opts) { val name = o?.name ?: continue; if (name.isNotEmpty() && name != "null" && !name.equals("hidden", true)) out.add(name) }
        return out
    }

    // ---- interact ----

    private val bracket = Regex("^(.*?)\\s*\\((\\d+)\\)$")

    /** A name as an agent may write it: case, hyphens, underscores and runs of spaces aside ("Candle maker" is the
     *  Candle-maker: a player's AI missed NPCs by a hyphen). */
    internal fun nameKey(name: String) = name.lowercase().replace(Regex("[-_\\s]+"), " ").trim()

    /** The names [p] carries, and of the NPCs, objects and ground items within [radius] tiles. */
    private fun carried(p: Player) = p.inventory.toArray().filterNotNull().map { it.name }
    private fun around(p: Player, radius: Int) = nearby(p, radius, optionless = true, capped = false).let { n -> listOf("npcs", "objects", "items").flatMap { k -> (n[k] as List<*>).map { (it as Map<*, *>)["name"].toString() } } }

    /** The inventory slot holding [name], or "Name (id)" for one of several items sharing a name (Death Plateau's stone balls). */
    private fun invSlot(p: Player, name: String, except: Int = -1, item: Boolean = false): Int? {
        // an item's exact name first: "Antipoison(4)", "Games necklace(8)" end in a number that is part of the name; with
        // [item] the item itself before its banknotes
        (0 until p.inventory.capacity()).filter { it != except && p.inventory[it]?.name?.let { n -> nameKey(n) == nameKey(name) } == true }
            .let { slots -> slots.firstOrNull { !item || p.inventory[it]!!.definition.isUnnoted } ?: slots.firstOrNull() }?.let { return it }
        val m = bracket.find(name.trim())
        val want = (m?.groupValues?.get(1) ?: name).trim()
        val id = m?.groupValues?.get(2)?.toIntOrNull()
        return (0 until p.inventory.capacity()).firstOrNull { it != except && p.inventory[it]?.let { i -> nameKey(i.name) == nameKey(want) && (id == null || i.id == id) } == true }
    }

    private fun useItem(a: Agent, p: Player, item: String, target: String, radius: Int, x: Int?, y: Int?) {
        val slot = invSlot(p, item, item = true) ?: throw ToolError("no \"$item\" in your inventory" + Names.near(item, carried(p)))
        val used = p.inventory[slot]!!
        // a tile names a thing in the world: an item carried under the same name (Another Slice's dug artefact) is not it
        val other = if (x != null && y != null) null else invSlot(p, target, slot, item = true)
        if (other != null) return a.send(Packet.UseWithItem(p, used.id, p.inventory[other]!!.id, slot, other, 149, 149, 0, 0))
        val want = nameKey(target)
        val near = nearby(p, radius, optionless = true, capped = false)
        @Suppress("UNCHECKED_CAST")
        // one with options before an optionless namesake (Rashiliyia's tomb has a bare "Ancient Door" piece beside the real one)
        fun named(kind: String) = (near[kind] as List<Map<String, Any?>>).filter { nameKey(it["name"] as String) == want }.ifEmpty {
            // "Name (id)" picks by id, as interact does
            val m = bracket.find(target.trim()) ?: return@ifEmpty emptyList()
            (near[kind] as List<Map<String, Any?>>).filter { nameKey(it["name"] as String) == nameKey(m.groupValues[1]) && it["id"] == m.groupValues[2].toIntOrNull() }
        }
        @Suppress("UNCHECKED_CAST")
        fun hit(kind: String) = named(kind)
            .minWithOrNull(compareBy({ (it["options"] as? List<*>)?.isEmpty() == true }, { if (x != null && y != null) max(abs((it["x"] as Int) - x), abs((it["y"] as Int) - y)) else it["distance"] as Int }))
        hit("npcs")?.let { h ->
            val npc = RegionManager.getLocalNPCs(p.location, radius).firstOrNull { it.location.x == h["x"] && it.location.y == h["y"] && it.getShownNPC(p).id == h["id"] } ?: throw ToolError("the $target moved away")
            return a.send(Packet.UseWithNpc(p, used.id, npc.index, 149, slot))
        }
        hit("objects")?.let { h ->
            val o: Scenery = sceneryShown(p, h["x"] as Int, h["y"] as Int, h["id"]) ?: throw ToolError("the $target is gone")
            return a.send(Packet.UseWithScenery(p, used.id, slot, o.id, o.location.x, o.location.y))
        }
        hit("items")?.let { h -> return a.send(Packet.UseWithGroundItem(p, used.id, h["id"] as Int, 149, 0, slot, h["x"] as Int, h["y"] as Int)) }
        RegionManager.getLocalPlayers(p.location, radius).firstOrNull { it != p && it.isActive && it.username.replace('_', ' ').equals(target.trim().replace('_', ' '), true) }
            ?.let { other -> return a.send(Packet.UseWithPlayer(p, used.id, other.index, 149, slot)) }
        @Suppress("UNCHECKED_CAST")
        val any = ((near["npcs"] as List<*>) + (near["objects"] as List<*>) + (near["items"] as List<*>)).map { (it as Map<String, Any?>)["name"].toString() }.distinct()
        throw ToolError("no \"$target\" in your inventory or within $radius tiles; nearby: ${any.take(20).joinToString()}" + Names.near(target, any + carried(p)))
    }

    internal fun click(a: Agent, p: Player, target: String, option: String, x: Int?, y: Int?, radius: Int, index: Int? = null) {
        if (index != null) {
            val npc = RegionManager.getLocalNPCs(p.location, radius).firstOrNull { it.index == index && it.isActive } ?: throw ToolError("no NPC with index $index within $radius tiles")
            val opts = npc.getShownNPC(p).interaction.options
            val idx = opts.indexOfFirst { it != null && it.name.equals(option, true) }
            if (idx < 0) throw ToolError("${npc.getShownNPC(p).name} has no \"$option\" option; its options: ${options(opts).joinToString()}")
            return a.send(Packet.NpcAction(p, idx, npc.index))
        }
        val near = nearby(p, radius, capped = false)
        // "Name (id)" picks by id, unless something is named exactly that ("Antipoison(4)" on the ground)
        @Suppress("UNCHECKED_CAST")
        val exact = listOf("npcs", "objects", "items").any { k -> (near[k] as List<Map<String, Any?>>).any { nameKey(it["name"] as String) == nameKey(target) } }
        val m = if (exact) null else bracket.find(target.trim())
        val want = nameKey(m?.groupValues?.get(1) ?: target)
        val wantId = m?.groupValues?.get(2)?.toIntOrNull()
        @Suppress("UNCHECKED_CAST")
        fun hits(kind: String) = (near[kind] as List<Map<String, Any?>>).filter {
            nameKey(it["name"] as String) == want && (wantId == null || it["id"] == wantId)
        }.sortedBy { if (x != null && y != null) max(abs((it["x"] as Int) - x), abs((it["y"] as Int) - y)) else it["distance"] as Int }
        for (kind in listOf("npcs", "objects", "items")) {
            val hit = hits(kind).firstOrNull { h -> kind == "items" || (h["options"] as List<*>).any { it.toString().equals(option, true) } } ?: continue
            val hx = hit["x"] as Int; val hy = hit["y"] as Int
            when (kind) {
                "npcs" -> {
                    val npc = RegionManager.getLocalNPCs(p.location, radius).filter { it.location.x == hx && it.location.y == hy && it.getShownNPC(p).id == hit["id"] }.firstOrNull()
                        ?: throw ToolError("the ${hit["name"]} moved away")
                    val idx = npc.getShownNPC(p).interaction.options.indexOfFirst { it != null && it.name.equals(option, true) }
                    a.send(Packet.NpcAction(p, idx, npc.index))
                }
                "objects" -> {
                    val o: Scenery = sceneryShown(p, hx, hy, hit["id"]) ?: throw ToolError("the ${hit["name"]} is gone")
                    val shown = o.getChild(p) ?: o
                    val idx = shown.interaction.options.indexOfFirst { it != null && it.name.equals(option, true) }
                    a.send(Packet.SceneryAction(p, idx, o.id, hx, hy))
                }
                else -> {
                    val g = RegionManager.getRegionChunk(Location(hx, hy, p.location.z)).items.firstOrNull { it.id == hit["id"] && it.location.x == hx && it.location.y == hy }
                        ?: throw ToolError("the ${hit["name"]} is gone")
                    val idx = g.interaction.options.indexOfFirst { it != null && it.name.equals(option, true) }
                    if (idx == -1) throw ToolError("the ${hit["name"]} has no \"$option\" option; its options: ${options(g.interaction.options).joinToString()}")
                    a.send(Packet.GroundItemAction(p, idx, g.id, hx, hy))
                }
            }
            return
        }
        val any = (near["npcs"] as List<*>) + (near["objects"] as List<*>) + (near["items"] as List<*>)
        @Suppress("UNCHECKED_CAST")
        val same = (any as List<Map<String, Any?>>).filter { nameKey(it["name"] as String) == want }
        if (same.isNotEmpty()) throw ToolError("No nearby \"$target\" has a \"$option\" option; its options: ${same.flatMap { (it["options"] as? List<*>) ?: listOf("Take") }.distinct().joinToString()}")
        throw ToolError("Nothing named \"$target\" within $radius tiles; nearby: ${any.map { it["name"] }.distinct().take(20).joinToString()}" + Names.near(target, any.map { it["name"].toString() }))
    }
}
