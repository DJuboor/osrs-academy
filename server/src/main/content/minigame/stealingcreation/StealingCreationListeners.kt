package content.minigame.stealingcreation

import content.item.ItemOps
import content.minigame.stealingcreation.StealingCreation.Kind
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.global.action.DoorActionHandler
import core.game.global.action.PickupHandler
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/** Everything you click on in the arena, and the clay items themselves. */
class StealingCreationListeners : InteractionListener {

    override fun defineListeners() {
        // deposits: rocks, trees, pools, swarms and the loose fragments
        on(StealingCreation.Plot.ALL_FULL, IntType.SCENERY, "collect") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            game.gather(player, node as Scenery)
            return@on true
        }

        // the kiln: its window, or a clay used on it
        on(StealingCreation.KILN, IntType.SCENERY, "process") { player, _ ->
            StealingCreationGame.of(player) ?: return@on true
            StealingCreationKiln.Window.open(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, (1..5).map { Kind.CLAY.item(it) }.toIntArray(), StealingCreation.KILN) { player, _, _ ->
            StealingCreationGame.of(player) ?: return@onUseWith true
            StealingCreationKiln.Window.open(player)
            return@onUseWith true
        }

        // the base: the deposit table and the tables you take from
        for ((op, mode) in listOf("deposit-all" to StealingCreationGame.Deposit.ALL, "deposit-clay" to StealingCreationGame.Deposit.CLAY,
                "deposit-tools" to StealingCreationGame.Deposit.TOOLS, "deposit-all-but-kit" to StealingCreationGame.Deposit.ALL_BUT_KIT)) {
            on(StealingCreation.DEPOSIT_TABLE, IntType.SCENERY, op) { player, node ->
                val game = StealingCreationGame.of(player) ?: return@on true
                if (!ownBase(player, game, node.location)) return@on true
                game.deposit(player, mode = mode)
                return@on true
            }
        }
        // one kind of item, picked from what the pack holds (as using it on the table does)
        on(StealingCreation.DEPOSIT_TABLE, IntType.SCENERY, "deposit-item") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            if (!ownBase(player, game, node.location)) return@on true
            val ids = player.inventory.toArray().filterNotNull().map { it.id }.filter { Kind.of(it) != null }.distinct()
            if (ids.isEmpty()) { sendMessage(player, "You have nothing to deposit."); return@on true }
            if (ids.size == 1) { game.deposit(player, ids[0]); return@on true }
            openDialogue(player, PickDialogue("Deposit which?", ids.map { "${getItemName(it)} x${player.inventory.getAmount(it)}" }) { game.deposit(player, ids[it]) })
            return@on true
        }
        onUseWith(IntType.SCENERY, allClayItems(), StealingCreation.DEPOSIT_TABLE) { player, used, with ->
            val game = StealingCreationGame.of(player) ?: return@onUseWith true
            if (!ownBase(player, game, with.location)) return@onUseWith true
            game.deposit(player, used.id)
            return@onUseWith true
        }
        on((StealingCreation.ITEM_TABLES.keys + StealingCreation.CLAY_TABLE).toIntArray(), IntType.SCENERY, "take-clay", "take-barrier", "take-tool", "take-weapon", "take-armour", "take-bow", "take-potion", "take-food") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            if (!ownBase(player, game, node.location)) return@on true
            val items = tableItems(game, player, node.id)
            val missing = StealingCreation.ITEM_TABLES[node.id].orEmpty().filter { kind ->
                items.none { Kind.of(it)?.first == kind }
            }
            if (!player.isArtificial && missing.isNotEmpty() && game.ticksLeft > core.tools.ticksPerMinute) {
                val store = game.stores.getValue(game.teamOf(player)!!)
                val choices = items.map { "Take ${getItemName(it)} x${store[it]}" } + missing.map { "Request ${it.label.lowercase()}" }
                openDialogue(player, PickDialogue("Team supplies", choices) { i ->
                    if (StealingCreationGame.of(player) !== game || game.teamAt(node.location) != game.teamOf(player) ||
                        !player.location.withinMaxnormDistance(node.location, 2)) return@PickDialogue
                    if (i >= items.size) game.request(player, missing[i - items.size])
                    else takeItem(player, game, items[i])
                })
            } else if (items.isEmpty()) sendMessage(player, "There is nothing on this table.")
            else pickItem(player, game, items) { id -> takeItem(player, game, id) }
            return@on true
        }
        // academy: Take-1, Take-5, Take-X and Take-All (server/tools/cache Edits): of the table's one item, or the one picked;
        // runes and arrows count singly; Take-X's amount is kept between games
        for ((op, n) in listOf("take-1" to 1, "take-5" to 5, "take-all" to Int.MAX_VALUE, "take-x" to 0)) {
            on((StealingCreation.ITEM_TABLES.keys + StealingCreation.CLAY_TABLE).toIntArray(), IntType.SCENERY, op) { player, node ->
                val game = StealingCreationGame.of(player) ?: return@on true
                if (!ownBase(player, game, node.location)) return@on true
                val items = tableItems(game, player, node.id)
                if (items.isEmpty()) { sendMessage(player, "There is nothing on this table."); return@on true }
                pickItem(player, game, items) { id -> if (n == 0) takeX(player, game, id) else game.withdraw(player, id, n) }
                return@on true
            }
        }

        // a deposited item lies on its table for the whole team: taking it there is a withdrawal; clay dropped in the field is an ordinary pick-up
        on(allClayItems(), IntType.GROUNDITEM, "take") { player, node ->
            val item = node as GroundItem
            val game = StealingCreationGame.of(player) ?: return@on PickupHandler.take(player, item)
            val team = game.tableTeam(item) ?: return@on PickupHandler.take(player, item)
            if (team != game.teamOf(player)) { sendMessage(player, "This is the other team's base."); return@on true }
            if (Kind.of(item.id)!!.first.stackable) chooseAmount(player, game, item.id) else game.withdraw(player, item.id)
            return@on true
        }

        // the base force fields: only the base's own team passes
        on(StealingCreationLayout.BLUE_FIELDS + StealingCreationLayout.RED_FIELDS, IntType.SCENERY, "pass-through") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            val team = if (node.id in StealingCreationLayout.BLUE_FIELDS) StealingCreationGame.Team.BLUE else StealingCreationGame.Team.RED
            if (game.teamOf(player) != team) { sendMessage(player, "Only the ${team.label} team may pass."); return@on true }
            forceMove(player, player.location, DoorActionHandler.getEndLocation(player, node as Scenery), 0, StealingCreation.cycles(30))
            return@on true
        }

        // the obstacles: a rift is jumped and a wall climbed straight over (40 and 60 Agility); a fog bank is entered
        on(StealingCreationObstacles.RIFT, IntType.SCENERY, "jump") { player, node ->
            StealingCreationGame.of(player) ?: return@on true
            StealingCreationObstacles.cross(player, node as Scenery)
            return@on true
        }
        on(StealingCreationObstacles.WALLS, IntType.SCENERY, "climb") { player, node ->
            StealingCreationGame.of(player) ?: return@on true
            StealingCreationObstacles.cross(player, node as Scenery)
            return@on true
        }
        on(StealingCreationLayout.FOG_LOC, IntType.SCENERY, "enter") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            StealingCreationObstacles.enterFog(player, game, node as Scenery)
            return@on true
        }

        // the arena's altar restores prayer, summoning points and run energy at once (2009 wiki, Altar (Stealing Creation))
        on(StealingCreation.ALTAR, IntType.SCENERY, "pray", "pray-at") { player, _ ->
            pray(player)
            return@on true
        }

        // a sacred clay pouch summons its clay familiar (StealingCreationFamiliars)
        on((1..5).map { Kind.POUCH.item(it) }.toIntArray(), IntType.ITEM, "summon") { player, node ->
            StealingCreationFamiliars.summon(player, node as Item)
            return@on true
        }

        // clay food heals four hitpoints a class
        on((1..5).map { Kind.FOOD.item(it) }.toIntArray(), IntType.ITEM, "eat") { player, node ->
            val item = node as Item
            val clazz = Kind.FOOD.classOf(item.id)
            if (!player.inventory.remove(item)) return@on true
            animate(player, 829)
            heal(player, 4 * clazz)
            sendMessage(player, "You eat the clay food. It is bland, but it heals you.")
            return@on true
        }

        // barriers: four of a class build a ring round a deposit or kiln; its team repairs it and goes through its
        // doors, the other team (shown the Attack faces) breaks it down
        on(StealingCreationBarriers.BASES, IntType.SCENERY, "build") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            StealingCreationBarriers.build(player, game, node as Scenery)
            return@on true
        }
        on(StealingCreationBarriers.OWN_FACES.toList().toIntArray(), IntType.SCENERY, "repair") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            val barrier = game.barrierPieces[node.location] ?: return@on true
            StealingCreationBarriers.repair(player, game, barrier)
            return@on true
        }
        on(StealingCreationBarriers.DOORS.toList().toIntArray(), IntType.SCENERY, "go-through") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            val barrier = game.barrierPieces[node.location] ?: return@on true
            StealingCreationBarriers.goThrough(player, game, barrier, node as Scenery)
            return@on true
        }
        on(StealingCreationBarriers.ENEMY_FACES.toList().toIntArray(), IntType.SCENERY, "attack") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            val barrier = game.barrierPieces[node.location] ?: return@on true
            StealingCreationBarriers.attack(player, game, barrier, node as Scenery)
            return@on true
        }

        // the reward tools change shape: the proto-tool to the tool you choose, the volatile tool to one it chooses
        on(StealingCreation.PROTO_TOOL, IntType.ITEM, "transform", "operate", "morph") { player, _ ->
            if (spent(player, StealingCreation.PROTO_TOOL)) return@on true
            openDialogue(player, ProtoToolDialogue())
            return@on true
        }
        on(StealingCreation.VOLATILE_TOOL, IntType.ITEM, "transform", "operate", "morph") { player, node ->
            if (spent(player, StealingCreation.VOLATILE_TOOL)) return@on true
            val form = StealingCreation.VOLATILE_TOOL_FORMS[RandomFunction.random(StealingCreation.VOLATILE_TOOL_FORMS.size)]
            player.inventory.replace(Item(form), (node as Item).slot)
            sendMessage(player, "The volatile clay tool twists into ${getItemName(form).lowercase().let { if (it.first() in "aeiou") "an $it" else "a $it" }}.")
            return@on true
        }
        on(StealingCreation.SACRED_TOOL_FORMS, IntType.ITEM, "revert", "transform", "operate") { player, node ->
            if (revert(player, node as Item, StealingCreation.PROTO_TOOL)) sendMessage(player, "The tool reverts to its proto form.")
            return@on true
        }
        on(StealingCreation.VOLATILE_TOOL_FORMS, IntType.ITEM, "revert", "transform", "operate") { player, node ->
            if (revert(player, node as Item, StealingCreation.VOLATILE_TOOL)) sendMessage(player, "The tool reverts to its volatile form.")
            return@on true
        }

        // the morphic armour and weapons turn between melee, ranged and magic
        on(StealingCreationRewards.MORPHIC.flatMap { it.toList() }.toIntArray(), IntType.ITEM, "transform") { player, node ->
            StealingCreationRewards.transform(player, (node as Item).slot)
            return@on true
        }

        // pickpocketing an opponent takes one of their clay items; no stun on a failure, as in the arena
        on(IntType.PLAYER, "pickpocket") { player, node ->
            val target = node as Player
            val game = StealingCreationGame.of(player) ?: return@on true
            if (StealingCreationGame.of(target) !== game || game.teamOf(target) == game.teamOf(player)) { sendMessage(player, "You can only pickpocket the other team."); return@on true }
            if (game.teamAt(target.location) != null) { sendMessage(player, "They are safe inside their base."); return@on true }
            val mine = getStatLevel(player, Skills.THIEVING); val theirs = getStatLevel(target, Skills.THIEVING)
            if (theirs > mine + 20) { sendMessage(player, "You need a Thieving level of at least ${theirs - 20} to pickpocket them."); return@on true }
            if (player.inCombat()) { sendMessage(player, "You can't pickpocket while in combat."); return@on true }
            if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space to do that."); return@on true }
            animate(player, Animation(881))
            val loot = target.inventory.toArray().filterNotNull().filter { Kind.of(it.id) != null }
            if (loot.isEmpty()) { sendMessage(player, "They have nothing worth stealing."); return@on true }
            val chance = RandomFunction.getSkillSuccessChance(60.0, 240.0, mine + 20 - theirs.coerceAtMost(mine + 20))
            // academy: an RL game's own rolls (platform.rl.Sc)
            val item = platform.rl.Rolls.with(player) { if (RandomFunction.randomDouble(1.0, 100.0) > chance) null else loot[RandomFunction.random(loot.size)] }
            if (item == null) { sendMessage(player, "You fail to pick their pocket."); sendMessage(target, "${player.username} tried to pick your pocket!"); return@on true }
            if (target.inventory.remove(item) && player.inventory.add(item)) {
                sendMessage(player, "You steal ${getItemName(item.id).lowercase()} from ${target.username}.")
                sendMessage(target, "${player.username} has picked your pocket and taken your ${getItemName(item.id).lowercase()}!")
            }
            return@on true
        }

        onUnequip(intArrayOf(StealingCreation.BLUE_CAPE, StealingCreation.RED_CAPE)) { player, _ ->
            if (StealingCreationGame.of(player) != null) { sendMessage(player, "You can't remove your team's colours."); return@onUnequip false }
            return@onUnequip true
        }
    }

    /** Whether the tool [base] has no charge left to take a form with (it's told so). */
    private fun spent(player: Player, base: Int): Boolean {
        if (StealingCreationRewards.charge(player, base) > 0) return false
        sendMessage(player, "Your ${getItemName(base).lowercase()} has no charge left. The Rewards mystic can recharge it.")
        return true
    }

    /** [tool], carried or worn, as its first form [base], which can't be worn: a worn one needs a slot in the pack for it. */
    private fun revert(player: Player, tool: Item, base: Int): Boolean {
        if (!ItemOps.isWorn(player, tool)) return player.inventory.replace(Item(base), tool.slot) != null
        if (!hasSpaceFor(player, Item(base))) { sendMessage(player, "You don't have enough inventory space."); return false }
        return player.equipment.remove(tool, tool.slot, true) && addItem(player, base)
    }

    private fun allClayItems() = Kind.values().flatMap { k -> (1..5).map { k.item(it) } }.distinct().toIntArray()

    private fun ownBase(player: Player, game: StealingCreationGame, loc: Location): Boolean {
        if (game.teamAt(loc) == game.teamOf(player)) return true
        sendMessage(player, "This is the other team's base.")
        return false
    }

    /** What the team's store holds of a table's kinds, lowest class first. */
    private fun tableItems(game: StealingCreationGame, player: Player, tableId: Int): List<Int> {
        val kinds = if (tableId == StealingCreation.CLAY_TABLE) listOf(Kind.CLAY) else StealingCreation.ITEM_TABLES[tableId]!!
        val store = game.stores[game.teamOf(player)]!!
        return store.keys.filter { Kind.of(it)?.first in kinds }.sortedWith(compareBy({ kinds.indexOf(Kind.of(it)!!.first) }, { Kind.of(it)!!.second }))
    }

    /** [then] with the one item of [items], or the one the player picks from the table. */
    private fun pickItem(player: Player, game: StealingCreationGame, items: List<Int>, then: (Int) -> Unit) {
        if (items.size == 1) return then(items[0])
        val store = game.stores[game.teamOf(player)]!!
        openDialogue(player, PickDialogue("Take what?", items.map { "${getItemName(it)} x${store[it] ?: 0}" }) { then(items[it]) })
    }

    private fun takeItem(player: Player, game: StealingCreationGame, id: Int) {
        if (Kind.of(id)!!.first.stackable) chooseAmount(player, game, id) else game.withdraw(player, id)
    }

    /** How many runes or arrows to take: 1, 5, X or All. */
    private fun chooseAmount(player: Player, game: StealingCreationGame, id: Int) =
        openDialogue(player, PickDialogue("Take how many?", listOf("1", "5", "X", "All")) {
            when (it) { 0 -> game.withdraw(player, id, 1); 1 -> game.withdraw(player, id, 5); 2 -> takeX(player, game, id); else -> game.withdraw(player, id, Int.MAX_VALUE) }
        })

    /** Take-X: asks the amount, offering the last one (Enter on an empty box takes it again). */
    private fun takeX(player: Player, game: StealingCreationGame, id: Int) {
        val last = getAttribute(player, TAKE_X, 0)
        sendInputDialogue(player, true, if (last > 0) "Enter amount (Enter for $last):" else "Enter amount:") { value ->
            val n = (value as? Int ?: value.toString().toIntOrNull() ?: 0).let { if (it <= 0) last else it }
            if (n > 0) { setAttribute(player, TAKE_X, n); game.withdraw(player, id, n) }
        }
    }

    /** A choice among [labels], four at a time with More... past five; [onPick] gets the chosen index. */
    class PickDialogue(val title: String, val labels: List<String>, val onPick: (Int) -> Unit) : DialogueFile() {
        private var page = 0
        private fun shown(): List<Int> = if (labels.size <= 5) labels.indices.toList() else (page * 4 until minOf(page * 4 + 4, labels.size)).toList()
        private fun show() {
            val more = if (labels.size > 5) listOf("More...") else emptyList()
            options(*(shown().map { labels[it] } + more).toTypedArray(), title = title)
        }
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> { show(); stage = 1 }
                1 -> {
                    val shown = shown()
                    if (labels.size > 5 && buttonID == shown.size + 1) { page = if ((page + 1) * 4 >= labels.size) 0 else page + 1; show(); return }
                    val i = shown.getOrNull(buttonID - 1)
                    end()
                    if (i != null) onPick(i)
                }
            }
        }
    }

    companion object {
        /** the amount the take tables' Take-X last took, kept between games */
        const val TAKE_X = "/save:sc:take-x"

        /** The arena altar: prayer and summoning points to their levels, run energy full; false when nothing was down. */
        fun pray(player: Player): Boolean {
            val prayer = getStatLevel(player, Skills.PRAYER); val summoning = getStatLevel(player, Skills.SUMMONING)
            if (player.skills.prayerPoints >= prayer && player.skills.getLevel(Skills.SUMMONING) >= summoning && player.settings.runEnergy >= 100.0) {
                sendMessage(player, "You already have full prayer points.")
                return false
            }
            lock(player, 3)
            animate(player, 645)
            playAudio(player, org.rs09.consts.Sounds.PRAYER_RECHARGE_2674)
            if (player.skills.prayerPoints < prayer) setTempLevel(player, Skills.PRAYER, prayer)
            if (player.skills.getLevel(Skills.SUMMONING) < summoning) setTempLevel(player, Skills.SUMMONING, summoning)
            player.settings.updateRunEnergy(-100.0)
            sendMessage(player, "You recharge your prayer points.")
            return true
        }
    }

    class ProtoToolDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> { options("Pickaxe", "Hatchet", "Harpoon", "Butterfly net", "More..."); stage = 1 }
                1 -> if (buttonID == 5) { options("Fletching knife", "Hammer", "Needle"); stage = 2 } else morph(buttonID - 1)
                2 -> morph(buttonID + 3)
            }
        }
        private fun morph(index: Int) {
            val form = StealingCreation.SACRED_TOOL_FORMS.getOrNull(index) ?: return end()
            val slot = player!!.inventory.getSlot(Item(StealingCreation.PROTO_TOOL))
            if (slot >= 0) { player!!.inventory.replace(Item(form), slot); sendMessage(player!!, "The proto-tool reshapes itself into ${getItemName(form).lowercase().let { if (it.first() in "aeiou") "an $it" else "a $it" }}.") }
            end()
        }
    }
}
